package com.allthis.core.common.time

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Política de ciclos de un acontecimiento.
 *
 * - Al llegar al objetivo la cápsula queda al 100 % y se celebra.
 * - Si el usuario DETIENE la alarma del momento exacto, el ciclo avanza inmediatamente.
 * - Si nadie atiende la alarma (o está desactivada), el ciclo avanza solo tras [GRACE_MS],
 *   para que la recurrencia nunca quede bloqueada.
 * - POSPONER no avanza el ciclo.
 * - Un acontecimiento único pasa a COMPLETADO y se conserva su registro.
 */
object CyclePolicy {
    const val GRACE_MS: Long = 24L * 60 * 60 * 1000

    sealed interface Decision {
        data object Keep : Decision
        data object Complete : Decision
        data class Advance(val newCycleIndex: Int, val newStart: Instant, val newTarget: Instant) : Decision
    }

    fun decide(
        anchor: LocalDateTime,
        zone: ZoneId,
        recurrence: Recurrence,
        cycleIndex: Int,
        targetEpochMs: Long,
        now: Instant,
        userStopped: Boolean,
    ): Decision {
        val reached = now.toEpochMilli() >= targetEpochMs
        if (!reached) return Decision.Keep
        val graceOver = now.toEpochMilli() >= targetEpochMs + GRACE_MS
        if (!userStopped && !graceOver) return Decision.Keep
        if (!recurrence.isRecurring) return Decision.Complete
        val next = recurrence.nextCycleIndexAfter(anchor, cycleIndex, now, zone)
        val start = recurrence.occurrenceInstant(anchor, next - 1, zone)
        val target = recurrence.occurrenceInstant(anchor, next, zone)
        return Decision.Advance(next, start, target)
    }
}
