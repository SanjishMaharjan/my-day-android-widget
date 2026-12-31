package com.myday.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myday.app.R
import com.myday.app.design.Bar
import com.myday.app.design.BarChart
import com.myday.app.design.Choice
import com.myday.app.design.Day
import com.myday.app.design.GlassIconButton
import com.myday.app.design.Note
import com.myday.app.design.Pane
import com.myday.app.design.PaneTitle
import com.myday.app.design.PrimaryButton
import com.myday.app.design.QuietButton
import com.myday.app.design.Reading
import com.myday.app.design.Shape
import com.myday.app.design.Space
import com.myday.app.design.SunArc
import com.myday.app.design.ToggleChip
import com.myday.app.design.Type
import com.myday.app.domain.DayView
import com.myday.app.domain.FocusSession
import com.myday.app.domain.MINUTE
import com.myday.app.domain.Phase
import com.myday.app.domain.TimerStatus
import com.myday.app.domain.formatClock
import com.myday.app.domain.formatDuration
import com.myday.app.myDay
import com.myday.app.platform.Notifier
import com.myday.app.platform.phaseName
import com.myday.app.widget.FocusPresets
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/** The lengths the − and + buttons move through: finer for short sessions. */
val FocusLengths = (1..9).toList() + (10..60 step 5) + (70..180 step 10)

@Composable
fun FocusScreen(day: DayView, vm: FocusViewModel, list: LazyStaggeredGridState, padding: PaddingValues) {
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()
    Panes(list, padding) {
        item(key = "timer", span = StaggeredGridItemSpan.FullLine) { Timer(day, vm) }
        item(key = "setup") { Setup(day, vm) }
        stats?.let { item(key = "stats") { Stats(it) } }
        item(key = "history") { Sessions(sessions) { vm.act { focus.deleteSession(it) } } }
    }
}

/** The session as a sunrise to sunset, with the time left where the sun is heading. */
@Composable
private fun Timer(day: DayView, vm: FocusViewModel) {
    val timer = day.timer
    val now = LocalContext.current.myDay.focus.now
    var left by remember(timer) { mutableLongStateOf(timer.left(now())) }
    LaunchedEffect(timer) { vm.left(day).collect { left = it } }
    val notifications = rememberNotificationAccess(Notifier.FOCUS_END)

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(230.dp), contentAlignment = Alignment.BottomCenter) {
            SunArc(
                (1f - left.toFloat() / timer.plannedMillis).coerceIn(0f, 1f),
                Modifier.align(Alignment.TopCenter).fillMaxWidth().height(190.dp).padding(top = Space.l),
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(phaseName(timer.phase)), style = Type.title, color = Day.colors.ink)
                val spoken = stringResource(R.string.time_left, formatDuration(left))
                Text(
                    formatClock(left),
                    Modifier.semantics { contentDescription = spoken },
                    style = Type.timer,
                    color = Day.colors.ink,
                    maxLines = 1,
                )
            }
        }
        Reading(
            when {
                timer.status == TimerStatus.PAUSED -> stringResource(R.string.paused)
                timer.taskTitle != null -> timer.taskTitle
                else -> stringResource(R.string.focused_today, formatDuration(day.report.focusMillis))
            },
            Modifier.padding(bottom = Space.m),
            Day.colors.ink,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            when (timer.status) {
                TimerStatus.IDLE -> PrimaryButton(
                    stringResource(R.string.start),
                    {
                        if (day.settings.focusAlerts) notifications.ask()
                        vm.act { focus.start() }
                    },
                    Modifier.weight(1f),
                )
                TimerStatus.RUNNING ->
                    PrimaryButton(stringResource(R.string.pause), { vm.act { focus.pause() } }, Modifier.weight(1f))
                TimerStatus.PAUSED ->
                    PrimaryButton(stringResource(R.string.resume), { vm.act { focus.resume() } }, Modifier.weight(1f))
            }
            if (timer.status != TimerStatus.IDLE) {
                QuietButton(stringResource(R.string.stop), { vm.act { focus.stop() } }, Modifier.weight(1f))
                QuietButton(stringResource(R.string.reset), { vm.act { focus.reset() } }, Modifier.weight(1f))
            }
        }
        if (timer.status != TimerStatus.IDLE && timer.phase == Phase.FOCUS) {
            Note(stringResource(R.string.stop_help), Modifier.padding(top = Space.s))
        }
    }
}

