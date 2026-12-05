package com.allthis.core.data

import androidx.test.core.app.ApplicationProvider
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.model.QrSource
import com.allthis.core.data.model.ToolTimer
import com.allthis.core.data.repository.SummaryKind
import com.allthis.core.database.AllThisDatabase
import com.allthis.core.organize.PomodoroPhase
import com.allthis.core.organize.PomodoroPlan
import com.allthis.core.organize.TimerKind
import com.allthis.core.organize.TimerState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/** Bloque A2: historial de QR y temporizadores con base de datos real en memoria. Datos ficticios. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class A2DataTest {
    private val zone = ZoneId.systemDefault()
    private var now = LocalDate.of(2026, 12, 15).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private lateinit var db: AllThisDatabase
    private lateinit var data: AllThisData
    private val scheduled = mutableListOf<Long>()
    private val cancelled = mutableListOf<Long>()

    private val scheduler = object : ReminderScheduler {
        override suspend fun scheduleEvent(eventId: Long) {}
        override suspend fun cancelEvent(eventId: Long, alertIds: List<Long>) {}
        override suspend fun scheduleTask(taskId: Long) { scheduled += taskId }
        override suspend fun cancelTask(taskId: Long) { cancelled += taskId }
        override suspend fun rescheduleAll() {}
        override fun canScheduleExact() = true
    }

    @Before fun setUp() {
        AllThisData.reset()
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        db = AllThisDatabase.inMemory(ctx)
        data = AllThisData.init(ctx, { scheduler }, db) { now }
        runBlocking { data.prefs.setQrHistory(true) }
    }

    @After fun tearDown() { db.close(); AllThisData.reset() }

    // ---------------- Historial de QR
    @Test fun `el mismo codigo no se duplica y sube al principio conservando el favorito`(): Unit = runBlocking {
        val a = data.qrHistory.record("https://example.org", "URL", "QR", QrSource.SCAN)!!
        data.qrHistory.setFavorite(a, true)
        now += 1000
        data.qrHistory.record("hola", "TEXT", "QR", QrSource.SCAN)
        now += 1000
        val again = data.qrHistory.record("https://example.org", "URL", "QR", QrSource.SCAN)
        assertEquals(a, again)
        val all = data.qrHistory.all()
        assertEquals(2, all.size)
        assertEquals("https://example.org", all.first().raw)
        assertTrue(all.first().favorite)
    }

    @Test fun `vaciar el historial conserva los favoritos`(): Unit = runBlocking {
        val fav = data.qrHistory.record("fav", "TEXT", "QR", QrSource.SCAN)!!
        data.qrHistory.setFavorite(fav, true)
        data.qrHistory.record("otro", "TEXT", "QR", QrSource.SCAN)
        data.qrHistory.record("creado", "TEXT", "QR", QrSource.CREATED)
        assertEquals(2, data.qrHistory.clear())
        assertEquals(listOf("fav"), data.qrHistory.all().map { it.raw })
    }

    @Test fun `con el historial desactivado las lecturas no se guardan pero lo creado si`(): Unit = runBlocking {
        data.prefs.setQrHistory(false)
        assertNull(data.qrHistory.record("leido", "TEXT", "QR", QrSource.SCAN))
        assertNotNull(data.qrHistory.record("creado", "TEXT", "QR", QrSource.CREATED, "Mi Wi-Fi"))
        assertEquals(listOf("creado"), data.qrHistory.all().map { it.raw })
        assertEquals("Mi Wi-Fi", data.qrHistory.all().single().label)
    }

    @Test fun `los registros tecnicos no guardan el contenido del codigo`(): Unit = runBlocking {
        data.qrHistory.record("WIFI:T:WPA;S:Casa;P:secreta;;", "WIFI", "QR", QrSource.SCAN)
        val logs = data.diagnostics.observeRecent(50).first()
        assertTrue(logs.isNotEmpty())
        assertTrue(logs.none { it.message.contains("secreta") || it.message.contains("Casa") })
    }

    // ---------------- Temporizadores
    @Test fun `al empezar se programa un aviso con dueño y al pausar se borra`(): Unit = runBlocking {
        val id = data.timers.save(ToolTimer(label = "Pasta", durationSec = 600))
        data.timers.start(id)
        var t = data.timers.get(id)!!
        assertEquals(TimerState.RUNNING, t.state)
        assertEquals(now + 600_000, t.endsAt)
        val task = data.tasks.get(t.taskId!!)!!
        assertEquals(ModuleIds.TIMERS, task.ownerModule)
        assertEquals(now + 600_000, task.dueAt)
        assertTrue(task.notify)
        assertTrue(task.taskIdScheduled())

        now += 240_000 // 4 minutos
        data.timers.pause(id)
        t = data.timers.get(id)!!
        assertEquals(TimerState.PAUSED, t.state)
        assertEquals(360, t.remainingSec)
        assertNull(t.taskId)
        assertNull(data.tasks.get(task.id))

        now += 3_600_000 // en pausa no corre el tiempo
        data.timers.start(id)
        assertEquals(now + 360_000, data.timers.get(id)!!.endsAt)
    }

    private fun com.allthis.core.data.model.TaskItem.taskIdScheduled() = id in scheduled

    @Test fun `sumar un minuto mueve el aviso`(): Unit = runBlocking {
        val id = data.timers.save(ToolTimer(label = "Té", durationSec = 180))
        data.timers.start(id)
        data.timers.addMinute(id)
        val t = data.timers.get(id)!!
        assertEquals(now + 240_000, t.endsAt)
        assertEquals(now + 240_000, data.tasks.get(t.taskId!!)!!.dueAt)
    }

    @Test fun `Hecho en el aviso termina el temporizador y borra su tarea`(): Unit = runBlocking {
        val id = data.timers.save(ToolTimer(label = "Horno", durationSec = 60))
        data.timers.start(id)
        val taskId = data.timers.get(id)!!.taskId!!
        now += 61_000
        assertTrue(data.timers.get(id)!!.isOver(now))
        data.tasks.setDone(taskId, true)
        val t = data.timers.get(id)!!
        assertEquals(TimerState.FINISHED, t.state)
        assertNull(t.taskId)
        assertNull(data.tasks.get(taskId))
    }

    @Test fun `pomodoro avanza de fase y cada fase tiene su aviso`(): Unit = runBlocking {
        val id = data.timers.save(ToolTimer(label = "Estudio", kind = TimerKind.POMODORO, plan = PomodoroPlan(workMin = 25, breakMin = 5, longBreakMin = 15, rounds = 2)))
        data.timers.start(id)
        assertEquals(now + 25 * 60_000L, data.timers.get(id)!!.endsAt)
        assertEquals("Pomodoro: toca descansar", data.tasks.get(data.timers.get(id)!!.taskId!!)!!.title)
        now += 25 * 60_000L
        val firstTask = data.timers.get(id)!!.taskId!!
        data.timers.nextPhase(id)
        var t = data.timers.get(id)!!
        assertEquals(PomodoroPhase.BREAK, t.phase); assertEquals(TimerState.RUNNING, t.state)
        assertEquals(now + 5 * 60_000L, t.endsAt)
        assertNull(data.tasks.get(firstTask)) // el aviso anterior no se queda colgado
        data.timers.nextPhase(id); data.timers.nextPhase(id)
        t = data.timers.get(id)!!
        assertEquals(PomodoroPhase.LONG_BREAK, t.phase); assertEquals(2, t.round)
        data.timers.reset(id)
        t = data.timers.get(id)!!
        assertEquals(PomodoroPhase.WORK, t.phase); assertEquals(1, t.round); assertEquals(TimerState.IDLE, t.state); assertNull(t.taskId)
    }

    @Test fun `borrar un temporizador en marcha borra su aviso`(): Unit = runBlocking {
        val id = data.timers.save(ToolTimer(label = "Lavadora", durationSec = 3600))
        data.timers.start(id)
        val taskId = data.timers.get(id)!!.taskId!!
        data.timers.delete(id)
        assertNull(data.timers.get(id))
        assertNull(data.tasks.get(taskId))
        assertTrue(taskId in cancelled)
    }

    @Test fun `los avisos de temporizadores no salen en el resumen diario`(): Unit = runBlocking {
        val id = data.timers.save(ToolTimer(label = "Pasta", durationSec = 600))
        data.timers.start(id)
        val text = data.summary.build(SummaryKind.MORNING, LocalDate.of(2026, 12, 15).atTime(12, 0), emptySet()).joinToString { b -> b.lines.joinToString() }
        assertFalse(text.contains("Temporizador"))
    }

    @Test fun `ejemplo sin avisos y se elimina entero`(): Unit = runBlocking {
        data.demoA2.seed(); data.demoA2.seed()
        assertEquals(3, data.qrHistory.all().count { it.isDemo })
        assertEquals(2, data.timers.all().count { it.isDemo })
        assertTrue(data.timers.all().all { it.state == TimerState.IDLE && it.taskId == null })
        data.demoA2.removeDemo()
        assertTrue(data.qrHistory.all().isEmpty())
        assertTrue(data.timers.all().isEmpty())
    }
}
