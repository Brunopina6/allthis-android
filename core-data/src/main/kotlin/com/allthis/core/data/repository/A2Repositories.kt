package com.allthis.core.data.repository

import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.Clock
import com.allthis.core.data.model.QrEntry
import com.allthis.core.data.model.QrSource
import com.allthis.core.data.model.ToolTimer
import com.allthis.core.data.model.toEntity
import com.allthis.core.data.model.toModel
import com.allthis.core.database.dao.QrHistoryDao
import com.allthis.core.database.dao.TimerDao
import com.allthis.core.database.entity.QrHistoryEntity
import com.allthis.core.organize.Pomodoro
import com.allthis.core.organize.PomodoroPhase
import com.allthis.core.organize.TimerKind
import com.allthis.core.organize.TimerMath
import com.allthis.core.organize.TimerState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// =====================================================================================================
// NODE-QR · Historial y favoritos de códigos QR (A2)
// =====================================================================================================

class QrHistoryRepository(
    private val dao: QrHistoryDao,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
    /** ¿Guardar los códigos leídos? (Ajuste del usuario; los creados se guardan solo si él lo pide.) */
    private val scansEnabled: suspend () -> Boolean,
) {
    fun observe(): Flow<List<QrEntry>> = dao.observe().map { l -> l.map { it.toModel() } }
    suspend fun all(): List<QrEntry> = dao.all().map { it.toModel() }
    suspend fun get(id: Long): QrEntry? = dao.get(id)?.toModel()

    /**
     * Guarda un código. Si ya estaba (mismo texto y origen) solo sube al principio y conserva favorito y nombre.
     * Devuelve null si es una lectura y el historial está desactivado.
     */
    suspend fun record(raw: String, kind: String, format: String, source: QrSource, label: String = "", isDemo: Boolean = false): Long? {
        if (raw.isBlank()) return null
        if (source == QrSource.SCAN && !isDemo && !scansEnabled()) return null
        val now = clock.now()
        val prev = dao.find(raw, source.name)
        val id = dao.upsert(
            prev?.copy(createdAt = now, updatedAt = now, label = label.ifBlank { prev.label }, kind = kind, format = format)
                ?: QrHistoryEntity(raw = raw, kind = kind, format = format, source = source.name, label = label.trim(), isDemo = isDemo, createdAt = now, updatedAt = now),
        )
        diagnostics.log("NODE-QR", "INFO", "code recorded ($source, $kind)") // nunca el contenido
        return if (prev != null) prev.id else id
    }

    suspend fun setFavorite(id: Long, favorite: Boolean) {
        dao.get(id)?.let { dao.upsert(it.copy(favorite = favorite, updatedAt = clock.now())) }
    }

    suspend fun rename(id: Long, label: String) {
        dao.get(id)?.let { dao.upsert(it.copy(label = label.trim(), updatedAt = clock.now())) }
    }

    suspend fun delete(id: Long) = dao.delete(id)

    /** Vacía el historial y deja los favoritos. Devuelve cuántos se borraron. */
    suspend fun clear(): Int = dao.clearNonFavorites()
}

// =====================================================================================================
// NODE-TMP · Temporizadores y pomodoro (A2)
// El aviso al terminar es una tarea con dueño (ownerModule = timers): la hace sonar el nodo de alarmas,
// también con la app cerrada. Pausar o reiniciar borra esa tarea.
// =====================================================================================================

