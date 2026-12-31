// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.data.settings.AppThemeMode
import com.dfdx047.liquidfiles.ui.theme.LocalGlassOpacity
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.SynthMagenta
import com.dfdx047.liquidfiles.ui.theme.SynthNeonCyan
import com.dfdx047.liquidfiles.ui.theme.TextPrimary

/**
 * Base "vidro líquido" adaptada ao tema ativo ([LocalLiquidPalette]):
 *  - Liquid Glass: fundo translúcido em gradiente vertical sutil
 *    (simula refração de luz no topo) + borda fina especular tingida pela
 *    cor de destaque. A opacidade pode ser reduzida via [LocalGlassOpacity]
 *    (controle "Opacidade da barra de tarefas" nas Configurações). Os novos
 *    controles "Intensidade do Desfoque" e "Transparência do Vidro" (seção
 *    Liquid Glass nas Configurações) regulam o brilho especular das
 *    superfícies e o quanto o vidro fica transparente.
 *  - Sólido: superfície sólida limpa + borda sutil (sem blur pesado).
 *  - Synthwave: card escuro com borda em gradiente neon magenta → ciano.
 */
@Composable
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(24.dp),
    borderWidth: Dp = 1.dp,
): Modifier {
    val palette = LocalLiquidPalette.current
    val opacity = LocalGlassOpacity.current.coerceIn(0f, 1f)
    val blur = palette.blurIntensity.coerceIn(0f, 1f)
    val transparency = palette.transparency.coerceIn(0.15f, 0.95f)
    val fill = when (palette.mode) {
        AppThemeMode.LIQUID_GLASS -> {
            // Transparência: quanto maior, mais "vidro" (menos base escura)
            val baseAlpha = ((1f - transparency) * 1.22f * opacity).coerceIn(0f, 1f)
            // Desfoque: intensidade espalha/suaviza o brilho especular do vidro
            // (≈1.05 no padrão 0.65 — visual equivalente ao anterior)
            val sheen = 0.4f + blur
            Modifier
                // Base escura sutil: garante legibilidade sobre as pastas do fundo
                .background(palette.background.copy(alpha = baseAlpha))
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.White.copy(
                            alpha = ((0.15f * sheen).coerceAtMost(0.30f) * opacity).coerceIn(0f, 1f),
                        ),
                        0.22f to Color.White.copy(
                            alpha = ((0.09f * sheen).coerceAtMost(0.20f) * opacity).coerceIn(0f, 1f),
                        ),
                        1.0f to Color.White.copy(
                            alpha = ((0.05f * sheen).coerceAtMost(0.12f) * opacity).coerceIn(0f, 1f),
                        ),
                    )
                )
        }
        AppThemeMode.SOLID -> Modifier.background(palette.surface.copy(alpha = opacity))
        AppThemeMode.SYNTHWAVE -> Modifier.background(
            Brush.verticalGradient(
                0.0f to palette.surface.copy(alpha = (0.94f * opacity).coerceIn(0f, 1f)),
                1.0f to palette.surface.copy(alpha = opacity.coerceIn(0f, 1f)),
            )
        )
    }
    val borderMod = when (palette.mode) {
        AppThemeMode.LIQUID_GLASS -> Modifier.border(
            width = borderWidth,
            brush = Brush.linearGradient(
                0.0f to Color.White.copy(alpha = (0.38f * opacity).coerceIn(0f, 1f)),
                0.45f to Color.White.copy(alpha = (0.03f * opacity).coerceIn(0f, 1f)),
                0.75f to Color.White.copy(alpha = (0.05f * opacity).coerceIn(0f, 1f)),
                1.0f to palette.accent.copy(alpha = (0.22f * opacity).coerceIn(0f, 1f)),
            ),
            shape = shape,
        )
        AppThemeMode.SOLID -> Modifier.border(
            width = borderWidth,
            color = Color.White.copy(alpha = (0.08f * opacity).coerceIn(0f, 1f)),
            shape = shape,
        )
        AppThemeMode.SYNTHWAVE -> Modifier.border(
            width = borderWidth,
            brush = Brush.linearGradient(
                0.0f to SynthMagenta.copy(alpha = (0.50f * opacity).coerceIn(0f, 1f)),
                0.5f to Color(0xFF9D4EDD).copy(alpha = (0.30f * opacity).coerceIn(0f, 1f)),
                1.0f to SynthNeonCyan.copy(alpha = (0.45f * opacity).coerceIn(0f, 1f)),
            ),
            shape = shape,
        )
    }
    return this.clip(shape).then(fill).then(borderMod)
}

/** Card de vidro fosco reutilizável. */
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    borderWidth: Dp = 1.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .liquidGlass(shape, borderWidth)
            .padding(contentPadding),
    ) {
        content()
    }
}

/** Pill cápsula de vidro (top bars, barras flutuantes). */
@Composable
fun GlassPill(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .liquidGlass(RoundedCornerShape(50))
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/** Botão de ícone circular de vidro, com feedback de escala ao pressionar. */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    tint: Color = TextPrimary,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.45f),
        label = "iconScale",
    )
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayerScale(scale)
            .liquidGlass(RoundedCornerShape(50))
            .clickable(
              interactionSource = interaction,
              indication = null,
              enabled = enabled,
              onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else Color.White.copy(alpha = 0.3f),
            modifier = Modifier.size((size * 0.5f)),
        )
    }
}

private fun Modifier.graphicsLayerScale(scale: Float): Modifier =
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }

/** Botão de vidro com rótulo (opcionalmente com ícone). */
@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    contentColor: Color = TextPrimary,
    fill: Boolean = false,
    danger: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.5f),
        label = "buttonScale",
    )
    val palette = LocalLiquidPalette.current
    val resolvedContentColor = when {
        !enabled -> TextPrimary.copy(alpha = 0.45f)
        fill && danger -> Color.White
        fill && contentColor == TextPrimary -> MaterialTheme.colorScheme.onPrimary
        else -> contentColor
    }
    val backgroundModifier = if (fill) {
        val fillAlpha = if (enabled) 0.90f else 0.24f
        val borderAlpha = if (enabled) 0.30f else 0.12f
        val colors = if (danger) {
            listOf(
                Color(0xFFE53935).copy(alpha = fillAlpha),
                Color(0xFFC62828).copy(alpha = (fillAlpha * 0.94f)),
            )
        } else {
            listOf(
                palette.accent.copy(alpha = fillAlpha),
                palette.accent2.copy(alpha = (fillAlpha * 0.92f)),
            )
        }
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Brush.linearGradient(colors))
            .border(1.dp, Color.White.copy(alpha = borderAlpha), RoundedCornerShape(50))
    } else {
        Modifier.liquidGlass(RoundedCornerShape(50))
    }
    Row(
        modifier = modifier
            .graphicsLayerScale(scale)
            .then(backgroundModifier)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = resolvedContentColor,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = text,
            color = resolvedContentColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
        )
    }
}

/** Chip translúcido para atalhos. */
@Composable
fun GlassChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.5f),
        label = "chipScale",
    )
    val palette = LocalLiquidPalette.current
    val contentColor = when {
        !enabled -> Color.White.copy(alpha = 0.3f)
        selected -> palette.accent
        else -> TextPrimary
    }
        Row(
            modifier = modifier
                .graphicsLayerScale(scale)
                .then(
                    if (selected) {
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(palette.accent.copy(alpha = 0.16f))
                            .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(50))
                    } else {
                        Modifier.liquidGlass(RoundedCornerShape(50))
                    }
                )
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = enabled,
                    onClick = onClick,
                )
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = text,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
            )
        }
}