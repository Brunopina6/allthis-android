package com.allthis.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// ---------------- Esquema v7 (ampliación A1, Agenda): última vez, gestiones y rutinas ----------------
// Fechas como texto ISO (2026-12-04); instantes en milisegundos. Los avisos son tareas con dueño (ownerModule).

/** Actividad de «¿Cuándo fue la última vez?». [every] es core-organize Every.key («3:MONTHS»); [lastDone] es la caché del último registro. */
@Entity(tableName = "last_time_items", indices = [Index("archived")])
data class LastTimeItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val category: String = "",
    val every: String? = null,
    val notify: Boolean = false,
    val reminderTaskId: Long? = null,
    val lastDone: String? = null,
    val note: String = "",
    val archived: Boolean = false,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "last_time_logs",
    foreignKeys = [ForeignKey(entity = LastTimeItemEntity::class, parentColumns = ["id"], childColumns = ["itemId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("itemId")],
)
data class LastTimeLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemId: Long,
    val date: String,
    val note: String = "",
    val createdAt: Long,
)

/** Gestión pendiente (trámite). Estado y prioridad: claves de core-organize ErrandStatus / ErrandPriority. */
@Entity(tableName = "errands", indices = [Index("status")])
data class ErrandEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val status: String = "PENDING",
    val priority: String = "NORMAL",
    val organism: String = "",
    val fileNumber: String = "",
    val contact: String = "",
    val startDate: String? = null,
    val deadline: String? = null,
    val nextAction: String = "",
    val nextActionDate: String? = null,
    val waitingSince: String? = null,
    val responseDays: Int? = null,
    /** Ids de documentos de Archivos, separados por comas. */
    val documentIds: String = "",
    val note: String = "",
    val deadlineTaskId: Long? = null,
    val nextActionTaskId: Long? = null,
    val noResponseTaskId: Long? = null,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Historial de una gestión (cambios de estado y anotaciones del usuario). */
@Entity(
    tableName = "errand_logs",
    foreignKeys = [ForeignKey(entity = ErrandEntity::class, parentColumns = ["id"], childColumns = ["errandId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("errandId")],
)
data class ErrandLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val errandId: Long,
    val at: Long,
    val text: String,
)

/** Rutina: lista de pasos con días (máscara L..D) y hora. [taskId] es el aviso de su próxima vez. */
@Entity(tableName = "routines")
data class RoutineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: String = "CUSTOM",
    val days: Int = 127,
    val minute: Int = 540,
    val notify: Boolean = true,
    /** Insistir cada N minutos hasta completarla (null = un solo aviso). */
    val persistMinutes: Int? = null,
    val active: Boolean = true,
    val taskId: Long? = null,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "routine_steps",
    foreignKeys = [ForeignKey(entity = RoutineEntity::class, parentColumns = ["id"], childColumns = ["routineId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("routineId")],
)
data class RoutineStepEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val routineId: Long,
    val title: String,
    val sortOrder: Int = 0,
)

/** Registro de un día de una rutina: pasos hechos (ids separados por comas) y cuándo se completó. */
@Entity(
    tableName = "routine_runs",
    primaryKeys = ["routineId", "date"],
    foreignKeys = [ForeignKey(entity = RoutineEntity::class, parentColumns = ["id"], childColumns = ["routineId"], onDelete = ForeignKey.CASCADE)],
)
data class RoutineRunEntity(
    val routineId: Long,
    val date: String,
    val doneSteps: String = "",
    val completedAt: Long? = null,
)
