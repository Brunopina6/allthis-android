package com.allthis.ios

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.allthis.core.designsystem.theme.AppThemes
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Cycle
import com.allthis.ios.data.CycleActions
import com.allthis.ios.data.CycleCalendar
import com.allthis.ios.data.CycleConfidence
import com.allthis.ios.data.CycleDays
import com.allthis.ios.data.CycleDiary
import com.allthis.ios.data.CycleExportOptions
import com.allthis.ios.data.CycleInsights
import com.allthis.ios.data.CyclePhase
import com.allthis.ios.data.CyclePregnancy
import com.allthis.ios.data.CycleReport
import com.allthis.ios.data.CycleRing
import com.allthis.ios.data.CycleStats
import com.allthis.ios.data.DailySummary
import com.allthis.ios.data.Format
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.PeriodButton
import com.allthis.ios.data.Rec
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.RepeatRule
import com.allthis.ios.data.RingArc
import com.allthis.ios.data.RingKind
import com.allthis.ios.ui.CycleColors
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Ciclo menstrual, pantalla nueva (11-dic): lógica pura. Predicción con la duración típica, fases, confianza, irregularidad, valores
 * absurdos, botón «Ha empezado / Ha terminado», anillo, historial, registro del día, embarazo, avisos, resumen para la consulta,
 * compatibilidad con los registros antiguos y contraste de los colores en los 7 temas.
 */
class CicloNuevoTest {
    /** 7-dic-2026 es lunes. */
    private val lunes = LocalDate(2026, 12, 7)
    private fun d(s: String) = LocalDate.parse(s)
    private fun at(h: Int, m: Int = 0, day: LocalDate = lunes) = LocalDateTime(day, LocalTime(h, m))
    private fun regla(date: String, n: Int? = 4) = Rec(date, "period", "", date = date, number = n?.toDouble())
    private fun dia(date: String, flow: String = "Sin sangrado", extra: Map<String, String> = emptyMap(), note: String = "") =
        Rec("d$date", "cycleday", "", date = date, status = flow, extra = extra, note = note)
    private fun starts(vararg s: String) = s.map { regla(it) }

    /** Cuatro reglas de 4 días cada 28 días: próxima el 22-dic, fértil del 3 al 9, ovulación el 8. */
    private val reglas = starts("2026-09-01", "2026-09-29", "2026-10-27", "2026-11-24")

    // ---------------- Predicción ----------------

    @Test fun duracionTipicaSoloSinHistorial() {
        val una = listOf(regla("2026-12-01", null))
        val f = Cycle.forecast(una, lunes, typicalCycle = 32, typicalPeriod = 6)!!
        assertEquals(32, f.cycleLength)
        assertEquals(6, f.periodLength)
        assertFalse(f.fromHistory)
        assertEquals(d("2027-01-02"), f.nextStart)
        // Valores absurdos: se ignoran.
        val raro = Cycle.forecast(una, lunes, typicalCycle = 70, typicalPeriod = 0)!!
        assertEquals(28 to 5, raro.cycleLength to raro.periodLength)
        assertEquals(Cycle.forecast(una, lunes), raro)
        // Con 2 ciclos o más manda el historial.
        val h = Cycle.forecast(reglas, lunes, 32, 6)!!
        assertEquals(28 to 4, h.cycleLength to h.periodLength)
        assertEquals(Cycle.forecast(reglas, lunes), h)
    }

    @Test fun fasesDelCiclo() {
        fun phase(today: String) = CycleInsights.of(reglas, d(today))!!.phase
        assertEquals(CyclePhase.Follicular, phase("2026-12-02"))
        assertEquals(CyclePhase.Fertile, phase("2026-12-03"))
        assertEquals(CyclePhase.Ovulation, phase("2026-12-08"))
        assertEquals(CyclePhase.Fertile, phase("2026-12-09"))
        assertEquals(CyclePhase.Luteal, phase("2026-12-10"))
        // Regla en curso (inicio con su duración que sigue hoy).
        val enRegla = CycleInsights.of(reglas, d("2026-11-25"))!!
        assertEquals(CyclePhase.Period, enRegla.phase)
        assertEquals(2, enRegla.periodDay)
        // Un inicio sin duración: la regla lleva 2 días.
        val abierta = CycleInsights.of(listOf(regla("2026-12-06", null)), lunes)!!
        assertEquals(CyclePhase.Period, abierta.phase)
        assertEquals(2, abierta.periodDay)
        assertEquals("El periodo lleva 2 días", CycleInsights.status(abierta))
        // Retraso.
        val tarde = CycleInsights.of(reglas, d("2027-01-05"))!!
        assertEquals(CyclePhase.Late, tarde.phase)
        assertEquals(0, tarde.daysToPeriod)
        assertEquals(14, tarde.forecast.lateDays)
        assertEquals("Retraso de 14 días", CycleInsights.status(tarde))
        val hoy = CycleInsights.of(reglas, lunes)!!
        assertEquals(15, hoy.daysToPeriod)
        assertEquals(d("2026-12-08"), hoy.ovulation)
        assertEquals("Faltan 15 días para el periodo", CycleInsights.status(hoy))
    }

