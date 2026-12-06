package com.allthis.core.data

import androidx.test.core.app.ApplicationProvider
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.model.CycleDay
import com.allthis.core.data.model.DebtDirection
import com.allthis.core.data.model.LifeRecord
import com.allthis.core.data.model.PetEventKind
import com.allthis.core.data.model.Protection
import com.allthis.core.data.model.RecordKind
import com.allthis.core.data.repository.SearchCategory
import com.allthis.core.database.AllThisDatabase
import com.allthis.core.organize.CycleFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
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

/** 0.9.18 · Registros personales y ciclo menstrual con base de datos real en memoria. Datos ficticios. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecordsDataTest {
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.of(2026, 12, 15)
    private var now = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private lateinit var db: AllThisDatabase
    private lateinit var data: AllThisData

    private val scheduler = object : ReminderScheduler {
        override suspend fun scheduleEvent(eventId: Long) {}
        override suspend fun cancelEvent(eventId: Long, alertIds: List<Long>) {}
        override suspend fun scheduleTask(taskId: Long) {}
        override suspend fun cancelTask(taskId: Long) {}
        override suspend fun rescheduleAll() {}
        override fun canScheduleExact() = true
    }

    @Before fun setUp() {
        AllThisData.reset()
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        db = AllThisDatabase.inMemory(ctx)
        data = AllThisData.init(ctx, { scheduler }, db) { now }
        runBlocking { data.prefs.setCycleReminder(false, false) }
    }

    @After fun tearDown() { db.close(); AllThisData.reset() }

    private fun at10(d: LocalDate) = d.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()

    @Test fun `prestamo con aviso de devolucion y hecho en el aviso lo marca devuelto`(): Unit = runBlocking {
        val id = data.records.save(LifeRecord(kind = RecordKind.LENT, title = "Taladro", person = "Vecino", date = today, endDate = today.plusDays(5), notify = true))
        val r = data.records.get(id)!!
        val task = data.tasks.get(r.reminderTaskId!!)!!
        assertEquals(ModuleIds.LENT, task.ownerModule)
        assertEquals(at10(today.plusDays(5)), task.dueAt)
        data.tasks.setDone(task.id, true)
        val after = data.records.get(id)!!
        assertTrue(after.done)
        assertNull("devuelto: el aviso se borra", after.reminderTaskId)
        assertNull(data.tasks.get(task.id))
    }

    @Test fun `regar mueve el aviso al proximo riego`(): Unit = runBlocking {
        val id = data.records.save(LifeRecord(kind = RecordKind.PLANT, title = "Potus", everyDays = 3, notify = true))
        assertEquals(at10(today), data.tasks.get(data.records.get(id)!!.reminderTaskId!!)!!.dueAt)
        data.records.water(id)
        assertEquals(at10(today.plusDays(3)), data.tasks.get(data.records.get(id)!!.reminderTaskId!!)!!.dueAt)
        assertEquals(1, data.records.logs(id).size)
    }

    @Test fun `borrar una mascota borra sus citas y sus avisos`(): Unit = runBlocking {
        val pet = data.records.save(LifeRecord(kind = RecordKind.PET, title = "Luna"))
        val vac = data.records.save(LifeRecord(kind = RecordKind.PET_EVENT, parentId = pet, title = "Rabia", status = PetEventKind.VACCINE.name, date = today.plusDays(2), notify = true))
        val task = data.records.get(vac)!!.reminderTaskId!!
        assertEquals("Vacuna: Rabia", data.tasks.get(task)!!.title)
        data.records.delete(pet)
        assertNull(data.records.get(vac))
        assertNull(data.tasks.get(task))
    }

    @Test fun `un hijo necesita su registro principal`(): Unit = runBlocking {
        val r = runCatching { data.records.save(LifeRecord(kind = RecordKind.PACK_ITEM, title = "Cargador")) }
        assertTrue(r.isFailure)
    }

    @Test fun `habito una marca por dia y objetivo suma progreso`(): Unit = runBlocking {
        val h = data.records.save(LifeRecord(kind = RecordKind.HABIT, title = "Leer"))
        assertTrue(data.records.toggleDay(h))
        data.records.addLog(h) // no duplica el día
        assertEquals(1, data.records.logs(h).size)
        assertFalse(data.records.toggleDay(h))
        assertEquals(0, data.records.logs(h).size)
        val g = data.records.save(LifeRecord(kind = RecordKind.GOAL, title = "Bici", target = 600, progress = 0))
        data.records.addProgress(g, 250); data.records.addProgress(g, -400)
        assertEquals(0L, data.records.get(g)!!.progress)
    }

    @Test fun `los registros se buscan y el ciclo nunca`(): Unit = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO)
        data.searchIndexer.start(scope)
        data.records.save(LifeRecord(kind = RecordKind.DEBT, title = "Cena", person = "Marta", amountCents = 2000, direction = DebtDirection.OWED_TO_ME, date = today))
        data.cycle.save(CycleDay(today, CycleFlow.MEDIUM, note = "cena"))
        var hits = 0
        repeat(50) { if (hits == 0) { delay(50); hits = data.search.search("marta").groups[SearchCategory.RECORDS]?.size ?: 0 } }
        assertEquals(1, hits)
        assertEquals(ModuleIds.DEBTS, data.search.search("marta").groups[SearchCategory.RECORDS]!!.single().kind)
        // Bloqueado: no sale.
        assertTrue(data.search.search("marta", locked = setOf(ModuleIds.DEBTS)).groups[SearchCategory.RECORDS].isNullOrEmpty())
        assertEquals(1, data.search.search("cena").total)
        scope.cancel()
    }

    @Test fun `ciclo un dia por fecha dia vacio se borra y aviso generico`(): Unit = runBlocking {
        listOf(today.minusDays(48), today.minusDays(20)).forEach { s -> (0L until 4L).forEach { data.cycle.save(CycleDay(s.plusDays(it), CycleFlow.MEDIUM)) } }
        data.cycle.save(CycleDay(today.minusDays(2), sex = true, protection = Protection.PROTECTED))
        data.cycle.save(CycleDay(today.minusDays(2), sex = true, protection = Protection.UNPROTECTED))
        assertEquals(9, data.cycle.days().size)
        assertEquals(Protection.UNPROTECTED, data.cycle.day(today.minusDays(2))!!.protection)
        data.cycle.save(CycleDay(today.minusDays(2)))
        assertNull(data.cycle.day(today.minusDays(2)))

        val f = data.cycle.forecast(today)
        assertEquals(28, f.cycleLength) // solo un ciclo completo: valor por defecto
        assertEquals(today.plusDays(8), f.next.first().period.start)

        assertTrue(data.tasks.allRaw().none { it.ownerModule == ModuleIds.CYCLE })
        data.cycle.setReminder(true, false)
        val t = data.tasks.allRaw().single { it.ownerModule == ModuleIds.CYCLE }
        assertEquals("Recordatorio de AllThis", t.title)
        assertEquals("", t.notes)
        assertEquals(at10(f.next.first().period.start.minusDays(1)), t.dueAt)
        data.cycle.setReminder(true, true)
        assertEquals("Tu periodo podría empezar mañana", data.tasks.allRaw().single { it.ownerModule == ModuleIds.CYCLE }.title)
        data.cycle.setReminder(false, false)
        assertTrue(data.tasks.allRaw().none { it.ownerModule == ModuleIds.CYCLE })
    }

    @Test fun `ejemplos se crean una vez y se quitan sin tocar lo del usuario`(): Unit = runBlocking {
        val mine = data.records.save(LifeRecord(kind = RecordKind.STORED, title = "Mis llaves"))
        data.cycle.save(CycleDay(today, CycleFlow.LIGHT))
        data.demoRecords.seed(); data.demoRecords.seed()
        assertEquals(3, data.records.byModule(ModuleIds.WHEREIS).size)
        assertNotNull(data.records.byModule(ModuleIds.TRIPS).firstOrNull { it.kind == RecordKind.PACK_ITEM })
        data.demoRecords.removeDemo()
        assertEquals(listOf(mine), data.records.byModule(ModuleIds.WHEREIS).map { it.id })
        assertTrue(data.records.byModule(ModuleIds.TRIPS).isEmpty())
        assertEquals(listOf(today), data.cycle.days().map { it.date })
    }
}
