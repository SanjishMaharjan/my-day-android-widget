package com.myday.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myday.app.R
import com.myday.app.design.CalendarLegend
import com.myday.app.design.Choice
import com.myday.app.design.Day
import com.myday.app.design.GlassField
import com.myday.app.design.GlassIconButton
import com.myday.app.design.MonthCalendar
import com.myday.app.design.Note
import com.myday.app.design.Pane
import com.myday.app.design.PaneTitle
import com.myday.app.design.PrimaryButton
import com.myday.app.design.QuietButton
import com.myday.app.design.Reading
import com.myday.app.design.Shape
import com.myday.app.design.Space
import com.myday.app.design.ToggleChip
import com.myday.app.design.Type
import com.myday.app.domain.Habit
import com.myday.app.domain.HabitKind
import com.myday.app.domain.HabitLog
import com.myday.app.domain.Repeat
import com.myday.app.domain.Share
import com.myday.app.domain.plannedOn
import com.myday.app.domain.weekdayBit
import com.myday.app.platform.Notifier
import com.myday.app.streakText
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json

/** Every habit, the archived ones last. */
@Composable
fun HabitsPage(vm: HabitsViewModel, padding: PaddingValues, onOpen: (Page) -> Unit, onBack: () -> Unit) {
    val habits by vm.habits.collectAsStateWithLifecycle()
    val (archived, active) = habits.orEmpty().partition { it.item.habit.archivedOn != null }
    Panes(rememberLazyStaggeredGridState(), padding) {
        item(span = StaggeredGridItemSpan.FullLine) { ScreenTitle(stringResource(R.string.habits), onBack = onBack) }
        item(span = StaggeredGridItemSpan.FullLine) {
            PrimaryButton(stringResource(R.string.new_habit), { onOpen(Page.EditHabit(null)) })
        }
        if (habits != null && active.isEmpty()) {
            item { Pane { Reading(stringResource(R.string.habits_empty)) } }
        }
        for (details in active) item(key = details.item.habit.id) {
            Pane {
                HabitRow(
                    details.item,
                    { amount -> vm.act { plan.logHabit(details.item.habit.id, amount, LocalDate.now()) } },
                    { onOpen(Page.Habit(details.item.habit.id)) },
                )
            }
        }
        if (archived.isNotEmpty()) {
            item(key = "archived") {
                Pane {
                    PaneTitle(stringResource(R.string.archived))
                    for (details in archived) {
                        val habit = details.item.habit
                        Text(
                            habit.title,
                            Modifier
                                .fillMaxWidth()
                                .clip(Shape.tile)
                                .clickable { onOpen(Page.Habit(habit.id)) }
                                .padding(vertical = Space.m),
                            style = Type.body,
                            color = Day.colors.ink,
                        )
                    }
                }
            }
        }
    }
}

