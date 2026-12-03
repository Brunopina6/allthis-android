package com.allthis.core.common.time

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CountdownMathTest {
    private val day = 86_400_000L

    @Test fun `ciclo de 100 dias con 50 restantes es 50 por ciento`() {
        assertEquals(0.5f, CountdownMath.progress(0, 100 * day, 50 * day), 1e-6f)
    }

    @Test fun `ciclo de 100 dias con 10 restantes es 90 por ciento`() {
        assertEquals(0.9f, CountdownMath.progress(0, 100 * day, 90 * day), 1e-6f)
    }

    @Test fun `momento alcanzado es 100 y despues sigue limitado`() {
        assertEquals(1f, CountdownMath.progress(0, 100 * day, 100 * day), 0f)
        assertEquals(1f, CountdownMath.progress(0, 100 * day, 500 * day), 0f)
    }

    @Test fun `antes del inicio es 0`() {
        assertEquals(0f, CountdownMath.progress(10 * day, 100 * day, 0), 0f)
    }

    @Test fun `fechas invalidas no rompen el calculo`() {
        assertEquals(0f, CountdownMath.progress(100, 50, 10), 0f)
        assertEquals(1f, CountdownMath.progress(100, 50, 60), 0f)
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
