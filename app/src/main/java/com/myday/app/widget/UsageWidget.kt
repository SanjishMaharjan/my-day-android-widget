package com.myday.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import com.myday.app.R
import com.myday.app.Tab
import com.myday.app.data.UsageRepository
import com.myday.app.domain.AppUsage
import com.myday.app.domain.DailyUsage
import com.myday.app.domain.DayView
import com.myday.app.domain.formatDuration
import com.myday.app.myDay
import java.time.LocalDate
import java.time.format.TextStyle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest

private data class UsageView(val day: DayView, val week: List<DailyUsage>, val apps: List<AppUsage>)

/** Screen time and data, today and over the last seven days. */
class UsageWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, CHART, FULL))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.myDay
        val source = view(app.store.today, app.usage)
        val initial = source.first()
        provideContent {
            val view by source.collectAsState(initial)
            Usage(view)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun view(today: Flow<DayView>, usage: UsageRepository): Flow<UsageView> = today.flatMapLatest { day ->
        val date = day.date.toEpochDay()
        combine(usage.days(date - 6..date), usage.topApps(date..date, 3)) { week, apps -> UsageView(day, week, apps) }
    }

    companion object {
        val SMALL = DpSize(130.dp, 104.dp)
        val WIDE = DpSize(250.dp, 104.dp)
        val CHART = DpSize(250.dp, 230.dp)
        val FULL = DpSize(290.dp, 330.dp)
    }
}

@Composable
private fun Usage(view: UsageView) {
    val size = LocalSize.current
    val wide = size.width >= UsageWidget.WIDE.width
    val chart = size.height >= UsageWidget.CHART.height && wide
    val full = size.height >= UsageWidget.FULL.height && size.width >= UsageWidget.FULL.width
    val day = view.day
    WidgetGlassPane(day.settings, padding = if (chart) 8.dp else 5.dp) {
        WidgetHeader(day, wide, Tab.USAGE, add = false)
        Spacer(GlanceModifier.height(if (chart) 6.dp else 2.dp))
        if (day.usage?.accessGranted == false) {
            AccessMessage(roomy = wide)
            return@WidgetGlassPane
        }
        if (wide) StatRow(day, meters = full) else StatLines(day)
        if (chart) {
            Spacer(GlanceModifier.defaultWeight())
            Week(view.week, day.date, 58.dp)
        }
        if (full) {
            Spacer(GlanceModifier.defaultWeight())
            Apps(view.apps)
        }
        Spacer(GlanceModifier.height(4.dp))
    }
}

/** Screen time per day. Today is solid; a day without a record has no bar. */
@Composable
private fun Week(week: List<DailyUsage>, today: LocalDate, height: Dp) {
    val context = LocalContext.current
    val locale = context.resources.configuration.locales[0]
    val values = week.associate { it.day to it.screenMillis }
    val top = values.values.maxOfOrNull { it ?: 0 }?.coerceAtLeast(1) ?: 1
    Column(GlanceModifier.fillMaxWidth().padding(horizontal = 4.dp).clickable(openApp(Tab.USAGE))) {
        WidgetText(context.getString(R.string.screen_time_week), 12, color = R.color.ink_muted)
        Spacer(GlanceModifier.height(6.dp))
        Row(GlanceModifier.fillMaxWidth().height(height), verticalAlignment = Alignment.Bottom) {
            for (back in 6L downTo 0L) {
                val value = values[today.toEpochDay() - back] ?: 0L
                Box(GlanceModifier.defaultWeight().height(height), contentAlignment = Alignment.BottomCenter) {
                    if (value > 0) {
                        Box(
                            GlanceModifier
                                .width(18.dp)
                                .height((height * (value.toFloat() / top)).coerceAtLeast(3.dp))
                                .cornerRadius(4.dp)
                                .background(token(if (back == 0L) R.color.bar else R.color.bar_soft)),
                        ) {}
                    }
                }
            }
        }
        Row(GlanceModifier.fillMaxWidth().padding(top = 3.dp)) {
            for (back in 6L downTo 0L) {
                Box(GlanceModifier.defaultWeight(), contentAlignment = Alignment.Center) {
                    WidgetText(
                        today.minusDays(back).dayOfWeek.getDisplayName(TextStyle.SHORT, locale), 11,
                        color = if (back == 0L) R.color.ink else R.color.ink_muted,
                    )
                }
            }
        }
    }
}

@Composable
private fun Apps(apps: List<AppUsage>) {
    val context = LocalContext.current
    Column(GlanceModifier.fillMaxWidth().padding(horizontal = 4.dp).clickable(openApp(Tab.USAGE))) {
        WidgetText(context.getString(R.string.top_apps), 12, color = R.color.ink_muted)
        if (apps.isEmpty()) WidgetText(context.getString(R.string.no_apps), 13)
        for (app in apps) {
            Row(GlanceModifier.fillMaxWidth().padding(top = 2.dp)) {
                WidgetText(app.name, 13, GlanceModifier.defaultWeight())
                WidgetText(formatDuration(app.millis), 13, face = Face.STRONG)
            }
        }
    }
}
