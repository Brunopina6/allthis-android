package com.allthis.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Acontecimiento con cuenta atrás. Las fechas se guardan como epoch millis + ancla local + zona. */
@Entity(tableName = "events", indices = [Index("status"), Index("targetAt")])
data class EventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val description: String = "",
    val iconKey: String = "event",
    val colorKey: String = "sage",
    val category: String = "",
    val photoPath: String? = null,
    /** Fecha/hora local original del acontecimiento (ISO-8601 sin zona). */
    val anchorLocal: String,
    val zoneId: String,
    val recurrenceType: String = "NONE",
    val recurrenceInterval: Int = 1,
    val cycleIndex: Int = 0,
    val startAt: Long,
    val targetAt: Long,
    val status: String = "ACTIVE",
    val pinned: Boolean = false,
    val alarmsEnabled: Boolean = true,
    val showSeconds: Boolean = false,
    val completedAt: Long? = null,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "event_alerts",
    foreignKeys = [ForeignKey(entity = EventEntity::class, parentColumns = ["id"], childColumns = ["eventId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("eventId")],
)
data class EventAlertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val eventId: Long,
    val amount: Int,
    val unit: String,
    val timeOfDayMinutes: Int? = null,
    /** NOTIFICATION | ALARM */
    val mode: String = "NOTIFICATION",
    val vibrate: Boolean = true,
    val soundUri: String? = null,
    val enabled: Boolean = true,
    /** Ciclo en el que ya se disparó (evita duplicados al reprogramar). */
    val firedCycle: Int? = null,
)

/** Historial de ciclos cerrados (detenido, automático o completado). */
@Entity(
    tableName = "event_cycles",
    foreignKeys = [ForeignKey(entity = EventEntity::class, parentColumns = ["id"], childColumns = ["eventId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("eventId")],
)
data class EventCycleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val eventId: Long,
    val cycleIndex: Int,
    val targetAt: Long,
    val closedAt: Long,
    /** STOPPED | AUTO | COMPLETED */
    val reason: String,
)

@Entity(tableName = "tasks", indices = [Index("dueAt"), Index("done")])
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val notes: String = "",
    /** TASK | REMINDER */
    val kind: String = "TASK",
    val dueAt: Long? = null,
    val hasTime: Boolean = false,
    val priority: Int = 0,
    val notify: Boolean = false,
    val done: Boolean = false,
    val doneAt: Long? = null,
    val parentId: Long? = null,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "notes", indices = [Index("updatedAt")])
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String = "",
    val colorKey: String = "sage",
    val tags: String = "",
    val pinned: Boolean = false,
    val favorite: Boolean = false,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Registro de diagnóstico por nodo. Nunca debe contener datos personales. */
@Entity(tableName = "diagnostic_log", indices = [Index("at")])
data class DiagnosticLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    @ColumnInfo(name = "node") val nodeId: String,
    val level: String,
    val message: String,
)
