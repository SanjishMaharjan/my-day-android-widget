package com.myday.app

import com.myday.app.domain.MINUTE
import com.myday.app.domain.Moment
import com.myday.app.domain.Phase
import com.myday.app.domain.Settings
import com.myday.app.domain.TimerState
import com.myday.app.domain.TimerStatus
import com.myday.app.domain.formatClock
import com.myday.app.domain.next
import com.myday.app.domain.pause
import com.myday.app.domain.ready
import com.myday.app.domain.reset
import com.myday.app.domain.resume
import com.myday.app.domain.session
import com.myday.app.domain.start
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusTest {
    private val zone = ZoneId.of("Asia/Kathmandu")
    private val wall = ZonedDateTime.of(2027, 1, 4, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val begin = Moment(wall, 1_000, boot = 1)

    private fun after(minutes: Long) =
        Moment(begin.wallMillis + minutes * MINUTE, begin.sinceBootMillis + minutes * MINUTE, 1)

    private val running = TimerState(taskId = "t", taskTitle = "Letter").start(begin, "s")

    @Test
    fun `time left follows from the clock, and pauses do not count`() {
        assertEquals(15 * MINUTE, running.left(after(10)))
        val paused = running.pause(after(10))
        assertEquals(15 * MINUTE, paused.left(after(60)))
        val resumed = paused.resume(after(60))
        assertEquals(10 * MINUTE, resumed.left(after(65)))
        assertFalse(resumed.isOver(after(74)))
        assertTrue(resumed.isOver(after(75)))
        assertEquals(0, resumed.left(after(500)))
    }

    @Test
    fun `changing the clock does not change a running timer`() {
        val changed = after(10).copy(wallMillis = begin.wallMillis - 5 * 3_600_000)
        assertEquals(15 * MINUTE, running.left(changed))
    }

    @Test
    fun `after a restart of the phone the wall clock takes over`() {
        val rebooted = Moment(begin.wallMillis + 10 * MINUTE, 3_000, boot = 2)
        assertEquals(15 * MINUTE, running.left(rebooted))
        // Even if the clock is then behind, time never runs backwards.
        assertEquals(25 * MINUTE, running.left(rebooted.copy(wallMillis = 0)))
    }

    @Test
    fun `buttons pressed twice or at the wrong time change nothing`() {
        val idle = TimerState()
        assertEquals(idle, idle.pause(begin))
        assertEquals(idle, idle.resume(begin))
        assertEquals(running, running.resume(after(5)))
        val paused = running.pause(after(5))
        assertEquals(paused, paused.pause(after(9)))
    }

    @Test
    fun `a finished session ends on time even when noticed late`() {
        val session = running.session(after(90), zone)!!
        assertTrue(session.completed)
        assertEquals(25 * MINUTE, session.focusedMillis)
        assertEquals(after(25).wallMillis, session.endedAt)
        assertEquals("Letter", session.taskTitle)
        assertEquals(LocalDate.of(2027, 1, 4).toEpochDay(), session.day)
    }

    @Test
    fun `a stopped session is kept as interrupted, with pauses left out`() {
        val session = running.pause(after(5)).resume(after(20)).session(after(23), zone)!!
        assertFalse(session.completed)
        assertEquals(8 * MINUTE, session.focusedMillis)
        assertEquals(after(23).wallMillis, session.endedAt)
        // Also when it is stopped while paused.
        assertEquals(5 * MINUTE, running.pause(after(5)).session(after(60), zone)!!.focusedMillis)
    }

    @Test
    fun `a session past midnight belongs to the day it began`() {
        val late = begin.copy(wallMillis = ZonedDateTime.of(2027, 1, 4, 23, 50, 0, 0, zone).toInstant().toEpochMilli())
        val end = late.copy(wallMillis = late.wallMillis + 25 * MINUTE, sinceBootMillis = late.sinceBootMillis + 25 * MINUTE)
        assertEquals(LocalDate.of(2027, 1, 4).toEpochDay(), TimerState().start(late, "s").session(end, zone)!!.day)
    }

    @Test
    fun `breaks and unused timers leave no session`() {
        assertNull(TimerState().session(begin, zone))
        assertNull(TimerState(phase = Phase.SHORT_BREAK).start(begin, "s").session(after(5), zone))
        assertNull(running.reset().session(after(5), zone))
        assertNull(running.session(begin, zone))
    }

    @Test
    fun `the long break comes after the chosen number of sessions`() {
        val settings = Settings(focusMinutes = 50, shortBreakMinutes = 10, longBreakMinutes = 30, roundsBeforeLongBreak = 2)
        var timer = TimerState().ready(Phase.FOCUS, settings)
        assertEquals(50 * MINUTE, timer.plannedMillis)
        val phases = List(5) {
            timer = timer.next(settings)
            timer.phase to timer.plannedMillis / MINUTE
        }
        assertEquals(
            listOf(
                Phase.SHORT_BREAK to 10L, Phase.FOCUS to 50L, Phase.LONG_BREAK to 30L, Phase.FOCUS to 50L,
                Phase.SHORT_BREAK to 10L,
            ),
            phases,
        )
        assertEquals(TimerStatus.IDLE, timer.status)
    }

    @Test
    fun `clock text rounds up and handles hours`() {
        assertEquals("25:00", formatClock(25 * MINUTE))
        assertEquals("25:00", formatClock(25 * MINUTE - 999))
        assertEquals("00:01", formatClock(1))
        assertEquals("00:00", formatClock(0))
        assertEquals("1:30:00", formatClock(90 * MINUTE))
    }
}
