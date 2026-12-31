package com.myday.app.design

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myday.app.R
import com.myday.app.domain.ThemeChoice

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
    val barSoft: Color,
    val shadow: Color,
    val dark: Boolean,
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
    val timer = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 68.sp, lineHeight = 72.sp, letterSpacing = (-2).sp, fontFeatureSettings = "tnum")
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

/** Clearer steps thin the pane out. Solid ones put [solid] behind it, which keeps text readable at night too. */
fun Color.atGlass(step: Int, solid: Color): Color {
    val amount = GlassSteps[step.coerceIn(GlassSteps.indices)]
    return if (amount <= 1f) copy(alpha = alpha * amount) else compositeOver(solid.copy(alpha = amount - 1f))
}

object Day {
    val colors: DayColors @Composable get() = LocalDayColors.current
}

/** From clearest to most solid. The middle one is the value in colors.xml. */
val GlassSteps = listOf(0.7f, 0.85f, 1f, 1.35f, 1.75f)

@Composable
fun MyDayTheme(
    theme: ThemeChoice = ThemeChoice.SYSTEM,
    glass: Int = GlassSteps.size / 2,
    content: @Composable () -> Unit,
) {
    val dark = when (theme) {
        ThemeChoice.SYSTEM -> isSystemInDarkTheme()
        ThemeChoice.LIGHT -> false
        ThemeChoice.DARK -> true
    }
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val colors = remember(context, configuration, dark, glass) {
        val themed = context.createConfigurationContext(
            Configuration(configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            },
        )
        fun color(id: Int) = Color(themed.getColor(id))
        DayColors(
            ink = color(R.color.ink),
            inkMuted = color(R.color.ink_muted),
            accent = color(R.color.accent),
            onAccent = color(R.color.on_accent),
            bar = color(R.color.bar),
            alert = color(R.color.alert),
            alertFill = color(R.color.alert_fill),
            sun = color(R.color.sun),
            menu = color(R.color.menu),
            glassFill = color(R.color.glass_fill).atGlass(glass, color(R.color.menu)),
            glassEdgeTop = color(R.color.glass_edge_top),
            glassEdgeBottom = color(R.color.glass_edge_bottom),
            tileFill = color(R.color.tile_fill),
            track = color(R.color.track),
            barSoft = color(R.color.bar_soft),
            shadow = color(R.color.shadow),
            dark = dark,
        )
    }
    // Menus, dialogs and snackbars are standard Material parts dressed in the same tokens.
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val material = base.copy(
        primary = colors.accent,
        onPrimary = colors.onAccent,
        surface = colors.menu,
        onSurface = colors.ink,
        onSurfaceVariant = colors.inkMuted,
        outline = colors.inkMuted,
        surfaceContainerHighest = colors.track,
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
