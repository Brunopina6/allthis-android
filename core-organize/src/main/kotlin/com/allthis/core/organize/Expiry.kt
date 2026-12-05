package com.allthis.core.organize

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

// =====================================================================================================
// Avisos escalonados de caducidades (A3): ITV, seguro… Un solo recordatorio que va pasando de etapa
// (6 meses, 3, 2, 1, 15 días, 1 semana, 2 días, 1 día y el mismo día), siempre a la hora indicada.
// =====================================================================================================

enum class ExpiryStage(val months: Long = 0, val days: Long = 0) {
    SIX_MONTHS(months = 6), THREE_MONTHS(months = 3), TWO_MONTHS(months = 2), ONE_MONTH(months = 1),
    FIFTEEN_DAYS(days = 15), ONE_WEEK(days = 7), TWO_DAYS(days = 2), ONE_DAY(days = 1), DAY_OF;

    fun dayFor(due: LocalDate): LocalDate = due.minusMonths(months).minusDays(days)

    /** «en 6 meses», «en 15 días», «mañana», «hoy». */
    val label: String get() = when (this) {
        SIX_MONTHS -> "en 6 meses"; THREE_MONTHS -> "en 3 meses"; TWO_MONTHS -> "en 2 meses"; ONE_MONTH -> "en 1 mes"
        FIFTEEN_DAYS -> "en 15 días"; ONE_WEEK -> "en 1 semana"; TWO_DAYS -> "en 2 días"; ONE_DAY -> "mañana"; DAY_OF -> "hoy"
    }

    /** Texto corto para listar las etapas: «6 meses», «1 semana», «el mismo día». */
    val short: String get() = when (this) { DAY_OF -> "el mismo día"; ONE_DAY -> "1 día"; else -> label.removePrefix("en ") }
}

object ExpiryPlans {
    /** ITV: toda la escalera, porque la cita suele haber que pedirla con mucha antelación. */
    val ITV: List<ExpiryStage> = ExpiryStage.entries.toList()
    /** Seguro y otras renovaciones: desde un mes antes. */
    val RENEWAL: List<ExpiryStage> = listOf(ExpiryStage.ONE_MONTH, ExpiryStage.FIFTEEN_DAYS, ExpiryStage.ONE_WEEK, ExpiryStage.TWO_DAYS, ExpiryStage.ONE_DAY, ExpiryStage.DAY_OF)

    fun describe(stages: List<ExpiryStage>): String = stages.joinToString(", ") { it.short }
}

object Expiry {
    data class Next(val stage: ExpiryStage, val at: LocalDateTime)

    /**
     * Siguiente aviso estrictamente después de [now]. Las etapas que caen antes de [now] se saltan
     * (si la ITV vence en 40 días, el primer aviso es el de 1 mes). null si ya no queda ninguna.
     */
    fun next(due: LocalDate, now: LocalDateTime, stages: List<ExpiryStage>, time: LocalTime = LocalTime.of(10, 0)): Next? =
        stages.map { Next(it, it.dayFor(due).atTime(time)) }
            .sortedBy { it.at }
            .firstOrNull { it.at.isAfter(now) }

    /** «Vence en 12 días (5/1/2027)», «Vence hoy», «Venció hace 3 días». */
    fun status(due: LocalDate, today: LocalDate): String {
        val d = ChronoUnit.DAYS.between(today, due)
        val date = "${due.dayOfMonth}/${due.monthValue}/${due.year}"
        return when {
            d > 1 -> "Vence en $d días ($date)"
            d == 1L -> "Vence mañana ($date)"
            d == 0L -> "Vence hoy ($date)"
            d == -1L -> "Venció ayer ($date)"
            else -> "Venció hace ${-d} días ($date)"
        }
    }
}