/** One habit: how it is going, its calendar and its history. */
@Composable
fun HabitPage(
    id: String,
    vm: HabitsViewModel,
    days: DayViewModel,
    padding: PaddingValues,
    onOpen: (Page) -> Unit,
    onBack: () -> Unit,
) {
    val habits by vm.habits.collectAsStateWithLifecycle()
    val details = habits?.firstOrNull { it.item.habit.id == id } ?: return
    val habit = details.item.habit
    val archived = habit.archivedOn != null

    Panes(rememberLazyStaggeredGridState(), padding) {
        item(span = StaggeredGridItemSpan.FullLine) {
            Column {
                ScreenTitle(habit.title, onBack = onBack)
                val plan = listOfNotNull(
                    targetText(habit),
                    // It follows the target in the same sentence.
                    scheduleText(habit).let { if (habit.repeat == Repeat.DAILY && targetText(habit) != null) it.lowercase() else it },
                    habit.reminderMinute?.let { stringResource(R.string.reminder_at, timeText(LocalContext.current, it)) },
                    stringResource(R.string.archived).takeIf { archived },
                )
                Reading(plan.joinToString(", "), Modifier.padding(start = Space.xs), Day.colors.ink)
            }
        }
        item(key = "numbers") {
            Pane {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.l)) {
                    Figure("${details.streaks.current}", stringResource(R.string.current_streak))
                    Figure("${details.streaks.longest}", stringResource(R.string.longest_streak))
                    Figure("${details.totalDays}", stringResource(R.string.days_done))
                }
                Row(Modifier.padding(top = Space.l), horizontalArrangement = Arrangement.spacedBy(Space.l)) {
                    Figure(
                        details.thisWeek.let { if (it.all == 0) stringResource(R.string.no_value) else stringResource(R.string.count_done, it.done, it.all) },
                        stringResource(R.string.this_week),
                    )
                    Figure(percent(details.lastMonth), stringResource(R.string.last_30_days))
                    Figure(null, "")
                }
                Note(stringResource(streakHelp(habit.repeat)), Modifier.padding(top = Space.m))
            }
        }
        item(key = "calendar") { HabitCalendar(details, vm) }
        item(key = "history") { History(details.logs.values.sortedByDescending { it.day }.take(14), habit) }
        item(key = "actions") {
            Pane {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                    QuietButton(stringResource(R.string.edit_habit), { onOpen(Page.EditHabit(id)) })
                    QuietButton(
                        stringResource(if (archived) R.string.unarchive else R.string.archive),
                        { vm.act { plan.archiveHabit(id, !archived, LocalDate.now()) } },
                    )
                    Note(stringResource(R.string.archive_help))
                    QuietButton(
                        stringResource(R.string.delete_habit),
                        {
                            days.delete { plan.deleteHabit(id) }
                            onBack()
                        },
                    )
                }
            }
        }
    }
}

private fun streakHelp(repeat: Repeat): Int = when (repeat) {
    Repeat.DAILY -> R.string.streak_help_daily
    Repeat.WEEKDAYS -> R.string.streak_help_weekdays
    Repeat.WEEKLY -> R.string.streak_help_weekly
}

@Composable
fun percent(share: Share): String = percent(share.fraction)

@Composable
fun percent(share: Double?): String =
    if (share == null) stringResource(R.string.no_value) else stringResource(R.string.percent, (share * 100).roundToInt())

@Composable
fun RowScope.Figure(value: String?, label: String) = Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
    if (value != null) Text(value, style = Type.figureSmall, color = Day.colors.ink, maxLines = 1)
    Note(label)
}

@Composable
private fun HabitCalendar(details: HabitDetails, vm: HabitsViewModel) {
    val locale = LocalConfiguration.current.locales[0]
    val today = LocalDate.now()
    var back by rememberSaveable { mutableStateOf(0) }
    var editing by remember { mutableStateOf<LocalDate?>(null) }
    val month = today.withDayOfMonth(1).minusMonths(back.toLong())
    val habit = details.item.habit
    val restDay = stringResource(R.string.rest_day)
    val nothing = stringResource(R.string.not_done)
    val dates = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    val first = minOf(habit.createdOn, details.logs.keys.minOrNull() ?: habit.createdOn)

    Pane {
        MonthSwitcher(
            month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)),
            onEarlier = { back += 1 },
            onLater = if (back > 0) ({ back -= 1 }) else null,
        )
        MonthCalendar(
            month = month,
            weekStart = vm.weekStart,
            today = today,
            share = { date ->
                val day = date.toEpochDay()
                val log = details.logs[day]
                when {
                    log != null -> log.amount.toFloat() / log.target
                    // Rest days, and days before the habit existed, are not failures.
                    day < first || !habit.plannedOn(day) -> null
                    else -> 0f
                }
            },
            spoken = { date ->
                val log = details.logs[date.toEpochDay()]
                val state = when {
                    log != null -> "${log.amount}/${log.target}"
                    !habit.plannedOn(date.toEpochDay()) -> restDay
                    else -> nothing
                }
                "${date.format(dates)}, $state"
            },
            onPick = { editing = it },
        )
        CalendarLegend(stringResource(R.string.not_done), stringResource(R.string.done), Modifier.padding(top = Space.m))
        Note(stringResource(R.string.calendar_help), Modifier.padding(top = Space.s))
    }
    editing?.let { date ->
        val log = details.logs[date.toEpochDay()]
        fun set(amount: Int) = vm.act { plan.logHabit(habit.id, amount, date) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(date.format(dates)) },
            text = {
                if (habit.kind == HabitKind.YES_NO) {
                    SwitchRow(stringResource(R.string.done), log != null, { set(if (it) 1 else 0) })
                } else {
                    val step = if (habit.kind == HabitKind.MINUTES) MINUTE_STEP else 1
                    val target = log?.target ?: habit.target
                    AmountRow(log?.amount ?: 0, step, "${log?.amount ?: 0}/$target", habit.title, ::set)
                }
            },
            confirmButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.close)) } },
            shape = Shape.pane,
        )
    }
}

