package com.allthis.core.organize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** 0.9.18 · Registros personales: lógica pura con datos ficticios. */
class RecordsTest {
    private val today = LocalDate.of(2026, 12, 6)

    // ---------------- Objetos prestados
    @Test fun `estado del prestamo`() {
        assertEquals(LendState.RETURNED, Lending.state(today.minusDays(9), true, today))
        assertEquals(LendState.OVERDUE, Lending.state(today.minusDays(1), false, today))
        assertEquals(LendState.SOON, Lending.state(today.plusDays(3), false, today))
        assertEquals(LendState.OUT, Lending.state(today.plusDays(4), false, today))
        assertEquals(LendState.OUT, Lending.state(null, false, today))
        assertEquals(12L, Lending.daysOut(today.minusDays(12), today))
    }

    // ---------------- Plantas
    @Test fun `proximo riego y estado`() {
        assertEquals(LocalDate.of(2026, 12, 9), Watering.next(LocalDate.of(2026, 12, 6), 3, today.minusDays(30)))
        // Nunca regada: toca desde el día en que se apuntó.
        assertEquals(today.minusDays(2), Watering.next(null, 3, today.minusDays(2)))
        assertNull(Watering.next(today, null, today))
        assertNull(Watering.next(today, 0, today))
        assertEquals(WaterState.DUE, Watering.state(today.minusDays(1), today))
        assertEquals(WaterState.TODAY, Watering.state(today, today))
        assertEquals(WaterState.SOON, Watering.state(today.plusDays(1), today))
        assertEquals(WaterState.OK, Watering.state(today.plusDays(2), today))
    }

    // ---------------- Dinero prestado
    @Test fun `saldo por persona agrupa sin acentos y descuenta lo saldado`() {
        val b = Balances.perPerson(listOf(
            DebtEntry("Ána", 2000, owedToMe = true),
            DebtEntry("ana ", 500, owedToMe = false),
            DebtEntry("Luis", 1000, owedToMe = false),
            DebtEntry("Luis", 9999, owedToMe = false, settled = true),
            DebtEntry("Marta", 700, owedToMe = true),
            DebtEntry("Marta", 700, owedToMe = false),
            DebtEntry("", 100, owedToMe = true),
        ))
        assertEquals(listOf("Ána", "Luis", "Marta"), b.map { it.person })
        assertEquals(1500L, b[0].cents)
        assertEquals(2, b[0].open)
        assertEquals(-1000L, b[1].cents)
        assertEquals(0L, b[2].cents) // a cero, al final
        assertEquals(1500L to 1000L, Balances.totals(listOf(DebtEntry("Ana", 1500, true), DebtEntry("Luis", 1000, false))))
    }

    // ---------------- Hábitos
    @Test fun `racha actual y mejor racha`() {
        val days = listOf(today, today.minusDays(1), today.minusDays(2), today.minusDays(5), today.minusDays(6), today.minusDays(7), today.minusDays(8))
        assertEquals(3, Streaks.current(days, today))
        assertEquals(4, Streaks.best(days))
        // Si hoy aún no se ha marcado, la racha sigue desde ayer.
        assertEquals(2, Streaks.current(days - today, today))
        // Con ayer sin marcar, se rompe.
        assertEquals(0, Streaks.current(listOf(today.minusDays(2)), today))
        assertEquals(0, Streaks.best(emptyList()))
        assertEquals(5, Streaks.doneInLast(days, today, 7))
    }

    // ---------------- Objetivos
    @Test fun `progreso de objetivos acotado`() {
        assertEquals(50, Goals.percent(500, 1000))
        assertEquals(100, Goals.percent(1500, 1000))
        assertEquals(0, Goals.percent(-3, 10))
        assertEquals(0, Goals.percent(5, 0))
        assertTrue(Goals.reached(10, 10))
        assertFalse(Goals.reached(1, 0))
    }

    // ---------------- Viajes
    @Test fun `dias del viaje estado y presupuesto por dia`() {
        val s = LocalDate.of(2027, 4, 1); val e = LocalDate.of(2027, 4, 3)
        assertEquals(3, Trips.days(s, e))
        assertEquals(1, Trips.days(s, null))
        assertNull(Trips.days(e, s))
        assertNull(Trips.days(null, e))
        assertEquals(TripState.UPCOMING, Trips.state(s, e, today))
        assertEquals(TripState.ONGOING, Trips.state(s, e, LocalDate.of(2027, 4, 3)))
        assertEquals(TripState.PAST, Trips.state(s, e, LocalDate.of(2027, 4, 4)))
        assertEquals(TripState.UNDATED, Trips.state(null, null, today))
        assertEquals(116L, Trips.daysUntil(s, today))
        assertNull(Trips.daysUntil(today, today))
        assertEquals(10000L, Trips.perDay(30000, s, e))
    }

    // ---------------- Diario
    @Test fun `hace 1 2 y 5 anos`() {
        data class E(val d: LocalDate, val t: String)
        val list = listOf(
            E(LocalDate.of(2025, 12, 6), "uno"), E(LocalDate.of(2024, 12, 6), "dos"), E(LocalDate.of(2021, 12, 6), "cinco"),
            E(LocalDate.of(2023, 12, 6), "tres"), E(LocalDate.of(2025, 12, 7), "otro dia"),
        )
        val m = Memories.onThisDay(list, { it.d }, today)
        assertEquals(setOf(1, 2, 5), m.keys)
        assertEquals("uno", m.getValue(1).single().t)
        assertEquals("cinco", m.getValue(5).single().t)
        // 29 de febrero: aparece el 28 en un año no bisiesto.
        val leap = listOf(E(LocalDate.of(2024, 2, 29), "bisiesto"))
        assertEquals("bisiesto", Memories.onThisDay(leap, { it.d }, LocalDate.of(2025, 2, 28)).getValue(1).single().t)
        assertTrue(Memories.onThisDay(leap, { it.d }, LocalDate.of(2025, 3, 1)).isEmpty())
        val tl = Memories.timeline(list, { it.d })
        assertEquals(java.time.YearMonth.of(2025, 12), tl.first().first)
        assertEquals("otro dia", tl.first().second.first().t)
    }

    // ---------------- Relaciones
    @Test fun `ultimo contacto`() {
        assertEquals(40L, Relations.daysSinceContact(today.minusDays(40), today))
        assertTrue(Relations.contactDue(today.minusDays(31), today))
        assertFalse(Relations.contactDue(today.minusDays(30), today))
        assertTrue(Relations.contactDue(null, today))
    }
}
