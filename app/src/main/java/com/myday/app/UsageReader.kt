package com.myday.app

import android.app.AppOpsManager
import android.app.usage.NetworkStatsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.os.Process
import android.util.Log
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId

data class DayUsage(val date: LocalDate, val mobileBytes: Long?, val wifiBytes: Long?, val screenMillis: Long?)

data class AppUsage(val name: String, val icon: Drawable, val millis: Long)

data class WeekUsage(val days: List<DayUsage>, val topApps: List<AppUsage>)

/** Reads today's counters from the device. Blocking: call it off the main thread. */
class UsageReader(private val context: Context) {

    fun hasAccess(): Boolean {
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

    fun read(): UsageSnapshot {
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val start = today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val granted = hasAccess()
        return UsageSnapshot(
            day = today.toEpochDay(),
            takenAtMillis = now,
            accessGranted = granted,
            mobileBytes = if (granted) attempt { bytes(ConnectivityManager.TYPE_MOBILE, start, now) } else null,
            wifiBytes = if (granted) attempt { bytes(ConnectivityManager.TYPE_WIFI, start, now) } else null,
            screenMillis = if (granted) attempt { screenTime(start, now) } else null,
        )
    }

    // The legacy TYPE_ constants are still what NetworkStatsManager takes. A null subscriber means
    // "all SIMs", which is the only value a normal app may use on Android 10 and later.
    private fun bytes(networkType: Int, start: Long, end: Long): Long? =
        (context.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager)
            .querySummaryForDevice(networkType, null, start, end)
            ?.let { it.rxBytes + it.txBytes }

    private fun screenTime(start: Long, end: Long): Long? =
        events(start - LOOK_BACK_MILLIS, end)?.let { screenTimeMillis(it, start, end) }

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

    /** The last seven days and today's most used apps, or null without Usage Access. */
    fun readWeek(): WeekUsage? {
        if (!hasAccess()) return null
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        fun startOf(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()

        val events = attempt { events(startOf(today.minusDays(6)) - LOOK_BACK_MILLIS, now) }.orEmpty()
        // Android keeps events for only a few days. A day it has forgotten is unknown, not zero.
        val known = events.firstOrNull()?.timeMillis ?: Long.MAX_VALUE
        val days = (6L downTo 0L).map { back ->
            val day = today.minusDays(back)
            val start = startOf(day)
            val end = minOf(startOf(day.plusDays(1)), now)
            DayUsage(
                date = day,
                mobileBytes = attempt { bytes(ConnectivityManager.TYPE_MOBILE, start, end) },
                wifiBytes = attempt { bytes(ConnectivityManager.TYPE_WIFI, start, end) },
                screenMillis = if (known < end) screenTimeMillis(events, start, end) else null,
            )
        }
        return WeekUsage(days, topApps(events, startOf(today), now))
    }

    private fun topApps(events: List<ScreenEvent>, start: Long, end: Long): List<AppUsage> {
        val packages = context.packageManager
        return appTimes(events, start, end)
            // Leaves out the home screen and system parts, which cannot be opened like an app.
            .filter { (app, _) -> packages.getLaunchIntentForPackage(app) != null }
            .take(5)
            .mapNotNull { (app, millis) ->
                attempt {
                    val info = packages.getApplicationInfo(app, 0)
                    AppUsage(packages.getApplicationLabel(info).toString(), packages.getApplicationIcon(info), millis)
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
