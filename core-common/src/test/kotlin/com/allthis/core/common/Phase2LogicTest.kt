package com.allthis.core.common

import com.allthis.core.common.ics.Ics
import com.allthis.core.common.ics.IcsItem
import com.allthis.core.common.text.CaptureClassifier
import com.allthis.core.common.text.CaptureSplitter
import com.allthis.core.common.text.CaptureType
import com.allthis.core.common.text.Fuzzy
import com.allthis.core.common.text.TextNormalizer
import com.allthis.core.common.time.Recurrence
import com.allthis.core.common.time.RecurrenceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class Phase2LogicTest {
    private val now = LocalDateTime.of(2026, 12, 3, 10, 0) // jueves

    @Test fun `vaciar mi mente separa lineas, vinetas y punto y coma`() {
        val parts = CaptureSplitter.split("- comprar pan\n• llamar al dentista; pagar la luz\n\n1. idea para el viaje\n[ ] revisar seguro")
        assertEquals(listOf("comprar pan", "llamar al dentista", "pagar la luz", "idea para el viaje", "revisar seguro"), parts)
    }

    @Test fun `clasifica tareas, notas y enlaces`() {
        assertEquals(CaptureType.TASK, CaptureClassifier.classify("Comprar pan", now).type)
        assertEquals(CaptureType.NOTE, CaptureClassifier.classify("Idea: app de recetas con fotos", now).type)
        val link = CaptureClassifier.classify("mirar www.ejemplo.com/oferta", now)
        assertEquals(CaptureType.LINK, link.type); assertEquals("https://www.ejemplo.com/oferta", link.url)
    }

    @Test fun `interpreta fechas y horas en espanol`() {
        val a = CaptureClassifier.classify("Llamar a mamá mañana a las 18", now)
        assertEquals(LocalDateTime.of(2026, 12, 4, 18, 0), a.due); assertTrue(a.hasTime)
        assertEquals(LocalDateTime.of(2026, 12, 7, 9, 0), CaptureClassifier.classify("dentista el lunes", now).due)
        assertEquals(LocalDateTime.of(2026, 12, 5, 9, 0), CaptureClassifier.classify("pasado mañana revisar coche", now).due)
        assertEquals(LocalDateTime.of(2027, 1, 15, 9, 0), CaptureClassifier.classify("renovar DNI 15/01", now).due)
        assertEquals(LocalDateTime.of(2026, 12, 3, 17, 0), CaptureClassifier.classify("recoger paquete a las 5 de la tarde", now).due)
        // «por la mañana» es franja horaria, no «mañana».
        assertNull(CaptureClassifier.classify("me gusta correr por la mañana", now).due)
    }

    @Test fun `busqueda tolera errores de escritura`() {
        val vocab = listOf("cumpleanos", "contrato", "seguro", "nomina", "julio")
        assertEquals("cumpleanos", Fuzzy.correct("cumpelanos", vocab))
        assertEquals("contrato", Fuzzy.correct("contrto", vocab))
        assertEquals("nomina", Fuzzy.correct("nomia", vocab))
        assertNull(Fuzzy.correct("pan", vocab))
        assertEquals(listOf("factura", "de", "la", "lavadora"), TextNormalizer.words("Factura de la lavadora!"))
    }

    @Test fun `ics ida y vuelta conserva recurrencia, zona y caracteres especiales`() {
        val zone = ZoneId.of("Europe/Madrid")
        val items = listOf(
            IcsItem("a1", "Cumpleaños de Ana; fiesta, sorpresa", "Línea 1\nLínea 2", LocalDateTime.of(2027, 2, 28, 20, 30), zone, recurrence = Recurrence(RecurrenceType.YEARLY)),
            IcsItem("t1", "Pagar seguro", "", LocalDateTime.of(2026, 12, 20, 0, 0), zone, allDay = true, isTodo = true),
            IcsItem("w2", "Riego " + "x".repeat(120), "", LocalDateTime.of(2026, 12, 5, 8, 0), zone, recurrence = Recurrence(RecurrenceType.WEEKLY, 2)),
        )
        val text = Ics.write(items)
        assertTrue(text.lines().all { it.toByteArray().size <= 75 })
        val back = Ics.parse(text, ZoneId.of("UTC"))
        // Las fechas de día completo son «flotantes»: se leen en la zona local del dispositivo.
        assertEquals(items.map { if (it.allDay) it.copy(zone = ZoneId.of("UTC")) else it }, back)
    }

    @Test fun `ics importa formatos de otros calendarios`() {
        val google = """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            DTSTART:20270115T090000Z
            SUMMARY:Reunión
            UID:g1@google.com
            BEGIN:VALARM
            TRIGGER:-PT10M
            DESCRIPTION:Aviso
            END:VALARM
            END:VEVENT
            BEGIN:VEVENT
            DTSTART;VALUE=DATE:20270301
            SUMMARY:Aniversario
            RRULE:FREQ=YEARLY;BYMONTH=3
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()
        val r = Ics.parse(google, ZoneId.of("Europe/Madrid"))
        assertEquals(2, r.size)
        assertEquals(LocalDateTime.of(2027, 1, 15, 10, 0), r[0].start)
        assertEquals("", r[0].description)
        assertTrue(r[1].allDay); assertEquals(RecurrenceType.YEARLY, r[1].recurrence.type)
    }
}
