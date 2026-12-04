package com.allthis.core.data

import androidx.test.core.app.ApplicationProvider
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.model.FinBudget
import com.allthis.core.data.model.FinSubscription
import com.allthis.core.data.model.FinTransaction
import com.allthis.core.data.model.WorkAbsence
import com.allthis.core.data.model.WorkJob
import com.allthis.core.data.model.WorkPayslip
import com.allthis.core.data.repository.FinanceAlerts
import com.allthis.core.data.repository.IngestResult
import com.allthis.core.data.repository.ReceiptDraft
import com.allthis.core.data.repository.SearchCategory
import com.allthis.core.database.AllThisDatabase
import com.allthis.core.finance.AbsenceReason
import com.allthis.core.finance.BankNotificationParser
import com.allthis.core.finance.BillingPeriod
import com.allthis.core.finance.ParseOutcome
import com.allthis.core.finance.QtyUnit
import com.allthis.core.finance.RawNotification
import com.allthis.core.finance.ReceiptLine
import com.allthis.core.finance.TxStatus
import com.allthis.core.security.InsecureTestWrapper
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
import java.time.ZoneId

/**
 * Fase 4: finanzas y trabajo con base de datos real en memoria.
 * Todos los comercios, empresas e importes son FICTICIOS (sufijo «Prueba»).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase4DataTest {
    private val zone = ZoneId.systemDefault()
    private var now = LocalDateTime.of(2026, 12, 15, 12, 0).atZone(zone).toInstant().toEpochMilli()
    private lateinit var db: AllThisDatabase
    private lateinit var data: AllThisData
    private val alerts = mutableListOf<Int>()

    private val noScheduler = object : ReminderScheduler {
        override suspend fun scheduleEvent(eventId: Long) {}
        override suspend fun cancelEvent(eventId: Long, alertIds: List<Long>) {}
        override suspend fun scheduleTask(taskId: Long) {}
        override suspend fun cancelTask(taskId: Long) {}
        override suspend fun rescheduleAll() {}
        override fun canScheduleExact() = true
    }

    @Before fun setUp() {
        AllThisData.reset()
        db = AllThisDatabase.inMemory(ApplicationProvider.getApplicationContext())
        data = AllThisData.init(ApplicationProvider.getApplicationContext(), { noScheduler }, db) { now }
        data.keyWrapper = InsecureTestWrapper(11)
        data.financeAlerts = FinanceAlerts { _, _, percent, _, _ -> alerts += percent }
        runBlocking { data.finance.ensureCategories() }
    }

    @After fun tearDown() { db.close(); AllThisData.reset() }

    private fun indexNow() {
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
        data.searchIndexer.start(scope)
        Thread.sleep(1000)
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    private fun notif(text: String, pkg: String = "com.kutxabank.android", at: Long = now, key: String = "k1") =
        (BankNotificationParser.parse(RawNotification(pkg, "Aviso", text, postedAt = at, key = key)) as ParseOutcome.Operation).op

    @Test fun notification_ingest_classifies_and_ignores_repeats(): Unit = runBlocking {
        val op = notif("Compra con tarjeta ****1234 en MERCADONA PRUEBA por 23,45 EUR")
        val first = data.finance.ingest(op) as IngestResult.Saved
        val tx = data.finance.transaction(first.id)!!
        assertEquals(2345L, tx.amountCents)
        assertEquals("supermercados", tx.categoryKey)
        assertTrue(tx.categoryAuto)
        assertEquals("1234", tx.cardLast4)
        // La misma notificación reenviada no crea otro gasto.
        assertTrue(data.finance.ingest(op) is IngestResult.Repeated)
        // Google Wallet avisa de la misma compra: queda como posible duplicado, no como gasto nuevo.
        val wallet = notif("23,45 € con Visa •••• 1234", pkg = "com.google.android.apps.walletnfcrel", at = now + 60_000, key = "w1")
            .copy(merchant = "Mercadona Prueba")
        val dup = data.finance.ingest(wallet)
        assertTrue("$dup", dup is IngestResult.PossibleDuplicate)
        val all = data.finance.observeTransactions().first()
        assertEquals(1, all.count { it.status.counts })
    }

    @Test fun learned_category_reclassifies_automatic_items(): Unit = runBlocking {
        val a = (data.finance.ingest(notif("Compra en BAR PRUEBA por 3,20 EUR", key = "a")) as IngestResult.Saved).id
        now += 3_600_000
        val b = (data.finance.ingest(notif("Compra en BAR PRUEBA por 2,80 EUR", at = now, key = "b")) as IngestResult.Saved).id
        val tx = data.finance.transaction(a)!!
        data.finance.save(tx.copy(categoryKey = "cafeterias"), userCategory = true)
        assertEquals("cafeterias", data.finance.transaction(b)!!.categoryKey)
        now += 3_600_000
        val c = (data.finance.ingest(notif("Compra en BAR PRUEBA por 1,50 EUR", at = now, key = "c")) as IngestResult.Saved).id
        assertEquals("cafeterias", data.finance.transaction(c)!!.categoryKey)
    }

    @Test fun budget_alerts_fire_once_per_threshold(): Unit = runBlocking {
        data.finance.saveBudget(FinBudget(categoryKey = "supermercados", limitCents = 10_000))
        data.finance.save(FinTransaction(amountCents = 5_200, merchant = "Super Prueba", categoryKey = "supermercados", occurredAt = now), userCategory = true)
        // Avisa una vez al pasar el umbral del 50 % (con el porcentaje real gastado).
        assertEquals(listOf(52), alerts)
        data.finance.save(FinTransaction(amountCents = 100, merchant = "Super Prueba", categoryKey = "supermercados", occurredAt = now), userCategory = true)
        assertEquals(listOf(52), alerts)
        data.finance.save(FinTransaction(amountCents = 5_000, merchant = "Super Prueba", categoryKey = "supermercados", occurredAt = now), userCategory = true)
        assertEquals(2, alerts.size)
        assertTrue(alerts.last() >= 100)
    }

    @Test fun receipt_links_to_existing_expense_without_duplicating(): Unit = runBlocking {
        val txId = data.finance.save(FinTransaction(amountCents = 1_234, merchant = "Supermercado Prueba", categoryKey = "supermercados", occurredAt = now), userCategory = true)
        val rid = data.finance.saveReceipt(ReceiptDraft("SUPERMERCADO PRUEBA", now + 600_000, 1_234, listOf(
            ReceiptLine("LECHE PRUEBA 1L", 2000, QtyUnit.UNIT, 100, 200), ReceiptLine("PAN PRUEBA", 1000, QtyUnit.UNIT, 1034, 1034),
        ), documentId = null))
        assertEquals(1, data.finance.observeTransactions().first().size)
        assertEquals(rid, data.finance.transaction(txId)!!.receiptId)
        val prices = data.finance.observePrices().first()
        assertEquals(2, prices.size)
        assertEquals(100L, prices.first { it.productName.startsWith("LECHE") }.unitPriceCents)
    }

    @Test fun subscription_creates_reminder_and_hides_detail_when_protected(): Unit = runBlocking {
        val id = data.finance.saveSubscription(FinSubscription(name = "Streaming Prueba", amountCents = 999, period = BillingPeriod.MONTHLY, nextCharge = LocalDate.of(2026, 12, 20)))
        val s = data.finance.observeSubscriptions().first().single { it.id == id }
        val task = data.tasks.get(s.reminderTaskId!!)!!
        assertTrue(task.title.contains("Streaming Prueba"))
        data.security.setModuleProtected(ModuleIds.FINANCES, true)
        data.finance.saveSubscription(s.copy(amountCents = 1_099))
        // 0.5.0: el texto real se guarda siempre y se oculta al mostrarlo mientras Finanzas está bloqueado.
        val hidden = data.tasks.observeTasks().first().single { it.id == s.reminderTaskId }
        assertTrue(hidden.masked)
        assertFalse(hidden.title.contains("Streaming"))
        assertFalse(hidden.notes.contains("10,99"))
        assertTrue(data.tasks.get(s.reminderTaskId)!!.notes.contains("10,99"))
        assertEquals(2, data.finance.observeSubscriptionPrices().first()[id]!!.size)
        data.security.setModuleProtected(ModuleIds.FINANCES, false)
    }

    @Test fun payslip_is_searchable_by_month_and_absences_hide_sensitive_reasons(): Unit = runBlocking {
        val job = data.work.saveJob(WorkJob(company = "Empresa Prueba S.L."))
        data.work.savePayslip(WorkPayslip(jobId = job, year = 2027, month = 7, company = "Empresa Prueba S.L.", netCents = 150_000, note = "nota privada prueba"))
        data.work.saveAbsence(WorkAbsence(jobId = job, start = LocalDate.of(2026, 11, 3), end = LocalDate.of(2026, 11, 5), reason = AbsenceReason.SICK_LEAVE, notes = "detalle medico prueba"))
        indexNow()
        val r = data.search.search("nomina de julio de 2027")
        val hit = r.groups[SearchCategory.WORK]?.firstOrNull()
        assertNotNull("$r", hit)
        assertEquals("payslip", hit!!.kind)
        assertTrue(data.search.search("baja medica").groups[SearchCategory.WORK].isNullOrEmpty())
        // Las notas se guardan cifradas en la base de datos.
        db.openHelper.readableDatabase.query("SELECT notes FROM work_absences").use { c -> c.moveToFirst(); assertTrue(c.getString(0).startsWith("enc1:")) }
        db.openHelper.readableDatabase.query("SELECT note FROM work_payslips").use { c -> c.moveToFirst(); assertTrue(c.getString(0).startsWith("enc1:")) }
        assertEquals("detalle medico prueba", data.work.observeAbsences().first().single().notes)
        // Con Trabajo protegido y bloqueado, el buscador no devuelve nada del módulo.
        val locked = data.search.search("nomina julio 2027", locked = setOf(ModuleIds.WORK))
        assertNull(locked.groups[SearchCategory.WORK])
    }

    @Test fun demo_data_is_marked_and_removable(): Unit = runBlocking {
        val before = data.finance.observeTransactions().first().size
        data.demo4.seed()
        assertTrue(data.finance.observeTransactions().first().all { it.isDemo })
        assertTrue(data.finance.observeReceipts().first().all { it.isDemo })
        data.demo4.removeDemo()
        assertEquals(before, data.finance.observeTransactions().first().size)
        assertTrue(data.finance.observeSubscriptions().first().isEmpty())
        assertTrue(data.work.observeJobs().first().isEmpty())
        assertTrue(data.work.observePayslips().first().isEmpty())
        assertTrue(data.finance.observeLoans().first().isEmpty())
    }

    @Test fun duplicate_status_is_not_counted() {
        assertFalse(TxStatus.DUPLICATE.counts)
        assertTrue(TxStatus.CONFIRMED.counts)
    }
}
