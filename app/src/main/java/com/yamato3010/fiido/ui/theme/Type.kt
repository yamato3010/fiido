package com.yamato3010.fiido.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val defaults = Typography()

internal val FiidoTypography = Typography(
    displaySmall = defaults.displaySmall.copy(
        fontSize = 38.sp,
        lineHeight = 47.sp,
        fontWeight = FontWeight.Black,
        letterSpacing = (-0.8).sp
    ),
    headlineLarge = defaults.headlineLarge.copy(
        fontWeight = FontWeight.ExtraBold,
        lineHeight = 42.sp
    ),
    headlineSmall = defaults.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
    titleLarge = defaults.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = defaults.titleMedium.copy(fontWeight = FontWeight.SemiBold, lineHeight = 24.sp),
    labelLarge = defaults.labelLarge.copy(fontWeight = FontWeight.Bold)
)
