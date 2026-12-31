package com.myday.app

import androidx.glance.appwidget.compose
import com.myday.app.domain.Settings
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class AppTourTest : Pictures() {
    /** Every screen from top to bottom, and nothing on it without room. */
    private fun tour(suffix: String, hour: Int) {
        allowAccess(true)
        fill(true)
        showApp(hour)
        waitForText("Call the bank")
        picture("app-today$suffix")
        scrollTo("All habits")
        picture("app-today-habits$suffix")
        for ((name, marker) in listOf("Usage" to "Last 7 days", "Focus" to "Next session", "Reports" to "Week summary", "Settings" to "Daily limits")) {
            tab(name)
            waitForText(marker)
            compose.waitForIdle()
            picture("app-${name.lowercase()}$suffix")
        }
    }

    @Test
    fun tourLight() = tour("", 10)

    @Test
    @Config(qualifiers = "+night")
    fun tourDark() = tour("-dark", 18)

    @Test
    @Config(qualifiers = "w1000dp-h700dp-land-mdpi")
    fun tourTablet() = tour("-tablet", 10)

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.3f)
    fun tourSmallPhoneLargeText() = tour("-small", 10)

    /** On a very tall screen, so each picture holds the whole page. */
    @Test
    @Config(qualifiers = "w411dp-h3000dp-mdpi")
    fun wholePages() = tour("-whole", 10)
}
