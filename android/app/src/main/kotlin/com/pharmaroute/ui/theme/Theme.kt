package com.pharmaroute.ui.theme

import android.provider.Settings
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private fun prColorScheme(p: PRPalette): ColorScheme {
    val base = if (p.isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = PRColors.Sky,
        onPrimary = Color.White,
        primaryContainer = PRColors.Sky.copy(alpha = p.tintAlpha),
        onPrimaryContainer = p.skyInk,
        secondary = PRColors.Grape,
        onSecondary = Color.White,
        secondaryContainer = p.surfaceHigh,
        onSecondaryContainer = p.textPrimary,
        tertiary = PRColors.Mint,
        onTertiary = PRColors.OnBright,
        background = p.background,
        onBackground = p.textPrimary,
        surface = p.surface,
        onSurface = p.textPrimary,
        surfaceVariant = p.background,
        onSurfaceVariant = p.textSecondaryAccessible,
        surfaceTint = Color.Transparent,
        surfaceBright = p.surface,
        surfaceDim = p.background,
        surfaceContainerLowest = p.surface,
        surfaceContainerLow = p.surface,
        surfaceContainer = p.surface,
        surfaceContainerHigh = p.surface,
        surfaceContainerHighest = p.surfaceHigh,
        outline = p.textSecondary,
        outlineVariant = p.divider,
        error = p.coralInk,
        onError = if (p.isDark) PRColors.OnBright else Color.White,
        inverseSurface = p.textPrimary,
        inverseOnSurface = p.surface,
        inversePrimary = PRColors.Sky,
        scrim = Color.Black,
    )
}

/** True when the user turned animations off ("Remove animations" / animator scale 0). */
val LocalReduceMotion = staticCompositionLocalOf { false }

@Composable
fun PharmaRouteTheme(darkTheme: Boolean = false, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val palette = if (darkTheme) PRPalette.Dark else PRPalette.Light
    // PRColors reads this global, so set it before anything below draws.
    if (PRColors.palette != palette) PRColors.palette = palette
    val scheme = remember(palette) { prColorScheme(palette) }
    val typography = remember(palette) { prMaterialTypography() }
    CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
        MaterialTheme(
            colorScheme = scheme,
            typography = typography,
            shapes = PRMaterialShapes,
            content = content,
        )
    }
}
