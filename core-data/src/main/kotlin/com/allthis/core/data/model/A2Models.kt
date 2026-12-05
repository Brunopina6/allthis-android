package com.allthis.core.data.model

import com.allthis.core.database.entity.QrHistoryEntity
import com.allthis.core.database.entity.ToolTimerEntity
import com.allthis.core.organize.PomodoroPhase
import com.allthis.core.organize.PomodoroPlan
import com.allthis.core.organize.TimerKind
import com.allthis.core.organize.TimerMath
import com.allthis.core.organize.TimerState

enum class QrSource { SCAN, CREATED }

/** Código del historial. [kind] es el nombre de core-scan QrKind (core-data no depende de core-scan). */
data class QrEntry(
    val id: Long = 0,
    val raw: String,
    val kind: String,
    val format: String = "QR",
    val source: QrSource = QrSource.SCAN,
    val favorite: Boolean = false,
    val label: String = "",
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
)

fun QrHistoryEntity.toModel() = QrEntry(id, raw, kind, format, runCatching { QrSource.valueOf(source) }.getOrDefault(QrSource.SCAN), favorite, label, isDemo, createdAt)

data class ToolTimer(
    val id: Long = 0,
    val label: String,
    val kind: TimerKind = TimerKind.TIMER,
    /** Duración del temporizador simple (en pomodoro manda [plan]). */
    val durationSec: Int = 600,
    val state: TimerState = TimerState.IDLE,
    val endsAt: Long? = null,
    val remainingSec: Int? = null,
    val phase: PomodoroPhase = PomodoroPhase.WORK,
    val round: Int = 1,
    val plan: PomodoroPlan = PomodoroPlan(),
    val taskId: Long? = null,
    val sortOrder: Int = 0,
    val isDemo: Boolean = false,
) {
    /** Lo que dura la fase actual. */
    val phaseSeconds: Int get() = if (kind == TimerKind.POMODORO) plan.minutes(phase) * 60 else durationSec

    /** Segundos que quedan en este momento. */
    fun remainingAt(now: Long): Int = when (state) {
        TimerState.RUNNING -> endsAt?.let { TimerMath.remaining(it, now) } ?: 0
        TimerState.PAUSED -> remainingSec ?: phaseSeconds
        TimerState.FINISHED -> 0
        TimerState.IDLE -> phaseSeconds
    }

    /** Terminado: marcado como tal o en marcha con la hora de fin ya pasada. */
    fun isOver(now: Long): Boolean = state == TimerState.FINISHED || (state == TimerState.RUNNING && (endsAt ?: 0) <= now)
}

fun ToolTimerEntity.toModel() = ToolTimer(
    id, label, runCatching { TimerKind.valueOf(kind) }.getOrDefault(TimerKind.TIMER), durationSec,
    runCatching { TimerState.valueOf(state) }.getOrDefault(TimerState.IDLE), endsAt, remainingSec,
    runCatching { PomodoroPhase.valueOf(phase) }.getOrDefault(PomodoroPhase.WORK), round,
    runCatching { PomodoroPlan(workMin, breakMin, longBreakMin, rounds) }.getOrDefault(PomodoroPlan()), taskId, sortOrder, isDemo,
)

fun ToolTimer.toEntity(createdAt: Long, updatedAt: Long) = ToolTimerEntity(
    id, label, kind.name, durationSec, state.name, endsAt, remainingSec, phase.name, round,
    plan.workMin, plan.breakMin, plan.longBreakMin, plan.rounds, taskId, sortOrder, isDemo, createdAt, updatedAt,
)
