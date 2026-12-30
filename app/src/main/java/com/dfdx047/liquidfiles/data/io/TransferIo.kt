// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.io

/**
 * Parâmetros de E/S compartilhados pelas operações longas (copiar, mover,
 * instalar APK): buffers grandes reduzem syscalls/IPC em flash UFS e SD.
 */
object TransferIo {
    /** Buffer de streams (1 MB). */
    const val BUFFER_SIZE: Int = 1024 * 1024

    /**
     * Bloco por chamada de `FileChannel.transferTo` (8 MB): grande o bastante
     * para o `sendfile` do kernel render, pequeno o bastante para o progresso
     * e o Cancelar responderem rápido.
     */
    const val CHANNEL_CHUNK: Long = 8L * 1024 * 1024
}

/**
 * Throttle de progresso: libera uma atualização a cada [intervalMs] OU quando
 * o avanço passa de [minStepFraction] do total (respeitando [minGapMs] para
 * não inundar a UI em cópias muito rápidas). Início/fim/forçado sempre passam.
 */
class ProgressThrottle(
    private val intervalMs: Long = 80L,
    private val minStepFraction: Double = 0.01,
    private val minGapMs: Long = 16L,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var lastAt: Long = Long.MIN_VALUE
    private var lastDone: Long = Long.MIN_VALUE

    fun shouldEmit(done: Long, total: Long, force: Boolean = false): Boolean {
        val now = clock()
        val first = lastAt == Long.MIN_VALUE
        val finished = total > 0L && done >= total
        val elapsed = if (first) Long.MAX_VALUE else now - lastAt
        val stepped = total > 0L && !first &&
            (done - lastDone).toDouble() / total.toDouble() >= minStepFraction
        val emit = force || first || finished || elapsed >= intervalMs || (stepped && elapsed >= minGapMs)
        if (emit) {
            lastAt = now
            lastDone = done
        }
        return emit
    }
}

/** Velocidade média móvel simples (janela de [windowMs]) em bytes/s. */
class SpeedMeter(
    private val windowMs: Long = 500L,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var windowStart = 0L
    private var windowBytes = 0L

    var bytesPerSecond: Long = 0L
        private set

    fun add(bytes: Long) {
        val now = clock()
        if (windowStart == 0L) windowStart = now
        windowBytes += bytes
        val elapsed = now - windowStart
        if (elapsed >= windowMs) {
            bytesPerSecond = windowBytes * 1000L / elapsed
            windowBytes = 0L
            windowStart = now
        }
    }

    fun reset() {
        windowStart = 0L
        windowBytes = 0L
        bytesPerSecond = 0L
    }
}
