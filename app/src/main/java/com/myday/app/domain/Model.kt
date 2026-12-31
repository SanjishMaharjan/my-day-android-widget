package com.myday.app.domain

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID
import kotlinx.serialization.Serializable

/*
 * What My Day keeps. These classes are also the Room tables, so there is one description of each thing
 * and no copying between look-alikes.
 *
 * Days are stored as epoch days. Nothing has to run at midnight for the data to be right: a goal is
 * ticked only if it was ticked *today*, and a task stays until the day it is done.
 */

fun newId(): String = UUID.randomUUID().toString()

@Serializable
@Entity(tableName = "tasks", indices = [Index("doneOn")])
data class Task(
    val title: String,
    val createdOn: Long,
    val doneOn: Long? = null,
    @PrimaryKey val id: String = newId(),
    /** Set only when the task was planned for a day other than the one it was created on. */
    val plannedFor: Long? = null,
    val important: Boolean = false,
    val position: Long = 0,
) {
    val day: Long get() = plannedFor ?: createdOn
}

@Serializable
@Entity(tableName = "goals")
data class Goal(
    val title: String,
    val createdOn: Long,
    @PrimaryKey val id: String = newId(),
    val position: Long = 0,
)

@Serializable
@Entity(
    tableName = "goal_days",
    primaryKeys = ["goalId", "day"],
    foreignKeys = [
        ForeignKey(entity = Goal::class, parentColumns = ["id"], childColumns = ["goalId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("day")],
)
data class GoalDay(val goalId: String, val day: Long)

@Serializable
enum class HabitKind { YES_NO, COUNT, MINUTES }

@Serializable
enum class Repeat { DAILY, WEEKDAYS, WEEKLY }

@Serializable
@Entity(tableName = "habits")
data class Habit(
    val title: String,
    val createdOn: Long,
    @PrimaryKey val id: String = newId(),
    val kind: HabitKind = HabitKind.YES_NO,
    /** Times or minutes a day. Always 1 for [HabitKind.YES_NO]. */
    val target: Int = 1,
    val repeat: Repeat = Repeat.DAILY,
    /** For [Repeat.WEEKDAYS]: bit 0 is Monday, bit 6 is Sunday. */
    val weekdays: Int = 0,
    /** For [Repeat.WEEKLY]: how many days a week, on any days. */
    val perWeek: Int = 1,
    /** Minutes after midnight, or null for no reminder. */
    val reminderMinute: Int? = null,
    val archivedOn: Long? = null,
    val position: Long = 0,
)

/** One day of a habit. It keeps the [target] of that day, so raising the target later rewrites no history. */
@Serializable
@Entity(
    tableName = "habit_logs",
    primaryKeys = ["habitId", "day"],
    foreignKeys = [
        ForeignKey(entity = Habit::class, parentColumns = ["id"], childColumns = ["habitId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("day")],
)
data class HabitLog(val habitId: String, val day: Long, val amount: Int, val target: Int) {
    val done: Boolean get() = amount >= target
}

/** [taskTitle] is a copy, so the history stays readable after the task is deleted. */
@Serializable
@Entity(tableName = "focus_sessions", indices = [Index("day")])
data class FocusSession(
    @PrimaryKey val id: String,
    /** The day it was started on. */
    val day: Long,
    val startedAt: Long,
    val endedAt: Long,
    val plannedMillis: Long,
    val focusedMillis: Long,
    val completed: Boolean,
    val taskId: String? = null,
    val taskTitle: String? = null,
)

/** A null value means the device gave no answer for that day. */
@Serializable
@Entity(tableName = "daily_usage")
data class DailyUsage(
    @PrimaryKey val day: Long,
    val takenAtMillis: Long,
    val mobileBytes: Long? = null,
    val wifiBytes: Long? = null,
    val screenMillis: Long? = null,
)

@Serializable
@Entity(tableName = "app_usage", primaryKeys = ["day", "app"])
data class AppUsage(val day: Long, val app: String, val name: String, val millis: Long)

/** How a day went. Written while the day runs, so deleting something later does not rewrite the past. */
@Serializable
@Entity(tableName = "daily_reports")
data class DailyReport(
    @PrimaryKey val day: Long,
    val tasksDone: Int = 0,
    val tasksOpen: Int = 0,
    val goalsDone: Int = 0,
    val goalsAll: Int = 0,
    val habitsDone: Int = 0,
    val habitsDue: Int = 0,
    val focusMillis: Long = 0,
    /** The daily targets as they were set that day. */
    val taskTarget: Int? = null,
    val focusTargetMillis: Long? = null,
)

private const val MAX_TITLE = 200

fun cleanTitle(raw: String): String? =
    raw.trim().replace(Regex("\\s+"), " ").take(MAX_TITLE).ifEmpty { null }
