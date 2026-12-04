package com.allthis.core.organize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class OrganizeTest {
    private val today = LocalDate.of(2026, 12, 4)

    @Test fun `plazos de devolucion y garantia`() {
        assertNull(Deadlines.returnDeadline(null, 14)) // sin entrega no hay plazo
        assertEquals(LocalDate.of(2026, 12, 18), Deadlines.returnDeadline(today, Deadlines.DEFAULT_RETURN_DAYS))
        assertEquals(LocalDate.of(2029, 12, 4), Deadlines.warrantyEnd(null, today, Deadlines.DEFAULT_WARRANTY_MONTHS))
        assertEquals(LocalDate.of(2029, 12, 10), Deadlines.warrantyEnd(LocalDate.of(2026, 12, 10), today, 36))
        assertNull(Deadlines.warrantyEnd(null, null, 36))
        assertEquals(DeadlineState.OK, Deadlines.of(today.plusDays(40), today)!!.state)
        assertEquals(DeadlineState.SOON, Deadlines.of(today.plusDays(10), today)!!.state)
        assertEquals(DeadlineState.LAST_DAYS, Deadlines.of(today.plusDays(3), today)!!.state)
        val past = Deadlines.of(today.minusDays(2), today)!!
        assertEquals(DeadlineState.EXPIRED, past.state); assertEquals("Venció hace 2 días", Deadlines.describe(past))
        assertEquals("Vence hoy", Deadlines.describe(Deadlines.of(today, today)!!))
    }

    @Test fun `mantenimiento del hogar`() {
        assertEquals(today, HomeMaintenance.next(null, 12, today))
        assertEquals(LocalDate.of(2027, 3, 31), HomeMaintenance.next(LocalDate.of(2025, 3, 31), 24, today))
        assertEquals("Cada 2 años", HomeMaintenance.intervalText(24))
        assertEquals("Cada 3 meses", HomeMaintenance.intervalText(3))
        assertEquals("Cada mes", HomeMaintenance.intervalText(1))
        assertEquals(24, HomeMaintenance.template("boiler")!!.months)
    }

    @Test fun `horarios de toma`() {
        val t = DoseTimes.parse("8, 14:30 y 22h; 25 y 8")
        assertEquals(listOf(LocalTime.of(8, 0), LocalTime.of(14, 30), LocalTime.of(22, 0)), t)
        assertEquals("08:00, 14:30, 22:00", DoseTimes.format(t))
        // Tratamiento de 2 días: solo cuenta las tomas dentro del tratamiento y desde ahora.
        val start = today; val end = today.plusDays(1)
        val doses = DoseTimes.upcoming(t, start, end, today.atTime(12, 0), today.plusDays(5).atStartOfDay())
        assertEquals(listOf(today.atTime(14, 30), today.atTime(22, 0), end.atTime(8, 0), end.atTime(14, 30), end.atTime(22, 0)), doses)
        assertTrue(DoseTimes.isActive(start, null, today.plusYears(1)))
        assertFalse(DoseTimes.isActive(start, end, today.minusDays(1)))
        assertTrue(DoseTimes.upcoming(emptyList(), start, end, today.atTime(0, 0), today.plusDays(1).atTime(0, 0)).isEmpty())
    }

    @Test fun `cumpleanos y edad`() {
        val birth = LocalDate.of(1990, 12, 10)
        assertEquals(35, FamilyDates.age(birth, today))
        assertEquals(LocalDate.of(2026, 12, 10), FamilyDates.nextBirthday(birth, today))
        assertEquals(36, FamilyDates.turning(birth, today))
        assertEquals(LocalDate.of(2027, 2, 28), FamilyDates.nextBirthday(LocalDate.of(2000, 2, 29), today))
        assertEquals(LocalDate.of(2028, 2, 29), FamilyDates.nextBirthday(LocalDate.of(2000, 2, 29), LocalDate.of(2028, 1, 1)))
        assertEquals(today, FamilyDates.nextBirthday(LocalDate.of(2020, 12, 4), today))
    }

    @Test fun `csv seguro para hojas de calculo`() {
        val csv = Csv.table(listOf("Nombre", "Precio"), listOf(listOf("Tele; 55\"", "499,00"), listOf("=HYPERLINK(1)", "1\n2")))
        assertEquals("Nombre;Precio\r\n\"Tele; 55\"\"\";499,00\r\n'=HYPERLINK(1);1 2\r\n", csv)
    }

    @Test fun `estados y categorias tolerantes`() {
        assertEquals(OrderStatus.ORDERED, OrderStatus.of("raro"))
        assertTrue(OrderStatus.SHIPPED.open); assertFalse(OrderStatus.DELIVERED.open)
        assertEquals(HomeCategory.OTHER, HomeCategory.of(null))
        assertEquals(FamilyRelation.CHILD, FamilyRelation.of("CHILD"))
        assertEquals(HealthRecordKind.LAB, HealthRecordKind.of("LAB"))
    }
}
