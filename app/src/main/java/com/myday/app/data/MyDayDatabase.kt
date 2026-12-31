package com.myday.app.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import com.myday.app.domain.AppUsage
import com.myday.app.domain.DailyReport
import com.myday.app.domain.DailyUsage
import com.myday.app.domain.FocusSession
import com.myday.app.domain.Goal
import com.myday.app.domain.GoalDay
import com.myday.app.domain.Habit
import com.myday.app.domain.HabitLog
import com.myday.app.domain.SavedNote
import com.myday.app.domain.Task
import kotlinx.coroutines.flow.Flow

data class FocusDay(val day: Long, val millis: Long)

@Dao
interface PlanDao {
    /** Unfinished tasks and those finished on or after [since]. */
    @Query("SELECT * FROM tasks WHERE doneOn IS NULL OR doneOn >= :since ORDER BY position")
    fun tasks(since: Long): Flow<List<Task>>

    @Query("SELECT * FROM goals ORDER BY position")
    fun goals(): Flow<List<Goal>>

    @Query("SELECT * FROM goal_days")
    fun goalDays(): Flow<List<GoalDay>>

    @Query("SELECT * FROM habits ORDER BY position")
    fun habits(): Flow<List<Habit>>

    @Query("SELECT * FROM habit_logs")
    fun habitLogs(): Flow<List<HabitLog>>

    @Query("SELECT day, SUM(focusedMillis) AS millis FROM focus_sessions WHERE day >= :since GROUP BY day")
    fun focus(since: Long): Flow<List<FocusDay>>

    // The same again as single reads. Collecting a Flow inside a transaction could block on itself.
    @Query("SELECT * FROM tasks WHERE doneOn IS NULL OR doneOn >= :since ORDER BY position")
    suspend fun tasksNow(since: Long): List<Task>

    @Query("SELECT * FROM goals ORDER BY position")
    suspend fun goalsNow(): List<Goal>

    @Query("SELECT * FROM goal_days")
    suspend fun goalDaysNow(): List<GoalDay>

    @Query("SELECT * FROM habits ORDER BY position")
    suspend fun habitsNow(): List<Habit>

    @Query("SELECT * FROM habit_logs")
    suspend fun habitLogsNow(): List<HabitLog>

    @Query("SELECT day, SUM(focusedMillis) AS millis FROM focus_sessions WHERE day >= :since GROUP BY day")
    suspend fun focusNow(since: Long): List<FocusDay>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun task(id: String): Task?

    @Query("SELECT * FROM goals WHERE id = :id")
    suspend fun goal(id: String): Goal?

    @Query("SELECT * FROM goal_days WHERE goalId = :id")
    suspend fun daysOfGoal(id: String): List<GoalDay>

    @Query("SELECT * FROM habits WHERE id = :id")
    suspend fun habit(id: String): Habit?

    @Query("SELECT * FROM habit_logs WHERE habitId = :id ORDER BY day")
    suspend fun logsOfHabit(id: String): List<HabitLog>

    @Query("SELECT MAX(position) FROM (SELECT position FROM tasks UNION SELECT position FROM goals UNION SELECT position FROM habits)")
    suspend fun lastPosition(): Long?