@Composable
private fun Setup(day: DayView, vm: FocusViewModel) = Pane {
    val timer = day.timer
    val minutes = (timer.plannedMillis / MINUTE).toInt()
    if (timer.status == TimerStatus.IDLE) {
        PaneTitle(stringResource(R.string.next_session))
        Choice(
            Phase.entries.map { it to stringResource(phaseName(it)) },
            timer.phase,
            { vm.act { focus.choose(it) } },
            Modifier.padding(vertical = Space.m),
        )
        if (timer.phase == Phase.FOCUS) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                for (preset in FocusPresets) {
                    ToggleChip(stringResource(R.string.minutes_short, preset), minutes == preset) {
                        vm.act { focus.choose(Phase.FOCUS, preset) }
                    }
                }
            }
        }
        StepRow(
            stringResource(R.string.length), minutes, (FocusLengths + minutes).distinct().sorted(),
            { pluralStringResource(R.plurals.minutes, it, it) },
        ) { vm.act { focus.choose(timer.phase, it) } }
    }
    TaskChoice(day, vm)
    val untilLong = day.settings.roundsBeforeLongBreak - timer.rounds
    if (timer.phase == Phase.FOCUS && untilLong > 0) {
        Note(pluralStringResource(R.plurals.until_long_break, untilLong, untilLong), Modifier.padding(top = Space.m))
    }
}

@Composable
private fun TaskChoice(day: DayView, vm: FocusViewModel) {
    var open by remember { mutableStateOf(false) }
    val none = stringResource(R.string.no_task)
    Column(Modifier.padding(top = Space.s)) {
        Note(stringResource(R.string.working_on), Modifier.padding(bottom = Space.xs))
        Box {
            QuietButton(day.timer.taskTitle ?: none, { open = true })
            DropdownMenu(open, { open = false }, shape = Shape.tile) {
                val tasks = day.tasks.filter { !it.done }.map { it.id to it.title }
                for ((id, title) in listOf(null to none) + tasks) {
                    DropdownMenuItem(
                        text = { Text(title, style = Type.body, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        onClick = {
                            open = false
                            vm.act { focus.setTask(id, title.takeIf { id != null }) }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun Stats(stats: FocusStats) = Pane {
    val locale = LocalConfiguration.current.locales[0]
    var picked by rememberSaveable { mutableIntStateOf(stats.days.lastIndex) }
    PaneTitle(stringResource(R.string.focus_time))
    Row(Modifier.padding(vertical = Space.m), horizontalArrangement = Arrangement.spacedBy(Space.l)) {
        Figure(formatDuration(stats.today), stringResource(R.string.tab_today))
        Figure(formatDuration(stats.week), stringResource(R.string.this_week))
        stats.days[picked].let { (date, millis) ->
            if (picked < stats.days.lastIndex) {
                Figure(formatDuration(millis), date.dayOfWeek.getDisplayName(TextStyle.FULL, locale))
            } else {
                Figure(null, "")
            }
        }
    }
    BarChart(
        stats.days.map { (date, millis) ->
            val name = date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
            Bar(
                millis.toDouble(),
                stringResource(R.string.day_value, name, formatDuration(millis)),
                date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale),
            )
        },
        picked,
        { picked = it },
    )
}

@Composable
private fun Sessions(sessions: List<FocusSession>, onDelete: (FocusSession) -> Unit) = Pane {
    val locale = LocalConfiguration.current.locales[0]
    val zone = ZoneId.systemDefault()
    var all by rememberSaveable { mutableStateOf(false) }
    PaneTitle(stringResource(R.string.history))
    if (sessions.isEmpty()) Reading(stringResource(R.string.no_sessions), Modifier.padding(top = Space.xs))
    for (session in if (all) sessions else sessions.take(5)) {
        val time = Instant.ofEpochMilli(session.startedAt).atZone(zone)
        val at = time.format(DateTimeFormatter.ofPattern("EEE d MMM", locale)) + ", " +
            timeText(LocalContext.current, time.hour * 60 + time.minute)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = Space.s).semantics(mergeDescendants = true) {}) {
                Text(
                    session.taskTitle ?: stringResource(R.string.phase_focus),
                    style = Type.body, color = Day.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Note(
                    if (session.completed) at
                    else stringResource(R.string.interrupted, at, formatDuration(session.plannedMillis)),
                )
            }
            Text(formatDuration(session.focusedMillis), style = Type.label, color = Day.colors.ink)
            GlassIconButton(
                R.drawable.ic_remove, stringResource(R.string.delete_session, at), { onDelete(session) },
                tint = Day.colors.inkMuted,
            )
        }
    }
    if (sessions.size > 5 && !all) QuietButton(stringResource(R.string.show_more), { all = true }, Modifier.padding(top = Space.s))
}