@Composable
private fun AmountRow(amount: Int, step: Int, text: String, name: String, onChange: (Int) -> Unit, least: Int = 0) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = Type.figureSmall, color = Day.colors.ink)
        GlassIconButton(
            R.drawable.ic_remove, stringResource(R.string.less_of, name),
            { onChange((amount - step).coerceAtLeast(least)) }, enabled = amount > least,
        )
        GlassIconButton(R.drawable.ic_add, stringResource(R.string.more_of, name), { onChange(amount + step) })
    }

/** [onLater] is null at the newest one. */
@Composable
fun MonthSwitcher(name: String, onEarlier: () -> Unit, onLater: (() -> Unit)?) = PaneTitle(name) {
    GlassIconButton(R.drawable.ic_back, stringResource(R.string.earlier), onEarlier)
    GlassIconButton(
        R.drawable.ic_next, stringResource(R.string.later), { onLater?.invoke() },
        enabled = onLater != null, tint = if (onLater == null) Day.colors.track else Day.colors.ink,
    )
}

@Composable
private fun History(logs: List<HabitLog>, habit: Habit) = Pane {
    val locale = LocalConfiguration.current.locales[0]
    PaneTitle(stringResource(R.string.history))
    if (logs.isEmpty()) Reading(stringResource(R.string.no_history), Modifier.padding(top = Space.xs))
    for (log in logs) {
        Row(Modifier.fillMaxWidth().padding(top = Space.m).semantics(mergeDescendants = true) {}) {
            Text(
                LocalDate.ofEpochDay(log.day).format(DateTimeFormatter.ofPattern("EEE d MMM", locale)),
                Modifier.weight(1f), style = Type.body, color = Day.colors.ink,
            )
            Text(
                when (habit.kind) {
                    HabitKind.YES_NO -> stringResource(R.string.done)
                    HabitKind.COUNT -> stringResource(R.string.count_done, log.amount, log.target)
                    HabitKind.MINUTES -> stringResource(R.string.minutes_done, log.amount, log.target)
                },
                style = Type.label,
                color = if (log.done) Day.colors.accent else Day.colors.inkMuted,
            )
        }
    }
}

