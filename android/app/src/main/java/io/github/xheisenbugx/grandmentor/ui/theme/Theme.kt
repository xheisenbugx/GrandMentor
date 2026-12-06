package io.github.xheisenbugx.grandmentor.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Radii (--r-xs .. --r-xl) and the 4px spacing scale (--sp-1 .. --sp-10). */
object Radius {
    val xs = 4.dp
    val sm = 6.dp
    val md = 10.dp
    val lg = 14.dp
    val xl = 20.dp
    val full = 999.dp
}

object Space {
    val s1 = 4.dp
    val s2 = 8.dp
    val s3 = 12.dp
    val s4 = 16.dp
    val s5 = 20.dp
    val s6 = 24.dp
    val s7 = 32.dp
    val s8 = 40.dp
    val s9 = 48.dp
    val s10 = 64.dp
}

private fun scheme(c: GmColors) = if (c.isDark) {
    darkColorScheme(
        primary = c.primary,
        onPrimary = Color.White,
        primaryContainer = c.primaryFill,
        onPrimaryContainer = Color.White,
        secondary = c.accent,
        onSecondary = Color.White,
        tertiary = c.gold,
        background = c.bg,
        onBackground = c.text,
        surface = c.surface,
        onSurface = c.text,
        surfaceVariant = c.surface2,
        onSurfaceVariant = c.textMuted,
        surfaceContainerLowest = c.surfaceSunken,
        surfaceContainerLow = c.bgElev,
        surfaceContainer = c.surface,
        surfaceContainerHigh = c.surface2,
        surfaceContainerHighest = c.surface3,
        outline = c.borderStrong,
        outlineVariant = c.border,
        error = c.danger,
        onError = Color.White,
        scrim = c.overlay,
    )
} else {
    lightColorScheme(
        primary = c.primaryFill,
        onPrimary = Color.White,
        primaryContainer = c.primarySoft,
        onPrimaryContainer = c.primaryText,
        secondary = c.accent,
        onSecondary = Color.White,
        tertiary = c.gold,
        background = c.bg,
        onBackground = c.text,
        surface = c.surface,
        onSurface = c.text,
        surfaceVariant = c.surface2,
        onSurfaceVariant = c.textMuted,
        surfaceContainerLowest = c.surface,
        surfaceContainerLow = c.bgElev,
        surfaceContainer = c.surface,
        surfaceContainerHigh = c.surface2,
        surfaceContainerHighest = c.surface3,
        outline = c.borderStrong,
        outlineVariant = c.border,
        error = c.dangerFill,
        onError = Color.White,
        scrim = c.overlay,
    )
}

private val GmShapes = Shapes(
    extraSmall = RoundedCornerShape(Radius.xs),
    small = RoundedCornerShape(Radius.sm),
    medium = RoundedCornerShape(Radius.md),
    large = RoundedCornerShape(Radius.lg),
    extraLarge = RoundedCornerShape(Radius.xl),
)

/** GrandMentor's look: the web tokens as both Material 3 roles and [gm] for exact web colours. */
@Composable
fun GrandMentorTheme(dark: Boolean = true, content: @Composable () -> Unit) {
    val colors = if (dark) DarkColors else LightColors
    CompositionLocalProvider(LocalGmColors provides colors) {
        MaterialTheme(colorScheme = scheme(colors), typography = GmTypography, shapes = GmShapes, content = content)
    }
}

/** The current web-token palette. */
val gm: GmColors
    @Composable @ReadOnlyComposable get() = LocalGmColors.current
