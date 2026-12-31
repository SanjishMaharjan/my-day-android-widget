package com.myday.app.domain

import java.time.DayOfWeek
import java.time.LocalDate

/** Today's counters. A null value means the device gave no answer. */
data class UsageSnapshot(
    val takenAtMillis: Long,
    val accessGranted: Boolean,
    val mobileBytes: Long? = null,
    val wifiBytes: Long? = null,
    val screenMillis: Long? = null,
)

data class TaskItem(
    val id: String,
    val title: String,
    val done: Boolean,
    val carriedOver: Boolean,
    val important: Boolean,
)

/** [week] is the last seven days, oldest first, ending today. */
data class GoalItem(val id: String, val title: String, val done: Boolean, val streak: Int, val week: List<Boolean>)

/** [weekDone] counts the days done in the current calendar week. */
data class HabitItem(val habit: Habit, val amount: Int, val done: Boolean, val streak: Int, val weekDone: Int)

/** Everything the app and the widgets show for one particular day. */
data class DayView(
    val date: LocalDate,
    val tasks: List<TaskItem>,
    val tomorrow: List<TaskItem>,
    val goals: List<GoalItem>,
    val habits: List<HabitItem>,
    val usage: UsageSnapshot?,
    val refreshing: Boolean,
    val report: DailyReport,
    val timer: TimerState,
    val settings: Settings,
)

/** The user's items around a day, as they are stored. */
data class Plan(
    val tasks: List<Task> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val goalDays: Map<String, Set<Long>> = emptyMap(),
    val habits: List<Habit> = emptyList(),
    val habitLogs: Map<String, List<HabitLog>> = emptyMap(),
    /** Focus time by day. */
    val focus: Map<Long, Long> = emptyMap(),
) {
    fun habitDays(id: String): Set<Long> =
        habitLogs[id].orEmpty().filter { it.done }.mapTo(mutableSetOf()) { it.day }
}

fun Plan.taskItems(today: Long): Pair<List<TaskItem>, List<TaskItem>> {
    fun item(task: Task) = TaskItem(task.id, task.title, task.doneOn != null, task.day < today, task.important)
    // ">=": a task ticked just before the clock moved back a day must not vanish.
    val (later, now) = tasks.filter { it.doneOn == null || it.doneOn >= today }
        .partition { it.doneOn == null && it.day > today }
    return now.map(::item).sortedWith(compareBy({ it.done }, { !it.important })) to
        later.map(::item).sortedBy { !it.important }
}

fun Plan.goalItems(today: Long): List<GoalItem> = goals.map { goal ->
    val days = goalDays[goal.id].orEmpty()
    GoalItem(goal.id, goal.title, today in days, dayStreak(days, today), (today - 6..today).map { it in days })
}

/**
 * The habits to show on [today]: those planned for it, unfinished first. One that is done often enough
 * this week has the rest of the week off.
 */
fun Plan.habitItems(today: Long, weekStart: DayOfWeek): List<HabitItem> = habits
    .filter { it.archivedOn == null && it.plannedOn(today) }
    .map { habitItem(it, today, weekStart) }
    .filter { it.done || it.habit.repeat != Repeat.WEEKLY || it.weekDone < it.habit.perWeek }
    .sortedBy { it.done }

fun Plan.habitItem(habit: Habit, today: Long, weekStart: DayOfWeek): HabitItem {
    val days = habitDays(habit.id)
    val amount = habitLogs[habit.id].orEmpty().firstOrNull { it.day == today }?.amount ?: 0
    val monday = weekOf(today, weekStart)
    return HabitItem(
        habit = habit,
        amount = amount,
        done = today in days,
        streak = habit.streaks(days, today, weekStart).current,
        weekDone = days.count { it in monday..monday + 6 },
    )
}

/** Days in a row up to today. A day that is not over yet does not break the streak. */
fun dayStreak(doneDays: Set<Long>, today: Long): Int {
    var day = if (today in doneDays) today else today - 1
    var count = 0
    while (day in doneDays) {
        count++
        day--
    }
    return count
}
