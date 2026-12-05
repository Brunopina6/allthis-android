package com.allthis.core.data.repository

import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.Clock
import com.allthis.core.data.model.Errand
import com.allthis.core.data.model.ErrandLog
import com.allthis.core.data.model.LastTimeItem
import com.allthis.core.data.model.LastTimeLog
import com.allthis.core.data.model.Routine
import com.allthis.core.data.model.RoutineRun
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.model.TaskKind
import com.allthis.core.data.model.toEntity
import com.allthis.core.data.model.toModel
import com.allthis.core.database.dao.ErrandDao
import com.allthis.core.database.dao.LastTimeDao
import com.allthis.core.database.dao.RoutineDao
import com.allthis.core.database.entity.ErrandLogEntity
import com.allthis.core.database.entity.LastTimeLogEntity
import com.allthis.core.database.entity.RoutineRunEntity
import com.allthis.core.database.entity.RoutineStepEntity
import com.allthis.core.organize.ErrandStatus
import com.allthis.core.organize.Errands
import com.allthis.core.organize.Routines
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

private fun zone() = ZoneId.systemDefault()
private fun Long.toLocalDate(): LocalDate = Instant.ofEpochMilli(this).atZone(zone()).toLocalDate()
private fun LocalDate.at(hour: Int): Long = atTime(LocalTime.of(hour, 0)).atZone(zone()).toInstant().toEpochMilli()
private fun LocalDateTime.millis(): Long = atZone(zone()).toInstant().toEpochMilli()

/** Aviso con dueño (se oculta si el módulo está protegido). Null si ya no hace falta: borra el anterior. */
internal suspend fun ownedReminder(
    tasks: TaskRepository, clock: Clock, owner: String, existing: Long?, dueAt: Long?, title: String, notes: String, demo: Boolean,
): Long? {
    if (dueAt == null) { existing?.let { tasks.delete(it) }; return null }
    val prev = existing?.let { tasks.get(it) }
    return tasks.save((prev ?: TaskItem(title = "", kind = TaskKind.REMINDER)).copy(
        title = title, notes = notes, dueAt = dueAt, hasTime = true, notify = dueAt > clock.now(), done = false,
        ownerModule = owner, isDemo = demo, masked = false,
    ))
}

// =====================================================================================================
// NODE-ULT · ¿Cuándo fue la última vez?
// =====================================================================================================

class LastTimeRepository(
    private val dao: LastTimeDao,
    private val tasks: TaskRepository,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
) {
    fun observeItems(): Flow<List<LastTimeItem>> = dao.observeItems().map { l -> l.map { it.toModel() } }
    fun observeLogs(itemId: Long): Flow<List<LastTimeLog>> = dao.observeLogs(itemId).map { l -> l.map { it.toModel() } }
    suspend fun items(): List<LastTimeItem> = dao.items().map { it.toModel() }
    suspend fun get(id: Long): LastTimeItem? = dao.item(id)?.toModel()

    suspend fun save(item: LastTimeItem): Long {
        val now = clock.now()
        val prev = if (item.id != 0L) dao.item(item.id) else null
        val id = dao.upsertItem(item.toEntity(prev?.createdAt ?: now, now)).let { if (item.id != 0L) item.id else it }
        sync(id)
        diagnostics.log("NODE-ULT", "INFO", if (prev == null) "item created #$id" else "item updated #$id")
        return id
    }

    /** Lo he hecho (hoy u otro día). Es siempre una acción del usuario. */
    suspend fun log(itemId: Long, date: LocalDate = clock.now().toLocalDate(), note: String = ""): Long {
        dao.item(itemId) ?: return 0
        val id = dao.upsertLog(LastTimeLogEntity(itemId = itemId, date = date.toString(), note = note.trim(), createdAt = clock.now()))
        sync(itemId)
        diagnostics.log("NODE-ULT", "INFO", "logged item #$itemId")
        return id
    }

    suspend fun deleteLog(logId: Long, itemId: Long) {
        dao.deleteLog(logId)
        sync(itemId)
    }

    suspend fun delete(id: Long) {
        dao.item(id)?.reminderTaskId?.let { tasks.delete(it) }
        dao.deleteItem(id)
        diagnostics.log("NODE-ULT", "INFO", "item deleted #$id")
    }

    /** «Hecho» en el aviso de «toca» = lo he hecho hoy. */
    suspend fun onTaskDone(taskId: Long): Boolean {
        val item = dao.items().firstOrNull { it.reminderTaskId == taskId } ?: return false
        log(item.id)
        return true
    }

    /** Recalcula la última vez a partir del historial y el aviso de la próxima (a las 10:00 del día que toca). */
    private suspend fun sync(id: Long) {
        val e = dao.item(id) ?: return
        val last = dao.logs(id).maxOfOrNull { it.date }
        val item = e.toModel().copy(lastDone = last?.let { LocalDate.parse(it) })
        val due = if (item.notify && !item.archived) item.nextDue?.at(10) else null
        val task = ownedReminder(tasks, clock, ModuleIds.LASTTIME, e.reminderTaskId, due, "Toca: ${item.title}", "Última vez: ${item.lastDone ?: "nunca"}", e.isDemo)
        dao.upsertItem(e.copy(lastDone = last, reminderTaskId = task))
    }

    suspend fun removeDemo() = dao.demoIds().forEach { delete(it) }
}

