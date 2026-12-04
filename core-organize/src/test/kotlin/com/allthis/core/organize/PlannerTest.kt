package com.allthis.core.organize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class PlannerTest {
    private val today = LocalDate.of(2026, 12, 4) // viernes

    @Test fun periodosSeGuardanYCalculan() {
        val e = Every(3, PeriodUnit.MONTHS)
        assertEquals(e, Every.parse(e.key))
        assertNull(Every.parse("0:DAYS"))
        assertNull(Every.parse("basura"))
        assertEquals(LocalDate.of(2027, 2, 28), Every(3, PeriodUnit.MONTHS).after(LocalDate.of(2026, 11, 30)))
        assertEquals("Cada mes", Every(1, PeriodUnit.MONTHS).label)
        assertEquals("Cada 2 semanas", Every(2, PeriodUnit.WEEKS).label)
    }

    @Test fun ultimaVezEnPalabras() {
        assertEquals("Nunca", LastTime.since(null, today))
        assertEquals("Hoy", LastTime.since(today, today))
        assertEquals("Ayer", LastTime.since(today.minusDays(1), today))
        assertEquals("Hace 5 días", LastTime.since(today.minusDays(5), today))
        assertEquals("Hace 3 semanas", LastTime.since(today.minusDays(21), today))
        assertEquals("Hace 4 meses", LastTime.since(today.minusMonths(4), today))
        assertEquals("Hace 1 año y 2 meses", LastTime.since(today.minusMonths(14), today))
        assertEquals("Hace 2 años", LastTime.since(today.minusYears(2), today))
    }

    @Test fun estadoDeUltimaVez() {
        val month = Every(1, PeriodUnit.MONTHS)
        assertEquals(LastTimeState.NEVER, LastTime.state(null, month, today))
        assertEquals(LastTimeState.OK, LastTime.state(today.minusDays(3), month, today))
        assertEquals(LastTimeState.SOON, LastTime.state(today.minusDays(27), month, today))
        assertEquals(LastTimeState.DUE, LastTime.state(today.minusMonths(1), month, today))
        assertEquals(LastTimeState.OK, LastTime.state(today.minusYears(3), null, today)) // sin periodo nunca «toca»
        assertEquals(10L, LastTime.averageDays(listOf(today, today.minusDays(10), today.minusDays(20), today.minusDays(20))))
        assertNull(LastTime.averageDays(listOf(today)))
    }

    @Test fun gestiones() {
        assertEquals(0.5f, Errands.progress(ErrandStatus.SUBMITTED))
        assertEquals(0f, Errands.progress(ErrandStatus.CANCELLED))
        assertEquals(1f, Errands.progress(ErrandStatus.RESOLVED))
        assertEquals(LocalDate.of(2027, 1, 3), Errands.noResponseDate(today, 30))
        assertNull(Errands.noResponseDate(today, null))
        assertNull(Errands.deadline(today, ErrandStatus.RESOLVED, today))
        assertEquals(DeadlineState.EXPIRED, Errands.deadline(today.minusDays(1), ErrandStatus.WAITING, today)!!.state)
        val sorted = listOf(
            Triple(ErrandStatus.RESOLVED, ErrandPriority.HIGH, today),
            Triple(ErrandStatus.PENDING, ErrandPriority.LOW, today),
            Triple(ErrandStatus.WAITING, ErrandPriority.HIGH, today.plusDays(30)),
            Triple(ErrandStatus.PENDING, ErrandPriority.HIGH, today.plusDays(2)),
        ).sortedBy { Errands.sortKey(it.first, it.second, it.third) }
        assertEquals(listOf(today.plusDays(2), today.plusDays(30), today, today), sorted.map { it.third })
        assertEquals(ErrandStatus.PENDING, ErrandStatus.of("desconocido"))
    }

    @Test fun horasDeDescansoCruzandoMedianoche() {
        val q = QuietHours.DEFAULT // 22:00–08:00
        assertTrue(q.contains(LocalTime.of(23, 0)))
        assertTrue(q.contains(LocalTime.of(7, 59)))
        assertFalse(q.contains(LocalTime.of(8, 0)))
        assertFalse(q.contains(LocalTime.of(21, 59)))
        assertEquals(LocalDateTime.of(2026, 12, 5, 8, 0), q.after(LocalDateTime.of(2026, 12, 4, 23, 30)))
        assertEquals(LocalDateTime.of(2026, 12, 4, 8, 0), q.after(LocalDateTime.of(2026, 12, 4, 3, 0)))
        val day = QuietHours(13 * 60, 15 * 60)
        assertEquals(LocalDateTime.of(2026, 12, 4, 15, 0), day.after(LocalDateTime.of(2026, 12, 4, 14, 0)))
        assertFalse(QuietHours(0, 0).contains(LocalTime.NOON))
    }

    @Test fun insistenciaConLimiteSinBucles() {
        val now = LocalDateTime.of(2026, 12, 4, 10, 0)
        val p = Persistence(15, maxRepeats = 3)
        assertEquals(now.plusMinutes(15), Nag.next(now, p, 0, null))
        assertEquals(now.plusMinutes(15), Nag.next(now, p, 2, null))
        assertNull(Nag.next(now, p, 3, null)) // límite alcanzado: se deja de insistir
        // Intervalos menores de 5 min no se permiten.
        assertEquals(5, Nag.interval(Persistence(1), 0))
        // Más frecuente cada dos repeticiones, nunca por debajo de 5 min.
        val e = Persistence(60, escalate = true)
        assertEquals(listOf(60, 60, 30, 30, 15, 15, 7, 7, 5, 5), (0..9).map { Nag.interval(e, it) })
        // No insiste en horas de descanso: pasa a las 8:00.
        assertEquals(LocalDateTime.of(2026, 12, 5, 8, 0), Nag.next(LocalDateTime.of(2026, 12, 4, 21, 50), p, 0, QuietHours.DEFAULT))
    }

    @Test fun rutinas() {
        assertEquals("Todos los días", Routines.label(Routines.EVERY_DAY))
        assertEquals("De lunes a viernes", Routines.label(Routines.WEEKDAYS))
        assertEquals("Fines de semana", Routines.label(Routines.WEEKEND))
        assertEquals("L, X, V", Routines.label(RoutineKind.SPORT.defaultDays))
        val fri9 = LocalDateTime.of(2026, 12, 4, 9, 0) // viernes
        assertEquals(LocalDateTime.of(2026, 12, 7, 8, 30), Routines.next(Routines.WEEKDAYS, 8 * 60 + 30, fri9)) // lunes
        assertEquals(LocalDateTime.of(2026, 12, 4, 19, 0), Routines.next(RoutineKind.SPORT.defaultDays, 19 * 60, fri9))
        assertEquals(LocalDateTime.of(2026, 12, 5, 10, 0), Routines.next(Routines.WEEKEND, 600, fri9))
        assertNull(Routines.next(0, 600, fri9))
        assertTrue(Routines.isDue(Routines.mask(DayOfWeek.FRIDAY), today))
        assertEquals(RoutineKind.CUSTOM, RoutineKind.of(null))
    }
}
