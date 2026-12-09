package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.Banner
import com.allthis.ios.data.Device
import com.allthis.ios.data.DiskSpace
import com.allthis.ios.data.Downloader
import com.allthis.ios.data.FinMath
import com.allthis.ios.data.IPhoneBackup
import com.allthis.ios.data.LlmFile
import com.allthis.ios.data.LlmSpec
import com.allthis.ios.data.LocalAiModel
import com.allthis.ios.data.LocalLlmBridge
import com.allthis.ios.data.MoveKind
import com.allthis.ios.data.Movement
import com.allthis.ios.data.NetInterface
import com.allthis.ios.data.NetLink
import com.allthis.ios.data.NetPath
import com.allthis.ios.data.NetPolicy
import com.allthis.ios.data.NetProbe
import com.allthis.ios.data.ParkingPhoto
import com.allthis.ios.data.PortCheck
import com.allthis.ios.data.PortState
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.Subnet
import com.allthis.ios.data.TcpOutcome
import com.allthis.ios.data.TlsRaw
import com.allthis.ios.data.TlsReport
import com.allthis.ios.data.Transfers
import com.allthis.ios.data.WifiRule
import com.allthis.ios.data.X509
import com.allthis.ios.data.addTransfer
import com.allthis.ios.data.parkAt
import com.allthis.ios.data.removeParkingPhoto
import com.allthis.ios.data.setParkingPhoto
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import java.net.ServerSocket
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Huecos de paridad con Android cerrados el 9-dic: transferencias propias y gasto por día en Finanzas, foto del aparcamiento,
 * «Descargar solo con Wi-Fi» de la IA y, en CyberLab, certificados débiles y puertos cerrados, sin respuesta, banners y subred.
 */
class ParidadNueveDicTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-9dic").toFile().path)
        Device.written.clear(); Device.deleted.clear(); Device.photo = null
        NetPath.link = NetLink.UNKNOWN
        NetProbe.fakeInterfaces = null; NetProbe.fakeTcp = null; NetProbe.fakeTls = null; NetProbe.tcpLog.clear()
    }

    @After fun fin() {
        NetPath.link = NetLink.UNKNOWN
        NetProbe.fakeInterfaces = null; NetProbe.fakeTcp = null; NetProbe.fakeTls = null
        LocalLlmBridge.engine = null
        Downloader.fake = null; Downloader.unmetered.clear()
        AppDisk.fakeSpace = null
        LocalAiModel.reset()
    }

    private fun go(tag: String): SemanticsNodeInteraction {
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag(tag))
        return rule.onNodeWithTag(tag)
    }

    private fun text(tag: String): String =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""

    // ───────────── 1. Finanzas: transferencias propias ─────────────

    @Test fun transferenciaPropiaNoCuentaEnLosTotales() {
        val store = Store()
        store.addMovement(5000, false, "Comida", "", "2026-12-03")
        val id = store.addTransfer(30000, "  Nómina → ahorro  ", "2026-12-05")
        val d = store.data.value
        val t = d.heldMovements.single { it.id == id }
        assertEquals(MoveKind.TRANSFER, t.kind); assertEquals(Transfers.CATEGORY, t.category); assertEquals("Nómina → ahorro", t.note)
        assertFalse(t.income); assertEquals(30000, t.cents)
        assertEquals("Transferencia propia", MoveKind.typeLabel(t))
        assertFalse(MoveKind.counts(t))
        assertTrue(d.movements.none { it.id == id }, "no va a los movimientos que cuentan")
        val tot = FinMath.totals(d.movements + d.heldMovements, LocalDate(2026, 12, 1), LocalDate(2026, 12, 31))
        assertEquals(5000, tot.netExpenses); assertEquals(0, tot.income)
        assertFailsWith<IllegalArgumentException> { store.addTransfer(0, "", "2026-12-05") }
        assertFailsWith<IllegalArgumentException> { store.addTransfer(100, "", "no es fecha") }
        assertEquals(1, store.data.value.heldMovements.size, "lo que no vale no se guarda")
    }

    @Test fun transferenciaDesdeLaPantallaDeFinanzas() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Finance) }
        rule.onNodeWithText("Transferencia").performClick()
        rule.onNodeWithText("no cuenta como gasto ni como ingreso", substring = true).assertExists()
        // Sin categorías: la transferencia va siempre a «Transferencias propias».
        rule.onNodeWithTag("importe").performTextInput("250")
        rule.onNodeWithTag("nota-movimiento").performTextInput("A la cuenta de ahorro")
        rule.onNodeWithTag("guardar-movimiento").performClick()
        rule.waitForIdle()
        val d = store.data.value
        assertTrue(d.movements.isEmpty())
        val t = d.heldMovements.single()
        assertEquals(25000, t.cents); assertEquals(MoveKind.TRANSFER, t.kind); assertEquals("A la cuenta de ahorro", t.note)
        go("no-cuentan")
        rule.onNodeWithText("No cuentan (1)").assertExists()
        rule.onNodeWithText("Transferencia propia").assertExists()
    }

    // ───────────── 1b. Finanzas: gasto por día (Android `FinanceStats.daily`) ─────────────

    private fun mv(id: String, cents: Long, date: String, income: Boolean = false, kind: String = "", status: String = "") =
        Movement(id, cents, income, "Comida", "", date, 1, kind = kind, status = status)

    @Test fun gastoPorDiaComoAndroid() {
        val ms = listOf(
            mv("a", 1000, "2026-12-01"), mv("b", 250, "2026-12-01"), mv("c", 4000, "2026-12-15"),
            mv("d", 900, "2026-12-15", income = true, kind = MoveKind.REFUND), // devolución: no se resta (Android tampoco)
            mv("e", 7000, "2026-12-20", kind = MoveKind.TRANSFER),            // transferencia: no cuenta
            mv("f", 3000, "2026-12-21", status = MoveKind.CANCELLED),         // anulado: no cuenta
            mv("g", 6000, "2026-12-22", income = true),                       // ingreso: no es gasto
            mv("h", 500, "2026-11-30"),                                       // otro mes
        )
        val days = FinMath.daily(ms, 2026, 12)
        assertEquals(31, days.size)
        assertEquals(LocalDate(2026, 12, 1), days.first().first); assertEquals(LocalDate(2026, 12, 31), days.last().first)
        assertEquals(1250, days[0].second); assertEquals(4000, days[14].second)
        assertEquals(0, days[19].second); assertEquals(0, days[20].second); assertEquals(0, days[21].second)
        assertEquals(5250, days.sumOf { it.second })
        assertEquals(29, FinMath.daily(emptyList(), 2028, 2).size, "febrero bisiesto")
        assertEquals(28, FinMath.daily(emptyList(), 2027, 2).size)
    }

    @Test fun graficoDiarioEnEstadisticas() {
        val store = Store()
        val today = com.allthis.ios.data.Format.today()
        val day = LocalDate(today.year, today.month, 3).toString()
        store.addMovement(1234, false, "Comida", "", day)
        rule.setContent { AllThisIosApp(store, Screen.FinanceStats) }
        go("gasto-diario")
        assertTrue(text("gasto-diario-resumen").contains("12,34"), text("gasto-diario-resumen"))
        assertTrue(text("gasto-diario-resumen").contains("Días con gasto: 1"))
        // En la vista por año no hay gráfico diario.
        rule.onNodeWithText("Año").performClick()
        rule.onAllNodesWithTag("gasto-diario").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
    }

    // ───────────── 2. Garaje: foto del aparcamiento ─────────────

    private fun png(): String {
        val f = kotlin.io.path.createTempFile("aparcamiento", ".png").toFile()
        ImageIO.write(BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", f)
        return f.absolutePath
    }

    @Test fun fotoDelAparcamientoSeGuardaYSeQuita() {
        val store = Store()
        val (id, _) = store.parkAt(43.26, -2.93, "Planta -2")
        assertEquals("Este aparcamiento ya no existe", store.setParkingPhoto("nada", png()))
        assertEquals("No se pudo usar esa foto.", store.setParkingPhoto(id, "/no/existe.jpg"))
        assertNull(store.setParkingPhoto(id, png(), now = 111))
        val first = ParkingPhoto.of(store.data.value.records.single { it.id == id })
        assertEquals("photos/parking-111.jpg", first)
        assertTrue(Device.written.containsKey(first))
        // Al cambiarla se borra la anterior (solo la usaba este aparcamiento).
        assertNull(store.setParkingPhoto(id, png(), now = 222))
        assertEquals("photos/parking-222.jpg", ParkingPhoto.of(store.data.value.records.single { it.id == id }))
        assertTrue(first in Device.deleted)
        // Va en la copia del iPhone.
        assertTrue("photos/parking-222.jpg" in IPhoneBackup.filePaths(store.data.value))
        store.removeParkingPhoto(id)
        assertEquals("", ParkingPhoto.of(store.data.value.records.single { it.id == id }))
        assertTrue("photos/parking-222.jpg" in Device.deleted)
    }

    @Test fun fotoDelAparcamientoDesdeLaPantalla() {
        val store = Store()
        val (id, _) = store.parkAt(43.26, -2.93, "Planta -2")
        Device.photo = png()
        rule.setContent { AllThisIosApp(store, Screen.Records("garage.parking")) }
        go("foto-aparcar").performClick()
        rule.waitForIdle()
        val path = ParkingPhoto.of(store.data.value.records.single { it.id == id })
        assertTrue(path.startsWith("photos/parking-") && Device.written.containsKey(path), path)
        go("quitar-foto-aparcar").performClick()
        rule.waitForIdle()
        assertEquals("", ParkingPhoto.of(store.data.value.records.single { it.id == id }))
        // Si se cancela el selector no cambia nada.
        Device.photo = null
        go("foto-aparcar").performClick()
        rule.waitForIdle()
        assertEquals("", ParkingPhoto.of(store.data.value.records.single { it.id == id }))
    }

    @Test fun restaurarSinElArchivoDeLaFotoConservaElAparcamiento() {
        val rec = Rec("p1", "parking", "Aparcamiento", extra = mapOf(ParkingPhoto.KEY to "photos/parking-5.jpg"))
        val json = Json { encodeDefaults = true }.encodeToString(AppData.serializer(), AppData(records = listOf(rec)))
        val a = Store()
        a.restoreIPhone(json)
        val got = a.data.value.records.single { it.id == "p1" }
        assertEquals("", ParkingPhoto.of(got), "sin el archivo no se apunta la foto")
        // Otro iPhone (carpeta vacía): con el archivo en la copia, la foto se conserva.
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-9dic-b").toFile().path)
        val b = Store()
        b.restoreIPhone(json, mapOf("photos/parking-5.jpg" to byteArrayOf(1, 2, 3)))
        assertEquals("photos/parking-5.jpg", ParkingPhoto.of(b.data.value.records.single { it.id == "p1" }))
    }

    // ───────────── 3. IA: descargar solo con Wi-Fi ─────────────

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private val config = """{"model_type":"qwen3"}""".encodeToByteArray()
    private val small = LlmSpec("prueba", "Modelo de prueba", "prueba/modelo", "abc123", "Apache 2.0", listOf(LlmFile("config.json", config.size.toLong(), sha(config))))
    private val roomy = DiskSpace(64_000_000_000, 20_000_000_000, null)

    private fun until(ms: Long = 10_000, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!cond()) { check(System.currentTimeMillis() < end) { "No se cumplió a tiempo" }; SwingUtilities.invokeAndWait {}; Thread.sleep(10) }
    }

    @Test fun reglaDeSoloWifi() {
        assertNull(WifiRule.refusal(true, NetLink.UNMETERED))
        assertNull(WifiRule.refusal(true, NetLink.UNKNOWN), "si aún no se sabe, no se bloquea (la sesión no usará datos igualmente)")
        assertNull(WifiRule.refusal(false, NetLink.METERED))
        assertTrue(WifiRule.refusal(true, NetLink.METERED)!!.contains("datos móviles"))
        assertTrue(WifiRule.refusal(false, NetLink.OFFLINE)!!.contains("No hay conexión"))
        assertTrue(AppData().aiWifiOnly, "como Android: activado por defecto")
    }

    @Test fun soloWifiNoEmpiezaConDatosYUsaLaSesionSinDatos() {
        LocalLlmBridge.engine = FakeLlm()
        LocalAiModel.reset(small)
        Downloader.fake = { if (it == small.url(small.files[0])) config else null }
        val no = LocalAiModel.download(roomy, wifiOnly = true, link = NetLink.METERED)
        assertNotNull(no); assertTrue(no.contains("datos móviles"))
        assertFalse(LocalAiModel.status.value.busy)
        assertTrue(Downloader.unmetered.isEmpty(), "no se pidió nada")
        // Con Wi-Fi: se descarga por la sesión que nunca usa datos móviles.
        assertNull(LocalAiModel.download(roomy, wifiOnly = true, link = NetLink.UNMETERED))
        until { LocalAiModel.status.value.installed && !LocalAiModel.status.value.busy }
        assertEquals(1, Downloader.unmetered.size)
    }

    @Test fun sinSoloWifiSeDescargaConDatos() {
        LocalLlmBridge.engine = FakeLlm()
        LocalAiModel.reset(small)
        Downloader.fake = { if (it == small.url(small.files[0])) config else null }
        assertNull(LocalAiModel.download(roomy, wifiOnly = false, link = NetLink.METERED))
        until { LocalAiModel.status.value.installed && !LocalAiModel.status.value.busy }
        assertTrue(Downloader.unmetered.isEmpty(), "sesión normal")
    }

    @Test fun interruptorSoloWifiEnElAsistente() {
        LocalLlmBridge.engine = FakeLlm()
        LocalAiModel.reset(small); LocalAiModel.refresh()
        AppDisk.fakeSpace = roomy
        NetPath.link = NetLink.METERED
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Assistant) }
        rule.onNodeWithText("Descargar solo con Wi-Fi").assertExists()
        rule.onNodeWithTag("descargar-ia").performClick()
        rule.onNodeWithText("Solo se usará la Wi-Fi", substring = true).assertExists()
        rule.onNodeWithTag("confirmar-descarga-ia").performClick()
        rule.waitForIdle()
        assertTrue(text("mensaje-ia").contains("datos móviles"))
        assertFalse(LocalAiModel.status.value.busy)
        // Se apaga el interruptor: queda guardado.
        rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag("ia-wifi"))).performClick()
        rule.waitForIdle()
        assertFalse(store.data.value.aiWifiOnly)
    }

    // ───────────── 4. CyberLab: certificados débiles ─────────────

    /** Certificado autofirmado de verdad, generado con keytool (RSA de [bits] y firma [alg]). */
    private fun keytoolCert(bits: Int, alg: String): X509Certificate {
        val dir = kotlin.io.path.createTempDirectory("allthis-cert").toFile()
        val ks = File(dir, "k.p12")
        val exe = File(System.getProperty("java.home"), "bin/" + if (System.getProperty("os.name").startsWith("Windows")) "keytool.exe" else "keytool")
        val p = ProcessBuilder(exe.path, "-genkeypair", "-alias", "a", "-keyalg", "RSA", "-keysize", "$bits", "-sigalg", alg, "-dname", "CN=viejo.test, O=Pruebas",
            "-validity", "30", "-keystore", ks.path, "-storetype", "PKCS12", "-storepass", "cambiala", "-keypass", "cambiala", "-noprompt")
            .redirectErrorStream(true).start()
        p.inputStream.readBytes()
        assertTrue(p.waitFor(60, TimeUnit.SECONDS) && p.exitValue() == 0, "keytool")
        val store = KeyStore.getInstance("PKCS12").apply { ks.inputStream().use { load(it, "cambiala".toCharArray()) } }
        return store.getCertificate("a") as X509Certificate
    }

    @Test fun certificadoConFirmaDebilYClaveCorta() {
        val j = keytoolCert(1024, "SHA1withRSA")
        val c = X509.parse(j.encoded)!!
        assertEquals("SHA1withRSA", c.signatureAlgorithm)
        assertEquals("RSA 1024 bits", c.publicKey); assertEquals(1024, c.rsaBits)
        assertTrue(c.selfSigned); assertTrue(c.weakSignature)
        val now = j.notBefore.time + 86_400_000
        val titles = TlsReport.of("viejo.test", TlsRaw(listOf(j.encoded), false, null), now)!!.findings(now).map { it.title }
        assertTrue("Autofirmado" in titles, "$titles")
        assertTrue("Firma débil (SHA1withRSA)" in titles, "$titles")
        assertTrue("Clave RSA corta (1024 bits)" in titles, "$titles")
    }

    @Test fun certificadoModernoSinAvisosDeFirma() {
        val j = keytoolCert(2048, "SHA256withRSA")
        val c = X509.parse(j.encoded)!!
        assertEquals("SHA256withRSA", c.signatureAlgorithm); assertEquals("RSA 2048 bits", c.publicKey)
        assertFalse(c.weakSignature)
        val now = j.notBefore.time + 86_400_000
        val titles = TlsReport.of("viejo.test", TlsRaw(listOf(j.encoded), true, null), now)!!.findings(now).map { it.title }
        assertTrue(titles.none { it.startsWith("Firma débil") || it.startsWith("Clave RSA corta") }, "$titles")
        // El de prueba con curva P-256 (ECDSA con SHA-256), también autofirmado.
        val ec = X509.parse(ToolsParityTest().leaf)!!
        assertEquals("SHA256withECDSA", ec.signatureAlgorithm); assertEquals("EC 256 bits", ec.publicKey); assertTrue(ec.selfSigned); assertNull(ec.rsaBits)
    }

    @Test fun firmaYClaveIgualQueJavaEnLosCertificadosDeConfianza() {
        val ks = KeyStore.getInstance(KeyStore.getDefaultType())
        File(System.getProperty("java.home"), "lib/security/cacerts").inputStream().use { ks.load(it, null) }
        var n = 0
        for (alias in ks.aliases()) {
            val j = ks.getCertificate(alias) as? X509Certificate ?: continue
            val c = X509.parse(j.encoded) ?: error("no se pudo leer $alias")
            assertEquals(j.sigAlgName.uppercase(), c.signatureAlgorithm.uppercase(), alias)
            (j.publicKey as? RSAPublicKey)?.let { assertEquals("RSA ${it.modulus.bitLength()} bits", c.publicKey, alias) }
            if (c.selfSigned) assertEquals(j.subjectX500Principal, j.issuerX500Principal, alias)
            n++
        }
        assertTrue(n > 50)
    }

    // ───────────── 4b. CyberLab: puertos cerrados, sin respuesta, banners y subred ─────────────

    @Test fun estadosDePuertosYResumen() {
        assertEquals(PortState.OPEN, PortCheck.result(22, TcpOutcome(true, 3, null, "SSH-2.0-OpenSSH_9.6")).state)
        assertEquals(PortState.CLOSED, PortCheck.result(23, TcpOutcome(false, null, "Rechazada")).state)
        assertEquals(PortState.FILTERED, PortCheck.result(80, TcpOutcome(false, null, "Sin respuesta")).state)
        assertNull(PortCheck.result(80, TcpOutcome(false, null, "Sin respuesta", "x")).banner, "solo hay banner si está abierto")
        val r = listOf(PortCheck.result(22, TcpOutcome(true, 3, null, "SSH-2.0-OpenSSH_9.6")), PortCheck.result(23, TcpOutcome(false, null, "Rechazada")),
            PortCheck.result(80, TcpOutcome(false, null, "Sin respuesta")), PortCheck.result(443, TcpOutcome(false, null, "Sin respuesta")))
        assertEquals("1 abierto · 1 cerrado · 2 sin respuesta", PortCheck.summary(r))
        val f = PortCheck.findings(r).single()
        assertTrue(f.detail.contains("SSH-2.0-OpenSSH_9.6"), f.detail)
        val none = PortCheck.findings(r.drop(1)).single()
        assertEquals("Ningún puerto abierto de los comprobados", none.title)
        assertEquals("Hola mundo SSH", Banner.clean("Hola\r\n\u0000mundo\tSSH".encodeToByteArray()))
        assertNull(Banner.clean(byteArrayOf(0, 1, 2)))
        assertEquals(80, Banner.clean(ByteArray(200) { 'a'.code.toByte() })!!.length)
    }

    @Test fun subredDeLaWifi() {
        assertTrue(Subnet.contains("192.168.1.33", 24, "192.168.1.200"))
        assertFalse(Subnet.contains("192.168.1.33", 24, "192.168.2.5"))
        assertTrue(Subnet.contains("10.0.5.1", 16, "10.0.200.9"))
        val wifi = listOf(NetInterface("en0", "192.168.1.33", 24, false), NetInterface("pdp_ip0", "10.20.30.40", 32, false))
        assertFalse(Subnet.outside("192.168.1.20", wifi))
        assertTrue(Subnet.outside("192.168.5.20", wifi))
        assertFalse(Subnet.outside("fd00::1", wifi), "IPv6: no se sabe, no se avisa")
        assertFalse(Subnet.outside("192.168.5.20", listOf(NetInterface("pdp_ip0", "10.20.30.40", 32, false))), "sin Wi-Fi no se avisa")
    }

    @Test fun bannerDeVerdadConUnServidorLocal() {
        ServerSocket(0).use { server ->
            thread { runCatching { server.accept().use { s -> s.getOutputStream().write("SSH-2.0-Prueba\r\n".encodeToByteArray()); s.getOutputStream().flush(); Thread.sleep(300) } } }
            var got: TcpOutcome? = null
            NetProbe.tcp("127.0.0.1", server.localPort, 2000, 1000) { got = it }
            until { got != null }
            assertTrue(got!!.ok); assertEquals("SSH-2.0-Prueba", got!!.banner)
        }
        // Sin pedir banner no se lee nada.
        ServerSocket(0).use { server ->
            thread { runCatching { server.accept().use { s -> s.getOutputStream().write("hola".encodeToByteArray()); Thread.sleep(300) } } }
            var got: TcpOutcome? = null
            NetProbe.tcp("127.0.0.1", server.localPort, 2000) { got = it }
            until { got != null }
            assertTrue(got!!.ok); assertNull(got!!.banner)
        }
    }

    @Test fun puertosEnLaPantalla() {
        NetProbe.fakeInterfaces = listOf(NetInterface("en0", "192.168.1.33", 24, false))
        NetProbe.fakeTcp = { _, p -> when (p) {
            22 -> TcpOutcome(true, 4, null, "SSH-2.0-OpenSSH_9.6")
            80, 443 -> TcpOutcome(false, null, "Sin respuesta")
            else -> TcpOutcome(false, null, "Rechazada")
        } }
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.CyberLab) }
        rule.onNodeWithText("Red").performClick()
        rule.onNodeWithTag("cyberlab-lista").performScrollToNode(hasTestTag("tarjeta-puertos"))
        rule.onNodeWithTag("ip-equipo").performTextInput("192.168.5.20")
        rule.onNodeWithTag("equipo-propio").performClick()
        rule.onNodeWithTag("comprobar-puertos").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("puerto-abierto").fetchSemanticsNodes().size == 1 && rule.onAllNodesWithTag("puertos-closed").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("cyberlab-lista").performScrollToNode(hasTestTag("fuera-subred"))
        rule.onNodeWithTag("fuera-subred").assertExists()
        assertTrue(text("puerto-banner").contains("SSH-2.0-OpenSSH_9.6"))
        assertTrue(text("puertos-mensaje").contains("1 abierto") && text("puertos-mensaje").contains("2 sin respuesta"), text("puertos-mensaje"))
        assertTrue(text("puertos-filtered").startsWith("Sin respuesta (2): 80, 443"), text("puertos-filtered"))
        assertTrue(text("puertos-closed").startsWith("Cerrado ("))
        // En la misma subred no se avisa.
        rule.onNodeWithTag("ip-equipo").performTextReplacement("192.168.1.20")
        rule.onNodeWithTag("comprobar-puertos").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("puertos-closed").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithTag("fuera-subred").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
    }

    @Test fun puertoDeLaListaCortaNuncaFueraDeLaPolitica() {
        // La comprobación sigue siendo de la lista corta y de una IP privada: un puerto fuera de la lista no se toca.
        val t = NetPolicy.portTarget("192.168.1.20") as NetPolicy.Target.Allowed
        val asked = mutableListOf<Int>()
        val r = runBlocking { PortCheck.run(t, listOf(22, 12345), connect = { _, p, _ -> asked += p; TcpOutcome(false, null, "Rechazada") }) }
        assertEquals(listOf(22), asked); assertEquals(PortState.CLOSED, r.single().state)
    }
}
