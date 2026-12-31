package com.myday.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.myday.app.AppContainer
import com.myday.app.data.Deleted
import com.myday.app.domain.AppUsage
import com.myday.app.domain.DailyUsage
import com.myday.app.domain.DayRecord
import com.myday.app.domain.DayView
import com.myday.app.domain.FocusSession
import com.myday.app.domain.Habit
import com.myday.app.domain.HabitItem
import com.myday.app.domain.HabitLog
import com.myday.app.domain.Metric
import com.myday.app.domain.SavedNote
import com.myday.app.domain.Share
import com.myday.app.domain.Span
import com.myday.app.domain.Streaks
import com.myday.app.domain.TimerStatus
import com.myday.app.domain.habitItem
import com.myday.app.domain.share
import com.myday.app.domain.spanDays
import com.myday.app.domain.streaks
import com.myday.app.myDay
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Off the main thread, so that saving never holds up drawing, and one at a time, in the order of the taps. */
private val changes = Dispatchers.Default.limitedParallelism(1)

abstract class MyDayViewModel(protected val app: AppContainer) : ViewModel() {
    /** Nothing is read while no screen is looking. The pause covers a turn of the phone. */
    protected fun <T> Flow<T>.state(initial: T): StateFlow<T> =
        flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    /** Runs a change. It finishes even if the user leaves the app meanwhile. */
    fun act(change: suspend AppContainer.() -> Unit) {
        app.scope.launch(changes) { app.change() }
    }

    /** The date, moving on at midnight while the app stays open. */
    protected val date: Flow<LocalDate> = clock().map { it.toLocalDate() }.distinctUntilChanged()
}

private fun clock(): Flow<LocalDateTime> = flow {
    while (true) {
        val now = LocalDateTime.now()
        emit(now)
        delay(60_000L - now.second * 1000L - now.nano / 1_000_000)
    }
}

@Composable
inline fun <reified T : ViewModel> myDayViewModel(crossinline create: (AppContainer) -> T): T {
    val app = LocalContext.current.myDay
    return viewModel { create(app) }
}

/** What every screen needs: the day itself, the time, and undo. */
@OptIn(ExperimentalCoroutinesApi::class)
class DayViewModel(app: AppContainer) : MyDayViewModel(app) {
    val now: StateFlow<LocalDateTime> = clock().state(LocalDateTime.now())

    val day: StateFlow<DayView?> = date
        .flatMapLatest { date -> app.store.read { app.store.day(date) } }
        .state(null)

    private val deletions = Channel<Deleted>(Channel.BUFFERED)
    val deleted: Flow<Deleted> = deletions.receiveAsFlow()

    fun delete(remove: suspend AppContainer.() -> Deleted?) = act { remove()?.let { deletions.send(it) } }
}

data class HabitDetails(
    val item: HabitItem,
    val streaks: Streaks,
    val thisWeek: Share,
    val lastMonth: Share,
    val totalDays: Int,
    /** By day. */
    val logs: Map<Long, HabitLog>,
)

@OptIn(ExperimentalCoroutinesApi::class)
class HabitsViewModel(app: AppContainer) : MyDayViewModel(app) {
    val weekStart get() = app.store.weekStart

    val habits: StateFlow<List<HabitDetails>?> = date.flatMapLatest { date ->
        val today = date.toEpochDay()
        app.store.read { app.store.plan(today) }.map { plan ->
            plan.habits.map { habit ->
                val days = plan.habitDays(habit.id)
                val end = habit.archivedOn ?: today
                HabitDetails(
                    item = plan.habitItem(habit, today, weekStart),
                    streaks = habit.streaks(days, end, weekStart),
                    thisWeek = habit.share(spanDays(Span.WEEK, date, 0, weekStart).first..today, days, weekStart),
                    lastMonth = habit.share(today - 29..today, days, weekStart),
                    totalDays = days.size,
                    logs = plan.habitLogs[habit.id].orEmpty().associateBy { it.day },
                )
            }
        }
    }.state(null)

