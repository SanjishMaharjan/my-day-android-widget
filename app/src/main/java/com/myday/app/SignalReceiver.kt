package com.myday.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.myday.app.domain.HabitKind
import com.myday.app.domain.dueReminders
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Keeps the process alive until [block] is done. The system allows about ten seconds. */
private fun BroadcastReceiver.async(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.Default).launch {
        try {
            block()
        } finally {
            pending?.finish()
        }
    }
}

/** My Day's own alarms and the buttons on its notifications. */
class SignalReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = async { handle(context, intent) }

    suspend fun handle(context: Context, intent: Intent) {
        val app = context.myDay
        val day = intent.getLongExtra(EXTRA_DAY, 0)
        when (intent.action) {
            TIMER_END -> app.focus.settle()
            TIMER_START -> app.focus.start()
            TIMER_PAUSE -> app.focus.pause()
            TIMER_RESUME -> app.focus.resume()
            TIMER_STOP -> app.focus.stop()
            REMINDER -> {
                // An alarm held back until the next day would name the wrong day's habits.
                if (day == LocalDate.now().toEpochDay() && app.store.settings().habitReminders) {
                    app.store.planNow(day)
                        .dueReminders(day, intent.getIntExtra(EXTRA_MINUTE, -1), app.store.weekStart)
                        .forEach { app.notifier.remind(it, day) }
                }
                app.reminders.sync()
            }
            HABIT_DONE -> {
                val id = intent.getStringExtra(EXTRA_HABIT) ?: return
                val habit = app.store.planNow(day).habits.firstOrNull { it.id == id }
                if (habit?.kind == HabitKind.YES_NO) app.plan.logHabit(id, 1, LocalDate.ofEpochDay(day))
                app.notifier.clearReminder(id)
            }
        }
    }

    companion object {
        const val TIMER_END = "com.myday.app.TIMER_END"
        const val TIMER_START = "com.myday.app.TIMER_START"
        const val TIMER_PAUSE = "com.myday.app.TIMER_PAUSE"
        const val TIMER_RESUME = "com.myday.app.TIMER_RESUME"
        const val TIMER_STOP = "com.myday.app.TIMER_STOP"
        const val REMINDER = "com.myday.app.REMINDER"
        const val HABIT_DONE = "com.myday.app.HABIT_DONE"
        const val EXTRA_DAY = "day"
        const val EXTRA_MINUTE = "minute"
        const val EXTRA_HABIT = "habit"

        private fun pending(context: Context, code: Int, intent: Intent) = PendingIntent.getBroadcast(
            context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private fun intent(context: Context, action: String) =
            Intent(context, SignalReceiver::class.java).setAction(action)

        fun timer(context: Context, action: String): PendingIntent = pending(context, 0, intent(context, action))

        fun reminder(context: Context, day: Long, minute: Int): PendingIntent =
            pending(context, 0, intent(context, REMINDER).putExtra(EXTRA_DAY, day).putExtra(EXTRA_MINUTE, minute))

        fun habitDone(context: Context, id: String, day: Long): PendingIntent =
            pending(context, id.hashCode(), intent(context, HABIT_DONE).putExtra(EXTRA_HABIT, id).putExtra(EXTRA_DAY, day))
    }
}

/** Alarms are lost in a restart, and "today" moves when the clock or time zone changes. */
class ClockChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        async { handle(context) }
    }

    suspend fun handle(context: Context) {
        val app = context.myDay
        app.focus.recover()
        app.reminders.sync()
        if (!app.needsBackgroundRefresh()) return
        RefreshWork.scheduleMidnight(context, ExistingWorkPolicy.REPLACE)
        WorkManager.getInstance(context).enqueue(OneTimeWorkRequestBuilder<RefreshWorker>().build())
    }

    private companion object {
        val ACTIONS = setOf(
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
    }
}
