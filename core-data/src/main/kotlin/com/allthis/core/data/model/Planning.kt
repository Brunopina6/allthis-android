package com.allthis.core.data.model

/** Disparo planificado de un aviso (función pura, compartida por alarmas y diagnóstico). */
data class PlannedTrigger(val eventId: Long, val alertId: Long, val cycleIndex: Int, val triggerAt: Long, val mode: AlertMode)

object AlertPlanner {
    /** Tolerancia: avisos que debían saltar hace menos de esto aún se disparan (p. ej. tras reiniciar). */
    const val LATE_TOLERANCE_MS = 10 * 60_000L

    fun plan(event: CountdownEvent, alerts: List<EventAlert>, now: Long): List<PlannedTrigger> {
        if (event.status != EventStatus.ACTIVE || !event.alarmsEnabled) return emptyList()
        val occ = event.occurrenceLocal()
        return alerts.asSequence()
            .filter { it.enabled && it.firedCycle != event.cycleIndex }
            .map { PlannedTrigger(event.id, it.id, event.cycleIndex, it.offset.triggerAt(occ, event.zone).toEpochMilli(), it.mode) }
            .filter { it.triggerAt > now - LATE_TOLERANCE_MS }
            .sortedBy { it.triggerAt }
            .toList()
    }
}
