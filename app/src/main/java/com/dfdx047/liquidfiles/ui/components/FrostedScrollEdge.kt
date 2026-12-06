package com.dfdx047.liquidfiles.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette

/**
 * Efeito esmaecido em "vidro fosco" nas bordas de rolagem (superior e
 * inferior), dinâmico e harmonizado com o tema ativo:
 *
 *  - A borda superior esmaece quando a lista já rolou para baixo.
 *  - A inferior enquanto ainda houver itens abaixo.
 *  - O esmaecimento real usa [androidx.compose.ui.graphics.BlendMode.DstIn]
 *    sobre uma camada Offscreen; por cima entra uma faixa de vidro fosco na
 *    cor do tema (com linha especular no Liquid Glass e reflexo neon no
 *    Synthwave). Nenhuma camada intercepta toques.
 *
 * Aplicar no contêiner rolável (LazyColumn/LazyRow ou Column com
 * verticalScroll), com o modifier ANTES do modifier de rolagem:
 * `Modifier.fillMaxSize().frostedScrollEdge(state).verticalScroll(state)`
 */
@Composable
fun Modifier.frostedScrollEdge(
    scrollState: androidx.compose.foundation.lazy.LazyListState,
    topHeight: Dp = 56.dp,
    bottomHeight: Dp = 92.dp,
): Modifier {
    val topVisible by derivedStateOf {
        scrollState.firstVisibleItemIndex > 0 || scrollState.firstVisibleItemScrollOffset > 0
    }
    val bottomVisible by derivedStateOf { scrollState.canScrollForward }
    return frostedScrollEdges(topVisible, bottomVisible, topHeight, bottomHeight)
}

/** Versão para listas com [androidx.compose.foundation.ScrollState] (verticalScroll). */
@Composable
fun Modifier.frostedScrollEdge(
    scrollState: androidx.compose.foundation.ScrollState,
    topHeight: Dp = 56.dp,
    bottomHeight: Dp = 92.dp,
): Modifier {
    val topVisible by derivedStateOf { scrollState.value > 0 }
    val bottomVisible by derivedStateOf { scrollState.canScrollForward }
    return frostedScrollEdges(topVisible, bottomVisible, topHeight, bottomHeight)
}

@Composable
private fun Modifier.frostedScrollEdges(
    topVisible: Boolean,
    bottomVisible: Boolean,
    topHeight: Dp,
    bottomHeight: Dp,
): Modifier {
    val palette = LocalLiquidPalette.current
    val density = LocalDensity.current
    val topPx = with(density) { topHeight.toPx() }
    val bottomPx = with(density) { bottomHeight.toPx() }
    val linePx = with(density) { 1.5.dp.toPx() }
    val topAlpha by animateFloatAsState(
        targetValue = if (topVisible) 1f else 0f,
        animationSpec = tween(240),
        label = "frostedTop",
    )
    val bottomAlpha by animateFloatAsState(
        targetValue = if (bottomVisible) 1f else 0f,
        animationSpec = tween(240),
        label = "frostedBottom",
    )
    return this
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            val h = size.height
            val w = size.width
            if (topAlpha > 0.01f) {
                // 1) esmaece o conteúdo (DstIn): transparente na borda → visível ao descer
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = topAlpha),
                        1f to Color.Transparent,
                        endY = topPx,
                    ),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                )
                // 2) faixa de vidro fosco do tema por cima
                drawRect(
                    Brush.verticalGradient(
                        0f to palette.frost.copy(alpha = palette.frostAlpha * topAlpha),
                        1f to Color.Transparent,
                        endY = topPx,
                    )
                )
                // 3) brilho da borda (specular ou neon)
                if (palette.specular) {
                    drawRect(
                        Brush.horizontalGradient(
                            0f to Color.Transparent,
                            0.5f to Color.White.copy(alpha = 0.26f * topAlpha),
                            1f to Color.Transparent,
                        ),
                        size = androidx.compose.ui.geometry.Size(w, linePx),
                    )
                }
                if (palette.neon) {
                    drawRect(
                        Brush.horizontalGradient(
                            0f to palette.neonA.copy(alpha = 0.45f * topAlpha),
                            0.5f to palette.neonB.copy(alpha = 0.25f * topAlpha),
                            1f to palette.neonA.copy(alpha = 0.45f * topAlpha),
                        ),
                        size = androidx.compose.ui.geometry.Size(w, linePx),
                    )
                }
            }
            if (bottomAlpha > 0.01f) {
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to Color.White.copy(alpha = bottomAlpha),
                        startY = h - bottomPx,
                        endY = h,
                    ),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                )
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to palette.frost.copy(alpha = palette.frostAlpha * bottomAlpha),
                        startY = h - bottomPx,
                        endY = h,
                    )
                )
                if (palette.specular) {
                    drawRect(
                        Brush.horizontalGradient(
                            0f to Color.Transparent,
                            0.5f to Color.White.copy(alpha = 0.22f * bottomAlpha),
                            1f to Color.Transparent,
                        ),
                        topLeft = androidx.compose.ui.geometry.Offset(0f, h - linePx),
                        size = androidx.compose.ui.geometry.Size(w, linePx),
                    )
                }
                if (palette.neon) {
                    drawRect(
                        Brush.horizontalGradient(
                            0f to palette.neonB.copy(alpha = 0.45f * bottomAlpha),
                            0.5f to palette.neonA.copy(alpha = 0.25f * bottomAlpha),
                            1f to palette.neonB.copy(alpha = 0.45f * bottomAlpha),
                        ),
                        topLeft = androidx.compose.ui.geometry.Offset(0f, h - linePx),
                        size = androidx.compose.ui.geometry.Size(w, linePx),
                    )
                }
            }
        }
}