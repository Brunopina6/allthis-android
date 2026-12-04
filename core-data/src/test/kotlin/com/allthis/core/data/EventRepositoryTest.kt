package com.allthis.core.data

import androidx.test.core.app.ApplicationProvider
import com.allthis.core.common.time.AlertOffset
import com.allthis.core.common.time.CyclePolicy
import com.allthis.core.common.time.OffsetUnit
import com.allthis.core.common.time.Recurrence
import com.allthis.core.common.time.RecurrenceType
import com.allthis.core.data.model.AlertPlanner
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.EventAlert
import com.allthis.core.data.model.EventStatus
import com.allthis.core.data.model.TaskItem
import com.allthis.core.database.AllThisDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

/** Prueba de recurrencia del prompt maestro (§50) con base de datos real en memoria y reloj controlado. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EventRepositoryTest {
    private val zone = ZoneId.of("Europe/Madrid")
    private var now = LocalDateTime.of(2026, 12, 1, 12, 0).atZone(zone).toInstant().toEpochMilli()
    private lateinit var db: AllThisDatabase
    private lateinit var data: AllThisData
    private val scheduled = mutableListOf<Long>()
    private val cancelled = mutableListOf<Long>()

    private val fakeScheduler = object : ReminderScheduler {
        override suspend fun scheduleEvent(eventId: Long) { scheduled += eventId }
        override suspend fun cancelEvent(eventId: Long, alertIds: List<Long>) { cancelled += eventId }
        override suspend fun scheduleTask(taskId: Long) {}
        override suspend fun cancelTask(taskId: Long) {}
        override suspend fun rescheduleAll() {}
        override fun canScheduleExact() = true
    }

    @Before fun setUp() {
        AllThisData.reset()
        db = AllThisDatabase.inMemory(ApplicationProvider.getApplicationContext())
        data = AllThisData.init(ApplicationProvider.getApplicationContext(), { fakeScheduler }, db) { now }
    }

    /** Arranca el indexador y espera a que procese los cambios pendientes. */
    private fun indexNow() {
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
        data.searchIndexer.start(scope)
        Thread.sleep(800)
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    @After fun tearDown() { db.close(); AllThisData.reset() }

    private val fiveAlerts = AlertOffset.PRESETS.map { EventAlert(offset = it) }

    private fun annual() = CountdownEvent(
        title = "Aniversario", anchor = LocalDateTime.of(2026, 12, 10, 10, 0), zone = zone,
        recurrence = Recurrence(RecurrenceType.YEARLY), startAt = now,
    )

    @Test fun `evento anual con cinco avisos se reinicia al detener y conserva avisos`() = runBlocking {
        val id = data.events.save(annual(), fiveAlerts)
        assertEquals(5, data.events.getAlerts(id).size)
        val target = data.events.get(id)!!.targetAt
        // Faltan pocos días sobre una escala de 365: la cápsula está casi llena.
        val days = (target - now) / 86_400_000.0
        assertEquals((1 - days / 365).toFloat(), data.events.get(id)!!.progress(now), 1e-4f)

        now = target + 1_000 // llega al 100 %
        assertEquals(1f, data.events.get(id)!!.progress(now))
        val d = data.events.stopAlarm(id)
        assertTrue(d is CyclePolicy.Decision.Advance)
        val e = data.events.get(id)!!
        assertEquals(1, e.cycleIndex)
        assertEquals(LocalDateTime.of(2027, 12, 10, 10, 0), e.occurrenceLocal())
        assertEquals(target, e.startAt)
        assertTrue("la cápsula se vacía", e.progress(now) < 0.001f)
        assertEquals("se conservan los 5 avisos", 5, data.events.getAlerts(id).size)
        assertEquals(1, data.events.observeCycles(id).first().size)
    }

    @Test fun `posponer o ignorar no reinicia el ciclo dentro de la gracia`() = runBlocking {
        val id = data.events.save(annual(), fiveAlerts)
        val target = data.events.get(id)!!.targetAt
        now = target + 60 * 60_000
        assertEquals(0, data.events.processDueCycles())
        assertEquals(0, data.events.get(id)!!.cycleIndex)
    }

    @Test fun `alarma no atendida avanza tras la gracia y no bloquea la recurrencia`() = runBlocking {
        val id = data.events.save(annual(), fiveAlerts)
        now = data.events.get(id)!!.targetAt + CyclePolicy.GRACE_MS + 1
        assertEquals(1, data.events.processDueCycles())
        assertEquals(1, data.events.get(id)!!.cycleIndex)
        assertEquals("idempotente", 0, data.events.processDueCycles())
    }

    @Test fun `desactivar alarmas no elimina el evento ni su recurrencia`() = runBlocking {
        val id = data.events.save(annual(), fiveAlerts)
        data.events.setAlarmsEnabled(id, false)
        val e = data.events.get(id)!!
        assertFalse(e.alarmsEnabled)
        assertTrue(e.isRecurring)
        assertTrue(AlertPlanner.plan(e, data.events.getAlerts(id), now).isEmpty())
        now = e.targetAt + CyclePolicy.GRACE_MS + 1
        data.events.processDueCycles()
        assertEquals(1, data.events.get(id)!!.cycleIndex)
    }

    @Test fun `evento unico detenido se completa y conserva registro`() = runBlocking {
        val id = data.events.save(annual().copy(recurrence = Recurrence.None), fiveAlerts)
        now = data.events.get(id)!!.targetAt + 1
        data.events.stopAlarm(id)
        val e = data.events.get(id)!!
        assertEquals(EventStatus.COMPLETED, e.status)
        assertTrue(cancelled.contains(id))
    }

    @Test fun `aviso ya disparado en el ciclo no se replanifica (sin duplicados)`() = runBlocking {
        val id = data.events.save(annual(), fiveAlerts)
        val alerts = data.events.getAlerts(id)
        val atTime = alerts.first { it.offset.amount == 0 }
        val before = AlertPlanner.plan(data.events.get(id)!!, alerts, now).size
        data.events.markAlertFired(atTime.id, 0)
        val after = AlertPlanner.plan(data.events.get(id)!!, data.events.getAlerts(id), now).size
        assertEquals(before - 1, after)
    }

    @Test fun `editar el titulo no vacia la capsula`() = runBlocking {
        val id = data.events.save(annual(), fiveAlerts)
        val start = data.events.get(id)!!.startAt
        now += 86_400_000
        data.events.save(data.events.get(id)!!.copy(title = "Nuevo"), fiveAlerts)
        assertEquals(start, data.events.get(id)!!.startAt)
    }

    @Test fun `cumpleanos con fecha pasada calcula el proximo ciclo`() = runBlocking {
        val birth = CountdownEvent(title = "Cumple", anchor = LocalDateTime.of(1990, 3, 5, 0, 0), zone = zone, recurrence = Recurrence(RecurrenceType.YEARLY), startAt = 0)
        val id = data.events.save(birth, emptyList())
        val e = data.events.get(id)!!
        assertEquals(LocalDateTime.of(2027, 3, 5, 0, 0), e.occurrenceLocal())
        assertEquals(LocalDateTime.of(2026, 3, 5, 0, 0), java.time.Instant.ofEpochMilli(e.startAt).atZone(zone).toLocalDateTime())
    }

    @Test fun `completar tarea es manual y reversible`() = runBlocking {
        val id = data.tasks.save(TaskItem(title = "Comprar pan"))
        assertFalse(data.tasks.get(id)!!.done)
        data.tasks.setDone(id, true); assertTrue(data.tasks.get(id)!!.done)
        data.tasks.setDone(id, false); assertFalse(data.tasks.get(id)!!.done)
    }

    @Test fun `buscador ignora acentos y entiende meses`() = runBlocking {
        data.events.save(annual().copy(title = "Cumpleaños de Ána"), emptyList())
        indexNow()
        assertEquals(1, data.search.search("cumpleanos ana diciembre").total)
        assertTrue(data.search.search("cumpleanos marzo").isEmpty)
        assertEquals("tolera errores", 1, data.search.search("cumpelaños").total)
        assertEquals("cumpleanos", data.search.search("cumpelaños").correctedQuery)
    }
}
