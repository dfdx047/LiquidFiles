// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.platform.LocalConfiguration

/**
 * true quando a tela é "compacta" na vertical: celulares no modo horizontal
 * (paisagem) ou qualquer tela com menos de 500dp de altura. Tablets em modo
 * amplo (largura ≥ 600dp e altura ≥ 500dp) NÃO são compactos.
 */
@Composable
fun isCompactHeight(): Boolean {
    val cfg = LocalConfiguration.current
    return cfg.screenHeightDp < 500 ||
        (cfg.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE &&
            cfg.screenWidthDp < 600)
}

/** true em tablets ou modo horizontal com espaço suficiente para painel duplo. */
@Composable
fun isWideLayout(): Boolean {
    val cfg = LocalConfiguration.current
    return cfg.screenWidthDp >= 600 && cfg.screenHeightDp >= 500 ||
        cfg.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
}

/**
 * Rastreia a direção da rolagem via nestedScroll e esconde/mostra a barra
 * superior automaticamente: rolar para baixo esconde, rolar para cima mostra.
 * Anexe o [connection] na lista rolável (modifier `nestedScroll`) e observe
 * [hidden] na barra.
 */
class AutoHideTracker(private val thresholdPx: Float = 44f) : NestedScrollConnection {

    /** true quando a barra deve ficar visível. */
    var visible by mutableStateOf(true)
        private set

    private var accumulated = 0f

    fun reset() {
        visible = true
        accumulated = 0f
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        // Delta negativo = usuário rolando o conteúdo para baixo (dedo para cima)
        accumulated += available.y
        if (accumulated <= -thresholdPx) {
            if (visible) visible = false
            accumulated = 0f
        } else if (accumulated >= thresholdPx) {
            if (!visible) visible = true
            accumulated = 0f
        }
        return Offset.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        accumulated = 0f
        return Velocity.Zero
    }
}

/** Lembra um [AutoHideTracker] estável entre recomposições. */
@Composable
fun rememberAutoHideTracker(thresholdPx: Float = 44f): AutoHideTracker =
    remember(thresholdPx) { AutoHideTracker(thresholdPx) }