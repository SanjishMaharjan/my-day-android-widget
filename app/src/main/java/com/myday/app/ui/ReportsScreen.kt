package com.myday.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myday.app.R
import com.myday.app.design.Bar
import com.myday.app.design.BarChart
import com.myday.app.design.CalendarLegend
import com.myday.app.design.Choice
import com.myday.app.design.Day
import com.myday.app.design.Meter
import com.myday.app.design.MonthCalendar
import com.myday.app.design.Note
import com.myday.app.design.Pane
import com.myday.app.design.PaneTitle
import com.myday.app.design.Reading
import com.myday.app.design.Space
import com.myday.app.design.ToggleChip
import com.myday.app.design.Type
import com.myday.app.domain.DailyReport
import com.myday.app.domain.Metric
import com.myday.app.domain.ScorePart
import com.myday.app.domain.Settings
import com.myday.app.domain.Span
import com.myday.app.domain.changeFrom
import com.myday.app.domain.formatDuration
import com.myday.app.domain.headline
import com.myday.app.domain.score
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlin.math.abs
import kotlin.math.roundToInt

fun metricName(metric: Metric): Int = when (metric) {
    Metric.SCORE -> R.string.score
    Metric.TASKS -> R.string.tasks_done
    Metric.HABITS -> R.string.habits_done
    Metric.FOCUS -> R.string.focus_time
    Metric.SCREEN -> R.string.screen_time
    Metric.MOBILE -> R.string.mobile_data
    Metric.WIFI -> R.string.wifi
}

@Composable
fun formatMetric(metric: Metric, value: Double?): String = when {
    value == null -> stringResource(R.string.no_record)
    metric == Metric.SCORE || metric == Metric.TASKS -> "${value.roundToInt()}"
    metric == Metric.HABITS -> percent(value)
    metric == Metric.FOCUS || metric == Metric.SCREEN -> formatDuration(value.toLong())
    else -> formatBytes(value.toLong())
}

@Composable
fun ReportsScreen(settings: Settings, vm: ReportsViewModel, list: LazyStaggeredGridState, padding: PaddingValues) {
    val report by vm.report.collectAsStateWithLifecycle()
    val metrics = Metric.entries.filter { it != Metric.SCORE || settings.showScore }
    Panes(list, padding) {
        item(key = "title", span = StaggeredGridItemSpan.FullLine) { ScreenTitle(stringResource(R.string.tab_reports)) }
        val view = report ?: return@Panes
        val metric = view.metric.takeIf { it in metrics } ?: metrics.first()
        item(key = "trend") { Trend(view, metric, metrics, vm) }
        if (view.span == Span.MONTH) item(key = "calendar") { MonthPane(view, metric, vm.weekStart) }
        item(key = "summary") { Summary(view, metrics, metric) }
        item(key = "apps") {
            AppsPane(stringResource(R.string.most_used), view.apps, stringResource(R.string.no_apps_span))
        }
        if (settings.showScore) item(key = "score") { ScoreHelp(view.days.lastOrNull { it.report != null }?.report) }
    }
}

@Composable
private fun spanName(view: ReportView): String {
    val locale = LocalConfiguration.current.locales[0]
    val first = LocalDate.ofEpochDay(view.days.first().day)
    if (view.span == Span.MONTH) return first.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))
    if (view.back == 0) return stringResource(R.string.this_week)
    val short = DateTimeFormatter.ofPattern("d MMM", locale)
    return "${first.format(short)} – ${LocalDate.ofEpochDay(view.days.last().day).format(short)}"
}

@Composable
private fun Trend(view: ReportView, metric: Metric, metrics: List<Metric>, vm: ReportsViewModel) = Pane {
    val locale = LocalConfiguration.current.locales[0]
    val today = view.today.toEpochDay()
    val latest = view.days.indexOfFirst { it.day == today }.takeIf { it >= 0 } ?: view.days.lastIndex
    var picked by rememberSaveable(view.span, view.back) { mutableIntStateOf(latest) }
    val index = picked.coerceIn(view.days.indices)

    Choice(
        listOf(Span.WEEK to stringResource(R.string.week), Span.MONTH to stringResource(R.string.month)),
        view.span,
        { span -> vm.choose { it.copy(span = span, back = 0) } },
    )
    MonthSwitcher(
        spanName(view),
        onEarlier = { vm.choose { it.copy(back = it.back + 1) } },
        onLater = { vm.choose { it.copy(back = it.back - 1) } }.takeIf { view.back > 0 },
    )
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(bottom = Space.m),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        for (entry in metrics) {
            ToggleChip(stringResource(metricName(entry)), entry == metric) { vm.choose { it.copy(metric = entry) } }
        }
    }
    val day = view.days[index]
    Text(formatMetric(metric, day.value(metric)), style = Type.figure, color = Day.colors.ink)
    Note(
        if (day.day == today) stringResource(R.string.today_so_far)
        else LocalDate.ofEpochDay(day.day).format(DateTimeFormatter.ofPattern("EEEE d MMMM", locale)),
    )
    BarChart(
        view.days.map {
            val date = LocalDate.ofEpochDay(it.day)
            Bar(
                it.value(metric),
                stringResource(
                    R.string.day_value,
                    date.format(DateTimeFormatter.ofPattern("d MMMM", locale)),
                    formatMetric(metric, it.value(metric)),
                ),
                date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).takeIf { view.span == Span.WEEK },
            )
        },
        index,
        { picked = it },
        Modifier.padding(top = Space.l),
    )
    if (view.span == Span.MONTH) {
        Row(Modifier.fillMaxWidth().padding(top = Space.xs), Arrangement.SpaceBetween) {
            Note("1")
            Note("${view.days.size}")
        }
    }
    if (view.days.none { it.value(metric) != null }) {
        Reading(stringResource(R.string.report_empty), Modifier.padding(top = Space.m))
    }
}