    @Test fun confianzaEIrregularidad() {
        assertEquals(CycleConfidence.Baja, CycleInsights.confidence(emptyList(), 0))
        assertEquals(CycleConfidence.Baja, CycleInsights.confidence(listOf(28), 0))
        assertEquals(CycleConfidence.Media, CycleInsights.confidence(listOf(28, 29, 28), 1))
        assertEquals(CycleConfidence.Alta, CycleInsights.confidence(listOf(28, 29, 27, 28, 30, 28), 3))
        assertEquals(CycleConfidence.Media, CycleInsights.confidence(listOf(26, 31, 27, 28), 5))
        // 24, 35 y 27 días: varían 11 días → irregulares y confianza baja; margen de ±5 días como mucho.
        val irr = CycleInsights.of(starts("2026-08-01", "2026-08-25", "2026-09-29", "2026-10-26"), d("2026-11-05"))!!
        assertEquals(listOf(24, 35, 27), irr.gaps)
        assertEquals(11, irr.spread)
        assertTrue(irr.irregular)
        assertEquals(CycleConfidence.Baja, irr.confidence)
        assertEquals(d("2026-11-24"), irr.forecast.nextStart)
        assertEquals(d("2026-11-19") to d("2026-11-29"), irr.rangeStart to irr.rangeEnd)
        assertTrue(CycleInsights.irregularText(irr)!!.contains("de 24 a 35"))
        // 27, 29, 28 y 30: confianza alta y margen de ±1 día.
        val reg = CycleInsights.of(starts("2026-07-01", "2026-07-28", "2026-08-26", "2026-09-23", "2026-10-23"), d("2026-11-01"))!!
        assertEquals(CycleConfidence.Alta, reg.confidence)
        assertEquals(29, reg.forecast.cycleLength)
        assertEquals(d("2026-11-21"), reg.forecast.nextStart)
        assertEquals(d("2026-11-20") to d("2026-11-22"), reg.rangeStart to reg.rangeEnd)
        assertNull(CycleInsights.irregularText(reg))
        // Sin variación, sin margen.
        val fijo = CycleInsights.of(reglas, lunes)!!
        assertEquals(fijo.forecast.nextStart to fijo.forecast.nextStart, fijo.rangeStart to fijo.rangeEnd)
        assertEquals(CycleConfidence.Media, fijo.confidence)
    }

    @Test fun huecosAbsurdosNoCuentan() {
        val l = starts("2026-06-01", "2026-06-11", "2026-09-09", "2026-10-07", "2026-11-04")
        val today = d("2026-11-20")
        assertEquals(listOf(28, 28), CycleInsights.gaps(l, today))
        val f = Cycle.forecast(l, today)!!
        assertTrue(f.fromHistory)
        assertEquals(28, f.cycleLength)
        val rows = CycleStats.rows(l, today)
        assertEquals(listOf(null, 28, 28, 90, 10), rows.map { it.length })
        assertEquals(listOf(false, true, true, false, false), rows.map { it.counts })
        val t = CycleStats.totals(rows)
        assertEquals(2, t.cycles)
        assertEquals(28, t.avgCycle)
        assertEquals(28 to 28, t.shortest to t.longest)
        assertTrue(CycleStats.rowText(rows[3], today).contains("no cuenta en la media"))
        assertTrue(CycleStats.rowText(rows[0], today).contains("en curso · día 17"))
    }

    // ---------------- Botón «Ha empezado / Ha terminado» ----------------

    @Test fun empezarYTerminarSinDuplicar() {
        val l = listOf(regla("2026-12-01", null))
        assertNull(CycleActions.start(l, d("2026-12-01")))
        val nuevo = CycleActions.start(l, d("2026-12-02"))!!
        assertEquals(Rec("", "period", "", date = "2026-12-02"), nuevo)
        // Inicio sin duración hace 2 días: «Ha terminado · día 3» y se pone la duración.
        assertEquals(PeriodButton.Finish(3), CycleActions.state(l, d("2026-12-03")))
        assertEquals(3.0, CycleActions.finish(l, d("2026-12-03"))!!.number)
        assertEquals("2026-12-01", CycleActions.finish(l, d("2026-12-03"))!!.id)
        // Revisión del 11-dic: sin sangrado anotado, solo sigue en curso lo que suele durar (5 días, la media o lo que se dijo).
        assertEquals(PeriodButton.Finish(5), CycleActions.state(l, d("2026-12-05")))
        assertEquals(PeriodButton.Start, CycleActions.state(l, lunes))
        assertNull(CycleActions.finish(l, lunes))
        assertEquals(PeriodButton.Finish(7), CycleActions.state(l, lunes, typicalPeriod = 7))
        // Con sangrado anotado hasta hoy (o ayer), sigue en curso aunque pase de lo habitual.
        assertEquals(PeriodButton.Finish(7), CycleActions.state(l + dia("2026-12-06", "Ligero"), lunes))
        assertEquals(7.0, CycleActions.finish(l + dia("2026-12-06", "Ligero"), lunes)!!.number)
        // Como mucho 10 días (el décimo día aún está en curso), aunque siga el sangrado.
        val diez = listOf(regla("2026-11-28", null)) + (0..9).map { dia(d("2026-11-28").plus(it, DateTimeUnit.DAY).toString(), "Ligero") }
        assertEquals(10.0, CycleActions.finish(diez, lunes)!!.number)
        // Más de 10 días: ya no está en curso.
        val vieja = listOf(regla("2026-11-20", null))
        assertEquals(PeriodButton.Start, CycleActions.state(vieja, lunes))
        assertNull(CycleActions.finish(vieja, lunes))
        // Regla anotada solo en «Días»: se crea un inicio con su primer día y su duración.
        val dias = listOf(dia("2026-12-05", "Medio"), dia("2026-12-06", "Abundante"), dia("2026-12-07", "Ligero"))
        assertEquals(PeriodButton.Finish(3), CycleActions.state(dias, lunes))
        assertEquals(Rec("", "period", "", date = "2026-12-05", number = 3.0), CycleActions.finish(dias, lunes))
        // Con la duración apuntada: en curso mientras dura; acabada ayer, ya no.
        val seis = listOf(regla("2026-12-01", 6))
        assertEquals(PeriodButton.Finish(5), CycleActions.state(seis, d("2026-12-05")))
        assertEquals(PeriodButton.Start, CycleActions.state(seis, lunes))
        // Pero si hoy hay sangrado anotado, la regla se alarga y sigue.
        assertEquals(PeriodButton.Finish(7), CycleActions.state(seis + dia("2026-12-07", "Ligero"), lunes))
        // Terminada hoy con «Ha terminado» (aunque hoy haya sangrado anotado): ya no está en curso.
        val hecha = dias.map { it } + CycleActions.finish(dias, lunes)!!
        assertEquals(PeriodButton.Start, CycleActions.state(hecha, lunes))
        // Terminar antes de tiempo acorta la duración apuntada (sin crear otro registro).
        assertEquals(3.0, CycleActions.finish(seis, d("2026-12-03"))!!.number)
        assertEquals("2026-12-01", CycleActions.finish(seis, d("2026-12-03"))!!.id)
    }