// =====================================================================================================
// NODE-GES · Gestiones pendientes
// =====================================================================================================

class ErrandRepository(
    private val dao: ErrandDao,
    private val tasks: TaskRepository,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
) {
    fun observe(): Flow<List<Errand>> = dao.observeErrands().map { l ->
        l.map { it.toModel() }.sortedBy { Errands.sortKey(it.status, it.priority, it.deadline) }
    }
    fun observeLogs(id: Long): Flow<List<ErrandLog>> = dao.observeLogs(id).map { l -> l.map { it.toModel() } }
    suspend fun all(): List<Errand> = dao.all().map { it.toModel() }
    suspend fun get(id: Long): Errand? = dao.get(id)?.toModel()

    suspend fun save(input: Errand): Long {
        val now = clock.now()
        val today = now.toLocalDate()
        val prev = if (input.id != 0L) dao.get(input.id)?.toModel() else null
        // Al presentar o pasar a esperar, empieza a contar el plazo de respuesta (si no se había puesto).
        var e = input
        if (Errands.isWaiting(e.status) && e.waitingSince == null) e = e.copy(waitingSince = today)
        if (e.startDate == null) e = e.copy(startDate = prev?.startDate ?: today)
        val id = dao.upsert(e.toEntity(prev?.createdAt ?: now, now)).let { if (input.id != 0L) input.id else it }
        if (prev == null) addLog(id, "Creada · ${e.status.label}")
        else if (prev.status != e.status) addLog(id, "Estado: ${prev.status.label} → ${e.status.label}")
        syncReminders(id)
        diagnostics.log("NODE-GES", "INFO", if (prev == null) "errand created #$id" else "errand updated #$id")
        return id
    }

    suspend fun setStatus(id: Long, status: ErrandStatus) {
        val e = get(id) ?: return
        // Pasar de nuevo a esperar reinicia la cuenta de días sin respuesta.
        val waiting = if (Errands.isWaiting(status) && !Errands.isWaiting(e.status)) null else e.waitingSince
        save(e.copy(status = status, waitingSince = waiting))
    }

    suspend fun addLog(id: Long, text: String) {
        if (text.isBlank()) return
        dao.upsertLog(ErrandLogEntity(errandId = id, at = clock.now(), text = text.trim()))
    }

    suspend fun delete(id: Long) {
        dao.get(id)?.let { e -> listOfNotNull(e.deadlineTaskId, e.nextActionTaskId, e.noResponseTaskId).forEach { tasks.delete(it) } }
        dao.delete(id)
        diagnostics.log("NODE-GES", "INFO", "errand deleted #$id")
    }

    /**
     * Avisos de una gestión abierta: plazo límite (3 días antes, o el mismo día si queda menos), próxima acción
     * y «sin respuesta» cuando pasan los días de margen. Una gestión cerrada no avisa.
     */
    private suspend fun syncReminders(id: Long) {
        val ent = dao.get(id) ?: return
        val e = ent.toModel()
        val today = clock.now().toLocalDate()
        val open = e.status.open
        val deadlineAt = e.deadline?.takeIf { open }?.let { d -> maxOf(d.minusDays(3), today).at(9) }
        val nextAt = e.nextActionDate?.takeIf { open && e.nextAction.isNotBlank() }?.at(9)
        val noResp = e.noResponseDate?.takeIf { open }?.at(9)
        val where = e.organism.ifBlank { null }
        val t1 = ownedReminder(tasks, clock, ModuleIds.ERRANDS, e.deadlineTaskId, deadlineAt, "Plazo: ${e.title}",
            "Límite el ${e.deadline}" + (where?.let { " · $it" } ?: ""), e.isDemo)
        val t2 = ownedReminder(tasks, clock, ModuleIds.ERRANDS, e.nextActionTaskId, nextAt, "Gestión: ${e.nextAction}", e.title, e.isDemo)
        val t3 = ownedReminder(tasks, clock, ModuleIds.ERRANDS, e.noResponseTaskId, noResp, "Sin respuesta: ${e.title}",
            "Esperando desde el ${e.waitingSince}" + (where?.let { " · $it" } ?: "") + ". Quizá toque reclamar.", e.isDemo)
        dao.upsert(ent.copy(deadlineTaskId = t1, nextActionTaskId = t2, noResponseTaskId = t3))
    }

    suspend fun removeDemo() = dao.demoIds().forEach { delete(it) }
}

