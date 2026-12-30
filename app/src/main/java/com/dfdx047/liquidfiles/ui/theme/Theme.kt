// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.theme

import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.dfdx047.liquidfiles.ui.i18n.AppLang
import com.dfdx047.liquidfiles.ui.i18n.LocalAppLang
import com.dfdx047.liquidfiles.ui.i18n.currentAppLang
import java.util.Locale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.dfdx047.liquidfiles.data.settings.AppSettings
import com.dfdx047.liquidfiles.data.settings.AppThemeMode

// ---------------------------------------------------------------- paletas base

val LiquidCyan = Color(0xFF22D3EE)
val LiquidViolet = Color(0xFF8B5CF6)
val DeepBackground = Color(0xFF060913)
val DeepSurface = Color(0xFF0B1020)
val TextPrimary = Color(0xFFE8EEF9)
val TextSecondary = Color(0xFF9AA7BD)

/** Preto puro para telas OLED (opção "pureBlack" nas Configurações). */
val PureBlack = Color(0xFF000000)

// Synthwave (anos 80)
val SynthNight = Color(0xFF0D061A)
val SynthNightSurface = Color(0xFF140926)
val SynthMagenta = Color(0xFFFF2A85)
val SynthNeonCyan = Color(0xFF00F0FF)
val SynthElectricViolet = Color(0xFF9D4EDD)

private val SynthwaveColorScheme = darkColorScheme(
    primary = SynthNeonCyan,
    onPrimary = Color(0xFF003238),
    primaryContainer = Color(0xFF0E5E6B),
    onPrimaryContainer = Color(0xFFCFFAFE),
    secondary = SynthElectricViolet,
    onSecondary = Color(0xFF1D0038),
    tertiary = SynthMagenta,
    onTertiary = Color(0xFF3D0020),
    background = SynthNight,
    onBackground = Color(0xFFF1E8FF),
    surface = SynthNightSurface,
    onSurface = Color(0xFFF1E8FF),
    surfaceVariant = Color(0xFF221240),
    onSurfaceVariant = Color(0xFFB9A8D6),
    outline = Color(0xFF4A3A6B),
    error = Color(0xFFFF5C8A),
    onError = Color(0xFF3D0016),
)

/** Mistura linear entre duas cores (t = 0 → a, t = 1 → b). */
private fun mix(a: Color, b: Color, t: Float): Color = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = a.alpha + (b.alpha - a.alpha) * t,
)

/** Esquema escuro limpo (estilo Material 3 dark/AMOLED) com cor de destaque fixa. */
private fun solidDarkScheme(accent: Color): ColorScheme {
    val onAccent = if (accent.luminance() > 0.5f) Color(0xFF0B0F14) else Color.White
    return darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = mix(accent, Color.Black, 0.55f),
        onPrimaryContainer = Color.White,
        secondary = mix(accent, Color.White, 0.25f),
        onSecondary = onAccent,
        tertiary = mix(accent, Color.Black, 0.35f),
        onTertiary = Color.White,
        background = Color(0xFF060608),
        onBackground = Color(0xFFECECF1),
        surface = Color(0xFF101014),
        onSurface = Color(0xFFECECF1),
        surfaceVariant = Color(0xFF1A1A21),
        onSurfaceVariant = Color(0xFFA2A2B0),
        outline = Color(0xFF3C3C46),
        error = Color(0xFFFF6B7A),
        onError = Color(0xFF4C0013),
    )
}

// ---------------------------------------------------------------- paleta viva

/**
 * Paleta dinâmica exposta via [LocalLiquidPalette]: os componentes
 * (LiquidGlass, LiquidAmbientBackground, FrostedScrollEdge) leem daqui
 * para se adaptar ao tema ativo sem depender de constantes fixas.
 */
data class LiquidPalette(
    val mode: AppThemeMode,
    val accent: Color,
    val accent2: Color,
    val background: Color,
    val surface: Color,
    /** Cor da faixa de vidro fosco nas bordas de rolagem. */
    val frost: Color,
    val frostAlpha: Float,
    /** Linha especular sutil na borda (Liquid Glass). */
    val specular: Boolean,
    /** Reflexo neon nas bordas (Synthwave). */
    val neon: Boolean,
    val neonA: Color,
    val neonB: Color,
    val blurIntensity: Float = 0.65f,
    val transparency: Float = 0.55f,
    val pureBlack: Boolean = false,
)

private val LiquidGlassPalette = LiquidPalette(
    mode = AppThemeMode.LIQUID_GLASS,
    accent = LiquidCyan,
    accent2 = LiquidViolet,
    background = DeepBackground,
    surface = DeepSurface,
    frost = Color(0xFF0A1226),
    frostAlpha = 0.55f,
    specular = true,
    neon = false,
    neonA = SynthMagenta,
    neonB = SynthNeonCyan,
)

val LocalLiquidPalette = staticCompositionLocalOf { LiquidGlassPalette }

/**
 * Escala de opacidade (0,35–1,0) aplicada ao vidro de barras inferiores e
 * painéis flutuantes. Quem fornece o valor decide a opacidade; o padrão é 1.
 */
val LocalGlassOpacity = staticCompositionLocalOf { 1f }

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

/** Esquema escuro profundo do Liquid Glass tingido pela cor de destaque. */
private fun liquidDarkScheme(accent: Color): ColorScheme {
    val onAccent = if (accent.luminance() > 0.5f) Color(0xFF04222B) else Color.White
    return darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = mix(accent, Color.Black, 0.55f),
        onPrimaryContainer = Color.White,
        secondary = mix(accent, Color.White, 0.25f),
        onSecondary = onAccent,
        tertiary = mix(accent, Color.Black, 0.35f),
        onTertiary = Color.White,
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
}

