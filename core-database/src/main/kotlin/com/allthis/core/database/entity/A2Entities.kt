package com.allthis.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// ---------------- Esquema v8 (ampliación A2, Herramientas): historial de QR y temporizadores ----------------

/**
 * Código QR o de barras leído o creado en el móvil. [kind] es core-scan QrKind; [source]: SCAN o CREATED.
 * Nada se abre ni se ejecuta desde aquí: solo se guarda el texto.
 */
@Entity(tableName = "qr_history", indices = [Index("createdAt"), Index("favorite")])
data class QrHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val raw: String,
    val kind: String,
    val format: String = "QR",
    val source: String = "SCAN",
    val favorite: Boolean = false,
    val label: String = "",
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * Temporizador o pomodoro. Estado y fase: claves de core-organize TimerState / PomodoroPhase.
 * En marcha guarda [endsAt]; en pausa, [remainingSec]. El aviso al terminar es una tarea con dueño ([taskId]).
 */
@Entity(tableName = "tool_timers")
data class ToolTimerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val kind: String = "TIMER",
    val durationSec: Int,
    val state: String = "IDLE",
    val endsAt: Long? = null,
    val remainingSec: Int? = null,
    val phase: String = "WORK",
    val round: Int = 1,
    val workMin: Int = 25,
    val breakMin: Int = 5,
    val longBreakMin: Int = 15,
    val rounds: Int = 4,
    val taskId: Long? = null,
    val sortOrder: Int = 0,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)
