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
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import com.myday.app.R
import com.myday.app.domain.DayView
import com.myday.app.domain.WidgetSection
import com.myday.app.myDay
import kotlinx.coroutines.flow.first

/** The next thing to do, ready to tick off. Finishing it brings up the one after. */
class CompactWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(TINY, STRIP, SQUARE, PANEL))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val today = context.myDay.store.today
        val initial = today.first()
        provideContent {
            val day by today.collectAsState(initial)
            Compact(day)
        }
    }

    companion object {
        val TINY = DpSize(110.dp, 44.dp)
        val STRIP = DpSize(230.dp, 44.dp)
        val SQUARE = DpSize(110.dp, 104.dp)
        val PANEL = DpSize(230.dp, 104.dp)
    }
}

@Composable
private fun Compact(day: DayView) {
    val size = LocalSize.current
    val wide = size.width >= CompactWidget.STRIP.width
    val tall = size.height >= CompactWidget.SQUARE.height
    WidgetGlassPane(day.settings, padding = if (tall) 6.dp else 2.dp) {
        if (tall) {
            if (wide) WidgetHeader(day, true)
            Spacer(GlanceModifier.defaultWeight())
            NextUp(day, lines = if (wide) 1 else 2, star = wide)
            Spacer(GlanceModifier.defaultWeight())
            if (wide) {
                Counts(day, lines = false, max = 3, sections = WidgetSection.entries.toSet())
            } else {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val done = day.tasks.count { it.done }
                    WidgetText(
                        LocalContext.current.getString(R.string.count_done, done, day.tasks.size), 13,
                        GlanceModifier.defaultWeight().padding(start = 8.dp).clickable(openApp()),
                        color = R.color.ink_muted,
                    )
                    // Its window takes typing too, so one button is enough where there is little room.
                    IconButton(R.drawable.ic_mic, R.string.speak_task, speakTask())
                }
            }
        } else {
            Row(GlanceModifier.fillMaxWidth().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                Box(GlanceModifier.defaultWeight()) { NextUp(day, lines = 1, star = wide) }
                if (wide) {
                    IconButton(R.drawable.ic_mic, R.string.speak_task, speakTask())
                }
            }
        }
    }
}

@Composable
private fun NextUp(day: DayView, lines: Int, star: Boolean) {
    val context = LocalContext.current
    val task = day.tasks.firstOrNull { !it.done }
    val habit = day.habits.firstOrNull { !it.done }
    val goal = day.goals.firstOrNull { !it.done }
    when {
        task != null -> CheckRow(task.title, false, toggle(task), starred = star && task.important, maxLines = lines, vertical = 6.dp)
        habit != null -> CheckRow(habit.habit.title, false, log(habit, day), maxLines = lines, vertical = 6.dp)
        goal != null -> CheckRow(goal.title, false, toggle(goal), maxLines = lines, vertical = 6.dp)
        else -> Box(GlanceModifier.fillMaxWidth().padding(4.dp).clickable(openApp())) {
            val empty = day.tasks.isEmpty() && day.habits.isEmpty() && day.goals.isEmpty()
            WidgetText(context.getString(if (empty) R.string.nothing_planned else R.string.all_done), 14, maxLines = lines)
        }
    }
}
