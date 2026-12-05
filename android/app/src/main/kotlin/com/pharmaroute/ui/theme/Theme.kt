package com.pharmaroute.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Teal = Color(0xFF0B6E5F)
private val TealLight = Color(0xFF7DD8C4)

private val LightColors = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB8EFE1),
    onPrimaryContainer = Color(0xFF00201A),
    secondary = Color(0xFF4A635D),
    tertiary = Color(0xFF3F6375),
    error = Color(0xFFB3261E),
    errorContainer = Color(0xFFF9DEDC),
)

private val DarkColors = darkColorScheme(
    primary = TealLight,
    onPrimary = Color(0xFF00382E),
    primaryContainer = Color(0xFF005144),
    onPrimaryContainer = Color(0xFFB8EFE1),
    secondary = Color(0xFFB1CCC4),
    tertiary = Color(0xFFA6CCE0),
    error = Color(0xFFF2B8B5),
    errorContainer = Color(0xFF8C1D18),
)

/** Status colours used for badges, readable in light and dark mode. */
object Badges {
    val emergency = Color(0xFFC62828)
    val first = Color(0xFF1565C0)
    val last = Color(0xFF6A1B9A)
    val fridge = Color(0xFF00838F)
    val signature = Color(0xFF5D4037)
    val cod = Color(0xFF2E7D32)
}

/** Slightly larger type than default: the app is read at arm's length in a car. */
private val AppTypography = Typography().run {
    copy(
        bodyLarge = bodyLarge.copy(fontSize = 17.sp),
        bodyMedium = bodyMedium.copy(fontSize = 15.sp),
        titleMedium = titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
        labelLarge = labelLarge.copy(fontSize = 15.sp),
    )
}

@Composable
fun PharmaRouteTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = AppTypography,
        content = content,
    )
}

val MonoDigits = TextStyle(fontWeight = FontWeight.Bold)
