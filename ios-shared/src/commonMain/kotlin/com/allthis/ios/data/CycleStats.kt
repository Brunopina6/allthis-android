package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlin.math.roundToInt

// Ciclo menstrual (11-dic): historial de ciclos, estadísticas, síntomas más frecuentes y modo embarazo. Lógica pura.

/**
 * Un ciclo del historial. [length]: días hasta la regla siguiente (null en el ciclo en curso). [counts]: entra en la media (de 15 a
 * 60 días). [periodDays]: días de regla, solo si se sabe la duración y ya terminó. [note]: la nota del inicio apuntado.
 */
data class CycleRow(val start: LocalDate, val length: Int?, val periodDays: Int?, val counts: Boolean, val note: String)

data class CycleTotals(
    /** Ciclos completos que cuentan. */
    val cycles: Int,
    val avgCycle: Int?,
    val avgPeriod: Int?,
    val shortest: Int?,
    val longest: Int?,
    val spread: Int,
    val irregular: Boolean,
)

object CycleStats {
    private val monthsShort = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

    /** Ciclos del más reciente al más antiguo. */
    fun rows(l: List<Rec>, today: LocalDate): List<CycleRow> {
        val recs = CycleInsights.records(l)
        val spans = Cycle.spans(recs).filter { it.start <= today }
        val finished = spans.filter { it.knownLength && it.end < today.plus(-1, DateTimeUnit.DAY) }.toSet()
        val notes = recs.filter { it.kind == "period" }.associate { (it.date ?: "") to it.title.trim() }
        return spans.mapIndexed { i, s ->
            val length = spans.getOrNull(i + 1)?.let { s.start.daysUntil(it.start) }
            CycleRow(s.start, length, if (s in finished) s.days else null, length != null && length in 15..60, notes[s.start.toString()].orEmpty())
        }.reversed()
    }

    /** Medias con los últimos 6 ciclos que cuentan (las mismas que la predicción); el más corto y el más largo, de todos. */
    fun totals(rows: List<CycleRow>): CycleTotals {
        val chrono = rows.reversed()
        val counting = chrono.filter { it.counts }.mapNotNull { it.length }
        val recent = counting.takeLast(6)
        val periods = chrono.mapNotNull { it.periodDays }.takeLast(6)
        val spread = if (recent.size >= 2) recent.max() - recent.min() else 0
        return CycleTotals(
            cycles = counting.size,
            avgCycle = recent.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            avgPeriod = periods.takeIf { it.isNotEmpty() }?.average()?.roundToInt()?.coerceIn(1, 10),
            shortest = counting.minOrNull(),
            longest = counting.maxOrNull(),
            spread = spread,
            irregular = spread > CycleInsights.irregularSpread,
        )
    }

    /** Barras del gráfico: («nov», 29)… en orden de fecha, los últimos [max] ciclos completos. */
    fun bars(rows: List<CycleRow>, max: Int = 12): List<Pair<String, Int>> =
        rows.reversed().filter { it.length != null }.takeLast(max).map { monthsShort[it.start.month.ordinal] to it.length!! }

    /** Síntomas más anotados en los últimos [days] días, con cuántas veces. */
    fun topSymptoms(l: List<Rec>, today: LocalDate, days: Int = 90, n: Int = 5): List<Pair<String, Int>> {
        val from = today.plus(-days, DateTimeUnit.DAY).toString()
        val to = today.toString()
        return l.filter { it.kind == "cycleday" && (it.date ?: "") in from..to }.flatMap { CycleDays.symptomsOf(it) }
            .groupingBy { it }.eachCount().entries.sortedWith(compareBy({ -it.value }, { it.key })).take(n).map { it.key to it.value }
    }

    /** «3 nov 2026 · 29 días · regla 5 días», «en curso · día 12» o «no cuenta en la media». */
    fun rowText(r: CycleRow, today: LocalDate): String {
        val parts = mutableListOf(Format.date(r.start.toString()))
        if (r.length == null) parts += "en curso · día ${r.start.daysUntil(today) + 1}" else parts += "${r.length} días"
        r.periodDays?.let { parts += "regla $it día${CycleInsights.plural(it)}" }
        if (r.length != null && !r.counts) parts += "no cuenta en la media"
        return parts.joinToString(" · ")
    }
}

/** Embarazo: semana y día desde la última regla, trimestre y fecha probable de parto (estimada). */
data class Pregnancy(val lmp: LocalDate, val due: LocalDate, val week: Int, val day: Int, val trimester: Int, val daysLeft: Int)

object CyclePregnancy {
    /** 40 semanas desde el primer día de la última regla (la regla de Naegele, contada en días). */
    internal const val totalDays = 280
    /** Más allá de 43 semanas la fecha no tiene sentido. */
    internal const val maxDays = 301

    fun due(lmp: LocalDate): LocalDate = lmp.plus(totalDays, DateTimeUnit.DAY)

    /**
     * El modo embarazo cuenta (revisión del 11-dic): hay fecha y es válida ([of]). Es el mismo criterio en la pantalla, el calendario,
     * los avisos y el resumen; con una fecha que no vale, todo vuelve al ciclo normal (y Ajustes dice por qué).
     */
    fun active(lmp: String, today: LocalDate): Boolean = of(lmp, today) != null

    /** Null si la fecha no vale, es futura o tiene más de [maxDays] días. */
    fun of(lmp: String, today: LocalDate): Pregnancy? {
        val d = Days.parse(lmp) ?: return null
        val days = d.daysUntil(today)
        if (days < 0 || days > maxDays) return null
        val due = due(d)
        val trimester = when { days < 91 -> 1; days < 189 -> 2; else -> 3 }
        return Pregnancy(d, due, days / 7, days % 7, trimester, today.daysUntil(due).coerceAtLeast(0))
    }
}
