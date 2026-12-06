package com.allthis.core.organize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** 0.9.19 · Despensa, lista de deseos, repartos entre varios e itinerario: lógica pura con datos ficticios. */
class RecordsExtraTest {
    private val today = LocalDate.of(2026, 12, 6)

    // ---------------- Despensa
    @Test fun `estado de caducidad con colores`() {
        assertEquals(PantryState.EXPIRED, Pantry.state(today.minusDays(1), today))
        assertEquals(PantryState.SOON, Pantry.state(today, today))
        assertEquals(PantryState.SOON, Pantry.state(today.plusDays(3), today))
        assertEquals(PantryState.OK, Pantry.state(today.plusDays(4), today))
        assertEquals(PantryState.UNDATED, Pantry.state(null, today))
    }

    @Test fun `aviso el dia antes de caducar`() {
        assertEquals(today.plusDays(9), Pantry.reminderDay(today.plusDays(10), today))
        assertEquals(today, Pantry.reminderDay(today.plusDays(1), today))
        // Apuntado el mismo día en que caduca: se avisa hoy.
        assertEquals(today, Pantry.reminderDay(today, today))
        assertNull("ya caducado: sin aviso", Pantry.reminderDay(today.minusDays(1), today))
        assertNull(Pantry.reminderDay(null, today))
    }

    @Test fun `la despensa se ordena por caducidad y lo que no tiene fecha va al final`() {
        data class P(val n: String, val d: LocalDate?)
        val l = listOf(P("yogur", today.plusDays(5)), P("sal", null), P("leche", today.minusDays(1)), P("arroz", today.plusDays(5)))
        assertEquals(listOf("leche", "arroz", "yogur", "sal"), Pantry.sorted(l, { it.d }, { it.n }).map { it.n })
    }

    // ---------------- Lista de deseos
    @Test fun `precio objetivo alcanzado`() {
        assertTrue(Wishes.reached(1999, 2000))
        assertTrue(Wishes.reached(2000, 2000))
        assertFalse(Wishes.reached(2001, 2000))
        assertFalse(Wishes.reached(null, 2000))
        assertFalse(Wishes.reached(1000, null))
        assertFalse(Wishes.reached(1000, 0))
        assertEquals(500L, Wishes.gap(2500, 2000))
        assertEquals(0L, Wishes.gap(1500, 2000))
        assertNull(Wishes.gap(null, 2000))
    }

    // ---------------- Repartos entre varios
    @Test fun `saldos en centimos con el resto repartido por el orden del grupo`() {
        val b = Splits.balances(listOf("Yo", "Ana", "Luis"), listOf(
            SplitExpense("Yo", 1000),                         // entre todos: 334 + 333 + 333
            SplitExpense("Ana", 600, listOf("Luis", "Ana")),  // solo Ana y Luis: 300 + 300
            SplitExpense("Luis", 0),                          // importes no válidos no cuentan
        ))
        assertEquals(listOf("Yo", "Ana", "Luis"), b.map { it.person })
        assertEquals(listOf(334L, 633L, 633L), b.map { it.share })
        assertEquals(listOf(666L, -33L, -633L), b.map { it.cents })
        assertEquals(0L, b.sumOf { it.cents })
        assertEquals(listOf(SplitTransfer("Luis", "Yo", 633), SplitTransfer("Ana", "Yo", 33)), Splits.settle(b))
        assertEquals(1600L, Splits.total(listOf(SplitExpense("Yo", 1000), SplitExpense("Ana", 600), SplitExpense("Ana", -5))))
    }

    @Test fun `el resto va siempre a los primeros del grupo aunque se escriban en otro orden`() {
        val b = Splits.balances(listOf("Yo", "Ana", "Luis"), listOf(SplitExpense("Ana", 101, listOf("Luis", "Yo"))))
        assertEquals(listOf(51L, 0L, 50L), b.map { it.share })
        // Mismo resultado repitiendo el cálculo (determinista).
        assertEquals(b, Splits.balances(listOf("Yo", "Ana", "Luis"), listOf(SplitExpense("Ana", 101, listOf("Luis", "Yo")))))
    }

    @Test fun `nombres sin acentos ni mayusculas y quien no estaba se anade al final`() {
        val b = Splits.balances(listOf("Yo", "Ana"), listOf(SplitExpense("ána ", 900), SplitExpense("Pedro", 300, listOf("Pedro", "yo"))))
        assertEquals(listOf("Yo", "Ana", "Pedro"), b.map { it.person })
        assertEquals(listOf(300L + 150L, 300L, 300L + 150L), b.map { it.share })
        assertEquals(listOf(-450L, 600L, -150L), b.map { it.cents })
    }

    @Test fun `transferencias minimas deudor mayor con acreedor mayor`() {
        val b = Splits.balances(listOf("A", "B", "C", "D"), listOf(SplitExpense("A", 10000), SplitExpense("B", 2000)))
        assertEquals(listOf(7000L, -1000L, -3000L, -3000L), b.map { it.cents })
        val t = Splits.settle(b)
        // Empate entre C y D: decide el orden del grupo.
        assertEquals(listOf(SplitTransfer("C", "A", 3000), SplitTransfer("D", "A", 3000), SplitTransfer("B", "A", 1000)), t)
        assertTrue("como mucho N − 1 pagos", t.size <= 3)
        // Tras pagar, todos quedan a cero.
        val after = b.associate { it.person to it.cents }.toMutableMap()
        t.forEach { after[it.from] = after.getValue(it.from) + it.cents; after[it.to] = after.getValue(it.to) - it.cents }
        assertTrue(after.values.all { it == 0L })
        assertTrue(Splits.settle(Splits.balances(listOf("Yo", "Ana"), emptyList())).isEmpty())
    }

    @Test fun `varios acreedores y deudores`() {
        val b = listOf(SplitBalance("Yo", 5000, 2000), SplitBalance("Eva", 3000, 2000), SplitBalance("Ana", 500, 2000), SplitBalance("Luis", 0, 2500))
        // Yo +3000, Eva +1000, Ana −1500, Luis −2500
        assertEquals(
            listOf(SplitTransfer("Luis", "Yo", 2500), SplitTransfer("Ana", "Eva", 1000), SplitTransfer("Ana", "Yo", 500)),
            Splits.settle(b),
        )
    }

    // ---------------- Itinerario
    @Test fun `hora del itinerario`() {
        assertEquals(LocalTime.of(9, 30), Itinerary.parseTime("9:30"))
        assertEquals(LocalTime.of(9, 30), Itinerary.parseTime(" 09.30 "))
        assertEquals(LocalTime.of(21, 5), Itinerary.parseTime("21h05"))
        assertNull(Itinerary.parseTime("24:00"))
        assertNull(Itinerary.parseTime("por la tarde"))
        assertNull(Itinerary.parseTime(""))
        assertNull(Itinerary.parseTime(null))
    }

    @Test fun `itinerario ordenado por dia y hora`() {
        data class S(val t: String, val d: LocalDate?, val h: String)
        val d1 = today; val d2 = today.plusDays(1)
        val l = listOf(S("cena", d1, "21:00"), S("museo", d2, "10:00"), S("paseo", d1, ""), S("vuelo", d1, "8:15"), S("idea", null, ""))
        val g = Itinerary.byDay(l, { it.d }, { it.h })
        assertEquals(listOf(d1, d2, null), g.map { it.first })
        assertEquals(listOf("vuelo", "cena", "paseo"), g[0].second.map { it.t })
        assertEquals(2, Itinerary.dayNumber(d1, d2))
        assertNull(Itinerary.dayNumber(d2, d1))
    }
}
