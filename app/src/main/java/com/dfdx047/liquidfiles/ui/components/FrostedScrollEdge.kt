// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import kotlin.math.min

/** Alcance padrão do esmaecimento superior (mais visível e elegante). */
val FrostedEdgeTopDefault: Dp = 40.dp

/** Alcance padrão do esmaecimento inferior (72–88.dp conforme o espaço). */
val FrostedEdgeBottomDefault: Dp = 88.dp

/**
 * Efeito esmaecido em "vidro fosco" nas bordas de rolagem (superior e
 * inferior), dinâmico e harmonizado com o tema ativo.
 *
 * Matemática segura da máscara alfa:
 *  - Camada Offscreen + drawWithContent.
 *  - UM ÚNICO drawRect cobrindo 100% da altura com BlendMode.DstIn e um
 *    verticalGradient cujas paradas são proporcionais à altura real
 *    (topStop/bottomStop). O centro fica 100% opaco (Color.Black) e apenas a
 *    faixa da borda desce o alfa até transparente — nunca o meio.
 *  - O acabamento de vidro fosco/brilho (SrcOver) é desenhado só dentro da
 *    faixa da borda, com alfa bem baixo.
 *
 * Nenhuma camada intercepta toques. Aplicar no contêiner rolável com o
 * modifier ANTES do modifier de rolagem:
 * `Modifier.fillMaxSize().frostedScrollEdge(state).verticalScroll(state)`
 */
@Composable
fun Modifier.frostedScrollEdge(
    scrollState: LazyListState,
    topHeight: Dp = FrostedEdgeTopDefault,
    bottomHeight: Dp = FrostedEdgeBottomDefault,
): Modifier {
    val topVisible by remember(scrollState) {
        derivedStateOf {
            scrollState.firstVisibleItemIndex > 0 || scrollState.firstVisibleItemScrollOffset > 0
        }
    }
    val bottomVisible by remember(scrollState) {
        derivedStateOf { scrollState.canScrollForward }
    }
    return frostedScrollEdges(topVisible, bottomVisible, topHeight, bottomHeight)
}

/** Versão para grades [LazyGridState]. */
@Composable
fun Modifier.frostedScrollEdge(
    scrollState: LazyGridState,
    topHeight: Dp = FrostedEdgeTopDefault,
    bottomHeight: Dp = FrostedEdgeBottomDefault,
): Modifier {
    val topVisible by remember(scrollState) {
        derivedStateOf {
            scrollState.firstVisibleItemIndex > 0 || scrollState.firstVisibleItemScrollOffset > 0
        }
    }
    val bottomVisible by remember(scrollState) {
        derivedStateOf { scrollState.canScrollForward }
    }
    return frostedScrollEdges(topVisible, bottomVisible, topHeight, bottomHeight)
}

/** Versão para listas com [androidx.compose.foundation.ScrollState] (verticalScroll). */
@Composable
fun Modifier.frostedScrollEdge(
    scrollState: androidx.compose.foundation.ScrollState,
    topHeight: Dp = FrostedEdgeTopDefault,
    bottomHeight: Dp = FrostedEdgeBottomDefault,
): Modifier {
    val topVisible by remember(scrollState) {
        derivedStateOf { scrollState.value > 0 }
    }
    val bottomVisible by remember(scrollState) {
        derivedStateOf { scrollState.canScrollForward }
    }
    return frostedScrollEdges(topVisible, bottomVisible, topHeight, bottomHeight)
}

/**
 * Animação de desaparecimento dos itens do [LazyColumn]: conforme cada item
 * visível entra nas zonas de esmaecimento superior/inferior, seu alfa desce
 * suavemente a 0 e a escala encolhe de 1f para 0.95f — as capas/cards
 * parecem mergulhar dentro do vidro fosco ao rolar.
 *
 * Uso dentro do `items { }` do LazyColumn, com o MESMO [scrollState]:
 * `Modifier.frostedItemEdge(listState, index)`
 */
