package com.myday.app.ui

import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myday.app.R
import com.myday.app.design.Bar
import com.myday.app.design.BarChart
import com.myday.app.design.Choice
import com.myday.app.design.Day
import com.myday.app.design.Note
import com.myday.app.design.Pane
import com.myday.app.design.PaneTitle
import com.myday.app.design.Reading
import com.myday.app.design.Shape
import com.myday.app.design.Space
import com.myday.app.design.Type
import com.myday.app.domain.AppUsage
import com.myday.app.domain.DailyUsage
import com.myday.app.domain.DayView
import com.myday.app.domain.Settings
import com.myday.app.domain.formatDuration
import java.time.LocalDate
import java.time.format.TextStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Measure(val label: Int) {
    SCREEN(R.string.screen_time),
    MOBILE(R.string.mobile_data),
    WIFI(R.string.wifi),
}

@Composable
fun UsageScreen(day: DayView, vm: UsageViewModel, list: LazyStaggeredGridState, padding: PaddingValues) {
    val week by vm.week.collectAsStateWithLifecycle()
    val noAccess = day.usage?.accessGranted == false
    Panes(list, padding) {
        item(key = "title", span = StaggeredGridItemSpan.FullLine) { ScreenTitle(stringResource(R.string.tab_usage)) }
        if (noAccess) item(key = "access") { AccessPane() }
        val view = week ?: return@Panes
        // Without access the days already kept stay readable.
        if (noAccess && view.days.all { it.takenAtMillis == 0L }) return@Panes
        item(key = "week") { WeekPane(view.days, day.settings, view.picked, vm::pick) }
        item(key = "apps") {
            val locale = LocalConfiguration.current.locales[0]
            val today = view.picked == view.days.last().day
            val name = LocalDate.ofEpochDay(view.picked).dayOfWeek.getDisplayName(TextStyle.FULL, locale)
            AppsPane(
                if (today) stringResource(R.string.top_apps) else stringResource(R.string.top_apps_on, name),
                view.apps,
                stringResource(if (today) R.string.no_apps else R.string.no_apps_span),
            )
        }
        item(key = "about") {
            Pane {
                PaneTitle(stringResource(R.string.about_usage))
                Reading(stringResource(R.string.about_usage_body), Modifier.padding(top = Space.xs))
            }
        }
    }
}

@Composable
fun WeekPane(days: List<DailyUsage>, settings: Settings, picked: Long, onPick: (Long) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    var measure by rememberSaveable { mutableStateOf(Measure.SCREEN) }
    val format: @Composable (Long) -> String =
        { if (measure == Measure.SCREEN) formatDuration(it) else formatBytes(it) }
    val values = days.map {
        when (measure) {
            Measure.SCREEN -> it.screenMillis
            Measure.MOBILE -> it.mobileBytes
            Measure.WIFI -> it.wifiBytes
        }
    }
    val limit = when (measure) {
        Measure.SCREEN -> settings.screenLimitMillis
        Measure.MOBILE -> settings.mobileLimitBytes
        Measure.WIFI -> null
    }
    val noRecord = stringResource(R.string.no_record)
    val index = days.indexOfFirst { it.day == picked }.takeIf { it >= 0 } ?: days.lastIndex
    fun name(day: Long, style: TextStyle) = LocalDate.ofEpochDay(day).dayOfWeek.getDisplayName(style, locale)

    Pane {
        PaneTitle(stringResource(R.string.last_7_days))
        Choice(
            Measure.entries.map { it to stringResource(it.label) },
            measure,
            { measure = it },
            Modifier.padding(vertical = Space.m),
        )
        Text(values[index]?.let { format(it) } ?: noRecord, style = Type.figure, color = Day.colors.ink)
        Note(if (index == days.lastIndex) stringResource(R.string.tab_today) else name(days[index].day, TextStyle.FULL))
        BarChart(
            days.mapIndexed { i, day ->
                Bar(
                    values[i]?.toDouble(),
                    stringResource(R.string.day_value, name(day.day, TextStyle.FULL), values[i]?.let { format(it) } ?: noRecord),
                    name(day.day, TextStyle.SHORT),
                )
            },
            index,
            { onPick(days[it].day) },
            Modifier.padding(top = Space.l),
            limit?.toDouble(),
        )
        Row(Modifier.fillMaxWidth().padding(top = Space.m), horizontalArrangement = Arrangement.SpaceBetween) {
            // Today is not over, so it would pull the average down.
            val finished = values.dropLast(1).filterNotNull()
            if (finished.isNotEmpty()) {
                Note(stringResource(R.string.daily_average, format(finished.average().toLong())))
            }
            if (limit != null) Note(stringResource(R.string.limit_line, format(limit)))
        }
    }
}

/** Null for an app that has been uninstalled since. */
private val icons = LruCache<String, ImageBitmap>(40)

/** Null until it is loaded, and for an app that has been removed. */
@Composable
private fun appIcon(app: String): ImageBitmap? {
    val packages = LocalContext.current.packageManager
    return produceState(icons[app], app) {
        value = icons[app] ?: withContext(Dispatchers.IO) {
            runCatching { packages.getApplicationIcon(app).toBitmap(96, 96).asImageBitmap() }.getOrNull()
        }?.also { icons.put(app, it) }
    }.value
}

@Composable
fun AppsPane(title: String, apps: List<AppUsage>, empty: String) {
    Pane {
        PaneTitle(title)
        if (apps.isEmpty()) Reading(empty, Modifier.padding(top = Space.s))
        for (app in apps) {
            Row(
                Modifier.padding(top = Space.m).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.m),
            ) {
                val icon = appIcon(app.app)
                val shape = RoundedCornerShape(10.dp)
                if (icon != null) Image(icon, null, Modifier.size(36.dp).clip(shape))
                else Box(Modifier.size(36.dp).clip(shape).background(Day.colors.track))
                Column(Modifier.weight(1f)) {
                    Row {
                        Text(
                            app.name,
                            Modifier.weight(1f),
                            style = Type.body,
                            color = Day.colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(formatDuration(app.millis), style = Type.label, color = Day.colors.ink)
                    }
                    Box(
                        Modifier
                            .padding(top = Space.xs)
                            .fillMaxWidth((app.millis.toFloat() / apps.first().millis).coerceIn(0.02f, 1f))
                            .height(6.dp)
                            .clip(Shape.control)
                            .background(Day.colors.bar),
                    )
                }
            }
        }
    }
}
