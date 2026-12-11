package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

// Ciclo menstrual, pantalla nueva (11-dic): fase de hoy, confianza de la predicción, botón «Ha empezado / Ha terminado» y la
// geometría del anillo. Lógica pura sobre los mismos registros de siempre («period» y «cycleday»): no cambia ni borra nada.
// Todo son ESTIMACIONES con los ciclos anteriores: nunca un método anticonceptivo ni consejo médico.

/** Fase del ciclo de hoy (estimada). [short]: la etiqueta corta de la píldora del anillo (11-dic; «estimada» ya lo dicen las tarjetas de debajo y VoiceOver). */
enum class CyclePhase(val label: String, val short: String = label) {
    Period("Regla"),
    Follicular("Fase folicular", "Folicular"),
    Fertile("Ventana fértil (estimada)", "Fértil"),
    Ovulation("Ovulación (estimada)", "Ovulación"),
    Luteal("Fase lútea", "Lútea"),
    Late("Retraso"),
}

/** Cuánto fiarse de la predicción: según cuántos ciclos propios hay y cuánto varían. */
enum class CycleConfidence(val label: String) { Baja("Baja"), Media("Media"), Alta("Alta") }

/** Lo que enseña la pantalla del ciclo hoy. */
data class CycleInsight(
    val forecast: CycleForecast,
    /** Ovulación estimada: 14 días antes de la próxima regla. */
    val ovulation: LocalDate,
    val phase: CyclePhase,
    /** Días hasta la próxima regla (0 si es hoy o hay retraso). */
    val daysToPeriod: Int,
    /** Día de la regla en curso (1 = hoy empezó); null si no hay ninguna en curso. */
    val periodDay: Int?,
    /** Huecos entre reglas usados en la media (como mucho 6, solo de 15 a 60 días). */
    val gaps: List<Int>,
    /** Diferencia entre el ciclo más largo y el más corto de [gaps] (0 con menos de 2). */
    val spread: Int,
    /** Varían más de una semana ([CycleInsights.irregularSpread]). */
    val irregular: Boolean,
    val confidence: CycleConfidence,
    /** Margen de la próxima regla: ± la mitad de [spread], como mucho 5 días. */
    val rangeStart: LocalDate,
    val rangeEnd: LocalDate,
)

object CycleInsights {
    /** Más de 7 días de diferencia entre ciclos: ciclos irregulares (las fechas son menos fiables). */
    internal const val irregularSpread = 7
    internal const val maxRange = 5

    /** Solo los registros del ciclo. */
    fun records(l: List<Rec>): List<Rec> = l.filter { it.kind == "period" || it.kind == "cycleday" }

    /** Los huecos que usa [Cycle.forecast] (la misma regla). */
    fun gaps(l: List<Rec>, today: LocalDate): List<Int> = Cycle.gaps(Cycle.spans(records(l)).filter { it.start <= today })

    fun of(l: List<Rec>, today: LocalDate, typicalCycle: Int = 0, typicalPeriod: Int = 0): CycleInsight? {
        val recs = records(l)
        val f = Cycle.forecast(recs, today, typicalCycle, typicalPeriod) ?: return null
        val g = gaps(recs, today)
        val spread = if (g.size >= 2) g.max() - g.min() else 0
        val irregular = spread > irregularSpread
        val periodDay = CycleActions.open(recs, today, typicalPeriod)?.let { it.start.daysUntil(today) + 1 }
        val ovulation = f.nextStart.plus(-Cycle.LUTEAL_DAYS, DateTimeUnit.DAY)
        val half = minOf(spread / 2, maxRange)
        return CycleInsight(
            forecast = f,
            ovulation = ovulation,
            phase = phase(f, periodDay, today),
            daysToPeriod = if (f.lateDays > 0) 0 else today.daysUntil(f.nextStart).coerceAtLeast(0),
            periodDay = periodDay,
            gaps = g,
            spread = spread,
            irregular = irregular,
            confidence = confidence(g, spread),
            rangeStart = f.nextStart.plus(-half, DateTimeUnit.DAY),
            rangeEnd = f.nextStart.plus(half, DateTimeUnit.DAY),
        )
    }

    /** Retraso, regla en curso, ovulación, ventana fértil, antes de ella (folicular) o después (lútea), en ese orden. */
    fun phase(f: CycleForecast, periodDay: Int?, today: LocalDate): CyclePhase {
        val ovulation = f.nextStart.plus(-Cycle.LUTEAL_DAYS, DateTimeUnit.DAY)
        return when {
            f.lateDays > 0 -> CyclePhase.Late
            periodDay != null -> CyclePhase.Period
            today == ovulation -> CyclePhase.Ovulation
            today >= f.fertileStart && today <= f.fertileEnd -> CyclePhase.Fertile
            today < f.fertileStart -> CyclePhase.Follicular
            else -> CyclePhase.Luteal
        }
    }

