package com.myday.app

import android.app.Application
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.test.core.app.ApplicationProvider
import com.myday.app.design.GlassSteps
import com.myday.app.design.atGlass
import com.myday.app.design.skyAt
import java.time.LocalTime
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Glass takes the colour of what is behind it, so text is checked against every sky, light and dark. */
@RunWith(RobolectricTestRunner::class)
class ContrastTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun color(id: Int) = Color(app.getColor(id))

    private fun ratio(a: Color, b: Color): Float {
        val (low, high) = listOf(a.luminance(), b.luminance()).sorted()
        return (high + 0.05f) / (low + 0.05f)
    }

    @Test
    fun textIsReadableOnGlassAtAnyHour() {
        val problems = mutableListOf<String>()
        fun need(name: String, text: Color, surface: Color, least: Float) {
            val ratio = ratio(text, surface)
            if (ratio < least) problems += "$name $ratio"
        }
        for (night in listOf(false, true)) {
            RuntimeEnvironment.setQualifiers(if (night) "+night" else "+notnight")
            val ink = color(R.color.ink)
            val muted = color(R.color.ink_muted)
            val accent = color(R.color.accent)
            for (hour in 0..23) for (sky in skyAt(LocalTime.of(hour, 0), night).all) for (step in GlassSteps.indices) {
                val where = "night=$night hour=$hour glass=$step"
                val pane = color(R.color.glass_fill).atGlass(step, color(R.color.menu)).compositeOver(sky)
                val tile = color(R.color.tile_fill).compositeOver(pane)
                need("$where ink on sky", ink, sky, 4.5f)
                for (surface in listOf(pane, tile)) {
                    need("$where ink", ink, surface, 4.5f)
                    need("$where muted", muted, surface, 4.5f)
                    need("$where accent", accent, surface, 4.5f)
                }
                // These two are only ever drawn straight on a pane.
                need("$where alert", color(R.color.alert), pane, 4.5f)
                need("$where bar", color(R.color.bar), pane, 3f)
                // Day numbers on the calendar's strong steps, and on its faint one.
                val bar = color(R.color.bar)
                need("$where calendar strong", color(R.color.on_accent), bar.copy(alpha = 0.85f).compositeOver(pane), 4.5f)
                need("$where calendar faint", ink, bar.copy(alpha = 0.25f).compositeOver(pane), 4.5f)
            }
            need("night=$night button", color(R.color.on_accent), accent, 4.5f)
            // Frosted widget glass over the worst wallpapers: pure black and pure white.
            val fills = if (night) listOf(0xD922315A, 0xD9111B38) else listOf(0xD9F7FAFF, 0xD9DCE8F8)
            for (fill in fills) for (wallpaper in listOf(Color.Black, Color.White)) {
                val glass = Color(fill).compositeOver(wallpaper)
                need("night=$night widget ink", ink, glass, 4.5f)
                need("night=$night widget muted", muted, glass, 4.5f)
            }
        }
        assertTrue(problems.distinct().joinToString("\n"), problems.isEmpty())
    }
}
