package com.pharmaroute.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.pharmaroute.R

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

/** The five spec type styles. */
object PRType {
    private val LargeTitleBase = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 41.sp,
        letterSpacing = (-0.02).em,
    )

    /** Colour follows the current light or dark palette. */
    val LargeTitle: TextStyle get() = LargeTitleBase.copy(color = PRColors.TextPrimary)
    val Title = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp,
        letterSpacing = (-0.01).em,
    )
    val Headline = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp,
        letterSpacing = (-0.01).em,
    )
    val Body = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 17.sp, lineHeight = 22.sp,
        letterSpacing = (-0.01).em,
    )
    private val CaptionBase = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp,
    )

    /** Secondary text; colour follows the current light or dark palette. */
    val Caption: TextStyle get() = CaptionBase.copy(color = PRColors.TextSecondaryAccessible)

    /** Label for filled buttons. Bold 19sp counts as "large text" for WCAG (3:1 on accent fills). */
    val Button = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 24.sp,
    )
}

/** Built per palette so text colours match light or dark mode. */
fun prMaterialTypography() = Typography(
    displayLarge = PRType.LargeTitle,
    displayMedium = PRType.LargeTitle,
    displaySmall = PRType.LargeTitle.copy(fontSize = 28.sp, lineHeight = 34.sp),
    headlineLarge = PRType.LargeTitle,
    headlineMedium = PRType.Title.copy(fontSize = 28.sp, lineHeight = 34.sp),
    headlineSmall = PRType.Title,
    titleLarge = PRType.Title,
    titleMedium = PRType.Headline,
    titleSmall = PRType.Headline.copy(fontSize = 15.sp, lineHeight = 20.sp),
    bodyLarge = PRType.Body,
    bodyMedium = PRType.Body.copy(fontSize = 15.sp, lineHeight = 20.sp),
    bodySmall = PRType.Caption,
    labelLarge = PRType.Headline.copy(fontSize = 15.sp, lineHeight = 20.sp),
    labelMedium = PRType.Caption.copy(fontWeight = FontWeight.Medium),
    labelSmall = PRType.Caption.copy(fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium),
)
