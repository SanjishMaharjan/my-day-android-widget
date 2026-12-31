package com.myday.app

import com.myday.app.domain.DailyReport
import com.myday.app.domain.DailyUsage
import com.myday.app.domain.DayRecord
import com.myday.app.domain.Goal
import com.myday.app.domain.Habit
import com.myday.app.domain.HabitLog
import com.myday.app.domain.LimitKind
import com.myday.app.domain.LimitLevel
import com.myday.app.domain.MINUTE
import com.myday.app.domain.Metric
import com.myday.app.domain.Plan
import com.myday.app.domain.ScorePart
import com.myday.app.domain.Settings
import com.myday.app.domain.Span
import com.myday.app.domain.Task
import com.myday.app.domain.changeFrom
import com.myday.app.domain.dueWarnings
import com.myday.app.domain.headline
import com.myday.app.domain.reportFor
import com.myday.app.domain.score
import com.myday.app.domain.spanDays
import com.myday.app.domain.withGiven
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SUNDAY
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportsTest {
    private val mon = LocalDate.of(2027, 1, 4).toEpochDay()

    @Test
    fun `a day's report counts what was planned and done that day`() {
        val habit = Habit("Read", mon - 5, id = "h")
        val plan = Plan(
            tasks = listOf(
                Task("done today", mon, doneOn = mon),
                Task("carried over, still open", mon - 3),
                Task("done a day later", mon, doneOn = mon + 1),
                Task("done yesterday", mon - 1, doneOn = mon - 1),
                Task("for tomorrow", mon, plannedFor = mon + 1),
            ),
            goals = listOf(Goal("a", mon - 9, "a"), Goal("b", mon, "b"), Goal("later", mon + 1, "c")),
            goalDays = mapOf("a" to setOf(mon), "b" to setOf(mon + 1)),
            habits = listOf(habit, habit.copy(id = "i")),
            habitLogs = mapOf("h" to listOf(HabitLog("h", mon, 1, 1))),
            focus = mapOf(mon to 40 * MINUTE),
        )
        assertEquals(
            DailyReport(mon, 1, 2, 1, 2, 1, 2, 40 * MINUTE, 3, 60 * MINUTE),
            plan.reportFor(mon, Settings(taskTarget = 3, focusTargetMinutes = 60), MONDAY),
        )
    }

    @Test
    fun `score is the weighted average of its parts`() {
        val report = DailyReport(
            mon, tasksDone = 1, tasksOpen = 1, goalsDone = 1, goalsAll = 1, habitsDone = 3, habitsDue = 4,
            focusMillis = 15 * MINUTE, focusTargetMillis = 60 * MINUTE,
        )
        // 30 * 0.5 + 30 * 0.75 + 20 * 0.25 + 20 * 1 = 62.5
        assertEquals(63, report.score()!!.value)
        assertEquals(0.75, report.score()!!.parts.getValue(ScorePart.HABITS), 0.0)
    }

    @Test
    fun `parts with nothing planned cost nothing`() {
        assertEquals(100, DailyReport(mon, tasksDone = 2).score()!!.value)
        // 30 * 1 + 20 * 0 over 50.
        assertEquals(60, DailyReport(mon, tasksDone = 2, goalsAll = 3).score()!!.value)
        // Focus counts only against a target.
        assertEquals(setOf(ScorePart.TASKS), DailyReport(mon, tasksDone = 1, focusMillis = 1).score()!!.parts.keys)
        assertNull(DailyReport(mon).score())
    }

    @Test
    fun `doing more than planned stops at 100`() {
        val report = DailyReport(mon, tasksDone = 9, taskTarget = 3, focusMillis = 5 * MINUTE, focusTargetMillis = MINUTE)
        assertEquals(100, report.score()!!.value)
        assertEquals(0, DailyReport(mon, taskTarget = 3).score()!!.value)
    }

    private fun day(day: Long, tasks: Int? = null, screen: Long? = null) = DayRecord(
        day, tasks?.let { DailyReport(day, tasksDone = it, tasksOpen = 1) }, DailyUsage(day, 0, screenMillis = screen),
    )

    @Test
    fun `missing days are left out and never count as zero`() {
        val days = listOf(day(mon, 4, 100), day(mon + 1), day(mon + 2, 0, 300))
        assertEquals(4.0, days.headline(Metric.TASKS)!!, 0.0)
        assertEquals(200.0, days.headline(Metric.SCREEN)!!, 0.0)
        assertNull(days[1].value(Metric.TASKS))
        assertNull(days[1].value(Metric.SCORE))
        assertEquals(0.0, days[2].value(Metric.TASKS)!!, 0.0)
        assertNull(listOf(day(mon + 1)).headline(Metric.TASKS))
        assertNull(listOf(day(mon + 1)).headline(Metric.HABITS))
    }

    @Test
    fun `habit rate weighs every planned habit the same`() {
        val days = listOf(
            DayRecord(mon, DailyReport(mon, habitsDone = 1, habitsDue = 1)),
            DayRecord(mon + 1, DailyReport(mon + 1, habitsDone = 0, habitsDue = 3)),
            DayRecord(mon + 2, DailyReport(mon + 2)),
        )
        assertEquals(0.25, days.headline(Metric.HABITS)!!, 0.0)
        assertNull(days[2].value(Metric.HABITS))
    }

    @Test
    fun `weeks compare by average day without today`() {
        val before = (0L..6L).map { day(mon - 7 + it, 2) }
        val now = listOf(day(mon, 3), day(mon + 1, 3), day(mon + 2, 0))
        assertEquals(0.5, now.changeFrom(before, Metric.TASKS, today = mon + 2)!!, 1e-9)
        // Nothing finished yet, nothing before, or a zero before: no comparison to give.
        assertNull(now.take(1).changeFrom(before, Metric.TASKS, today = mon))
        assertNull(now.changeFrom(emptyList(), Metric.TASKS, mon + 2))
        assertNull(now.changeFrom(listOf(day(mon - 1, 0)), Metric.TASKS, mon + 2))
    }

    @Test
    fun `spans follow the calendar`() {
        val today = LocalDate.of(2028, 3, 1)
        fun days(span: Span, back: Int) = spanDays(span, today, back, SUNDAY)
            .let { LocalDate.ofEpochDay(it.first).toString() to LocalDate.ofEpochDay(it.last).toString() }
        assertEquals("2028-02-27" to "2028-03-04", days(Span.WEEK, 0))
        assertEquals("2028-02-20" to "2028-02-26", days(Span.WEEK, 1))
        assertEquals("2028-02-01" to "2028-02-29", days(Span.MONTH, 1))
        assertEquals("2027-12-01" to "2027-12-31", days(Span.MONTH, 3))
    }

    private fun warnings(mobile: Long?, limit: Long? = 1000, on: Boolean = true) =
        dueWarnings(DailyUsage(mon, 0, mobile), Settings(limit, limitWarnings = on), emptyList())

    @Test
    fun `limit warns at 80 percent and when reached`() {
        assertTrue(warnings(799).isEmpty())
        assertEquals(LimitLevel.NEAR, warnings(800).single().level)
        assertEquals(LimitLevel.NEAR, warnings(999).single().level)
        assertEquals(LimitLevel.REACHED, warnings(1000).single().level)
    }

    @Test
    fun `no warning when off, without a limit or without a reading`() {
        assertTrue(warnings(1000, on = false).isEmpty())
        assertTrue(warnings(1000, limit = null).isEmpty())
        assertTrue(warnings(null).isEmpty())
    }

    @Test
    fun `each warning is given once until the day or the limit changes`() {
        val settings = Settings(1000, limitWarnings = true)
        fun used(mobile: Long, day: Long = mon) = DailyUsage(day, 0, mobile)
        val near = emptyList<com.myday.app.domain.WarningMark>()
            .withGiven(dueWarnings(used(850), settings, emptyList()), mon)
        assertTrue(dueWarnings(used(900), settings, near).isEmpty())
        val reached = dueWarnings(used(1000), settings, near)
        assertEquals(LimitKind.MOBILE_DATA to LimitLevel.REACHED, reached.single().let { it.kind to it.level })
        val given = near.withGiven(reached, mon)
        assertEquals(1, given.size)
        assertTrue(dueWarnings(used(2000), settings, given).isEmpty())
        assertEquals(1, dueWarnings(used(2000, mon + 1), settings, given).size)
        assertEquals(1, dueWarnings(used(1700), settings.copy(mobileLimitBytes = 2000), given).size)
    }
}
