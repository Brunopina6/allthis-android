package com.allthis.core.data.repository

import com.allthis.core.data.Clock
import com.allthis.core.data.ReminderScheduler
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.model.toEntity
import com.allthis.core.data.model.toModel
import com.allthis.core.database.dao.TaskDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** Nodo NODE-REM: tareas y recordatorios. Completar es siempre una acción manual del usuario. */
class TaskRepository(
    private val dao: TaskDao,
    private val scheduler: () -> ReminderScheduler,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
    /** Módulos bloqueados ahora mismo (ver ModuleAccess). */
    private val lockedModules: () -> Flow<Set<String>> = { flowOf(emptySet()) },
) {
    /**
     * Tareas para mostrar: las que pertenecen a un módulo bloqueado (p. ej. la renovación de una suscripción
     * con Finanzas protegido) llegan con el texto oculto. Así Recordatorios, Calendario e Inicio nunca lo revelan.
     */
    fun observeTasks(): Flow<List<TaskItem>> = combine(dao.observeAll(), lockedModules()) { l, locked -> l.map { mask(it.toModel(), locked) } }

    /** Sin ocultar (solo para procesos internos que ya aplican su propia regla). */
    fun observeRawTasks(): Flow<List<TaskItem>> = dao.observeAll().map { l -> l.map { it.toModel() } }
    suspend fun get(id: Long): TaskItem? = dao.get(id)?.toModel()
    suspend fun allRaw(): List<TaskItem> = dao.getAll().map { it.toModel() }
    suspend fun pendingWithNotification(): List<TaskItem> = dao.getPendingWithNotification().map { it.toModel() }

    suspend fun save(task: TaskItem): Long {
        val now = clock.now()
        val prev = if (task.id != 0L) dao.get(task.id) else null
        // Una tarea mostrada con el texto oculto conserva su texto real al guardarse.
        val base = if (task.masked && prev != null) task.copy(title = prev.title, notes = prev.notes, masked = false) else task.copy(masked = false)
        // Nueva hora, reabierta o sin insistencia: la cuenta de repeticiones vuelve a cero.
        val restart = prev == null || prev.dueAt != base.dueAt || prev.done != base.done || base.nagMinutes == null
        val real = if (restart) base.copy(nagCount = 0) else base.copy(nagCount = prev!!.nagCount)
        val id = dao.upsert(real.copy(createdAt = prev?.createdAt ?: now, updatedAt = now).toEntity())
            .let { if (task.id != 0L) task.id else it }
        scheduler().cancelTask(id)
        if (task.notify && !task.done && task.dueAt != null) scheduler().scheduleTask(id)
        diagnostics.log("NODE-REM", "INFO", if (prev == null) "task created #$id" else "task updated #$id")
        return id
    }

    /** Al completar una tarea con dueño (rutina, «toca» de la última vez), su nodo lo registra. */
    @Volatile var onDone: (suspend (Long) -> Unit)? = null

    suspend fun setDone(id: Long, done: Boolean) {
        val now = clock.now()
        dao.setDone(id, done, if (done) now else null, now)
        if (done) scheduler().cancelTask(id) else scheduler().scheduleTask(id)
        if (done) runCatching { onDone?.invoke(id) }
    }

    /** Posponer: mueve la hora del aviso sin completar la tarea. */
    suspend fun snooze(id: Long, minutes: Int) {
        val now = clock.now()
        dao.reschedule(id, now + minutes * 60_000L, now)
        scheduler().scheduleTask(id)
    }

    /** Anota cuántas veces ha insistido ya (lo llama el nodo de alarmas). */
    suspend fun setNagCount(id: Long, count: Int) = dao.setNagCount(id, count)

    /** Pausar la insistencia: sigue avisando a su hora, pero no repite. Reanudar vuelve a programarla. */
    suspend fun setNagPaused(id: Long, paused: Boolean) {
        dao.setNagPaused(id, paused, clock.now())
        scheduler().scheduleTask(id)
    }

    suspend fun delete(id: Long) {
        scheduler().cancelTask(id)
        dao.delete(id)
    }

    companion object {
        const val MASKED_TITLE = "Recordatorio protegido"
        const val MASKED_NOTES = "Desbloquea el módulo para ver el detalle"

        fun mask(t: TaskItem, locked: Set<String>): TaskItem =
            if (t.ownerModule != null && t.ownerModule in locked) t.copy(title = MASKED_TITLE, notes = MASKED_NOTES, masked = true) else t
    }
}
