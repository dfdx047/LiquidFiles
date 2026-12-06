package com.dfdx047.liquidfiles.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val LiquidCyan = Color(0xFF22D3EE)
val LiquidBlue = Color(0xFF3B82F6)
val LiquidViolet = Color(0xFF8B5CF6)
val DeepBackground = Color(0xFF060913)
val DeepSurface = Color(0xFF0B1020)
val TextPrimary = Color(0xFFE8EEF9)
val TextSecondary = Color(0xFF9AA7BD)

private val LiquidColorScheme = darkColorScheme(
    primary = LiquidCyan,
    onPrimary = Color(0xFF00363F),
    primaryContainer = Color(0xFF0E7490),
    onPrimaryContainer = Color(0xFFCFFAFE),
    secondary = LiquidBlue,
    onSecondary = Color(0xFF001B3F),
    tertiary = LiquidViolet,
    onTertiary = Color(0xFF23003A),
    background = DeepBackground,
    onBackground = TextPrimary,
    surface = DeepSurface,
    onSurface = TextPrimary,
    surfaceVariant = Color(0xFF141B2E),
    onSurfaceVariant = TextSecondary,
    outline = Color(0xFF3C4A63),
    error = Color(0xFFFF6B7A),
    onError = Color(0xFF4C0013),
)

private val LiquidTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)

@Composable
fun LiquidFilesTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LiquidColorScheme,
        typography = LiquidTypography,
        content = content,
    )
}