    // ---------------- Anillo ----------------

    @Test fun anilloDelCiclo() {
        val i = CycleInsights.of(reglas, lunes)!!
        assertEquals(28, CycleRing.length(i))
        val arcs = CycleRing.arcs(i, reglas)
        assertEquals(RingArc(1, 4, RingKind.Period), arcs.first())
        // Ovulación el 8-dic = día 15 (14 días antes de la próxima regla, que sería el día 29).
        assertEquals(listOf(RingArc(15, 15, RingKind.Ovulation)), arcs.filter { it.kind == RingKind.Ovulation })
        assertEquals(listOf(RingArc(10, 14, RingKind.Fertile), RingArc(16, 16, RingKind.Fertile)), arcs.filter { it.kind == RingKind.Fertile })
        assertEquals(-90f + 360f * 0.5f / 28, CycleRing.angle(1, 28), 0.001f)
        assertEquals(-90f + 360f * 14.5f / 28, CycleRing.angle(15, 28), 0.001f)
        val txt = CycleRing.describe(i)
        assertEquals("Día 14 de 28. Ventana fértil (estimada). Faltan 15 días para el periodo.", txt)
        // Con retraso: tramo de retraso del día 29 a hoy y sin ventana fértil.
        val tarde = CycleInsights.of(reglas, d("2027-01-05"))!!
        assertEquals(43, CycleRing.length(tarde))
        val ta = CycleRing.arcs(tarde, reglas)
        assertEquals(RingArc(29, 43, RingKind.Late), ta.single { it.kind == RingKind.Late })
        assertTrue(ta.none { it.kind == RingKind.Fertile || it.kind == RingKind.Ovulation })
        // Regla en curso más larga que la media: el tramo llega hasta hoy.
        val enCurso = listOf(regla("2026-11-30", null), dia("2026-12-06", "Ligero"), dia("2026-12-07", "Ligero")) + reglas
        val ic = CycleInsights.of(enCurso, lunes)!!
        assertEquals(8, ic.periodDay)
        assertEquals(RingArc(1, 8, RingKind.Period), CycleRing.arcs(ic, enCurso).first())
        assertEquals(listOf(RingArc(1, 91, RingKind.Fertile), RingArc(92, 189, RingKind.Ovulation), RingArc(190, 280, RingKind.Period)), CycleRing.pregnancyArcs())
    }

    @Test fun describirNoCuentaSintomas() {
        val l = reglas + dia("2026-12-07", "Medio", mapOf(CycleDays.SYMPTOMS to "Náuseas", CycleDays.SEX to "Sí"), note = "algo privado")
        val txt = CycleRing.describe(CycleInsights.of(l, lunes)!!)
        listOf("Náuseas", "privado", "relaciones").forEach { assertFalse(txt.contains(it, ignoreCase = true), it) }
        assertTrue(txt.startsWith("Día "))
    }

    // ---------------- Historial ----------------

