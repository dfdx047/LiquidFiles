// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.io

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferIoTest {

    private class FakeClock(var now: Long = 1_000L) {
        fun tick(ms: Long) { now += ms }
    }

    @Test
    fun throttleEmitsFirstThenWaitsInterval() {
        val clock = FakeClock()
        val t = ProgressThrottle(intervalMs = 80, minStepFraction = 0.5, clock = { clock.now })
        assertTrue("primeira sempre passa", t.shouldEmit(0, 1000))
        clock.tick(10)
        assertFalse(t.shouldEmit(10, 1000))
        clock.tick(70)
        assertTrue("80 ms depois passa", t.shouldEmit(20, 1000))
    }

    @Test
    fun throttleEmitsOnOnePercentStepAfterMinGap() {
        val clock = FakeClock()
        val t = ProgressThrottle(intervalMs = 80, minStepFraction = 0.01, minGapMs = 16, clock = { clock.now })
        t.shouldEmit(0, 10_000)
        clock.tick(5)
        assertFalse("1% mas antes do intervalo mínimo", t.shouldEmit(200, 10_000))
        clock.tick(15)
        assertTrue("≥1% e ≥16 ms", t.shouldEmit(200, 10_000))
        clock.tick(20)
        assertFalse("menos de 1% desde a última", t.shouldEmit(250, 10_000))
    }

    @Test
    fun throttleAlwaysEmitsForcedAndFinished() {
        val clock = FakeClock()
        val t = ProgressThrottle(clock = { clock.now })
        t.shouldEmit(0, 100)
        assertTrue(t.shouldEmit(1, 100, force = true))
        assertTrue(t.shouldEmit(100, 100))
    }

    @Test
    fun speedMeterAveragesOverWindow() {
        val clock = FakeClock()
        val m = SpeedMeter(windowMs = 500, clock = { clock.now })
        m.add(0)
        clock.tick(250); m.add(5 * 1024 * 1024)
        assertEquals("janela ainda aberta", 0L, m.bytesPerSecond)
        clock.tick(250); m.add(5 * 1024 * 1024)
        assertEquals(20L * 1024 * 1024, m.bytesPerSecond)
    }
}
