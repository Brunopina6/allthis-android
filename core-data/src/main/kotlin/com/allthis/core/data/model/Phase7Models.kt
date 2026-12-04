package com.allthis.core.data.model

import com.allthis.core.database.entity.ErrandEntity
import com.allthis.core.database.entity.ErrandLogEntity
import com.allthis.core.database.entity.LastTimeItemEntity
import com.allthis.core.database.entity.LastTimeLogEntity
import com.allthis.core.database.entity.RoutineEntity
import com.allthis.core.database.entity.RoutineRunEntity
import com.allthis.core.database.entity.RoutineStepEntity
import com.allthis.core.organize.ErrandPriority
import com.allthis.core.organize.ErrandStatus
import com.allthis.core.organize.Errands
import com.allthis.core.organize.Every
import com.allthis.core.organize.LastTime
import com.allthis.core.organize.LastTimeState
import com.allthis.core.organize.RoutineKind
import java.time.LocalDate

// =====================================================================================================
// Ampliación A1 (Agenda): «¿Cuándo fue la última vez?», gestiones pendientes y rutinas.
// =====================================================================================================

private fun day(s: String?): LocalDate? = s?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

// ---------------------------------------------------------------------------------------- última vez

data class LastTimeItem(
    val id: Long = 0,
    val title: String,
    val category: String = "",
    val every: Every? = null,
    /** Avisar cuando toque (necesita un periodo). */
    val notify: Boolean = false,
    val reminderTaskId: Long? = null,
    val lastDone: LocalDate? = null,
    val note: String = "",
    val archived: Boolean = false,
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
) {
    fun state(today: LocalDate): LastTimeState = LastTime.state(lastDone, every, today)
    val nextDue: LocalDate? get() = LastTime.nextDue(lastDone, every)
}

data class LastTimeLog(val id: Long = 0, val itemId: Long, val date: LocalDate, val note: String = "")

fun LastTimeItemEntity.toModel() = LastTimeItem(id, title, category, Every.parse(every), notify, reminderTaskId, day(lastDone), note, archived, isDemo, createdAt)
fun LastTimeItem.toEntity(created: Long, now: Long) = LastTimeItemEntity(
    id, title.trim(), category.trim(), every?.key, notify && every != null, reminderTaskId, lastDone?.toString(), note.trim(), archived, isDemo, created, now,
)
fun LastTimeLogEntity.toModel() = LastTimeLog(id, itemId, day(date) ?: LocalDate.now(), note)

// ---------------------------------------------------------------------------------------- gestiones

data class Errand(
    val id: Long = 0,
    val title: String,
    val status: ErrandStatus = ErrandStatus.PENDING,
    val priority: ErrandPriority = ErrandPriority.NORMAL,
    /** Organismo o empresa (Ayuntamiento, Seguridad Social, banco…). */
    val organism: String = "",
    /** Número de expediente o referencia. */
    val fileNumber: String = "",
    /** Persona, teléfono o correo de contacto. */
    val contact: String = "",
    val startDate: LocalDate? = null,
    val deadline: LocalDate? = null,
    val nextAction: String = "",
    val nextActionDate: LocalDate? = null,
    /** Desde cuándo se espera respuesta (se pone sola al presentar o al pasar a «Esperando»). */
    val waitingSince: LocalDate? = null,
    /** Avisar si no hay respuesta en estos días. */
    val responseDays: Int? = null,
    val documentIds: List<Long> = emptyList(),
    val note: String = "",
    val deadlineTaskId: Long? = null,
    val nextActionTaskId: Long? = null,
    val noResponseTaskId: Long? = null,
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    val progress: Float get() = Errands.progress(status)
    val noResponseDate: LocalDate? get() = if (Errands.isWaiting(status)) Errands.noResponseDate(waitingSince, responseDays) else null
}

data class ErrandLog(val id: Long = 0, val errandId: Long, val at: Long, val text: String)

fun ErrandEntity.toModel() = Errand(
    id, title, ErrandStatus.of(status), ErrandPriority.of(priority), organism, fileNumber, contact, day(startDate), day(deadline), nextAction,
    day(nextActionDate), day(waitingSince), responseDays, documentIds.split(',').mapNotNull { it.trim().toLongOrNull() }, note,
    deadlineTaskId, nextActionTaskId, noResponseTaskId, isDemo, createdAt, updatedAt,
)
fun Errand.toEntity(created: Long, now: Long) = ErrandEntity(
    id, title.trim(), status.name, priority.name, organism.trim(), fileNumber.trim(), contact.trim(), startDate?.toString(), deadline?.toString(),
    nextAction.trim(), nextActionDate?.toString(), waitingSince?.toString(), responseDays?.takeIf { it > 0 }, documentIds.distinct().joinToString(","), note.trim(),
    deadlineTaskId, nextActionTaskId, noResponseTaskId, isDemo, created, now,
)
fun ErrandLogEntity.toModel() = ErrandLog(id, errandId, at, text)

// ---------------------------------------------------------------------------------------- rutinas

data class RoutineStep(val id: Long = 0, val routineId: Long = 0, val title: String, val sortOrder: Int = 0)

data class Routine(
    val id: Long = 0,
    val name: String,
    val kind: RoutineKind = RoutineKind.CUSTOM,
    /** Días: bit 0 = lunes … bit 6 = domingo. */
    val days: Int = 127,
    /** Hora como minutos del día. */
    val minute: Int = 540,
    val notify: Boolean = true,
    val persistMinutes: Int? = null,
    val active: Boolean = true,
    val taskId: Long? = null,
    val isDemo: Boolean = false,
    val steps: List<RoutineStep> = emptyList(),
) {
    val timeText: String get() = "%02d:%02d".format(minute / 60, minute % 60)
}

data class RoutineRun(val routineId: Long, val date: LocalDate, val doneSteps: Set<Long>, val completedAt: Long?)

fun RoutineEntity.toModel(steps: List<RoutineStep>) = Routine(id, name, RoutineKind.of(kind), days, minute, notify, persistMinutes, active, taskId, isDemo, steps)
fun Routine.toEntity(created: Long, now: Long) = RoutineEntity(id, name.trim(), kind.name, days, minute.coerceIn(0, 1439), notify, persistMinutes, active, taskId, isDemo, created, now)
fun RoutineStepEntity.toModel() = RoutineStep(id, routineId, title, sortOrder)
fun RoutineRunEntity.toModel() = RoutineRun(routineId, day(date) ?: LocalDate.now(), doneSteps.split(',').mapNotNull { it.trim().toLongOrNull() }.toSet(), completedAt)
