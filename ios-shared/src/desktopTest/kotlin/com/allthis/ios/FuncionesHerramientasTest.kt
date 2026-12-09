package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Channel
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.DoneLinks
import com.allthis.ios.data.Format
import com.allthis.ios.data.Http
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.IptvLeakReview
import com.allthis.ios.data.NetLink
import com.allthis.ios.data.NetPath
import com.allthis.ios.data.OcrState
import com.allthis.ios.data.Playlist
import com.allthis.ios.data.PwnedCheck
import com.allthis.ios.data.QrDevice
import com.allthis.ios.data.Rec
import com.allthis.ios.data.SensitiveClip
import com.allthis.ios.data.Store
import com.allthis.ios.data.TimerMath
import com.allthis.ios.data.setNodeLocked
import com.allthis.ios.data.setClipboardSeconds
import com.allthis.ios.data.addDoc
import com.allthis.ios.ui.CyberLabScreen
import com.allthis.ios.ui.DoneLinkStates
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.security.MessageDigest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Herramientas (9-dic, 2.ª ronda): pendientes de la revisión anterior y funciones nuevas. */
class FuncionesHerramientasTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-funciones-herr").toFile().path)
        Http.handler = null; Http.log.clear()
        Clipboard.text = null; Clipboard.expiresIn = null; Clipboard.localOnly = false
        NetPath.link = NetLink.UNKNOWN
        Biometrics.succeed = true; Biometrics.available = "Face ID"
        QrDevice.toScan = null
        DoneLinkStates.states.value = emptyMap()
        IncomingLinks.consume()
    }

    @After fun despues() { Http.handler = null; NetPath.link = NetLink.UNKNOWN; Biometrics.succeed = true }

    private fun textOf(tag: String): String =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""

    private fun scrollTo(tag: String) = rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))

    // ───────────── Pendiente 1: «Crear sin empezar» con los minutos vacíos ─────────────

    @Test fun crearSinEmpezarConMinutosVaciosEnsenaElAviso() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Timers) }
        rule.onNodeWithTag("minutos").performTextClearance()
        rule.onNodeWithTag("aviso-duracion").assertDoesNotExist() // no se regaña antes de pulsar
        rule.onNodeWithTag("crear-temporizador").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.timers.isEmpty(), "no se crea nada")
        // Antes: con el campo vacío el toque no hacía nada y no salía ningún aviso.
        rule.onNodeWithTag("aviso-duracion").assertExists()
        rule.onNodeWithText("Escribe cuántos minutos: entre 1 segundo y 24 horas.").assertExists()
        // Al escribir una duración válida, el aviso se va y se crea parado.
        rule.onNodeWithTag("minutos").performTextInput("3")
        rule.onNodeWithTag("aviso-duracion").assertDoesNotExist()
        rule.onNodeWithTag("crear-temporizador").performClick()
        rule.waitForIdle()
        assertEquals(180, store.data.value.timers.single().totalSec)
    }

    @Test fun avisoDeDuracionLogica() {
        assertNull(TimerMath.durationWarning("5", valid = true, tried = true))
        assertNull(TimerMath.durationWarning("", valid = false, tried = false))
        assertEquals("Escribe cuántos minutos: entre 1 segundo y 24 horas.", TimerMath.durationWarning(" ", valid = false, tried = true))
        assertEquals("Elige una duración entre 1 segundo y 24 horas.", TimerMath.durationWarning("0", valid = false, tried = false))
    }

    // ───────────── 1. «¿Está filtrada?» (Have I Been Pwned por rangos) ─────────────

    private fun javaSha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02X".format(it) }

    /** Respuesta grabada con el formato de api.pwnedpasswords.com/range/5BAA6 (recortada), con relleno «:0» y CRLF. */
    private val rangoPassword = listOf(
        "1D2DA4053E34E76F6576ED1DA63134B5E2A:2",
        "1E4C9B93F3F0682250B6CF8331B7EE68FD8:12430",
        "1E4D2F3A0B4C5D6E7F8091A2B3C4D5E6F70:0",
        "1F2B668E8AABEF1C59E9EC6F82E3F3CD786:1",
    ).joinToString("\r\n")

    @Test fun huellaSha1ComoJavaYPartida() {
        for (s in listOf("password", "", "contraseña con ñ y emoji 😀", "a".repeat(200), "Tr0ub4dor&3")) assertEquals(javaSha1(s), PwnedCheck.sha1Hex(s), s)
        val p = PwnedCheck.split("password")
        assertEquals("5BAA6", p.prefix)
        assertEquals("1E4C9B93F3F0682250B6CF8331B7EE68FD8", p.suffix)
        assertFalse(p.toString().contains(p.suffix), "el sufijo no sale en textos")
    }

    @Test fun cuentaSinDistinguirMayusculasYSinRelleno() {
        assertEquals(12430, PwnedCheck.countIn(rangoPassword, "1e4c9b93f3f0682250b6cf8331b7ee68fd8"))
        assertEquals(0, PwnedCheck.countIn(rangoPassword, "1E4D2F3A0B4C5D6E7F8091A2B3C4D5E6F70"), "las líneas de relleno (0) no cuentan")
        assertEquals(0, PwnedCheck.countIn(rangoPassword, "FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF"))
        assertEquals(0, PwnedCheck.countIn("basura\n:\nABC:x", "ABC"))
        assertEquals("12.430", PwnedCheck.thousands(12430)); assertEquals("1.234.567", PwnedCheck.thousands(1234567)); assertEquals("999", PwnedCheck.thousands(999))
    }

    @Test fun soloSeEnviaElPrefijoConRellenoYAgenteGenerico() {
        var sent: Pair<String, Map<String, String>>? = null
        Http.handler = { m, url, h, body -> assertEquals("GET", m); assertNull(body); sent = url to h; 200 to rangoPassword.encodeToByteArray() }
        var r: PwnedCheck.Result? = null
        PwnedCheck.check("password") { r = it }
        assertEquals(PwnedCheck.Result.Leaked(12430), r)
        assertEquals("https://api.pwnedpasswords.com/range/5BAA6", sent!!.first)
        assertEquals("true", sent!!.second["Add-Padding"])
        assertTrue(sent!!.second["User-Agent"]!!.isNotBlank())
        assertFalse(sent!!.first.substringAfter("/range/").contains("password") || sent.toString().contains("1E4C9B93"), "ni la contraseña ni el resto de la huella salen")
        assertEquals("Aparece 12.430 veces en filtraciones: no la uses.", PwnedCheck.message(r!!))
    }

    @Test fun limpiaSinConexionYErrores() {
        Http.handler = { _, _, _, _ -> 200 to rangoPassword.encodeToByteArray() }
        var r: PwnedCheck.Result? = null
        PwnedCheck.check("otra-que-no-esta-x9") { r = it }
        assertEquals(PwnedCheck.Result.Clean, r)
        assertEquals("No aparece en filtraciones conocidas. Aun así, úsala solo en un sitio.", PwnedCheck.message(r!!))
        // Sin conexión según el sistema: no se hace ninguna petición.
        Http.log.clear(); NetPath.link = NetLink.OFFLINE
        PwnedCheck.check("password") { r = it }
        assertEquals(PwnedCheck.Result.Offline, r); assertTrue(Http.log.isEmpty())
        // Código 0 (la petición no llegó) también es «Sin conexión».
        NetPath.link = NetLink.UNKNOWN; Http.handler = null
        PwnedCheck.check("password") { r = it }
        assertEquals(PwnedCheck.Result.Offline, r)
        assertTrue(PwnedCheck.message(r!!).startsWith("Sin conexión"))
        assertEquals(PwnedCheck.Result.Failed(503), PwnedCheck.interpret(503, null, "X"))
        assertTrue(PwnedCheck.message(PwnedCheck.Result.Failed(429)).contains("demasiadas consultas"))
    }

    @Test fun pantallaEstaFiltrada() {
        Http.handler = { _, _, _, _ -> 200 to rangoPassword.encodeToByteArray() }
        rule.setContent { CyberLabScreen {} }
        rule.onNodeWithTag("pwned-comprobar").assertDoesNotExist() // sin contraseña escrita no hay botón
        rule.onNodeWithTag("comprobar").performTextInput("password")
        rule.onNodeWithTag("pwned-explicacion").assertTextContains("solo sus 5 primeros caracteres", substring = true)
        assertTrue(Http.log.isEmpty(), "no se envía nada hasta pulsar")
        rule.onNodeWithTag("pwned-comprobar").performClick()
        rule.waitForIdle()
        assertEquals("Aparece 12.430 veces en filtraciones: no la uses.", textOf("pwned-resultado"))
        assertEquals(1, Http.log.size)
        // Al cambiar la contraseña, el resultado anterior desaparece.
        rule.onNodeWithTag("comprobar").performTextInput("x")
        rule.onNodeWithTag("pwned-resultado").assertDoesNotExist()
    }

    // ── Revisión en bloque de las listas IPTV ──

    private fun lista(name: String, vararg urls: String) = Playlist(name.lowercase(), name, urls.mapIndexed { i, u -> Channel("Canal $i", u) })

    private val listas = listOf(
        lista("Casa", "http://tv.ejemplo.org:8080/live/pepe/password/1.ts", "http://tv.ejemplo.org:8080/live/pepe/password/2.ts"),
        lista("Bar", "https://ana:password@otro.ejemplo.net/lista.m3u8", "https://cdn.ejemplo.com/player_api.php?username=luis&password=Distinta%2199"),
        lista("Libre", "https://abierto.ejemplo.org/canal.m3u8"),
    )

    @Test fun credencialesDeLasListas() {
        val e = IptvLeakReview.collect(listas)
        assertEquals(3, e.size)
        assertEquals(listOf("tv.ejemplo.org", "otro.ejemplo.net", "cdn.ejemplo.com"), e.map { it.cred.host })
        assertEquals(listOf("pepe", "ana", "luis"), e.map { it.cred.user })
        assertEquals("Distinta!99", e[2].cred.password)
        assertEquals(2, e[0].channels); assertEquals(listOf("Casa"), e[0].lists)
        // «password» se usa en dos servidores: las dos marcadas como repetidas; la tercera no.
        assertEquals(listOf(true, true, false), e.map { it.repeated })
        assertEquals(1, e[0].sameElsewhere)
        assertEquals("pe•••", IptvLeakReview.maskUser("pepe")); assertEquals("•••", IptvLeakReview.maskUser("ana"))
        e.forEach { assertFalse(it.toString().contains(it.cred.password), "la contraseña no sale en textos: $it") }
        assertNull(IptvLeakReview.credOf("https://abierto.ejemplo.org/canal.m3u8"))
        assertEquals("juan", IptvLeakReview.credOf("http://srv.tv/juan/clave/123")?.user)
    }

    @Test fun revisionEnBloqueUnaConsultaPorContrasena() {
        val distinta = PwnedCheck.split("Distinta!99")
        Http.handler = { _, url, _, _ ->
            200 to (if (url.endsWith("5BAA6")) rangoPassword else "${distinta.suffix.dropLast(1)}0:3").encodeToByteArray()
        }
        val e = IptvLeakReview.collect(listas)
        var res: Map<Int, PwnedCheck.Result>? = null
        val progress = mutableListOf<Pair<Int, Int>>()
        IptvLeakReview.run(e, { d, t -> progress += d to t }) { res = it }
        assertEquals(2, Http.log.size, "«password» se consulta una sola vez aunque esté en dos listas")
        assertEquals(PwnedCheck.Result.Leaked(12430), res!![0]); assertEquals(PwnedCheck.Result.Leaked(12430), res!![1])
        assertEquals(PwnedCheck.Result.Clean, res!![2])
        assertEquals(listOf(0 to 2, 1 to 2, 2 to 2), progress)
        // Sin conexión se para enseguida.
        Http.log.clear(); NetPath.link = NetLink.OFFLINE
        IptvLeakReview.run(e, { _, _ -> }) { res = it }
        assertTrue(Http.log.isEmpty()); assertTrue(res!!.values.all { it == PwnedCheck.Result.Offline })
    }

    @Test fun pantallaRevisionIptv() {
        Http.handler = { _, url, _, _ -> 200 to (if (url.endsWith("5BAA6")) rangoPassword else "").encodeToByteArray() }
        val store = Store()
        store.update { it.copy(playlists = listas) }
        rule.setContent { CyberLabScreen(store) {} }
        rule.onNodeWithTag("cyberlab-lista").performScrollToNode(hasTestTag("iptv-credenciales"))
        rule.onNodeWithTag("iptv-repetida-0").assertExists()
        rule.onNodeWithTag("iptv-repetida-2").assertDoesNotExist()
        assertTrue(Http.log.isEmpty(), "las repetidas se ven sin enviar nada")
        rule.onNodeWithTag("iptv-revisar").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("cyberlab-lista").performScrollToNode(hasTestTag("iptv-resumen"))
        assertEquals("2 filtradas: cámbialas con tu proveedor.", textOf("iptv-resumen"))
        rule.onNodeWithTag("cyberlab-lista").performScrollToNode(hasTestTag("iptv-filtrada-2"))
        assertTrue(textOf("iptv-filtrada-2").startsWith("No aparece"))
        rule.onNodeWithText("Distinta!99", substring = true).assertDoesNotExist() // las contraseñas nunca se enseñan
    }

    // ───────────── 2. Copiar con caducidad y solo en este iPhone ─────────────

    @Test fun portapapelesSensibleLogicaYDatosAntiguos() {
        assertEquals(60, AppData().clipboardSeconds)
        assertEquals(60, Json { ignoreUnknownKeys = true }.decodeFromString(AppData.serializer(), "{}").clipboardSeconds, "los datos de antes leen 60")
        assertEquals(listOf(30, 60, 300), SensitiveClip.choices)
        assertEquals(60, SensitiveClip.normalize(7)); assertEquals(300, SensitiveClip.normalize(300))
        assertEquals("Copiado; se borrará en 1 min", SensitiveClip.message(60))
        assertEquals("Copiado; se borrará en 30 s", SensitiveClip.message(30))
        assertEquals("Copiado; se borrará en 5 min", SensitiveClip.copy("secreto", 300))
        assertEquals("secreto", Clipboard.text); assertEquals(300, Clipboard.expiresIn); assertTrue(Clipboard.localOnly)
        Clipboard.copy("normal"); assertNull(Clipboard.expiresIn); assertFalse(Clipboard.localOnly)
    }

    @Test fun contrasenaGeneradaSeCopiaConCaducidad() {
        val store = Store()
        store.setClipboardSeconds(300)
        rule.setContent { CyberLabScreen(store) {} }
        rule.onNodeWithTag("generar").performClick()
        val pw = textOf("contrasena")
        rule.onNodeWithTag("copiar-contrasena").performClick()
        assertEquals(pw, Clipboard.text); assertEquals(300, Clipboard.expiresIn); assertTrue(Clipboard.localOnly)
        assertEquals("Copiado; se borrará en 5 min", textOf("mensaje-cyberlab"))
    }

    @Test fun claveWifiDeUnQrSeCopiaConCaducidad() {
        QrDevice.toScan = "WIFI:T:WPA;S:Bar;P:abc123;;"
        rule.setContent { AllThisIosApp(Store(), Screen.QrRead) }
        rule.onNodeWithTag("escanear").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("copiar-qr").performClick()
        assertEquals("abc123", Clipboard.text); assertEquals(60, Clipboard.expiresIn); assertTrue(Clipboard.localOnly)
        assertEquals("Clave copiada; se borrará en 1 min", textOf("qr-copiado"))
    }

    @Test fun enlaceDeUnQrSeCopiaNormal() {
        QrDevice.toScan = "https://ejemplo.com/x"
        rule.setContent { AllThisIosApp(Store(), Screen.QrRead) }
        rule.onNodeWithTag("escanear").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("copiar-qr").performClick()
        assertEquals("https://ejemplo.com/x", Clipboard.text); assertNull(Clipboard.expiresIn)
    }

    @Test fun textoDeUnDocumentoSeCopiaConCaducidad() {
        val store = Store()
        store.setClipboardSeconds(30)
        val id = store.addDoc(DocItem("", "Póliza", "p.pdf", "Documentos/p.pdf", ocr = "PÓLIZA 123", ocrState = OcrState.DONE))
        rule.setContent { AllThisIosApp(store, Screen.Documents(id)) }
        scrollTo("copiar-texto")
        rule.onNodeWithTag("copiar-texto").performClick()
        assertEquals("PÓLIZA 123", Clipboard.text); assertEquals(30, Clipboard.expiresIn); assertTrue(Clipboard.localOnly)
        scrollTo("mensaje-documento")
        assertTrue(textOf("mensaje-documento").startsWith("Texto copiado; se borrará en 30 s"))
    }

    @Test fun ajusteDelPortapapeles() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        scrollTo("ajustes-portapapeles")
        rule.onNodeWithText("30 s").performClick()
        rule.waitForIdle()
        assertEquals(30, store.data.value.clipboardSeconds)
        rule.onNodeWithText("5 min").performClick()
        rule.waitForIdle()
        assertEquals(300, Store().data.value.clipboardSeconds, "se guarda")
    }

    // ───────────── 3. «Hecho hoy» con allthis://hecho (atajos y pegatinas NFC) ─────────────

    private val today get() = Format.today().toString()

    private fun storeConPlanta(history: List<String> = listOf("2026-01-02")): Store = Store().apply {
        update { it.copy(records = listOf(Rec("a-plants-7", "plant", "Monstera", date = "2026-01-02", history = history), Rec("n1", "pantry", "Arroz"))) }
    }

    @Test fun enlaceHechoSeLee() {
        assertEquals(Incoming.Done("a-plants-7", "Con abono"), IncomingLinks.parse("allthis://hecho?registro=a-plants-7&nota=Con%20abono"))
        assertEquals(Incoming.Done("abc"), IncomingLinks.parse("ALLTHIS://done?id=abc"))
        assertIs<Incoming.Invalid>(IncomingLinks.parse("allthis://hecho"))
        assertIs<Incoming.Invalid>(IncomingLinks.parse("allthis://hecho?registro=../../x"))
        assertIs<Incoming.Invalid>(IncomingLinks.parse("allthis://hecho?registro=" + "a".repeat(81)))
        assertEquals("allthis://hecho?registro=a-plants-7", DoneLinks.link("a-plants-7"))
        // El de LiveContainer lleva el mismo enlace en Base64.
        val lc = DoneLinks.liveContainerLink("a-plants-7")
        assertTrue(lc.startsWith("livecontainer://open-url?url="))
        val b64 = lc.substringAfter("url=").replace("%2B", "+").replace("%2F", "/").replace("%3D", "=")
        assertEquals("allthis://hecho?registro=a-plants-7", String(java.util.Base64.getDecoder().decode(b64)))
        assertTrue(IncomingLinks.handle("allthis://hecho?registro=x1"))
        assertTrue((IncomingLinks.pending.value as Incoming.Done).receivedAt > 0)
        IncomingLinks.consume()
    }

    @Test fun apuntarNoDuplicaYSeDeshace() {
        val store = storeConPlanta()
        val ready = DoneLinks.check(store.data.value, "a-plants-7")
        assertIs<DoneLinks.Check.Ready>(ready); assertEquals("Regada hoy", ready.action); assertEquals("home.plants", ready.nodeId)
        val before = DoneLinks.apply(store, "a-plants-7")!!
        val after = store.data.value.records.first()
        assertEquals(listOf("2026-01-02", today), after.history); assertEquals(today, after.date)
        // Otra vez el mismo día: no se toca nada.
        assertNull(DoneLinks.apply(store, "a-plants-7"))
        assertEquals(after, store.data.value.records.first())
        assertIs<DoneLinks.Check.AlreadyToday>(DoneLinks.check(store.data.value, "a-plants-7"))
        // Deshacer: vuelve a como estaba, pero se queda lo que se cambió aparte (la nota).
        store.update { d -> d.copy(records = d.records.map { if (it.id == "a-plants-7") it.copy(note = "Junto a la ventana") else it }) }
        DoneLinks.undo(store, before)
        val back = store.data.value.records.first()
        assertEquals(listOf("2026-01-02"), back.history); assertEquals("2026-01-02", back.date); assertEquals("Junto a la ventana", back.note)
        // Registros que no existen o sin «Hecho hoy»: no se apunta nada.
        assertIs<DoneLinks.Check.Missing>(DoneLinks.check(store.data.value, "no-existe"))
        assertIs<DoneLinks.Check.Missing>(DoneLinks.check(store.data.value, "n1"))
        assertNull(DoneLinks.apply(store, "n1"))
    }

    @Test fun pantallaHechoConConfirmacionYDeshacer() {
        val store = storeConPlanta()
        rule.setContent { AllThisIosApp(store, Screen.Home) }
        rule.waitForIdle()
        rule.runOnIdle { IncomingLinks.handle("allthis://hecho?registro=a-plants-7&nota=Maceta%20del%20sal%C3%B3n") }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("hecho-confirmacion").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("¿Apuntar «Regada hoy» en «Monstera»?").assertExists()
        rule.onNodeWithText("Nota del atajo: Maceta del salón").assertExists()
        assertFalse(today in store.data.value.records.first().history, "nada se apunta sin confirmar")
        rule.onNodeWithTag("hecho-confirmar").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("hecho-apuntado").assertExists()
        assertTrue(today in store.data.value.records.first().history)
        rule.onNodeWithTag("hecho-deshacer").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("hecho-deshecho").assertExists()
        assertEquals(listOf("2026-01-02"), store.data.value.records.first().history)
    }

    @Test fun pantallaHechoYaEstabaYNoValido() {
        val store = storeConPlanta(history = listOf(Format.today().toString()))
        rule.setContent { AllThisIosApp(store, Screen.Home) }
        rule.waitForIdle()
        rule.runOnIdle { IncomingLinks.handle("allthis://hecho?registro=a-plants-7") }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("hecho-ya-estaba").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf(today), store.data.value.records.first().history)
        rule.runOnIdle { IncomingLinks.handle("allthis://hecho?registro=borrado1") }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("hecho-no-valido").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun seccionProtegidaPideFaceIdAntes() {
        storeConPlanta().setNodeLocked("home.plants", true)
        Biometrics.succeed = false
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Home) }
        rule.waitForIdle()
        rule.runOnIdle { IncomingLinks.handle("allthis://hecho?registro=a-plants-7") }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("nodo-bloqueado").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("hecho-confirmacion").assertDoesNotExist()
        rule.onNodeWithText("Monstera", substring = true).assertDoesNotExist()
        assertFalse(today in store.data.value.records.first().history)
    }

    @Test fun fichaConBotonCrearAtajo() {
        val store = storeConPlanta()
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("plant", "a-plants-7")) }
        scrollTo("atajo-hecho")
        rule.onNodeWithTag("crear-atajo-hecho").performClick()
        assertEquals(DoneLinks.liveContainerLink("a-plants-7"), Clipboard.text)
        assertNull(Clipboard.expiresIn, "el enlace no es un secreto")
        rule.onNodeWithTag("copiar-enlace-hecho").performClick()
        assertEquals("allthis://hecho?registro=a-plants-7", Clipboard.text)
        rule.onNodeWithTag("atajo-hecho-copiado").assertExists()
        rule.onNodeWithTag("como-atajo-hecho").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("atajo-nfc").assertExists()
    }

    @Test fun sinHechoHoyNoHayBotonDeAtajo() {
        val store = storeConPlanta()
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("pantry", "n1")) }
        rule.waitForIdle()
        rule.onNodeWithTag("atajo-hecho").assertDoesNotExist()
    }
}
