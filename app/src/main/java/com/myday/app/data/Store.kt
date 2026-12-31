package com.myday.app.data

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.room.withTransaction
import com.myday.app.domain.DailyReport
import com.myday.app.domain.DayView
import com.myday.app.domain.Goal
import com.myday.app.domain.GoalDay
import com.myday.app.domain.Habit
import com.myday.app.domain.HabitLog
import com.myday.app.domain.Plan
import com.myday.app.domain.Settings
import com.myday.app.domain.Task
import com.myday.app.domain.UsageSnapshot
import com.myday.app.domain.goalItems
import com.myday.app.domain.habitItems
import com.myday.app.domain.reportFor
import com.myday.app.domain.taskItems
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The one door to the saved data. The repositories read and write through it, which gives every change
 * the same three things: old data is imported first, the daily report follows, and the widgets redraw.
 */
class Store(
    val db: MyDayDatabase,
    val state: DataStore<SavedState>,
    private val redrawWidgets: suspend () -> Unit,
) {
    private val importing = Mutex()
    private var ready = false

    val weekStart: DayOfWeek get() = WeekFields.of(Locale.getDefault()).firstDayOfWeek

    suspend fun ready() = importing.withLock {
        if (ready) return@withLock
        val saved = state.data.first()
        if (saved.hasOldData) {
            db.withTransaction { db.importOldData(saved, LocalDate.now().toEpochDay()) }
            state.updateData { it.copy(oldTasks = emptyList(), oldGoals = emptyList(), oldUsage = null) }
            Log.i("MyDay", "Moved ${saved.oldTasks.size} tasks and ${saved.oldGoals.size} goals into the database")
        }
        ready = true
    }

    fun <T> read(source: () -> Flow<T>): Flow<T> = flow {
        ready()
        emitAll(source())
    }.flowOn(Dispatchers.Default)

    /** Runs [block] in one transaction. [alsoDay] is a past day it touches, whose report must follow too. */
    suspend fun <T> change(alsoDay: Long? = null, block: suspend MyDayDatabase.() -> T): T {
        ready()
        val result = db.withTransaction {
            // The days before today are closed first, so that they keep what this change may delete.
            if ((db.history().lastReportDay() ?: Long.MAX_VALUE) < LocalDate.now().toEpochDay()) updateReports(null)
            db.block().also { updateReports(alsoDay) }
        }
        redrawWidgets()
        return result
    }

    suspend fun changeState(change: (SavedState) -> SavedState): SavedState {
        ready()
        return state.updateData { change(it) }.also { redrawWidgets() }
    }

    suspend fun settings(): Settings = state.data.first().settings

    suspend fun changeSettings(change: (Settings) -> Settings) {
        ready()
        state.updateData { it.copy(settings = change(it.settings)) }
        change { } // Today's report holds the daily targets.
    }

    /**
     * Writes the reports from the last one up to today. Days on which My Day never ran are filled in from
     * the data, which is known: nothing can be ticked without it. Days before the first use stay missing.
     */
    private suspend fun updateReports(alsoDay: Long?) {
        val today = LocalDate.now().toEpochDay()
        val from = (db.history().lastReportDay() ?: today).coerceIn(today - MAX_GAP_DAYS, today)
        val days = (from..today).toSet() + setOfNotNull(alsoDay)
        val plan = planNow(days.min())
        val settings = settings()
        db.history().saveReports(days.map { plan.reportFor(it, settings, weekStart) })
    }

    /** Tasks finished before [since] are left out, and so is focus time before it. */
    fun plan(since: Long): Flow<Plan> {
        val dao = db.plan()
        return combine(
            combine(dao.tasks(since), dao.goals(), dao.goalDays(), ::Triple),
            dao.habits(),
            dao.habitLogs(),
            dao.focus(since),
        ) { (tasks, goals, days), habits, logs, focus -> planOf(tasks, goals, days, habits, logs, focus) }
    }

    suspend fun planNow(since: Long): Plan {
        ready()
        return with(db.plan()) {
            planOf(tasksNow(since), goalsNow(), goalDaysNow(), habitsNow(), habitLogsNow(), focusNow(since))
        }
    }

    private fun planOf(
        tasks: List<Task>,
        goals: List<Goal>,
        goalDays: List<GoalDay>,
        habits: List<Habit>,
        logs: List<HabitLog>,
        focus: List<FocusDay>,
    ) = Plan(
        tasks = tasks,
        goals = goals,
        goalDays = goalDays.groupBy({ it.goalId }, { it.day }).mapValues { it.value.toSet() },
        habits = habits,
        habitLogs = logs.groupBy { it.habitId },
        focus = focus.associate { it.day to it.millis },
    )

    /** What to show now. Every refresh asks for the date again, so one after midnight moves to the new day. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val today: Flow<DayView> = read {
        state.data.map { LocalDate.now() }.distinctUntilChanged().flatMapLatest(::day)
    }

    fun day(date: LocalDate): Flow<DayView> {
        val today = date.toEpochDay()
        return combine(plan(today), db.history().usage(today, today), state.data) { plan, usage, saved ->
            val (now, tomorrow) = plan.taskItems(today)
            DayView(
                date = date,
                tasks = now,
                tomorrow = tomorrow,
                goals = plan.goalItems(today),
                habits = plan.habitItems(today, weekStart),
                usage = saved.lastReading?.let { reading ->
                    val counts = usage.firstOrNull().takeIf { reading.accessGranted }
                    UsageSnapshot(
                        reading.takenAtMillis, reading.accessGranted,
                        counts?.mobileBytes, counts?.wifiBytes, counts?.screenMillis,
                    )
                },
                refreshing = saved.refreshing,
                report = plan.reportFor(today, saved.settings, weekStart),
                timer = saved.timer,
                settings = saved.settings,
            )
        }.distinctUntilChanged()
    }

    fun reports(days: LongRange): Flow<List<DailyReport>> = read { db.history().reports(days.first, days.last) }

    private companion object {
        const val MAX_GAP_DAYS = 400L
    }
}