@Composable
fun Modifier.frostedItemEdge(
    scrollState: LazyListState,
    itemIndex: Int,
    topHeight: Dp = FrostedEdgeTopDefault,
    bottomHeight: Dp = FrostedEdgeBottomDefault,
): Modifier {
    val density = LocalDensity.current
    val topPx = with(density) { topHeight.toPx() }
    val bottomPx = with(density) { bottomHeight.toPx() }
    // Proximidade 0..1 calculada a partir do layoutInfo (segura e reativa)
    val visibility by remember(scrollState, itemIndex, topPx, bottomPx) {
        derivedStateOf {
            if (topPx <= 0f && bottomPx <= 0f) return@derivedStateOf 1f
            val layout = scrollState.layoutInfo
            val item = layout.visibleItemsInfo.firstOrNull { it.index == itemIndex }
                ?: return@derivedStateOf 1f
            val size = item.size.toFloat().coerceAtLeast(1f)
            val atTop = scrollState.firstVisibleItemIndex == 0 && scrollState.firstVisibleItemScrollOffset == 0
            val atBottom = !scrollState.canScrollForward
            // Distância da borda inferior do item até o fim da zona superior
            val topFactor = if (atTop) 1f else (item.offset + item.size).toFloat() / topPx
            // Distância da borda superior do item até o fim da zona inferior (usa altura real do viewport)
            val bottomEdge = layout.viewportSize.height.toFloat()
            val bottomFactor = if (atBottom) 1f else (bottomEdge - item.offset) / bottomPx
            min(topFactor, bottomFactor).coerceIn(0f, 1f)
        }
    }
    val alpha by animateFloatAsState(
        targetValue = visibility,
        animationSpec = tween(durationMillis = 150),
        label = "frostedItemAlpha",
    )
    val scale = 0.95f + 0.05f * alpha
    return this.graphicsLayer {
        this.alpha = alpha
        scaleX = scale
        scaleY = scale
    }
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
    val topFadePx = with(density) { topHeight.toPx() }
    val bottomFadePx = with(density) { bottomHeight.toPx() }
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
    if (topAlpha <= 0.01f && bottomAlpha <= 0.01f) return this

    return this
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            val h = size.height
            val w = size.width
            if (h <= 0f || w <= 0f) return@drawWithContent

            val showTopFade = topAlpha > 0.01f
            val showBottomFade = bottomAlpha > 0.01f
            val topDrawHeight = min(topFadePx, h * 0.25f)
            val bottomDrawHeight = min(bottomFadePx, h * 0.25f)
            // Paradas proporcionais à altura real (compactas: no máx. 25% de cada lado)
            val topStop = (topDrawHeight / h).coerceIn(0f, 0.25f)
            val bottomStop = (bottomDrawHeight / h).coerceIn(0f, 0.25f)

            // 1) MÁSCARA ALFA ÚNICA cobrindo 100% da altura (DstIn).
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to Color.Black.copy(alpha = 1f - topAlpha),
                        topStop to Color.Black,
                        1f - bottomStop to Color.Black,
                        1f to Color.Black.copy(alpha = 1f - bottomAlpha),
                    )
                ),
                blendMode = BlendMode.DstIn,
            )

            // 2) ACABAMENTO SUTIL (SrcOver padrão) só dentro da faixa estreita da borda.
            if (showTopFade && topDrawHeight > 0f) {
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to palette.frost.copy(alpha = 0.16f * topAlpha),
                        1f to Color.Transparent,
                    ),
                    topLeft = Offset.Zero,
                    size = Size(w, topDrawHeight),
                )
                if (palette.specular) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Transparent,
                            0.5f to Color.White.copy(alpha = 0.20f * topAlpha),
                            1f to Color.Transparent,
                        ),
                        topLeft = Offset.Zero,
                        size = Size(w, linePx),
                    )
                }
                if (palette.neon) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to palette.neonA.copy(alpha = 0.22f * topAlpha),
                            0.5f to palette.neonB.copy(alpha = 0.12f * topAlpha),
                            1f to palette.neonA.copy(alpha = 0.22f * topAlpha),
                        ),
                        topLeft = Offset.Zero,
                        size = Size(w, linePx),
                    )
                }
            }
            if (showBottomFade && bottomDrawHeight > 0f) {
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to palette.frost.copy(alpha = 0.16f * bottomAlpha),
                    ),
                    topLeft = Offset(0f, h - bottomDrawHeight),
                    size = Size(w, bottomDrawHeight),
                )
                if (palette.specular) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Transparent,
                            0.5f to Color.White.copy(alpha = 0.16f * bottomAlpha),
                            1f to Color.Transparent,
                        ),
                        topLeft = Offset(0f, h - linePx),
                        size = Size(w, linePx),
                    )
                }
                if (palette.neon) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to palette.neonB.copy(alpha = 0.22f * bottomAlpha),
                            0.5f to palette.neonA.copy(alpha = 0.12f * bottomAlpha),
                            1f to palette.neonB.copy(alpha = 0.22f * bottomAlpha),
                        ),
                        topLeft = Offset(0f, h - linePx),
                        size = Size(w, linePx),
                    )
                }
            }
        }
}