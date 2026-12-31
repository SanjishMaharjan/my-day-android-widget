package com.myday.app.platform

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings.Global
import com.myday.app.SignalReceiver
import com.myday.app.data.Store
import com.myday.app.data.TimerSignals
import com.myday.app.domain.Moment
import com.myday.app.domain.Phase
import com.myday.app.domain.TimerState
import com.myday.app.domain.TimerStatus
import com.myday.app.domain.nextReminder
import java.time.ZonedDateTime

fun phoneClock(context: Context): Moment = Moment(
    wallMillis = System.currentTimeMillis(),
    sinceBootMillis = SystemClock.elapsedRealtime(),
    boot = Global.getInt(context.contentResolver, Global.BOOT_COUNT, 0),
)

class Alarms(private val context: Context) {
    private val manager = context.getSystemService(AlarmManager::class.java)

    fun set(type: Int, at: Long, intent: PendingIntent) {
        // Some makers let the user take exact alarms away. Then it comes a little late instead of not at all.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()) {
            manager.setExactAndAllowWhileIdle(type, at, intent)
        } else {
            manager.setAndAllowWhileIdle(type, at, intent)
        }
    }

    fun cancel(intent: PendingIntent) = manager.cancel(intent)
}

class FocusSignals(
    private val context: Context,
    private val alarms: Alarms,
    private val notifier: Notifier,
) : TimerSignals {
    override fun follow(timer: TimerState, now: Moment, showOngoing: Boolean) {
        val end = SignalReceiver.timer(context, SignalReceiver.TIMER_END)
        if (timer.status == TimerStatus.RUNNING) {
            // Counted since start-up, so changing the clock does not move the end.
            alarms.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, now.sinceBootMillis + timer.left(now), end)
        } else {
            alarms.cancel(end)
        }
        if (showOngoing) notifier.showTimer(timer, now) else notifier.hideTimer()
    }

    override fun finished(phase: Phase, next: TimerState) = notifier.focusFinished(phase, next)
}

/** Keeps a single alarm: the next reminder of any habit. When it goes off, the one after it is set. */
class Reminders(private val context: Context, private val store: Store, private val alarms: Alarms) {
    suspend fun sync() {
        store.ready()
        val next = if (store.settings().habitReminders) {
            nextReminder(store.db.plan().habitsNow(), ZonedDateTime.now())
        } else {
            null
        }
        if (next == null) {
            alarms.cancel(SignalReceiver.reminder(context, 0, 0))
        } else {
            alarms.set(
                AlarmManager.RTC_WAKEUP,
                next.toInstant().toEpochMilli(),
                SignalReceiver.reminder(context, next.toLocalDate().toEpochDay(), next.hour * 60 + next.minute),
            )
        }
    }
}