    @Test fun historialYEstadisticas() {
        val rows = CycleStats.rows(reglas, lunes)
        assertEquals(listOf("2026-11-24", "2026-10-27", "2026-09-29", "2026-09-01"), rows.map { it.start.toString() })
        assertEquals(listOf(null, 28, 28, 28), rows.map { it.length })
        assertEquals(listOf(4, 4, 4, 4), rows.map { it.periodDays })
        val t = CycleStats.totals(rows)
        val f = Cycle.forecast(reglas, lunes)!!
        assertEquals(f.cycleLength, t.avgCycle)
        assertEquals(f.periodLength, t.avgPeriod)
        assertFalse(t.irregular)
        // La regla en curso no cuenta en la regla media.
        val enCurso = CycleStats.rows(reglas, d("2026-11-25"))
        assertNull(enCurso.first().periodDays)
        // Más corto, más largo y barras en orden de fecha.
        val varios = starts("2026-07-01", "2026-07-28", "2026-08-26", "2026-09-23", "2026-10-23")
        val vt = CycleStats.totals(CycleStats.rows(varios, d("2026-11-01")))
        assertEquals(27 to 30, vt.shortest to vt.longest)
        assertEquals(Cycle.forecast(varios, d("2026-11-01"))!!.cycleLength, vt.avgCycle)
        assertEquals(3, vt.spread)
        assertEquals(listOf("jul" to 27, "jul" to 29, "ago" to 28, "sep" to 30), CycleStats.bars(CycleStats.rows(varios, d("2026-11-01"))))
        assertEquals(listOf("jul" to 29, "ago" to 28, "sep" to 30), CycleStats.bars(CycleStats.rows(varios, d("2026-11-01")), max = 3))
        // Síntomas más frecuentes.
        val sint = listOf(
            dia("2026-12-01", extra = mapOf(CycleDays.SYMPTOMS to "Cólicos, Acné")), dia("2026-12-02", extra = mapOf(CycleDays.SYMPTOMS to "Cólicos")),
            dia("2026-12-03", extra = mapOf(CycleDays.SYMPTOMS to "Acné, Náuseas")), dia("2026-12-04", extra = mapOf(CycleDays.SYMPTOMS to "Cólicos")),
            dia("2026-08-01", extra = mapOf(CycleDays.SYMPTOMS to "Mareo")),
        )
        assertEquals(listOf("Cólicos" to 3, "Acné" to 2, "Náuseas" to 1), CycleStats.topSymptoms(sint, lunes))
        assertEquals(listOf("Cólicos" to 3), CycleStats.topSymptoms(sint, lunes, n = 1))
    }

    // ---------------- Registro del día ----------------

    @Test fun registroDelDia() {
        assertEquals(36.5, CycleDiary.parseTemp("36,5"))
        assertEquals(36.45, CycleDiary.parseTemp("36.45"))
        assertEquals(36.45, CycleDiary.parseTemp(" 36,45 °C"))
        listOf("99", "", "abc", "33.9", "42.1").forEach { assertNull(CycleDiary.parseTemp(it), it) }
        // Vacío y sin registro: nada que guardar.
        assertNull(CycleDiary.apply(null, "2026-12-07", CycleDiary.Entry()))
        assertTrue(CycleDiary.isEmpty(CycleDiary.Entry()))
        // Conserva id, creación, historial y las claves que no son de aquí (p. ej. de Android).
        val viejo = Rec("x", "cycleday", "", date = "2026-12-07", status = "Ligero", createdAt = 5, history = listOf("h"),
            extra = mapOf("android" to "1", CycleDays.MOOD to "Bien"))
        val e = CycleDiary.entryOf(viejo).copy(flow = "Medio", symptoms = listOf("Cólicos"), temp = "36,45", mucus = "Cremoso", pill = true, sex = true, protection = "Con protección")
        assertEquals("Bien", e.mood)
        val r = CycleDiary.apply(viejo, "2026-12-07", e)!!
        assertEquals("x" to 5L, r.id to r.createdAt)
        assertEquals(listOf("h"), r.history)
        assertEquals("Medio", r.status)
        assertEquals(mapOf("android" to "1", CycleDays.MOOD to "Bien", CycleDays.SYMPTOMS to "Cólicos", CycleDays.SEX to "Sí", CycleDays.PROTECTION to "Con protección",
            CycleDiary.tempKey to "36.45", CycleDiary.mucusKey to "Cremoso", CycleDiary.pillKey to "Sí"), r.extra)
        assertEquals("36,45 °C", CycleDiary.tempText(r))
        assertTrue(CycleDiary.pill(r))
        // Vuelve igual al leerlo.
        assertEquals(e, CycleDiary.entryOf(r))
        // Vaciarlo no lo borra: se guarda vacío con lo que no es de aquí.
        val vacio = CycleDiary.apply(r, "2026-12-07", CycleDiary.Entry())!!
        assertEquals("x", vacio.id)
        assertEquals(CycleDays.flows.first(), vacio.status)
        assertEquals(mapOf("android" to "1"), vacio.extra)
        // Los datos importados que no están en las listas se conservan.
        val raro = Rec("y", "cycleday", "", date = "2026-12-01", status = "Muy abundante", extra = mapOf(CycleDays.MOOD to "Eufórica", CycleDays.SYMPTOMS to "Migraña"))
        val re = CycleDiary.apply(raro, "2026-12-01", CycleDiary.entryOf(raro))!!
        assertEquals("Muy abundante", re.status)
        assertEquals("Eufórica", re.extra[CycleDays.MOOD])
        assertEquals("Migraña", re.extra[CycleDays.SYMPTOMS])
        assertEquals("36,5 °C", CycleDiary.tempLabel(36.5))
        assertEquals("37 °C", CycleDiary.tempLabel(37.0))
        assertEquals("Medio · cólicos · bien · 36,45 °C · pastilla tomada", CycleDiary.summary(r))
    }

