package com.pharmaroute.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** The colours that differ between light and dark mode. */
@Immutable
data class PRPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textSecondaryAccessible: Color,
    val divider: Color,
    val surfaceHigh: Color,
    val coralInk: Color,
    val mintInk: Color,
    val skyInk: Color,
    val sunshineInk: Color,
    val grapeInk: Color,
    val successInk: Color,
    val warningInk: Color,
    val tintAlpha: Float,
) {
    companion object {
        val Light = PRPalette(
            isDark = false,
            background = Color(0xFFF2F2F7),
            surface = Color(0xFFFFFFFF),
            textPrimary = Color(0xFF1C1C1E),
            textSecondary = Color(0xFF8E8E93),
            textSecondaryAccessible = Color(0xFF6C6C70),
            divider = Color(0xFFE5E5EA),
            surfaceHigh = Color(0xFFE9E9EE),
            // Darker "ink" shades for text drawn in an accent colour (>= 4.8:1 on white and on 14% tints).
            coralInk = Color(0xFFC62828),
            mintInk = Color(0xFF1B7A33),
            skyInk = Color(0xFF0062CC),
            sunshineInk = Color(0xFF8A5A00),
            grapeInk = Color(0xFF8A2BB8),
            successInk = Color(0xFF1B7A33),
            warningInk = Color(0xFFA35200),
            tintAlpha = 0.14f,
        )

        val Dark = PRPalette(
            isDark = true,
            background = Color(0xFF000000),
            surface = Color(0xFF1C1C1E),
            textPrimary = Color(0xFFF2F2F7),
            textSecondary = Color(0xFF8E8E93),
            // >= 4.5:1 on the dark surface and on black.
            textSecondaryAccessible = Color(0xFFAEAEB2),
            divider = Color(0xFF38383A),
            surfaceHigh = Color(0xFF2C2C2E),
            // Lighter "ink" shades so accent text stays readable on dark surfaces and tints.
            coralInk = Color(0xFFFF8A80),
            mintInk = Color(0xFF5EE08A),
            skyInk = Color(0xFF64A8FF),
            sunshineInk = Color(0xFFFFCC4D),
            grapeInk = Color(0xFFD99BFF),
            successInk = Color(0xFF5EE08A),
            warningInk = Color(0xFFFFB84D),
            tintAlpha = 0.22f,
        )
    }
}

/**
 * Design tokens from the spec (Section 5). Neutral and "ink" colours follow the current
 * [palette] (light or dark); accent fills are the same in both.
 */
object PRColors {
    /** Set by [PharmaRouteTheme]. Snapshot state, so everything that reads a colour redraws on change. */
    var palette: PRPalette by mutableStateOf(PRPalette.Light)

    val Background: Color get() = palette.background
    val Surface: Color get() = palette.surface
    val TextPrimary: Color get() = palette.textPrimary

    /** Spec token. Only 3.3:1 on white, so use it for icons and hairline-weight decoration. */
    val TextSecondary: Color get() = palette.textSecondary

    /** Secondary text colour that meets 4.5:1 on both surfaces. */
    val TextSecondaryAccessible: Color get() = palette.textSecondaryAccessible
    val Divider: Color get() = palette.divider
    val SurfaceHigh: Color get() = palette.surfaceHigh

    val Coral = Color(0xFFFF6B6B)
    val Mint = Color(0xFF30D158)
    val Sky = Color(0xFF0A84FF)
    val Sunshine = Color(0xFFFFB800)
    val Grape = Color(0xFFBF5AF2)
    val Success = Color(0xFF34C759)
    val Warning = Color(0xFFFF9F0A)

    /** Dark label colour for text on bright accent fills, in both themes. */
    val OnBright = Color(0xFF1C1C1E)

    val CoralInk: Color get() = palette.coralInk
    val MintInk: Color get() = palette.mintInk
    val SkyInk: Color get() = palette.skyInk
    val SunshineInk: Color get() = palette.sunshineInk
    val GrapeInk: Color get() = palette.grapeInk
    val SuccessInk: Color get() = palette.successInk
    val WarningInk: Color get() = palette.warningInk

    val TINT_ALPHA: Float get() = palette.tintAlpha
}

/**
 * A session's accent: the raw colour for fills and rings, an [ink] shade for text, the label colour
 * to put on a solid [color] fill, and a soft [tint] for backgrounds behind accent elements.
 */
@Immutable
enum class Accent(val token: String, val color: Color, val onColor: Color) {
    Coral("coral", PRColors.Coral, PRColors.OnBright),
    Mint("mint", PRColors.Mint, PRColors.OnBright),
    Sky("sky", PRColors.Sky, Color.White),
    Sunshine("sunshine", PRColors.Sunshine, PRColors.OnBright),
    Grape("grape", PRColors.Grape, Color.White),
    ;

    val ink: Color
        get() = when (this) {
            Coral -> PRColors.CoralInk
            Mint -> PRColors.MintInk
            Sky -> PRColors.SkyInk
            Sunshine -> PRColors.SunshineInk
            Grape -> PRColors.GrapeInk
        }

    val tint: Color get() = color.copy(alpha = PRColors.TINT_ALPHA)

    companion object {
        fun fromToken(token: String?): Accent = entries.firstOrNull { it.token == token } ?: Sky
    }
}
