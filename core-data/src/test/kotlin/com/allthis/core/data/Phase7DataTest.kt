package com.allthis.core.data

import androidx.test.core.app.ApplicationProvider
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.model.Errand
import com.allthis.core.data.model.LastTimeItem
import com.allthis.core.data.model.Routine
import com.allthis.core.data.model.RoutineStep
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.model.TaskKind
import com.allthis.core.data.repository.SearchCategory
import com.allthis.core.data.repository.SummaryKind
import com.allthis.core.data.repository.SummarySection
import com.allthis.core.database.AllThisDatabase
import com.allthis.core.organize.ErrandStatus
import com.allthis.core.organize.Every
import com.allthis.core.organize.LastTimeState
import com.allthis.core.organize.PeriodUnit
import com.allthis.core.organize.Routines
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Bloque A1: última vez, gestiones, rutinas, insistencia y resumen diario con base de datos real en memoria. Datos ficticios. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase7DataTest {
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.of(2026, 12, 15) // martes
    private var now = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private lateinit var db: AllThisDatabase
    private lateinit var data: AllThisData

    private val noScheduler = object : ReminderScheduler {
        override suspend fun scheduleEvent(eventId: Long) {}
        override suspend fun cancelEvent(eventId: Long, alertIds: List<Long>) {}
        override suspend fun scheduleTask(taskId: Long) {}
        override suspend fun cancelTask(taskId: Long) {}
        override suspend fun rescheduleAll() {}
        override fun canScheduleExact() = true
    }

    private fun ms(d: LocalDate, h: Int = 10, m: Int = 0) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    @Before fun setUp() {
        AllThisData.reset()
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        db = AllThisDatabase.inMemory(ctx)
        data = AllThisData.init(ctx, { noScheduler }, db) { now }
    }

    @After fun tearDown() { db.close(); AllThisData.reset() }

    // ---------------- ¿Cuándo fue la última vez?
    @Test fun `ultima vez calcula cuando toca y el aviso lo anota como hecho`(): Unit = runBlocking {
        val id = data.lastTime.save(LastTimeItem(title = "Cambiar el filtro", every = Every(2, PeriodUnit.WEEKS), notify = true))
        data.lastTime.log(id, today.minusDays(30))
        data.lastTime.log(id, today.minusDays(16))
        val item = data.lastTime.get(id)!!
        assertEquals(today.minusDays(16), item.lastDone)
        assertEquals(LastTimeState.DUE, item.state(today))
        // El aviso es de su nodo (se oculta si está protegido) y queda a las 10:00 del día que tocaba.
        val task = data.tasks.get(item.reminderTaskId!!)!!
        assertEquals(ModuleIds.LASTTIME, task.ownerModule)
        assertEquals(today.minusDays(2), day(task.dueAt!!))

        // «Hecho» en el aviso = lo he hecho hoy: nueva fecha y nuevo aviso dentro de dos semanas.
        data.tasks.setDone(task.id, true)
        val after = data.lastTime.get(id)!!
        assertEquals(today, after.lastDone)
        assertEquals(LastTimeState.OK, after.state(today))
        assertEquals(today.plusWeeks(2), day(data.tasks.get(after.reminderTaskId!!)!!.dueAt!!))
        assertEquals(3, data.lastTime.observeLogs(id).first().size)
    }

    @Test fun `ultima vez sin periodo no crea avisos y borrar quita el aviso`(): Unit = runBlocking {
        val plain = data.lastTime.save(LastTimeItem(title = "Cortarme el pelo", notify = true))
        assertNull("sin periodo no hay aviso", data.lastTime.get(plain)!!.reminderTaskId)
        val id = data.lastTime.save(LastTimeItem(title = "Revisar ruedas", every = Every(1, PeriodUnit.MONTHS), notify = true))
        data.lastTime.log(id, today)
        val taskId = data.lastTime.get(id)!!.reminderTaskId!!
        data.lastTime.delete(id)
        assertNull(data.tasks.get(taskId))
    }

    // ---------------- Gestiones
    @Test fun `gestion en espera avisa si no responden y al resolverla se quitan los avisos`(): Unit = runBlocking {
        val id = data.errands.save(Errand(title = "Renovar documento", status = ErrandStatus.SUBMITTED, responseDays = 10, deadline = today.plusDays(20),
            nextAction = "Llevar el justificante", nextActionDate = today.plusDays(2)))
        val e = data.errands.get(id)!!
        assertEquals("empieza a contar al presentarla", today, e.waitingSince)
        assertEquals(today.plusDays(10), e.noResponseDate)
        val reminders = listOfNotNull(e.deadlineTaskId, e.nextActionTaskId, e.noResponseTaskId).map { data.tasks.get(it)!! }
        assertEquals(3, reminders.size)
        assertTrue(reminders.all { it.ownerModule == ModuleIds.ERRANDS && it.notify })
        assertEquals("3 días antes del plazo", today.plusDays(17), day(data.tasks.get(e.deadlineTaskId!!)!!.dueAt!!))

        data.errands.setStatus(id, ErrandStatus.RESOLVED)
        val closed = data.errands.get(id)!!
        assertNull(closed.deadlineTaskId); assertNull(closed.nextActionTaskId); assertNull(closed.noResponseTaskId)
        assertTrue(reminders.all { data.tasks.get(it.id) == null })
        val log = data.errands.observeLogs(id).first().map { it.text }
        assertTrue(log.any { it.startsWith("Creada") })
        assertTrue(log.any { it.contains("→ Resuelta") })
    }

    // ---------------- Rutinas
    @Test fun `rutina programa la siguiente vez y completar los pasos la cierra`(): Unit = runBlocking {
        val id = data.routines.save(Routine(name = "Mañana", days = Routines.EVERY_DAY, minute = 9 * 60, persistMinutes = 15,
            steps = listOf(RoutineStep(title = "Agua"), RoutineStep(title = "Cama"))))
        val r = data.routines.get(id)!!
        assertEquals(2, r.steps.size)
        val task = data.tasks.get(r.taskId!!)!!
        assertEquals("ya pasaron las 9:00 de hoy: mañana", ms(today.plusDays(1), 9), task.dueAt)
        assertEquals(15, task.nagMinutes)
        assertEquals(ModuleIds.ROUTINES, task.ownerModule)

        r.steps.forEach { data.routines.toggleStep(id, it.id, today) }
        assertNotNull(data.routines.observeRuns(today).first()[id]?.completedAt)
        assertEquals(mapOf(id to 1), data.routines.completedSince(7))
        // Desmarcar un paso la deja sin completar.
        data.routines.toggleStep(id, r.steps.first().id, today)
        assertNull(data.routines.observeRuns(today).first()[id]?.completedAt)
    }

    @Test fun `hecho en el aviso de la rutina completa el dia del aviso`(): Unit = runBlocking {
        now = ms(today, 8)
        val id = data.routines.save(Routine(name = "Noche", days = Routines.EVERY_DAY, minute = 9 * 60, steps = listOf(RoutineStep(title = "Cargar el móvil"))))
        val taskId = data.routines.get(id)!!.taskId!!
        assertEquals(ms(today, 9), data.tasks.get(taskId)!!.dueAt)
        now = ms(today, 9, 5)
        data.tasks.setDone(taskId, true)
        assertNotNull(data.routines.observeRuns(today).first()[id]?.completedAt)
        // Queda programada la de mañana.
        assertEquals(ms(today.plusDays(1), 9), data.tasks.get(data.routines.get(id)!!.taskId!!)!!.dueAt)
    }

    @Test fun `rutina en pausa o sin aviso no deja avisos`(): Unit = runBlocking {
        val id = data.routines.save(Routine(name = "Deporte", days = Routines.EVERY_DAY, minute = 19 * 60))
        val taskId = data.routines.get(id)!!.taskId!!
        data.routines.save(data.routines.get(id)!!.copy(active = false))
        assertNull(data.routines.get(id)!!.taskId)
        assertNull(data.tasks.get(taskId))
    }

    // ---------------- Recordatorios persistentes
    @Test fun `la cuenta de insistencia vuelve a cero al cambiar la hora`(): Unit = runBlocking {
        val id = data.tasks.save(TaskItem(title = "Tomar la pastilla", kind = TaskKind.REMINDER, dueAt = ms(today, 13), hasTime = true, notify = true, nagMinutes = 5))
        data.tasks.setNagCount(id, 4)
        data.tasks.save(data.tasks.get(id)!!.copy(title = "Tomar la pastilla ya"))
        assertEquals("editar el texto conserva la cuenta", 4, data.tasks.get(id)!!.nagCount)
        data.tasks.save(data.tasks.get(id)!!.copy(dueAt = ms(today, 14)))
        assertEquals(0, data.tasks.get(id)!!.nagCount)
        data.tasks.setNagPaused(id, true)
        assertTrue(data.tasks.get(id)!!.nagPaused)
    }

    // ---------------- Resumen diario
    @Test fun `resumen de la manana solo usa datos de AllThis y respeta modulos ocultos`(): Unit = runBlocking {
        now = ms(today, 7)
        data.tasks.save(TaskItem(title = "Llamar al taller", dueAt = ms(today, 11), hasTime = true))
        data.errands.save(Errand(title = "Pedir certificado", deadline = today.plusDays(1)))
        val blocks = data.summary.build(SummaryKind.MORNING, today.atTime(7, 0), hidden = emptySet())
        val tasks = blocks.first { it.section == SummarySection.TASKS }
        assertEquals(listOf("11:00 · Llamar al taller"), tasks.lines)
        assertTrue(blocks.first { it.section == SummarySection.ERRANDS }.lines.any { it.contains("Pedir certificado") })
        // Los avisos propios de la gestión no se repiten como tareas.
        assertFalse(tasks.lines.any { it.contains("Plazo") })

        val hidden = data.summary.build(SummaryKind.MORNING, today.atTime(7, 0), hidden = setOf(ModuleIds.REMINDERS, ModuleIds.ERRANDS))
        assertTrue(hidden.none { it.section == SummarySection.TASKS || it.section == SummarySection.ERRANDS })
        val off = data.summary.build(SummaryKind.MORNING, today.atTime(7, 0), hidden = emptySet(), off = setOf(SummarySection.TASKS.name))
        assertTrue(off.none { it.section == SummarySection.TASKS })
    }

    // ---------------- Ejemplos
    @Test fun `los ejemplos de A1 van marcados, no avisan y se eliminan`(): Unit = runBlocking {
        val mine = data.lastTime.save(LastTimeItem(title = "Lo mío"))
        data.demo7.seed()
        data.demo7.seed() // dos veces no duplica
        assertEquals(2, data.lastTime.items().count { it.isDemo })
        assertEquals(1, data.errands.all().count { it.isDemo })
        assertEquals(1, data.routines.all().count { it.isDemo })
        assertTrue("ningún ejemplo avisa", data.tasks.allRaw().none { it.isDemo && it.notify })
        data.demo7.removeDemo()
        assertEquals(listOf(mine), data.lastTime.items().map { it.id })
        assertTrue(data.errands.all().isEmpty())
        assertTrue(data.routines.all().isEmpty())
    }

    // ---------------- Buscador
    @Test fun `el buscador encuentra gestiones, ultima vez y rutinas`(): Unit = runBlocking {
        data.errands.save(Errand(title = "Reclamación del seguro", organism = "Aseguradora"))
        data.lastTime.save(LastTimeItem(title = "Limpiar la campana"))
        data.routines.save(Routine(name = "Limpieza del sábado", notify = false))
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
        data.searchIndexer.start(scope)
        Thread.sleep(1000)
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        assertEquals(1, data.search.search("aseguradora").groups[SearchCategory.ERRANDS]?.size)
        assertEquals(1, data.search.search("campana").groups[SearchCategory.LASTTIME]?.size)
        assertEquals(1, data.search.search("sabado").groups[SearchCategory.ROUTINES]?.size)
    }
}
