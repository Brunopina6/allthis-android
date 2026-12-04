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
    /** v5: módulo dueño del recordatorio (p. ej. «finances» para suscripciones). Si está protegido, el texto se oculta. */
    val ownerModule: String? = null,
    /** v5: recordatorio por ubicación (lugar y ARRIVE | LEAVE). */
    val placeId: Long? = null,
    val placeTrigger: String? = null,
    /** v5: último aviso por ubicación (evita repetirlo al entrar y salir varias veces). */
    val placeFiredAt: Long? = null,
    /** v7: insistir cada N minutos hasta completarla (null = un solo aviso). */
    val nagMinutes: Int? = null,
    /** v7: límite de repeticiones (nunca infinito). */
    @ColumnInfo(defaultValue = "12") val nagMax: Int = 12,
    /** v7: más frecuente con cada repetición. */
    @ColumnInfo(defaultValue = "0") val nagEscalate: Boolean = false,
    /** v7: veces que ya ha insistido desde su hora. */
    @ColumnInfo(defaultValue = "0") val nagCount: Int = 0,
    /** v7: insistencia en pausa (avisa a su hora, pero no repite). */
    @ColumnInfo(defaultValue = "0") val nagPaused: Boolean = false,
)

@Entity(tableName = "notes", indices = [Index("updatedAt")])
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String = "",
    val colorKey: String = "sage",
    val tags: String = "",
    /** Carpeta libre (v2). */
    @ColumnInfo(defaultValue = "") val folder: String = "",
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

// ---------------- Fase 2 (esquema v2) ----------------

/** Archivo físico copiado al almacenamiento privado de AllThis. Único por SHA-256 (deduplicación). */
@Entity(tableName = "stored_files", indices = [Index(value = ["sha256"], unique = true)])
data class StoredFileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sha256: String,
    /** Ruta relativa a filesDir (p. ej. "store/ab/abcdef….pdf"). */
    val relativePath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val originalName: String,
    val createdAt: Long,
)

/** Documento o enlace guardado por el usuario (archivo importado, escaneo, enlace QR…). */
@Entity(tableName = "documents", indices = [Index("category"), Index("inInbox"), Index("expiresAt"), Index("fileId")])
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val description: String = "",
    val category: String = "OTHER",
    val tags: String = "",
    /** FILE | SCAN | LINK */
    val kind: String = "FILE",
    val fileId: Long? = null,
    val linkUrl: String? = null,
    val ocrText: String = "",
    /** NONE | PENDING | DONE | FAILED | UNSUPPORTED */
    val ocrState: String = "NONE",
    val expiresAt: Long? = null,
    val remindDaysBefore: Int? = null,
    val reminderTaskId: Long? = null,
    val linkedEventId: Long? = null,
    /** Pendiente de organizar (aparece en la bandeja de entrada). */
    val inInbox: Boolean = false,
    val favorite: Boolean = false,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    /** En la bóveda: archivo y texto cifrados, fuera del buscador y de las listas normales. */
    @ColumnInfo(defaultValue = "0") val vault: Boolean = false,
)

/** Captura rápida de la bandeja / «Vaciar mi mente». Nunca se elimina automáticamente. */
@Entity(tableName = "inbox_items", indices = [Index("status"), Index("createdAt")])
data class InboxItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    /** TEXT | LINK | VOICE */
    val kind: String = "TEXT",
    /** PENDING | ORGANIZED | ARCHIVED */
    val status: String = "PENDING",
    /** TASK | NOTE | EVENT | DOCUMENT cuando se ha convertido. */
    val organizedType: String? = null,
    val organizedId: Long? = null,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Índice local de texto completo para el buscador universal. Se reconstruye por tipo al cambiar los datos. */
@androidx.room.Fts4(notIndexed = ["type", "refId", "dateAt", "colorKey", "subtitle", "kind"])
@Entity(tableName = "search_index")
data class SearchIndexEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "rowid") val rowId: Long = 0,
    val type: String,
    val refId: Long,
    val title: String,
    val subtitle: String,
    /** Texto normalizado (sin acentos, minúsculas) con todo lo buscable. */
    val content: String,
    val dateAt: Long?,
    val colorKey: String?,
    /** Subtipo dentro de la categoría (v4): p. ej. «payslip», «absence», «transaction». */
    val kind: String? = null,
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val usedAt: Long,
)
