// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.components

import android.os.Build
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.data.settings.AppThemeMode
import com.dfdx047.liquidfiles.ui.theme.DeepBackground
import com.dfdx047.liquidfiles.ui.theme.DeepSurface
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.PureBlack
import com.dfdx047.liquidfiles.ui.theme.SynthElectricViolet
import com.dfdx047.liquidfiles.ui.theme.SynthMagenta
import com.dfdx047.liquidfiles.ui.theme.SynthNeonCyan
import com.dfdx047.liquidfiles.ui.theme.SynthNight
import com.dfdx047.liquidfiles.ui.theme.SynthNightSurface

/** Mistura linear entre duas cores (t = 0 → a, t = 1 → b). */
private fun mix(a: Color, b: Color, t: Float): Color = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = a.alpha + (b.alpha - a.alpha) * t,
)

/**
 * Fundo ambiente adaptado ao tema ativo:
 *  - Preto Puro (OLED): `#000000` real em todos os temas, sem orbes animados.
 *  - Sólido: cor sólida limpa sem animação.
 *  - Liquid Glass / Synthwave: gradiente suave + orbes sutis animados.
 */
@Composable
fun LiquidAmbientBackground(modifier: Modifier = Modifier) {
    val palette = LocalLiquidPalette.current
    if (palette.pureBlack || palette.mode == AppThemeMode.SOLID) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(if (palette.pureBlack) PureBlack else palette.background),
        )
        return
    }

    val blurIntensity = palette.blurIntensity.coerceIn(0f, 1f)
    val transition = rememberInfiniteTransition(label = "orbs")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(14000),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "orbDrift",
    )

    val backgroundGradient = when (palette.mode) {
        AppThemeMode.LIQUID_GLASS -> Brush.verticalGradient(
            0.0f to DeepBackground,
            0.5f to DeepSurface,
            1.0f to DeepBackground,
        )
        AppThemeMode.SYNTHWAVE -> Brush.verticalGradient(
            0.0f to SynthNight,
            0.5f to SynthNightSurface,
            1.0f to SynthNight,
        )
        AppThemeMode.SOLID -> Brush.verticalGradient(
            0.0f to palette.background,
            1.0f to palette.background,
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundGradient),
    ) {
        when (palette.mode) {
            AppThemeMode.LIQUID_GLASS -> {
                val orbMid = mix(palette.accent, palette.accent2, 0.5f)
                Orb(
                    color = palette.accent,
                    size = 380.dp,
                    alignment = Alignment.TopStart,
                    offsetX = (-90 + drift * 40).dp,
                    offsetY = (-110 + drift * 30).dp,
                    alpha = 0.45f,
                    blurIntensity = blurIntensity,
                )
                Orb(
                    color = orbMid,
                    size = 420.dp,
                    alignment = Alignment.CenterEnd,
                    offsetX = (120 - drift * 50).dp,
                    offsetY = (40 + drift * 60).dp,
                    alpha = 0.34f,
                    blurIntensity = blurIntensity,
                )
                Orb(
                    color = palette.accent2,
                    size = 360.dp,
                    alignment = Alignment.BottomStart,
                    offsetX = (-60 + drift * 30).dp,
                    offsetY = (90 - drift * 40).dp,
                    alpha = 0.30f,
                    blurIntensity = blurIntensity,
                )
            }
            AppThemeMode.SYNTHWAVE -> {
                Orb(
                    color = SynthMagenta,
                    size = 380.dp,
                    alignment = Alignment.TopStart,
                    offsetX = (-100 + drift * 40).dp,
                    offsetY = (-120 + drift * 30).dp,
                    alpha = 0.28f,
                )
                Orb(
                    color = SynthNeonCyan,
                    size = 420.dp,
                    alignment = Alignment.CenterEnd,
                    offsetX = (130 - drift * 50).dp,
                    offsetY = (50 + drift * 60).dp,
                    alpha = 0.18f,
                )
                Orb(
                    color = SynthElectricViolet,
                    size = 360.dp,
                    alignment = Alignment.BottomStart,
                    offsetX = (-70 + drift * 30).dp,
                    offsetY = (100 - drift * 40).dp,
                    alpha = 0.25f,
                )
            }
            AppThemeMode.SOLID -> Unit
        }
    }
}

private fun Modifier.liquidOrbBlur(size: Dp, intensity: Float = 1f): Modifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        blur(size / 5f * (0.5f + intensity.coerceIn(0f, 1f)))
    } else {
        this
    }

@Composable
private fun BoxScope.Orb(
    color: Color,
    size: Dp,
    alignment: Alignment,
    offsetX: Dp,
    offsetY: Dp,
    alpha: Float,
    blurIntensity: Float = 1f,
) {
    Box(
        modifier = Modifier
            .align(alignment)
            .offset(offsetX, offsetY)
            .size(size)
            .liquidOrbBlur(size, blurIntensity)
            .background(
                Brush.radialGradient(
                    0.0f to color.copy(alpha = alpha),
                    0.55f to color.copy(alpha = alpha * 0.35f),
                    1.0f to Color.Transparent,
                )
            ),
    )
}
