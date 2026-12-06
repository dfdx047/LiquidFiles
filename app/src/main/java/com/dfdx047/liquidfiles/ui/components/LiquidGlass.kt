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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.ui.theme.LiquidCyan
import com.dfdx047.liquidfiles.ui.theme.TextPrimary

/**
 * Base "vidro líquido": fundo translúcido em gradiente vertical sutil
 * (simula refração de luz no topo) + borda fina especular.
 */
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(24.dp),
    borderWidth: Dp = 1.dp,
): Modifier = this
    .clip(shape)
    .background(
        Brush.verticalGradient(
            0.0f to Color.White.copy(alpha = 0.15f),
            0.22f to Color.White.copy(alpha = 0.09f),
            1.0f to Color.White.copy(alpha = 0.05f),
        )
    )
    .border(
        width = borderWidth,
        brush = Brush.linearGradient(
            0.0f to Color.White.copy(alpha = 0.38f),
            0.45f to Color.White.copy(alpha = 0.03f),
            0.75f to Color.White.copy(alpha = 0.05f),
            1.0f to LiquidCyan.copy(alpha = 0.18f),
        ),
        shape = shape,
    )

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
    this.then(graphicsLayer {
        scaleX = scale
        scaleY = scale
    })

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
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.5f),
        label = "buttonScale",
    )
    val backgroundModifier = if (fill) {
        Modifier
            .clip(RoundedCornerShape(50))
            .background(
                Brush.linearGradient(
                    listOf(
                        LiquidCyan.copy(alpha = 0.85f),
                        Color(0xFF0EA5E9).copy(alpha = 0.85f),
                    )
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50))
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
                tint = if (enabled) contentColor else Color.White.copy(alpha = 0.3f),
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = text,
            color = if (enabled) contentColor else Color.White.copy(alpha = 0.3f),
            textAlign = TextAlign.Center,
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
    val contentColor = when {
        !enabled -> Color.White.copy(alpha = 0.3f)
        selected -> LiquidCyan
        else -> TextPrimary
    }
    Row(
        modifier = modifier
            .graphicsLayerScale(scale)
            .then(
                if (selected) {
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(LiquidCyan.copy(alpha = 0.16f))
                        .border(1.dp, LiquidCyan.copy(alpha = 0.55f), RoundedCornerShape(50))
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
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(text = text, color = contentColor, style = androidx.compose.material3.MaterialTheme.typography.labelLarge)
    }
}