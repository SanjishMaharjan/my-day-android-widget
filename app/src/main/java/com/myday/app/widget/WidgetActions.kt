package com.myday.app.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import com.myday.app.MainActivity
import com.myday.app.SignalReceiver
import com.myday.app.domain.DayView
import com.myday.app.domain.GoalItem
import com.myday.app.domain.HabitItem
import com.myday.app.domain.HabitKind
import com.myday.app.domain.TaskItem
import com.myday.app.myDay
import java.time.LocalDate

// "done" is the opposite of what the user saw, not of what is saved. So a tap on a widget that has not
// yet been redrawn after midnight unticks a goal instead of ticking it for the new day.
internal val ItemId = ActionParameters.Key<String>("item-id")
internal val Done = ActionParameters.Key<Boolean>("done")
internal val Amount = ActionParameters.Key<Int>("amount")
internal val SeenDay = ActionParameters.Key<Long>("day")
internal val Command = ActionParameters.Key<String>("command")

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        context.myDay.usage.showRefreshing()
        context.myDay.focus.settle()
        context.myDay.usage.refresh()
    }
}

class ToggleTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ItemId] ?: return
        val done = parameters[Done] ?: return
        context.myDay.plan.setTaskDone(id, done, LocalDate.now())
    }
}

class ToggleGoalAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ItemId] ?: return
        val done = parameters[Done] ?: return
        context.myDay.plan.setGoalDone(id, done, LocalDate.now())
    }
}

class LogHabitAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ItemId] ?: return
        val amount = parameters[Amount] ?: return
        val today = LocalDate.now()
        if (parameters[SeenDay] == today.toEpochDay()) {
            context.myDay.plan.logHabit(id, amount, today)
        } else {
            // The widget still showed yesterday, whose count must not carry over. Show today instead.
            context.myDay.usage.refresh()
        }
    }
}

class TimerAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val focus = context.myDay.focus
        when (parameters[Command]) {
            SignalReceiver.TIMER_START -> focus.start()
            SignalReceiver.TIMER_PAUSE -> focus.pause()
            SignalReceiver.TIMER_RESUME -> focus.resume()
            SignalReceiver.TIMER_STOP -> focus.stop()
        }
    }
}

internal fun toggle(task: TaskItem): Action =
    actionRunCallback<ToggleTaskAction>(actionParametersOf(ItemId to task.id, Done to !task.done))

internal fun toggle(goal: GoalItem): Action =
    actionRunCallback<ToggleGoalAction>(actionParametersOf(ItemId to goal.id, Done to !goal.done))

/**
 * One tap finishes a yes/no or a minutes habit and adds one to a count. A finished count or time opens
 * the app instead, because a stray tap should not wipe a number.
 */
internal fun log(item: HabitItem, day: DayView): Action {
    val amount = when {
        item.done && item.habit.kind == HabitKind.YES_NO -> 0
        item.done -> return actionStartActivity<MainActivity>()
        item.habit.kind == HabitKind.COUNT -> item.amount + 1
        else -> item.habit.target
    }
    return actionRunCallback<LogHabitAction>(
        actionParametersOf(ItemId to item.habit.id, Amount to amount, SeenDay to day.date.toEpochDay()),
    )
}
