package com.myday.app.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import com.myday.app.MainActivity
import com.myday.app.R
import com.myday.app.RefreshWork
import com.myday.app.SignalReceiver
import com.myday.app.Tab
import com.myday.app.data.LimitAlerts
import com.myday.app.domain.Habit
import com.myday.app.domain.HabitKind
import com.myday.app.domain.LimitKind
import com.myday.app.domain.LimitLevel
import com.myday.app.domain.LimitWarning
import com.myday.app.domain.Moment
import com.myday.app.domain.Phase
import com.myday.app.domain.TimerState
import com.myday.app.domain.TimerStatus
import com.myday.app.domain.formatDuration
import java.time.ZonedDateTime

fun phaseName(phase: Phase): Int = when (phase) {
    Phase.FOCUS -> R.string.phase_focus
    Phase.SHORT_BREAK -> R.string.phase_short_break
    Phase.LONG_BREAK -> R.string.phase_long_break
}

class Notifier(private val context: Context) : LimitAlerts {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        fun channel(id: String, name: Int, importance: Int) =
            manager.createNotificationChannel(NotificationChannel(id, context.getString(name), importance))
        channel(LIMITS, R.string.limit_warnings, NotificationManager.IMPORTANCE_DEFAULT)
        channel(HABITS, R.string.habit_reminders, NotificationManager.IMPORTANCE_DEFAULT)
        // High: the end of a session should show even while another app is open.
        channel(FOCUS_END, R.string.focus_alerts, NotificationManager.IMPORTANCE_HIGH)
        channel(FOCUS_ONGOING, R.string.focus_ongoing, NotificationManager.IMPORTANCE_LOW)
    }

    /** False if the permission is missing, or notifications were turned off in the phone's settings. */
    fun allowed(channel: String): Boolean = manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE

    override fun allowed(): Boolean = allowed(LIMITS)

    private fun open(tab: Tab): PendingIntent = PendingIntent.getActivity(
        context,
        tab.ordinal,
        Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .putExtra(MainActivity.EXTRA_OPEN, tab.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun action(label: Int, intent: PendingIntent) =
        Notification.Action.Builder(null, context.getString(label), intent).build()

    private fun builder(channel: String, icon: Int, tab: Tab) = Notification.Builder(context, channel)
        .setSmallIcon(icon)
        .setColor(context.getColor(R.color.accent))
        .setContentIntent(open(tab))
        .setAutoCancel(true)

    override fun show(warning: LimitWarning) {
        fun format(value: Long) = when (warning.kind) {
            LimitKind.MOBILE_DATA -> Formatter.formatShortFileSize(context, value)
            LimitKind.SCREEN_TIME -> formatDuration(value)
        }
        val name = context.getString(
            when (warning.kind) {
                LimitKind.MOBILE_DATA -> R.string.mobile_data
                LimitKind.SCREEN_TIME -> R.string.screen_time
            },
        )
        val reached = warning.level == LimitLevel.REACHED
        val notification = builder(LIMITS, R.drawable.ic_usage, Tab.USAGE)
            .setContentTitle(
                if (reached) context.getString(R.string.warning_reached, name)
                else context.getString(R.string.warning_near, name, format(warning.limit - warning.used)),
            )
            .setContentText(context.getString(R.string.warning_body, format(warning.used), format(warning.limit)))
            // The count starts again at midnight, so yesterday's warning should not linger.
            .setTimeoutAfter(RefreshWork.untilMidnight(ZonedDateTime.now()).toMillis())
            .build()
        // One notification per limit: "reached" replaces "nearly there".
        manager.notify(warning.kind.ordinal + 1, notification)
    }

    fun remind(habit: Habit, day: Long) {
        val notification = builder(HABITS, R.drawable.ic_habit, Tab.TODAY)
            .setContentTitle(habit.title)
            .setContentText(context.getString(R.string.reminder_body))
            .setTimeoutAfter(RefreshWork.untilMidnight(ZonedDateTime.now()).toMillis())
        if (habit.kind == HabitKind.YES_NO) {
            notification.addAction(action(R.string.mark_done, SignalReceiver.habitDone(context, habit.id, day)))
        }
        manager.notify(habit.id, HABIT_ID, notification.build())
    }

    fun clearReminder(habitId: String) = manager.cancel(habitId, HABIT_ID)

    fun focusFinished(phase: Phase, next: TimerState) {
        val name = context.getString(phaseName(phase))
        val following = context.getString(phaseName(next.phase))
        val minutes = formatDuration(next.plannedMillis)
        val running = next.status == TimerStatus.RUNNING
        val notification = builder(FOCUS_END, R.drawable.ic_focus, Tab.FOCUS)
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentTitle(context.getString(R.string.phase_finished, name))
            .setContentText(
                context.getString(if (running) R.string.next_started else R.string.next_up, following, minutes),
            )
        if (!running) {
            notification.addAction(
                action(R.string.start, SignalReceiver.timer(context, SignalReceiver.TIMER_START)),
            )
        }
        manager.notify(FOCUS_END_ID, notification.build())
    }

    /** The system counts this down by itself, so nothing has to run for it. */
    fun showTimer(timer: TimerState, now: Moment) {
        if (timer.status == TimerStatus.IDLE) return manager.cancel(FOCUS_ONGOING_ID)
        val running = timer.status == TimerStatus.RUNNING
        val left = timer.left(now)
        val notification = builder(FOCUS_ONGOING, R.drawable.ic_focus, Tab.FOCUS)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_STOPWATCH)
            .setContentTitle(context.getString(phaseName(timer.phase)))
            .setContentText(
                timer.taskTitle ?: if (running) null
                else context.getString(R.string.paused_left, formatDuration(left)),
            )
            .setShowWhen(running)
            .setUsesChronometer(running)
            .setChronometerCountDown(true)
            .setWhen(System.currentTimeMillis() + left)
            .addAction(
                if (running) action(R.string.pause, SignalReceiver.timer(context, SignalReceiver.TIMER_PAUSE))
                else action(R.string.resume, SignalReceiver.timer(context, SignalReceiver.TIMER_RESUME)),
            )
            .addAction(action(R.string.stop, SignalReceiver.timer(context, SignalReceiver.TIMER_STOP)))
        // Should the alarm be lost, it still goes away by itself.
        if (running) notification.setTimeoutAfter(left + 5 * 60_000)
        // A new session is under way, so the last one's message is out of date.
        manager.cancel(FOCUS_END_ID)
        manager.notify(FOCUS_ONGOING_ID, notification.build())
    }

    fun hideTimer() = manager.cancel(FOCUS_ONGOING_ID)

    companion object {
        const val LIMITS = "limits"
        const val HABITS = "habits"
        const val FOCUS_END = "focus-end"
        const val FOCUS_ONGOING = "focus-ongoing"

        // 1 and 2 are the limits.
        private const val HABIT_ID = 10
        private const val FOCUS_END_ID = 20
        private const val FOCUS_ONGOING_ID = 21
    }
}
