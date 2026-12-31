package com.myday.app

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.myday.app.domain.ThemeChoice
import com.myday.app.domain.WidgetGlass
import com.myday.app.domain.WidgetSection
import com.myday.app.widget.CompactWidget
import com.myday.app.widget.DashboardWidget
import com.myday.app.widget.FocusWidget
import com.myday.app.widget.UsageWidget
import java.time.format.TextStyle
import java.util.Locale
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class WidgetPicturesTest : Pictures() {
    @Test
    fun dashboardWidgetAtEverySize() {
        val sizes = mapOf(
            "small" to DashboardWidget.SMALL,
            "wide" to DashboardWidget.WIDE,
            "tall" to DpSize(150.dp, 300.dp),
            "large" to DpSize(320.dp, 560.dp),
            "largest-bucket" to DashboardWidget.LARGE,
        )
        for (access in listOf(true, false)) {
            fill(access)
            for ((name, size) in sizes) for ((night, mode) in modes(access)) {
                val label = "$name-$mode"
                val shown = widget("widget-$label", size, night)
                val style = if (size.width < 250.dp) TextStyle.SHORT else TextStyle.FULL
                assertTrue("$label: $shown", today.dayOfWeek.getDisplayName(style, Locale.getDefault()) in shown)
                assertTrue("$label: $shown", ("Usage Access is off" in shown) == !access)
                assertTrue("$label: $shown", ("Screen time" in shown) == access)
                if (name == "tall" || name == "large") {
                    assertTrue("$label: $shown", shown.containsAll(listOf("Finish motivation letter", "Carried over")))
                }
                if (name == "large") assertTrue("$label: $shown", shown.containsAll(listOf("Drink water", "5/8", "Habits")))
            }
        }
    }

    @Test
    @Config(sdk = [29])
    fun widgetsOnAndroid10() {
        fill(true)
        for ((night, mode) in modes(true)) {
            val shown = widget("android10-$mode", DpSize(320.dp, 400.dp), night)
            assertTrue("$shown", "3h 12m" in shown)
            widget("android10-usage-$mode", DpSize(320.dp, 380.dp), night, UsageWidget())
        }
    }

    @Test
    fun emptyWidget() {
        widget("widget-large-empty", DpSize(320.dp, 400.dp), night = false)
    }

    @Test
    fun widgetGlassAndTheme() {
        for (glass in WidgetGlass.entries) {
            fill(true) { it.copy(widgetGlass = glass) }
            widget("glass-${glass.name.lowercase()}", DpSize(320.dp, 200.dp), night = false)
        }
        // Dark chosen in the app while the phone is light, and the other way round.
        fill(true) { it.copy(theme = ThemeChoice.DARK) }
        widget("theme-dark-on-light", DpSize(320.dp, 380.dp), night = false, UsageWidget())
        fill(true) { it.copy(theme = ThemeChoice.LIGHT) }
        widget("theme-light-on-dark", DpSize(320.dp, 380.dp), night = true, UsageWidget())
    }

    @Test
    fun widgetSectionsCanBeHidden() {
        fill(true) { it.copy(widgetSections = setOf(WidgetSection.HABITS)) }
        val shown = widget("sections-habits", DpSize(320.dp, 300.dp), night = false)
        assertTrue("$shown", "Habits" in shown && "To do" !in shown && "Goals" !in shown && "Screen time" !in shown)
        widget("sections-habits-small", DashboardWidget.SMALL, night = false)
    }

    /** Source of the pictures in res/drawable-nodpi. */
    @Test
    fun pickerPreviews() {
        fill(true) { it.copy(widgetGlass = WidgetGlass.SOLID, screenLimitMillis = 4 * 3_600_000L) }
        widget("preview", DpSize(320.dp, 420.dp), night = false)
        widget("preview_compact", DpSize(250.dp, 50.dp), night = false, CompactWidget())
        widget("preview_focus", DpSize(280.dp, 110.dp), night = false, FocusWidget())
        widget("preview_usage", DpSize(300.dp, 250.dp), night = false, UsageWidget())
    }
}
