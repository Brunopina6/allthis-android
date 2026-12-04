package com.allthis.core.common.time

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CountdownMathTest {
    private val day = 86_400_000L

    @Test fun `quedan 150 dias sobre escala de 365`() {
        assertEquals(365, CountdownMath.scaleDays(150 * day, 0))
        assertEquals(1f - 150f / 365f, CountdownMath.progress(150 * day, 0), 1e-6f)
    }

    @Test fun `quedan 365 dias es 0 y cada dia sube`() {
        assertEquals(0f, CountdownMath.progress(365 * day, 0), 1e-6f)
        assertTrue(CountdownMath.progress(364 * day, 0) > CountdownMath.progress(365 * day, 0))
        assertEquals(1f - 1f / 365f, CountdownMath.progress(1 * day, 0), 1e-6f)
    }

    @Test fun `mas de un ano usa escala de varios anos`() {
        assertEquals(730, CountdownMath.scaleDays(400 * day, 0))
        assertEquals(1f - 400f / 730f, CountdownMath.progress(400 * day, 0), 1e-6f)
        assertEquals(1095, CountdownMath.scaleDays(800 * day, 0))
        assertEquals(1f - 800f / 1095f, CountdownMath.progress(800 * day, 0), 1e-6f)
    }

    @Test fun `momento alcanzado es 100 y despues sigue limitado`() {
        assertEquals(1f, CountdownMath.progress(100 * day, 100 * day), 0f)
        assertEquals(1f, CountdownMath.progress(100 * day, 500 * day), 0f)
    }

    @Test fun `porcentaje nunca muestra 100 antes de tiempo`() {
        assertEquals(99, CountdownMath.percent(0.9999f))
        assertEquals(100, CountdownMath.percent(1f))
    }

    @Test fun `restante desglosado`() {
        val r = CountdownMath.remaining(2 * day + 3 * 3_600_000 + 4 * 60_000 + 5_000, 0)
        assertEquals(2, r.days); assertEquals(3, r.hours); assertEquals(4, r.minutes); assertEquals(5, r.seconds)
        assertTrue(CountdownMath.remaining(0, 10).reached)
    }

    @Test fun `fases de la capsula`() {
        assertEquals(CapsuleStage.FAR, CountdownMath.stage(0.1f))
        assertEquals(CapsuleStage.ON_THE_WAY, CountdownMath.stage(0.4f))
        assertEquals(CapsuleStage.CLOSE, CountdownMath.stage(0.6f))
        assertEquals(CapsuleStage.VERY_CLOSE, CountdownMath.stage(0.96f))
        assertEquals(CapsuleStage.TODAY, CountdownMath.stage(1f))
    }
}
