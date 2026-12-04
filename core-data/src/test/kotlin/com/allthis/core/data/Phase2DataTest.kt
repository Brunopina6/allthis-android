package com.allthis.core.data

import androidx.test.core.app.ApplicationProvider
import com.allthis.core.data.model.DocumentCategory
import com.allthis.core.data.model.InboxStatus
import com.allthis.core.data.model.OcrState
import com.allthis.core.data.repository.SearchCategory
import com.allthis.core.database.AllThisDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase2DataTest {
    private var now = 1_780_000_000_000L
    private lateinit var db: AllThisDatabase
    private lateinit var data: AllThisData
    private var ocrEnqueued = 0
    private val scheduledTasks = mutableListOf<Long>()
    private val scheduler = object : ReminderScheduler {
        override suspend fun scheduleEvent(eventId: Long) {}
        override suspend fun cancelEvent(eventId: Long, alertIds: List<Long>) {}
        override suspend fun scheduleTask(taskId: Long) { scheduledTasks += taskId }
        override suspend fun cancelTask(taskId: Long) {}
        override suspend fun rescheduleAll() {}
        override fun canScheduleExact() = true
    }

    @Before fun setUp() {
        AllThisData.reset()
        db = AllThisDatabase.inMemory(ApplicationProvider.getApplicationContext())
        data = AllThisData.init(ApplicationProvider.getApplicationContext(), { scheduler }, db) { now }
        data.ocrScheduler = com.allthis.core.data.repository.OcrScheduler { ocrEnqueued++ }
    }

    @After fun tearDown() { db.close(); AllThisData.reset() }

    private fun bytes(n: Int, seed: Int) = ByteArray(n) { ((it * 31 + seed) % 251).toByte() }

    @Test fun `archivo grande se copia por bloques y se deduplica por sha256`() = runBlocking {
        val content = bytes(3 * 1024 * 1024 + 17, 1)
        var lastProgress = 0L
        val a = data.files.store(ByteArrayInputStream(content), "Contrato alquiler.pdf", "application/pdf", content.size.toLong()) { c, _ -> lastProgress = c }
        assertFalse(a.duplicate)
        assertEquals(content.size.toLong(), lastProgress)
        assertEquals(content.size.toLong(), data.files.fileOf(a.file).length())
        assertEquals(64, a.file.sha256.length)
        val b = data.files.store(ByteArrayInputStream(content), "copia.pdf", "application/pdf", null) { _, _ -> }
        assertTrue(b.duplicate)
        assertEquals(a.file.id, b.file.id)
        val c = data.files.store(ByteArrayInputStream(bytes(100, 2)), "otro.pdf", "application/pdf", null) { _, _ -> }
        assertFalse(c.duplicate)
    }

    @Test fun `documento con pdf queda pendiente de ocr y el archivo solo se borra sin referencias`() = runBlocking {
        val f = data.files.store(ByteArrayInputStream(bytes(2000, 3)), "nomina_julio.pdf", "application/pdf", null) { _, _ -> }.file
        val d1 = data.documents.createFromFile(f, "", DocumentCategory.PAYROLL)
        val d2 = data.documents.createFromFile(f, "Copia", DocumentCategory.PAYROLL)
        assertEquals("Nomina julio", data.documents.get(d1)!!.title)
        assertEquals(OcrState.PENDING, data.documents.get(d1)!!.ocrState)
        assertEquals(2, ocrEnqueued)
        val path = data.files.fileOf(f)
        data.documents.delete(d1)
        assertTrue("sigue en uso por d2", path.exists())
        data.documents.delete(d2)
        assertFalse(path.exists())
        val zip = data.files.store(ByteArrayInputStream(bytes(10, 4)), "a.zip", "application/zip", null) { _, _ -> }.file
        assertEquals(OcrState.UNSUPPORTED, data.documents.get(data.documents.createFromFile(zip, "", DocumentCategory.OTHER))!!.ocrState)
    }

    @Test fun `caducidad crea un recordatorio que se actualiza y se elimina`() = runBlocking {
        val zone = ZoneId.systemDefault()
        now = LocalDate.of(2026, 12, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val expires = LocalDate.of(2027, 3, 10).atStartOfDay(zone).toInstant().toEpochMilli()
        val id = data.documents.createLink("https://ejemplo.es", "Pasaporte")
        val doc = data.documents.get(id)!!
        data.documents.save(doc.copy(expiresAt = expires, remindDaysBefore = 30))
        val taskId = data.documents.get(id)!!.reminderTaskId
        assertNotNull(taskId)
        val task = data.tasks.get(taskId!!)!!
        assertEquals("Renovar: Pasaporte", task.title)
        assertEquals(LocalDate.of(2027, 2, 8).atTime(10, 0).atZone(zone).toInstant().toEpochMilli(), task.dueAt)
        assertTrue(task.notify); assertTrue(scheduledTasks.contains(taskId))
        data.documents.save(data.documents.get(id)!!.copy(remindDaysBefore = null))
        assertNull(data.tasks.get(taskId))
        assertNull(data.documents.get(id)!!.reminderTaskId)
    }

    @Test fun `vaciar mi mente crea asuntos y se organizan sin borrar nada`() = runBlocking {
        val ids = data.inbox.capture("comprar pan\n- llamar al banco mañana a las 9\nidea: huerto en la terraza", split = true)
        assertEquals(3, ids.size)
        val sug = data.inbox.suggest("llamar al banco mañana a las 9")
        assertEquals(9, sug.due!!.hour)
        val taskId = data.inbox.toTask(ids[1], "Llamar al banco", sug.due, true, true)
        assertEquals(InboxStatus.ORGANIZED, data.inbox.get(ids[1])!!.status)
        assertEquals("TASK", data.inbox.get(ids[1])!!.organizedType)
        assertTrue(data.tasks.get(taskId)!!.notify)
        val noteId = data.inbox.toNote(ids[2], "Huerto")
        assertEquals("idea: huerto en la terraza", data.notes.get(noteId)!!.body)
        data.inbox.archive(ids[0])
        assertEquals(3, data.inbox.observeItems().first().size)
    }

    @Test fun `ics exporta e importa sin duplicar`() = runBlocking {
        data.inbox.capture("x", false)
        val zone = ZoneId.systemDefault()
        data.events.save(com.allthis.core.data.model.CountdownEvent(title = "Boda", anchor = java.time.LocalDateTime.of(2027, 6, 5, 12, 0), zone = zone, startAt = now), emptyList())
        data.tasks.save(com.allthis.core.data.model.TaskItem(title = "Pagar IBI", dueAt = now + 86_400_000))
        val out = ByteArrayOutputStream()
        assertEquals(2, data.ics.export(out))
        val again = data.ics.import(ByteArrayInputStream(out.toByteArray()))
        assertEquals(0, again.events + again.tasks); assertEquals(2, again.duplicates)
        val text = String(out.toByteArray()).replace("Boda", "Bautizo").replace("Pagar IBI", "Pagar agua")
        val r = data.ics.import(ByteArrayInputStream(text.toByteArray()))
        assertEquals(1, r.events); assertEquals(1, r.tasks)
    }

    @Test fun `buscador encuentra texto ocr de documentos e inbox y sugiere palabras`() = runBlocking {
        val f = data.files.store(ByteArrayInputStream(bytes(50, 9)), "scan.jpg", "image/jpeg", null) { _, _ -> }.file
        val id = data.documents.createFromFile(f, "Factura", DocumentCategory.INVOICES)
        data.documents.setOcr(id, "Electrodomésticos López — lavadora modelo X 499 €", OcrState.DONE)
        data.inbox.capture("Revisar garantía de la lavadora", false)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        data.searchIndexer.start(scope)
        Thread.sleep(800)
        scope.cancel()
        val r = data.search.search("factura lavadora")
        assertEquals(listOf(SearchCategory.DOCUMENTS), r.groups.keys.toList())
        assertEquals(2, data.search.search("lavadora").total)
        assertEquals(1, data.search.search("lavadora", only = SearchCategory.INBOX).total)
        assertTrue(data.search.suggestions("fact").contains("factura"))
        data.search.remember("lavadora")
        assertEquals(listOf("lavadora"), data.search.observeHistory().first())
    }
}
