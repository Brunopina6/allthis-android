package com.allthis.core.common.time

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class RecurrenceTest {
    private val madrid = ZoneId.of("Europe/Madrid")
    private val yearly = Recurrence(RecurrenceType.YEARLY)
    private val monthly = Recurrence(RecurrenceType.MONTHLY)

    @Test fun `29 de febrero anual cae en 28 en anos no bisiestos y vuelve al 29`() {
        val anchor = LocalDateTime.of(2024, 2, 29, 10, 0)
        assertEquals(LocalDateTime.of(2025, 2, 28, 10, 0), yearly.occurrence(anchor, 1))
        assertEquals(LocalDateTime.of(2027, 2, 28, 10, 0), yearly.occurrence(anchor, 3))
        assertEquals(LocalDateTime.of(2028, 2, 29, 10, 0), yearly.occurrence(anchor, 4))
    }

    @Test fun `31 mensual no deriva hacia el 28`() {
        val anchor = LocalDateTime.of(2027, 1, 31, 9, 0)
        assertEquals(LocalDateTime.of(2027, 2, 28, 9, 0), monthly.occurrence(anchor, 1))
        assertEquals(LocalDateTime.of(2027, 3, 31, 9, 0), monthly.occurrence(anchor, 2))
        assertEquals(LocalDateTime.of(2027, 4, 30, 9, 0), monthly.occurrence(anchor, 3))
    }

    @Test fun `hora local se conserva a traves del cambio de horario`() {
        val anchor = LocalDateTime.of(2027, 3, 27, 8, 0) // sábado antes del cambio a CEST
        val daily = Recurrence(RecurrenceType.DAILY)
        val before = ZonedDateTime.ofInstant(daily.occurrenceInstant(anchor, 0, madrid), madrid)
        val after = ZonedDateTime.ofInstant(daily.occurrenceInstant(anchor, 2, madrid), madrid)
        assertEquals(8, before.hour); assertEquals(8, after.hour)
    }

    @Test fun `siguiente ciclo salta ciclos perdidos`() {
        val anchor = LocalDateTime.of(2020, 6, 1, 12, 0)
        val now = ZonedDateTime.of(2026, 12, 3, 12, 0, 0, 0, madrid).toInstant()
        val next = yearly.nextCycleIndexAfter(anchor, 0, now, madrid)
        assertEquals(LocalDateTime.of(2027, 6, 1, 12, 0), yearly.occurrence(anchor, next))
    }

    @Test fun `siguiente ciclo diario tras mucho tiempo converge rapido`() {
        val anchor = LocalDateTime.of(2000, 1, 1, 7, 30)
        val now = ZonedDateTime.of(2026, 12, 3, 8, 0, 0, 0, madrid).toInstant()
        val daily = Recurrence(RecurrenceType.DAILY)
        val next = daily.nextCycleIndexAfter(anchor, 0, now, madrid)
        assertEquals(LocalDateTime.of(2026, 12, 4, 7, 30), daily.occurrence(anchor, next))
    }

    @Test fun `aviso un mes antes a hora concreta`() {
        val occ = LocalDateTime.of(2027, 3, 31, 18, 0)
        val t = AlertOffset(1, OffsetUnit.MONTHS, timeOfDayMinutes = 9 * 60).triggerAt(occ, madrid)
        assertEquals(LocalDateTime.of(2027, 2, 28, 9, 0), ZonedDateTime.ofInstant(t, madrid).toLocalDateTime())
    }

    @Test fun `aviso en el momento exacto ignora hora del dia`() {
        val occ = LocalDateTime.of(2027, 3, 31, 18, 0)
        val t = AlertOffset(0, OffsetUnit.MINUTES, timeOfDayMinutes = 60).triggerAt(occ, madrid)
        assertEquals(occ, ZonedDateTime.ofInstant(t, madrid).toLocalDateTime())
    }

    @Test fun `politica de ciclo anual - detener reinicia para el ano siguiente`() {
        val anchor = LocalDateTime.of(2026, 12, 3, 10, 0)
        val target = yearly.occurrenceInstant(anchor, 0, madrid)
        val now = target.plusSeconds(60)
        val d = CyclePolicy.decide(anchor, madrid, yearly, 0, target.toEpochMilli(), now, userStopped = true)
        assertTrue(d is CyclePolicy.Decision.Advance)
        d as CyclePolicy.Decision.Advance
        assertEquals(1, d.newCycleIndex)
        assertEquals(target, d.newStart)
        assertEquals(yearly.occurrenceInstant(anchor, 1, madrid), d.newTarget)
    }

    @Test fun `politica de ciclo - sin detener se mantiene al 100 durante la gracia`() {
        val anchor = LocalDateTime.of(2026, 12, 3, 10, 0)
        val target = yearly.occurrenceInstant(anchor, 0, madrid)
        val d = CyclePolicy.decide(anchor, madrid, yearly, 0, target.toEpochMilli(), target.plusSeconds(3600), userStopped = false)
        assertEquals(CyclePolicy.Decision.Keep, d)
    }

    @Test fun `politica de ciclo - alarma ignorada no bloquea la recurrencia`() {
        val anchor = LocalDateTime.of(2026, 12, 3, 10, 0)
        val target = yearly.occurrenceInstant(anchor, 0, madrid)
        val d = CyclePolicy.decide(anchor, madrid, yearly, 0, target.toEpochMilli(), target.plusMillis(CyclePolicy.GRACE_MS + 1), userStopped = false)
        assertTrue(d is CyclePolicy.Decision.Advance)
    }

    @Test fun `evento unico se completa y no avanza`() {
        val anchor = LocalDateTime.of(2026, 12, 3, 10, 0)
        val target = Recurrence.None.occurrenceInstant(anchor, 0, madrid)
        val d = CyclePolicy.decide(anchor, madrid, Recurrence.None, 0, target.toEpochMilli(), target.plusSeconds(1), userStopped = true)
        assertEquals(CyclePolicy.Decision.Complete, d)
    }

    @Test fun `antes del objetivo no hace nada aunque se detenga`() {
        val anchor = LocalDateTime.of(2026, 12, 3, 10, 0)
        val target = yearly.occurrenceInstant(anchor, 0, madrid)
        val d = CyclePolicy.decide(anchor, madrid, yearly, 0, target.toEpochMilli(), target.minusSeconds(10), userStopped = true)
        assertEquals(CyclePolicy.Decision.Keep, d)
    }
}
