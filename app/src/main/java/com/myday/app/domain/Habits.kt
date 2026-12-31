package com.myday.app.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/** [current] and [longest] count planned days, or whole weeks for a [Repeat.WEEKLY] habit. */
data class Streaks(val current: Int, val longest: Int)

data class Share(val done: Int, val all: Int) {
    /** Null when nothing was planned: that is not the same as 0%. */
    val fraction: Double? get() = if (all == 0) null else done.toDouble() / all
}

fun weekdayBit(day: DayOfWeek): Int = 1 shl (day.value - 1)

/** The first day of the week that [day] is in. */
fun weekOf(day: Long, weekStart: DayOfWeek): Long =
    LocalDate.ofEpochDay(day).with(TemporalAdjusters.previousOrSame(weekStart)).toEpochDay()

/** False on a rest day. A weekly habit can be done on any day. */
fun Habit.plannedOn(day: Long): Boolean = when (repeat) {
    Repeat.DAILY, Repeat.WEEKLY -> true
    Repeat.WEEKDAYS -> weekdays and weekdayBit(LocalDate.ofEpochDay(day).dayOfWeek) != 0
}

/**
 * Streaks over planned days only, so a rest day neither breaks nor adds to one. The day (or week) that
 * is still running does not break a streak either.
 */
fun Habit.streaks(doneDays: Set<Long>, today: Long, weekStart: DayOfWeek): Streaks {
    val first = doneDays.minOrNull() ?: return Streaks(0, 0)
    var run = 0
    var longest = 0
    fun step(done: Boolean, stillOpen: Boolean) {
        if (done) run++ else if (!stillOpen) run = 0
        longest = maxOf(longest, run)
    }
    if (repeat == Repeat.WEEKLY) {
        val perWeekStart = doneDays.groupingBy { weekOf(it, weekStart) }.eachCount()
        val current = weekOf(today, weekStart)
        for (week in weekOf(first, weekStart)..current step 7) {
            step((perWeekStart[week] ?: 0) >= perWeek, stillOpen = week == current)
        }
    } else {
        for (day in first..today) if (plannedOn(day)) step(day in doneDays, stillOpen = day == today)
    }
    return Streaks(run, longest)
}

/**
 * Whether [day] counts towards the completion rate.
 *
 * A habit done "3 days a week" has no fixed days. A day counts when it was done (up to the three), or
 * when it was needed to still reach three. So one day done out of three always comes to 1 of 3.
 */
fun Habit.countsOn(day: Long, doneDays: Set<Long>, weekStart: DayOfWeek): Boolean {
    if (day < createdOn && day !in doneDays) return false
    if (archivedOn != null && day >= archivedOn && day !in doneDays) return false
    if (repeat != Repeat.WEEKLY) return plannedOn(day)
    val start = weekOf(day, weekStart)
    val missing = perWeek - (start until day).count { it in doneDays }
    if (missing <= 0) return false
    if (day in doneDays) return true
    // The week a habit was created in is not held against it.
    return start >= createdOn && start + 7 - day <= missing
}

fun Habit.share(days: LongRange, doneDays: Set<Long>, weekStart: DayOfWeek): Share {
    val counted = days.filter { countsOn(it, doneDays, weekStart) }
    return Share(counted.count { it in doneDays }, counted.size)
}

/** When the next reminder of any habit is due, strictly after [now]. */
fun nextReminder(habits: List<Habit>, now: ZonedDateTime): ZonedDateTime? = habits
    .filter { it.archivedOn == null && it.reminderMinute != null }
    .mapNotNull { habit ->
        (0L..7L).firstNotNullOfOrNull { ahead ->
            val date = now.toLocalDate().plusDays(ahead)
            // Through a local time, so 08:00 stays 08:00 when the clocks change.
            date.atTime(habit.reminderMinute!! / 60, habit.reminderMinute % 60).atZone(now.zone)
                .takeIf { habit.plannedOn(date.toEpochDay()) && it.isAfter(now) }
        }
    }
    .minOrNull()

/** The habits to remind of at [minute] on [day]: planned, and not done yet. */
fun Plan.dueReminders(day: Long, minute: Int, weekStart: DayOfWeek): List<Habit> =
    habitItems(day, weekStart).filter { it.habit.reminderMinute == minute && !it.done }.map { it.habit }
