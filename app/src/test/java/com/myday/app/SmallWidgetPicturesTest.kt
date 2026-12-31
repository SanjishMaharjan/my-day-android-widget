package com.myday.app

import com.myday.app.widget.CompactWidget
import com.myday.app.widget.FocusWidget
import com.myday.app.widget.UsageWidget
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class SmallWidgetPicturesTest : Pictures() {
    @Test
    fun compactWidgetAtEverySize() {
        fill(true)
        for ((name, size) in mapOf(
            "tiny" to CompactWidget.TINY, "strip" to CompactWidget.STRIP, "square" to CompactWidget.SQUARE, "panel" to CompactWidget.PANEL,
        )) for ((night, mode) in modes(true)) {
            val shown = widget("compact-$name-$mode", size, night, CompactWidget())
            // The important task comes first.
            assertTrue("$name: $shown", "Call the bank" in shown)
        }
        runBlocking { day.data.deleteAll() }
        assertTrue("Nothing planned" in widget("compact-empty", CompactWidget.STRIP, false, CompactWidget()))
    }

    @Test
    fun focusWidgetAtEverySize() {
        fill(true)
        val sizes = mapOf("square" to FocusWidget.SQUARE, "wide" to FocusWidget.WIDE, "large" to FocusWidget.LARGE)
        for ((name, size) in sizes) for ((night, mode) in modes(true)) {
            assertTrue("25:00" in widget("focus-$name-$mode", size, night, FocusWidget()))
        }
        runBlocking {
            day.focus.setTask("x", "Finish motivation letter")
            day.focus.start()
        }
        for ((name, size) in sizes) {
            val shown = widget("focus-$name-running", size, false, FocusWidget())
            assertTrue("$shown", shown.any { it == "25:00" || it.startsWith("24:5") })
        }
    }

    @Test
    fun usageWidgetAtEverySize() {
        fill(true)
        for ((name, size) in mapOf(
            "small" to UsageWidget.SMALL, "wide" to UsageWidget.WIDE, "chart" to UsageWidget.CHART, "full" to UsageWidget.FULL,
        )) for ((night, mode) in modes(true)) {
            val shown = widget("usage-$name-$mode", size, night, UsageWidget())
            assertTrue("$name: $shown", "3h 12m" in shown)
            assertTrue("$name: $shown", ("Messages" in shown) == (name == "full"))
        }
        fill(false)
        assertTrue("Usage Access is off" in widget("usage-no-access", UsageWidget.CHART, false, UsageWidget()))
    }
}