    fun save(habit: Habit) = act { plan.saveHabit(habit, LocalDate.now()) }
}

class NotesViewModel(app: AppContainer) : MyDayViewModel(app) {
    val notes: StateFlow<List<SavedNote>?> = app.notes.all.state(null)
}

data class FocusStats(val today: Long, val week: Long, val days: List<Pair<LocalDate, Long>>)

@OptIn(ExperimentalCoroutinesApi::class)
class FocusViewModel(app: AppContainer) : MyDayViewModel(app) {
    val sessions: StateFlow<List<FocusSession>> = app.focus.recent.state(emptyList())

    val stats: StateFlow<FocusStats?> = date.flatMapLatest { date ->
        val today = date.toEpochDay()
        app.store.read { app.store.plan(today - 6) }.map { plan ->
            val days = (6L downTo 0L).map { back -> date.minusDays(back) to (plan.focus[today - back] ?: 0L) }
            val week = spanDays(Span.WEEK, date, 0, app.store.weekStart)
            FocusStats(days.last().second, days.filter { it.first.toEpochDay() in week }.sumOf { it.second }, days)
        }
    }.state(null)

    /** Time left, once a second and only while it is on screen. */
    fun left(day: DayView): Flow<Long> = flow {
        do {
            val left = day.timer.left(app.focus.now())
            emit(left)
            if (left == 0L) app.focus.settle()
            // To the next full second, so no number is skipped.
            delay(left % 1000 + 1)
        } while (day.timer.status == TimerStatus.RUNNING && left > 0)
    }
}

data class ReportView(
    val span: Span,
    val back: Int,
    val metric: Metric,
    val today: LocalDate,
    /** Every day of the span, also those still to come. */
    val days: List<DayRecord>,
    val before: List<DayRecord>,
    val apps: List<AppUsage>,
)

data class ReportChoice(val span: Span = Span.WEEK, val back: Int = 0, val metric: Metric = Metric.SCORE)

@OptIn(ExperimentalCoroutinesApi::class)
class ReportsViewModel(app: AppContainer) : MyDayViewModel(app) {
    val weekStart get() = app.store.weekStart
    private val choice = MutableStateFlow(ReportChoice())

    fun choose(change: (ReportChoice) -> ReportChoice) = choice.update(change)

    val report: StateFlow<ReportView?> = combine(date, choice, ::Pair).flatMapLatest { (today, choice) ->
        val now = spanDays(choice.span, today, choice.back, weekStart)
        val before = spanDays(choice.span, today, choice.back + 1, weekStart)
        val all = before.first..now.last
        combine(app.store.reports(all), app.usage.days(all), app.usage.topApps(now)) { reports, usage, apps ->
            val report = reports.associateBy { it.day }
            val counts = usage.associateBy { it.day }
            fun records(days: LongRange) = days.map { DayRecord(it, report[it], counts[it]) }
            ReportView(choice.span, choice.back, choice.metric, today, records(now), records(before), apps)
        }
    }.state(null)
}

data class UsageWeek(val days: List<DailyUsage>, val picked: Long, val apps: List<AppUsage>)

@OptIn(ExperimentalCoroutinesApi::class)
class UsageViewModel(app: AppContainer) : MyDayViewModel(app) {
    /** Null follows today. */
    private val picked = MutableStateFlow<Long?>(null)

    fun pick(day: Long) {
        picked.value = day.takeIf { it != LocalDate.now().toEpochDay() }
    }

    val week: StateFlow<UsageWeek?> = combine(date, picked, ::Pair).flatMapLatest { (date, picked) ->
        val today = date.toEpochDay()
        val shown = picked?.takeIf { it in today - 6..today } ?: today
        combine(app.usage.days(today - 6..today), app.usage.topApps(shown..shown, 8)) { usage, apps ->
            val known = usage.associateBy { it.day }
            UsageWeek((today - 6..today).map { known[it] ?: DailyUsage(it, 0) }, shown, apps)
        }
    }.state(null)
}
