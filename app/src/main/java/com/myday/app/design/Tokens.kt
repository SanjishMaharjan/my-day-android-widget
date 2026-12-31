package com.myday.app.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myday.app.R

/*
 * The My Day design system. Screens take every colour, text style, corner and gap from here.
 * Colour values live in res/values/colors.xml and res/values-night/colors.xml, because the
 * widget reads the same ones.
 */

data class DayColors(
    val ink: Color,
    val inkMuted: Color,
    val accent: Color,
    val onAccent: Color,
    val bar: Color,
    val alert: Color,
    val alertFill: Color,
    val sun: Color,
    val menu: Color,
    val glassFill: Color,
    val glassEdgeTop: Color,
    val glassEdgeBottom: Color,
    val tileFill: Color,
    val track: Color,
)

private val LocalDayColors = staticCompositionLocalOf<DayColors> { error("Use MyDayTheme") }

private val Display = FontFamily(Font(R.font.display_semibold, FontWeight.SemiBold))
private val Body = FontFamily(
    Font(R.font.body_regular, FontWeight.Normal),
    Font(R.font.body_medium, FontWeight.Medium),
    Font(R.font.body_semibold, FontWeight.SemiBold),
)

/** Bricolage Grotesque for names of things and figures; Figtree for everything you read. */
object Type {
    val day = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-0.8).sp)
    val figure = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = (-0.5).sp)
    val figureSmall = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 26.sp, letterSpacing = (-0.2).sp)
    val title = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp)
    val body = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp)
    val reading = TextStyle(fontFamily = Body, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp)
    val label = TextStyle(fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp)
    val note = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp)
}

object Space {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
}

/** The bigger the surface, the rounder: pane, then tile, then control. */
object Shape {
    val pane = RoundedCornerShape(28.dp)
    val tile = RoundedCornerShape(18.dp)
    val control = RoundedCornerShape(percent = 50)
}

object Day {
    val colors: DayColors @Composable get() = LocalDayColors.current
}

@Composable
fun MyDayTheme(content: @Composable () -> Unit) {
    val colors = DayColors(
        ink = colorResource(R.color.ink),
        inkMuted = colorResource(R.color.ink_muted),
        accent = colorResource(R.color.accent),
        onAccent = colorResource(R.color.on_accent),
        bar = colorResource(R.color.bar),
        alert = colorResource(R.color.alert),
        alertFill = colorResource(R.color.alert_fill),
        sun = colorResource(R.color.sun),
        menu = colorResource(R.color.menu),
        glassFill = colorResource(R.color.glass_fill),
        glassEdgeTop = colorResource(R.color.glass_edge_top),
        glassEdgeBottom = colorResource(R.color.glass_edge_bottom),
        tileFill = colorResource(R.color.tile_fill),
        track = colorResource(R.color.track),
    )
    // Menus, dialogs and snackbars are standard Material parts dressed in the same tokens.
    val base = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
    val material = base.copy(
        primary = colors.accent,
        onPrimary = colors.onAccent,
        surface = colors.menu,
        onSurface = colors.ink,
        onSurfaceVariant = colors.inkMuted,
        surfaceContainer = colors.menu,
        surfaceContainerHigh = colors.menu,
        inverseSurface = colors.ink,
        inverseOnSurface = colors.menu,
        inversePrimary = colors.menu,
    )
    CompositionLocalProvider(LocalDayColors provides colors) {
        MaterialTheme(
            colorScheme = material,
            typography = Typography(
                bodyLarge = Type.body,
                bodyMedium = Type.reading,
                labelLarge = Type.label,
                headlineSmall = Type.title,
            ),
            content = content,
        )
    }
}