    @Test fun listasCompatiblesConLoAntiguo() {
        assertEquals(listOf("Dolor abdominal", "Dolor de cabeza", "Hinchazón", "Pecho sensible", "Acné", "Dolor de espalda", "Náuseas", "Cansancio", "Antojos"), CycleDays.symptoms.take(9))
        assertEquals(listOf("Sin anotar", "Bien", "Tranquila", "Sensible", "Irritable", "Triste", "Ansiosa"), CycleDays.moods.take(7))
        assertEquals(listOf("Sin sangrado", "Manchado", "Ligero", "Medio", "Abundante"), CycleDays.flows)
        (CycleDays.symptoms + CycleDays.moods + CycleDiary.mucusOptions).forEach { assertFalse(it.contains(','), it) }
        // La lista anterior también enseña lo nuevo, al final (sin mover lo de antes).
        val keys = com.allthis.ios.data.RecordSpecs.cycleDays.fields.map { it.key }
        assertEquals(listOf(CycleDiary.mucusKey, CycleDiary.tempKey), keys.takeLast(2))
        // Un registro antiguo de Android (inicio con duración) sigue dando la misma previsión.
        val android = listOf(Rec("a-cycle_days-1", "period", "Regla", date = "2026-11-24", number = 4.0)) + reglas.dropLast(1)
        assertEquals(Cycle.forecast(reglas, lunes)!!.nextStart, Cycle.forecast(android, lunes)!!.nextStart)
    }

    // ---------------- Calendario ----------------

    @Test fun calendarioConOvulacion() {
        val dic = CycleCalendar.month(reglas, 2026, 12, lunes).filterNotNull()
        assertTrue(dic.single { it.date.day == 8 }.ovulation)
        assertTrue(dic.single { it.date.day == 8 }.fertile)
        assertEquals(listOf(8), dic.filter { it.ovulation }.map { it.date.day })
        assertTrue(CycleCalendar.describe(dic.single { it.date.day == 8 }).contains("ovulación estimada"))
        // Enero: la ovulación del ciclo siguiente (19-ene − 14 = 5-ene).
        assertEquals(listOf(5), CycleCalendar.month(reglas, 2027, 1, lunes).filterNotNull().filter { it.ovulation }.map { it.date.day })
        // Nunca en un día de regla.
        val conSangrado = reglas + dia("2026-12-08", "Medio")
        val c = CycleCalendar.month(conSangrado, 2026, 12, lunes).filterNotNull().single { it.date.day == 8 }
        assertTrue(c.period)
        assertFalse(c.ovulation)
        // Con retraso: ni fértil ni ovulación.
        val tarde = CycleCalendar.month(reglas, 2027, 1, d("2027-01-05")).filterNotNull()
        assertTrue(tarde.none { it.ovulation || it.fertile })
        // La duración típica también se usa en el calendario (sin historial).
        val una = listOf(regla("2026-12-01", null))
        // Con 32 días la regla prevista va del 2 al 6 de enero; con 28, del 29-dic al 2-ene.
        val conTipico = CycleCalendar.month(una, 2027, 1, lunes, typicalCycle = 32).filterNotNull()
        assertTrue(conTipico.single { it.date.day == 6 }.predicted)
        assertFalse(CycleCalendar.month(una, 2027, 1, lunes).filterNotNull().single { it.date.day == 6 }.predicted)
    }

    @Test fun finDeMesYBisiesto() {
        // Reglas que cruzan fin de año y un febrero bisiesto (2028).
        val l = starts("2027-12-20", "2028-01-17", "2028-02-14")
        val f = Cycle.forecast(l, d("2028-02-20"))!!
        assertEquals(28, f.cycleLength)
        assertEquals(d("2028-03-13"), f.nextStart)
        assertEquals(d("2028-02-28"), f.nextStart.plus(-14, DateTimeUnit.DAY))
        val feb = CycleCalendar.month(l, 2028, 2, d("2028-02-20")).filterNotNull()
        assertEquals(29, feb.size)
        assertTrue(feb.single { it.date.day == 28 }.ovulation)
        // Diciembre → enero: el día del ciclo sigue contando.
        assertEquals(15, CycleInsights.of(l.take(1), d("2028-01-03"))!!.forecast.cycleDay)
    }

    // ---------------- Embarazo ----------------

    @Test fun modoEmbarazo() {
        assertEquals(d("2026-10-08"), CyclePregnancy.due(d("2026-01-01")))
        val p = CyclePregnancy.of("2026-01-01", d("2026-03-15"))!!
        assertEquals(10 to 3, p.week to p.day)
        assertEquals(1, p.trimester)
        assertEquals(207, p.daysLeft)
        assertEquals(2, CyclePregnancy.of("2026-01-01", d("2026-05-01"))!!.trimester)
        assertEquals(3, CyclePregnancy.of("2026-01-01", d("2026-08-01"))!!.trimester)
        assertNull(CyclePregnancy.of("2026-04-01", d("2026-03-15")))
        assertNull(CyclePregnancy.of("2025-01-01", d("2026-03-15")))
        assertNull(CyclePregnancy.of("", d("2026-03-15")))
        assertNull(CyclePregnancy.of("no", d("2026-03-15")))
        // Año bisiesto: 280 días exactos.
        assertEquals(d("2028-09-06"), CyclePregnancy.due(d("2027-12-01")))
    }

    // ---------------- Avisos ----------------

    private fun cycleIds(d: AppData, now: LocalDateTime) = ReminderPlan.plan(d, now).filter { it.id.startsWith("allthis.cycle") }

