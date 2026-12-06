package com.dfdx047.liquidfiles.ui.components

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
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.ui.theme.DeepBackground
import com.dfdx047.liquidfiles.ui.theme.DeepSurface
import com.dfdx047.liquidfiles.ui.theme.LiquidBlue
import com.dfdx047.liquidfiles.ui.theme.LiquidCyan
import com.dfdx047.liquidfiles.ui.theme.LiquidViolet

/**
 * Fundo escuro profundo com orbes de luz ambiente (ciano, azul elétrico, roxo)
 * em gradiente radial. Usa RenderEffect (blur) no Android 12+; em versões
 * anteriores os gradientes radiais já são suaves o bastante sozinhos.
 */
@Composable
fun LiquidAmbientBackground(modifier: Modifier = Modifier) {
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.0f to DeepBackground,
                    0.5f to DeepSurface,
                    1.0f to DeepBackground,
                )
            ),
    ) {
        Orb(
            color = LiquidCyan,
            size = 380.dp,
            alignment = Alignment.TopStart,
            offsetX = (-90 + drift * 40).dp,
            offsetY = (-110 + drift * 30).dp,
            alpha = 0.55f,
        )
        Orb(
            color = LiquidBlue,
            size = 420.dp,
            alignment = Alignment.CenterEnd,
            offsetX = (120 - drift * 50).dp,
            offsetY = (40 + drift * 60).dp,
            alpha = 0.42f,
        )
        Orb(
            color = LiquidViolet,
            size = 360.dp,
            alignment = Alignment.BottomStart,
            offsetX = (-60 + drift * 30).dp,
            offsetY = (90 - drift * 40).dp,
            alpha = 0.38f,
        )
    }
}

/**
 * Blur real via RenderEffect no Android 12+; abaixo disso o gradiente
 * radial já provê o efeito suave (fallback limpo, sem erro).
 */
private fun Modifier.liquidOrbBlur(size: Dp): Modifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) blur(size / 5) else this

@Composable
private fun BoxScope.Orb(
    color: Color,
    size: Dp,
    alignment: Alignment,
    offsetX: Dp,
    offsetY: Dp,
    alpha: Float,
) {
    Box(
        modifier = Modifier
            .align(alignment)
            .offset(offsetX, offsetY)
            .size(size)
            .liquidOrbBlur(size)
            .background(
                Brush.radialGradient(
                    0.0f to color.copy(alpha = alpha),
                    0.55f to color.copy(alpha = alpha * 0.35f),
                    1.0f to Color.Transparent,
                )
            ),
    )
}