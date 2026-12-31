package com.myday.app.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.myday.app.R
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle

/** A null [value] is a day without a record: it gets no bar. Zero gets a thin line. */
data class Bar(val value: Double?, val spoken: String, val label: String? = null)

/** One bar per day, tapped to read its value. [limit] is drawn as a dashed line. */
@Composable
fun BarChart(bars: List<Bar>, picked: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier, limit: Double? = null) {
    val top = maxOf(bars.maxOfOrNull { it.value ?: 0.0 } ?: 0.0, limit ?: 0.0).takeIf { it > 0 } ?: 1.0
    val line = Day.colors.inkMuted
    Column(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(150.dp)
                .selectableGroup()
                .drawBehind {
                    val y = if (limit == null) size.height else size.height * (1f - (limit / top).toFloat())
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
            bars.forEachIndexed { index, bar ->
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(selected = index == picked) { onPick(index) }
                        .semantics { contentDescription = bar.spoken },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    val share by animateFloatAsState(((bar.value ?: 0.0) / top).toFloat(), label = "bar")
                    if (bar.value != null) {
                        Box(
                            Modifier
                                .padding(horizontal = 1.dp)
                                .widthIn(max = 22.dp)
                                .fillMaxWidth()
                                .fillMaxHeight(share.coerceIn(0.015f, 1f))
                                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                .background(if (index == picked) Day.colors.bar else Day.colors.barSoft),
                        )
                    }
                }
            }
        }
        if (bars.any { it.label != null }) {
            Row(Modifier.fillMaxWidth().padding(top = Space.xs).clearAndSetSemantics { }) {
                bars.forEachIndexed { index, bar ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Note(bar.label.orEmpty(), color = if (index == picked) Day.colors.ink else Day.colors.inkMuted)
                    }
                }
            }
        }
    }
}

/** The four steps of the calendar. Written on the two strong ones, text switches to [DayColors.onAccent]. */
fun DayColors.heat(share: Float): Pair<Color, Color> = when {
    share <= 0f -> track to ink
    share < 0.5f -> bar.copy(alpha = 0.25f) to ink
    share < 1f -> bar.copy(alpha = 0.85f) to onAccent
    else -> bar to onAccent
}

/**
 * A month as a calendar. [share] is 0 to 1, or null for a day without a record, which is left as an
 * outline so that it cannot be taken for a day on which nothing was done.
 */
@Composable
fun MonthCalendar(
    month: LocalDate,
    weekStart: DayOfWeek,
    today: LocalDate,
    share: (LocalDate) -> Float?,
    spoken: (LocalDate) -> String,
    onPick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    picked: LocalDate? = null,
) {
    val locale = LocalConfiguration.current.locales[0]
    val first = month.withDayOfMonth(1)
    val blanks = (first.dayOfWeek.value - weekStart.value + 7) % 7
    val cells = List(blanks) { null } + (1..first.lengthOfMonth()).map(first::withDayOfMonth)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
            for (index in 0L..6L) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Note(weekStart.plus(index).getDisplayName(TextStyle.NARROW, locale))
                }
            }
        }
        for (week in cells.chunked(7)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                for (date in week) Cell(date, today, picked, share, spoken, onPick, Modifier.weight(1f))
                repeat(7 - week.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Cell(
    date: LocalDate?,
    today: LocalDate,
    picked: LocalDate?,
    share: (LocalDate) -> Float?,
    spoken: (LocalDate) -> String,
    onPick: (LocalDate) -> Unit,
    modifier: Modifier,
) {
    // Square on a phone, but not huge on a tablet.
    val box = modifier.widthIn(max = 56.dp).aspectRatio(1.15f)
    if (date == null) return Box(box)
    val value = if (date > today) null else share(date)
    val colors = Day.colors
    val (fill, text) = if (value == null) Color.Transparent to colors.inkMuted else colors.heat(value)
    val shape = RoundedCornerShape(12.dp)
    Box(
        box
            .clip(shape)
            .background(fill)
            .then(
                when {
                    date == picked -> Modifier.border(2.dp, colors.ink, shape)
                    value == null && date <= today -> Modifier.border(1.dp, colors.track, shape)
                    else -> Modifier
                },
            )
            .selectable(selected = date == picked, enabled = date <= today) { onPick(date) }
            .semantics { contentDescription = spoken(date) },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "${date.dayOfMonth}",
            Modifier.clearAndSetSemantics { },
            style = if (date == today) Type.label else Type.note,
            color = text,
        )
    }
}

@Composable
fun CalendarLegend(low: String, high: String, modifier: Modifier = Modifier) {
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Note(low)
        for (step in listOf(0f, 0.3f, 0.7f, 1f)) {
            Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(Day.colors.heat(step).first))
        }
        Note(high)
        Box(Modifier.padding(start = Space.m).size(14.dp).border(1.dp, Day.colors.track, RoundedCornerShape(4.dp)))
        Note(stringResource(R.string.no_record))
    }
}
