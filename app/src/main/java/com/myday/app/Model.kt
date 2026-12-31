package com.myday.app

import java.time.LocalDate
import java.util.UUID
import kotlinx.serialization.Serializable

/*
 * Days are stored as epoch days. Nothing has to run at midnight for the data to be right:
 * a goal is ticked only if it was ticked *today*, and a task stays until the day it is done.
 */

@Serializable
data class Task(
    val title: String,
    val createdOn: Long,
    val doneOn: Long? = null,
    val id: String = UUID.randomUUID().toString(),
    /** Set only when the task was planned for a day other than the one it was created on. */
    val plannedFor: Long? = null,
    val important: Boolean = false,
) {
    val day: Long get() = plannedFor ?: createdOn
}

@Serializable
data class Goal(
    val title: String,
    /** Only in files from version 1, which kept the last day alone. See [AppData.upgraded]. */
    val doneOn: Long? = null,
    val id: String = UUID.randomUUID().toString(),
    val doneDays: Set<Long> = emptySet(),
)

/** One reading of the device counters. A null value means the device gave no answer. */
@Serializable
data class UsageSnapshot(
    val day: Long,
    val takenAtMillis: Long,
    val accessGranted: Boolean,
    val mobileBytes: Long? = null,
    val wifiBytes: Long? = null,
    val screenMillis: Long? = null,
)

@Serializable
enum class WidgetGlass { CLEAR, FROSTED, SOLID }

@Serializable
data class Settings(
    val mobileLimitBytes: Long? = null,
    val screenLimitMillis: Long? = null,
    val widgetGlass: WidgetGlass = WidgetGlass.FROSTED,
    val limitWarnings: Boolean = false,
)

@Serializable
data class AppData(
    val tasks: List<Task> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val usage: UsageSnapshot? = null,
    val refreshing: Boolean = false,
    val settings: Settings = Settings(),
    val warningMarks: List<WarningMark> = emptyList(),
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

/** What the app and the widget show for one particular day. */
data class DayView(
    val tasks: List<TaskItem>,
    val tomorrow: List<TaskItem>,
    val goals: List<GoalItem>,
    val usage: UsageSnapshot?,
    val refreshing: Boolean,
    val settings: Settings,
)

private const val MAX_TITLE = 200
private const val KEEP_GOAL_DAYS = 400

private fun cleanTitle(raw: String): String? =
    raw.trim().replace(Regex("\\s+"), " ").take(MAX_TITLE).ifEmpty { null }

fun AppData.upgraded(): AppData = copy(
    goals = goals.map { if (it.doneOn == null) it else it.copy(doneOn = null, doneDays = it.doneDays + it.doneOn) },
)

fun AppData.on(date: LocalDate): DayView {
    val today = date.toEpochDay()
    fun item(task: Task) =
        TaskItem(task.id, task.title, task.doneOn != null, task.day < today, task.important)
    // ">=": a task ticked just before the clock moved back a day must not vanish.
    val (later, now) = tasks.filter { it.doneOn == null || it.doneOn >= today }
        .partition { it.doneOn == null && it.day > today }
    return DayView(
        tasks = now.map(::item).sortedWith(compareBy({ it.done }, { !it.important })),
        tomorrow = later.map(::item).sortedBy { !it.important },
        goals = goals.map { goal ->
            GoalItem(
                id = goal.id,
                title = goal.title,
                done = today in goal.doneDays,
                streak = streak(goal.doneDays, today),
                week = (today - 6..today).map { it in goal.doneDays },
            )
        },
        // Yesterday's numbers must never be shown as today's.
        usage = usage?.let {
            if (it.day == today) it
            else it.copy(mobileBytes = null, wifiBytes = null, screenMillis = null)
        },
        refreshing = refreshing,
        settings = settings,
    )
}

/** Days in a row up to today. A day that is not over yet does not break the streak. */
fun streak(doneDays: Set<Long>, today: Long): Int {
    var day = if (today in doneDays) today else today - 1
    var count = 0
    while (day in doneDays) {
        count++
        day--
    }
    return count
}

fun AppData.addTask(
    title: String,
    date: LocalDate,
    tomorrow: Boolean = false,
    important: Boolean = false,
): AppData {
    val clean = cleanTitle(title) ?: return this
    val today = date.toEpochDay()
    return copy(
        tasks = tasks + Task(clean, today, plannedFor = (today + 1).takeIf { tomorrow }, important = important),
    )
}

fun AppData.addGoal(title: String): AppData =
    cleanTitle(title)?.let { copy(goals = goals + Goal(it)) } ?: this

private fun AppData.editTask(id: String, change: (Task) -> Task) =
    copy(tasks = tasks.map { if (it.id == id) change(it) else it })

private fun AppData.editGoal(id: String, change: (Goal) -> Goal) =
    copy(goals = goals.map { if (it.id == id) change(it) else it })

fun AppData.setTaskDone(id: String, done: Boolean, date: LocalDate): AppData =
    editTask(id) { it.copy(doneOn = date.toEpochDay().takeIf { done }) }

fun AppData.setGoalDone(id: String, done: Boolean, date: LocalDate): AppData {
    val today = date.toEpochDay()
    return editGoal(id) { goal ->
        val kept = goal.doneDays.filterTo(mutableSetOf()) { it > today - KEEP_GOAL_DAYS }
        goal.copy(doneDays = if (done) kept + today else kept - today)
    }
}

fun AppData.setImportant(id: String, important: Boolean): AppData = editTask(id) { it.copy(important = important) }

fun AppData.planTask(id: String, day: LocalDate): AppData = editTask(id) { it.copy(plannedFor = day.toEpochDay()) }

fun AppData.renameTask(id: String, title: String): AppData =
    cleanTitle(title)?.let { clean -> editTask(id) { it.copy(title = clean) } } ?: this

fun AppData.renameGoal(id: String, title: String): AppData =
    cleanTitle(title)?.let { clean -> editGoal(id) { it.copy(title = clean) } } ?: this

fun AppData.deleteTask(id: String): AppData = copy(tasks = tasks.filterNot { it.id == id })

fun AppData.deleteGoal(id: String): AppData = copy(goals = goals.filterNot { it.id == id })

/** Undoes a delete. Does nothing if the item is already back. */
fun AppData.restoreTask(task: Task, index: Int): AppData =
    if (tasks.any { it.id == task.id }) this
    else copy(tasks = tasks.toMutableList().apply { add(index.coerceIn(0, size), task) })

fun AppData.restoreGoal(goal: Goal, index: Int): AppData =
    if (goals.any { it.id == goal.id }) this
    else copy(goals = goals.toMutableList().apply { add(index.coerceIn(0, size), goal) })

/** Stores a reading and drops tasks finished on earlier days, which are never shown again. */
fun AppData.withUsage(snapshot: UsageSnapshot): AppData = copy(
    usage = snapshot,
    refreshing = false,
    tasks = tasks.filter { it.doneOn == null || it.doneOn >= snapshot.day },
)
