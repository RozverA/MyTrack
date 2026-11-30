package com.hobbytrack.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.hobbytrack.app.R

/**
 * Типографика. Dot-matrix — только внутри приложения (FR-6.4).
 * ТTF dot-matrix шрифта добавляется на этапе 3; пока fallback на системный моноширинный,
 * чтобы сборка не падала и верстка не менялась.
 */
val DotMatrixFamily: FontFamily = FontFamily.Monospace

val HobbyTypography = Typography(
    headlineMedium = TextStyle(fontFamily = DotMatrixFamily, fontSize = 28.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontFamily = DotMatrixFamily, fontSize = 20.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.Default, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.Default, fontSize = 14.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
)
