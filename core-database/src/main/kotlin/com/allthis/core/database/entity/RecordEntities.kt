package com.allthis.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// ---------------- Esquema v9 (0.9.18, Registros personales y ciclo menstrual) ----------------
// Fechas como texto ISO (2026-12-06); instantes en milisegundos. Los avisos son tareas con dueño (ownerModule).

/**
 * Registro personal genérico. [kind] dice qué es (clave de core-data RecordKind: LENT, STORED, PLANT, PET, PET_EVENT,
 * GIFT_PERSON, GIFT_IDEA, DEBT, TRIP, PACK_ITEM, JOURNAL, HABIT, GOAL). Cada tipo usa solo los campos que necesita.
 * [parentId] cuelga un registro de otro (vacuna → mascota, idea de regalo → persona, equipaje → viaje); al borrar el
 * padre se borran sus hijos.
 */
@Entity(
    tableName = "life_records",
    foreignKeys = [ForeignKey(entity = LifeRecordEntity::class, parentColumns = ["id"], childColumns = ["parentId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("kind"), Index("parentId")],
)
data class LifeRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val parentId: Long? = null,
    val title: String,
    val person: String = "",
    val place: String = "",
    /** Subtipo o estado propio del tipo (p. ej. CLOSET/DRAWER/BOX, IDEA/BOUGHT/GIVEN, VACCINE/VET). */
    val status: String = "",
    val note: String = "",
    /** Etiquetas separadas por comas. */
    val tags: String = "",
    val amountCents: Long? = null,
    /** Dinero: OWED_TO_ME («me deben») o I_OWE («debo»). */
    val direction: String = "",
    val date: String? = null,
    val endDate: String? = null,
    val everyDays: Int? = null,
    val target: Long? = null,
    val progress: Long? = null,
    val unit: String = "",
    val done: Boolean = false,
    val doneAt: String? = null,
    val notify: Boolean = false,
    val reminderTaskId: Long? = null,
    val sortOrder: Int = 0,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Historial de un registro: riegos, marcas diarias de un hábito, avances de un objetivo, contactos. */
@Entity(
    tableName = "life_record_logs",
    foreignKeys = [ForeignKey(entity = LifeRecordEntity::class, parentColumns = ["id"], childColumns = ["recordId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("recordId"), Index(value = ["recordId", "date"])],
)
data class LifeRecordLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recordId: Long,
    val date: String,
    val note: String = "",
    val value: Long? = null,
    val createdAt: Long,
)

/**
 * Un día del ciclo menstrual (uno por fecha). Datos de salud MUY sensibles: solo en el móvil y en las copias cifradas.
 * [flow]: core-organize Flow. [symptoms]: claves separadas por comas. [protection]: PROTECTED / UNPROTECTED / "" (sin indicar).
 */
@Entity(tableName = "cycle_days", indices = [Index(value = ["date"], unique = true)])
data class CycleDayEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val flow: String = "NONE",
    val symptoms: String = "",
    val mood: String = "",
    val sex: Boolean = false,
    val protection: String = "",
    val note: String = "",
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)
