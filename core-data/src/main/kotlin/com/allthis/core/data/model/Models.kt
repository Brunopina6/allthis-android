package com.allthis.core.data.model

import com.allthis.core.common.time.AlertOffset
import com.allthis.core.common.time.CountdownMath
import com.allthis.core.common.time.OffsetUnit
import com.allthis.core.common.time.Recurrence
import com.allthis.core.common.time.RecurrenceType
import com.allthis.core.database.entity.EventAlertEntity
import com.allthis.core.database.entity.EventEntity
import com.allthis.core.database.entity.NoteEntity
import com.allthis.core.database.entity.TaskEntity
import java.time.LocalDateTime
import java.time.ZoneId

enum class EventStatus { ACTIVE, COMPLETED }
enum class AlertMode { NOTIFICATION, ALARM }

data class CountdownEvent(
    val id: Long = 0,
    val title: String,
    val description: String = "",
    val iconKey: String = "event",
    val colorKey: String = "sage",
    val category: String = "",
    val photoPath: String? = null,
    val anchor: LocalDateTime,
    val zone: ZoneId,
    val recurrence: Recurrence = Recurrence.None,
    val cycleIndex: Int = 0,
    val startAt: Long,
    val targetAt: Long = 0,
    val status: EventStatus = EventStatus.ACTIVE,
    val pinned: Boolean = false,
    val alarmsEnabled: Boolean = true,
    val showSeconds: Boolean = false,
    val completedAt: Long? = null,
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    fun progress(now: Long): Float = CountdownMath.progress(targetAt, now)
    fun occurrenceLocal(): LocalDateTime = recurrence.occurrence(anchor, cycleIndex)
    val isRecurring: Boolean get() = recurrence.isRecurring
}

data class EventAlert(
    val id: Long = 0,
    val eventId: Long = 0,
    val offset: AlertOffset,
    val mode: AlertMode = AlertMode.NOTIFICATION,
    val vibrate: Boolean = true,
    val soundUri: String? = null,
    val enabled: Boolean = true,
    val firedCycle: Int? = null,
)

enum class TaskKind { TASK, REMINDER }

data class TaskItem(
    val id: Long = 0,
    val title: String,
    val notes: String = "",
    val kind: TaskKind = TaskKind.TASK,
    val dueAt: Long? = null,
    val hasTime: Boolean = false,
    val priority: Int = 0,
    val notify: Boolean = false,
    val done: Boolean = false,
    val doneAt: Long? = null,
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    /** Módulo dueño (p. ej. Finanzas para la renovación de una suscripción). */
    val ownerModule: String? = null,
    /** Recordatorio por ubicación: lugar y momento (al llegar / al salir). */
    val placeId: Long? = null,
    val placeTrigger: PlaceTrigger? = null,
    val placeFiredAt: Long? = null,
    /** true si el texto está oculto porque su módulo dueño está bloqueado. Nunca se guarda así. */
    val masked: Boolean = false,
    /** v7: insistir cada N minutos hasta completarla (null = un solo aviso). */
    val nagMinutes: Int? = null,
    val nagMax: Int = 12,
    val nagEscalate: Boolean = false,
    val nagCount: Int = 0,
    val nagPaused: Boolean = false,
) {
    val persistent: Boolean get() = nagMinutes != null
}

enum class PlaceTrigger(val label: String) { ARRIVE("Al llegar"), LEAVE("Al salir") }

