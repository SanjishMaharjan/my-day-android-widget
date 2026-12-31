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
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.action.ActionParameters
import com.myday.app.R
import com.myday.app.Tab
import com.myday.app.domain.DayView
import com.myday.app.domain.MINUTE
import com.myday.app.domain.Phase
import com.myday.app.domain.TimerStatus
import com.myday.app.domain.formatDuration
import com.myday.app.myDay
import com.myday.app.platform.phaseName
import kotlinx.coroutines.flow.first

val FocusPresets = listOf(15, 25, 50, 90)

private val Minutes = ActionParameters.Key<Int>("minutes")

class ChooseMinutesAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        context.myDay.focus.choose(Phase.FOCUS, parameters[Minutes] ?: return)
    }
}

/** The focus timer with its controls. */
class FocusWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(SQUARE, WIDE, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val today = context.myDay.store.today
        val initial = today.first()
        provideContent {
            val day by today.collectAsState(initial)
            Focus(day)
        }
    }

    companion object {
        val SQUARE = DpSize(110.dp, 104.dp)
        val WIDE = DpSize(230.dp, 104.dp)
        val LARGE = DpSize(230.dp, 190.dp)
    }
}

@Composable
private fun Focus(day: DayView) {
    val context = LocalContext.current
    val size = LocalSize.current
    val wide = size.width >= FocusWidget.WIDE.width
    val large = size.height >= FocusWidget.LARGE.height && wide
    val timer = day.timer
    val now = context.myDay.focus.now()
    val phase = context.getString(phaseName(timer.phase))
    val today = context.getString(R.string.focused_today, formatDuration(day.report.focusMillis))

    WidgetGlassPane(day.settings, padding = 8.dp) {
        if (!wide) {
            Column(
                GlanceModifier.fillMaxWidth().fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WidgetText(phase, 12, color = R.color.ink_muted)
                WidgetTimer(timer, now, 26, GlanceModifier.clickable(openApp(Tab.FOCUS)))
                TimerButtons(timer)
            }
            return@WidgetGlassPane
        }
        if (large && timer.status != TimerStatus.IDLE) Spacer(GlanceModifier.defaultWeight())
        Row(
            if (large) GlanceModifier.fillMaxWidth() else GlanceModifier.fillMaxWidth().fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(GlanceModifier.defaultWeight().padding(start = 6.dp).clickable(openApp(Tab.FOCUS))) {
                WidgetText(phase, 13, color = R.color.ink_muted)
                WidgetTimer(timer, now, 34)
                WidgetText(timer.taskTitle ?: today, 12, color = R.color.ink_muted)
            }
            TimerButtons(timer)
        }
        if (large) {
            Spacer(GlanceModifier.defaultWeight())
            if (timer.status == TimerStatus.IDLE) {
                Presets(timer.plannedMillis.takeIf { timer.phase == Phase.FOCUS })
            } else if (timer.taskTitle != null) {
                WidgetText(today, 13, GlanceModifier.padding(start = 6.dp))
            }
            Spacer(GlanceModifier.height(4.dp))
        }
    }
}

@Composable
private fun Presets(chosenMillis: Long?) {
    Row(GlanceModifier.fillMaxWidth()) {
        FocusPresets.forEachIndexed { index, minutes ->
            if (index > 0) Spacer(GlanceModifier.width(6.dp))
            Box(
                GlanceModifier
                    .defaultWeight()
                    .height(44.dp)
                    .surface(WidgetSurface.TILE)
                    .clickable(actionRunCallback<ChooseMinutesAction>(actionParametersOf(Minutes to minutes))),
                contentAlignment = Alignment.Center,
            ) {
                val chosen = chosenMillis == minutes * MINUTE
                WidgetText(
                    LocalContext.current.getString(R.string.minutes_short, minutes), 13,
                    face = Face.STRONG, color = if (chosen) R.color.accent else R.color.ink_muted,
                )
            }
        }
    }
}
