package com.myday.app

import android.app.AppOpsManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.UsageEvents.Event
import android.app.usage.UsageStatsManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.os.Process
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker.Result
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.TimeZone
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowUsageStatsManager.EventBuilder
import org.robolectric.util.ReflectionHelpers

/** Permission, system counters, saved data, widget actions and scheduling against simulated Android. */
@RunWith(RobolectricTestRunner::class)
class DeviceTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val repository = DayRepository(app)
    private val zone = TimeZone.getDefault()

    @Before
    fun setUp() {
        ShadowLog.stream = System.out
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        runBlocking { repository.edit { AppData() } }
    }

    @After
    fun tearDown() = TimeZone.setDefault(zone)

    private fun allow(mode: Int) = shadowOf(app.getSystemService(AppOpsManager::class.java))
        .setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, mode)

    @Test
    fun `without access nothing is read and the widget is told`() = runBlocking {
        allow(AppOpsManager.MODE_IGNORED)
        repository.refresh()
        val usage = repository.today.first().usage!!
        assertFalse(usage.accessGranted)
        assertEquals(null, usage.mobileBytes)
    }

    @Test
    @Config(shadows = [FakeNetworkStats::class])
    fun `with access all three counters are read`() = runBlocking {
        allow(AppOpsManager.MODE_ALLOWED)
        shadowOf(app).setSystemService(
            Context.NETWORK_STATS_SERVICE, Shadow.newInstanceOf(NetworkStatsManager::class.java),
        )
        val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val usage = shadowOf(app.getSystemService(UsageStatsManager::class.java))
        fun event(type: Int, time: Long) =
            EventBuilder.buildEvent().setPackage("p").setClass("c").setTimeStamp(time).setEventType(type).build()
        // Open across midnight and closed 1 ms into today, so it holds at any time of day.
        usage.addEvent(event(Event.ACTIVITY_RESUMED, start - 5_000))
        usage.addEvent(event(Event.ACTIVITY_PAUSED, start + 1))

        val read = UsageReader(app).read()
        assertTrue(read.accessGranted)
        assertEquals(120L, read.mobileBytes)
        assertEquals(3400L, read.wifiBytes)
        assertEquals(1L, read.screenMillis)
    }

    @Test
    @Config(shadows = [FakeNetworkStats::class])
    fun `week reading knows forgotten days from idle ones`() {
        allow(AppOpsManager.MODE_ALLOWED)
        shadowOf(app).setSystemService(
            Context.NETWORK_STATS_SERVICE, Shadow.newInstanceOf(NetworkStatsManager::class.java),
        )
        val usage = shadowOf(app.getSystemService(UsageStatsManager::class.java))
        val twoDaysAgo = LocalDate.now().minusDays(2).atTime(12, 0)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        fun event(type: Int, time: Long) =
            EventBuilder.buildEvent().setPackage("p").setClass("c").setTimeStamp(time).setEventType(type).build()
        usage.addEvent(event(Event.ACTIVITY_RESUMED, twoDaysAgo))
        usage.addEvent(event(Event.ACTIVITY_PAUSED, twoDaysAgo + 60_000))

        val days = UsageReader(app).readWeek()!!.days
        assertEquals(listOf(null, null, null, null, 60_000L, 0L, 0L), days.map { it.screenMillis })
        assertEquals(LocalDate.now(), days.last().date)
        assertTrue(days.all { it.mobileBytes == 120L && it.wifiBytes == 3400L })
    }

    @Test
    fun `week reading needs access`() {
        allow(AppOpsManager.MODE_IGNORED)
        assertEquals(null, UsageReader(app).readWeek())
    }

    @Test
    fun `ticks on the widget are saved`() = runBlocking {
        repository.edit { it.addTask("Task", LocalDate.now()).addGoal("Goal") }
        val before = repository.today.first()
        val id = object : GlanceId {}
        val key = ActionParameters.Key<String>("item-id")
        val done = ActionParameters.Key<Boolean>("done")

        ToggleTaskAction().onAction(app, id, actionParametersOf(key to before.tasks[0].id, done to true))
        ToggleGoalAction().onAction(app, id, actionParametersOf(key to before.goals[0].id, done to true))
        assertTrue(repository.today.first().tasks.single().done)
        assertTrue(repository.today.first().goals.single().done)

        ToggleGoalAction().onAction(app, id, actionParametersOf(key to before.goals[0].id, done to false))
        assertFalse(repository.today.first().goals.single().done)
    }

    @Test
    fun `manual refresh takes a reading and clears the busy label`() = runBlocking {
        RefreshAction().onAction(app, object : GlanceId {}, actionParametersOf())
        val day = repository.today.first()
        assertFalse(day.refreshing)
        assertEquals(LocalDate.now().toEpochDay(), day.usage!!.day)
    }

    @Test
    fun `work repeats every 15 minutes and stops with the last widget`() {
        val manager = WorkManager.getInstance(app)
        fun only(name: String) = manager.getWorkInfosForUniqueWork(name).get().single()

        RefreshWork.start(app)
        RefreshWork.start(app)
        assertEquals(Duration.ofMinutes(15).toMillis(), only(RefreshWork.PERIODIC).periodicityInfo!!.repeatIntervalMillis)
        assertTrue(only(RefreshWork.MIDNIGHT).initialDelayMillis in 1..Duration.ofHours(25).toMillis())

        RefreshWork.stop(app)
        assertEquals(WorkInfo.State.CANCELLED, only(RefreshWork.PERIODIC).state)
        assertEquals(WorkInfo.State.CANCELLED, only(RefreshWork.MIDNIGHT).state)
    }

    @Test
    fun `worker plans the next midnight only while a widget is placed`() = runBlocking {
        fun planned() = WorkManager.getInstance(app).getWorkInfosForUniqueWork(RefreshWork.MIDNIGHT).get().size
        TestListenableWorkerBuilder<RefreshWorker>(app).build().doWork()
        assertEquals(0, planned())

        val info = AppWidgetProviderInfo().apply { provider = ComponentName(app, MyDayWidgetReceiver::class.java) }
        shadowOf(AppWidgetManager.getInstance(app)).addBoundWidget(7, info)
        assertTrue(MyDayWidgetReceiver.isPlaced(app))
        TestListenableWorkerBuilder<RefreshWorker>(app).build().doWork()
        assertEquals(1, planned())
    }

    private fun limitReached() = runBlocking {
        allow(AppOpsManager.MODE_ALLOWED)
        shadowOf(app).setSystemService(
            Context.NETWORK_STATS_SERVICE, Shadow.newInstanceOf(NetworkStatsManager::class.java),
        )
        // The stand-in reports 120 bytes of mobile data.
        repository.edit { AppData(settings = Settings(mobileLimitBytes = 100, limitWarnings = true)) }
    }

    @Test
    @Config(shadows = [FakeNetworkStats::class])
    fun `reaching a limit notifies once and opens the usage tab`() = runBlocking {
        limitReached()
        val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
        repository.refresh()
        val shown = notifications.allNotifications.single()
        assertEquals("Mobile data limit reached", shown.extras.getString(Notification.EXTRA_TITLE))
        assertTrue(shown.timeoutAfter > 0)
        assertTrue(shadowOf(shown.contentIntent).savedIntent.getBooleanExtra(MainActivity.EXTRA_OPEN_USAGE, false))

        app.getSystemService(NotificationManager::class.java).cancelAll()
        repository.refresh()
        assertTrue(notifications.allNotifications.isEmpty())
    }

    @Test
    @Config(shadows = [FakeNetworkStats::class])
    fun `a warning blocked by the phone is given once notifications are allowed`() = runBlocking {
        limitReached()
        val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
        notifications.setNotificationsEnabled(false)
        repository.refresh()
        assertTrue(notifications.allNotifications.isEmpty())
        notifications.setNotificationsEnabled(true)
        repository.refresh()
        assertEquals(1, notifications.allNotifications.size)
    }

    @Test
    fun `warnings keep background refresh alive without a widget`() = runBlocking {
        fun state() = WorkManager.getInstance(app).getWorkInfosForUniqueWork(RefreshWork.PERIODIC).get().map { it.state }
        RefreshWork.sync(app)
        assertTrue(state().isEmpty())
        repository.edit { AppData(settings = Settings(limitWarnings = true)) }
        RefreshWork.sync(app)
        assertFalse(WorkInfo.State.CANCELLED in state() || state().isEmpty())
        repository.edit { AppData() }
        RefreshWork.sync(app)
        assertEquals(listOf(WorkInfo.State.CANCELLED), state())
    }

    @Test
    fun `worker refreshes`() = runBlocking {
        val result = TestListenableWorkerBuilder<RefreshWorker>(app).build().doWork()
        assertEquals(Result.success(), result)
        assertTrue(repository.today.first().usage != null)
    }

    @Test
    fun `midnight is found in any zone and across clock changes`() {
        fun wait(time: String) = RefreshWork.untilMidnight(ZonedDateTime.parse(time)).seconds - 5
        assertEquals(60, wait("2027-01-04T23:59:00+05:45[Asia/Kathmandu]"))
        assertEquals(23 * 3600, wait("2027-03-28T00:00:00+01:00[Europe/Paris]"))
    }
}

/** Answers only the query a normal app may make: all SIMs (null subscriber), from midnight on. */
@Implements(NetworkStatsManager::class)
class FakeNetworkStats {
    @Implementation
    fun querySummaryForDevice(networkType: Int, subscriberId: String?, start: Long, end: Long): NetworkStats.Bucket {
        val midnight = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val days = (midnight - start) / Duration.ofDays(1).toMillis()
        check(subscriberId == null && days in 0..6 && end >= start)
        val (rx, tx) = if (networkType == ConnectivityManager.TYPE_MOBILE) 100L to 20L else 3000L to 400L
        return NetworkStats.Bucket().also {
            ReflectionHelpers.setField(it, "mRxBytes", rx)
            ReflectionHelpers.setField(it, "mTxBytes", tx)
        }
    }
}