data class Note(
    val id: Long = 0,
    val title: String,
    val body: String = "",
    val colorKey: String = "sage",
    val tags: List<String> = emptyList(),
    val folder: String = "",
    val pinned: Boolean = false,
    val favorite: Boolean = false,
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

// ---------- Mapeadores ----------

fun EventEntity.toModel(): CountdownEvent = CountdownEvent(
    id = id, title = title, description = description, iconKey = iconKey, colorKey = colorKey,
    category = category, photoPath = photoPath,
    anchor = runCatching { LocalDateTime.parse(anchorLocal) }.getOrElse { LocalDateTime.now() },
    zone = runCatching { ZoneId.of(zoneId) }.getOrElse { ZoneId.systemDefault() },
    recurrence = Recurrence(runCatching { RecurrenceType.valueOf(recurrenceType) }.getOrElse { RecurrenceType.NONE }, recurrenceInterval),
    cycleIndex = cycleIndex, startAt = startAt, targetAt = targetAt,
    status = runCatching { EventStatus.valueOf(status) }.getOrElse { EventStatus.ACTIVE },
    pinned = pinned, alarmsEnabled = alarmsEnabled, showSeconds = showSeconds, completedAt = completedAt,
    isDemo = isDemo, createdAt = createdAt, updatedAt = updatedAt,
)

fun CountdownEvent.toEntity(): EventEntity = EventEntity(
    id = id, title = title, description = description, iconKey = iconKey, colorKey = colorKey,
    category = category, photoPath = photoPath, anchorLocal = anchor.toString(), zoneId = zone.id,
    recurrenceType = recurrence.type.name, recurrenceInterval = recurrence.interval,
    cycleIndex = cycleIndex, startAt = startAt, targetAt = targetAt, status = status.name,
    pinned = pinned, alarmsEnabled = alarmsEnabled, showSeconds = showSeconds, completedAt = completedAt,
    isDemo = isDemo, createdAt = createdAt, updatedAt = updatedAt,
)

fun EventAlertEntity.toModel(): EventAlert = EventAlert(
    id = id, eventId = eventId,
    offset = AlertOffset(amount, runCatching { OffsetUnit.valueOf(unit) }.getOrElse { OffsetUnit.MINUTES }, timeOfDayMinutes),
    mode = runCatching { AlertMode.valueOf(mode) }.getOrElse { AlertMode.NOTIFICATION },
    vibrate = vibrate, soundUri = soundUri, enabled = enabled, firedCycle = firedCycle,
)

fun EventAlert.toEntity(): EventAlertEntity = EventAlertEntity(
    id = id, eventId = eventId, amount = offset.amount, unit = offset.unit.name,
    timeOfDayMinutes = offset.timeOfDayMinutes, mode = mode.name, vibrate = vibrate,
    soundUri = soundUri, enabled = enabled, firedCycle = firedCycle,
)

fun TaskEntity.toModel() = TaskItem(
    id, title, notes, runCatching { TaskKind.valueOf(kind) }.getOrElse { TaskKind.TASK },
    dueAt, hasTime, priority, notify, done, doneAt, isDemo, createdAt, updatedAt,
    ownerModule, placeId, placeTrigger?.let { runCatching { PlaceTrigger.valueOf(it) }.getOrNull() }, placeFiredAt,
    nagMinutes = nagMinutes, nagMax = nagMax, nagEscalate = nagEscalate, nagCount = nagCount, nagPaused = nagPaused,
)

fun TaskItem.toEntity() = TaskEntity(
    id = id, title = title, notes = notes, kind = kind.name, dueAt = dueAt, hasTime = hasTime,
    priority = priority, notify = notify, done = done, doneAt = doneAt, isDemo = isDemo,
    createdAt = createdAt, updatedAt = updatedAt,
    ownerModule = ownerModule, placeId = placeId, placeTrigger = placeTrigger?.name, placeFiredAt = placeFiredAt,
    nagMinutes = nagMinutes, nagMax = nagMax, nagEscalate = nagEscalate, nagCount = nagCount, nagPaused = nagPaused,
)

fun NoteEntity.toModel() = Note(
    id, title, body, colorKey, tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }, folder,
    pinned, favorite, isDemo, createdAt, updatedAt,
)

fun Note.toEntity() = NoteEntity(
    id = id, title = title, body = body, colorKey = colorKey, tags = tags.joinToString(","), folder = folder.trim(),
    pinned = pinned, favorite = favorite, isDemo = isDemo, createdAt = createdAt, updatedAt = updatedAt,
)
