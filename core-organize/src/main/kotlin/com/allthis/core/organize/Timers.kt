package com.allthis.core.organize

import kotlin.math.max

// =====================================================================================================
// NODE-TMP · Temporizadores y pomodoro (A2). Lógica pura; el aviso al terminar lo da el nodo de alarmas.
// =====================================================================================================

enum class TimerKind { TIMER, POMODORO }

/** IDLE: listo para empezar · RUNNING: en marcha · PAUSED: parado con tiempo restante · FINISHED: terminado y sin atender. */
enum class TimerState { IDLE, RUNNING, PAUSED, FINISHED }

enum class PomodoroPhase(val label: String) { WORK("Concentración"), BREAK("Descanso"), LONG_BREAK("Descanso largo") }

data class PomodoroPlan(val workMin: Int = 25, val breakMin: Int = 5, val longBreakMin: Int = 15, val rounds: Int = 4) {
    init { require(workMin in 1..180 && breakMin in 1..60 && longBreakMin in 1..120 && rounds in 1..12) }
    fun minutes(p: PomodoroPhase) = when (p) { PomodoroPhase.WORK -> workMin; PomodoroPhase.BREAK -> breakMin; PomodoroPhase.LONG_BREAK -> longBreakMin }
}

object Pomodoro {
    /** Fase siguiente: tras cada bloque de concentración, descanso; tras el último de la serie, descanso largo y vuelta a empezar. */
    fun next(phase: PomodoroPhase, round: Int, plan: PomodoroPlan): Pair<PomodoroPhase, Int> = when (phase) {
        PomodoroPhase.WORK -> if (round >= plan.rounds) PomodoroPhase.LONG_BREAK to round else PomodoroPhase.BREAK to round
        PomodoroPhase.BREAK -> PomodoroPhase.WORK to round + 1
        PomodoroPhase.LONG_BREAK -> PomodoroPhase.WORK to 1
    }
}

object TimerMath {
    const val MAX_SECONDS = 24 * 3600

    /** Segundos que faltan, redondeando hacia arriba (con 0,2 s pendientes aún se ve «0:01»). */
    fun remaining(endsAt: Long, now: Long): Int = max(0L, (endsAt - now + 999) / 1000).toInt()

    /** 75 → «1:15»; 3725 → «1:02:05». */
    fun format(seconds: Int): String {
        val s = max(0, seconds)
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }

    /** Texto corto de una duración: «10 min», «1 h 30 min», «45 s». */
    fun label(seconds: Int): String {
        val h = seconds / 3600; val m = (seconds % 3600) / 60; val s = seconds % 60
        return listOfNotNull(h.takeIf { it > 0 }?.let { "$it h" }, m.takeIf { it > 0 }?.let { "$it min" }, s.takeIf { it > 0 }?.let { "$it s" })
            .joinToString(" ").ifEmpty { "0 s" }
    }
}