@Composable
private fun Summary(view: ReportView, metrics: List<Metric>, chosen: Metric) = Pane {
    PaneTitle(stringResource(if (view.span == Span.WEEK) R.string.week_summary else R.string.month_summary))
    for (metric in metrics) {
        val change = view.days.changeFrom(view.before, metric, view.today.toEpochDay())
        Row(
            Modifier.fillMaxWidth().padding(top = Space.m).semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(
                        when (metric) {
                            Metric.SCORE -> R.string.average_score
                            Metric.SCREEN -> R.string.average_screen
                            else -> metricName(metric)
                        },
                    ),
                    style = if (metric == chosen) Type.label else Type.body,
                    color = Day.colors.ink,
                )
                Note(changeText(change, view.span))
            }
            Text(formatMetric(metric, view.days.headline(metric)), style = Type.figureSmall, color = Day.colors.ink)
        }
    }
    Note(stringResource(R.string.compare_help), Modifier.padding(top = Space.m))
}

@Composable
private fun changeText(change: Double?, span: Span): String {
    val percent = ((change ?: return stringResource(R.string.no_comparison)) * 100).roundToInt()
    val week = span == Span.WEEK
    return when {
        percent == 0 -> stringResource(if (week) R.string.same_week else R.string.same_month)
        percent > 0 -> stringResource(if (week) R.string.more_week else R.string.more_month, percent)
        else -> stringResource(if (week) R.string.less_week else R.string.less_month, abs(percent))
    }
}

@Composable
private fun MonthPane(view: ReportView, metric: Metric, weekStart: DayOfWeek) = Pane {
    val locale = LocalConfiguration.current.locales[0]
    val values = view.days.associateBy({ it.day }, { it.value(metric) })
    // A score and a rate have a natural end. The others are measured against the month's highest day.
    val top = when (metric) {
        Metric.SCORE -> 100.0
        Metric.HABITS -> 1.0
        else -> values.values.maxOfOrNull { it ?: 0.0 }?.takeIf { it > 0 } ?: 1.0
    }
    var picked by rememberSaveable(view.back) { mutableIntStateOf(-1) }
    val spoken = values.mapValues { (day, value) ->
        stringResource(
            R.string.day_value,
            LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("d MMMM", locale)),
            formatMetric(metric, value),
        )
    }
    PaneTitle(stringResource(metricName(metric)))
    Note(
        spoken[picked.toLong()] ?: stringResource(R.string.calendar_pick),
        Modifier.padding(top = Space.xs, bottom = Space.m),
    )
    MonthCalendar(
        month = LocalDate.ofEpochDay(view.days.first().day),
        weekStart = weekStart,
        today = view.today,
        share = { date -> values[date.toEpochDay()]?.let { (it / top).toFloat() } },
        spoken = { spoken[it.toEpochDay()].orEmpty() },
        onPick = { picked = it.toEpochDay().toInt() },
        picked = LocalDate.ofEpochDay(picked.toLong()),
    )
    CalendarLegend(stringResource(R.string.low), stringResource(R.string.high), Modifier.padding(top = Space.m))
}

/** Shows the sum itself for the latest day, so the score is never a mystery. */
@Composable
private fun ScoreHelp(report: DailyReport?) = Pane {
    PaneTitle(stringResource(R.string.score_how))
    Reading(stringResource(R.string.score_body), Modifier.padding(top = Space.xs))
    val score = report?.score()
    for (part in ScorePart.entries) {
        val share = score?.parts?.get(part)
        Column(Modifier.padding(top = Space.m).semantics(mergeDescendants = true) {}) {
            Row {
                Text(
                    stringResource(
                        when (part) {
                            ScorePart.TASKS -> R.string.tasks
                            ScorePart.HABITS -> R.string.habits
                            ScorePart.FOCUS -> R.string.focus_time
                            ScorePart.GOALS -> R.string.goals
                        },
                    ),
                    Modifier.weight(1f), style = Type.body, color = Day.colors.ink,
                )
                Text(
                    if (share == null) stringResource(R.string.not_counted) else percent(share),
                    style = Type.label, color = if (share == null) Day.colors.inkMuted else Day.colors.ink,
                )
            }
            Meter(share?.toFloat() ?: 0f, over = false, Modifier.padding(vertical = Space.xs))
            Note(stringResource(R.string.weight, part.weight))
        }
    }
    if (score != null) {
        Note(
            stringResource(
                R.string.score_example,
                LocalDate.ofEpochDay(report.day)
                    .format(DateTimeFormatter.ofPattern("d MMMM", LocalConfiguration.current.locales[0])),
                score.value,
            ),
            Modifier.padding(top = Space.m),
        )
    }
    Note(stringResource(R.string.score_focus_note), Modifier.padding(top = Space.s))
}
