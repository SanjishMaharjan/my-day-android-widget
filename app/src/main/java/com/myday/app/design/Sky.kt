package com.myday.app.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import java.time.LocalTime

/** Three colours from the top of the sky to the horizon. */
data class Sky(val top: Color, val middle: Color, val horizon: Color) {
    val all get() = listOf(top, middle, horizon)
}

/** The sky at [time]. Light skies stay pale and dark ones deep, so text on them is always readable. */
fun skyAt(time: LocalTime, dark: Boolean): Sky = when (time.hour) {
    in 5..7 ->
        if (dark) Sky(Color(0xFF14204A), Color(0xFF292A52), Color(0xFF452F47))
        else Sky(Color(0xFFAFCBEE), Color(0xFFE3D6E4), Color(0xFFFFD6B8))
    in 8..16 ->
        if (dark) Sky(Color(0xFF0E2450), Color(0xFF14305C), Color(0xFF1C3D66))
        else Sky(Color(0xFF9CC7F2), Color(0xFFC3DEF7), Color(0xFFE9F3FB))
    in 17..19 ->
        if (dark) Sky(Color(0xFF1B1B4B), Color(0xFF32254F), Color(0xFF4B2F41))
        else Sky(Color(0xFFB5BDEB), Color(0xFFE6C6DC), Color(0xFFFFCDAE))
    else ->
        if (dark) Sky(Color(0xFF0A1230), Color(0xFF14204A), Color(0xFF1B274D))
        else Sky(Color(0xFFB3C1EC), Color(0xFFCBD5F2), Color(0xFFE2E6F6))
}

@Composable
fun SkyBackdrop(sky: Sky, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(sky.all))) { content() }
}

/** Where the sun stands on an arc from midnight (left) to midnight (right). */
private fun arcPoint(fraction: Float, width: Float, height: Float): Offset {
    val lift = 1f - (2f * fraction - 1f) * (2f * fraction - 1f)
    return Offset(width * fraction, height * (1f - lift))
}

/** The day as the sun's path: the bright part is over, the faint part is still to come. */
@Composable
fun DayArc(time: LocalTime, modifier: Modifier = Modifier) = SunArc(time.toSecondOfDay() / 86_400f, modifier)

/** The same path for any stretch of time: the focus timer uses it for a session. */
@Composable
fun SunArc(fraction: Float, modifier: Modifier = Modifier) {
    val sun = Day.colors.sun
    val passed = Day.colors.ink
    val ahead = Day.colors.track
    Canvas(modifier) {
        val inset = 14f * density
        fun point(f: Float) =
            arcPoint(f, size.width - 2 * inset, size.height - 2 * inset) + Offset(inset, inset)

        fun arc(from: Float, to: Float) = Path().apply {
            val steps = 60
            for (i in 0..steps) {
                val p = point(from + (to - from) * i / steps)
                if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
            }
        }
        val line = Stroke(2f * density)
        drawPath(arc(0f, fraction), passed.copy(alpha = 0.55f), style = line)
        drawPath(arc(fraction, 1f), ahead, style = line)
        val centre = point(fraction)
        drawCircle(
            Brush.radialGradient(listOf(sun.copy(alpha = 0.55f), Color.Transparent), centre, 46f * density),
            radius = 46f * density,
            center = centre,
        )
        drawCircle(sun, radius = 11f * density, center = centre)
    }
}
