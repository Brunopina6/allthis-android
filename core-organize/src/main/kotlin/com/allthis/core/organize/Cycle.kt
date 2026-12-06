package com.allthis.core.organize

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

// =====================================================================================================
// 0.9.18 · Ciclo menstrual. Estimaciones a partir del propio historial (nunca un método anticonceptivo).
// Lógica pura, sin Android, probada en JVM.
// =====================================================================================================

enum class CycleFlow(val label: String) { NONE("Sin sangrado"), SPOTTING("Manchado"), LIGHT("Ligero"), MEDIUM("Medio"), HEAVY("Abundante") }

/** Un periodo: del primer al último día con sangrado (ligero, medio o abundante). */
data class Period(val start: LocalDate, val end: LocalDate) {
    val days: Int get() = ChronoUnit.DAYS.between(start, end).toInt() + 1
    operator fun contains(d: LocalDate) = !d.isBefore(start) && !d.isAfter(end)
}

data class Window(val start: LocalDate, val end: LocalDate) {
    operator fun contains(d: LocalDate) = !d.isBefore(start) && !d.isAfter(end)
}

/** Ciclo previsto: el periodo estimado, la ovulación estimada y la ventana fértil estimada que la precede. */
data class PredictedCycle(val period: Period, val ovulation: LocalDate, val fertile: Window)

data class CycleForecast(
    /** Duración media del ciclo usada (días). */
    val cycleLength: Int,
    /** Duración media del periodo usada (días). */
    val periodLength: Int,
    /** true si la media sale del historial (al menos [CycleMath.MIN_CYCLES] ciclos completos); false = 28 días por defecto. */
    val fromHistory: Boolean,
    val lastStart: LocalDate?,
    /** Próximos ciclos estimados (vacío sin ningún periodo anotado). */
    val next: List<PredictedCycle>,
    /** Días de retraso respecto al periodo estimado (0 si no hay retraso). */
    val lateDays: Int,
    /** Día del ciclo actual (1 = primer día del último periodo). */
    val cycleDay: Int?,
)

object CycleMath {
    const val DEFAULT_CYCLE = 28
    const val DEFAULT_PERIOD = 5
    const val LUTEAL_DAYS = 14
    /** Ciclos completos necesarios para usar la media propia en lugar de 28 días. */
    const val MIN_CYCLES = 2
    /** Se usan como mucho los últimos 6 ciclos (refleja mejor los cambios recientes). */
    const val RECENT = 6
    /** Ciclos fuera de este rango se consideran anotaciones incompletas y no cuentan en la media. */
    val PLAUSIBLE = 15..60

    private fun bleeding(f: CycleFlow) = f == CycleFlow.LIGHT || f == CycleFlow.MEDIUM || f == CycleFlow.HEAVY

    /**
     * Agrupa los días con sangrado en periodos. Un hueco de un solo día sin anotar no corta el periodo
     * (es habitual olvidarse de un día); el manchado no inicia un periodo.
     */
    fun periods(days: Map<LocalDate, CycleFlow>): List<Period> {
        val sorted = days.filterValues { bleeding(it) }.keys.sorted()
        val out = mutableListOf<Period>()
        var start: LocalDate? = null; var end: LocalDate? = null
        for (d in sorted) {
            if (start == null) { start = d; end = d; continue }
            if (ChronoUnit.DAYS.between(end, d) <= 2) end = d
            else { out += Period(start, end!!); start = d; end = d }
        }
        if (start != null) out += Period(start, end!!)
        return out
    }

    /** Duraciones de los ciclos completos (de un inicio de periodo al siguiente), solo las plausibles. */
    fun cycleLengths(periods: List<Period>): List<Int> =
        periods.zipWithNext { a, b -> ChronoUnit.DAYS.between(a.start, b.start).toInt() }.filter { it in PLAUSIBLE }

    fun forecast(days: Map<LocalDate, CycleFlow>, today: LocalDate, count: Int = 3): CycleForecast {
        val ps = periods(days).filter { !it.start.isAfter(today) }
        val lengths = cycleLengths(ps).takeLast(RECENT)
        val fromHistory = lengths.size >= MIN_CYCLES
        val cycle = if (fromHistory) lengths.average().roundToInt() else DEFAULT_CYCLE
        // El periodo en curso aún no ha terminado: su duración no cuenta en la media.
        val finished = ps.filter { it.end.isBefore(today.minusDays(1)) }.takeLast(RECENT)
        val periodLen = if (finished.isNotEmpty()) finished.map { it.days }.average().roundToInt().coerceIn(1, 10) else DEFAULT_PERIOD
        val last = ps.lastOrNull()
            ?: return CycleForecast(cycle, periodLen, fromHistory, null, emptyList(), 0, null)
        val firstExpected = last.start.plusDays(cycle.toLong())
        val late = if (firstExpected.isBefore(today)) ChronoUnit.DAYS.between(firstExpected, today).toInt() else 0
        // Con retraso, el siguiente periodo estimado se muestra desde hoy (no en el pasado).
        val base = if (late > 0) today else firstExpected
        val next = (0 until count).map { k ->
            val s = base.plusDays(k.toLong() * cycle)
            val ovulation = s.minusDays(LUTEAL_DAYS.toLong())
            PredictedCycle(Period(s, s.plusDays(periodLen - 1L)), ovulation, Window(ovulation.minusDays(5), ovulation.plusDays(1)))
        }
        val day = ChronoUnit.DAYS.between(last.start, today).toInt() + 1
        return CycleForecast(cycle, periodLen, fromHistory, last.start, next, late, day)
    }

    /** ¿Está [d] en un periodo estimado? */
    fun predictedPeriod(f: CycleForecast, d: LocalDate) = f.next.any { d in it.period }

    /** ¿Está [d] en una ventana fértil estimada? */
    fun predictedFertile(f: CycleForecast, d: LocalDate) = f.next.any { d in it.fertile }
}
