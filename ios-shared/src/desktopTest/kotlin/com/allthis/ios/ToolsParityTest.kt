package com.allthis.ios

import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.CleanThis
import com.allthis.ios.data.Daily
import com.allthis.ios.data.DaySummary
import com.allthis.ios.data.Digests
import com.allthis.ios.data.DiskArea
import com.allthis.ios.data.DownloadJob
import com.allthis.ios.data.DownloadQueue
import com.allthis.ios.data.Downloader
import com.allthis.ios.data.FileGroup
import com.allthis.ios.data.FileHasher
import com.allthis.ios.data.FinderUpdates
import com.allthis.ios.data.GitHub
import com.allthis.ios.data.HashMatch
import com.allthis.ios.data.HostInput
import com.allthis.ios.data.HostPort
import com.allthis.ios.data.Latency
import com.allthis.ios.data.LocalAi
import com.allthis.ios.data.LocalNotice
import com.allthis.ios.data.Movement
import com.allthis.ios.data.Net
import com.allthis.ios.data.NetPolicy
import com.allthis.ios.data.PortAdvice
import com.allthis.ios.data.PortCheck
import com.allthis.ios.data.SafeName
import com.allthis.ios.data.Store
import com.allthis.ios.data.Sums
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.TcpOutcome
import com.allthis.ios.data.TlsRaw
import com.allthis.ios.data.TlsReport
import com.allthis.ios.data.Trash
import com.allthis.ios.data.X509
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.Before
import org.junit.Test
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Herramientas con paridad: huellas, red (política, certificados, puertos), descargas, CleanThis y Asistente. */
class ToolsParityTest {
    private lateinit var dir: File

