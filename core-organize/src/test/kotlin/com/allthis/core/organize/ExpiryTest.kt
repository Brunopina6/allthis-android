package com.allthis.core.organize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class ExpiryTest {
    private val due = LocalDate.of(2027, 9, 30)

    @Test fun `la ITV recorre todas las etapas en orden`() {
        var now = LocalDateTime.of(2027, 1, 1, 9, 0)
        val seen = mutableListOf<Pair<ExpiryStage, LocalDate>>()
        while (true) {
            val n = Expiry.next(due, now, ExpiryPlans.ITV) ?: break
            seen += n.stage to n.at.toLocalDate()
            assertEquals(10, n.at.hour)
            now = n.at
        }
        assertEquals(ExpiryStage.entries.toList(), seen.map { it.first })
        assertEquals(
            listOf(LocalDate.of(2027, 3, 30), LocalDate.of(2027, 6, 30), LocalDate.of(2027, 7, 30), LocalDate.of(2027, 8, 30),
                LocalDate.of(2027, 9, 15), LocalDate.of(2027, 9, 23), LocalDate.of(2027, 9, 28), LocalDate.of(2027, 9, 29), due),
            seen.map { it.second },
        )
    }

    @Test fun `si se apunta tarde se salta las etapas pasadas`() {
        val n = Expiry.next(due, LocalDateTime.of(2027, 8, 21, 12, 0), ExpiryPlans.ITV)!!
        assertEquals(ExpiryStage.ONE_MONTH, n.stage)
        // El mismo día a las 10:00 ya pasó si son las 11:00: no queda ninguno.
        assertNull(Expiry.next(due, due.atTime(11, 0), ExpiryPlans.ITV))
        assertEquals(ExpiryStage.DAY_OF, Expiry.next(due, due.atTime(9, 59), ExpiryPlans.ITV)!!.stage)
    }

    @Test fun `el seguro empieza un mes antes`() {
        val n = Expiry.next(due, LocalDateTime.of(2027, 1, 1, 9, 0), ExpiryPlans.RENEWAL)!!
        assertEquals(ExpiryStage.ONE_MONTH, n.stage)
        assertEquals("1 mes, 15 días, 1 semana, 2 días, 1 día, el mismo día", ExpiryPlans.describe(ExpiryPlans.RENEWAL))
    }

    @Test fun `fin de mes y estado legible`() {
        // 31 de marzo menos un mes: 28 de febrero (sin desbordar).
        assertEquals(LocalDate.of(2027, 2, 28), ExpiryStage.ONE_MONTH.dayFor(LocalDate.of(2027, 3, 31)))
        assertEquals("Vence en 12 días (30/9/2027)", Expiry.status(due, due.minusDays(12)))
        assertEquals("Vence mañana (30/9/2027)", Expiry.status(due, due.minusDays(1)))
        assertEquals("Vence hoy (30/9/2027)", Expiry.status(due, due))
        assertEquals("Venció hace 3 días (30/9/2027)", Expiry.status(due, due.plusDays(3)))
    }
}
