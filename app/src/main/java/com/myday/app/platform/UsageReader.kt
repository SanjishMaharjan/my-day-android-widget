package com.myday.app.platform

import android.app.AppOpsManager
import android.app.usage.NetworkStatsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Process
import android.util.Log
import com.myday.app.data.DayReading
import com.myday.app.data.UsageSource
import com.myday.app.domain.AppUsage
import com.myday.app.domain.DailyUsage
import com.myday.app.domain.ScreenEvent
import com.myday.app.domain.ScreenEventType
import com.myday.app.domain.appTimes
import com.myday.app.domain.screenTimeMillis
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId

class UsageReader(private val context: Context) : UsageSource {

    override fun hasAccess(): Boolean {
        val mode = context.getSystemService(AppOpsManager::class.java).unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName,
        )
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            context.checkSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }

    override fun read(days: List<LocalDate>): List<DayReading> {
        if (days.isEmpty() || !hasAccess()) return emptyList()
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        fun startOf(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()

        val events = attempt { events(startOf(days.min()) - LOOK_BACK_MILLIS, now) }
        // Android keeps events for only a few days. A day it has forgotten is unknown, not zero.
        val known = events?.firstOrNull()?.timeMillis ?: Long.MAX_VALUE
        return days.map { day ->
            val start = startOf(day)
            val end = minOf(startOf(day.plusDays(1)), now)
            val screen = events?.takeIf { day == today || known < end }
            DayReading(
                DailyUsage(
                    day = day.toEpochDay(),
                    takenAtMillis = now,
                    mobileBytes = attempt { bytes(ConnectivityManager.TYPE_MOBILE, start, end) },
                    wifiBytes = attempt { bytes(ConnectivityManager.TYPE_WIFI, start, end) },
                    screenMillis = screen?.let { screenTimeMillis(it, start, end) },
                ),
                screen?.let { apps(it, day, start, end) }.orEmpty(),
            )
        }
    }

    // The legacy TYPE_ constants are still what NetworkStatsManager takes. A null subscriber means
    // "all SIMs", which is the only value a normal app may use on Android 10 and later.
    private fun bytes(networkType: Int, start: Long, end: Long): Long? =
        (context.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager)
            .querySummaryForDevice(networkType, null, start, end)
            ?.let { it.rxBytes + it.txBytes }

    // Null while the phone is still locked after a restart.
    private fun events(start: Long, end: Long): List<ScreenEvent>? {
        val source: UsageEvents = context.getSystemService(UsageStatsManager::class.java)
            .queryEvents(start, end) ?: return null
        val events = mutableListOf<ScreenEvent>()
        val event = UsageEvents.Event()
        while (source.getNextEvent(event)) {
            val activity = "${event.packageName}/${event.className}"
            events += when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED ->
                    ScreenEvent(ScreenEventType.ACTIVITY_RESUMED, event.timeStamp, activity)
                UsageEvents.Event.ACTIVITY_PAUSED ->
                    ScreenEvent(ScreenEventType.ACTIVITY_PAUSED, event.timeStamp, activity)
                UsageEvents.Event.SCREEN_INTERACTIVE -> ScreenEvent(ScreenEventType.SCREEN_ON, event.timeStamp)
                UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                UsageEvents.Event.DEVICE_SHUTDOWN -> ScreenEvent(ScreenEventType.SCREEN_OFF, event.timeStamp)
                else -> continue
            }
        }
        return events
    }

    private fun apps(events: List<ScreenEvent>, day: LocalDate, start: Long, end: Long): List<AppUsage> {
        val packages = context.packageManager
        return appTimes(events, start, end)
            // Leaves out the home screen and system parts, which cannot be opened like an app.
            .filter { (app, _) -> packages.getLaunchIntentForPackage(app) != null }
            .mapNotNull { (app, millis) ->
                attempt {
                    val name = packages.getApplicationLabel(packages.getApplicationInfo(app, 0)).toString()
                    AppUsage(day.toEpochDay(), app, name, millis)
                }
            }
    }

    /** One failing counter must not hide the others; the widget shows a dash for it. */
    private fun <T> attempt(block: () -> T?): T? = try {
        block()
    } catch (e: Exception) {
        Log.w("MyDay", "Could not read a usage counter", e)
        null
    }

    private companion object {
        val LOOK_BACK_MILLIS = Duration.ofHours(12).toMillis()
    }
}