// =====================================================================================================
// NODE-RUT · Rutinas
// =====================================================================================================

class RoutineRepository(
    private val dao: RoutineDao,
    private val tasks: TaskRepository,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
) {
    fun observeRoutines(): Flow<List<Routine>> = combine(dao.observeRoutines(), dao.observeSteps()) { rs, steps ->
        val byRoutine = steps.groupBy { it.routineId }
        rs.map { r -> r.toModel(byRoutine[r.id].orEmpty().map { it.toModel() }) }
    }

    fun observeRuns(date: LocalDate): Flow<Map<Long, RoutineRun>> = dao.observeRuns(date.toString()).map { l -> l.associate { it.routineId to it.toModel() } }

    suspend fun get(id: Long): Routine? = dao.get(id)?.let { it.toModel(dao.steps(id).map { s -> s.toModel() }) }
    suspend fun all(): List<Routine> = dao.all().map { it.toModel(dao.steps(it.id).map { s -> s.toModel() }) }

    suspend fun save(r: Routine): Long {
        val now = clock.now()
        val prev = if (r.id != 0L) dao.get(r.id) else null
        val id = dao.upsert(r.copy(taskId = prev?.taskId).toEntity(prev?.createdAt ?: now, now)).let { if (r.id != 0L) r.id else it }
        val keep = r.steps.filter { it.title.isNotBlank() }.mapIndexed { i, s ->
            dao.upsertStep(RoutineStepEntity(id = s.id, routineId = id, title = s.title.trim(), sortOrder = i)).let { if (s.id != 0L) s.id else it }
        }
        dao.deleteStepsExcept(id, keep.ifEmpty { listOf(-1L) })
        refresh(id)
        diagnostics.log("NODE-RUT", "INFO", if (prev == null) "routine created #$id steps=${keep.size}" else "routine updated #$id")
        return id
    }

    suspend fun delete(id: Long) {
        dao.get(id)?.taskId?.let { tasks.delete(it) }
        dao.delete(id)
    }

    /** Marca o desmarca un paso de hoy. Al completar todos, la rutina de hoy queda hecha y se programa la siguiente. */
    suspend fun toggleStep(routineId: Long, stepId: Long, date: LocalDate = clock.now().toLocalDate()) {
        val steps = dao.steps(routineId).map { it.id }.toSet()
        val run = dao.run(routineId, date.toString())?.toModel()
        val done = (run?.doneSteps.orEmpty().let { if (stepId in it) it - stepId else it + stepId }) intersect steps
        val complete = steps.isNotEmpty() && done.containsAll(steps)
        dao.upsertRun(RoutineRunEntity(routineId, date.toString(), done.joinToString(","), if (complete) run?.completedAt ?: clock.now() else null))
        if (complete) finishTask(routineId, date)
    }

    /** Completar la rutina entera de un día (también desde «Hecho» en el aviso). */
    suspend fun complete(routineId: Long, date: LocalDate = clock.now().toLocalDate()) {
        val steps = dao.steps(routineId).map { it.id }
        dao.upsertRun(RoutineRunEntity(routineId, date.toString(), steps.joinToString(","), dao.run(routineId, date.toString())?.completedAt ?: clock.now()))
        finishTask(routineId, date)
    }

    /** «Hecho» en el aviso de una rutina. */
    suspend fun onTaskDone(taskId: Long): Boolean {
        val r = dao.byTask(taskId) ?: return false
        val day = tasks.get(taskId)?.dueAt?.toLocalDate() ?: clock.now().toLocalDate()
        complete(r.id, day)
        return true
    }

    private suspend fun finishTask(routineId: Long, date: LocalDate) {
        val r = dao.get(routineId) ?: return
        val t = r.taskId?.let { tasks.get(it) }
        if (t != null && !t.done && t.dueAt?.toLocalDate() == date) tasks.setDone(t.id, true)
        refresh(routineId)
    }

    /**
     * Aviso de la próxima vez. Si el de hoy ya pasó y la rutina no está hecha, se mantiene (y sigue insistiendo si se pidió)
     * hasta el final del día; después se programa la siguiente.
     */
    suspend fun refresh(id: Long) {
        val r = dao.get(id) ?: return
        val now = clock.now()
        val nowDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone())
        val existing = r.taskId?.let { tasks.get(it) }
        if (!r.active || !r.notify) {
            existing?.let { tasks.delete(it.id) }
            if (r.taskId != null) dao.upsert(r.copy(taskId = null))
            return
        }
        val today = nowDt.toLocalDate()
        if (existing != null && !existing.done && existing.dueAt != null && existing.dueAt.toLocalDate() == today && existing.dueAt <= now &&
            dao.run(id, today.toString())?.completedAt == null
        ) return // el de hoy sigue pendiente
        val next = Routines.next(r.days, r.minute, nowDt) ?: run {
            existing?.let { tasks.delete(it.id) }
            dao.upsert(r.copy(taskId = null))
            return
        }
        val stepCount = dao.steps(id).size
        val taskId = tasks.save((existing ?: TaskItem(title = "", kind = TaskKind.REMINDER)).copy(
            title = "Rutina: ${r.name}", notes = if (stepCount == 0) "" else "$stepCount pasos", dueAt = next.millis(), hasTime = true,
            notify = true, done = false, doneAt = null, ownerModule = ModuleIds.ROUTINES, isDemo = r.isDemo, masked = false,
            nagMinutes = r.persistMinutes, nagMax = 6,
        ))
        if (taskId != r.taskId) dao.upsert(r.copy(taskId = taskId))
    }

    suspend fun refreshAll() = dao.all().forEach { runCatching { refresh(it.id) } }

    /** Días completados en los últimos [days] días (para la racha). */
    suspend fun completedSince(days: Int): Map<Long, Int> {
        val from = clock.now().toLocalDate().minusDays(days.toLong() - 1)
        return dao.runsSince(from.toString()).filter { it.completedAt != null }.groupingBy { it.routineId }.eachCount()
    }

    suspend fun removeDemo() = dao.demoIds().forEach { delete(it) }
}
