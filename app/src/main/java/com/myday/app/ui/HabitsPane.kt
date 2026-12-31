package com.myday.app.ui

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.myday.app.R
import com.myday.app.design.Day
import com.myday.app.design.GlassIconButton
import com.myday.app.design.Note
import com.myday.app.design.Pane
import com.myday.app.design.PaneTitle
import com.myday.app.design.QuietButton
import com.myday.app.design.Reading
import com.myday.app.design.RoundCheck
import com.myday.app.design.Shape
import com.myday.app.design.Space
import com.myday.app.design.Type
import com.myday.app.domain.DayView
import com.myday.app.domain.Habit
import com.myday.app.domain.HabitItem
import com.myday.app.domain.HabitKind
import com.myday.app.domain.Repeat
import com.myday.app.domain.weekdayBit
import com.myday.app.streakText
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle

const val MINUTE_STEP = 5

/** Today's habits, with a way to the full list. */
@Composable
fun HabitsPane(day: DayView, onLog: (HabitItem, Int) -> Unit, onOpen: (Page) -> Unit) = Pane {
    PaneTitle(stringResource(R.string.habits)) { DoneCount(day.habits.count { it.done }, day.habits.size) }
    if (day.habits.isEmpty()) Reading(stringResource(R.string.app_no_habits), Modifier.padding(top = Space.xs))
    for (item in day.habits) key(item.habit.id) {
        HabitRow(item, { onLog(item, it) }, { onOpen(Page.Habit(item.habit.id)) })
    }
    QuietButton(stringResource(R.string.all_habits), { onOpen(Page.Habits) }, Modifier.padding(top = Space.m))
}

/** The mark logs the habit, and the name opens it. */
@Composable
fun HabitRow(item: HabitItem, onLog: (Int) -> Unit, onOpen: () -> Unit) {
    val habit = item.habit
    val spoken = stringResource(if (item.done) R.string.done_item else R.string.open_item, habit.title)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(48.dp)
                .clip(Shape.control)
                .toggleable(value = item.done, role = Role.Checkbox) { done -> onLog(if (done) habit.target else 0) }
                .semantics { contentDescription = spoken },
            contentAlignment = Alignment.CenterStart,
        ) { RoundCheck(item.done) }
        Column(
            Modifier.weight(1f).clip(Shape.tile).clickable(onClick = onOpen).padding(vertical = Space.m),
        ) {
            Text(habit.title, style = Type.body, color = if (item.done) Day.colors.inkMuted else Day.colors.ink)
            Note(habitStatus(item))
        }
        if (habit.kind != HabitKind.YES_NO) {
            val step = if (habit.kind == HabitKind.MINUTES) MINUTE_STEP else 1
            GlassIconButton(
                R.drawable.ic_remove, stringResource(R.string.less_of, habit.title),
                { onLog(item.amount - step) }, enabled = item.amount > 0,
            )
            GlassIconButton(
                R.drawable.ic_add, stringResource(R.string.more_of, habit.title), { onLog(item.amount + step) },
                tint = Day.colors.accent,
            )
        }
    }
}

/** "3/8 today", "Day 2 of 3 this week", and the streak once there is one. */
@Composable
private fun habitStatus(item: HabitItem): String {
    val habit = item.habit
    val parts = buildList {
        when (habit.kind) {
            HabitKind.YES_NO -> Unit
            HabitKind.COUNT -> add(stringResource(R.string.count_today, item.amount, habit.target))
            HabitKind.MINUTES -> add(stringResource(R.string.minutes_done, item.amount, habit.target))
        }
        if (habit.repeat == Repeat.WEEKLY) add(stringResource(R.string.week_progress, item.weekDone, habit.perWeek))
        if (item.streak > 1) add(pluralStringResource(streakText(habit), item.streak, item.streak))
    }
    return if (parts.isEmpty()) scheduleText(habit) else parts.joinToString(", ")
}

@Composable
fun scheduleText(habit: Habit): String {
    val locale = LocalConfiguration.current.locales[0]
    return when (habit.repeat) {
        Repeat.DAILY -> stringResource(R.string.every_day)
        Repeat.WEEKLY -> pluralStringResource(R.plurals.days_a_week, habit.perWeek, habit.perWeek)
        Repeat.WEEKDAYS -> DayOfWeek.entries.filter { habit.weekdays and weekdayBit(it) != 0 }
            .joinToString(", ") { it.getDisplayName(TextStyle.SHORT, locale) }
    }
}

@Composable
fun targetText(habit: Habit): String? = when (habit.kind) {
    HabitKind.YES_NO -> null
    HabitKind.COUNT -> pluralStringResource(R.plurals.times_a_day, habit.target, habit.target)
    HabitKind.MINUTES -> pluralStringResource(R.plurals.minutes_a_day, habit.target, habit.target)
}

fun timeText(context: Context, minuteOfDay: Int): String {
    val time = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
    val pattern = DateFormat.getBestDateTimePattern(
        context.resources.configuration.locales[0], if (DateFormat.is24HourFormat(context)) "Hm" else "hm",
    )
    return time.format(java.time.format.DateTimeFormatter.ofPattern(pattern, context.resources.configuration.locales[0]))
}
