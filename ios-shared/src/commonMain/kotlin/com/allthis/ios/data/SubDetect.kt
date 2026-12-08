package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlin.math.abs

/** Posible cobro periódico: es una SUGERENCIA; nunca se convierte en suscripción sin que la persona lo confirme. */
data class SubSuggestion(
    val key: String,
    val merchant: String,
    val typicalCents: Long,
    val periodDays: Int,
    val occurrences: Int,
    val lastDate: String,
) {
    /** Periodo con los nombres de la suscripción («Mes», «Año»…). */
    val status: String get() = when (periodDays) { 7 -> "Semana"; 91 -> "Trimestre"; 365 -> "Año"; else -> "Mes" }
    val label: String get() = when (periodDays) { 7 -> "cada semana"; 91 -> "cada trimestre"; 365 -> "cada año"; else -> "cada mes" }

    /** Próximo cobro esperado (último + un periodo). */
    fun nextCharge(): String? = Days.parse(lastDate)?.let { d ->
        when (periodDays) { 7 -> d.plus(7, DateTimeUnit.DAY); 91 -> d.plus(3, DateTimeUnit.MONTH); 365 -> d.plus(1, DateTimeUnit.YEAR); else -> d.plus(1, DateTimeUnit.MONTH) }
    }?.toString()
}

/**
 * Detecta suscripciones a partir de gastos repetidos (como `RecurringDetector` de Android): mismo comercio, importe parecido (±10 %)
 * y cobros cada semana, mes, trimestre o año. Hacen falta 3 cobros (2 si es anual). Los comercios que ya son suscripción
 * o que la persona descartó no se proponen.
 */
object SubDetect {
    private val periods = listOf(7, 30, 91, 365)

    /** Clave del comercio de un movimiento (el del banco o, si no hay, la nota). */
    fun keyOf(m: Movement): String = Merchant.key(m.merchant.ifBlank { m.note })

    fun detect(d: AppData): List<SubSuggestion> {
        val known = d.records.filter { it.kind == "subscription" }.map { Merchant.key(it.title) }.filter { it.isNotBlank() }.toSet()
        val dismissed = d.subsDismissed.toSet()
        return d.movements
            .filter { !it.income && !it.source.startsWith("sub:") }
            .mapNotNull { m -> keyOf(m).takeIf { it.isNotBlank() }?.let { k -> Days.parse(m.date)?.let { day -> Triple(k, day, m) } } }
            .groupBy { it.first }
            .filterKeys { k -> k !in dismissed && known.none { it == k || it.startsWith("$k ") || k.startsWith("$it ") } }
            .mapNotNull { (key, l) -> suggest(key, l.map { it.second to it.third }) }
            .sortedByDescending { it.lastDate }
    }

    private fun suggest(key: String, l: List<Pair<LocalDate, Movement>>): SubSuggestion? {
        // Varios cargos el mismo día cuentan como uno (el último).
        val sorted = l.sortedBy { it.first }.associateBy { it.first }.values.toList()
        if (sorted.size < 2) return null
        val gaps = sorted.zipWithNext { a, b -> a.first.daysUntil(b.first) }
        val med = gaps.sorted()[gaps.size / 2]
        val period = periods.firstOrNull { p -> abs(med - p) <= maxOf(2, p / 10) } ?: return null
        if (sorted.size < (if (period == 365) 2 else 3)) return null
        if (gaps.count { abs(it - period) <= maxOf(3, period / 8) } < gaps.size - (if (gaps.size >= 3) 1 else 0)) return null
        val amounts = sorted.map { it.second.cents }.sorted()
        val typical = amounts[amounts.size / 2]
        if (typical <= 0 || amounts.any { abs(it - typical) * 10 > typical }) return null
        val last = sorted.last()
        return SubSuggestion(key, Merchant.display(last.second.merchant.ifBlank { last.second.note }).take(60), typical, period, sorted.size, last.first.toString())
    }

    /** La suscripción que se crea al confirmar (la persona puede cambiarla después). */
    fun toRec(s: SubSuggestion): Rec = Rec(
        id = "", kind = "subscription", title = s.merchant.ifBlank { s.key }, amountCents = s.typicalCents, status = s.status, date = s.nextCharge(),
        note = "Detectada en Finanzas: ${s.occurrences} cobros ${s.label}, el último el ${Format.date(s.lastDate)}.",
    )
}

fun Store.acceptSubSuggestion(s: SubSuggestion): String = saveRec(SubDetect.toRec(s))
fun Store.dismissSubSuggestion(key: String) = update { d -> if (key in d.subsDismissed) d else d.copy(subsDismissed = d.subsDismissed + key) }
