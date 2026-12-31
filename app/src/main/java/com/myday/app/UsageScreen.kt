package com.myday.app

import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.myday.app.design.Choice
import com.myday.app.design.Day
import com.myday.app.design.Note
import com.myday.app.design.Pane
import com.myday.app.design.PaneTitle
import com.myday.app.design.Reading
import com.myday.app.design.Shape
import com.myday.app.design.Space
import com.myday.app.design.Type
import java.time.LocalDate
import java.time.format.TextStyle

private enum class Measure(val label: Int) {
    SCREEN(R.string.screen_time),
    MOBILE(R.string.mobile_data),
    WIFI(R.string.wifi),
}

@Composable
fun UsageScreen(
    day: DayView,
    repository: DayRepository,
    list: LazyListState,
    padding: PaddingValues,
    modifier: Modifier,
) {
    var week by remember { mutableStateOf<WeekUsage?>(null) }
    // Every refresh takes a new reading, and the week follows it.
    LaunchedEffect(day.usage?.takenAtMillis) { week = repository.week() }

    LazyColumn(
        modifier.fillMaxSize(),
        state = list,
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        item { ScreenTitle(R.string.tab_usage) }
        if (day.usage?.accessGranted == false) {
            item { AccessPane() }
        } else {
            week?.let { usage ->
                item { WeekPane(usage.days, day.settings) }
                item { AppsPane(usage.topApps) }
            }
        }
    }
}

@Composable
fun ScreenTitle(title: Int) = Text(
    stringResource(title),
    Modifier.padding(start = Space.xs, top = Space.l, bottom = Space.s).semantics { heading() },
    style = Type.day,
    color = Day.colors.ink,
)

@Composable
fun WeekPane(days: List<DayUsage>, settings: Settings) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    var measure by rememberSaveable { mutableStateOf(Measure.SCREEN) }
    var picked by rememberSaveable { mutableStateOf(days.lastIndex) }

    fun format(value: Long) =
        if (measure == Measure.SCREEN) formatDuration(value) else Formatter.formatShortFileSize(context, value)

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
    fun dayName(date: LocalDate) = date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)

    Pane {
        PaneTitle(stringResource(R.string.last_7_days))
        Choice(
            Measure.entries.map { it to stringResource(it.label) },
            measure,
            { measure = it },
            Modifier.padding(vertical = Space.m),
        )
        Text(values[picked]?.let(::format) ?: noRecord, style = Type.figure, color = Day.colors.ink)
        Note(if (picked == days.lastIndex) stringResource(R.string.tab_today) else dayName(days[picked].date))

        val top = maxOf(values.maxOf { it ?: 0L }, limit ?: 0L, 1L)
        val line = Day.colors.inkMuted
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = Space.l)
                .height(150.dp)
                .selectableGroup()
                .drawBehind {
                    val y = if (limit == null) size.height else size.height * (1f - limit.toFloat() / top)
                    drawLine(
                        line.copy(alpha = if (limit == null) 0.3f else 0.9f),
                        Offset(0f, y),
                        Offset(size.width, y),
                        strokeWidth = density,
                        pathEffect = if (limit == null) null
                        else PathEffect.dashPathEffect(floatArrayOf(4f * density, 4f * density)),
                    )
                },
        ) {
            values.forEachIndexed { index, value ->
                val spoken = stringResource(R.string.day_value, dayName(days[index].date), value?.let(::format) ?: noRecord)
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(selected = index == picked) { picked = index }
                        .semantics { contentDescription = spoken },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    val share = (value ?: 0L).toFloat() / top
                    if (share > 0f) {
                        Box(
                            Modifier
                                .width(22.dp)
                                .fillMaxHeight(share.coerceAtLeast(0.02f))
                                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                .background(Day.colors.bar.copy(alpha = if (index == picked) 1f else 0.45f)),
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = Space.xs).clearAndSetSemantics { }) {
            days.forEachIndexed { index, item ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Note(
                        item.date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale),
                        color = if (index == picked) Day.colors.ink else Day.colors.inkMuted,
                    )
                }
            }
        }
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

@Composable
fun AppsPane(apps: List<AppUsage>) {
    Pane {
        PaneTitle(stringResource(R.string.top_apps))
        if (apps.isEmpty()) Reading(stringResource(R.string.no_apps), Modifier.padding(top = Space.s))
        for (app in apps) {
            Row(
                Modifier.padding(top = Space.m).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.m),
            ) {
                val icon = remember(app) { app.icon.toBitmap(96, 96).asImageBitmap() }
                Image(icon, null, Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)))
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
                            .fillMaxWidth((app.millis.toFloat() / apps.first().millis).coerceAtLeast(0.02f))
                            .height(6.dp)
                            .clip(Shape.control)
                            .background(Day.colors.bar),
                    )
                }
            }
        }
    }
}