    /** Baja con menos de 2 ciclos o si son irregulares; alta con 4 o más que varían 4 días o menos; media en lo demás. */
    fun confidence(gaps: List<Int>, spread: Int): CycleConfidence = when {
        gaps.size < 2 || spread > irregularSpread -> CycleConfidence.Baja
        gaps.size >= 4 && spread <= 4 -> CycleConfidence.Alta
        else -> CycleConfidence.Media
    }

    /** «Faltan 9 días para el periodo», «El periodo lleva 3 días», «Hoy podría empezar el periodo» o «Retraso de 2 días». */
    fun status(i: CycleInsight): String {
        val late = i.forecast.lateDays
        val pd = i.periodDay
        return when {
            late > 0 -> "Retraso de $late día${plural(late)}"
            pd != null -> "El periodo lleva $pd día${plural(pd)}"
            i.daysToPeriod == 0 -> "Hoy podría empezar el periodo"
            i.daysToPeriod == 1 -> "Mañana podría empezar el periodo"
            else -> "Faltan ${i.daysToPeriod} días para el periodo"
        }
    }

    /** «Confianza alta · 6 ciclos» o «Confianza baja · con lo que nos dijiste». */
    fun confidenceText(i: CycleInsight, usedTypical: Boolean): String {
        val base = "Confianza ${i.confidence.label.lowercase()}"
        return when {
            i.forecast.fromHistory -> "$base · ${i.gaps.size} ciclo${plural(i.gaps.size)}"
            usedTypical -> "$base · con lo que nos dijiste"
            else -> "$base · 28 días hasta tener 2 ciclos"
        }
    }

    /** «Tus ciclos varían más de 7 días (de 24 a 35)…», o null si no son irregulares. */
    fun irregularText(i: CycleInsight): String? = if (!i.irregular) null else
        "Tus ciclos varían más de $irregularSpread días (de ${i.gaps.min()} a ${i.gaps.max()}). Las fechas son menos fiables; si te preocupa, coméntalo con tu médico."

    internal const val disclaimer = "Estimación con tus ciclos anteriores. No es un método anticonceptivo ni consejo médico."

    internal fun plural(n: Int) = if (n == 1) "" else "s"
}

/** Lo que hace el botón grande de la pantalla del ciclo. */
sealed interface PeriodButton {
    data object Start : PeriodButton
    /** Hay una regla en curso: lleva [day] días. */
    data class Finish(val day: Int) : PeriodButton
}

/** «Ha empezado el periodo» y «Ha terminado el periodo»: los registros que hay que guardar (sin duplicar ni borrar nada). */
object CycleActions {
    /** Tope: una regla sin duración apuntada nunca sigue «en curso» más de 10 días. */
    internal const val maxOpenDays = 10

    /**
     * Regla en curso: el inicio («period») más reciente sin duración de los últimos [maxOpenDays] días mientras dure lo que se espera
     * de una regla ([Cycle.periodLength]: la media, [typicalPeriod] o 5 días) o mientras haya sangrado anotado en «Días» hasta ayer
     * o hoy; si no, la última regla (con los días de «Días» o un inicio con duración) que sigue hoy o tuvo sangrado ayer. Una regla
     * con su duración apuntada que acabó ayer ya está terminada.
     * Revisión del 11-dic: antes un inicio sin duración seguía «en curso» 10 días (el asistente o un inicio de la lista de siempre
     * decían «El periodo lleva 8 días» y «Ha terminado» guardaba esa duración falsa).
     */
    fun open(l: List<Rec>, today: LocalDate, typicalPeriod: Int = 0): Cycle.Span? {
        val recs = CycleInsights.records(l)
        val windowStart = today.plus(-(maxOpenDays - 1), DateTimeUnit.DAY)
        val yesterday = today.plus(-1, DateTimeUnit.DAY)
        val periods = recs.filter { it.kind == "period" }
        val spans = Cycle.spans(recs).filter { it.start <= today }
        val span = spans.lastOrNull()
        val openRec = periods.filter { it.number == null }.mapNotNull { Days.parse(it.date) }.filter { it in windowStart..today }.maxOrNull()
        // La regla que contiene ese inicio (la misma que usa la predicción); solo si es la última.
        val own = openRec?.let { o -> spans.lastOrNull { o >= it.start && o <= it.end } }
        if (openRec != null && own != null && own == span) {
            if (own.start < windowStart) return null
            val expectedEnd = own.start.plus(Cycle.periodLength(spans, today, typicalPeriod) - 1, DateTimeUnit.DAY)
            val bleeding = own.knownLength && own.end >= yesterday
            return if (today <= expectedEnd || bleeding) Cycle.Span(own.start, maxOf(today, own.end), false) else null
        }
        if (span == null || span.start < windowStart) return null
        if (span.end < yesterday) return null
        if (span.end <= today) {
            // Acaba hoy o acabó ayer justo donde dice su duración apuntada (p. ej. tras «Ha terminado»): terminada. Si después se anota
            // sangrado en «Días», la regla se alarga y vuelve a estar en curso.
            val declaredEnd = periods.any { r -> val s = Days.parse(r.date); val n = r.number?.toInt()
                s != null && n != null && n in 1..10 && s.plus(n - 1, DateTimeUnit.DAY) == span.end }
            if (declaredEnd) return null
        }
        return span
    }

