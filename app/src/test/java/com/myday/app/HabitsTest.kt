package com.myday.app

import com.myday.app.domain.Habit
import com.myday.app.domain.HabitLog
import com.myday.app.domain.Plan
import com.myday.app.domain.Repeat
import com.myday.app.domain.Share
import com.myday.app.domain.Streaks
import com.myday.app.domain.dueReminders
import com.myday.app.domain.habitItems
import com.myday.app.domain.nextReminder
import com.myday.app.domain.plannedOn
import com.myday.app.domain.share
import com.myday.app.domain.streaks
import com.myday.app.domain.weekOf
import com.myday.app.domain.weekdayBit
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalDate
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitsTest {
    // A Monday.
    private val mon = LocalDate.of(2027, 1, 4).toEpochDay()
    private val daily = Habit("Read", mon - 100)
    private val gym = daily.copy(
        repeat = Repeat.WEEKDAYS, weekdays = weekdayBit(MONDAY) or weekdayBit(WEDNESDAY) or weekdayBit(FRIDAY),
    )
    private val thrice = daily.copy(repeat = Repeat.WEEKLY, perWeek = 3)

    private fun Habit.streaks(today: Long, vararg days: Long) = streaks(days.toSet(), today, MONDAY)

    @Test
    fun `daily streak survives an unfinished today and ends with a missed day`() {
        assertEquals(Streaks(3, 3), daily.streaks(mon, mon - 2, mon - 1, mon))
        assertEquals(Streaks(2, 2), daily.streaks(mon, mon - 2, mon - 1))
        assertEquals(Streaks(0, 2), daily.streaks(mon, mon - 3, mon - 2))
        assertEquals(Streaks(1, 3), daily.streaks(mon, mon - 6, mon - 5, mon - 4, mon))
        assertEquals(Streaks(0, 0), daily.streaks(mon))
    }

    @Test
    fun `rest days neither break nor add to a streak`() {
        // Monday, Wednesday, Friday, then Monday. On Tuesday the streak still stands.
        val done = longArrayOf(mon, mon + 2, mon + 4, mon + 7)
        assertEquals(Streaks(4, 4), gym.streaks(mon + 7, *done))
        assertEquals(Streaks(4, 4), gym.streaks(mon + 8, *done))
        // Training on a rest day is not a planned day in a row.
        assertEquals(Streaks(2, 2), gym.streaks(mon + 3, mon, mon + 1, mon + 2))
        // Wednesday missed.
        assertEquals(Streaks(1, 1), gym.streaks(mon + 4, mon, mon + 4))
    }

    @Test
    fun `weekly streak counts weeks that reached the number of days`() {
        val twoWeeks = longArrayOf(mon, mon + 1, mon + 2, mon + 8, mon + 10, mon + 13)
        assertEquals(Streaks(2, 2), thrice.streaks(mon + 13, *twoWeeks))
        // The third week is still running.
        assertEquals(Streaks(2, 2), thrice.streaks(mon + 15, *twoWeeks))
        // It ended without a single day.
        assertEquals(Streaks(0, 2), thrice.streaks(mon + 21, *twoWeeks))
    }

    @Test
    fun `a week begins where the user's calendar says`() {
        assertEquals(mon, weekOf(mon + 6, MONDAY))
        assertEquals(mon - 1, weekOf(mon, SUNDAY))
        assertEquals(mon + 6, weekOf(mon + 6, SUNDAY))
        // Saturday and Sunday: one week from Monday on, two weeks from Sunday on.
        val twice = thrice.copy(perWeek = 2)
        assertEquals(1, twice.streaks(setOf(mon + 5, mon + 6), mon + 6, MONDAY).current)
        assertEquals(0, twice.streaks(setOf(mon + 5, mon + 6), mon + 6, SUNDAY).current)
    }

    @Test
    fun `schedules know their days`() {
        assertEquals(listOf(0L, 2L, 4L), (0L..6L).filter { gym.plannedOn(mon + it) })
        assertTrue((0L..6L).all { daily.plannedOn(mon + it) && thrice.plannedOn(mon + it) })
        // The last bit too: Sunday.
        assertTrue(daily.copy(repeat = Repeat.WEEKDAYS, weekdays = weekdayBit(SUNDAY)).plannedOn(mon + 6))
    }

    @Test
    fun `completion rate counts planned days only`() {
        assertEquals(Share(2, 3), gym.share(mon..mon + 6, setOf(mon, mon + 1, mon + 4), MONDAY))
        assertEquals(Share(1, 7), daily.share(mon..mon + 6, setOf(mon), MONDAY))
        assertNull(gym.share(mon + 5..mon + 6, emptySet(), MONDAY).fraction)
    }

    @Test
    fun `a weekly habit always counts its number of days, whichever they are`() {
        fun share(vararg days: Long) = thrice.share(mon..mon + 6, days.toSet(), MONDAY)
        assertEquals(Share(0, 3), share())
        assertEquals(Share(1, 3), share(mon))
        assertEquals(Share(1, 3), share(mon + 6))
        assertEquals(Share(3, 3), share(mon, mon + 3, mon + 6))
        // More than asked is not more than everything.
        assertEquals(Share(3, 3), share(mon, mon + 1, mon + 2, mon + 3))
        // Every possible week adds up.
        for (mask in 0 until 128) {
            val days = (0L..6L).filter { mask shr it.toInt() and 1 == 1 }.map { mon + it }.toLongArray()
            assertEquals("$mask", Share(minOf(days.size, 3), 3), share(*days))
        }
    }

    @Test
    fun `days before a habit began and after it was archived do not count`() {
        val short = daily.copy(createdOn = mon + 2, archivedOn = mon + 5)
        assertEquals(Share(1, 3), short.share(mon..mon + 6, setOf(mon + 2), MONDAY))
    }

    @Test
    fun `today lists planned habits and lets a finished week rest`() {
        fun logs(habit: Habit, vararg days: Long) = habit.id to days.map { HabitLog(habit.id, it, 1, 1) }
        val plan = Plan(
            habits = listOf(daily, gym.copy(id = "gym"), thrice.copy(id = "3"), daily.copy(id = "old", archivedOn = mon)),
            habitLogs = mapOf(logs(thrice.copy(id = "3"), mon, mon + 1, mon + 2), logs(daily, mon + 3)),
        )
        // Thursday: a rest day for the gym, and three days are done already.
        assertEquals(listOf(daily.id), plan.habitItems(mon + 3, MONDAY).map { it.habit.id })
        // On Wednesday the third day still shows as done.
        assertEquals(listOf(daily.id, "gym", "3"), plan.habitItems(mon + 2, MONDAY).map { it.habit.id })
    }

    @Test
    fun `a raised target leaves finished days finished`() {
        val water = daily.copy(kind = com.myday.app.domain.HabitKind.COUNT, target = 10)
        val plan = Plan(habits = listOf(water), habitLogs = mapOf(water.id to listOf(HabitLog(water.id, mon - 1, 8, 8))))
        assertEquals(1, plan.habitItems(mon, MONDAY).single().streak)
    }

    private fun at(time: String) = ZonedDateTime.parse(time)

    @Test
    fun `next reminder skips rest days and archived habits`() {
        val eight = gym.copy(reminderMinute = 8 * 60)
        assertEquals(at("2027-01-04T08:00+05:45[Asia/Kathmandu]"), nextReminder(listOf(eight), at("2027-01-04T07:59+05:45[Asia/Kathmandu]")))
        assertEquals(at("2027-01-06T08:00+05:45[Asia/Kathmandu]"), nextReminder(listOf(eight), at("2027-01-04T08:00+05:45[Asia/Kathmandu]")))
        assertNull(nextReminder(listOf(eight.copy(archivedOn = mon), daily), at("2027-01-04T07:00Z[UTC]")))
        // Once a week on Monday: the next one is a full week away.
        val monday = eight.copy(weekdays = weekdayBit(DayOfWeek.MONDAY))
        assertEquals(at("2027-01-11T08:00Z[UTC]"), nextReminder(listOf(monday), at("2027-01-04T08:00Z[UTC]")))
    }

    @Test
    fun `a reminder keeps its local time when the clocks change`() {
        val eight = daily.copy(reminderMinute = 8 * 60)
        val next = nextReminder(listOf(eight), at("2027-03-27T09:00+01:00[Europe/Paris]"))!!
        assertEquals(at("2027-03-28T08:00+02:00[Europe/Paris]"), next)
    }

    @Test
    fun `only unfinished habits of that minute are due`() {
        val a = daily.copy(id = "a", reminderMinute = 480)
        val b = daily.copy(id = "b", reminderMinute = 480)
        val c = daily.copy(id = "c", reminderMinute = 500)
        val plan = Plan(habits = listOf(a, b, c), habitLogs = mapOf("a" to listOf(HabitLog("a", mon, 1, 1))))
        assertEquals(listOf("b"), plan.dueReminders(mon, 480, MONDAY).map { it.id })
        assertFalse(plan.dueReminders(mon + 1, 480, MONDAY).any { it.id == "c" })
    }
}
