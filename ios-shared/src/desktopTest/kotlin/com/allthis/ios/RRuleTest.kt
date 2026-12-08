package com.allthis.ios

import com.allthis.ios.data.AgendaCalendar
import com.allthis.ios.data.AppData
import com.allthis.ios.data.CalendarEntry
import com.allthis.ios.data.EndMode
import com.allthis.ios.data.Ics
import com.allthis.ios.data.MonthMode
import com.allthis.ios.data.RRules
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.RuleForm
import com.allthis.ios.data.Store
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Reglas de repetición completas del calendario (RRULE, EXDATE, RDATE) e ida y vuelta de .ics. */
class RRuleTest {
    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-rrule").toFile().path)
    }

    private val madrid = TimeZone.of("Europe/Madrid")
    private fun d(s: String) = LocalDate.parse(s)
    private fun dt(s: String) = LocalDateTime.parse(s)
    private fun days(vararg s: String) = s.map(::d)

    /** Expande [rule] desde [start] entre [from] y [to]. */
    private fun exp(rule: String, start: String, from: String = start, to: String = "2040-12-31", limit: Int = 1000) =
        RRules.expand(assertNotNull(RRules.parse(rule)), d(start), d(from), d(to), limit)

    // ---------- Expandir ----------

    @Test fun semanalConVariosDias() {
        assertEquals(days("2026-12-07", "2026-12-09", "2026-12-11", "2026-12-14", "2026-12-16", "2026-12-18"),
            exp("FREQ=WEEKLY;BYDAY=MO,WE,FR", "2026-12-07", to = "2026-12-20"))
        // Cada 2 semanas, martes y jueves, con el inicio en martes.
        assertEquals(days("2026-12-08", "2026-12-10", "2026-12-22", "2026-12-24"),
            exp("FREQ=WEEKLY;INTERVAL=2;BYDAY=TU,TH", "2026-12-08", to = "2026-12-31"))
    }

    @Test fun segundoLunesYUltimoViernes() {
        assertEquals(days("2026-12-14", "2027-01-11", "2027-02-08", "2027-03-08"), exp("FREQ=MONTHLY;BYDAY=2MO;COUNT=4", "2026-12-14"))
        assertEquals(days("2026-12-25", "2027-01-29", "2027-02-26"), exp("FREQ=MONTHLY;BYDAY=-1FR", "2026-12-25", to = "2027-02-28"))
    }

    @Test fun mesesDe31Dias() {
        // RFC 5545: sin ese día en el mes, se salta.
        assertEquals(days("2027-01-31", "2027-03-31", "2027-05-31", "2027-07-31"), exp("FREQ=MONTHLY;COUNT=4", "2027-01-31"))
        // Último día de cada mes.
        assertEquals(days("2027-01-31", "2027-02-28", "2027-03-31", "2027-04-30"), exp("FREQ=MONTHLY;BYMONTHDAY=-1;COUNT=4", "2027-01-31"))
        // La repetición sencilla de la app (como Android) cae el último día de los meses cortos…
        val c = CalendarEntry("c", "u", "Alquiler", "2027-01-31", repeat = Repeat.MONTHLY)
        assertEquals(days("2027-01-31", "2027-02-28", "2027-03-31", "2027-04-30"), AgendaCalendar.entryDays(c, d("2027-01-01"), d("2027-04-30")))
        // …y se exporta con una regla que da lo mismo en otros calendarios.
        val equiv = assertNotNull(RRules.fromSimple(Repeat.MONTHLY, 1, d("2027-01-31")))
        assertEquals("FREQ=MONTHLY;BYMONTHDAY=28,29,30,31;BYSETPOS=-1", equiv.text())
        assertEquals(days("2027-01-31", "2027-02-28", "2027-03-31", "2027-04-30"), RRules.expand(equiv, d("2027-01-31"), d("2027-01-01"), d("2027-04-30")))
        assertEquals(d("2028-02-29"), RRules.expand(equiv, d("2027-01-31"), d("2028-02-01"), d("2028-02-29")).single())
        // Desde el 30: el 30, o el último día de febrero.
        assertEquals(days("2027-01-30", "2027-02-28", "2027-03-30"), RRules.expand(RRules.fromSimple(Repeat.MONTHLY, 1, d("2027-01-30"))!!, d("2027-01-30"), d("2027-01-01"), d("2027-03-31")))
    }

    @Test fun veintinueveDeFebrero() {
        assertEquals(days("2028-02-29", "2032-02-29", "2036-02-29"), exp("FREQ=YEARLY;COUNT=3", "2028-02-29"))
        val equiv = assertNotNull(RRules.fromSimple(Repeat.YEARLY, 1, d("2028-02-29")))
        assertEquals("FREQ=YEARLY;BYMONTH=2;BYMONTHDAY=28,29;BYSETPOS=-1", equiv.text())
        assertEquals(days("2028-02-29", "2029-02-28", "2030-02-28", "2031-02-28", "2032-02-29"), RRules.expand(equiv, d("2028-02-29"), d("2028-01-01"), d("2032-12-31")))
        // La app hace lo mismo con la repetición sencilla.
        val c = CalendarEntry("c", "u", "Cumple", "2028-02-29", repeat = Repeat.YEARLY)
        assertEquals(d("2029-02-28"), AgendaCalendar.entryDays(c, d("2029-01-01"), d("2029-12-31")).single())
    }

    @Test fun bySetPosYAnuales() {
        // Último día laborable del mes.
        assertEquals(days("2026-12-31", "2027-01-29", "2027-02-26"), exp("FREQ=MONTHLY;BYDAY=MO,TU,WE,TH,FR;BYSETPOS=-1", "2026-12-31", to = "2027-02-28"))
        // Acción de Gracias: 4.º jueves de noviembre.
        assertEquals(days("2026-11-26", "2027-11-25", "2028-11-23"), exp("FREQ=YEARLY;BYMONTH=11;BYDAY=4TH", "2026-11-26", to = "2028-12-31"))
        // Primer lunes del año (posición dentro del año, sin BYMONTH).
        assertEquals(days("2027-01-04", "2028-01-03"), exp("FREQ=YEARLY;BYDAY=1MO", "2027-01-04", to = "2028-12-31"))
        // Días 1 y 15 de enero y julio.
        assertEquals(days("2027-01-01", "2027-01-15", "2027-07-01", "2027-07-15"), exp("FREQ=YEARLY;BYMONTH=1,7;BYMONTHDAY=1,15", "2027-01-01", to = "2027-12-31"))
        // Diaria limitada a días laborables.
        assertEquals(days("2026-12-11", "2026-12-14"), exp("FREQ=DAILY;BYDAY=MO,TU,WE,TH,FR", "2026-12-11", to = "2026-12-14"))
    }

    @Test fun untilIntervaloYCount() {
        assertEquals(days("2026-12-07", "2026-12-10", "2026-12-13", "2026-12-16"), exp("FREQ=DAILY;INTERVAL=3;UNTIL=20261216", "2026-12-07"))
        // COUNT cuenta desde el principio aunque se pida un rango posterior.
        assertEquals(days("2026-12-21"), exp("FREQ=WEEKLY;COUNT=3", "2026-12-07", from = "2026-12-20", to = "2026-12-31"))
        assertEquals(emptyList(), exp("FREQ=WEEKLY;COUNT=3", "2026-12-07", from = "2026-12-22", to = "2027-12-31"))
        // UNTIL en UTC: se pasa a la fecha local.
        val r = assertNotNull(RRules.parse("FREQ=DAILY;UNTIL=20261231T225959Z", madrid))
        assertEquals(d("2026-12-31"), r.until)
        assertEquals(d("2027-02-10"), RRules.lastDate(RRules.parse("FREQ=MONTHLY;COUNT=3")!!, d("2026-12-10")))
    }

    @Test fun eficienteYConLimite() {
        // Diaria desde 1990: se salta lo anterior sin recorrerlo y respeta el límite.
        val t = System.nanoTime()
        assertEquals(days("2026-12-08", "2026-12-09"), exp("FREQ=DAILY", "1990-01-01", from = "2026-12-08", to = "2026-12-09"))
        assertEquals(50, exp("FREQ=DAILY", "1990-01-01", from = "2026-01-01", to = "2030-01-01", limit = 50).size)
        // Una regla que nunca coincide (30 de febrero) termina.
        assertEquals(days("2027-02-01"), exp("FREQ=YEARLY;BYMONTH=2;BYMONTHDAY=30", "2027-02-01", to = "9999-12-31"))
        assertTrue((System.nanoTime() - t) / 1_000_000 < 10_000)
        // Frecuencias que no se expanden: solo el inicio.
        assertEquals(days("2026-12-08"), exp("FREQ=HOURLY", "2026-12-08"))
    }

    @Test fun leerYEscribirLaRegla() {
        val r = assertNotNull(RRules.parse("RRULE:freq=monthly;interval=2;byday=2MO,-1FR;bysetpos=1;wkst=SU;byhour=9;count=5"))
        assertEquals(2, r.interval)
        assertEquals(listOf("BYHOUR=9"), r.extra)
        assertEquals(DayOfWeek.SUNDAY, r.wkst)
        assertEquals("FREQ=MONTHLY;INTERVAL=2;COUNT=5;BYDAY=2MO,-1FR;BYSETPOS=1;WKST=SU;BYHOUR=9", r.text())
        assertEquals(r, RRules.parse(r.text()))
        assertEquals(null, RRules.parse("INTERVAL=2"))
        assertEquals("Cada semana: lunes y miércoles", RRules.describe(RRules.parse("FREQ=WEEKLY;BYDAY=MO,WE")!!, d("2026-12-07")))
        assertEquals("Cada mes, el 2.º lunes · 5 veces", RRules.describe(RRules.parse("FREQ=MONTHLY;BYDAY=2MO;COUNT=5")!!, d("2026-12-14")))
        assertEquals("Cada año, el 4.º jueves de noviembre", RRules.describe(RRules.parse("FREQ=YEARLY;BYMONTH=11;BYDAY=4TH")!!, d("2026-11-26")))
        assertEquals("Cada 2 meses, el último viernes · hasta el 31 dic 2027", RRules.describe(RRules.parse("FREQ=MONTHLY;INTERVAL=2;BYDAY=-1FR;UNTIL=20271231")!!, d("2026-12-25")))
    }

    // ---------- Excepciones, fechas sueltas y avisos ----------

    @Test fun excepcionesYFechasSueltas() {
        val c = CalendarEntry("c", "u", "Clase", "2026-12-07", time = "18:00", repeat = Repeat.WEEKLY, rule = "FREQ=WEEKLY;BYDAY=MO,WE",
            exdates = listOf("2026-12-09"), rdates = listOf("2026-12-12"))
        assertEquals(days("2026-12-07", "2026-12-12", "2026-12-14"), AgendaCalendar.entryDays(c, d("2026-12-07"), d("2026-12-14")))
        val items = AgendaCalendar.items(AppData(calendar = listOf(c)), d("2026-12-07"), d("2026-12-14"))
        assertEquals(3, items.size)
        assertTrue(items.all { it.time == "18:00" })
        // Avisos: se salta la ocurrencia borrada.
        val plan = ReminderPlan.plan(AppData(remindersOn = true, calendar = listOf(c.copy(alerts = listOf("0")))), dt("2026-12-08T12:00"))
        assertEquals(listOf(dt("2026-12-12T18:00"), dt("2026-12-14T18:00"), dt("2026-12-16T18:00")), plan.map { it.at })
        // Borrar una ocurrencia desde el Store.
        val s = Store()
        val id = s.saveEntry(CalendarEntry("", "", "Yoga", "2026-12-07", repeat = Repeat.DAILY))
        s.deleteOccurrence(id, "2026-12-08")
        val e = s.data.value.calendar.single()
        assertEquals(listOf("2026-12-08"), e.exdates)
        assertEquals(days("2026-12-07", "2026-12-09"), AgendaCalendar.entryDays(e, d("2026-12-07"), d("2026-12-09")))
    }

    @Test fun cambioDeHorarioMantieneLaHoraLocal() {
        // 29-mar-2026: Madrid pasa a horario de verano. La clase sigue a las 9:00.
        val ics = "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nUID:dst@x\r\nDTSTART;TZID=Europe/Madrid:20260320T090000\r\nDTEND;TZID=Europe/Madrid:20260320T100000\r\n" +
            "SUMMARY:Clase\r\nRRULE:FREQ=WEEKLY;COUNT=4\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"
        val it = Ics.parse(ics, madrid).single()
        assertEquals(LocalTime(9, 0), it.startTime)
        val s = Store()
        s.importIcs(ics, madrid)
        val items = AgendaCalendar.items(s.data.value, d("2026-03-01"), d("2026-04-30"))
        assertEquals(days("2026-03-20", "2026-03-27", "2026-04-03", "2026-04-10"), items.map { x -> x.date })
        assertTrue(items.all { x -> x.time == "09:00" })
        // Al exportar va con TZID: otros calendarios lo ven a las 9:00 también en verano.
        val out = s.exportIcs(madrid)
        assertTrue(out.contains("DTSTART;TZID=Europe/Madrid:20260320T090000"), out)
        assertTrue(out.contains("RRULE:FREQ=WEEKLY;COUNT=4"), out)
        // Una serie en UTC se lee a la hora local de su inicio.
        val utc = Ics.parse(ics.replace("DTSTART;TZID=Europe/Madrid:20260320T090000", "DTSTART:20260320T080000Z"), madrid).single()
        assertEquals(LocalTime(9, 0), utc.startTime)
        // Si al cambiar de zona cambia el día, los días de la semana se mueven con él (lunes 20:00 en Nueva York = martes 2:00 en Madrid).
        val ny = Ics.parse("BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nUID:ny\r\nDTSTART;TZID=America/New_York:20261207T200000\r\nSUMMARY:NY\r\nRRULE:FREQ=WEEKLY;BYDAY=MO,WE\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n", madrid).single()
        assertEquals(d("2026-12-08"), ny.start)
        assertEquals("FREQ=WEEKLY;BYDAY=TU,TH", ny.rule)
    }

    // ---------- Ida y vuelta de .ics ----------

    @Test fun idaYVueltaSinPerderNada() {
        val ics = listOf(
            "BEGIN:VCALENDAR", "VERSION:2.0",
            "BEGIN:VEVENT", "UID:serie@x", "DTSTART;VALUE=DATE:20261214", "SUMMARY:Reunión mensual",
            // Línea plegada en mitad de la regla.
            "RRULE:FREQ=MONTHLY;BYDAY=2MO;UNTIL=2027123", " 1",
            "EXDATE;VALUE=DATE:20270111,20270208", "EXDATE;VALUE=DATE:20270412", "RDATE;VALUE=DATE:20270115",
            "END:VEVENT",
            "BEGIN:VEVENT", "UID:hora@x", "DTSTART:20261207T170000Z", "DTEND:20261207T180000Z", "SUMMARY:Pádel",
            "RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,TH;COUNT=6", "EXDATE:20261210T170000Z",
            "END:VEVENT",
            "BEGIN:VEVENT", "UID:raro@x", "DTSTART;VALUE=DATE:20261201", "SUMMARY:Raro", "RRULE:FREQ=YEARLY;BYWEEKNO=20;BYDAY=MO",
            "END:VEVENT",
            "END:VCALENDAR",
        ).joinToString("\r\n") + "\r\n"
        val s = Store()
        val msg = s.importIcs(ics, madrid)
        assertTrue(msg.startsWith("Importado: 3"), msg)
        assertTrue(msg.contains("1 repetición tiene partes"), msg)
        val cal = s.data.value.calendar.associateBy { it.uid }
        val serie = cal.getValue("serie@x")
        assertEquals("FREQ=MONTHLY;UNTIL=20271231;BYDAY=2MO", serie.rule)
        assertEquals(Repeat.MONTHLY, serie.repeat)
        assertEquals("2027-12-31", serie.until)
        assertEquals(listOf("2027-01-11", "2027-02-08", "2027-04-12"), serie.exdates)
        assertEquals(listOf("2027-01-15"), serie.rdates)
        assertEquals(days("2026-12-14", "2027-01-15", "2027-03-08", "2027-05-10"), AgendaCalendar.entryDays(serie, d("2026-12-01"), d("2027-05-31")))
        val padel = cal.getValue("hora@x")
        assertEquals("18:00", padel.time)
        assertEquals(listOf("2026-12-10"), padel.exdates)
        assertEquals(days("2026-12-07", "2026-12-21", "2026-12-24", "2027-01-04", "2027-01-07"), AgendaCalendar.entryDays(padel, d("2026-12-01"), d("2027-12-31")))
        assertEquals("2027-01-07", padel.until)
        assertEquals("FREQ=YEARLY;BYDAY=MO;BYWEEKNO=20", cal.getValue("raro@x").rule)

        // Exportar y volver a leer: la misma regla, excepciones y fechas sueltas.
        val out = s.exportIcs(madrid)
        assertTrue(out.lines().all { it.encodeToByteArray().size <= 75 })
        assertTrue(out.contains("EXDATE;VALUE=DATE:20270111,20270208,20270412"), out)
        assertTrue(out.contains("RDATE;VALUE=DATE:20270115"), out)
        assertTrue(out.contains("RRULE:FREQ=WEEKLY;INTERVAL=2;COUNT=6;BYDAY=MO,TH"), out)
        assertTrue(out.contains("EXDATE;TZID=Europe/Madrid:20261210T180000"), out)
        assertTrue(out.contains("RRULE:FREQ=YEARLY;BYDAY=MO;BYWEEKNO=20"), out)
        val back = Ics.parse(out, madrid).associateBy { it.uid }
        for (c in cal.values) {
            val b = back.getValue(c.uid)
            assertEquals(c.rule, b.rule, c.uid)
            assertEquals(c.exdates, b.exdates.map { it.toString() }, c.uid)
            assertEquals(c.rdates, b.rdates.map { it.toString() }, c.uid)
            assertEquals(c.time, b.startTime?.let { t -> com.allthis.ios.data.HourMin.text(t) }, c.uid)
        }
        // Y en otra zona (UTC) la hora con TZID se convierte bien.
        assertEquals(LocalTime(17, 0), Ics.parse(out, TimeZone.UTC).first { it.uid == "hora@x" }.startTime)
        // Importar lo exportado no repite nada.
        assertTrue(s.importIcs(out, madrid).startsWith("Ya estaba todo"))
    }

    @Test fun idaYVueltaDeLoCreadoEnLaApp() {
        val s = Store()
        s.saveEntry(CalendarEntry("", "", "Fin de mes", "2027-01-31", repeat = Repeat.MONTHLY, exdates = listOf("2027-03-31")))
        s.saveEntry(CalendarEntry("", "", "Turno", "2026-12-07", time = "07:30", repeat = Repeat.WEEKLY, rule = "FREQ=WEEKLY;BYDAY=MO,WE,FR;UNTIL=20270131"))
        val out = s.exportIcs(madrid)
        assertTrue(out.contains("RRULE:FREQ=MONTHLY;BYMONTHDAY=28,29,30,31;BYSETPOS=-1"), out)
        assertTrue(out.contains("RRULE:FREQ=WEEKLY;UNTIL=20270131T225959Z;BYDAY=MO,WE,FR"), out)
        // Otro iPhone (otra carpeta de datos).
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-rrule-2").toFile().path)
        val s2 = Store()
        assertTrue(s2.data.value.calendar.isEmpty())
        s2.importIcs(out, madrid)
        val mine = s.data.value.calendar
        val theirs = s2.data.value.calendar
        for (c in mine) {
            val o = theirs.first { it.uid == c.uid }
            assertEquals(AgendaCalendar.entryDays(c, d("2026-12-01"), d("2028-12-31")), AgendaCalendar.entryDays(o, d("2026-12-01"), d("2028-12-31")), c.title)
        }
    }

    // ---------- Formulario de la pantalla ----------

    @Test fun formularioDeRepeticion() {
        val mon = d("2026-12-14") // 2.º lunes de diciembre
        val weekly = RuleForm(Repeat.WEEKLY, weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))
        assertEquals("FREQ=WEEKLY;BYDAY=MO,WE", weekly.fields(mon).rule)
        // Solo el día de la fecha: basta la repetición sencilla.
        assertEquals("", RuleForm(Repeat.WEEKLY, weekdays = setOf(DayOfWeek.MONDAY)).fields(mon).rule)
        assertEquals("FREQ=MONTHLY;BYDAY=2MO", RuleForm(Repeat.MONTHLY, month = MonthMode.NTH).fields(mon).rule)
        assertEquals("FREQ=YEARLY;BYMONTH=12;BYDAY=-1MO", RuleForm(Repeat.YEARLY, month = MonthMode.LAST).fields(d("2026-12-28")).rule)
        val count = RuleForm(Repeat.DAILY, every = 2, end = EndMode.AFTER, count = 3).fields(mon)
        assertEquals("FREQ=DAILY;INTERVAL=2;COUNT=3", count.rule)
        assertEquals("2026-12-18", count.until)
        val until = RuleForm(Repeat.MONTHLY, end = EndMode.ON, until = "2027-06-30").fields(mon)
        assertEquals(RuleForm.Fields(Repeat.MONTHLY, 1, "2027-06-30", ""), until)
        assertEquals(RuleForm.Fields(Repeat.NONE, 1, null, ""), RuleForm(Repeat.NONE, end = EndMode.AFTER).fields(mon))
        // Y al revés: la pantalla entiende lo guardado.
        fun of(rule: String, date: String = "2026-12-14") = RuleForm.of(CalendarEntry("c", "u", "x", date, repeat = Repeat.MONTHLY, rule = rule))
        assertEquals(MonthMode.NTH, of("FREQ=MONTHLY;BYDAY=2MO").month)
        assertEquals(MonthMode.LAST, of("FREQ=MONTHLY;BYDAY=-1MO", "2026-12-28").month)
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), of("FREQ=WEEKLY;BYDAY=MO,FR").weekdays)
        assertEquals(EndMode.AFTER, of("FREQ=WEEKLY;COUNT=4").end)
        assertEquals(MonthMode.DAY, of("FREQ=MONTHLY;BYMONTHDAY=28,29,30,31;BYSETPOS=-1", "2027-01-31").month)
        assertEquals("", of("FREQ=MONTHLY;BYMONTHDAY=28,29,30,31;BYSETPOS=-1", "2027-01-31").custom)
        // Lo que no sabe mostrar se conserva como regla importada.
        assertEquals("FREQ=MONTHLY;BYDAY=MO,TU;BYSETPOS=1", of("FREQ=MONTHLY;BYDAY=MO,TU;BYSETPOS=1").custom)
        assertEquals("FREQ=MONTHLY", of("FREQ=MONTHLY", "2027-01-31").custom) // RFC se salta febrero: no es la sencilla
        val kept = of("FREQ=MONTHLY;BYDAY=MO,TU;BYSETPOS=1").fields(mon)
        assertEquals("FREQ=MONTHLY;BYDAY=MO,TU;BYSETPOS=1", kept.rule)
        assertEquals("Cada mes, los lunes y los martes (solo el 1.º)", RuleForm.of(CalendarEntry("c", "u", "x", "2026-12-14", rule = "FREQ=MONTHLY;BYDAY=MO,TU;BYSETPOS=1")).describe(mon))
    }

    @Test fun jsonAntiguoDeCitaSinReglaSeLeeIgual() {
        val old = """{"calendar":[{"id":"c","uid":"u","title":"Vieja","date":"2026-12-07","repeat":"WEEKLY","every":2,"until":"2027-01-04"}]}"""
        val data = Json { ignoreUnknownKeys = true }.decodeFromString(AppData.serializer(), old)
        val c = data.calendar.single()
        assertEquals("", c.rule)
        assertTrue(c.exdates.isEmpty() && c.rdates.isEmpty())
        assertEquals(days("2026-12-07", "2026-12-21", "2027-01-04"), AgendaCalendar.entryDays(c, d("2026-12-01"), d("2027-12-31")))
        assertFalse(RuleForm.of(c).custom.isNotBlank())
        assertEquals(EndMode.ON, RuleForm.of(c).end)
    }
}