    @Test fun avisosDelCiclo() {
        val base = AppData(remindersOn = true, records = reglas)
        assertTrue(cycleIds(base, at(7)).isEmpty())
        val all = base.copy(cycleRemind2 = true, cycleReminder = true, cycleRemindDay = true, cycleRemindFertile = true)
        val l = cycleIds(all, at(7)).associateBy { it.id }
        assertEquals(setOf("allthis.cycle.d2.2026-12-22", "allthis.cycle.2026-12-22", "allthis.cycle.day.2026-12-22", "allthis.cycle.fertile.2026-12-31"), l.keys)
        assertEquals(at(9, day = d("2026-12-20")), l.getValue("allthis.cycle.d2.2026-12-22").at)
        assertEquals(at(9, day = d("2026-12-21")), l.getValue("allthis.cycle.2026-12-22").at)
        assertEquals(at(9, day = d("2026-12-22")), l.getValue("allthis.cycle.day.2026-12-22").at)
        assertEquals(at(9, day = d("2026-12-31")), l.getValue("allthis.cycle.fertile.2026-12-31").at)
        assertTrue(l.values.all { it.body == "Recordatorio de AllThis" && it.title == "AllThis" })
        // Con «Decir de qué es».
        val say = cycleIds(all.copy(cycleReminderSay = true), at(7)).associate { it.id to it.body }
        assertEquals("Tu periodo podría empezar en 2 días", say["allthis.cycle.d2.2026-12-22"])
        assertEquals("Tu periodo podría empezar mañana", say["allthis.cycle.2026-12-22"])
        assertEquals("Hoy podría empezar tu periodo", say["allthis.cycle.day.2026-12-22"])
        assertEquals("Empieza tu ventana fértil estimada", say["allthis.cycle.fertile.2026-12-31"])
        // Con la sección protegida, el texto neutro (ni siquiera el nombre de la sección; revisión del 11-dic).
        val locked = cycleIds(all.copy(cycleReminderSay = true, lockedNodes = listOf("health.cycle")), at(7))
        assertTrue(locked.isNotEmpty() && locked.all { it.body == "Recordatorio de AllThis" })
        // Con retraso o en modo embarazo, nada de la regla.
        assertTrue(cycleIds(all, at(7, day = d("2027-01-05"))).isEmpty())
        assertTrue(cycleIds(all.copy(cyclePregnancyLmp = "2026-11-24"), at(7)).isEmpty())
        // Lo que ya pasó no se programa (el 21 a las 10:00 solo quedan el del día y la ventana fértil).
        assertEquals(setOf("allthis.cycle.day.2026-12-22", "allthis.cycle.fertile.2026-12-31"), cycleIds(all, at(10, day = d("2026-12-21"))).map { it.id }.toSet())
        // Antes de la ventana fértil de este ciclo, avisa de esta.
        assertEquals("allthis.cycle.fertile.2026-12-03", cycleIds(base.copy(cycleRemindFertile = true), at(7, day = d("2026-12-01"))).single().id)
        // Con la duración típica (sin historial) también.
        val una = AppData(remindersOn = true, records = listOf(regla("2026-12-01", null)), cycleReminder = true, cycleTypical = 32)
        assertEquals("allthis.cycle.2027-01-02", cycleIds(una, at(7)).single().id)
    }

    @Test fun avisoDeLaPastilla() {
        val d0 = AppData(remindersOn = true, cyclePill = true, cyclePillTime = "08:30")
        val r = cycleIds(d0, at(7)).single()
        assertEquals("allthis.cycle.pill.cada.0830", r.id)
        assertEquals(RepeatRule(8, 30), r.repeat)
        assertEquals(at(8, 30), r.at)
        assertEquals("Recordatorio de AllThis", r.body)
        assertEquals("Hora de la pastilla", cycleIds(d0.copy(cycleReminderSay = true), at(7)).single().body)
        // Hoy ya tomada: avisos sueltos desde mañana.
        val tomada = d0.copy(records = listOf(dia("2026-12-07", extra = mapOf(CycleDiary.pillKey to "Sí"))))
        val sueltos = cycleIds(tomada, at(7))
        assertEquals(listOf("allthis.cycle.pill.2026-12-08", "allthis.cycle.pill.2026-12-09"), sueltos.map { it.id })
        assertTrue(sueltos.all { it.repeat == null })
        assertEquals(at(8, 30, d("2026-12-08")), sueltos.first().at)
        // Sigue en el modo embarazo; todo apagado, nada.
        assertEquals(1, cycleIds(d0.copy(cyclePregnancyLmp = "2026-11-01"), at(7)).size)
        assertTrue(cycleIds(d0.copy(cyclePill = false), at(7)).isEmpty())
        // Hora no válida: las 21:00.
        assertEquals(RepeatRule(21, 0), cycleIds(d0.copy(cyclePillTime = "99:99"), at(7)).single().repeat)
        // Avisos apagados en Ajustes: ninguno.
        assertTrue(cycleIds(d0.copy(remindersOn = false), at(7)).isEmpty())
    }

    // ---------------- Resumen para la consulta ----------------

