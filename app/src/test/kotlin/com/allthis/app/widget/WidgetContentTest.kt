package com.allthis.app.widget

import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.EventStatus
import com.allthis.core.data.model.TaskItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** Contenido del widget con datos ficticios. */
class WidgetContentTest {
    private val zone = ZoneId.of("Europe/Madrid")
    private fun at(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
    private val now = at("2026-12-06T09:15:00")

    private fun ev(id: Long, title: String, target: String, status: EventStatus = EventStatus.ACTIVE, demo: Boolean = false) =
        CountdownEvent(id = id, title = title, anchor = LocalDateTime.parse(target), zone = zone, startAt = at("2026-01-01T00:00:00"), targetAt = at(target), status = status, isDemo = demo)

    private fun task(title: String, due: String?, done: Boolean = false) = TaskItem(title = title, dueAt = due?.let(::at), done = done)

    @Test fun nextCountdownUsesCalendarDays() {
        val m = WidgetContent.build(
            listOf(ev(1, "Venta del piso", "2027-01-25T00:00:00"), ev(2, "Viaje", "2027-03-01T10:00:00"), ev(3, "Pasado", "2026-12-01T10:00:00"), ev(4, "Completada", "2026-12-10T10:00:00", EventStatus.COMPLETED), ev(5, "Ejemplo", "2026-12-07T10:00:00", demo = true)),
            emptyList(), now, zone, appLock = false,
        )
        assertEquals("Venta del piso", m.countdown!!.title)
        assertEquals("50", m.countdown!!.big)
        assertEquals("días", m.countdown!!.unit)
    }

    @Test fun sameDayShowsHours() {
        val m = WidgetContent.build(listOf(ev(1, "Cena", "2026-12-06T21:30:00")), emptyList(), now, zone, false)
        assertEquals("12" to "h", m.countdown!!.big to m.countdown!!.unit)
        val tomorrow = WidgetContent.build(listOf(ev(1, "Cita", "2026-12-07T08:00:00")), emptyList(), now, zone, false)
        assertEquals("1" to "día", tomorrow.countdown!!.big to tomorrow.countdown!!.unit)
    }

    @Test fun todayIncludesOverdueSortedAndLimited() {
        val tasks = listOf(
            task("Llamar al taller", "2026-12-06T18:00:00"), task("Pagar recibo", "2026-12-04T10:00:00"),
            task("Comprar pan", "2026-12-06T10:00:00"), task("Regar plantas", "2026-12-06T20:00:00"),
            task("Mañana", "2026-12-07T10:00:00"), task("Hecha", "2026-12-06T08:00:00", done = true), task("Sin fecha", null),
        )
        val m = WidgetContent.build(emptyList(), tasks, now, zone, false)
        assertEquals(4, m.pendingToday)
        assertEquals(listOf("Pagar recibo", "Comprar pan", "Llamar al taller"), m.today)
        assertEquals("4 cosas para hoy", m.todayLine)
        assertNull(m.countdown)
    }

    @Test fun appLockHidesAllTitles() {
        val m = WidgetContent.build(listOf(ev(1, "Boda secreta", "2027-01-25T00:00:00")), listOf(task("Médico", "2026-12-06T12:00:00")), now, zone, appLock = true)
        assertEquals("Cuenta atrás", m.countdown!!.title)
        assertTrue(m.today.isEmpty())
        assertEquals(1, m.pendingToday)
        assertEquals("1 cosa para hoy", m.todayLine)
        assertTrue(m.hidden)
    }
}
