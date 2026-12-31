package com.myday.app.data

import com.myday.app.domain.Goal
import com.myday.app.domain.GoalDay
import com.myday.app.domain.Habit
import com.myday.app.domain.HabitKind
import com.myday.app.domain.HabitLog
import com.myday.app.domain.SavedNote
import com.myday.app.domain.Task
import com.myday.app.domain.cleanTitle
import java.time.LocalDate

/** Something deleted, whole, so it can be put back as it was. */
sealed interface Deleted {
    val title: String

    data class OfTask(val task: Task) : Deleted {
        override val title get() = task.title
    }

    data class OfGoal(val goal: Goal, val days: List<GoalDay>) : Deleted {
        override val title get() = goal.title
    }

    data class OfNote(val note: SavedNote) : Deleted {
        override val title get() = note.title
    }

    data class OfHabit(val habit: Habit, val logs: List<HabitLog>) : Deleted {
        override val title get() = habit.title
    }
}

/** Tasks, daily goals and habits. Unknown ids are ignored: the item may just have been deleted elsewhere. */
class PlanRepository(private val store: Store, private val onHabitsChanged: suspend () -> Unit) {

    private suspend fun MyDayDatabase.nextPosition() = (plan().lastPosition() ?: 0) + 1

    // ---- Tasks ----

    suspend fun addTask(title: String, date: LocalDate, tomorrow: Boolean = false, important: Boolean = false) {
        val clean = cleanTitle(title) ?: return
        val today = date.toEpochDay()
        store.change {
            plan().save(
                Task(
                    clean, today,
                    plannedFor = (today + 1).takeIf { tomorrow }, important = important, position = nextPosition(),
                ),
            )
        }
    }

    private suspend fun editTask(id: String, change: (Task) -> Task) = store.change {
        plan().task(id)?.let { plan().save(change(it)) }
    }

    suspend fun setTaskDone(id: String, done: Boolean, date: LocalDate) =
        editTask(id) { it.copy(doneOn = date.toEpochDay().takeIf { done }) }

    suspend fun setImportant(id: String, important: Boolean) = editTask(id) { it.copy(important = important) }

    suspend fun planTask(id: String, day: LocalDate) = editTask(id) { it.copy(plannedFor = day.toEpochDay()) }

    suspend fun renameTask(id: String, title: String) {
        cleanTitle(title)?.let { clean -> editTask(id) { it.copy(title = clean) } }
    }

    suspend fun deleteTask(id: String): Deleted? = store.change {
        plan().task(id)?.let {
            plan().deleteTask(id)
            Deleted.OfTask(it)
        }
    }

    // ---- Goals ----

    suspend fun addGoal(title: String, date: LocalDate) {
        val clean = cleanTitle(title) ?: return
        store.change { plan().save(Goal(clean, date.toEpochDay(), position = nextPosition())) }
    }

    suspend fun setGoalDone(id: String, done: Boolean, date: LocalDate) = store.change {
        val day = date.toEpochDay()
        when {
            !done -> plan().deleteGoalDay(id, day)
            plan().goal(id) != null -> plan().addGoalDays(listOf(GoalDay(id, day)))
        }
    }

    suspend fun renameGoal(id: String, title: String) {
        val clean = cleanTitle(title) ?: return
        store.change { plan().goal(id)?.let { plan().save(it.copy(title = clean)) } }
    }

    suspend fun deleteGoal(id: String): Deleted? = store.change {
        plan().goal(id)?.let {
            val days = plan().daysOfGoal(id)
            plan().deleteGoal(id)
            Deleted.OfGoal(it, days)
        }
    }

    // ---- Habits ----

    /** Adds a new habit or saves changes to one. A changed target counts from [date] on, not for the past. */
    suspend fun saveHabit(habit: Habit, date: LocalDate) {
        val clean = habit.copy(
            title = cleanTitle(habit.title) ?: return,
            target = if (habit.kind == HabitKind.YES_NO) 1 else habit.target.coerceAtLeast(1),
            perWeek = habit.perWeek.coerceIn(1, 7),
        )
        store.change {
            val known = plan().habit(habit.id)
            plan().save(if (known == null) clean.copy(position = nextPosition()) else clean)
            plan().logsOfHabit(habit.id).firstOrNull { it.day == date.toEpochDay() }
                ?.let { plan().save(it.copy(target = clean.target)) }
        }
        onHabitsChanged()
    }

    /** Sets how much of a habit was done on a day, today or earlier. */
    suspend fun logHabit(id: String, amount: Int, date: LocalDate) {
        val day = date.toEpochDay()
        store.change(alsoDay = day) {
            val habit = plan().habit(id) ?: return@change
            if (amount <= 0) {
                plan().deleteLog(id, day)
            } else {
                val target = plan().logsOfHabit(id).firstOrNull { it.day == day }?.target ?: habit.target
                plan().save(HabitLog(id, day, amount, target))
            }
        }
    }

    suspend fun archiveHabit(id: String, archived: Boolean, date: LocalDate) {
        store.change {
            plan().habit(id)?.let { plan().save(it.copy(archivedOn = date.toEpochDay().takeIf { archived })) }
        }
        onHabitsChanged()
    }

    suspend fun deleteHabit(id: String): Deleted? = store.change {
        plan().habit(id)?.let {
            val logs = plan().logsOfHabit(id)
            plan().deleteHabit(id)
            Deleted.OfHabit(it, logs)
        }
    }.also { onHabitsChanged() }

    /** Undoes a delete, with the history and the place in the list. Does nothing if the item is already back. */
    suspend fun restore(deleted: Deleted) {
        store.change {
            when (deleted) {
                is Deleted.OfTask -> plan().addTasks(listOf(deleted.task))
                is Deleted.OfGoal -> {
                    plan().addGoals(listOf(deleted.goal))
                    plan().addGoalDays(deleted.days)
                }
                is Deleted.OfNote -> notes().addNotes(listOf(deleted.note))
                is Deleted.OfHabit -> {
                    plan().addHabits(listOf(deleted.habit))
                    plan().addHabitLogs(deleted.logs)
                }
            }
        }
        if (deleted is Deleted.OfHabit) onHabitsChanged()
    }
}