class TimerRepository(
    private val dao: TimerDao,
    private val tasks: TaskRepository,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
) {
    fun observe(): Flow<List<ToolTimer>> = dao.observe().map { l -> l.map { it.toModel() } }
    suspend fun all(): List<ToolTimer> = dao.all().map { it.toModel() }
    suspend fun get(id: Long): ToolTimer? = dao.get(id)?.toModel()

    private suspend fun put(t: ToolTimer): Long {
        val now = clock.now()
        val created = if (t.id == 0L) now else dao.get(t.id)?.createdAt ?: now
        return dao.upsert(t.toEntity(created, now)).let { if (t.id == 0L) it else t.id }
    }

    /** Crear o editar. Al editar se para y vuelve al principio con la nueva duración. */
    suspend fun save(t: ToolTimer): Long {
        require(t.label.isNotBlank()) { "Ponle un nombre" }
        require(t.kind == TimerKind.POMODORO || t.durationSec in 1..TimerMath.MAX_SECONDS) { "Duración no válida" }
        val prev = if (t.id != 0L) dao.get(t.id)?.toModel() else null
        prev?.taskId?.let { tasks.delete(it) }
        val order = if (t.id == 0L) (dao.all().maxOfOrNull { it.sortOrder } ?: -1) + 1 else t.sortOrder
        return put(t.copy(state = TimerState.IDLE, endsAt = null, remainingSec = null, taskId = null, phase = PomodoroPhase.WORK, round = 1, sortOrder = order))
    }

    suspend fun start(id: Long) {
        val t = get(id) ?: return
        if (t.state == TimerState.RUNNING && !t.isOver(clock.now())) return
        val secs = if (t.state == TimerState.PAUSED) t.remainingSec ?: t.phaseSeconds else t.phaseSeconds
        val endsAt = clock.now() + secs * 1000L
        val (title, notes) = alertText(t)
        val taskId = ownedReminder(tasks, clock, ModuleIds.TIMERS, t.taskId, endsAt, title, notes, t.isDemo)
        put(t.copy(state = TimerState.RUNNING, endsAt = endsAt, remainingSec = null, taskId = taskId))
    }

    suspend fun pause(id: Long) {
        val t = get(id) ?: return
        if (t.state != TimerState.RUNNING) return
        val left = t.remainingAt(clock.now())
        t.taskId?.let { tasks.delete(it) }
        put(if (left <= 0) t.copy(state = TimerState.FINISHED, endsAt = null, taskId = null) else t.copy(state = TimerState.PAUSED, endsAt = null, remainingSec = left, taskId = null))
    }

    /** Suma un minuto a uno en marcha (y mueve su aviso). */
    suspend fun addMinute(id: Long) {
        val t = get(id) ?: return
        if (t.state != TimerState.RUNNING || t.isOver(clock.now())) return
        val endsAt = (t.endsAt ?: clock.now()) + 60_000L
        val (title, notes) = alertText(t)
        val taskId = ownedReminder(tasks, clock, ModuleIds.TIMERS, t.taskId, endsAt, title, notes, t.isDemo)
        put(t.copy(endsAt = endsAt, taskId = taskId))
    }

    /** Vuelve al principio (en pomodoro, a la primera ronda). */
    suspend fun reset(id: Long) {
        val t = get(id) ?: return
        t.taskId?.let { tasks.delete(it) }
        put(t.copy(state = TimerState.IDLE, endsAt = null, remainingSec = null, taskId = null, phase = PomodoroPhase.WORK, round = 1))
    }

    /** Pomodoro: pasa a la fase siguiente y la pone en marcha. */
    suspend fun nextPhase(id: Long) {
        val t = get(id) ?: return
        if (t.kind != TimerKind.POMODORO) return
        t.taskId?.let { tasks.delete(it) }
        val (phase, round) = Pomodoro.next(t.phase, t.round, t.plan)
        put(t.copy(state = TimerState.IDLE, endsAt = null, remainingSec = null, taskId = null, phase = phase, round = round))
        start(id)
    }

    suspend fun delete(id: Long) {
        get(id)?.taskId?.let { tasks.delete(it) }
        dao.delete(id)
    }

    /** «Hecho» en el aviso: el temporizador queda terminado y su tarea se borra (no ensucia Recordatorios). */
    suspend fun onTaskDone(taskId: Long): Boolean {
        val t = dao.byTask(taskId)?.toModel() ?: return false
        put(t.copy(state = TimerState.FINISHED, endsAt = null, taskId = null))
        tasks.delete(taskId)
        diagnostics.log("NODE-TMP", "INFO", "timer done from notification")
        return true
    }

    suspend fun removeDemo() { dao.demo().forEach { delete(it.id) } }

    private fun alertText(t: ToolTimer): Pair<String, String> = if (t.kind == TimerKind.POMODORO) {
        when (t.phase) {
            PomodoroPhase.WORK -> "Pomodoro: toca descansar" to "${t.label} · ronda ${t.round} de ${t.plan.rounds} terminada"
            else -> "Pomodoro: vuelta a concentrarte" to "${t.label} · fin del ${t.phase.label.lowercase()}"
        }
    } else {
        "Temporizador: ${t.label}" to "Ha terminado (${TimerMath.label(t.durationSec)})"
    }
}