    @Before fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-tools").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        Net.fake = null
        Downloader.fake = null; Downloader.hold = false; Downloader.cancelled.clear()
        DownloadQueue.reset()
        LocalNotice.posted.clear()
    }

    private fun hex(algo: String, b: ByteArray) = MessageDigest.getInstance(algo).digest(b).joinToString("") { "%02x".format(it) }

    // ───────── Huellas ─────────

    @Test fun sha256YSha512ComoJava() {
        val r = Random(7)
        for (n in listOf(0, 1, 55, 56, 63, 64, 65, 111, 112, 113, 127, 128, 129, 255, 256, 1000, 70_001)) {
            val b = r.nextBytes(n)
            assertEquals(hex("SHA-256", b), Digests.sha256(b), "SHA-256 de $n bytes")
            assertEquals(hex("SHA-512", b), Digests.sha512(b), "SHA-512 de $n bytes")
        }
        assertEquals("cf83e1357eefb8bdf1542850d66d8007d620e4050b5715dc83f4a921d36ce9ce47d0d13c5d85f2b0ff8318d2877eec2f63b931bd47417a81a538327af927da3e", Digests.sha512(ByteArray(0)))
    }

    @Test fun huellaDeArchivoATrozos() {
        val b = Random(3).nextBytes(Digests.CHUNK * 2 + 12345)
        val f = File(dir, "grande.bin").apply { writeBytes(b) }
        assertEquals(hex("SHA-256", b), Digests.fileSha256(f.path))
        assertEquals(hex("SHA-512", b), Digests.fileSha512(f.path))
        var calls = 0
        assertNull(Digests.fileSha256(f.path, cancelled = { ++calls > 1 }), "cancelar a medias no da huella")
        assertNull(Digests.fileSha256(File(dir, "no-existe").path))
    }

    @Test fun comparaSha512Pegada() {
        val b = "hola".encodeToByteArray()
        val s512 = Digests.sha512(b)
        assertEquals(HashMatch.MATCH, FileHasher.compare(s512, "SHA-512: " + s512.uppercase()))
        assertEquals(HashMatch.MISMATCH, FileHasher.compare(s512, s512.replaceRange(0, 1, if (s512[0] == '0') "1" else "0")))
        assertEquals(HashMatch.INVALID, FileHasher.compare(Digests.sha256(b), s512), "una SHA-512 no se compara con una SHA-256")
    }

    // ───────── Red: política, entradas y puertos ─────────

    @Test fun soloEquiposDeLaRedLocal() {
        listOf("192.168.1.20", "10.0.0.5", "172.16.3.4", "fd00::1", "[fd12:3456::9]").forEach {
            assertTrue(NetPolicy.portTarget(it) is NetPolicy.Target.Allowed, it)
        }
        listOf("8.8.8.8", "1.1.1.1", "127.0.0.1", "::1", "100.64.1.1", "169.254.10.1", "224.0.0.1", "0.0.0.0", "255.255.255.255",
            "router.local", "ejemplo.com", "192.168.1.0/24", "192.168.1.1-254", "192.168.1.*", "2001:4860:4860::8888", "010.0.0.1", "", "fe80::1",
        ).forEach { assertTrue(NetPolicy.portTarget(it) is NetPolicy.Target.Rejected, "debe rechazar «$it»") }
        assertTrue((NetPolicy.portTarget("8.8.8.8") as NetPolicy.Target.Rejected).reason.contains("Internet"))
        assertEquals("192.168.1.x", NetPolicy.mask("192.168.1.20"))
    }

    @Test fun leeNombresYPuertos() {
        assertEquals(HostPort("ejemplo.com", null), HostInput.parse("https://Ejemplo.com/ruta?x=1"))
        assertEquals(HostPort("ejemplo.com", 8443), HostInput.parse("ejemplo.com:8443"))
        assertEquals(HostPort("192.168.1.1", 80), HostInput.parse("192.168.1.1:80"))
        assertEquals(HostPort("fd00::1", 22), HostInput.parse("[fd00::1]:22"))
        assertEquals(HostPort("xn--espaa-rta.es", null), HostInput.parse("españa.es"))
        listOf("", "a b.com", "ejemplo.com:0", "ejemplo.com:70000", "-mal.com", "1.2.3", "[fd00::1", "ejemplo.com:abc").forEach { assertNull(HostInput.parse(it), it) }
    }

    @Test fun puertosComoMuchoCuatroALaVezYSoloLaListaCorta() = runBlocking {
        val now = AtomicInteger(0); val peak = AtomicInteger(0)
        val asked = java.util.Collections.synchronizedList(mutableListOf<Int>())
        val target = NetPolicy.portTarget("192.168.1.20") as NetPolicy.Target.Allowed
        val res = PortCheck.run(target, ports = (1..65535).toList(), connect = { ip, p, t ->
            assertEquals("192.168.1.20", ip); assertEquals(PortCheck.TIMEOUT_MS, t)
            asked += p
            peak.accumulateAndGet(now.incrementAndGet(), ::maxOf)
            delay(20)
            now.decrementAndGet()
            TcpOutcome(p == 22 || p == 445, 3, null)
        })
        assertTrue(peak.get() <= PortCheck.CONCURRENCY, "concurrencia ${peak.get()}")
        assertEquals(PortAdvice.common.toSet(), asked.toSet(), "nunca un rango: solo la lista corta")
        assertEquals(listOf(22, 445), res.filter { it.open }.map { it.port })
        assertEquals(2, PortCheck.findings(res).size)
    }

    @Test fun puertosSeCancelan() = runBlocking {
        val asked = AtomicInteger(0)
        val target = NetPolicy.portTarget("10.0.0.2") as NetPolicy.Target.Allowed
        var job: Job? = null
        job = launch { PortCheck.run(target, connect = { _, _, _ -> if (asked.incrementAndGet() >= 4) job?.cancel(); delay(50); TcpOutcome(false, null, "Sin respuesta") }) }
        job.join()
        assertTrue(job.isCancelled)
        assertTrue(asked.get() < PortAdvice.common.size, "se paró antes de terminar (${asked.get()})")
    }

    @Test fun estadisticasDeLatencia() {
        val s = Latency.stats(listOf(10L, null, 30L, 20L))!!
        assertEquals(10, s.min); assertEquals(20, s.avg); assertEquals(30, s.max); assertEquals(1, s.lost)
        assertNull(Latency.stats(listOf(null, null)))
    }

    // ───────── Certificados ─────────

    private val leafB64 = "MIIB6TCCAY6gAwIBAgIUa17WsYTD9RWdp6yRWD8dVFJRcvEwCgYIKoZIzj0EAwIwMTEVMBMGA1UEAwwMZWplbXBsby50ZXN0MRgwFgYDVQQKDA9QcnVlYmFzIEFsbFRoaXMwHhcNMjYxMjA4MDEwNjUyWhcNMzYxMjA1MDEwNjUyWjAxMRUwEwYDVQQDDAxlamVtcGxvLnRlc3QxGDAWBgNVBAoMD1BydWViYXMgQWxsVGhpczBZMBMGByqGSM49AgEGCCqGSM49AwEHA0IABAa0sqEkEzhDZ0JMHpR7+vseGXW7tFY+WrC2x/4fo+mqRNogRzFAToA5EoPtMox+wI92IsG6sd723e7MjDryrLejgYMwgYAwHQYDVR0OBBYEFLQJJdd1+pD0j2yKRwEdztUX88JoMB8GA1UdIwQYMBaAFLQJJdd1+pD0j2yKRwEdztUX88JoMA8GA1UdEwEB/wQFMAMBAf8wLQYDVR0RBCYwJIIMZWplbXBsby50ZXN0gg4qLmVqZW1wbG8udGVzdIcEwKgBCjAKBggqhkjOPQQDAgNJADBGAiEAt+lHWD/n411yq9hTdkwA70n0+Id46375eb5WUtPrH+ICIQDDB5+0aJX08WvvAC+BVUpCtZv+ArdBE6YffKXferyeTQ=="
    internal val leaf: ByteArray get() = Base64.getDecoder().decode(leafB64)

    private fun cn(dn: String) = Regex("(?:^|,\\s*)CN=([^,]+)").find(dn)?.groupValues?.get(1)

    @Test fun certificadoConNombresAlternativos() {
        val java = CertificateFactory.getInstance("X.509").generateCertificate(leaf.inputStream()) as X509Certificate
        val c = X509.parse(leaf)!!
        assertEquals("ejemplo.test", c.subjectCn)
        assertEquals("Pruebas AllThis", c.subjectOrg)
        assertEquals(java.notAfter.time, c.notAfter)
        assertEquals(java.notBefore.time, c.notBefore)
        assertEquals(listOf("ejemplo.test", "*.ejemplo.test"), c.dnsNames)
        assertEquals(listOf("192.168.1.10"), c.ipNames)
        assertTrue(X509.matches("ejemplo.test", c))
        assertTrue(X509.matches("www.ejemplo.test", c))
        assertFalse(X509.matches("a.b.ejemplo.test", c), "el comodín cubre una sola etiqueta")
        assertFalse(X509.matches("ejemplo.test.evil.com", c))
        assertFalse(X509.matches("otro.test", c))
        assertTrue(X509.matches("192.168.1.10", c))
        assertNull(X509.parse(byteArrayOf(1, 2, 3)))
        assertNull(X509.parse(leaf.copyOf(100)), "certificado cortado")
    }

    @Test fun certificadosDeConfianzaDeJavaSeLeenIgual() {
        val ks = KeyStore.getInstance(KeyStore.getDefaultType())
        File(System.getProperty("java.home"), "lib/security/cacerts").inputStream().use { ks.load(it, null) }
        var n = 0
        for (alias in ks.aliases()) {
            val j = ks.getCertificate(alias) as? X509Certificate ?: continue
            val c = X509.parse(j.encoded) ?: error("no se pudo leer $alias")
            assertEquals(j.notAfter.time, c.notAfter, alias)
            assertEquals(j.notBefore.time, c.notBefore, alias)
            cn(j.subjectX500Principal.getName("RFC2253"))?.let { if ('\\' !in it) assertEquals(it, c.subjectCn, alias) }
            n++
        }
        assertTrue(n > 50, "solo $n certificados")
    }

    @Test fun informeTls() {
        val c = X509.parse(leaf)!!
        val ok = TlsReport.of("www.ejemplo.test", TlsRaw(listOf(leaf), true, null), c.notAfter - 40L * 86_400_000)!!
        assertEquals(40, ok.daysLeft); assertTrue(ok.nameOk); assertFalse(ok.expired)
        val soon = TlsReport.of("www.ejemplo.test", TlsRaw(listOf(leaf), true, null), c.notAfter - 5L * 86_400_000)!!
        assertTrue(soon.findings(c.notAfter - 5L * 86_400_000).any { it.title == "Caduca pronto" })
        val bad = TlsReport.of("banco.com", TlsRaw(listOf(leaf), false, "autofirmado"), c.notAfter + 3L * 86_400_000)!!
        assertTrue(bad.expired); assertEquals(-3, bad.daysLeft); assertFalse(bad.nameOk)
        val titles = bad.findings(c.notAfter + 3L * 86_400_000).map { it.title }
        assertTrue("Certificado caducado" in titles && "El nombre no coincide" in titles && "No es de confianza para el sistema" in titles)
        assertNull(TlsReport.of("x", TlsRaw(emptyList(), true, null), 0))
    }

    // ───────── File Finder: nombres, huellas publicadas, cola ─────────

    @Test fun nombresSaneados() {
        assertEquals("passwd", SafeName.sanitize("../../etc/passwd"))
        assertEquals("x.exe", SafeName.sanitize("..\\..\\x.exe"))
        assertEquals("a_b.zip", SafeName.sanitize("a..b.zip"))
        assertEquals("descarga", SafeName.sanitize(".."))
        assertEquals("descarga", SafeName.sanitize(""))
        assertEquals("gpj.apk", SafeName.sanitize("gpj‮.apk"))
        assertEquals("a_b_.txt", SafeName.sanitize("a:b?.txt"))
        assertFalse(SafeName.sanitize("/" + "x".repeat(300) + ".zip").let { it.length > SafeName.MAX_LENGTH || !it.endsWith(".zip") })
        assertTrue(SafeName.misleading("factura.pdf.exe")); assertFalse(SafeName.misleading("app-1.2.apk"))
    }

    @Test fun huellasPublicadas() {
        val h = "a".repeat(64)
        val sums = Sums.parse("$h  app-1.0.zip\n# comentario\nSHA256 (otra.ipa) = ${"b".repeat(64)}\n${"c".repeat(64)} *dir/con-ruta.apk")
        assertEquals(h, Sums.publishedFor("app-1.0.zip", sums, "SHA256SUMS"))
        assertEquals("b".repeat(64), Sums.publishedFor("otra.ipa", sums, "SHA256SUMS"))
        assertEquals("c".repeat(64), Sums.publishedFor("con-ruta.apk", sums, "SHA256SUMS"))
        assertNull(Sums.publishedFor("nada.zip", sums, "SHA256SUMS"))
        assertEquals(h, Sums.publishedFor("app.dmg", Sums.parse(h), "app.dmg.sha256"))
        assertNull(Sums.publishedFor("otro.dmg", Sums.parse(h), "app.dmg.sha256"))
        assertEquals(h, Sums.fromDigest("sha256:$h")); assertNull(Sums.fromDigest("sha512:$h")); assertNull(Sums.fromDigest(""))
        assertTrue(Sums.isSumsFile("SHA256SUMS") && Sums.isSumsFile("app.zip.sha256") && Sums.isSumsFile("checksums.txt"))
        assertFalse(Sums.isSumsFile("app.zip"))
        val rel = GitHub.releases("""[{"tag_name":"v1","name":"v1","published_at":"2026-12-01","prerelease":false,"draft":false,"assets":[{"name":"a.zip","size":3,"download_count":1,"browser_download_url":"https://x/a.zip","digest":"sha256:$h"}]}]""")!!
        assertEquals("sha256:$h", rel.single().assets.single().digest)
    }

    private fun waitFor(what: String, ok: () -> Boolean) {
        val t0 = System.currentTimeMillis()
        while (!ok()) { if (System.currentTimeMillis() - t0 > 10_000) error("tiempo agotado: $what"); Thread.sleep(20) }
    }

    private fun asset(name: String, bytes: ByteArray, digest: String = "") = GitHub.Asset(name, bytes.size.toLong(), 0, "https://github.com/u/r/releases/download/v1/$name", digest)

    @Test fun descargaVerificadaSeGuarda() {
        val store = Store()
        val b = Random(1).nextBytes(5000)
        Downloader.fake = { b }
        var refused: String? = "sin llamar"
        javax.swing.SwingUtilities.invokeAndWait { refused = DownloadQueue.enqueue(store, "u/r", "v1", asset("../../evil/app.zip", b), Digests.sha256(b)) }
        assertNull(refused)
        waitFor("descarga") { DownloadQueue.jobs.single().finished }
        val job = DownloadQueue.jobs.single()
        assertEquals(DownloadJob.State.DONE, job.state, job.message)
        val d = store.data.value.finderDownloads.single()
        assertEquals("app.zip", d.name); assertEquals("Descargas/app.zip", d.path); assertEquals(true, d.verified)
        assertTrue(File(dir, "Descargas/app.zip").readBytes().contentEquals(b))
        assertFalse(File(dir, "evil").exists(), "nunca fuera de la carpeta")
        assertFalse(File(AppDisk.temp(), "descargas/${job.id}.part").exists())
    }

    @Test fun huellaQueNoCoincideNoSeGuarda() {
        val store = Store()
        Downloader.fake = { "contenido cambiado".encodeToByteArray() }
        javax.swing.SwingUtilities.invokeAndWait { DownloadQueue.enqueue(store, "u/r", "v1", asset("app.zip", ByteArray(18)), "0".repeat(64)) }
        waitFor("comprobación") { DownloadQueue.jobs.single().finished }
        assertEquals(DownloadJob.State.MISMATCH, DownloadQueue.jobs.single().state)
        assertTrue(store.data.value.finderDownloads.isEmpty())
        assertFalse(File(dir, "Descargas/app.zip").exists())
    }

    @Test fun limiteDeTamanoYSinHuella() {
        val store = Store()
        store.update { it.copy(finderMaxMb = 500) }
        val big = GitHub.Asset("enorme.iso", 600L * 1024 * 1024, 0, "https://x/enorme.iso")
        assertTrue(DownloadQueue.enqueue(store, "u/r", "v1", big, null)!!.contains("límite"))
        assertTrue(DownloadQueue.jobs.isEmpty())
        assertNotNull(DownloadQueue.refusal(GitHub.Asset("a", 1, 0, "http://x/a"), 2048), "solo https")
        // El servidor manda más de lo anunciado: se corta igual.
        store.update { it.copy(finderMaxMb = 1) }
        Downloader.fake = { ByteArray(2 * 1024 * 1024) }
        javax.swing.SwingUtilities.invokeAndWait { DownloadQueue.enqueue(store, "u/r", "v1", GitHub.Asset("mentira.zip", 10, 0, "https://x/m.zip"), null) }
        waitFor("corte") { DownloadQueue.jobs.single().finished }
        assertEquals(DownloadJob.State.FAILED, DownloadQueue.jobs.single().state)
        // Sin huella publicada: se guarda «sin verificar».
        store.update { it.copy(finderMaxMb = 2048) }
        Downloader.fake = { "hola".encodeToByteArray() }
        javax.swing.SwingUtilities.invokeAndWait { DownloadQueue.enqueue(store, "u/r", "v1", asset("hola.txt", ByteArray(4)), null) }
        waitFor("sin huella") { DownloadQueue.jobs.last().finished }
        assertEquals(null, store.data.value.finderDownloads.single().verified)
        // Un segundo con el mismo nombre no pisa al primero.
        javax.swing.SwingUtilities.invokeAndWait { DownloadQueue.enqueue(store, "u/r", "v1", asset("hola.txt", ByteArray(4)), null) }
        waitFor("segundo") { DownloadQueue.jobs.last().finished }
        assertEquals(listOf("Descargas/hola (2).txt", "Descargas/hola.txt"), store.data.value.finderDownloads.map { it.path })
    }

    @Test fun colaYCancelacion() {
        val store = Store()
        Downloader.fake = { "x".encodeToByteArray() }
        Downloader.hold = true
        javax.swing.SwingUtilities.invokeAndWait {
            DownloadQueue.enqueue(store, "u/r", "v1", asset("uno.zip", ByteArray(1)), null)
            DownloadQueue.enqueue(store, "u/r", "v1", asset("dos.zip", ByteArray(1)), null)
        }
        val (uno, dos) = DownloadQueue.jobs.toList()
        assertEquals(DownloadJob.State.RUNNING, uno.state)
        assertEquals(DownloadJob.State.QUEUED, dos.state, "de una en una")
        Downloader.hold = false
        javax.swing.SwingUtilities.invokeAndWait { DownloadQueue.cancel(uno) }
        assertEquals(DownloadJob.State.CANCELLED, uno.state)
        waitFor("la segunda") { dos.finished }
        assertEquals(DownloadJob.State.DONE, dos.state)
        assertEquals(listOf("dos.zip"), store.data.value.finderDownloads.map { it.name })
    }

    @Test fun avisosDeVersionNueva() = runBlocking {
        val store = Store()
        store.update { it.copy(finderFavs = listOf("u/r"), finderNotify = true) }
        var tag = "v1.0"
        Net.fake = { """[{"tag_name":"v2.0-beta","name":"","published_at":"2026-12-05","prerelease":true,"draft":false,"assets":[]},{"tag_name":"$tag","name":"","published_at":"2026-12-01","prerelease":false,"draft":false,"assets":[]}]""" }
        assertEquals(0, FinderUpdates.check(store))
        assertEquals("v1.0", store.data.value.finderSeen["u/r"], "la primera vez solo se apunta")
        assertTrue(LocalNotice.posted.isEmpty())
        assertEquals(0, FinderUpdates.check(store), "no se consulta otra vez antes de 6 h")
        tag = "v1.1"
        assertEquals(1, FinderUpdates.check(store, force = true))
        assertEquals("finder.version.u/r", LocalNotice.posted.single().first)
        assertEquals(listOf("u/r" to "v1.1"), FinderUpdates.pending(store.data.value))
        assertTrue(Daily.lines(store.data.value, LocalDate(2026, 12, 8)).any { it == "Versiones nuevas: r v1.1" })
        assertEquals(0, FinderUpdates.check(store, force = true), "no se repite el aviso")
        FinderUpdates.markSeen(store, "u/r", "v1.1")
        assertTrue(FinderUpdates.pending(store.data.value).isEmpty())
        store.update { it.copy(finderNotify = false) }
        tag = "v9"
        assertEquals(0, FinderUpdates.check(store, force = true), "apagado: no consulta")
    }

    // ───────── CleanThis ─────────

    private fun put(root: String, rel: String, bytes: ByteArray = ByteArray(10)): String = File(root, rel).apply { parentFile.mkdirs(); writeBytes(bytes) }.path.replace('\\', '/')

    @Test fun datosProtegidosNuncaSeleccionables() {
        val docs = AppDisk.documents()
        Store().update { it.copy(themeKey = "sage") } // crea allthis.json
        put(docs, "allthis.json.ilegible-1")
        put(docs, "google-drive.json")
        put(docs, "Boveda/secreto.bin")
        put(docs, "Copias/AllThis-2026.allthis")
        put(docs, "suelto.allthis")
        put(docs, "Grabaciones/nota.m4a")
        val libre = put(docs, "Descargas/app.zip", ByteArray(60 * 1024 * 1024))
        val items = CleanThis.scan(inUse = setOf("Grabaciones/nota.m4a"), skip = emptySet())
        val prot = items.filter { !it.selectable }.map { it.rel }.toSet()
        // 11-dic: guardar ya hace la copia diaria (allthis.json.diaria-1 y su índice), que también está protegida.
        assertEquals(setOf("allthis.json", "allthis.json.diaria-1", "allthis.json.diarias", "allthis.json.ilegible-1", "google-drive.json", "Boveda/secreto.bin", "Copias/AllThis-2026.allthis", "suelto.allthis", "Grabaciones/nota.m4a"), prot)
        assertEquals(0, CleanThis.total(items, items.map { it.path }.toSet() - libre), "lo protegido no suma aunque se pida")
        assertEquals(listOf("Descargas/app.zip"), CleanThis.large(items).map { it.rel })
        assertEquals(FileGroup.ARCHIVES, items.first { it.path == libre }.group)
        // La papelera rechaza lo protegido aunque se le pase directamente.
        val r = Trash.move(items.filter { !it.selectable }.map { it.path }, inUse = setOf("Grabaciones/nota.m4a"))
        assertEquals(0, r.moved); assertEquals(prot.size, r.refused)
        assertTrue(File(docs, "allthis.json").exists() && File(docs, "Boveda/secreto.bin").exists() && File(docs, "Grabaciones/nota.m4a").exists())
        // Fuera de la carpeta de la app: nunca.
        val fuera = File(dir.parentFile, "ajeno-${dir.name}.txt").apply { writeText("x") }
        assertEquals(1, Trash.move(listOf(fuera.path)).refused); assertTrue(fuera.exists()); fuera.delete()
        assertEquals(1, Trash.move(listOf("$docs/../${dir.name}/Descargas/app.zip")).refused, "rutas con «..»")
    }

    @Test fun papeleraYRestaurar() {
        val docs = AppDisk.documents()
        val a = put(docs, "Descargas/a.zip", "uno".encodeToByteArray())
        val t = put(AppDisk.temp(), "cache/temp.bin")
        val c = put(AppDisk.caches(), "miniaturas/x.png")
        val items = CleanThis.scan(skip = emptySet())
        assertEquals(setOf(t, c), CleanThis.regenerable(items).map { it.path }.toSet())
        val r = Trash.move(listOf(a, t, c))
        assertEquals(3, r.moved)
        assertFalse(File(a).exists() || File(t).exists() || File(c).exists())
        assertTrue(CleanThis.scan(skip = emptySet()).none { it.rel.startsWith("Trash") }, "la papelera no sale en el análisis")
        assertEquals(3, Trash.entries().size)
        // Restaurar a su sitio; si ya hay otro, al lado.
        put(docs, "Descargas/a.zip", "nuevo".encodeToByteArray())
        val ea = Trash.entries().first { it.rel == "Descargas/a.zip" }
        assertTrue(Trash.restore(ea.id))
        assertEquals("nuevo", File(docs, "Descargas/a.zip").readText())
        assertEquals("uno", File(docs, "Descargas/a (restaurado).zip").readText())
        val et = Trash.entries().first { it.area == DiskArea.TMP.key }
        assertTrue(Trash.restore(et.id)); assertTrue(File(t).exists())
        // Borrar definitivamente solo lo elegido.
        assertEquals(1, Trash.purge(Trash.entries().map { it.id }))
        assertTrue(Trash.entries().isEmpty())
        assertFalse(File(c).exists())
        assertFalse(Trash.restore("no-existe"))
    }

    @Test fun duplicadosPorTamanoYHuella() {
        val docs = AppDisk.documents()
        val same = Random(2).nextBytes(4096)
        val viejo = put(docs, "Descargas/viejo.bin", same).also { File(it).setLastModified(1_000_000) }
        val nuevo = put(docs, "Descargas/nuevo.bin", same).also { File(it).setLastModified(2_000_000) }
        put(docs, "Descargas/mismo-tamano.bin", Random(9).nextBytes(4096))
        put(docs, "Descargas/vacio1.bin", ByteArray(0)); put(docs, "Descargas/vacio2.bin", ByteArray(0))
        val hashed = mutableListOf<String>()
        val groups = CleanThis.duplicates(CleanThis.scan(skip = emptySet())) { p -> hashed += p; Digests.fileSha256(p) }
        assertEquals(1, groups.size)
        assertEquals(listOf(viejo, nuevo), groups.single().map { it.path })
        assertEquals(setOf(nuevo), CleanThis.proposeDuplicates(groups.single()), "se conserva el más antiguo")
        assertTrue(hashed.none { it.contains("vacio") }, "los vacíos no se leen")
        assertEquals(3, hashed.size, "solo se leen los del mismo tamaño")
    }

    // ───────── Asistente ─────────

    @Test fun resumenDelDia() {
        val d = AppData(
            tasks = listOf(TaskItem("1", "Llamar al banco", "2026-12-08", createdAt = 0), TaskItem("2", "Pagar recibo", "2026-12-09", createdAt = 0), TaskItem("3", "Hecha", "2026-12-08", done = true, createdAt = 0)),
            movements = listOf(
                Movement("a", 1250, false, "Comida", date = "2026-12-02", createdAt = 0),
                Movement("b", 3000, false, "Casa", date = "2026-12-07", createdAt = 0),
                Movement("c", 100000, true, "Nómina", date = "2026-12-01", createdAt = 0),
                Movement("d", 999, false, "Ocio", date = "2026-11-30", createdAt = 0),
                Movement("e", 500, false, "Ocio", date = "2026-12-20", createdAt = 0),
            ),
        )
        val s = DaySummary.of(d, LocalDate(2026, 12, 8))
        assertEquals(listOf("1 tarea: Llamar al banco"), s.todayLines)
        assertEquals(listOf("1 tarea: Pagar recibo"), s.tomorrowLines)
        assertEquals(4250, s.monthSpent); assertEquals(2, s.monthCount); assertEquals(100000, s.monthIncome)
        assertTrue(s.text().contains("Pagar recibo") && s.text().contains("Gastos del mes"))
    }

    @Test fun servidorPropioSoloLocalOHttps() {
        assertEquals("http://192.168.1.10:11434/v1/chat/completions", LocalAi.endpoint("http://192.168.1.10:11434").first)
        assertEquals("http://pc-casa.local:11434/v1/chat/completions", LocalAi.endpoint("http://pc-casa.local:11434/").first)
        assertEquals("https://ia.ejemplo.com/v1/chat/completions", LocalAi.endpoint("https://ia.ejemplo.com/v1").first)
        assertEquals("https://ia.ejemplo.com/v1/chat/completions", LocalAi.endpoint("https://ia.ejemplo.com/v1/chat/completions").first)
        listOf("http://ia.ejemplo.com", "http://8.8.8.8:11434", "ftp://192.168.1.10", "192.168.1.10:11434", "", "http://user:pw@192.168.1.10").forEach {
            assertNull(LocalAi.endpoint(it).first, "debe rechazar «$it»")
        }
        val sin = LocalAi.body("llama3.2", "¿Qué tengo hoy?", null)
        assertTrue(sin.contains("\"model\": \"llama3.2\"") && sin.contains("¿Qué tengo hoy?") && !sin.contains("Mis datos"))
        assertTrue(LocalAi.body("m", "p", "- 1 tarea: X").contains("1 tarea: X"))
        assertEquals("Hola", LocalAi.answer("""{"choices":[{"index":0,"message":{"role":"assistant","content":" Hola "}}]}"""))
        assertNull(LocalAi.answer("""{"error":"x"}"""))
    }
}
