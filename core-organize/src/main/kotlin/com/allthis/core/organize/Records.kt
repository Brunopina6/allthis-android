package com.allthis.core.organize

import com.allthis.core.common.text.TextNormalizer
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// =====================================================================================================
// 0.9.18 · Registros personales: préstamos de objetos, dónde guardé las cosas, plantas, mascotas, regalos,
// dinero prestado, viajes, diario y objetivos/hábitos. Lógica pura, sin Android, probada en JVM.
// =====================================================================================================

// ---------------- Objetos prestados ----------------

enum class LendState(val label: String) { RETURNED("Devuelto"), OVERDUE("Pasó la fecha"), SOON("Vuelve pronto"), OUT("Prestado") }

object Lending {
    /** Estado de un préstamo de un objeto. «Pronto»: faltan 3 días o menos para la fecha de devolución. */
    fun state(due: LocalDate?, returned: Boolean, today: LocalDate): LendState = when {
        returned -> LendState.RETURNED
        due == null -> LendState.OUT
        due.isBefore(today) -> LendState.OVERDUE
        ChronoUnit.DAYS.between(today, due) <= 3 -> LendState.SOON
        else -> LendState.OUT
    }

    /** «Hace 12 días» desde que se prestó. */
    fun daysOut(since: LocalDate?, today: LocalDate): Long? = since?.let { ChronoUnit.DAYS.between(it, today).coerceAtLeast(0) }
}

// ---------------- Plantas: riego cada N días ----------------

enum class WaterState(val label: String) { DUE("Toca regar"), TODAY("Riego hoy"), SOON("Mañana"), OK("Regada") }

object Watering {
    /** Próximo riego: último riego + N días. Si nunca se ha regado, toca desde el día en que se apuntó. */
    fun next(lastWatered: LocalDate?, everyDays: Int?, since: LocalDate): LocalDate? {
        val n = everyDays?.takeIf { it > 0 } ?: return null
        return lastWatered?.plusDays(n.toLong()) ?: since
    }

    fun state(next: LocalDate?, today: LocalDate): WaterState = when {
        next == null -> WaterState.OK
        next.isBefore(today) -> WaterState.DUE
        next == today -> WaterState.TODAY
        next == today.plusDays(1) -> WaterState.SOON
        else -> WaterState.OK
    }
}

// ---------------- Dinero prestado y gastos compartidos ----------------

/** Un apunte entre personas: [owedToMe] true = «me deben»; false = «debo». */
data class DebtEntry(val person: String, val cents: Long, val owedToMe: Boolean, val settled: Boolean = false)

/** Saldo con una persona: positivo = te debe; negativo = le debes. */
data class PersonBalance(val person: String, val cents: Long, val open: Int)

object Balances {
    /**
     * Saldo neto por persona con los apuntes pendientes (los saldados no cuentan). El nombre se agrupa sin
     * mayúsculas ni acentos («Ána» y «ana» son la misma persona) y se muestra como se escribió la primera vez.
     * Orden: los saldos más grandes (en valor absoluto) primero; los que quedan a cero salen al final.
     */
    fun perPerson(entries: List<DebtEntry>): List<PersonBalance> =
        entries.filter { !it.settled && it.person.isNotBlank() }
            .groupBy { TextNormalizer.normalize(it.person.trim()) }
            .map { (_, l) -> PersonBalance(l.first().person.trim(), l.sumOf { if (it.owedToMe) it.cents else -it.cents }, l.size) }
            .sortedWith(compareBy<PersonBalance> { it.cents == 0L }.thenByDescending { kotlin.math.abs(it.cents) }.thenBy { it.person.lowercase() })

    /** Totales pendientes: (me deben, debo), cada uno en positivo. */
    fun totals(entries: List<DebtEntry>): Pair<Long, Long> {
        val b = perPerson(entries)
        return b.filter { it.cents > 0 }.sumOf { it.cents } to b.filter { it.cents < 0 }.sumOf { -it.cents }
    }
}

// ---------------- Hábitos: rachas ----------------

object Streaks {
    /**
     * Días seguidos hasta hoy. Si hoy aún no está marcado, la racha sigue viva desde ayer
     * (no se rompe hasta que termina el día).
     */
    fun current(days: Collection<LocalDate>, today: LocalDate): Int {
        val set = days.toSet()
        var d = if (today in set) today else today.minusDays(1)
        var n = 0
        while (d in set) { n++; d = d.minusDays(1) }
        return n
    }

