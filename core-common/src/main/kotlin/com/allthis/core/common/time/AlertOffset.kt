package com.allthis.core.common.time

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

enum class OffsetUnit(val singular: String, val plural: String) {
    MINUTES("minuto", "minutos"),
    HOURS("hora", "horas"),
    DAYS("día", "días"),
    WEEKS("semana", "semanas"),
    MONTHS("mes", "meses"),
}

/**
 * Antelación de un aviso respecto a la ocurrencia del acontecimiento.
 * [timeOfDayMinutes] permite fijar una hora concreta del día del aviso (p. ej. «un día antes a las 09:00»).
 */
data class AlertOffset(
    val amount: Int,
    val unit: OffsetUnit,
    val timeOfDayMinutes: Int? = null,
) {
    val isAtEventTime: Boolean get() = amount == 0

    fun triggerAt(occurrence: LocalDateTime, zone: ZoneId): Instant {
        val a = amount.toLong().coerceAtLeast(0)
        var t = when (unit) {
            OffsetUnit.MINUTES -> occurrence.minusMinutes(a)
            OffsetUnit.HOURS -> occurrence.minusHours(a)
            OffsetUnit.DAYS -> occurrence.minusDays(a)
            OffsetUnit.WEEKS -> occurrence.minusWeeks(a)
            OffsetUnit.MONTHS -> occurrence.minusMonths(a)
        }
        if (timeOfDayMinutes != null && amount > 0) {
            t = t.withHour(timeOfDayMinutes / 60).withMinute(timeOfDayMinutes % 60).withSecond(0).withNano(0)
        }
        return ZonedDateTime.of(t, zone).toInstant()
    }

    fun describe(): String = when {
        amount == 0 -> "En el momento exacto"
        else -> {
            val base = "$amount ${if (amount == 1) unit.singular else unit.plural} antes"
            val time = timeOfDayMinutes?.let { " a las %02d:%02d".format(it / 60, it % 60) } ?: ""
            base + time
        }
    }

    companion object {
        /** Avisos predefinidos del prompt maestro (§7). */
        val PRESETS = listOf(
            AlertOffset(0, OffsetUnit.MINUTES),
            AlertOffset(1, OffsetUnit.DAYS),
            AlertOffset(2, OffsetUnit.DAYS),
            AlertOffset(1, OffsetUnit.WEEKS),
            AlertOffset(1, OffsetUnit.MONTHS),
        )
    }
}
