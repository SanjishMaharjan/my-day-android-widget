package com.myday.app.domain

import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.roundToInt

/** How [day] went, or is going so far. */
fun Plan.reportFor(day: Long, settings: Settings, weekStart: DayOfWeek): DailyReport {
    val activeGoals = goals.filter { it.createdOn <= day || day in goalDays[it.id].orEmpty() }
    val counted = habits.map { it to habitDays(it.id) }.filter { (habit, days) -> habit.countsOn(day, days, weekStart) }
    return DailyReport(
        day = day,
        tasksDone = tasks.count { it.doneOn == day },
        tasksOpen = tasks.count { it.day <= day && (it.doneOn == null || it.doneOn > day) },
        goalsDone = activeGoals.count { day in goalDays[it.id].orEmpty() },
        goalsAll = activeGoals.size,
        habitsDone = counted.count { (_, days) -> day in days },
        habitsDue = counted.size,
        focusMillis = focus[day] ?: 0,
        taskTarget = settings.taskTarget,
        focusTargetMillis = settings.focusTargetMinutes?.times(MINUTE),
    )
}

// ---- Productivity score ----

enum class ScorePart(val weight: Int) { TASKS(30), HABITS(30), FOCUS(20), GOALS(20) }

/** [parts] holds only what counted that day, each from 0 to 1. */
data class Score(val value: Int, val parts: Map<ScorePart, Double>)

/**
 * The weighted average of the parts that applied that day. A part with nothing planned is left out and
 * its weight is shared among the others, so having no habits does not cost points. Null if nothing applied.
 */
fun DailyReport.score(): Score? {
    val parts = buildMap {
        val tasksPlanned = taskTarget ?: (tasksDone + tasksOpen)
        if (tasksPlanned > 0) put(ScorePart.TASKS, tasksDone.toDouble() / tasksPlanned)
        if (habitsDue > 0) put(ScorePart.HABITS, habitsDone.toDouble() / habitsDue)
        if (focusTargetMillis != null && focusTargetMillis > 0) {
            put(ScorePart.FOCUS, focusMillis.toDouble() / focusTargetMillis)
        }
        if (goalsAll > 0) put(ScorePart.GOALS, goalsDone.toDouble() / goalsAll)
    }.mapValues { it.value.coerceIn(0.0, 1.0) }
    if (parts.isEmpty()) return null
    val points = parts.entries.sumOf { (part, share) -> part.weight * share }
    return Score((100 * points / parts.keys.sumOf { it.weight }).roundToInt(), parts)
}

// ---- Weeks and months ----

enum class Span { WEEK, MONTH }

enum class Metric { SCORE, TASKS, HABITS, FOCUS, SCREEN, MOBILE, WIFI }

/** One day as far as it is known. A missing half means "no record", never zero. */
data class DayRecord(val day: Long, val report: DailyReport? = null, val usage: DailyUsage? = null) {
    fun value(metric: Metric): Double? = when (metric) {
        Metric.SCORE -> report?.score()?.value?.toDouble()
        Metric.TASKS -> report?.tasksDone?.toDouble()
        Metric.HABITS -> report?.let { Share(it.habitsDone, it.habitsDue).fraction }
        Metric.FOCUS -> report?.focusMillis?.toDouble()
        Metric.SCREEN -> usage?.screenMillis?.toDouble()
        Metric.MOBILE -> usage?.mobileBytes?.toDouble()
        Metric.WIFI -> usage?.wifiBytes?.toDouble()
    }
}

/** The days of the week or month [back] steps before the one with [today]. */
fun spanDays(span: Span, today: LocalDate, back: Int, weekStart: DayOfWeek): LongRange = when (span) {
    Span.WEEK -> (weekOf(today.toEpochDay(), weekStart) - 7L * back).let { it..it + 6 }
    Span.MONTH -> today.withDayOfMonth(1).minusMonths(back.toLong()).let {
        it.toEpochDay()..it.plusMonths(1).toEpochDay() - 1
    }
}

/**
 * The headline for [metric]: a total for things that add up, and otherwise an average over the days
 * with a record. Null if no day has one.
 */
fun List<DayRecord>.headline(metric: Metric): Double? = when (metric) {
    Metric.TASKS, Metric.FOCUS, Metric.MOBILE, Metric.WIFI ->
        mapNotNull { it.value(metric) }.takeIf { it.isNotEmpty() }?.sum()
    // Every planned habit weighs the same, on busy and quiet days alike.
    Metric.HABITS -> mapNotNull { it.report }.let { days ->
        Share(days.sumOf { it.habitsDone }, days.sumOf { it.habitsDue }).fraction
    }
    Metric.SCORE, Metric.SCREEN -> average(metric)
}

private fun List<DayRecord>.average(metric: Metric): Double? =
    mapNotNull { it.value(metric) }.takeIf { it.isNotEmpty() }?.average()

/**
 * The change from [before] as a fraction, by average day. That keeps a week that is only half over, or a
 * month with missing days, comparable. [today] is left out, because it is not finished.
 */
fun List<DayRecord>.changeFrom(before: List<DayRecord>, metric: Metric, today: Long): Double? {
    val now = filter { it.day < today }.average(metric) ?: return null
    val then = before.average(metric) ?: return null
    return if (then == 0.0) null else now / then - 1
}
