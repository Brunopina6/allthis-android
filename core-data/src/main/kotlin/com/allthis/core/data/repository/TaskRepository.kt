package com.allthis.core.data.repository

import com.allthis.core.data.Clock
import com.allthis.core.data.ReminderScheduler
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.model.toEntity
import com.allthis.core.data.model.toModel
import com.allthis.core.database.dao.TaskDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Nodo NODE-REM: tareas y recordatorios. Completar es siempre una acción manual del usuario. */
class TaskRepository(
    private val dao: TaskDao,
    private val scheduler: () -> ReminderScheduler,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
) {
    fun observeTasks(): Flow<List<TaskItem>> = dao.observeAll().map { l -> l.map { it.toModel() } }
    suspend fun get(id: Long): TaskItem? = dao.get(id)?.toModel()
    suspend fun pendingWithNotification(): List<TaskItem> = dao.getPendingWithNotification().map { it.toModel() }

    suspend fun save(task: TaskItem): Long {
        val now = clock.now()
        val prev = if (task.id != 0L) dao.get(task.id) else null
        val id = dao.upsert(task.copy(createdAt = prev?.createdAt ?: now, updatedAt = now).toEntity())
            .let { if (task.id != 0L) task.id else it }
        scheduler().cancelTask(id)
        if (task.notify && !task.done && task.dueAt != null) scheduler().scheduleTask(id)
        diagnostics.log("NODE-REM", "INFO", if (prev == null) "task created #$id" else "task updated #$id")
        return id
    }

    suspend fun setDone(id: Long, done: Boolean) {
        val now = clock.now()
        dao.setDone(id, done, if (done) now else null, now)
        if (done) scheduler().cancelTask(id) else scheduler().scheduleTask(id)
    }

    /** Posponer: mueve la hora del aviso sin completar la tarea. */
    suspend fun snooze(id: Long, minutes: Int) {
        val now = clock.now()
        dao.reschedule(id, now + minutes * 60_000L, now)
        scheduler().scheduleTask(id)
    }

    suspend fun delete(id: Long) {
        scheduler().cancelTask(id)
        dao.delete(id)
    }
}
