package com.allthis.core.organize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TimersTest {
    @Test fun `ciclo pomodoro con descanso largo al final de la serie`() {
        val plan = PomodoroPlan(rounds = 2)
        var s = PomodoroPhase.WORK to 1
        val seen = mutableListOf(s)
        repeat(4) { s = Pomodoro.next(s.first, s.second, plan); seen += s }
        assertEquals(
            listOf(PomodoroPhase.WORK to 1, PomodoroPhase.BREAK to 1, PomodoroPhase.WORK to 2, PomodoroPhase.LONG_BREAK to 2, PomodoroPhase.WORK to 1),
            seen,
        )
        assertEquals(15, plan.minutes(PomodoroPhase.LONG_BREAK))
        assertThrows(IllegalArgumentException::class.java) { PomodoroPlan(workMin = 0) }
    }

    @Test fun `tiempo restante y formato`() {
        assertEquals(1, TimerMath.remaining(10_200, 10_000))
        assertEquals(0, TimerMath.remaining(10_000, 10_500))
        assertEquals(60, TimerMath.remaining(70_000, 10_000))
        assertEquals("1:15", TimerMath.format(75))
        assertEquals("1:02:05", TimerMath.format(3725))
        assertEquals("0:00", TimerMath.format(-3))
        assertEquals("1 h 30 min", TimerMath.label(5400))
        assertEquals("45 s", TimerMath.label(45))
    }
}
