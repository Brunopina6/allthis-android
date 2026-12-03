package com.allthis.core.common.time

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

enum class RecurrenceType(val label: String) {
    NONE("Una sola vez"),
    DAILY("Diaria"),
    WEEKLY("Semanal"),
    MONTHLY("Mensual"),
    YEARLY("Anual"),
    CUSTOM_DAYS("Cada N días"),
}

/**
 * Regla de repetición basada en un ancla (fecha/hora local original) y un índice de ciclo.
 *
 * La ocurrencia n se calcula SIEMPRE desde el ancla (ancla + n·intervalo), nunca encadenando
 * la ocurrencia anterior. Así se evita la deriva de fechas:
 *  - 31 de enero mensual → 28/29 feb → 31 mar (no 28 mar).
 *  - 29 de febrero anual → 28 feb en años no bisiestos → 29 feb en el siguiente bisiesto.
 * Política de días inexistentes: se usa el último día válido de ese mes.
 * Huecos de horario de verano: java.time desplaza la hora hacia delante (02:30 → 03:30).
 */
data class Recurrence(val type: RecurrenceType, val interval: Int = 1) {

    val isRecurring: Boolean get() = type != RecurrenceType.NONE

    fun occurrence(anchor: LocalDateTime, cycleIndex: Int): LocalDateTime {
        val n = cycleIndex.toLong() * interval.coerceAtLeast(1)
        return when (type) {
            RecurrenceType.NONE -> anchor
            RecurrenceType.DAILY -> anchor.plusDays(n)
            RecurrenceType.CUSTOM_DAYS -> anchor.plusDays(n)
            RecurrenceType.WEEKLY -> anchor.plusWeeks(n)
            RecurrenceType.MONTHLY -> anchor.plusMonths(n)
            RecurrenceType.YEARLY -> anchor.plusYears(n)
        }
    }

    fun occurrenceInstant(anchor: LocalDateTime, cycleIndex: Int, zone: ZoneId): Instant =
        ZonedDateTime.of(occurrence(anchor, cycleIndex), zone).toInstant()

    /**
     * Primer índice de ciclo > [currentIndex] cuya ocurrencia es estrictamente posterior a [now].
     * Si se han perdido varios ciclos (teléfono apagado, alarma ignorada) los salta todos.
     */
    fun nextCycleIndexAfter(anchor: LocalDateTime, currentIndex: Int, now: Instant, zone: ZoneId): Int {
        require(isRecurring) { "Recurrence NONE has no next cycle" }
        var idx = currentIndex + 1
        // Salto rápido aproximado para ciclos cortos tras mucho tiempo sin abrir la app.
        val approxDays = when (type) {
            RecurrenceType.DAILY, RecurrenceType.CUSTOM_DAYS -> interval.coerceAtLeast(1).toLong()
            RecurrenceType.WEEKLY -> 7L * interval.coerceAtLeast(1)
            else -> 0L
        }
        if (approxDays > 0) {
            val current = occurrenceInstant(anchor, idx, zone)
            val gapDays = (now.epochSecond - current.epochSecond) / 86_400
            if (gapDays > approxDays * 2) idx += (gapDays / approxDays).toInt() - 1
        }
        var guard = 0
        while (!occurrenceInstant(anchor, idx, zone).isAfter(now)) {
            idx++
            if (++guard > 100_000) error("Recurrence did not converge")
        }
        return idx
    }

    companion object {
        val None = Recurrence(RecurrenceType.NONE)
    }
}