    /** La racha más larga del historial. */
    fun best(days: Collection<LocalDate>): Int {
        val sorted = days.toSortedSet()
        var best = 0; var run = 0; var prev: LocalDate? = null
        for (d in sorted) {
            run = if (prev != null && prev.plusDays(1) == d) run + 1 else 1
            best = maxOf(best, run); prev = d
        }
        return best
    }

    /** Días marcados de los últimos [window] días (incluido hoy). */
    fun doneInLast(days: Collection<LocalDate>, today: LocalDate, window: Int = 7): Int =
        days.toSet().count { !it.isAfter(today) && it.isAfter(today.minusDays(window.toLong())) }
}

// ---------------- Objetivos con progreso ----------------

object Goals {
    /** Progreso de 0 a 100 (acotado). Sin objetivo válido, 0. */
    fun percent(progress: Long, target: Long): Int =
        if (target <= 0) 0 else ((progress.coerceAtLeast(0) * 100) / target).coerceIn(0, 100).toInt()

    fun reached(progress: Long, target: Long) = target > 0 && progress >= target
}

// ---------------- Viajes ----------------

enum class TripState(val label: String) { UPCOMING("Próximo"), ONGOING("De viaje"), PAST("Pasado"), UNDATED("Sin fechas") }

object Trips {
    /** Días del viaje contando el de ida y el de vuelta (del 1 al 3 = 3 días). */
    fun days(start: LocalDate?, end: LocalDate?): Int? {
        start ?: return null
        val e = end ?: start
        if (e.isBefore(start)) return null
        return ChronoUnit.DAYS.between(start, e).toInt() + 1
    }

    fun state(start: LocalDate?, end: LocalDate?, today: LocalDate): TripState = when {
        start == null -> TripState.UNDATED
        today.isBefore(start) -> TripState.UPCOMING
        !today.isAfter(end ?: start) -> TripState.ONGOING
        else -> TripState.PAST
    }

    /** Días que faltan para salir (null si ya ha empezado o no tiene fecha). */
    fun daysUntil(start: LocalDate?, today: LocalDate): Long? = start?.takeIf { it.isAfter(today) }?.let { ChronoUnit.DAYS.between(today, it) }

    /** Presupuesto por día, en céntimos. */
    fun perDay(budgetCents: Long?, start: LocalDate?, end: LocalDate?): Long? {
        val d = days(start, end) ?: return null
        return budgetCents?.takeIf { it > 0 }?.let { it / d }
    }
}

// ---------------- Diario: «Hace 1, 2 y 5 años» ----------------

object Memories {
    val YEARS = listOf(1, 2, 5)

    /**
     * Entradas escritas tal día como hoy hace 1, 2 y 5 años. El 29 de febrero aparece el 28 en los años
     * que no son bisiestos (para que no se pierda). Devuelve solo los años que tienen algo.
     */
    fun <T> onThisDay(entries: List<T>, date: (T) -> LocalDate, today: LocalDate, years: List<Int> = YEARS): Map<Int, List<T>> =
        years.associateWith { y ->
            val target = today.minusYears(y.toLong())
            entries.filter { e -> sameDay(date(e), target, today) }
        }.filterValues { it.isNotEmpty() }

    private fun sameDay(d: LocalDate, target: LocalDate, today: LocalDate): Boolean {
        if (d == target) return true
        // Hoy es 28-feb de un año no bisiesto: también vale una entrada de un 29-feb de hace N años.
        return d.monthValue == 2 && d.dayOfMonth == 29 && today.monthValue == 2 && today.dayOfMonth == 28 &&
            !today.isLeapYear && d.year == target.year
    }

    /** Agrupa por mes («diciembre de 2026») de lo más reciente a lo más antiguo, para la línea temporal. */
    fun <T> timeline(entries: List<T>, date: (T) -> LocalDate): List<Pair<java.time.YearMonth, List<T>>> =
        entries.groupBy { java.time.YearMonth.from(date(it)) }.toSortedMap(compareByDescending { it })
            .map { (k, v) -> k to v.sortedByDescending(date) }
}

// ---------------- Regalos y relaciones ----------------

object Relations {
    /** Días desde el último contacto (null si nunca se anotó). */
    fun daysSinceContact(last: LocalDate?, today: LocalDate): Long? = last?.let { ChronoUnit.DAYS.between(it, today).coerceAtLeast(0) }

    /** Toca escribir o llamar: más de [days] días sin contacto. */
    fun contactDue(last: LocalDate?, today: LocalDate, days: Int = 30): Boolean =
        last == null || ChronoUnit.DAYS.between(last, today) > days
}
