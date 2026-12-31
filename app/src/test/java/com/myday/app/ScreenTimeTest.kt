package com.myday.app

import com.myday.app.domain.ScreenEventType.ACTIVITY_PAUSED
import com.myday.app.domain.ScreenEventType.ACTIVITY_RESUMED
import com.myday.app.domain.ScreenEventType.SCREEN_OFF
import com.myday.app.domain.ScreenEventType.SCREEN_ON
import com.myday.app.domain.*
import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenTimeTest {
    private fun total(vararg events: ScreenEvent, from: Long = 1000, to: Long = 2000) =
        screenTimeMillis(events.toList(), from, to)

    private fun resumed(t: Long, a: String = "a") = ScreenEvent(ACTIVITY_RESUMED, t, a)
    private fun paused(t: Long, a: String = "a") = ScreenEvent(ACTIVITY_PAUSED, t, a)
    private fun on(t: Long) = ScreenEvent(SCREEN_ON, t)
    private fun off(t: Long) = ScreenEvent(SCREEN_OFF, t)

    @Test fun `no events`() = assertEquals(0, total())

    @Test fun `sessions add up`() =
        assertEquals(150, total(resumed(1100), paused(1200), resumed(1300, "b"), paused(1350, "b")))

    @Test fun `session across midnight counts only today's part`() =
        assertEquals(100, total(resumed(500), paused(1100)))

    @Test fun `session wholly yesterday counts nothing`() = assertEquals(0, total(resumed(500), paused(900)))

    @Test fun `app still open counts until now`() = assertEquals(400, total(resumed(1600)))

    @Test fun `split screen counts once`() =
        assertEquals(300, total(resumed(1100), resumed(1200, "b"), paused(1300), paused(1400, "b")))

    @Test fun `lock screen does not count`() =
        assertEquals(150, total(resumed(1100), off(1200), on(1500), resumed(1700), paused(1750)))

    @Test fun `crashed activity stops at screen off`() =
        assertEquals(100, total(resumed(1100), off(1200), on(1300)))

    @Test fun `activity started just before the screen turns on counts from screen on`() =
        assertEquals(100, total(off(1100), resumed(1190), on(1200), paused(1300)))

    @Test fun `pause without a resume is harmless`() = assertEquals(0, total(paused(1100)))

    @Test fun `apps are timed separately and sorted`() {
        val events = listOf(
            resumed(1100, "mail/A"), paused(1150, "mail/A"),
            resumed(1150, "mail/B"), paused(1200, "mail/B"),
            resumed(1200, "web/A"), off(1500), on(1600),
        )
        assertEquals(listOf("web" to 300L, "mail" to 100L), appTimes(events, 1000, 2000))
    }

    @Test fun `durations`() {
        assertEquals("0m", formatDuration(59_999))
        assertEquals("59m", formatDuration(59 * 60_000L))
        assertEquals("3h", formatDuration(180 * 60_000L))
        assertEquals("3h 5m", formatDuration(185 * 60_000L))
    }
}
