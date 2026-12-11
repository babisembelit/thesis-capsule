package com.thesis_capsule.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** Headings use Android's own serif font, like a printed letter. */
private fun heading(size: TextUnit, lineHeight: TextUnit) = TextStyle(
    fontFamily = FontFamily.Serif,
    fontWeight = FontWeight.Bold,
    fontSize = size,
    lineHeight = lineHeight,
)

private fun body(size: TextUnit, lineHeight: TextUnit, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontWeight = weight, fontSize = size, lineHeight = lineHeight)

val Typography = Typography(
    displaySmall = heading(38.sp, 46.sp),
    headlineMedium = heading(30.sp, 38.sp),
    headlineSmall = heading(26.sp, 34.sp),
    titleLarge = heading(21.sp, 28.sp),
    titleMedium = heading(17.sp, 24.sp),
    bodyLarge = body(16.sp, 23.sp),
    bodyMedium = body(15.sp, 21.sp),
    bodySmall = body(13.sp, 18.sp),
    labelLarge = body(15.sp, 20.sp, FontWeight.SemiBold),
)