    fun state(l: List<Rec>, today: LocalDate, typicalPeriod: Int = 0): PeriodButton =
        open(l, today, typicalPeriod)?.let { PeriodButton.Finish(it.start.daysUntil(today) + 1) } ?: PeriodButton.Start

    /**
     * Nuevo inicio de regla el [day]; null si ya hay uno ese día. [days]: su duración, solo si ya se sabe (el asistente la pone
     * cuando la regla ya habría terminado); si no, sin inventarla.
     */
    fun start(l: List<Rec>, day: LocalDate, days: Int? = null): Rec? {
        if (l.any { it.kind == "period" && Days.parse(it.date) == day }) return null
        return Rec(id = "", kind = "period", title = "", date = day.toString(), number = days?.takeIf { it in 1..maxOpenDays }?.toDouble())
    }

    /**
     * El registro que cierra la regla en curso con su duración (del primer día a hoy, de 1 a 10 días): el mismo inicio con la
     * duración puesta o, si la regla solo está en «Días», un inicio nuevo con su primer día. Null si no hay regla en curso.
     */
    fun finish(l: List<Rec>, today: LocalDate, typicalPeriod: Int = 0): Rec? {
        val span = open(l, today, typicalPeriod) ?: return null
        val days = (span.start.daysUntil(today) + 1).coerceIn(1, maxOpenDays).toDouble()
        val recs = CycleInsights.records(l).filter { it.kind == "period" }
        val existing = recs.filter { r -> Days.parse(r.date)?.let { it >= span.start && it <= today } == true }.maxByOrNull { it.date ?: "" }
        if (existing != null) {
            val s = Days.parse(existing.date)!!
            return existing.copy(number = (s.daysUntil(today) + 1).coerceIn(1, maxOpenDays).toDouble())
        }
        return Rec(id = "", kind = "period", title = "", date = span.start.toString(), number = days)
    }
}

enum class RingKind { Period, Fertile, Ovulation, Late }

/** Tramo del anillo en días del ciclo (empiezan en 1, ambos extremos incluidos). */
data class RingArc(val from: Int, val to: Int, val kind: RingKind)

/** Geometría del anillo del ciclo (pura: el dibujo está en ui/CycleRing.kt). */
object CycleRing {
    /** Días que abarca el anillo: el ciclo medio o, con retraso, hasta hoy. */
    fun length(i: CycleInsight): Int = maxOf(i.forecast.cycleLength, i.forecast.cycleDay)

    /** Día del ciclo de una fecha (el primer día de la regla es el 1). */
    fun dayOf(i: CycleInsight, d: LocalDate): Int = i.forecast.lastStart.daysUntil(d) + 1

    fun arcs(i: CycleInsight, l: List<Rec>): List<RingArc> {
        val f = i.forecast
        val len = length(i)
        val out = mutableListOf<RingArc>()
        // Regla del ciclo actual: la apuntada (o en curso) o, si solo se sabe el primer día, la duración media.
        val span = Cycle.spans(CycleInsights.records(l)).lastOrNull { it.start == f.lastStart }
        val periodEnd = when {
            i.periodDay != null -> maxOf(i.periodDay, f.periodLength)
            span != null && span.knownLength -> span.days
            else -> f.periodLength
        }
        out += RingArc(1, periodEnd, RingKind.Period)
        if (f.lateDays > 0) {
            out += RingArc(f.cycleLength + 1, f.cycleDay, RingKind.Late)
        } else {
            val ov = dayOf(i, i.ovulation)
            val fs = dayOf(i, f.fertileStart)
            val fe = dayOf(i, f.fertileEnd)
            if (fs <= ov - 1) out += RingArc(fs, ov - 1, RingKind.Fertile)
            if (ov + 1 <= fe) out += RingArc(ov + 1, fe, RingKind.Fertile)
            out += RingArc(ov, ov, RingKind.Ovulation)
        }
        return out.mapNotNull { a ->
            val from = a.from.coerceIn(1, len)
            val to = a.to.coerceIn(1, len)
            if (a.to < 1 || a.from > len || from > to) null else a.copy(from = from, to = to)
        }
    }

    /** Ángulo (grados, 0 = derecha) del centro de un día; el día 1 queda arriba. */
    fun angle(day: Int, length: Int): Float = -90f + 360f * (day - 0.5f) / length

    /** Para VoiceOver: «Día 12 de 29. Ventana fértil (estimada). Faltan 17 días para el periodo.» Sin síntomas ni notas. */
    fun describe(i: CycleInsight): String = "Día ${i.forecast.cycleDay} de ${length(i)}. ${i.phase.label}. ${CycleInsights.status(i)}."

    /** Trimestres sobre 280 días (40 semanas): 1–91, 92–189 y 190–280. */
    fun pregnancyArcs(): List<RingArc> = listOf(RingArc(1, 91, RingKind.Fertile), RingArc(92, 189, RingKind.Ovulation), RingArc(190, 280, RingKind.Period))
}