/**
 * Variante "Preto Puro" (OLED) de um [ColorScheme]: fundo e superfície vão a
 * #000000 (pixels desligados); [surfaceVariant] recebe um quase-preto levemente
 * tingido para manter a hierarquia de superfícies visível.
 */
private fun ColorScheme.asPureBlack(surfaceVariant: Color = Color(0xFF0C0C10)): ColorScheme = copy(
    background = PureBlack,
    onBackground = TextPrimary,
    surface = PureBlack,
    surfaceVariant = surfaceVariant,
)

/**
 * Tema do app conforme as preferências:
 *  - Liquid Glass (padrão): fundo escuro profundo + orbes animados, com cor
 *    de destaque personalizada ou Material You (Android 12+) tingindo orbes,
 *    brilhos, botões e seleções.
 *  - Sólido: Material You (Android 12+) ou esquema escuro limpo com cor fixa.
 *  - Synthwave: roxo-noite + neon magenta/ciano.
 *
 * Com [AppSettings.pureBlack] ativo, o fundo e a superfície de qualquer tema
 * vão a #000000 (Preto Puro para telas OLED), preservando orbes, brilhos e
 * transparências do estilo Liquid Glass sobre o preto.
 */
@Composable
fun LiquidFilesTheme(
    settings: AppSettings = AppSettings(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    // Cor de destaque efetiva (Material You tem prioridade quando ativo)
    val dynamicScheme = if (settings.materialYou && supportsDynamic) {
        runCatching { dynamicDarkColorScheme(context) }.getOrNull()
    } else {
        null
    }
    val chosenAccent = when {
        settings.themeMode == AppThemeMode.SYNTHWAVE -> SynthNeonCyan
        dynamicScheme != null -> dynamicScheme.primary
        else -> settings.accent.corHex.toColor()
    }
    val pureBlack = settings.pureBlack
    val scheme = when (settings.themeMode) {
        AppThemeMode.LIQUID_GLASS -> {
            val base = if (dynamicScheme != null) {
                // Cores dinâmicas do papel de parede, mantendo o fundo profundo
                dynamicScheme.copy(
                    background = DeepBackground,
                    onBackground = TextPrimary,
                    surface = DeepSurface,
                    onSurface = TextPrimary,
                    surfaceVariant = Color(0xFF141B2E),
                    onSurfaceVariant = TextSecondary,
                    outline = Color(0xFF3C4A63),
                )
            } else {
                liquidDarkScheme(chosenAccent)
            }
            if (pureBlack) base.asPureBlack(surfaceVariant = Color(0xFF0E1424)) else base
        }
        AppThemeMode.SYNTHWAVE ->
            if (pureBlack) SynthwaveColorScheme.asPureBlack(Color(0xFF1A0E30))
            else SynthwaveColorScheme
        AppThemeMode.SOLID -> {
            val base = solidDarkScheme(chosenAccent)
            if (pureBlack) base.asPureBlack() else base
        }
    }
    val palette = when (settings.themeMode) {
        AppThemeMode.LIQUID_GLASS -> LiquidGlassPalette.copy(
            accent = scheme.primary,
            accent2 = if (scheme.primary == LiquidCyan) {
                LiquidViolet
            } else {
                mix(scheme.primary, LiquidViolet, 0.5f)
            },
        ).let { base ->
            if (pureBlack) base.copy(background = PureBlack, surface = PureBlack, frost = PureBlack)
            else base
        }
        AppThemeMode.SYNTHWAVE -> LiquidPalette(
            mode = AppThemeMode.SYNTHWAVE,
            accent = SynthNeonCyan,
            accent2 = SynthElectricViolet,
            background = if (pureBlack) PureBlack else SynthNight,
            surface = if (pureBlack) Color(0xFF07040E) else SynthNightSurface,
            frost = if (pureBlack) Color(0xFF07040E) else Color(0xFF160A2E),
            frostAlpha = 0.68f,
            specular = false,
            neon = true,
            neonA = SynthMagenta,
            neonB = SynthNeonCyan,
        )
        AppThemeMode.SOLID -> LiquidPalette(
            mode = AppThemeMode.SOLID,
            accent = scheme.primary,
            accent2 = scheme.tertiary,
            background = if (pureBlack) PureBlack else scheme.background,
            surface = if (pureBlack) PureBlack else scheme.surfaceVariant,
            frost = if (pureBlack) PureBlack else scheme.background,
            frostAlpha = 0.92f,
            specular = false,
            neon = false,
            neonA = scheme.tertiary,
            neonB = scheme.primary,
        )
    }.copy(
        blurIntensity = settings.liquidBlurIntensity.coerceIn(0f, 1f),
        transparency = settings.liquidTransparency.coerceIn(0.15f, 0.95f),
        pureBlack = pureBlack,
    )
    val cfg = LocalConfiguration.current
    val locale = if (!cfg.locales.isEmpty) cfg.locales[0] else Locale.getDefault()
    val appLang = when (settings.appLanguage) {
        "pt" -> AppLang.PT
        "es" -> AppLang.ES
        "en" -> AppLang.EN
        else -> currentAppLang(locale)
    }
    androidx.compose.runtime.CompositionLocalProvider(
        LocalLiquidPalette provides palette,
        LocalAppLang provides appLang,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = LiquidTypography,
            content = content,
        )
    }
}

private fun Long.toColor(): Color = Color(this)