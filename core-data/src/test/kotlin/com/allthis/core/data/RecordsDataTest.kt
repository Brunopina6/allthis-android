package com.allthis.core.data

import androidx.test.core.app.ApplicationProvider
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.model.CycleDay
import com.allthis.core.data.model.DebtDirection
import com.allthis.core.data.model.EmergencySection
import com.allthis.core.data.model.LifeRecord
import com.allthis.core.data.model.PantryEnd
import com.allthis.core.data.model.PantrySpot
import com.allthis.core.data.model.PetEventKind
import com.allthis.core.data.model.Protection
import com.allthis.core.data.model.RecordKind
import com.allthis.core.data.model.toMeterReading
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

    // =================================================================================================
    // 0.9.19 · Despensa, deseos, ficha de emergencia, repartos e itinerario (misma tabla, esquema v9)
    // =================================================================================================

    @Test fun `despensa avisa el dia antes de caducar y hecho en el aviso la marca gastada`(): Unit = runBlocking {
        val id = data.records.save(LifeRecord(kind = RecordKind.PANTRY, title = "Leche", status = PantrySpot.FRIDGE.name, progress = 2, unit = "l",
            date = today.plusDays(5), notify = true))
        val task = data.tasks.get(data.records.get(id)!!.reminderTaskId!!)!!
        assertEquals(ModuleIds.PANTRY, task.ownerModule)
        assertEquals(at10(today.plusDays(4)), task.dueAt)
        assertEquals("Caduca mañana: Leche", task.title)
        assertEquals("Nevera", task.notes)
        // Cambiar la fecha mueve el aviso.
        data.records.save(data.records.get(id)!!.copy(date = today.plusDays(8)))
        assertEquals(at10(today.plusDays(7)), data.tasks.get(data.records.get(id)!!.reminderTaskId!!)!!.dueAt)
        // «Hecho» en la notificación: gastado, con su historial, y el aviso desaparece.
        val t = data.records.get(id)!!.reminderTaskId!!
        data.tasks.setDone(t, true)
        val after = data.records.get(id)!!
        assertTrue(after.done)
        assertEquals(today, after.doneAt)
        assertNull(after.reminderTaskId)
        assertNull(data.tasks.get(t))
        assertEquals(listOf(PantryEnd.USED.label), data.records.logs(id).map { it.note })
    }

    @Test fun `despensa que caduca hoy avisa hoy y la caducada o tirada no avisa`(): Unit = runBlocking {
        val hoy = data.records.save(LifeRecord(kind = RecordKind.PANTRY, title = "Yogur", date = today, notify = true))
        val task = data.tasks.get(data.records.get(hoy)!!.reminderTaskId!!)!!
        assertEquals(at10(today), task.dueAt)
        assertEquals("Caduca hoy: Yogur", task.title)
        val old = data.records.save(LifeRecord(kind = RecordKind.PANTRY, title = "Queso", date = today.minusDays(1), notify = true))
        assertNull(data.records.get(old)!!.reminderTaskId)
        data.records.finishPantry(hoy, PantryEnd.WASTED)
        assertNull(data.records.get(hoy)!!.reminderTaskId)
        assertEquals(PantryEnd.WASTED.label, data.records.logs(hoy).single().note)
        assertTrue(data.tasks.allRaw().none { it.ownerModule == ModuleIds.PANTRY })
    }

    @Test fun `deseos guardan cada precio nuevo`(): Unit = runBlocking {
        val id = data.records.save(LifeRecord(kind = RecordKind.WISH, title = "Cafetera", amountCents = 9999, target = 7000))
        data.records.save(data.records.get(id)!!.copy(note = "Tienda")) // mismo precio: no se repite
        data.records.updatePrice(id, 6999)
        assertEquals(6999L, data.records.get(id)!!.amountCents)
        assertEquals(listOf(6999L, 9999L), data.records.logs(id).mapNotNull { it.value })
        assertTrue(runCatching { data.records.updatePrice(id, 0) }.isFailure)
    }

    @Test fun `ficha de emergencia nunca sale en el buscador y despensa y deseos si`(): Unit = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO)
        data.searchIndexer.start(scope)
        data.records.save(LifeRecord(kind = RecordKind.EMERGENCY, title = "Madre", person = "Rosario", place = "600000000", status = EmergencySection.CONTACT.name))
        data.records.save(LifeRecord(kind = RecordKind.EMERGENCY, title = "Penicilina", status = EmergencySection.ALLERGY.name))
        data.records.save(LifeRecord(kind = RecordKind.PANTRY, title = "Garbanzos", status = PantrySpot.PANTRY.name))
        data.records.save(LifeRecord(kind = RecordKind.WISH, title = "Tostadora", amountCents = 3000, target = 2500))
        var hits = 0
        repeat(50) { if (hits < 2) { delay(50); hits = data.search.search("garbanzos").total + data.search.search("tostadora").total } }
        assertEquals(ModuleIds.PANTRY, data.search.search("garbanzos").groups[SearchCategory.RECORDS]!!.single().kind)
        assertEquals(ModuleIds.WISHLIST, data.search.search("tostadora").groups[SearchCategory.RECORDS]!!.single().kind)
        assertTrue(data.search.search("rosario").isEmpty)
        assertTrue(data.search.search("penicilina").isEmpty)
        assertTrue(data.search.search("madre").isEmpty)
        scope.cancel()
    }

    @Test fun `reparto valida participantes y borrar el grupo borra sus gastos`(): Unit = runBlocking {
        assertTrue(runCatching { data.records.save(LifeRecord(kind = RecordKind.SPLIT_GROUP, title = "Solo", tags = listOf("Yo", "yo "))) }.isFailure)
        val g = data.records.save(LifeRecord(kind = RecordKind.SPLIT_GROUP, title = "Casa rural", tags = listOf("Yo", "Ana", "Luis")))
        assertTrue(runCatching { data.records.save(LifeRecord(kind = RecordKind.SPLIT_EXPENSE, title = "Sin pagador", amountCents = 100, parentId = g)) }.isFailure)
        assertTrue(runCatching { data.records.save(LifeRecord(kind = RecordKind.SPLIT_EXPENSE, title = "Sin grupo", person = "Yo", amountCents = 100)) }.isFailure)
        val e1 = data.records.save(LifeRecord(kind = RecordKind.SPLIT_EXPENSE, parentId = g, title = "Alojamiento", person = "Yo", amountCents = 30000, date = today))
        val e2 = data.records.save(LifeRecord(kind = RecordKind.SPLIT_EXPENSE, parentId = g, title = "Cena", person = "Ana", amountCents = 6000, tags = listOf("Ana", "Luis"), date = today))
        // Los gastos viven en el nodo de Dinero prestado y el cálculo sale de core-organize.
        val all = data.records.byModule(ModuleIds.DEBTS)
        val b = com.allthis.core.organize.Splits.balances(all.single { it.id == g }.tags,
            all.filter { it.parentId == g }.map { com.allthis.core.organize.SplitExpense(it.person, it.amountCents!!, it.tags) })
        assertEquals(listOf(20000L, -7000L, -13000L), b.map { it.cents })
        data.records.delete(g)
        assertNull(data.records.get(g)); assertNull(data.records.get(e1)); assertNull(data.records.get(e2))
    }

    @Test fun `itinerario cuelga de un viaje y se borra con el`(): Unit = runBlocking {
        val trip = data.records.save(LifeRecord(kind = RecordKind.TRIP, title = "Oporto", date = today.plusDays(10), endDate = today.plusDays(12)))
        val stop = data.records.save(LifeRecord(kind = RecordKind.ITINERARY, parentId = trip, title = "Bodegas", date = today.plusDays(11), unit = "17:30", place = "Gaia"))
        assertEquals("17:30", data.records.get(stop)!!.unit)
        assertTrue(runCatching { data.records.save(LifeRecord(kind = RecordKind.ITINERARY, title = "Sin viaje", date = today)) }.isFailure)
        data.records.delete(trip)
        assertNull(data.records.get(stop))
    }

    @Test fun `ejemplos de 0919 sin ficha de emergencia ni avisos y se quitan`(): Unit = runBlocking {
        val mine = data.records.save(LifeRecord(kind = RecordKind.PANTRY, title = "Mi arroz"))
        data.demoRecords.seed(); data.demoRecords.seed()
        assertTrue(data.records.byModule(ModuleIds.PANTRY).count { it.isDemo } >= 3)
        assertTrue(data.records.byModule(ModuleIds.WISHLIST).count { it.isDemo } >= 2)
        assertEquals(1, data.records.byModule(ModuleIds.DEBTS).count { it.isDemo && it.kind == RecordKind.SPLIT_GROUP })
        assertTrue(data.records.byModule(ModuleIds.DEBTS).any { it.isDemo && it.kind == RecordKind.SPLIT_EXPENSE })
        assertTrue(data.records.byModule(ModuleIds.TRIPS).any { it.isDemo && it.kind == RecordKind.ITINERARY })
        assertTrue("la ficha de emergencia nunca lleva ejemplos", data.records.byModule(ModuleIds.EMERGENCY).isEmpty())
        assertTrue(data.tasks.allRaw().none { it.ownerModule == ModuleIds.PANTRY })
        data.demoRecords.removeDemo()
        assertEquals(listOf(mine), data.records.byModule(ModuleIds.PANTRY).map { it.id })
        assertTrue(data.records.byModule(ModuleIds.WISHLIST).isEmpty())
        assertTrue(data.records.byModule(ModuleIds.DEBTS).isEmpty())
    }

    // =================================================================================================
    // 0.9.20 · Recetas y menú, suministros y fichaje (misma tabla, esquema v9)
    // =================================================================================================

    private fun ms(t: java.time.LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()

    @Test fun `menu semanal un plato por dia y momento y lo que falta con la despensa`(): Unit = runBlocking {
        val tortilla = data.records.save(LifeRecord(kind = RecordKind.RECIPE, title = "Tortilla", progress = 4, target = 40, place = "4 huevos\n3 patatas\n1 cebolla", tags = listOf("cena")))
        data.records.save(LifeRecord(kind = RecordKind.PANTRY, title = "Huevos", status = PantrySpot.FRIDGE.name))
        val gone = data.records.save(LifeRecord(kind = RecordKind.PANTRY, title = "Patatas", status = PantrySpot.PANTRY.name))
        data.records.finishPantry(gone, PantryEnd.USED)
        data.records.setMeal(today, com.allthis.core.organize.MealSlot.LUNCH, tortilla, "")
        data.records.setMeal(today, com.allthis.core.organize.MealSlot.LUNCH, null, "Comer fuera") // sustituye, no duplica
        data.records.setMeal(today, com.allthis.core.organize.MealSlot.DINNER, tortilla, "")
        val meals = data.records.byModule(ModuleIds.RECIPES).filter { it.kind == RecordKind.MEAL }
        assertEquals(2, meals.size)
        assertEquals("Comer fuera", meals.single { it.status == "LUNCH" }.title)
        assertNull(meals.single { it.status == "LUNCH" }.target)
        assertEquals(tortilla, meals.single { it.status == "DINNER" }.target)
        assertEquals("Tortilla", meals.single { it.status == "DINNER" }.title)
        // Quitar deja el día sin elegir.
        data.records.setMeal(today, com.allthis.core.organize.MealSlot.LUNCH, null, "")
        assertEquals(listOf("DINNER"), data.records.byModule(ModuleIds.RECIPES).filter { it.kind == RecordKind.MEAL }.map { it.status })
        // Lo que falta: las patatas gastadas no cuentan.
        val pantry = data.records.byModule(ModuleIds.PANTRY).filter { !it.done }.map { it.title }
        val recipe = data.records.get(tortilla)!!
        assertEquals(listOf("3 patatas", "1 cebolla"), com.allthis.core.organize.Recipes.missingForMenu(listOf(com.allthis.core.organize.Ingredients.lines(recipe.place)), pantry))
        // Borrar la receta no borra el plato del menú: conserva el nombre.
        data.records.delete(tortilla)
        assertEquals("Tortilla", data.records.byModule(ModuleIds.RECIPES).single { it.kind == RecordKind.MEAL }.title)
        assertTrue(runCatching { data.records.save(LifeRecord(kind = RecordKind.RECIPE, title = "Mal", progress = 0)) }.isFailure)
    }

    @Test fun `lecturas de suministros validan el orden salvo contador cambiado y se borran con el suministro`(): Unit = runBlocking {
        assertTrue(runCatching { data.records.save(LifeRecord(kind = RecordKind.SUPPLY, title = "Luz")) }.isFailure) // sin precio
        val luz = data.records.save(LifeRecord(kind = RecordKind.SUPPLY, title = "Luz", status = com.allthis.core.organize.SupplyType.POWER.name, target = 150_000, amountCents = 600))
        data.records.save(LifeRecord(kind = RecordKind.SUPPLY_READING, parentId = luz, title = "Lectura", date = today.minusDays(30), progress = 1_000_000))
        data.records.save(LifeRecord(kind = RecordKind.SUPPLY_READING, parentId = luz, title = "Lectura", date = today, progress = 1_300_000))
        val low = runCatching { data.records.save(LifeRecord(kind = RecordKind.SUPPLY_READING, parentId = luz, title = "Lectura", date = today.plusDays(1), progress = 900_000)) }
        assertTrue(low.exceptionOrNull()!!.message!!.contains("menor que la anterior"))
        val changed = data.records.save(LifeRecord(kind = RecordKind.SUPPLY_READING, parentId = luz, title = "Lectura", date = today.plusDays(1), progress = 900,
            status = com.allthis.core.data.model.METER_CHANGED))
        assertTrue(runCatching { data.records.save(LifeRecord(kind = RecordKind.SUPPLY_READING, title = "Sin suministro", date = today, progress = 1)) }.isFailure)
        val readings = data.records.byModule(ModuleIds.SUPPLIES).mapNotNull { it.toMeterReading() }
        val p = com.allthis.core.organize.Supplies.periods(readings, 150_000, 600)
        assertEquals(listOf(300_000L), p.map { it.milli })
        assertEquals(4500L + 592L, p.single().costCents)
        data.records.delete(luz)
        assertNull(data.records.get(changed))
        assertTrue(data.records.byModule(ModuleIds.SUPPLIES).isEmpty())
    }

    @Test fun `fichar entrada pausa y salida con la hora del reloj`(): Unit = runBlocking {
        now = ms(today.atTime(8, 0))
        val id = data.records.clockIn()
        assertTrue(runCatching { data.records.clockIn() }.isFailure) // ya hay uno abierto
        now = ms(today.atTime(11, 0)); data.records.startPause()
        assertTrue(runCatching { data.records.startPause() }.isFailure)
        now = ms(today.atTime(11, 30)); data.records.endPause()
        now = ms(today.atTime(13, 0)); data.records.startPause()
        now = ms(today.atTime(13, 15)); data.records.clockOut() // termina también la pausa
        val (entry, shift) = data.records.shifts().single()
        assertEquals(id, entry.id)
        assertEquals(today, entry.date)
        assertEquals(today.atTime(13, 15), shift.end)
        assertEquals(2, shift.pauses.size)
        assertTrue(shift.pauses.all { it.end != null })
        assertEquals(5 * 60 + 15L - 45, com.allthis.core.organize.WorkClock.workedMinutes(shift, today.atTime(20, 0)))
        assertTrue(runCatching { data.records.clockOut() }.isFailure)
        assertTrue(runCatching { data.records.endPause() }.isFailure)
        // Borrar el fichaje borra sus pausas.
        data.records.delete(id)
        assertTrue(data.records.byModule(ModuleIds.CLOCK).isEmpty())
    }

    @Test fun `corregir un fichaje que cruza la medianoche y jornada semanal`(): Unit = runBlocking {
        now = ms(today.plusDays(1).atTime(12, 0))
        val night = com.allthis.core.organize.WorkClock.resolve(today, 22 * 60, 6 * 60, listOf(2 * 60 to 2 * 60 + 30))
        val id = data.records.saveShift(0, night, "Guardia")
        val saved = data.records.shifts().single().second
        assertEquals(today, saved.day)
        assertEquals(today.plusDays(1).atTime(6, 0), saved.end)
        assertEquals(450L, com.allthis.core.organize.WorkClock.week(listOf(saved), today, today.plusDays(2).atTime(0, 0)).days.first { it.date == today }.minutes)
        // Un fichaje que se solapa no se guarda; corregir el mismo sí (sustituye sus pausas).
        val clash = runCatching { data.records.saveShift(0, com.allthis.core.organize.WorkClock.resolve(today, 23 * 60, 23 * 60 + 30), "") }
        assertTrue(clash.exceptionOrNull()!!.message!!.startsWith("Se solapa"))
        data.records.saveShift(id, com.allthis.core.organize.WorkClock.resolve(today, 21 * 60, 5 * 60), "Guardia corta")
        val fixed = data.records.shifts().single()
        assertEquals("Guardia corta", fixed.first.note)
        assertTrue(fixed.second.pauses.isEmpty())
        assertEquals(1, data.records.byModule(ModuleIds.CLOCK).count { it.kind == RecordKind.CLOCK_ENTRY })
        // Jornada semanal: 40 h por defecto y configurable.
        assertEquals(2400L, data.records.weekMinutes())
        data.records.setWeekMinutes(2250); data.records.setWeekMinutes(2250)
        assertEquals(2250L, data.records.weekMinutes())
        assertEquals(1, data.records.byModule(ModuleIds.CLOCK).count { it.kind == RecordKind.CLOCK_SETTINGS })
        assertTrue(runCatching { data.records.setWeekMinutes(0) }.isFailure)
    }

    @Test fun `recetas suministros y fichajes con nota en el buscador y nada mas`(): Unit = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO)
        data.searchIndexer.start(scope)
        data.records.save(LifeRecord(kind = RecordKind.RECIPE, title = "Lentejas estofadas", place = "Lentejas\nChorizo", tags = listOf("cuchara")))
        data.records.setMeal(today, com.allthis.core.organize.MealSlot.LUNCH, null, "Paella marinera")
        val agua = data.records.save(LifeRecord(kind = RecordKind.SUPPLY, title = "Agua del piso", person = "Canal ficticio", status = com.allthis.core.organize.SupplyType.WATER.name, target = 1_500_000))
        data.records.save(LifeRecord(kind = RecordKind.SUPPLY_READING, parentId = agua, title = "Lectura", date = today, progress = 1000, note = "zzlectura"))
        now = ms(today.atTime(20, 0))
        data.records.saveShift(0, com.allthis.core.organize.WorkClock.resolve(today, 8 * 60, 15 * 60), "Inventario anual")
        data.records.saveShift(0, com.allthis.core.organize.WorkClock.resolve(today.minusDays(1), 8 * 60, 15 * 60), "")
        var hits = 0
        repeat(60) { if (hits < 3) { delay(50); hits = data.search.search("chorizo").total + data.search.search("canal").total + data.search.search("inventario").total } }
        val recipe = data.search.search("chorizo").groups[SearchCategory.RECORDS]!!.single()
        assertEquals(ModuleIds.RECIPES, recipe.kind)
        assertEquals(ModuleIds.SUPPLIES, data.search.search("canal").groups[SearchCategory.RECORDS]!!.single().kind)
        val clock = data.search.search("inventario").groups[SearchCategory.RECORDS]!!.single()
        assertEquals(ModuleIds.CLOCK, clock.kind)
        assertTrue(clock.title.startsWith("Fichaje del 15/12/2026"))
        assertTrue(data.search.search("paella").isEmpty)
        assertTrue(data.search.search("zzlectura").isEmpty)
        scope.cancel()
    }

    @Test fun `ejemplos de 0920 marcados isDemo sin pisar fichajes del usuario y se quitan`(): Unit = runBlocking {
        val monday = com.allthis.core.organize.WeekPlan.monday(today)
        val mine = data.records.saveShift(0, com.allthis.core.organize.WorkClock.resolve(today.minusDays(1), 7 * 60, 18 * 60), "mío")
        data.demoRecords.seed(); data.demoRecords.seed()
        val recipes = data.records.byModule(ModuleIds.RECIPES)
        assertEquals(3, recipes.count { it.kind == RecordKind.RECIPE })
        assertTrue(recipes.all { it.isDemo })
        assertTrue(recipes.any { it.kind == RecordKind.MEAL && it.date == monday })
        assertTrue(data.records.byModule(ModuleIds.SUPPLIES).all { it.isDemo })
        assertEquals(2, data.records.byModule(ModuleIds.SUPPLIES).count { it.kind == RecordKind.SUPPLY })
        val clock = data.records.byModule(ModuleIds.CLOCK).filter { it.kind == RecordKind.CLOCK_ENTRY }
        assertTrue(clock.count { it.isDemo } >= 8)
        assertFalse("el ejemplo no pisa el fichaje del usuario", clock.any { it.isDemo && it.date == today.minusDays(1) })
        data.demoRecords.removeDemo()
        assertTrue(data.records.byModule(ModuleIds.RECIPES).isEmpty())
        assertTrue(data.records.byModule(ModuleIds.SUPPLIES).isEmpty())
        assertEquals(listOf(mine), data.records.byModule(ModuleIds.CLOCK).map { it.id })
    }
}
