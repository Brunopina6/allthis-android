package com.allthis.core.data.repository

import com.allthis.core.common.time.CyclePolicy
import com.allthis.core.common.time.Recurrence
import com.allthis.core.data.Clock
import com.allthis.core.data.ReminderScheduler
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.EventAlert
import com.allthis.core.data.model.EventStatus
import com.allthis.core.data.model.toEntity
import com.allthis.core.data.model.toModel
import com.allthis.core.database.dao.EventDao
import com.allthis.core.database.entity.EventCycleEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.time.Instant

data class EventCycle(val cycleIndex: Int, val targetAt: Long, val closedAt: Long, val reason: String)

/**
 * Nodo NODE-CNT. Fuente única de verdad de los acontecimientos y su ciclo de vida.
 * Todas las transiciones de ciclo pasan por [CyclePolicy] (lógica pura y probada).
 */
class EventRepository(
    private val dao: EventDao,
    private val scheduler: () -> ReminderScheduler,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
) {
    private val cycleMutex = Mutex()

    fun observeEvents(): Flow<List<CountdownEvent>> = dao.observeAll().map { list -> list.map { it.toModel() } }
    fun observeEvent(id: Long): Flow<CountdownEvent?> = dao.observe(id).map { it?.toModel() }
    fun observeAlerts(eventId: Long): Flow<List<EventAlert>> = dao.observeAlerts(eventId).map { l -> l.map { it.toModel() } }
    fun observeCycles(eventId: Long): Flow<List<EventCycle>> =
        dao.observeCycles(eventId).map { l -> l.map { EventCycle(it.cycleIndex, it.targetAt, it.closedAt, it.reason) } }

    suspend fun get(id: Long): CountdownEvent? = dao.get(id)?.toModel()
    suspend fun getAlerts(eventId: Long): List<EventAlert> = dao.getAlerts(eventId).map { it.toModel() }
    suspend fun getAlert(alertId: Long): EventAlert? = dao.getAlert(alertId)?.toModel()
    suspend fun getActive(): List<CountdownEvent> = dao.getActive().map { it.toModel() }

    /**
     * Crea o actualiza un acontecimiento. Si cambian fecha o repetición se recalcula el ciclo
     * a partir del ancla; si no, se conserva el ciclo actual (no se «vacía» la cápsula al editar el título).
     */
    suspend fun save(event: CountdownEvent, alerts: List<EventAlert>): Long {
        val now = clock.now()
        val previous = if (event.id != 0L) dao.get(event.id)?.toModel() else null
        val timingChanged = previous == null || previous.anchor != event.anchor || previous.zone != event.zone ||
            previous.recurrence != event.recurrence || previous.startAt != event.startAt || previous.status != event.status
        val timed = if (timingChanged) computeInitialCycle(event, now) else event.copy(
            cycleIndex = previous!!.cycleIndex, startAt = previous.startAt, targetAt = previous.targetAt,
        )
        val toSave = timed.copy(
            createdAt = previous?.createdAt ?: now,
            updatedAt = now,
            completedAt = if (timed.status == EventStatus.ACTIVE) null else timed.completedAt,
        )
        val oldAlertIds = previous?.let { dao.getAlerts(it.id).map { a -> a.id } } ?: emptyList()
        if (previous != null) scheduler().cancelEvent(previous.id, oldAlertIds)
        val id = dao.upsert(toSave.toEntity()).let { if (event.id != 0L) event.id else it }
        dao.replaceAlerts(id, alerts.map { it.copy(eventId = id, firedCycle = null).toEntity() })
        scheduler().scheduleEvent(id)
        diagnostics.log("NODE-CNT", "INFO", if (previous == null) "event created #$id" else "event updated #$id")
        return id
    }

    internal fun computeInitialCycle(event: CountdownEvent, now: Long): CountdownEvent {
        val r = event.recurrence
        val first = r.occurrenceInstant(event.anchor, 0, event.zone).toEpochMilli()
        if (!r.isRecurring || first > now) {
            val start = event.startAt.takeIf { it in 1 until first } ?: minOf(now, first)
            return event.copy(cycleIndex = 0, startAt = start, targetAt = first, status = EventStatus.ACTIVE)
        }
        val idx = r.nextCycleIndexAfter(event.anchor, 0, Instant.ofEpochMilli(now), event.zone)
        return event.copy(
            cycleIndex = idx,
            startAt = r.occurrenceInstant(event.anchor, idx - 1, event.zone).toEpochMilli(),
            targetAt = r.occurrenceInstant(event.anchor, idx, event.zone).toEpochMilli(),
            status = EventStatus.ACTIVE,
        )
    }

    suspend fun delete(id: Long) {
        val e = dao.get(id) ?: return
        scheduler().cancelEvent(id, dao.getAlerts(id).map { it.id })
        e.photoPath?.let { runCatching { File(it).delete() } }
        dao.delete(id)
        diagnostics.log("NODE-CNT", "INFO", "event deleted #$id")
    }

    suspend fun setPinned(id: Long, pinned: Boolean) {
        val e = dao.get(id) ?: return
        dao.upsert(e.copy(pinned = pinned, updatedAt = clock.now()))
    }

    /** «Desactivar futuras alarmas»: el acontecimiento y su recurrencia siguen funcionando. */
    suspend fun setAlarmsEnabled(id: Long, enabled: Boolean) {
        val e = dao.get(id) ?: return
        dao.upsert(e.copy(alarmsEnabled = enabled, updatedAt = clock.now()))
        if (enabled) scheduler().scheduleEvent(id) else scheduler().cancelEvent(id, dao.getAlerts(id).map { it.id })
    }

    /** «Desactivar repetición»: el ciclo actual se conserva como acontecimiento único. */
    suspend fun disableRecurrence(id: Long) {
        val e = dao.get(id)?.toModel() ?: return
        val single = e.copy(anchor = e.occurrenceLocal(), recurrence = Recurrence.None, cycleIndex = 0, updatedAt = clock.now())
        dao.upsert(single.toEntity())
        scheduler().scheduleEvent(id)
    }

    /** Reactiva un acontecimiento completado (p. ej. tras cambiar su fecha). */
    suspend fun reactivate(id: Long) {
        val e = dao.get(id)?.toModel() ?: return
        save(e.copy(status = EventStatus.ACTIVE), getAlerts(id))
    }

    suspend fun markAlertFired(alertId: Long, cycleIndex: Int) = dao.markFired(alertId, cycleIndex)

    /** El usuario DETIENE la alarma: si el objetivo ya se alcanzó, se cierra el ciclo inmediatamente. */
    suspend fun stopAlarm(eventId: Long): CyclePolicy.Decision = cycleMutex.withLock {
        val e = dao.get(eventId)?.toModel() ?: return CyclePolicy.Decision.Keep
        applyDecision(e, decide(e, userStopped = true), "STOPPED")
    }

    /** Avanza todos los ciclos vencidos (arranque, reinicio, mantenimiento periódico). Idempotente. */
    suspend fun processDueCycles(): Int = cycleMutex.withLock {
        var changed = 0
        for (e in dao.getActive().map { it.toModel() }) {
            val d = decide(e, userStopped = false)
            if (d != CyclePolicy.Decision.Keep) {
                applyDecision(e, d, "AUTO"); changed++
            }
        }
        changed
    }

    private fun decide(e: CountdownEvent, userStopped: Boolean): CyclePolicy.Decision {
        if (e.status != EventStatus.ACTIVE) return CyclePolicy.Decision.Keep
        return CyclePolicy.decide(e.anchor, e.zone, e.recurrence, e.cycleIndex, e.targetAt, Instant.ofEpochMilli(clock.now()), userStopped)
    }

    private suspend fun applyDecision(e: CountdownEvent, d: CyclePolicy.Decision, reason: String): CyclePolicy.Decision {
        val now = clock.now()
        when (d) {
            CyclePolicy.Decision.Keep -> Unit
            CyclePolicy.Decision.Complete -> {
                dao.insertCycle(EventCycleEntity(eventId = e.id, cycleIndex = e.cycleIndex, targetAt = e.targetAt, closedAt = now, reason = "COMPLETED"))
                dao.upsert(e.copy(status = EventStatus.COMPLETED, completedAt = now, updatedAt = now).toEntity())
                scheduler().cancelEvent(e.id, dao.getAlerts(e.id).map { it.id })
                diagnostics.log("NODE-CNT", "INFO", "event #${e.id} completed ($reason)")
            }
            is CyclePolicy.Decision.Advance -> {
                dao.insertCycle(EventCycleEntity(eventId = e.id, cycleIndex = e.cycleIndex, targetAt = e.targetAt, closedAt = now, reason = reason))
                dao.upsert(
                    e.copy(
                        cycleIndex = d.newCycleIndex, startAt = d.newStart.toEpochMilli(),
                        targetAt = d.newTarget.toEpochMilli(), updatedAt = now,
                    ).toEntity(),
                )
                scheduler().scheduleEvent(e.id)
                diagnostics.log("NODE-CNT", "INFO", "event #${e.id} advanced to cycle ${d.newCycleIndex} ($reason)")
            }
        }
        return d
    }
}