    @Test fun resumenParaLaConsulta() {
        val l = reglas + dia("2026-11-25", "Ligero", mapOf(CycleDays.SYMPTOMS to "Cólicos", CycleDays.SEX to "Sí", CycleDays.PROTECTION to "Con protección",
            CycleDiary.tempKey to "36.5", CycleDiary.pillKey to "Sí"), note = "nota privada")
        val txt = CycleReport.text(CycleReport.doc(l, lunes, CycleExportOptions()))
        assertFalse(txt.contains("relaciones", ignoreCase = true))
        assertFalse(txt.contains("nota privada"))
        assertTrue(txt.contains("cólicos"))
        assertTrue(txt.contains("36,5 °C"))
        assertTrue(txt.contains("pastilla"))
        assertTrue(txt.contains("no es un diagnóstico"))
        assertTrue(txt.contains("Ciclo medio: 28 días"))
        assertTrue(txt.contains("Próxima regla estimada: ${Format.date("2026-12-22")}"))
        val todo = CycleReport.text(CycleReport.doc(l, lunes, CycleExportOptions(intimacy = true, notes = true)))
        assertTrue(todo.contains("relaciones (con protección)"))
        assertTrue(todo.contains("nota privada"))
        // Por meses: con 1 mes no salen los ciclos de septiembre; con «Todo», sí.
        assertFalse(CycleReport.text(CycleReport.doc(l, lunes, CycleExportOptions(months = 1))).contains(Format.date("2026-09-01")))
        assertTrue(CycleReport.text(CycleReport.doc(l, lunes, CycleExportOptions(months = 0))).contains(Format.date("2026-09-01")))
        assertEquals("ciclo-2026-12-07.pdf", CycleReport.fileName(lunes, "pdf"))
        val doc = CycleReport.doc(l, lunes, CycleExportOptions())
        assertTrue(doc.lines.all { txt.contains(it.text) })
        assertEquals("Resumen del ciclo menstrual", doc.lines.first().text)
    }

    // ---------------- Privacidad ----------------

    @Test fun privacidadConLasClavesNuevas() {
        assertTrue("period" in DailySummary.sensitive && "cycleday" in DailySummary.sensitive)
        val d = AppData(records = listOf(dia("2026-12-01", "Medio", mapOf(CycleDiary.tempKey to "36.5", CycleDiary.pillKey to "Sí")), Rec("p", "plant", "Potus")))
        assertEquals(listOf("p"), NodeLock.mask(d, setOf("health.cycle")).records.map { it.id })
        assertTrue(com.allthis.ios.data.DataSearch.search(d, "36.5").isEmpty())
    }

    // ---------------- Colores ----------------

    private fun contrast(a: Color, b: Color): Double {
        val x = a.luminance().toDouble()
        val y = b.luminance().toDouble()
        return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }

    @Test fun contrasteEnLosSieteTemas() {
        assertEquals(7, AppThemes.all.size)
        AppThemes.all.forEach { t ->
            val p = CycleColors.of(t.isDark)
            val s = t.surface
            assertTrue(contrast(p.period, s) >= 3.0, "${t.key} regla ${contrast(p.period, s)}")
            assertTrue(contrast(p.fertile, s) >= 3.0, "${t.key} fértil ${contrast(p.fertile, s)}")
            assertTrue(contrast(p.ovulation, s) >= 3.0, "${t.key} ovulación ${contrast(p.ovulation, s)}")
            assertTrue(contrast(p.onPeriod, p.period) >= 4.5, "${t.key} texto sobre la regla")
            assertTrue(contrast(p.predictedText, p.predictedFill.compositeOver(s)) >= 4.5, "${t.key} prevista ${contrast(p.predictedText, p.predictedFill.compositeOver(s))}")
            assertTrue(contrast(p.fertileText, p.fertileFill.compositeOver(s)) >= 4.5, "${t.key} fértil texto")
        }
        assertNotNull(CycleColors.of(true))
    }

    // ---------------- Revisión del 11-dic ----------------

    @Test fun inicioSinDuracionUneLosDiasDespues() {
        // «Ha empezado» el 1 y «Ligero» solo el 4 y el 5: una sola regla del 1 al 5, no dos.
        val l = listOf(regla("2026-12-01", null), dia("2026-12-04", "Ligero"), dia("2026-12-05", "Ligero"))
        assertEquals(listOf(Cycle.Span(d("2026-12-01"), d("2026-12-05"), true)), Cycle.spans(l))
        val i = CycleInsights.of(l, d("2026-12-05"))!!
        assertEquals(d("2026-12-01"), i.forecast.lastStart)
        assertEquals(5, i.forecast.cycleDay)
        assertEquals(5, i.periodDay)
        // Sin inicio apuntado, los días sueltos siguen la regla de siempre (un hueco de 3 días corta).
        assertEquals(2, Cycle.spans(listOf(dia("2026-12-01", "Ligero"), dia("2026-12-05", "Ligero"))).size)
        // Un inicio con duración no se alarga.
        assertEquals(2, Cycle.spans(listOf(regla("2026-12-01", 2), dia("2026-12-06", "Ligero"))).size)
    }

    @Test fun asistenteGuardaLaDuracionSiYaTermino() {
        assertEquals(5.0, CycleActions.start(emptyList(), d("2026-11-30"), 5)!!.number)
        assertNull(CycleActions.start(emptyList(), d("2026-11-30"), 0)!!.number)
        assertNull(CycleActions.start(emptyList(), d("2026-11-30"))!!.number)
        // Con la duración puesta ya no está «en curso» ni cambia la regla media con un dato falso.
        val l = listOf(CycleActions.start(emptyList(), d("2026-11-30"), 5)!!)
        assertEquals(PeriodButton.Start, CycleActions.state(l, lunes))
        assertEquals(CyclePhase.Follicular, CycleInsights.of(l, lunes)!!.phase)
    }

