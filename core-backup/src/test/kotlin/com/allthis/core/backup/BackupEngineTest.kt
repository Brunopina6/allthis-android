package com.allthis.core.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.allthis.core.common.time.AlertOffset
import com.allthis.core.common.time.OffsetUnit
import com.allthis.core.common.time.Recurrence
import com.allthis.core.common.time.RecurrenceType
import com.allthis.core.data.AllThisData
import com.allthis.core.data.ReminderScheduler
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.DocumentCategory
import com.allthis.core.data.model.EventAlert
import com.allthis.core.data.model.Note
import com.allthis.core.data.model.OcrState
import com.allthis.core.data.model.TaskItem
import com.allthis.core.database.AllThisDatabase
import com.allthis.core.security.InsecureTestWrapper
import com.allthis.core.security.SecureStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackupEngineTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private var now = 1_780_000_000_000L
    private lateinit var db: AllThisDatabase
    private lateinit var data: AllThisData
    private lateinit var engine: BackupEngine
    private var rescheduled = 0
    private val scheduler = object : ReminderScheduler {
        override suspend fun scheduleEvent(eventId: Long) {}
        override suspend fun cancelEvent(eventId: Long, alertIds: List<Long>) {}
        override suspend fun scheduleTask(taskId: Long) {}
        override suspend fun cancelTask(taskId: Long) {}
        override suspend fun rescheduleAll() { rescheduled++ }
        override fun canScheduleExact() = true
    }
    private val pwd get() = BackupKey.Password("recuperación segura 2026".toCharArray(), iterations = 1000)

    private fun newData(seed: Byte = 7) {
        AllThisData.reset()
        data = AllThisData.init(ctx, { scheduler }, db) { now }
        data.keyWrapper = InsecureTestWrapper(seed)
        engine = BackupEngine(data, "0.3.0-test")
    }

    @Before fun setUp() {
        File(ctx.noBackupFilesDir, "secrets").deleteRecursively()
        listOf("store", "photos", "vault", "backup-safety", "restore-staging", "restore-old").forEach { File(ctx.filesDir, it).deleteRecursively() }
        db = AllThisDatabase.inMemory(ctx)
        newData()
    }

    @After fun tearDown() { db.close(); AllThisData.reset() }

    private fun bytes(n: Int, seed: Int) = ByteArray(n) { ((it * 31 + seed) % 251).toByte() }

    private class Seeded(val eventId: Long, val docId: Long, val vaultId: Long, val noteId: Long, val photo: ByteArray, val fileBytes: ByteArray, val vaultBytes: ByteArray)

    private fun seed(): Seeded = runBlocking {
        val zone = ZoneId.of("Europe/Madrid")
        val photo = bytes(5000, 1)
        val photoFile = File(ctx.filesDir, "photos/boda.jpg").apply { parentFile?.mkdirs(); writeBytes(photo) }
        val eventId = data.events.save(
            CountdownEvent(title = "Boda de Ana", photoPath = photoFile.absolutePath, anchor = LocalDateTime.of(2027, 6, 5, 12, 0), zone = zone,
                recurrence = Recurrence(RecurrenceType.YEARLY, 1), startAt = now),
            listOf(EventAlert(offset = AlertOffset(1, OffsetUnit.DAYS, 9 * 60)), EventAlert(offset = AlertOffset(0, OffsetUnit.MINUTES))),
        )
        data.tasks.save(TaskItem(title = "Pagar IBI", dueAt = now + 86_400_000, hasTime = true))
        val noteId = data.notes.save(Note(title = "Ideas", body = "Huerto en la terraza ñ €", folder = "Casa"))
        val fileBytes = bytes(200_000, 2)
        val f = data.files.store(ByteArrayInputStream(fileBytes), "contrato.pdf", "application/pdf", null) { _, _ -> }.file
        val docId = data.documents.createFromFile(f, "Contrato alquiler", DocumentCategory.HOME)
        data.documents.setOcr(docId, "arrendador arrendatario", OcrState.DONE)
        val vaultBytes = bytes(90_000, 3)
        val vf = data.files.store(ByteArrayInputStream(vaultBytes), "nomina.pdf", "application/pdf", null) { _, _ -> }.file
        val vaultId = data.documents.createFromFile(vf, "Nómina julio", DocumentCategory.PAYROLL, description = "Empresa S.L.")
        data.documents.setOcr(vaultId, "salario base 1850", OcrState.DONE)
        data.documents.moveToVault(vaultId)
        data.inbox.capture("llamar al fontanero", split = false)
        data.prefs.setSnoozeMinutes(25)
        data.prefs.setModuleEnabled("notes", false)
        Seeded(eventId, docId, vaultId, noteId, photo, fileBytes, vaultBytes)
    }

    private fun export(key: BackupKey = pwd): ByteArray {
        val out = ByteArrayOutputStream()
        runBlocking { engine.export(out, key) }
        return out.toByteArray()
    }

    private suspend fun wipeAndReplaceWithOtherData() {
        db.clearAllTables()
        listOf("store", "photos", "vault").forEach { File(ctx.filesDir, it).deleteRecursively() }
        data.notes.save(Note(title = "Nota nueva tras perder el móvil"))
        data.prefs.setSnoozeMinutes(5)
    }

    private fun assertRestored(s: Seeded) = runBlocking {
        val ev = data.events.get(s.eventId)!!
        assertEquals("Boda de Ana", ev.title)
        assertEquals(2, data.events.getAlerts(s.eventId).size)
        assertEquals(RecurrenceType.YEARLY, ev.recurrence.type)
        val photo = File(ev.photoPath!!)
        assertTrue(photo.absolutePath.startsWith(ctx.filesDir.absolutePath))
        assertArrayEquals(s.photo, photo.readBytes())
        assertEquals("Casa", data.notes.get(s.noteId)!!.folder)
        assertEquals("Huerto en la terraza ñ €", data.notes.get(s.noteId)!!.body)
        assertEquals(1, db.taskDao().getAll().size)
        val doc = data.documents.get(s.docId)!!
        assertArrayEquals(s.fileBytes, data.files.fileOf(doc.file!!).readBytes())
        assertEquals("arrendador arrendatario", doc.ocrText)
        val v = data.documents.get(s.vaultId)!!
        assertTrue(v.vault)
        assertEquals("salario base 1850", v.ocrText)
        assertEquals("Empresa S.L.", v.description)
        assertArrayEquals(s.vaultBytes, data.files.openPlain(v.file!!).use { it.readBytes() })
        assertFalse("el archivo de la bóveda sigue cifrado en disco", data.files.fileOf(v.file!!).readBytes().contentEquals(s.vaultBytes))
        assertEquals(1, data.inbox.observeItems().first().size)
        assertEquals(25, data.prefs.current().snoozeMinutes)
        assertTrue("notes" in data.prefs.current().disabledModules)
        assertEquals(listOf(s.docId), data.documents.observeDocuments().first().map { it.id })
        assertEquals(listOf(s.vaultId), data.documents.observeVault().first().map { it.id })
    }

    @Test fun `copia completa, perdida de datos, restauracion y deshacer`() = runBlocking {
        val s = seed()
        val backup = export()
        assertFalse("la copia no contiene texto legible", String(backup, Charsets.ISO_8859_1).contains("Boda de Ana"))

        val manifest = engine.inspect({ backup.inputStream() }, pwd)
        assertEquals(1, manifest.count("events")); assertEquals(2, manifest.count("event_alerts")); assertEquals(2, manifest.count("documents"))
        assertEquals(3, manifest.fileCount) // contrato + bóveda + foto
        assertEquals(0, manifest.missingFiles)

        wipeAndReplaceWithOtherData()
        assertTrue(engine.hasUserData())
        val report = engine.restore({ backup.inputStream() }, pwd)
        assertTrue(report.safetyCopyMade)
        assertTrue(rescheduled > 0)
        assertRestored(s)
        assertFalse(File(ctx.filesDir, "restore-staging").exists())
        assertFalse(File(ctx.filesDir, "restore-old").exists())

        // Deshacer devuelve exactamente el estado anterior a restaurar.
        assertTrue(engine.canUndo())
        engine.undoLastRestore()
        assertEquals(listOf("Nota nueva tras perder el móvil"), data.notes.observeNotes().first().map { it.title })
        assertEquals(0, db.eventDao().getAll().size)
        assertEquals(5, data.prefs.current().snoozeMinutes)
        assertFalse(engine.canUndo())
    }

    @Test fun `contrasena incorrecta o copia danada no cambian nada`() = runBlocking {
        seed()
        val backup = export()
        wipeAndReplaceWithOtherData()
        val before = data.notes.observeNotes().first()
        val wrong = BackupKey.Password("no es la contraseña".toCharArray(), 1000)
        expectFailure("Contraseña incorrecta") { engine.restore({ backup.inputStream() }, wrong) }
        val damaged = backup.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
        expectFailure("dañada") { engine.restore({ damaged.inputStream() }, pwd) }
        val truncated = backup.copyOf(backup.size - 100)
        expectFailure("incompleta") { engine.restore({ truncated.inputStream() }, pwd) }
        expectFailure("no es una copia") { engine.inspect({ "hola".toByteArray().inputStream() }, pwd) }
        assertEquals(before, data.notes.observeNotes().first())
        assertFalse(File(ctx.filesDir, "restore-staging").exists())
        assertFalse("sin restauración no hay nada que deshacer", engine.canUndo())
    }

    @Test fun `restaurar en otro telefono vuelve a cifrar la boveda con la clave nueva`() = runBlocking {
        val s = seed()
        val backup = export()
        // «Teléfono nuevo»: otra clave de Keystore y sin secretos ni archivos previos.
        db.clearAllTables()
        listOf("store", "photos", "vault").forEach { File(ctx.filesDir, it).deleteRecursively() }
        File(ctx.noBackupFilesDir, "secrets").deleteRecursively()
        newData(seed = 42)
        assertFalse(engine.hasUserData())
        val r = engine.restore({ backup.inputStream() }, pwd)
        assertFalse("con la app vacía no hace falta copia previa", r.safetyCopyMade)
        assertRestored(s)
    }

    @Test fun `una restauracion interrumpida tras confirmar los datos se completa al abrir`() {
        val staging = File(ctx.filesDir, "restore-staging")
        File(staging, "store/ab/x.pdf").apply { parentFile?.mkdirs(); writeText("nuevo") }
        File(ctx.filesDir, "store/cd/viejo.pdf").apply { parentFile?.mkdirs(); writeText("viejo") }
        File(staging, "COMMITTED").writeText("1")
        engine.recoverInterrupted()
        assertEquals("nuevo", File(ctx.filesDir, "store/ab/x.pdf").readText())
        assertFalse(File(ctx.filesDir, "store/cd/viejo.pdf").exists())
        assertFalse(staging.exists())
        // Sin confirmar: se descarta la preparación y no se toca nada.
        File(staging, "store/zz/y.pdf").apply { parentFile?.mkdirs(); writeText("a medias") }
        engine.recoverInterrupted()
        assertFalse(staging.exists())
        assertEquals("nuevo", File(ctx.filesDir, "store/ab/x.pdf").readText())
    }

    @Test fun `rutas maliciosas y versiones futuras se rechazan`() = runBlocking {
        fun craft(entryName: String, dbVersion: Int): ByteArray {
            val bo = ByteArrayOutputStream()
            ZipOutputStream(SecureStream.encrypt(bo, pwd.chars, 1000)).use { z ->
                z.putNextEntry(ZipEntry(entryName)); z.write("x".toByteArray()); z.closeEntry()
                z.putNextEntry(ZipEntry("data.json")); z.write("{\"tables\":[]}".toByteArray()); z.closeEntry()
                val m = BackupManifest(1, "x", dbVersion, 0, emptyMap(), listOf(
                    ManifestEntry(entryName, java.security.MessageDigest.getInstance("SHA-256").digest("x".toByteArray()).hex(), 1),
                    ManifestEntry("data.json", java.security.MessageDigest.getInstance("SHA-256").digest("{\"tables\":[]}".toByteArray()).hex(), 13),
                ), 0)
                z.putNextEntry(ZipEntry("manifest.json")); z.write(m.toJson().toByteArray()); z.closeEntry()
            }
            return bo.toByteArray()
        }
        val evil = craft("files/../../shared_prefs/x.xml", AllThisDatabase.VERSION)
        expectFailure("rutas no válidas") { engine.inspect({ evil.inputStream() }, pwd) }
        val future = craft("files/store/ab/a.pdf", AllThisDatabase.VERSION + 1)
        expectFailure("más nueva") { engine.inspect({ future.inputStream() }, pwd) }
        val ok = craft("files/store/ab/a.pdf", AllThisDatabase.VERSION)
        assertNotNull(engine.inspect({ ok.inputStream() }, pwd))
    }

    @Test fun `archivos perdidos se cuentan y la copia sigue siendo valida`() = runBlocking {
        val s = seed()
        File(data.events.get(s.eventId)!!.photoPath!!).delete()
        val m = engine.inspect({ export().inputStream() }, pwd)
        assertEquals(1, m.missingFiles)
        assertEquals(2, m.fileCount)
    }

    private suspend fun expectFailure(fragment: String, block: suspend () -> Unit) {
        try { block(); fail("Se esperaba un error con «$fragment»") } catch (e: BackupException) {
            assertTrue("«${e.message}» no contiene «$fragment»", e.message!!.contains(fragment, ignoreCase = true))
        }
    }

    /** Fase 4: finanzas, trabajo y bóveda en la misma copia. Datos FICTICIOS («Prueba»). */
    @Test fun `finanzas y trabajo viajan cifrados y se restauran en otro telefono`(): Unit = runBlocking {
        seed()
        data.finance.ensureCategories()
        data.finance.save(com.allthis.core.data.model.FinTransaction(amountCents = 4_321, merchant = "Supermercado Prueba Zeta", categoryKey = "supermercados", occurredAt = now))
        data.finance.saveLoan(com.allthis.core.data.model.FinLoan(name = "Hipoteca Prueba Zeta", principalCents = 10_000_000, rate = com.allthis.core.finance.RatePpm(30_000),
            termMonths = 240, firstPayment = java.time.LocalDate.of(2025, 1, 1)))
        val job = data.work.saveJob(com.allthis.core.data.model.WorkJob(company = "Empresa Prueba Zeta"))
        data.work.saveAbsence(com.allthis.core.data.model.WorkAbsence(jobId = job, start = java.time.LocalDate.of(2026, 3, 2), end = java.time.LocalDate.of(2026, 3, 4),
            reason = com.allthis.core.finance.AbsenceReason.SICK_LEAVE, customReason = "motivo medico zeta", notes = "nota privada zeta"))
        val backup = export()
        val raw = String(backup, Charsets.ISO_8859_1)
        for (secret in listOf("Supermercado Prueba Zeta", "Hipoteca Prueba Zeta", "Empresa Prueba Zeta", "motivo medico zeta", "nota privada zeta", "Nómina julio", "nomina.pdf", "enc1:")) {
            assertFalse("la copia contiene «$secret» sin cifrar", raw.contains(secret))
        }
        val manifest = engine.inspect({ backup.inputStream() }, pwd)
        assertEquals(1, manifest.count("fin_transactions"))
        assertEquals(1, manifest.count("work_absences"))

        // Teléfono nuevo: otra clave del dispositivo.
        db.clearAllTables()
        listOf("store", "photos", "vault").forEach { File(ctx.filesDir, it).deleteRecursively() }
        File(ctx.noBackupFilesDir, "secrets").deleteRecursively()
        newData(seed = 99)
        engine.restore({ backup.inputStream() }, pwd)
        assertEquals("Supermercado Prueba Zeta", data.finance.observeTransactions().first().single().merchant)
        assertEquals("Hipoteca Prueba Zeta", data.finance.observeLoans().first().single().name)
        val a = data.work.observeAbsences().first().single()
        assertEquals("nota privada zeta", a.notes)
        assertEquals("motivo medico zeta", a.customReason)
        db.openHelper.readableDatabase.query("SELECT notes, customReason FROM work_absences").use { c ->
            c.moveToFirst(); assertTrue(c.getString(0).startsWith("enc1:")); assertTrue(c.getString(1).startsWith("enc1:"))
        }
        db.openHelper.readableDatabase.query("SELECT title FROM documents WHERE vault = 1").use { c ->
            c.moveToFirst(); assertTrue("el título de la bóveda sigue cifrado tras restaurar", c.getString(0).startsWith("enc1:"))
        }
    }

    /** Caso visto por el propietario (5-dic): tras restaurar no aparecían los cumpleaños de Familia. Datos ficticios. */
    @Test fun `familia con cumpleanos se restaura completa`(): Unit = runBlocking {
        val id = data.family.saveMember(com.allthis.core.data.model.FamilyMember(name = "Prima Prueba", birthDate = java.time.LocalDate.of(1990, 3, 14)))
        val before = data.family.observeMembers().first().single()
        val eventId = before.birthdayEventId!!
        assertEquals("Cumpleaños de Prima Prueba", data.events.get(eventId)!!.title)
        val backup = export()
        val manifest = engine.inspect({ backup.inputStream() }, pwd)
        assertEquals(1, manifest.count("family_members"))
        assertEquals(1, manifest.count("family_event_links"))
        wipeAndReplaceWithOtherData()
        engine.restore({ backup.inputStream() }, pwd)
        val after = data.family.observeMembers().first().single()
        assertEquals(id, after.id)
        assertEquals(java.time.LocalDate.of(1990, 3, 14), after.birthDate)
        assertEquals(eventId, after.birthdayEventId)
        assertEquals("Cumpleaños de Prima Prueba", data.events.get(eventId)!!.title)
        assertEquals(2, data.events.getAlerts(eventId).size)
    }
}