    @Upsert suspend fun save(task: Task)
    @Upsert suspend fun save(goal: Goal)
    @Upsert suspend fun save(habit: Habit)
    @Upsert suspend fun save(log: HabitLog)

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addTasks(tasks: List<Task>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addGoals(goals: List<Goal>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addGoalDays(days: List<GoalDay>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addHabits(habits: List<Habit>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addHabitLogs(logs: List<HabitLog>)

    @Query("DELETE FROM tasks WHERE id = :id") suspend fun deleteTask(id: String)
    @Query("DELETE FROM goals WHERE id = :id") suspend fun deleteGoal(id: String)
    @Query("DELETE FROM habits WHERE id = :id") suspend fun deleteHabit(id: String)
    @Query("DELETE FROM goal_days WHERE goalId = :id AND day = :day") suspend fun deleteGoalDay(id: String, day: Long)
    @Query("DELETE FROM habit_logs WHERE habitId = :id AND day = :day") suspend fun deleteLog(id: String, day: Long)
}

@Dao
interface HistoryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addSessions(sessions: List<FocusSession>)

    @Query("SELECT * FROM focus_sessions ORDER BY startedAt DESC LIMIT :limit")
    fun recentSessions(limit: Int): Flow<List<FocusSession>>

    @Query("SELECT * FROM focus_sessions ORDER BY startedAt")
    suspend fun allSessions(): List<FocusSession>

    @Query("DELETE FROM focus_sessions WHERE id = :id") suspend fun deleteSession(id: String)

    @Query("SELECT * FROM daily_usage WHERE day BETWEEN :from AND :to ORDER BY day")
    fun usage(from: Long, to: Long): Flow<List<DailyUsage>>

    @Query("SELECT * FROM daily_usage") suspend fun allUsage(): List<DailyUsage>

    @Query("SELECT * FROM daily_usage WHERE day BETWEEN :from AND :to")
    suspend fun usageNow(from: Long, to: Long): List<DailyUsage>

    @Query("SELECT * FROM app_usage WHERE day = :day")
    suspend fun appsNow(day: Long): List<AppUsage>

    /** Each app's total over the days, longest first. */
    @Query(
        "SELECT :from AS day, app, MAX(name) AS name, SUM(millis) AS millis FROM app_usage " +
            "WHERE day BETWEEN :from AND :to GROUP BY app ORDER BY millis DESC LIMIT :limit",
    )
    fun topApps(from: Long, to: Long, limit: Int): Flow<List<AppUsage>>

    @Query("SELECT * FROM daily_reports WHERE day BETWEEN :from AND :to ORDER BY day")
    fun reports(from: Long, to: Long): Flow<List<DailyReport>>

    @Query("SELECT * FROM daily_reports")
    suspend fun allReports(): List<DailyReport>

    @Query("SELECT MAX(day) FROM daily_reports")
    suspend fun lastReportDay(): Long?

    @Upsert suspend fun saveUsage(usage: DailyUsage)
    @Upsert suspend fun saveApps(apps: List<AppUsage>)
    @Upsert suspend fun saveReports(reports: List<DailyReport>)

    @Query("SELECT * FROM app_usage") suspend fun allApps(): List<AppUsage>

    @Query("DELETE FROM daily_usage") suspend fun clearUsage()
    @Query("DELETE FROM app_usage") suspend fun clearApps()
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY editedAt DESC")
    fun notes(): Flow<List<SavedNote>>

    @Query("SELECT * FROM notes") suspend fun allNotes(): List<SavedNote>
    @Query("SELECT * FROM notes WHERE id = :id") suspend fun note(id: String): SavedNote?
    @Upsert suspend fun save(note: SavedNote)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addNotes(notes: List<SavedNote>)
    @Query("DELETE FROM notes WHERE id = :id") suspend fun delete(id: String)
}

@Database(
    entities = [
        Task::class, Goal::class, GoalDay::class, Habit::class, HabitLog::class, FocusSession::class,
        DailyUsage::class, AppUsage::class, DailyReport::class, SavedNote::class,
    ],
    version = 2,
    // 2: the notes table. Room derives the step from the two files in app/schemas.
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class MyDayDatabase : RoomDatabase() {
    abstract fun plan(): PlanDao
    abstract fun history(): HistoryDao
    abstract fun notes(): NoteDao

    companion object {
        const val NAME = "my_day.db"

        /**
         * There is deliberately no destructive fallback: a new version without its migration must fail in
         * the tests, not empty someone's phone. Add migrations above.
         */
        fun open(context: Context): MyDayDatabase =
            Room.databaseBuilder(context, MyDayDatabase::class.java, NAME).build()
    }
}