    @Test fun pastillaRepetidaSiYaPasoLaHoraYAvisoDeSeguridad() {
        val tomada = AppData(remindersOn = true, cyclePill = true, cyclePillTime = "08:30",
            records = listOf(dia("2026-12-07", extra = mapOf(CycleDiary.pillKey to "Sí"))))
        // Ya tomada y su hora ya pasó: el repetido (no sonará hoy otra vez).
        val r = cycleIds(tomada, at(9)).single()
        assertEquals(RepeatRule(8, 30), r.repeat)
        assertEquals(at(8, 30, d("2026-12-08")), r.at)
        // Antes de su hora: sueltos y el último va al aviso de seguridad.
        val dries = mutableListOf<LocalDateTime>()
        val sueltos = com.allthis.ios.data.CycleReminders.plan(tomada, at(7), { _, t -> t }) { dries += it }
        assertEquals(2, sueltos.size)
        assertEquals(listOf(at(8, 30, d("2026-12-09"))), dries)
        // Con el repetido no hace falta.
        dries.clear()
        com.allthis.ios.data.CycleReminders.plan(tomada, at(9), { _, t -> t }) { dries += it }
        assertTrue(dries.isEmpty())
        // Con la sección protegida, ni «Hora de la pastilla».
        assertEquals("Recordatorio de AllThis", cycleIds(tomada.copy(cycleReminderSay = true, lockedNodes = listOf("health.cycle")), at(9)).single().body)
    }

    @Test fun embarazoConElMismoCriterioEnTodo() {
        val base = AppData(remindersOn = true, records = reglas, cycleReminder = true)
        // Fecha de hace más de 43 semanas: no cuenta en ningún sitio (la pantalla vuelve al ciclo y los avisos también).
        assertFalse(CyclePregnancy.active("2025-01-01", lunes))
        assertEquals(1, cycleIds(base.copy(cyclePregnancyLmp = "2025-01-01"), at(7)).size)
        assertTrue(cycleIds(base.copy(cyclePregnancyLmp = "2026-11-24"), at(7)).isEmpty())
        // El calendario sin previsión.
        val dic = CycleCalendar.month(reglas, 2026, 12, lunes, forecast = false).filterNotNull()
        assertTrue(dic.none { it.predicted || it.fertile || it.ovulation })
        assertTrue(dic.single { it.date.day == 1 }.let { !it.period })
        assertTrue(CycleCalendar.month(reglas, 2026, 11, lunes, forecast = false).filterNotNull().single { it.date.day == 24 }.period)
        // El resumen para la consulta tampoco pone la próxima regla.
        val txt = CycleReport.text(CycleReport.doc(reglas, lunes, CycleExportOptions(), pregnancyLmp = "2026-11-24"))
        assertFalse(txt.contains("Próxima regla"))
        assertTrue(CycleReport.text(CycleReport.doc(reglas, lunes, CycleExportOptions(), pregnancyLmp = "2025-01-01")).contains("Próxima regla"))
    }

    @Test fun temperaturaQueNoSeEntiendeSeConserva() {
        val r = dia("2026-12-07", "Ligero", mapOf(CycleDiary.tempKey to "36,5º"))
        val e = CycleDiary.entryOf(r)
        assertEquals("36,5º", e.temp)
        // Marcar la pastilla o cambiar el flujo de hoy no la borra.
        assertEquals("36,5º", CycleDiary.apply(r, "2026-12-07", e.copy(pill = true))!!.extra[CycleDiary.tempKey])
        assertEquals("36,5º", CycleDiary.apply(r, "2026-12-07", e.copy(flow = "Medio"))!!.extra[CycleDiary.tempKey])
        // Vaciarla a propósito sí la quita.
        assertNull(CycleDiary.apply(r, "2026-12-07", e.copy(temp = ""))!!.extra[CycleDiary.tempKey])
    }

    @Test fun resumenSoloConLosCiclosDelPeriodo() {
        // Un ciclo de 19 días en 2025 y luego ciclos de 28: con 6 meses, el más corto es de 28.
        val l = starts("2025-01-01", "2025-01-20") + reglas
        val seis = CycleReport.text(CycleReport.doc(l, lunes, CycleExportOptions(months = 6)))
        assertTrue(seis.contains("Ciclo más corto: 28 días"), seis)
        assertTrue(seis.contains("Ciclos completos que cuentan: 3"), seis)
        val todo = CycleReport.text(CycleReport.doc(l, lunes, CycleExportOptions(months = 0)))
        assertTrue(todo.contains("Ciclo más corto: 19 días"), todo)
    }

    @Test fun vistaAntiguaConLaDuracionTipica() {
        val una = listOf(regla("2026-12-01", null))
        val s = Cycle.summary(una, lunes, typicalCycle = 32)!!
        assertTrue(s.lines().first().contains(Format.date("2027-01-02")), s)
        assertTrue(s.contains("con la duración que nos dijiste"))
        assertTrue(Cycle.summary(una, lunes)!!.contains("28 días hasta tener 2 ciclos completos"))
        assertEquals(Cycle.forecast(una, lunes, 32, 0)!!.nextStart, CycleInsights.of(una, lunes, 32, 0)!!.forecast.nextStart)
    }

    @Test fun etiquetasCortasDeLaFase() {
        assertEquals(listOf("Regla", "Folicular", "Fértil", "Ovulación", "Lútea", "Retraso"), CyclePhase.entries.map { it.short })
        assertTrue(CyclePhase.entries.all { it.short.length <= 10 })
    }
}
