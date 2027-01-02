package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private fun replayText(size: Int, line: Int, weight: FontWeight) = TextStyle(
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
    letterSpacing = 0.sp
)

val Typography = Typography(
    headlineMedium = replayText(28, 37, FontWeight.Bold),
    titleLarge = replayText(20, 28, FontWeight.Bold),
    titleMedium = replayText(18, 25, FontWeight.Bold),
    titleSmall = replayText(15, 22, FontWeight.SemiBold),
    bodyLarge = replayText(16, 23, FontWeight.Normal),
    bodyMedium = replayText(14, 21, FontWeight.Normal),
    bodySmall = replayText(12, 18, FontWeight.Normal),
    labelLarge = replayText(14, 20, FontWeight.SemiBold),
    labelMedium = replayText(13, 18, FontWeight.Medium),
    labelSmall = replayText(12, 16, FontWeight.Medium)
)
