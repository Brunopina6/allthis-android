package com.allthis.ios

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.AudioProbe
import com.allthis.ios.data.AutoBackupKeys
import com.allthis.ios.data.AutoBackupOutcome
import com.allthis.ios.data.AutoBackupPolicy
import com.allthis.ios.data.AutoBackupRunner
import com.allthis.ios.data.BackupDisk
import com.allthis.ios.data.BackupFolder
import com.allthis.ios.data.BackupTarget
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.BlockRestore
import com.allthis.ios.data.DriveSync
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.FolderEntry
import com.allthis.ios.data.GoogleDrive
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.Http
import com.allthis.ios.data.HttpReply
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.SecretStore
import com.allthis.ios.data.SharedIntake
import com.allthis.ios.data.SharedKind
import com.allthis.ios.data.Store
import com.allthis.ios.data.StoredFile
import com.allthis.ios.data.TechLogDisk
import com.allthis.ios.data.VoiceImport
import com.allthis.ios.data.WebAuth
import com.allthis.ios.data.setAutoBackup
import com.allthis.ios.ui.BlockRestoreCard
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Revisión de «Documentos, bandeja y copias» (dos revisores, 10-dic). Cada prueba falla con el código de antes y pasa con el
 * arreglo: subida a Drive que no mezcla dos copias, versiones de la carpeta (una por día, por la fecha real), restaurar de Drive
 * por trozos, ZIP en claro que no se queda en tmp/, notas de voz recibidas, Inbox ajeno y enlaces web como actividad.
 */
class RevisionCopiasTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private val pw = "clave de prueba segura"
    private val client = "123-abc.apps.googleusercontent.com"
    private var now = 1_797_724_800_000L // 20-dic-2026 00:00 UTC
    private val day = 86_400_000L

    @Before fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-revision").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        SecretStore.reset(); BackupDisk.reset(); BackupFolder.reset(); HostEnv.reset(); TechLogDisk.reset(); AppTriggers.reset()
        AutoBackupRunner.resetForTests(); AutoBackupRunner.iterations = 1000
        DriveSync.resetShared(); Http.handler = null; Http.fullHandler = null; Http.log.clear(); WebAuth.answer = null
        AudioProbe.durations.clear(); FileIo.picked = emptyList(); IncomingLinks.consume()
        Biometrics.available = "Face ID"; Biometrics.succeed = true
    }

    @After fun despues() { AutoBackupRunner.resetForTests(); DriveSync.resetShared(); Http.fullHandler = null; Http.handler = null; AppTriggers.reset() }

    private fun docs() = AppDisk.documents()
    private fun put(rel: String, bytes: ByteArray) = File(docs(), rel).apply { parentFile.mkdirs(); writeBytes(bytes) }

    private fun storeWithFile(size: Int = 200_000): Store {
        val s = Store()
        s.saveNote(null, "Nota de la copia", "texto")
        put("Grabaciones/v1.m4a", ByteArray(size) { (it % 251).toByte() })
        s.addFile(StoredFile("", FileKind.VOICE, "Nota", "Grabaciones/v1.m4a", now, seconds = 3.0))
        return s
    }

    private fun conectar(drive: DriveSync) {
        WebAuth.answer = { url -> "com.googleusercontent.apps.123-abc:/oauth2redirect?state=${url.substringAfter("state=").substringBefore('&')}&code=C1" }
        Http.handler = { method, url, _, _ ->
            when {
                url == GoogleDrive.TOKEN -> 200 to """{"access_token":"A1","refresh_token":"R1","expires_in":3600}""".toByteArray()
                url == GoogleDrive.ABOUT -> 200 to """{"user":{"emailAddress":"ana@example.com"}}""".toByteArray()
                method == "GET" && url.contains("/files?") -> 200 to """{"files":[]}""".toByteArray()
                method == "DELETE" -> 204 to null
                else -> 500 to null
            }
        }
        var err: String? = "sin respuesta"
        drive.connect { err = it }
        assertNull(err)
    }

    // ───────────── 1. La subida a Drive no mezcla dos copias ─────────────

    /** Google de mentira: guarda lo que llega por trozos; el primer trozo tras el inicio se corta si [cut]. */
    private class FakeUpload(val total: () -> Long) {
        val received = ByteArrayOutputStream()
        var cut = true
        var finished = false
        val handler: (String, String, Map<String, String>, ByteArray?) -> HttpReply = { method, url, headers, body ->
            when {
                method == "POST" && url == GoogleDrive.RESUMABLE -> HttpReply(200, null, mapOf("location" to "https://upload.example/s1"))
                method == "PUT" && headers["Content-Range"]!!.startsWith("bytes */") -> HttpReply(308, null, mapOf("range" to "bytes=0-${received.size() - 1}"))
                method == "PUT" -> {
                    val from = headers["Content-Range"]!!.substringAfter("bytes ").substringBefore('-').toLong()
                    if (from > 0 && cut) { cut = false; HttpReply(0, null) }
                    else {
                        received.write(body!!)
                        if (received.size().toLong() == total()) { finished = true; HttpReply(200, """{"id":"nuevo"}""".toByteArray()) }
                        else HttpReply(308, null, mapOf("range" to "bytes=0-${received.size() - 1}"))
                    }
                }
                else -> HttpReply(500, null)
            }
        }
    }

    @Test fun laSubidaQueSeSigueNoMezclaOtraCopiaDelMismoTamano() {
        val drive = DriveSync(client) { now }
        conectar(drive)
        val total = GoogleDrive.CHUNK * 2L + 1000
        // La copia del día 1, en el sitio de la copia interna.
        val latest = File(AutoBackupRunner.internalPath()).apply { parentFile.mkdirs(); writeBytes(ByteArray(total.toInt()) { (it % 13).toByte() }) }
        val first = latest.readBytes()
        val g = FakeUpload { total }
        Http.fullHandler = g.handler
        var err: String? = null
        drive.uploadFile(latest.path.replace('\\', '/'), keep = 2) { err = it }
        assertTrue(err!!.contains("Se cortó"))
        assertTrue(drive.hasPending)
        // Día 2: otra copia del mismo tamaño ocupa «ultima.allthis» (como hace la copia automática: se escribe aparte y se renombra).
        val other = File(latest.parentFile, "ultima.allthis.partial").apply { writeBytes(ByteArray(total.toInt()) { (it % 7 + 100).toByte() }) }
        assertTrue(BackupDisk.replace(latest.path, AutoBackupRunner.previousPath()))
        assertTrue(BackupDisk.replace(other.path, latest.path))
        // Al seguir, Google recibe entera la copia del día 1 (no la cabecera de una y el resto de otra).
        err = "sin respuesta"
        DriveSync(client) { now + 60_000 }.resume { err = it }
        assertNull(err)
        assertTrue(g.finished)
        assertContentEquals(first, g.received.toByteArray())
        // La copia congelada para la subida se quita al acabar; las copias de AllThis siguen.
        assertFalse(File(drive.uploadPath()).exists())
        assertTrue(latest.isFile && File(AutoBackupRunner.previousPath()).isFile)
    }

    @Test fun siLaCopiaCongeladaCambiaLaSubidaSeOlvida() {
        val drive = DriveSync(client) { now }
        conectar(drive)
        val total = GoogleDrive.CHUNK * 2L + 1000
        val src = File(dir, "copia.allthis").apply { writeBytes(ByteArray(total.toInt()) { (it % 13).toByte() }) }
        val g = FakeUpload { total }
        Http.fullHandler = g.handler
        var err: String? = null
        drive.uploadFile(src.path.replace('\\', '/'), keep = 2) { err = it }
        assertTrue(drive.hasPending)
        // Alguien cambia los bytes de la copia congelada sin cambiar el tamaño: la huella no coincide y no se sigue.
        val frozen = File(drive.uploadPath())
        frozen.writeBytes(ByteArray(total.toInt()) { 9 })
        var marked = false
        drive.resume { err = it; marked = it == null }
        assertFalse(marked)
        assertTrue(err!!.contains("ya no se puede seguir"))
        assertFalse(drive.hasPending)
        assertFalse(g.finished)
        // Una subida a medias de antes del arreglo (sin huella) tampoco se sigue.
        assertEquals("", com.allthis.ios.data.DrivePending("s", "n", "x", 1, now).fingerprint)
    }

    @Test fun noSeEmpiezanDosSubidasALaVez() {
        val drive = DriveSync(client) { now }
        conectar(drive)
        val src = File(dir, "c.allthis").apply { writeBytes(ByteArray(1000) { 1 }) }
        var inner: String? = "sin respuesta"
        Http.fullHandler = { method, _, _, _ ->
            if (method == "POST") {
                // Mientras se sube, se pide otra subida: se rechaza.
                drive.uploadFile(src.path, keep = 5) { inner = it }
                HttpReply(200, null, mapOf("location" to "https://upload.example/s"))
            } else HttpReply(200, """{"id":"x"}""".toByteArray())
        }
        var err: String? = "sin respuesta"
        drive.uploadFile(src.path, keep = 5) { err = it }
        assertNull(err)
        assertEquals("Ya se está subiendo una copia a Google Drive.", inner)
        assertFalse(drive.uploading)
    }

    // ───────────── 2. Versiones de la carpeta ─────────────

    @Test fun hacerCopiaAhoraVariasVecesRotaYConservaUnaPorDia() {
        val store = storeWithFile(1000)
        assertNull(AutoBackupKeys.save(pw))
        store.setAutoBackup { it.copy(days = 1, keep = 3) }
        val folder = File(dir.parentFile, dir.name + "-carpeta").apply { mkdirs() }
        BackupFolder.toPick = folder
        BackupFolder.pick { _, _ -> }
        // Dos días anteriores con copia automática.
        for (i in 2 downTo 1) assertEquals("ok", runBlocking { AutoBackupRunner.runNow(store.data.value, BackupTarget.ALL, false, now - i * day) }.code)
        // Hoy: «Hacer copia ahora» cuatro veces (forzadas).
        var last: AutoBackupOutcome? = null
        repeat(4) { i -> last = runBlocking { AutoBackupRunner.runNow(store.data.value, BackupTarget.ALL, true, now + (i + 1) * 60_000L) } }
        assertEquals("ok", last!!.code)
        val left = folder.listFiles()!!.filter { AutoBackupPolicy.NAME.matches(it.name) }.map { it.name }.sorted()
        // Se queda la más nueva de hoy y las de los dos días anteriores; las otras tres de hoy, a la papelera (no se borran).
        assertEquals(3, left.size, left.toString())
        assertTrue(GoogleDrive.backupName(now + 4 * 60_000L) in left, left.toString())
        assertEquals(3, BackupFolder.trashed.size)
        assertEquals(3, File(folder.parentFile, folder.name + "-papelera").listFiles()!!.size)
    }

    @Test fun laRotacionVaPorLaFechaRealNoPorElNombre() {
        // Hora repetida de octubre: la de las 02:15 (la segunda vez) es más nueva que la de las 02:45, aunque su nombre sea «menor».
        val madrid = TimeZone.of("Europe/Madrid")
        val older = FolderEntry("AllThis-iPhone-20261025-024500.allthis", 1, 1_792_889_100_000L) // 02:45 CEST
        val newer = FolderEntry("AllThis-iPhone-20261025-021500.allthis", 1, 1_792_890_900_000L) // 02:15 CET, media hora después
        assertEquals(listOf(older.name), AutoBackupPolicy.toRotate(listOf(older, newer), 1, madrid))
        // En Drive igual, con modifiedTime (UTC).
        val a = GoogleDrive.DriveFile("a", older.name, 1, "2026-10-25T00:45:00.000Z")
        val b = GoogleDrive.DriveFile("b", newer.name, 1, "2026-10-25T01:15:00.000Z")
        assertEquals(listOf("a"), GoogleDrive.toDelete(listOf(a, b), 1, madrid).map { it.id })
        // Sin fecha de Drive, por el nombre (como antes).
        assertEquals(listOf("b"), GoogleDrive.toDelete(listOf(a.copy(modified = ""), b.copy(modified = "")), 1, madrid).map { it.id })
    }

    @Test fun laFraseDeLaPapeleraVaEnPlural() {
        val o = AutoBackupOutcome("ok", now, folder = "", trashed = 1, trashFailed = 2)
        val t = AutoBackupRunner.describe(o)
        assertTrue(t.contains("1 copia antigua a la papelera."), t)
        assertTrue(t.contains("2 copias antiguas no se pudieron mandar a la papelera: se conservan."), t)
        assertTrue(AutoBackupRunner.describe(o.copy(trashed = 0, trashFailed = 1)).contains("1 copia antigua no se pudo mandar a la papelera: se conserva."))
    }

    // ───────────── 3. Restaurar de Drive por trozos ─────────────

    @Test fun restaurarDeDriveDescargaPorTrozosYAbrePorBloques() {
        val store = storeWithFile(GoogleDrive.CHUNK + 300_000)
        AutoBackupKeys.save(pw)
        assertEquals("ok", runBlocking { AutoBackupRunner.runNow(store.data.value, BackupTarget.ALL, true, now) }.code)
        val remote = File(AutoBackupRunner.internalPath()).readBytes()
        assertTrue(remote.size > GoogleDrive.CHUNK)
        val drive = DriveSync(client) { now }
        conectar(drive)
        val ranges = mutableListOf<String>()
        Http.fullHandler = { method, url, headers, _ ->
            if (method == "GET" && url.endsWith("?alt=media")) {
                val r = headers["Range"]!!; ranges += r
                val from = r.substringAfter("bytes=").substringBefore('-').toInt()
                val to = minOf(remote.size - 1, r.substringAfter('-').toInt())
                HttpReply(206, remote.copyOfRange(from, to + 1), mapOf("content-range" to "bytes $from-$to/${remote.size}"))
            } else HttpReply(500, null)
        }
        val dest = "${AppDisk.temp()}/drive-${now}.allthis"
        var err: String? = "sin respuesta"
        drive.downloadTo(GoogleDrive.DriveFile("f1", GoogleDrive.backupName(now), remote.size.toLong(), ""), dest) { err = it }
        assertNull(err)
        assertEquals(2, ranges.size) // nunca entera en memoria: dos trozos de 8 MB como mucho
        assertContentEquals(remote, File(dest).readBytes())
        val opened = runBlocking { BlockRestore.open(dest, pw) }
        assertIs<BlockRestore.Opened.IPhone>(opened)
        BlockRestore.close(opened)
        // Si Google falla a mitad, no queda nada a medias.
        Http.fullHandler = { _, _, headers, _ -> if (headers["Range"]!!.startsWith("bytes=0-")) HttpReply(206, remote.copyOf(GoogleDrive.CHUNK), mapOf("content-range" to "bytes 0-${GoogleDrive.CHUNK - 1}/${remote.size}")) else HttpReply(0, null) }
        val dest2 = "${AppDisk.temp()}/drive-${now + 1}.allthis"
        drive.downloadTo(GoogleDrive.DriveFile("f1", "x", remote.size.toLong(), ""), dest2) { err = it }
        assertNotNull(err)
        assertFalse(File(dest2).exists())
    }

    // ───────────── 4. El ZIP en claro no se queda en tmp/ ─────────────

    private fun restoreTemps() = File(AppDisk.temp()).listFiles().orEmpty().filter { it.name.startsWith("restaurar-") }

    @OptIn(ExperimentalTestApi::class)
    @Test fun salirDeLaPantallaConLaCopiaAbiertaBorraElZipEnClaro() {
        val store = storeWithFile(5000)
        AutoBackupKeys.save(pw)
        assertEquals("ok", runBlocking { AutoBackupRunner.runNow(store.data.value, BackupTarget.ALL, true, now) }.code)
        var show by mutableStateOf(true)
        rule.setContent { if (show) BlockRestoreCard(store, folder = null, refresh = 0, presetPath = AutoBackupRunner.internalPath(), presetName = "Última") }
        rule.onNodeWithTag("restaurar-clave").performTextReplacement(pw)
        rule.onNodeWithTag("restaurar-abrir").performClick()
        rule.waitUntil(20_000) { runCatching { rule.onNodeWithTag("restaurar-resumen").assertExists(); true }.getOrDefault(false) }
        assertEquals(1, restoreTemps().size)
        // Atrás sin «Añadir» ni «Cancelar».
        show = false
        rule.waitForIdle()
        assertEquals(emptyList(), restoreTemps().map { it.name })
        // Y lo que quedara de otras veces (la app se cerró) se barre; nunca otros archivos.
        File(AppDisk.temp(), "restaurar-123.zip").writeText("x")
        File(AppDisk.temp(), "carpeta-456.allthis").writeText("x")
        val mine = File(AppDisk.temp(), "otra-cosa.zip").apply { writeText("x") }
        assertEquals(2, BlockRestore.sweepTemp())
        assertTrue(mine.exists())
    }

    // ───────────── 5. Notas de voz que llegan por «Recibido» ─────────────

    private fun receive(src: File): String {
        var item: Incoming? = null
        assertTrue(SharedIntake.receive(src.toURI().toString()) { item = it })
        return assertNotNull((item as Incoming.Shared).file).path
    }

    @Test fun audioRecibidoConservaNombreYFechaYNoSeDuplica() {
        val utc = TimeZone.UTC
        val a = File(dir.parentFile, dir.name + "-fuera/Nota de voz 5-12-2026 18.30.m4a").apply { parentFile.mkdirs(); writeBytes("AUDIO uno".toByteArray()) }
        val path = receive(a)
        assertTrue(path.substringAfterLast('/').matches(Regex("^\\d{10,}-Nota de voz.*")))
        assertEquals("Nota de voz 5-12-2026 18.30.m4a", VoiceImport.originalName(path))
        val store = Store()
        val plan = VoiceImport.prepare(listOf(path), store.data.value.files, now, utc)
        VoiceImport.apply(store, plan)
        val v = store.data.value.files.single()
        assertEquals("Nota de voz 5-12-2026 18.30", v.name)
        assertEquals(1_796_495_400_000L, v.at)
        // Compartirla otra vez no la duplica.
        Thread.sleep(5)
        val again = VoiceImport.prepare(listOf(receive(a)), store.data.value.files, now + 1000, utc)
        assertEquals(0, again.files.size); assertEquals(1, again.duplicates)
    }

    @Test fun unAudioSinFechaImportadoDosVecesNoSeDuplica() {
        val r = File(dir.parentFile, dir.name + "-fuera/reunion.m4a").apply { parentFile.mkdirs(); writeBytes("AUDIO reunión larga".toByteArray()) }
        val store = Store()
        VoiceImport.apply(store, VoiceImport.prepare(listOf(r.path), store.data.value.files, now))
        val again = VoiceImport.prepare(listOf(r.path), store.data.value.files, now + 60_000)
        assertEquals(0, again.files.size)
        assertEquals(1, again.duplicates)
        assertTrue(VoiceImport.message(again).contains("ya estaba"))
        assertEquals(1, File(docs(), VoiceImport.DIR).listFiles()!!.size)
        // Otro audio con el mismo nombre pero distinto sí entra.
        r.writeBytes("AUDIO otra reunión distinta".toByteArray())
        assertEquals(1, VoiceImport.prepare(listOf(r.path), store.data.value.files, now + 120_000).files.size)
    }

    @Test fun unTxtRecibidoSeUsaComoTranscripcionDeLaNotaQueYaEsta() {
        val store = Store()
        val id = store.addFile(StoredFile("", FileKind.VOICE, "Nota de voz 5-12-2026 18.30", "Grabaciones/x.m4a", 1_796_495_400_000L, seconds = 4.0))
        val t = File(dir.parentFile, dir.name + "-fuera/Nota de voz 5-12-2026 18.30.txt").apply { parentFile.mkdirs(); writeText("comprar pan") }
        val plan = VoiceImport.prepare(listOf(receive(t)), store.data.value.files, now, TimeZone.UTC)
        assertTrue(plan.changed)
        assertEquals(0, plan.lonelyTexts)
        VoiceImport.apply(store, plan)
        assertEquals("comprar pan", store.data.value.files.single { it.id == id }.text)
        assertTrue(VoiceImport.message(plan).contains("Añadida la transcripción a 1 nota de voz"), VoiceImport.message(plan))
        // Si ya tiene transcripción, no se pisa.
        val t2 = File(t.parentFile, "Nota de voz 5-12-2026 18.30.txt").apply { writeText("otra cosa") }
        val p2 = VoiceImport.prepare(listOf(t2.path), store.data.value.files, now, TimeZone.UTC)
        VoiceImport.apply(store, p2)
        assertFalse(p2.changed); assertEquals(1, p2.hadText)
        assertEquals("comprar pan", store.data.value.files.single { it.id == id }.text)
    }

    @Test fun flacSeIntentaYOpusNo() {
        assertEquals(VoiceImport.Kind.AUDIO, VoiceImport.kind("grabacion.flac"))
        assertEquals(SharedKind.AUDIO, SharedIntake.kindOf("grabacion.FLAC"))
        assertEquals(VoiceImport.Kind.REFUSED, VoiceImport.kind("whatsapp.opus"))
        // Si el iPhone no puede reproducirlo, AVAudioPlayer lo dice y no se guarda.
        val f = File(dir.parentFile, dir.name + "-fuera/rota.flac").apply { parentFile.mkdirs(); writeText("no es audio") }
        val p = VoiceImport.prepare(listOf(f.path), emptyList(), now)
        assertEquals(0, p.files.size)
        assertTrue(p.refused.single().contains("no puede reproducirlo"))
    }

    // ───────────── 6. Nunca se borra un archivo de otra app ─────────────

    @Test fun soloSeQuitaLaCopiaDelInboxDeAllThis() {
        val mine = "/var/mobile/Containers/Data/Application/MIA/Documents"
        assertTrue(SharedIntake.isOwnInbox("/private/var/mobile/Containers/Data/Application/MIA/Documents/Inbox/factura.pdf", mine))
        assertTrue(SharedIntake.isOwnInbox("$mine/Inbox/factura.pdf", mine))
        // Otra app (o LiveContainer): también tiene «/Documents/Inbox/», pero no es la nuestra.
        assertFalse(SharedIntake.isOwnInbox("/private/var/mobile/Containers/Data/Application/OTRA/Documents/Inbox/factura.pdf", mine))
        assertFalse(SharedIntake.isOwnInbox("/var/mobile/Containers/Data/Application/LC/Documents/Inbox/factura.pdf", "/var/mobile/Containers/Data/Application/LC/Documents/Data/Application/G/Documents"))
        assertFalse(SharedIntake.isOwnInbox("$mine/Inbox/../Notas/a.pdf", mine))
        assertFalse(SharedIntake.isOwnInbox("$mine/Inbox/sub/a.pdf", mine))
        // De verdad en el disco: el del Inbox de AllThis se quita al copiarlo; el de otra «app» se queda.
        val own = File(docs(), "Inbox/factura.pdf").apply { parentFile.mkdirs(); writeText("%PDF propio") }
        val other = File(dir.parentFile, dir.name + "-otra/Documents/Inbox/factura.pdf").apply { parentFile.mkdirs(); writeText("%PDF ajeno") }
        receive(own); receive(other)
        assertFalse(own.exists())
        assertTrue(other.exists(), "El archivo de otra app no se toca")
        assertEquals(2, SharedIntake.pending().size)
    }

    // ───────────── 7. Enlaces web que llegan como actividad (LiveContainer) ─────────────

    @Test fun enlaceWebComoActividadLlegaUnaVez() {
        assertFalse(IncomingLinks.handleWeb("allthis://copia"))
        assertFalse(IncomingLinks.handleWeb("file:///x.pdf"))
        assertTrue(IncomingLinks.handleWeb("https://github.com/owner/repo"))
        val first = assertIs<Incoming.Shared>(IncomingLinks.pending.value)
        assertEquals("https://github.com/owner/repo", first.link)
        IncomingLinks.consume()
        // La escena y SwiftUI pueden entregar el mismo enlace: cuenta una vez.
        assertTrue(IncomingLinks.handleWeb("https://github.com/owner/repo"))
        assertNull(IncomingLinks.pending.value)
        assertTrue(IncomingLinks.handleWeb("https://example.com/otra"))
        assertEquals("https://example.com/otra", assertIs<Incoming.Shared>(IncomingLinks.pending.value).link)
        IncomingLinks.consume()
    }
}
