package com.myday.app.data

import androidx.room.withTransaction
import com.myday.app.domain.AppUsage
import com.myday.app.domain.DailyReport
import com.myday.app.domain.DailyUsage
import com.myday.app.domain.FocusSession
import com.myday.app.domain.Goal
import com.myday.app.domain.GoalDay
import com.myday.app.domain.Habit
import com.myday.app.domain.HabitLog
import com.myday.app.domain.SavedNote
import com.myday.app.domain.Settings
import com.myday.app.domain.Task
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Everything the user has, in one file that they save and keep themselves. */
@Serializable
data class Backup(
    val format: Int,
    val settings: Settings = Settings(),
    val tasks: List<Task> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val goalDays: List<GoalDay> = emptyList(),
    val habits: List<Habit> = emptyList(),
    val habitLogs: List<HabitLog> = emptyList(),
    val focusSessions: List<FocusSession> = emptyList(),
    val usage: List<DailyUsage> = emptyList(),
    val apps: List<AppUsage> = emptyList(),
    val reports: List<DailyReport> = emptyList(),
    val notes: List<SavedNote> = emptyList(),
)

class DataManager(private val store: Store, private val onReplaced: suspend () -> Unit) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun export(): String {
        store.ready()
        val db = store.db
        val settings = store.settings()
        val backup = db.withTransaction {
            Backup(
                format = FORMAT,
                settings = settings,
                tasks = db.plan().tasksNow(0),
                goals = db.plan().goalsNow(),
                goalDays = db.plan().goalDaysNow(),
                habits = db.plan().habitsNow(),
                habitLogs = db.plan().habitLogsNow(),
                focusSessions = db.history().allSessions(),
                usage = db.history().allUsage(),
                apps = db.history().allApps(),
                reports = db.history().allReports(),
                notes = db.notes().allNotes(),
            )
        }
        return json.encodeToString(Backup.serializer(), backup)
    }

    /** Replaces everything with [text], or throws without having changed anything. */
    suspend fun restore(text: String) {
        val backup = json.decodeFromString(Backup.serializer(), text)
        require(backup.format in 1..FORMAT) { "Made by a newer version of My Day" }
        store.ready()
        store.db.withTransaction {
            clearRows()
            with(store.db.plan()) {
                addTasks(backup.tasks)
                addGoals(backup.goals)
                addGoalDays(backup.goalDays)
                addHabits(backup.habits)
                addHabitLogs(backup.habitLogs)
            }
            with(store.db.history()) {
                addSessions(backup.focusSessions)
                backup.usage.forEach { saveUsage(it) }
                saveApps(backup.apps)
                saveReports(backup.reports)
            }
            store.db.notes().addNotes(backup.notes)
        }
        store.changeState { SavedState(settings = backup.settings, lastReading = it.lastReading) }
        store.change { }
        onReplaced()
    }

    /** Deletes everything, the settings included. */
    suspend fun deleteAll() {
        store.ready()
        store.db.withTransaction { clearRows() }
        store.changeState { SavedState() }
        onReplaced()
    }

    // Not clearAllTables(): that cannot be part of a transaction. Days and logs go with their goal or habit.
    private fun clearRows() {
        val sql = store.db.openHelper.writableDatabase
        for (table in listOf("tasks", "goals", "habits", "focus_sessions", "daily_usage", "app_usage", "daily_reports", "notes")) {
            sql.execSQL("DELETE FROM $table")
        }
    }

    private companion object {
        // 2: notes. Older versions refuse such a file rather than drop the notes unseen.
        const val FORMAT = 2
    }
}