// The half-filled form survives a turn of the phone and the app being cleared from memory.
private val HabitSaver = Saver<Habit, String>(
    save = { Json.encodeToString(Habit.serializer(), it) },
    restore = { Json.decodeFromString(Habit.serializer(), it) },
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditHabitPage(id: String?, vm: HabitsViewModel, padding: PaddingValues, onBack: () -> Unit) {
    val habits by vm.habits.collectAsStateWithLifecycle()
    val known = habits?.firstOrNull { it.item.habit.id == id }?.item?.habit
    if (id != null && known == null) return
    var habit by rememberSaveable(stateSaver = HabitSaver) {
        mutableStateOf(known ?: Habit("", LocalDate.now().toEpochDay(), weekdays = 0b0011111))
    }
    var picking by remember { mutableStateOf(false) }
    val reminders = rememberNotificationAccess(Notifier.HABITS)
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val complete = habit.title.isNotBlank() && (habit.repeat != Repeat.WEEKDAYS || habit.weekdays != 0)
    fun save() {
        if (!complete) return
        vm.save(habit)
        onBack()
    }

    Panes(rememberLazyStaggeredGridState(), padding) {
        item(span = StaggeredGridItemSpan.FullLine) {
            ScreenTitle(stringResource(if (id == null) R.string.new_habit else R.string.edit_habit), onBack = onBack)
        }
        item {
            Pane {
                PaneTitle(stringResource(R.string.habit_what))
                GlassField(
                    habit.title, { habit = habit.copy(title = it) }, stringResource(R.string.habit_name), {},
                    Modifier.padding(vertical = Space.m),
                )
                Choice(
                    listOf(
                        HabitKind.YES_NO to stringResource(R.string.kind_yes_no),
                        HabitKind.COUNT to stringResource(R.string.kind_count),
                        HabitKind.MINUTES to stringResource(R.string.kind_minutes),
                    ),
                    habit.kind,
                    { kind ->
                        val target = when (kind) {
                            HabitKind.YES_NO -> 1
                            HabitKind.COUNT -> 8
                            HabitKind.MINUTES -> 30
                        }
                        if (kind != habit.kind) habit = habit.copy(kind = kind, target = target)
                    },
                )
                targetText(habit)?.let { text ->
                    val step = if (habit.kind == HabitKind.MINUTES) MINUTE_STEP else 1
                    AmountRow(
                        habit.target, step, text, stringResource(R.string.daily_target),
                        { habit = habit.copy(target = it) }, least = step,
                    )
                }
            }
        }
        item {
            Pane {
                PaneTitle(stringResource(R.string.habit_when))
                Choice(
                    listOf(
                        Repeat.DAILY to stringResource(R.string.every_day),
                        Repeat.WEEKDAYS to stringResource(R.string.set_days),
                        Repeat.WEEKLY to stringResource(R.string.weekly),
                    ),
                    habit.repeat,
                    { habit = habit.copy(repeat = it) },
                    Modifier.padding(vertical = Space.m),
                )
                when (habit.repeat) {
                    Repeat.DAILY -> Unit
                    Repeat.WEEKDAYS -> {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Space.s),
                            verticalArrangement = Arrangement.spacedBy(Space.s),
                        ) {
                            for (index in 0L..6L) {
                                val day = vm.weekStart.plus(index)
                                val bit = weekdayBit(day)
                                ToggleChip(day.getDisplayName(TextStyle.SHORT, locale), habit.weekdays and bit != 0) {
                                    habit = habit.copy(weekdays = habit.weekdays xor bit)
                                }
                            }
                        }
                        Note(
                            stringResource(if (habit.weekdays == 0) R.string.pick_a_day else R.string.streak_help_weekdays),
                            Modifier.padding(top = Space.m),
                        )
                    }
                    Repeat.WEEKLY -> {
                        StepRow(
                            stringResource(R.string.on_any_days), habit.perWeek, (1..7).toList(),
                            { pluralStringResource(R.plurals.days_a_week, it, it) },
                        ) { habit = habit.copy(perWeek = it) }
                        Note(stringResource(R.string.streak_help_weekly))
                    }
                }
            }
        }
        item {
            Pane {
                SwitchRow(
                    stringResource(R.string.remind_me),
                    habit.reminderMinute != null,
                    { on ->
                        habit = habit.copy(reminderMinute = if (on) 9 * 60 else null)
                        if (on) reminders.ask()
                    },
                )
                habit.reminderMinute?.let { minute ->
                    QuietButton(timeText(context, minute), { picking = true }, Modifier.padding(top = Space.s))
                    if (!reminders.allowed) {
                        Note(stringResource(R.string.notifications_blocked), Modifier.padding(top = Space.s), Day.colors.alert)
                    }
                }
            }
        }
        item(span = StaggeredGridItemSpan.FullLine) {
            if (complete) PrimaryButton(stringResource(R.string.save_habit), ::save)
            else Note(stringResource(R.string.habit_incomplete), Modifier.padding(Space.s))
        }
    }
    if (picking) {
        TimeDialog(habit.reminderMinute ?: 0, { habit = habit.copy(reminderMinute = it) }) { picking = false }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(minute: Int, onPick: (Int) -> Unit, onClose: () -> Unit) {
    val state = rememberTimePickerState(
        minute / 60, minute % 60, android.text.format.DateFormat.is24HourFormat(LocalContext.current),
    )
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.reminder_time)) },
        text = { TimeInput(state) },
        confirmButton = {
            TextButton(
                onClick = {
                    onPick(state.hour * 60 + state.minute)
                    onClose()
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
        shape = Shape.pane,
    )
}
