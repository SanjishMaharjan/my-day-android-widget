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
import android.app.AlarmManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.SystemClock
import com.myday.app.domain.DailyUsage
import com.myday.app.domain.Habit
import com.myday.app.domain.HabitKind
import com.myday.app.domain.Settings
import com.myday.app.platform.UsageReader
import com.myday.app.widget.LogHabitAction
import com.myday.app.widget.RefreshAction
import com.myday.app.widget.ToggleGoalAction
import com.myday.app.widget.ToggleTaskAction
import org.robolectric.shadows.ShadowSystemClock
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
    private val day = app.myDay
    private val zone = TimeZone.getDefault()

    @Before
    fun setUp() {
        ShadowLog.stream = System.out
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
    }

    @After
    fun tearDown() = TimeZone.setDefault(zone)

    private fun allow(mode: Int) = shadowOf(app.getSystemService(AppOpsManager::class.java))
        .setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, mode)

    @Test
    fun `without access nothing is read and the widget is told`() = runBlocking {
        allow(AppOpsManager.MODE_IGNORED)
        day.usage.refresh()
        val usage = day.store.today.first().usage!!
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

        val read = UsageReader(app).read(listOf(LocalDate.now())).single().usage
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

        val days = UsageReader(app).read((6L downTo 0L).map { LocalDate.now().minusDays(it) }).map { it.usage }
        assertEquals(listOf(null, null, null, null, 60_000L, 0L, 0L), days.map { it.screenMillis })
        assertTrue(days.all { it.mobileBytes == 120L && it.wifiBytes == 3400L })
    }

    @Test
    fun `week reading needs access`() {
        allow(AppOpsManager.MODE_IGNORED)
        assertTrue(UsageReader(app).read(listOf(LocalDate.now())).isEmpty())
    }

    @Test
    fun `ticks on the widget are saved`() = runBlocking {
        day.plan.addTask("Task", LocalDate.now())
        day.plan.addGoal("Goal", LocalDate.now())
        val before = day.store.today.first()
        val id = object : GlanceId {}
        val key = ActionParameters.Key<String>("item-id")
        val done = ActionParameters.Key<Boolean>("done")

        ToggleTaskAction().onAction(app, id, actionParametersOf(key to before.tasks[0].id, done to true))
        ToggleGoalAction().onAction(app, id, actionParametersOf(key to before.goals[0].id, done to true))
        assertTrue(day.store.today.first().tasks.single().done)
        assertTrue(day.store.today.first().goals.single().done)

        ToggleGoalAction().onAction(app, id, actionParametersOf(key to before.goals[0].id, done to false))
        assertFalse(day.store.today.first().goals.single().done)
    }

    @Test
    fun `manual refresh takes a reading and clears the busy label`() = runBlocking {
        RefreshAction().onAction(app, object : GlanceId {}, actionParametersOf())
        val view = day.store.today.first()
        assertFalse(view.refreshing)
        assertTrue(System.currentTimeMillis() - view.usage!!.takenAtMillis < 60_000)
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
        assertTrue(anyWidgetPlaced(app))
        TestListenableWorkerBuilder<RefreshWorker>(app).build().doWork()
        assertEquals(1, planned())
    }

    private fun limitReached() = runBlocking {
        allow(AppOpsManager.MODE_ALLOWED)
        shadowOf(app).setSystemService(
            Context.NETWORK_STATS_SERVICE, Shadow.newInstanceOf(NetworkStatsManager::class.java),
        )
        // The stand-in reports 120 bytes of mobile data.
        day.store.changeSettings { Settings(mobileLimitBytes = 100, limitWarnings = true) }
    }

    @Test
    @Config(shadows = [FakeNetworkStats::class])
    fun `reaching a limit notifies once and opens the usage tab`() = runBlocking {
        limitReached()
        val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
        day.usage.refresh()
        val shown = notifications.allNotifications.single()
        assertEquals("Mobile data limit reached", shown.extras.getString(Notification.EXTRA_TITLE))
        assertTrue(shown.timeoutAfter > 0)
        assertTrue(shadowOf(shown.contentIntent).savedIntent.getStringExtra(MainActivity.EXTRA_OPEN) == Tab.USAGE.name)

        app.getSystemService(NotificationManager::class.java).cancelAll()
        day.usage.refresh()
        assertTrue(notifications.allNotifications.isEmpty())
    }

    @Test
    @Config(shadows = [FakeNetworkStats::class])
    fun `a warning blocked by the phone is given once notifications are allowed`() = runBlocking {
        limitReached()
        val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
        notifications.setNotificationsEnabled(false)
        day.usage.refresh()
        assertTrue(notifications.allNotifications.isEmpty())
        notifications.setNotificationsEnabled(true)
        day.usage.refresh()
        assertEquals(1, notifications.allNotifications.size)
    }

    @Test
    fun `warnings keep background refresh alive without a widget`() = runBlocking {
        fun state() = WorkManager.getInstance(app).getWorkInfosForUniqueWork(RefreshWork.PERIODIC).get().map { it.state }
        RefreshWork.sync(app)
        assertTrue(state().isEmpty())
        day.store.changeSettings { Settings(limitWarnings = true) }
        RefreshWork.sync(app)
        assertFalse(WorkInfo.State.CANCELLED in state() || state().isEmpty())
        day.store.changeSettings { Settings() }
        RefreshWork.sync(app)
        assertEquals(listOf(WorkInfo.State.CANCELLED), state())
    }

    @Test
    fun `worker refreshes`() = runBlocking {
        val result = TestListenableWorkerBuilder<RefreshWorker>(app).build().doWork()
        assertEquals(Result.success(), result)
        assertTrue(day.store.today.first().usage != null)
    }

    @Test
    @Config(shadows = [FakeNetworkStats::class])
    fun `usage is kept for reports, and losing access hides only today's numbers`() = runBlocking {
        limitReached()
        day.usage.refresh()
        val today = LocalDate.now().toEpochDay()
        assertEquals(7, day.usage.days(today - 6..today).first().size)
        // A larger number from earlier wins over what Android still remembers.
        day.store.change { history().saveUsage(DailyUsage(today - 1, 0, mobileBytes = 999, screenMillis = 5)) }
        day.usage.refresh()
        val yesterday = day.usage.days(today - 1..today - 1).first().single()
        assertEquals(999L, yesterday.mobileBytes)
        assertEquals(3400L, yesterday.wifiBytes)
        assertEquals(5L, yesterday.screenMillis)

        allow(AppOpsManager.MODE_IGNORED)
        day.usage.refresh()
        val view = day.store.today.first().usage!!
        assertFalse(view.accessGranted)
        assertEquals(null, view.mobileBytes)
        assertEquals(7, day.usage.days(today - 6..today).first().size)
    }

    @Test
    fun `habit taps on a widget log today only`() = runBlocking {
        val today = LocalDate.now()
        day.plan.saveHabit(Habit("Water", today.toEpochDay(), id = "h", kind = HabitKind.COUNT, target = 2), today)
        suspend fun tap(amount: Int, seen: LocalDate) = LogHabitAction().onAction(
            app, object : GlanceId {},
            actionParametersOf(
                ActionParameters.Key<String>("item-id") to "h", ActionParameters.Key<Int>("amount") to amount,
                ActionParameters.Key<Long>("day") to seen.toEpochDay(),
            ),
        )
        tap(1, today)
        assertEquals(1, day.store.today.first().habits.single().amount)
        tap(2, today.minusDays(1))
        assertEquals(1, day.store.today.first().habits.single().amount)
    }

    private val alarms get() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms
    private val shown get() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications

    @Test
    fun `the timer sets one alarm for its end and a notification that counts down`() = runBlocking {
        suspend fun send(command: String) = SignalReceiver().handle(app, Intent(command))
        send(SignalReceiver.TIMER_START)
        val left = alarms.single().triggerAtMs - SystemClock.elapsedRealtime()
        assertTrue("$left", left in 24 * 60_000L..25 * 60_000L)
        assertTrue(shown.single().extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))

        send(SignalReceiver.TIMER_PAUSE)
        assertTrue(alarms.isEmpty())
        send(SignalReceiver.TIMER_RESUME)
        assertEquals(1, alarms.size)

        ShadowSystemClock.advanceBy(Duration.ofMinutes(26))
        send(SignalReceiver.TIMER_END)
        assertTrue(alarms.isEmpty())
        assertEquals("Focus finished", shown.single().extras.getString(Notification.EXTRA_TITLE))
        assertTrue(day.focus.recent.first().single().completed)
    }

    @Test
    fun `the timer's alarm is set again after a restart`() = runBlocking {
        day.focus.start()
        app.getSystemService(AlarmManager::class.java).cancel(SignalReceiver.timer(app, SignalReceiver.TIMER_END))
        assertTrue(alarms.isEmpty())
        ClockChangeReceiver().handle(app)
        assertEquals(1, alarms.size)
    }

    @Test
    fun `a habit reminder shows once a day, can be ticked, and sets the next`() = runBlocking {
        val today = LocalDate.now()
        val minute = 600
        day.plan.saveHabit(Habit("Stretch", today.toEpochDay(), id = "h", reminderMinute = minute), today)
        assertEquals(1, alarms.size)

        suspend fun alarm(on: LocalDate) = SignalReceiver().handle(
            app, Intent(SignalReceiver.REMINDER).putExtra("day", on.toEpochDay()).putExtra("minute", minute),
        )
        alarm(today.minusDays(1))
        assertTrue(shown.isEmpty())
        alarm(today)
        val reminder = shown.single()
        assertEquals("Stretch", reminder.extras.getString(Notification.EXTRA_TITLE))
        assertEquals(1, alarms.size)

        SignalReceiver().handle(app, shadowOf(reminder.actions.single().actionIntent).savedIntent)
        assertTrue(shown.isEmpty())
        assertTrue(day.store.today.first().habits.single().done)
        alarm(today)
        assertTrue(shown.isEmpty())

        day.store.changeSettings { it.copy(habitReminders = false) }
        day.reminders.sync()
        assertTrue(alarms.isEmpty())
    }

    @Test
    fun `the app asks for no internet and keeps out of backups`() {
        val info = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
        assertFalse(android.Manifest.permission.INTERNET in info.requestedPermissions!!)
        assertEquals(0, app.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
    }

    @Test
    fun `widgets of older versions keep their name`() {
        assertEquals("com.myday.app.MyDayWidgetReceiver", MyDayWidgetReceiver::class.java.name)
        assertEquals("com.myday.app.RefreshWorker", RefreshWorker::class.java.name)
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
