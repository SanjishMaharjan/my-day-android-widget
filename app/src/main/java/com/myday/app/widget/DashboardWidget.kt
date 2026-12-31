package com.myday.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import com.myday.app.R
import com.myday.app.Tab
import com.myday.app.domain.DayView
import com.myday.app.domain.HabitItem
import com.myday.app.domain.HabitKind
import com.myday.app.domain.TimerStatus
import com.myday.app.domain.WidgetSection
import com.myday.app.domain.formatDuration
import com.myday.app.myDay
import com.myday.app.platform.phaseName
import com.myday.app.streakText
import kotlinx.coroutines.flow.first

/** The full dashboard. Its sections are chosen in the app's settings. */
class DashboardWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, TALL, LARGE, ROOMY))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val today = context.myDay.store.today
        val initial = today.first()
        provideContent {
            val day by today.collectAsState(initial)
            Dashboard(day)
        }
    }

    companion object {
        val SMALL = DpSize(130.dp, 110.dp)
        val WIDE = DpSize(250.dp, 110.dp)
        val TALL = DpSize(130.dp, 220.dp)
        val LARGE = DpSize(250.dp, 220.dp)

        /** Wide enough for the limits as well. */
        val ROOMY = DpSize(290.dp, 220.dp)
    }
}

@Composable
private fun Dashboard(day: DayView) {
    val size = LocalSize.current
    val wide = size.width >= DashboardWidget.WIDE.width
    val tall = size.height >= DashboardWidget.TALL.height
    val usage = WidgetSection.USAGE in day.settings.widgetSections

    WidgetGlassPane(day.settings, padding = if (tall) 8.dp else 5.dp) {
        WidgetHeader(day, wide)
        if (tall) Spacer(GlanceModifier.height(6.dp))
        when {
            !usage -> if (!tall) Counts(day, lines = true)
            day.usage?.accessGranted == false -> AccessMessage(roomy = wide || tall)
            wide -> StatRow(day, meters = tall && size.width >= DashboardWidget.ROOMY.width)
            else -> StatLines(day)
        }
        if (tall) {
            Spacer(GlanceModifier.height(4.dp))
            Lists(day, wide)
        } else if (usage) {
            Spacer(GlanceModifier.defaultWeight())
            Counts(day, lines = false, max = if (wide) 3 else 2)
        }
    }
}

/** What each section with a list still holds, as "2/5". */
@Composable
internal fun Counts(day: DayView, lines: Boolean, max: Int = 3, sections: Set<WidgetSection> = day.settings.widgetSections) {
    val context = LocalContext.current
    val counts = buildList {
        if (WidgetSection.TASKS in sections) add(Triple(R.string.todo, day.tasks.count { it.done }, day.tasks.size))
        if (WidgetSection.GOALS in sections) add(Triple(R.string.goals, day.goals.count { it.done }, day.goals.size))
        if (WidgetSection.HABITS in sections && day.habits.isNotEmpty()) {
            add(Triple(R.string.habits, day.habits.count { it.done }, day.habits.size))
        }
    }.take(max)
    if (lines) {
        Column(GlanceModifier.fillMaxWidth().padding(horizontal = 4.dp).clickable(openApp())) {
            for ((label, done, all) in counts) {
                Row(GlanceModifier.fillMaxWidth()) {
                    WidgetText(context.getString(label), 13, GlanceModifier.defaultWeight(), color = R.color.ink_muted)
                    WidgetText(context.getString(R.string.count_done, done, all), 13, face = Face.STRONG)
                }
            }
        }
    } else {
        Row(GlanceModifier.fillMaxWidth().padding(horizontal = 4.dp).clickable(openApp())) {
            counts.forEachIndexed { index, (label, done, all) ->
                val text = "${context.getString(label)} ${context.getString(R.string.count_done, done, all)}"
                if (index < counts.lastIndex) {
                    WidgetText(text, 11, GlanceModifier.defaultWeight(), face = Face.STRONG)
                } else {
                    WidgetText(text, 11, face = Face.STRONG)
                }
            }
        }
    }
}

@Composable
internal fun habitNote(item: HabitItem): String? {
    val context = LocalContext.current
    val habit = item.habit
    val streak = item.streak.takeIf { it > 1 }?.let { context.resources.getQuantityString(streakText(habit), it, it) }
    return when (habit.kind) {
        HabitKind.YES_NO -> streak
        HabitKind.COUNT -> context.getString(R.string.count_done, item.amount, habit.target)
        HabitKind.MINUTES -> context.getString(R.string.minutes_done, item.amount, habit.target)
    }
}

@Composable
private fun FocusLine(day: DayView, wide: Boolean) {
    val context = LocalContext.current
    val timer = day.timer
    Row(
        GlanceModifier.fillMaxWidth().padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(GlanceModifier.defaultWeight().clickable(openApp(Tab.FOCUS))) {
            WidgetText(context.getString(phaseName(timer.phase)), if (wide) 16 else 14, face = Face.DISPLAY)
            if (timer.status == TimerStatus.IDLE) {
                WidgetText(context.getString(R.string.focused_today, formatDuration(day.report.focusMillis)), 12, color = R.color.ink_muted)
            } else {
                WidgetTimer(timer, context.myDay.focus.now(), 14)
            }
        }
        TimerButtons(timer)
    }
}

@Composable
private fun Lists(day: DayView, wide: Boolean) {
    val context = LocalContext.current
    val sections = day.settings.widgetSections
    LazyColumn(GlanceModifier.fillMaxSize()) {
        if (WidgetSection.TASKS in sections) {
            item { SectionTitle(R.string.todo, day.tasks.count { it.done }, day.tasks.size) }
            if (day.tasks.isEmpty()) item { EmptyLine(R.string.no_tasks, addTask()) }
            items(day.tasks) { task ->
                CheckRow(
                    title = task.title,
                    done = task.done,
                    onToggle = toggle(task),
                    note = if (task.carriedOver && !task.done) context.getString(R.string.carried_over) else null,
                    starred = task.important && !task.done,
                )
            }
        }
        if (WidgetSection.HABITS in sections && day.habits.isNotEmpty()) {
            item { SectionTitle(R.string.habits, day.habits.count { it.done }, day.habits.size) }
            items(day.habits) { item ->
                CheckRow(item.habit.title, item.done, onToggle = log(item, day), note = habitNote(item))
            }
        }
        if (WidgetSection.GOALS in sections) {
            item { SectionTitle(R.string.goals, day.goals.count { it.done }, day.goals.size) }
            if (day.goals.isEmpty()) item { EmptyLine(R.string.no_goals, openApp()) }
            items(day.goals) { goal ->
                CheckRow(
                    title = goal.title,
                    done = goal.done,
                    onToggle = toggle(goal),
                    note = goal.streak.takeIf { it > 1 }
                        ?.let { context.resources.getQuantityString(R.plurals.streak, it, it) },
                )
            }
        }
        if (WidgetSection.FOCUS in sections) {
            item { Spacer(GlanceModifier.height(8.dp)) }
            item { FocusLine(day, wide) }
        }
        item { Spacer(GlanceModifier.height(14.dp)) }
    }
}
