package com.allthis.core.data

import androidx.test.core.app.ApplicationProvider
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.common.time.RecurrenceType
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.FamilyEventKind
import com.allthis.core.data.model.FamilyMember
import com.allthis.core.data.model.FinTransaction
import com.allthis.core.data.model.HealthAppointment
import com.allthis.core.data.model.HomeItem
import com.allthis.core.data.model.HomeMaintenanceItem
import com.allthis.core.data.model.Medication
import com.allthis.core.data.model.Order
import com.allthis.core.data.model.WarrantyEntry
import com.allthis.core.data.repository.SearchCategory
import com.allthis.core.database.AllThisDatabase
import com.allthis.core.finance.TxSource
import com.allthis.core.organize.FamilyRelation
import com.allthis.core.organize.OrderStatus
import com.allthis.core.security.InsecureTestWrapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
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
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Fase 6: familia, salud, hogar y pedidos con base de datos real en memoria. Todos los datos son ficticios. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase6DataTest {
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.of(2026, 12, 15)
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

    @Before fun setUp() {
        AllThisData.reset()
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        db = AllThisDatabase.inMemory(ctx)
        data = AllThisData.init(ctx, { noScheduler }, db) { now }
        data.keyWrapper = InsecureTestWrapper(5)
        runBlocking { data.finance.ensureCategories() }
    }

    @After fun tearDown() { db.close(); AllThisData.reset() }

    // ---------------- Familia
    @Test fun `el cumpleanos es una cuenta atras anual que sigue a la persona`(): Unit = runBlocking {
        val id = data.family.saveMember(FamilyMember(name = "Ana", relation = FamilyRelation.CHILD, birthDate = LocalDate.of(2017, 12, 20)))
        val m = data.family.member(id)!!
        val ev = data.events.get(m.birthdayEventId!!)!!
        assertEquals("Cumpleaños de Ana", ev.title)
        assertEquals(RecurrenceType.YEARLY, ev.recurrence.type)
        assertEquals(ms(LocalDate.of(2026, 12, 20), 9), ev.targetAt)
        assertEquals(2, data.events.getAlerts(ev.id).size)
        assertEquals(FamilyEventKind.BIRTHDAY, data.family.observeFamilyEvents().first().single().kind)
        // Cambiar el nombre actualiza el mismo evento (no crea otro).
        data.family.saveMember(m.copy(name = "Ana María"))
        assertEquals(1, data.events.observeEvents().first().size)
        assertEquals("Cumpleaños de Ana María", data.events.get(ev.id)!!.title)
        // Un acontecimiento familiar enlazado a la persona.
        val school = data.family.saveFamilyEvent(
            CountdownEvent(title = "Función", anchor = LocalDateTime.of(today.plusDays(5), LocalTime.of(17, 0)), zone = zone, startAt = 0),
            emptyList(), id, FamilyEventKind.SCHOOL,
        )
        assertEquals("Familia", data.events.get(school)!!.category)
        // Quitar la fecha borra el cumpleaños; borrar a la persona conserva sus otros acontecimientos.
        data.family.saveMember(data.family.member(id)!!.copy(birthDate = null))
        assertNull(data.events.get(ev.id)); assertNull(data.family.member(id)!!.birthdayEventId)
        data.family.deleteMember(id)
        val left = data.family.observeFamilyEvents().first().single()
        assertEquals(school, left.event.id); assertNull(left.memberId)
    }

    // ---------------- Salud
    @Test fun `avisos de toma de las proximas 48 horas y sin dosis inventadas`(): Unit = runBlocking {
        val id = data.health.saveMed(Medication(name = "Med X", dose = "1 comprimido", times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)), startDate = today))
        val doses = data.tasks.allRaw().filter { it.ownerModule == ModuleIds.HEALTH }.sortedBy { it.dueAt }
        // 12:00 de hoy → hoy 20:00, mañana 08:00 y 20:00, pasado 08:00.
        assertEquals(listOf(ms(today, 20), ms(today.plusDays(1), 8), ms(today.plusDays(1), 20), ms(today.plusDays(2), 8)), doses.map { it.dueAt })
        assertTrue(doses.all { it.title == "Toma: Med X" && it.notes == "1 comprimido" && it.notify })
        // Repetir no duplica.
        data.health.refreshAllDoses()
        assertEquals(4, data.tasks.allRaw().count { it.ownerModule == ModuleIds.HEALTH })
        // Dos días después: las pasadas de más de 24 h se retiran y entran las nuevas.
        now += 2 * 86_400_000L
        data.health.refreshAllDoses()
        val after = data.tasks.allRaw().filter { it.ownerModule == ModuleIds.HEALTH }.mapNotNull { it.dueAt }.sorted()
        assertTrue(after.first() >= now - 86_400_000L)
        assertEquals(ms(today.plusDays(4), 8), after.last())
        // Sin avisos → no queda ninguna toma futura; borrar el medicamento no deja recordatorios huérfanos.
        data.health.saveMed(data.health.med(id)!!.copy(notify = false))
        assertTrue(data.tasks.allRaw().filter { it.ownerModule == ModuleIds.HEALTH }.all { it.dueAt!! < now })
        data.health.deleteMed(id)
        assertTrue(data.tasks.allRaw().none { it.ownerModule == ModuleIds.HEALTH })
    }

    @Test fun `cita con aviso el dia antes y sin aviso si se elige`(): Unit = runBlocking {
        val at = ms(today.plusDays(3), 9, 30)
        val id = data.health.saveAppointment(HealthAppointment(title = "Dentista", place = "Clínica", at = at))
        val t = data.tasks.get(data.health.appointment(id)!!.reminderTaskId!!)!!
        assertEquals(at - 86_400_000L, t.dueAt); assertEquals("Cita: Dentista", t.title); assertEquals(ModuleIds.HEALTH, t.ownerModule)
        data.health.saveAppointment(data.health.appointment(id)!!.copy(remindMinutesBefore = 0))
        assertNull(data.health.appointment(id)!!.reminderTaskId)
        assertTrue(data.tasks.allRaw().none { it.ownerModule == ModuleIds.HEALTH })
    }

    // ---------------- Hogar
    @Test fun `garantia, mantenimiento y gasto del hogar enlazado con finanzas`(): Unit = runBlocking {
        val item = data.home.saveItem(HomeItem(name = "Lavadora", room = "Cocina", purchaseDate = LocalDate.of(2025, 1, 10), warrantyMonths = 36, priceCents = 39_900))
        val w = data.tasks.get(data.home.item(item)!!.warrantyTaskId!!)!!
        assertEquals(ms(LocalDate.of(2028, 1, 10).minusDays(30)), w.dueAt); assertEquals(ModuleIds.HOME, w.ownerModule)
        val m = data.home.saveMaintenance(HomeMaintenanceItem(itemId = item, title = "Revisión", intervalMonths = 12, nextDue = today))
        data.home.markMaintenanceDone(m, today, 8_000, "Técnico Ejemplo", "", toFinance = true)
        val after = data.home.maintenance(m)!!
        assertEquals(today, after.lastDone); assertEquals(today.plusYears(1), after.nextDue)
        assertEquals(ms(today.plusYears(1)), data.tasks.get(after.reminderTaskId!!)!!.dueAt)
        val log = data.home.observeLogs().first().single()
        val tx = data.finance.transaction(log.transactionId!!)!!
        assertEquals(8_000L, tx.amountCents); assertEquals(TxSource.HOME, tx.source); assertEquals("hogar", tx.categoryKey)
        val csv = data.home.inventoryCsv()
        assertTrue(csv.startsWith("Objeto;Categoría;Estancia")); assertTrue(csv.contains("Lavadora;Otro;Cocina"))
        // Borrar el objeto quita sus avisos y mantenimientos, pero el historial y el gasto se conservan.
        data.home.deleteItem(item)
        assertTrue(data.tasks.allRaw().none { it.ownerModule == ModuleIds.HOME })
        assertNull(data.home.observeLogs().first().single().itemId)
        assertNotNull(data.finance.transaction(tx.id))
    }

    // ---------------- Pedidos
    @Test fun `plazo de devolucion, garantia y gasto sin duplicar`(): Unit = runBlocking {
        val bank = data.finance.save(FinTransaction(amountCents = 4_999, merchant = "Tienda Online", occurredAt = ms(today.minusDays(6), 18), source = TxSource.NOTIFICATION))
        val id = data.orders.save(Order(product = "Auriculares", store = "Tienda Online", amountCents = 4_999, orderDate = today.minusDays(6), status = OrderStatus.SHIPPED), toFinance = true)
        assertEquals(bank, data.orders.get(id)!!.transactionId)
        assertNull("sin entrega no hay plazo de devolución", data.orders.get(id)!!.returnTaskId)
        data.orders.markDelivered(id, today.minusDays(2))
        val o = data.orders.get(id)!!
        assertEquals(today.plusDays(12), o.returnDeadline)
        assertEquals(ms(today.plusDays(9)), data.tasks.get(o.returnTaskId!!)!!.dueAt)
        assertEquals(today.minusDays(2).plusYears(3), o.warrantyEnd)
        assertEquals(1, data.finance.observeTransactions().first().size)
        // Devuelto: desaparecen los avisos y la garantía.
        data.orders.setStatus(id, OrderStatus.RETURNED)
        assertTrue(data.tasks.allRaw().none { it.ownerModule == ModuleIds.ORDERS })
        assertTrue(data.orders.observeWarranties().first().none { it.source == WarrantyEntry.Source.ORDER })
        // Las garantías juntan pedidos y hogar, sin repetir objetos que vienen de un pedido.
        val o2 = data.orders.save(Order(product = "Tele", orderDate = today, status = OrderStatus.DELIVERED, deliveredDate = today), toFinance = false)
        data.home.saveItem(HomeItem(name = "Tele", purchaseDate = today, warrantyMonths = 36, orderId = o2))
        data.home.saveItem(HomeItem(name = "Horno", purchaseDate = today.minusYears(1), warrantyMonths = 36))
        val ws = data.orders.observeWarranties().first()
        assertEquals(listOf("Horno", "Tele"), ws.map { it.title })
        data.orders.delete(id)
        assertNotNull("el gasto se conserva en Finanzas", data.finance.transaction(bank))
    }

    // ---------------- Buscador y demo
    @Test fun `buscador encuentra la fase 6 y la demo se elimina por completo`(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        data.searchIndexer.start(scope)
        data.demo6.seed()
        var found = false
        repeat(50) {
            if (!found) {
                delay(100)
                found = !data.search.search("lavadora").groups[SearchCategory.HOME].isNullOrEmpty()
            }
        }
        assertTrue(found)
        assertFalse(data.search.search("auriculares").groups[SearchCategory.ORDERS].isNullOrEmpty())
        assertFalse(data.search.search("persona ejemplo").groups[SearchCategory.FAMILY].isNullOrEmpty())
        assertFalse(data.search.search("revision ejemplo").groups[SearchCategory.HEALTH].isNullOrEmpty())
        assertTrue("la salud de ejemplo no avisa", data.tasks.allRaw().none { it.ownerModule == ModuleIds.HEALTH })
        data.demo6.removeDemo()
        assertTrue(data.family.observeMembers().first().isEmpty())
        assertTrue(data.family.observeFamilyEvents().first().isEmpty())
        assertTrue(data.events.observeEvents().first().isEmpty())
        assertTrue(data.health.observeMeds().first().isEmpty() && data.health.observeAppointments().first().isEmpty() && data.health.observeRecords().first().isEmpty())
        assertTrue(data.home.observeItems().first().isEmpty() && data.home.observeMaintenance().first().isEmpty())
        assertTrue(data.orders.observeOrders().first().isEmpty())
        assertTrue("sin recordatorios huérfanos", data.tasks.allRaw().none { it.ownerModule in setOf(ModuleIds.HOME, ModuleIds.ORDERS, ModuleIds.HEALTH) })
        scope.cancel()
    }
}
