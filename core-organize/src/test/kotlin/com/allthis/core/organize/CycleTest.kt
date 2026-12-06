package com.allthis.core.organize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** 0.9.18 · Ciclo menstrual: estimaciones con datos ficticios. */
class CycleTest {
    private fun d(m: Int, day: Int, y: Int = 2026) = LocalDate.of(y, m, day)
    private fun period(start: LocalDate, len: Int, flow: CycleFlow = CycleFlow.MEDIUM) = (0 until len).associate { start.plusDays(it.toLong()) to flow }

    @Test fun `agrupa periodos y tolera un dia sin anotar`() {
        val days = period(d(9, 1), 2) + mapOf(d(9, 4) to CycleFlow.LIGHT) + period(d(9, 29), 4) + mapOf(d(9, 20) to CycleFlow.SPOTTING)
        val ps = CycleMath.periods(days)
        assertEquals(listOf(Period(d(9, 1), d(9, 4)), Period(d(9, 29), d(10, 2))), ps)
        assertEquals(4, ps[0].days)
    }

    @Test fun `sin historial usa 28 dias`() {
        val f = CycleMath.forecast(period(d(11, 20), 5), d(12, 6))
        assertFalse(f.fromHistory)
        assertEquals(28, f.cycleLength)
        assertEquals(d(12, 18), f.next.first().period.start)
        assertEquals(17, f.cycleDay)
        assertEquals(0, f.lateDays)
    }

    @Test fun `un solo ciclo completo sigue usando 28`() {
        val f = CycleMath.forecast(period(d(10, 1), 5) + period(d(11, 1), 5), d(11, 10))
        assertFalse(f.fromHistory)
        assertEquals(28, f.cycleLength)
    }

    @Test fun `media de los ultimos ciclos fase lutea y ventana fertil`() {
        // Ciclos de 30, 32 y 31 días → media 31.
        val days = period(d(8, 1), 5) + period(d(8, 31), 5) + period(d(10, 2), 4) + period(d(11, 2), 5)
        val f = CycleMath.forecast(days, d(11, 20))
        assertTrue(f.fromHistory)
        assertEquals(31, f.cycleLength)
        assertEquals(5, f.periodLength)
        val n = f.next.first()
        assertEquals(d(12, 3), n.period.start)
        assertEquals(d(12, 7), n.period.end)
        assertEquals(d(11, 19), n.ovulation) // 14 días antes
        assertEquals(Window(d(11, 14), d(11, 20)), n.fertile) // −5 … +1
        assertEquals(3, f.next.size)
        assertEquals(d(1, 3, 2027), f.next[1].period.start)
        assertTrue(CycleMath.predictedFertile(f, d(11, 20)))
        assertTrue(CycleMath.predictedPeriod(f, d(12, 5)))
        assertFalse(CycleMath.predictedPeriod(f, d(12, 8)))
    }

    @Test fun `ciclos imposibles no cuentan`() {
        // 80 días entre periodos: probablemente falta uno anotado.
        val days = period(d(1, 1), 4) + period(d(3, 22), 4) + period(d(4, 19), 4) + period(d(5, 17), 4)
        val f = CycleMath.forecast(days, d(5, 25))
        assertEquals(listOf(28, 28), CycleMath.cycleLengths(CycleMath.periods(days)))
        assertEquals(28, f.cycleLength)
        assertTrue(f.fromHistory)
    }

    @Test fun `retraso se cuenta y el siguiente estimado no queda en el pasado`() {
        val f = CycleMath.forecast(period(d(10, 1), 5), d(11, 3))
        assertEquals(5, f.lateDays) // esperado el 29-oct
        assertEquals(d(11, 3), f.next.first().period.start)
    }

    @Test fun `sin datos no hay prevision`() {
        val f = CycleMath.forecast(emptyMap(), d(12, 6))
        assertTrue(f.next.isEmpty())
        assertNull(f.lastStart)
        assertNull(f.cycleDay)
    }
}
