package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.allthis.ios.data.BonjourService
import com.allthis.ios.data.CyberInventory
import com.allthis.ios.data.HeaderState
import com.allthis.ios.data.Http
import com.allthis.ios.data.HttpReply
import com.allthis.ios.data.IcmpKind
import com.allthis.ios.data.IcmpOutcome
import com.allthis.ios.data.InventoryDiff
import com.allthis.ios.data.LanDevice
import com.allthis.ios.data.LanInventory
import com.allthis.ios.data.LanProbe
import com.allthis.ios.data.Nbns
import com.allthis.ios.data.NetInterface
import com.allthis.ios.data.NetLab
import com.allthis.ios.data.NetLink
import com.allthis.ios.data.NetPath
import com.allthis.ios.data.NetProbe
import com.allthis.ios.data.NvdCve
import com.allthis.ios.data.Ping
import com.allthis.ios.data.SecHeaders
import com.allthis.ios.data.Severity
import com.allthis.ios.data.Store
import com.allthis.ios.data.TcpOutcome
import com.allthis.ios.data.Traceroute
import com.allthis.ios.data.WifiNow
import com.allthis.ios.ui.CyberLabScreen
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** CyberLab · revisión de dos revisores (10-dic): inventario por red, emparejado por IP, NVD, traceroute, «NUEVO», HSTS, ping y permisos. */
class CyberlabRevisionTest {
    @get:Rule val rule = createComposeRule()

    private val wifi = listOf(NetInterface("en0", "192.168.1.23", 24, false), NetInterface("en0", "fe80::1c2:3", 64, true))
    private val day = 86_400_000L

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-cyber-revision").toFile().path)
        Http.handler = null; Http.fullHandler = null; Http.log.clear()
        NetPath.link = NetLink.UNKNOWN
        NetLab.reset()
        NetProbe.fakeInterfaces = null; NetProbe.fakeBrowse = null; NetProbe.tcpLog.clear()
        // Nunca conexiones de verdad desde las pruebas: nadie contesta por TCP salvo que la prueba diga otra cosa.
        NetProbe.fakeTcp = { _, _ -> TcpOutcome(false, null, "Sin respuesta") }
        LanInventory.bonjourMs = 0
        LanInventory.retryDelayMs = 0
        NvdCve.window.clear()
    }

    @After fun despues() {
        Http.fullHandler = null; NetLab.reset()
        NetProbe.fakeInterfaces = null; NetProbe.fakeTcp = null; NetProbe.fakeBrowse = null
        LanInventory.bonjourMs = 10_000
        LanInventory.retryDelayMs = 2_000
    }

    private fun textsOf(tag: String): List<String> = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().map { n ->
        n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""
    }

    private fun tap(tag: String) = rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)

    private fun hasText(t: String) = rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty()

    // ───────────── 1 y 11: analizar otra red no borra la de casa ─────────────

    @Test fun otraRedNoBorraElInventarioNiLosAliasDeCasa() {
        val store = Store()
        val casa = "192.168.1.0/24"; val oficina = "10.0.0.0/24"
        val tele = LanDevice("192.168.1.40", listOf("tele-salon"), alias = "Tele del salón", firstSeen = 1, lastSeen = 1)
        val nas = LanDevice("192.168.1.2", listOf("nas"), alias = "NAS", firstSeen = 1, lastSeen = 1)
        LanInventory.save(store, casa, InventoryDiff(listOf(tele, nas), emptyList(), emptyList()), 1)
        // En la oficina: el inventario de esa red no existe y el de casa NO se pisa.
        assertNull(LanInventory.previous(store.data.value, oficina))
        LanInventory.save(store, oficina, InventoryDiff(listOf(LanDevice("10.0.0.5", listOf("impresora"), firstSeen = 2, lastSeen = 2)), emptyList(), emptyList()), 2)
        val d = store.data.value
        assertEquals(oficina, d.cyberInventory.subnet)
        assertEquals(listOf(casa), d.cyberOtherInventories.map { it.subnet })
        assertEquals(setOf("Tele del salón", "NAS"), d.cyberOtherInventories.single().devices.map { it.alias }.toSet())
        // De vuelta en casa: se compara con el de casa (alias incluidos) y el de la oficina pasa a «otras redes».
        val prev = LanInventory.previous(d, casa)!!.devices
        val diff = LanInventory.diff(prev, listOf(tele.copy(alias = "", firstSeen = 3, lastSeen = 3), nas.copy(alias = "", firstSeen = 3, lastSeen = 3)))
        assertTrue(diff.added.isEmpty())
        assertEquals(setOf("Tele del salón", "NAS"), diff.kept.map { it.alias }.toSet())
        LanInventory.save(store, casa, diff, 3)
        assertEquals(casa, store.data.value.cyberInventory.subnet)
        assertEquals(listOf(oficina), store.data.value.cyberOtherInventories.map { it.subnet })
        LanInventory.forgetOther(store, oficina)
        assertTrue(store.data.value.cyberOtherInventories.isEmpty())
    }

    @Test fun pantallaOtraRedSeConservaYSeEnsena() {
        NetProbe.fakeInterfaces = wifi
        NetProbe.fakeBrowse = emptyList()
        NetLab.fakeEcho = { h, _ -> if (h == "192.168.1.1") IcmpOutcome(IcmpKind.REPLY, h, 2) else IcmpOutcome(IcmpKind.TIMEOUT) }
        val store = Store()
        store.update { it.copy(cyberInventory = CyberInventory("10.0.0.0/24", 5, listOf(LanDevice("10.0.0.9", listOf("nas-oficina"), alias = "NAS oficina", firstSeen = 5, lastSeen = 5)))) }
        rule.setContent { CyberLabScreen(store) {} }
        rule.onNodeWithText("Mi Wi-Fi").performClick()
        tap("inventario-mi-red"); tap("analizar-wifi")
        rule.waitUntil(20_000) { store.data.value.cyberInventory.subnet == "192.168.1.0/24" }
        rule.waitForIdle()
        assertEquals("NAS oficina", store.data.value.cyberOtherInventories.single().devices.single().alias)
        assertTrue(textsOf("otra-red").single().startsWith("10.0.0.0/24 · 1 aparatos"))
    }

    // ───────────── 2: un desconocido con la IP de otro no hereda su nombre ─────────────

    @Test fun porIpSoloSinNombreEnLosDosYConPista() {
        val ana = LanDevice("192.168.1.23", listOf("Pixel-de-Ana"), alias = "Móvil de Ana", firstSeen = 10, lastSeen = 10)
        val extraño = LanDevice("192.168.1.23", firstSeen = 20, lastSeen = 20)
        val d = LanInventory.diff(listOf(ana), listOf(extraño))
        assertEquals(listOf(extraño), d.added, "el desconocido sale como NUEVO, sin el nombre ni el alias de Ana")
        assertEquals(listOf(ana), d.gone)
        assertTrue(d.kept.isEmpty())
        val f = LanInventory.findings(d, firstRun = false, previousAt = 10)
        val nuevo = f.first { it.title.startsWith("Aparato nuevo") }
        assertEquals("Aparato nuevo: sin nombre (192.168.1.x)", nuevo.title)
        assertContains(nuevo.detail, "Tiene la IP que antes usaba «Móvil de Ana»")
        // Al revés: un aparato con nombre nuevo en la IP de uno sin nombre (con alias) tampoco lo hereda.
        val camara = LanDevice("192.168.1.50", alias = "Cámara", firstSeen = 1, lastSeen = 1)
        val otro = LanDevice("192.168.1.50", listOf("portatil-x"), firstSeen = 2, lastSeen = 2)
        assertEquals(listOf(otro), LanInventory.diff(listOf(camara), listOf(otro)).added)
        // Los dos sin nombre: la IP es lo único que hay y se conserva el alias.
        val kept = LanInventory.diff(listOf(camara), listOf(LanDevice("192.168.1.50", firstSeen = 2, lastSeen = 2))).kept.single()
        assertEquals("Cámara", kept.alias); assertEquals(1, kept.firstSeen)
    }

    @Test fun losYaNoVistosNoSeRepitenYSePuedenQuitar() {
        val viejo = LanDevice("192.168.1.60", listOf("tablet-vieja"), firstSeen = 1, lastSeen = 1)
        val ayer = LanDevice("192.168.1.61", listOf("altavoz"), firstSeen = 1, lastSeen = 100 * day)
        val router = LanDevice("192.168.1.1", listOf("router"), firstSeen = 1, lastSeen = 100 * day)
        val d = LanInventory.diff(listOf(viejo, ayer, router), listOf(router.copy(lastSeen = 101 * day)))
        val f = LanInventory.findings(d, firstRun = false, previousAt = 100 * day)
        assertEquals(listOf("Ya no visto: altavoz"), f.filter { it.title.startsWith("Ya no") }.map { it.title }, "la tablet ya faltaba antes: no se repite")
        val store = Store()
        LanInventory.save(store, "192.168.1.0/24", d, 101 * day)
        assertEquals(3, store.data.value.cyberInventory.devices.size, "nunca se quita nada solo")
        assertEquals(listOf("192.168.1.60"), LanInventory.stale(store.data.value.cyberInventory).map { it.ip })
        assertEquals(1, LanInventory.removeStale(store))
        assertEquals(listOf("192.168.1.1", "192.168.1.61"), store.data.value.cyberInventory.devices.map { it.ip })
    }

    // ───────────── 3 y 9: CVE, los más recientes y los explotados ─────────────

    private fun page(total: Int, vararg ids: Pair<String, Boolean>): ByteArray = ("""{"totalResults":$total,"vulnerabilities":[""" +
        ids.joinToString(",") { (id, kev) ->
            """{"cve":{"id":"$id","published":"${id.substring(4, 8)}-01-01T00:00:00.000",${if (kev) "\"cisaExploitAdd\":\"2024-07-10\"," else ""}"descriptions":[{"lang":"en","value":"x"}],
               "metrics":{"cvssMetricV31":[{"cvssData":{"baseScore":${if (kev) 8.1 else 5.0},"baseSeverity":"HIGH"}}]}}}"""
        } + "]}").encodeToByteArray()

    @Test fun cvePideLosMasRecientesYLosExplotados() = runBlocking<Unit> {
        val urls = ArrayList<String>()
        Http.fullHandler = { _, url, _, _ ->
            urls += url
            when {
                "hasKev" in url -> HttpReply(200, page(1, "CVE-2024-6387" to true))
                "startIndex=188" in url -> HttpReply(200, page(208, "CVE-2025-0001" to false, "CVE-2026-0002" to false))
                else -> HttpReply(200, page(208, "CVE-1999-0661" to false, "CVE-2000-0143" to false))
            }
        }
        val o = assertIs<NvdCve.Outcome.Ok>(NvdCve.search("openssh", 9_000_000_000L))
        assertEquals(3, urls.size)
        assertTrue(urls[1].endsWith("&resultsPerPage=20&startIndex=188"), urls[1])
        assertTrue(urls[2].contains("&hasKev&resultsPerPage=50"), urls[2])
        assertEquals(listOf("CVE-2024-6387", "CVE-2026-0002", "CVE-2025-0001"), o.items.map { it.id }, "ni un CVE de 1999: los recientes y el explotado")
        assertTrue(o.newest); assertEquals(1, o.kevTotal)
        assertContains(NvdCve.headline(o), "208 resultados. Se muestran los 20 más recientes y el único que se está explotando")
        // Con pocos resultados basta una petición y se devuelven los otros dos huecos del límite.
        urls.clear(); NvdCve.window.clear()
        Http.fullHandler = { _, url, _, _ -> urls += url; HttpReply(200, page(2, "CVE-2023-48795" to false, "CVE-2023-51385" to false)) }
        val few = assertIs<NvdCve.Outcome.Ok>(NvdCve.search("openssh 9.6", 9_100_000_000L))
        assertEquals(1, urls.size)
        assertEquals("2 resultados. Primero los explotados y después los más graves.", NvdCve.headline(few))
        repeat(4) { assertEquals(0, NvdCve.window.tryAcquire(9_100_000_001L + it)) }
        // Si falla la página más reciente, se dice (no se presentan los antiguos como si fueran los peores).
        NvdCve.window.clear()
        Http.fullHandler = { _, url, _, _ -> if ("startIndex" in url) HttpReply(503, null) else HttpReply(200, page(208, "CVE-1999-0661" to false)) }
        val part = assertIs<NvdCve.Outcome.Ok>(NvdCve.search("openssh", 9_200_000_000L))
        assertContains(NvdCve.headline(part), "los 20 más antiguos")
        assertContains(NvdCve.headline(part), "no llegaron los más recientes")
    }

    // ───────────── 4: el traceroute pone el nombre de cada salto ─────────────

    @Test fun trazaConNombreDeCadaSalto() = runBlocking<Unit> {
        val seen = ArrayList<String>()
        val hops = Traceroute.run(
            probe = { ttl -> when (ttl) { 1 -> IcmpOutcome(IcmpKind.TTL_EXCEEDED, "192.168.1.1", 2); 2 -> IcmpOutcome(IcmpKind.TIMEOUT); 3 -> IcmpOutcome(IcmpKind.TTL_EXCEEDED, "80.58.0.1", 9); else -> IcmpOutcome(IcmpKind.REPLY, "1.1.1.1", 15) } },
            reverse = { ip -> when (ip) { "80.58.0.1" -> "rima-tde.net."; "1.1.1.1" -> "one.one.one.one"; else -> null } },
            onHop = { seen += Traceroute.line(it) },
        )
        assertEquals("3  rima-tde.net (80.58.0.1)  9 ms", Traceroute.line(hops[2]))
        assertEquals("4  one.one.one.one (1.1.1.1)  15 ms  ← destino", Traceroute.line(hops[3]))
        assertEquals("1  192.168.1.1  2 ms", Traceroute.line(hops[0]), "sin nombre, solo la IP")
        assertTrue("3  80.58.0.1  9 ms" in seen && "3  rima-tde.net (80.58.0.1)  9 ms" in seen, "primero la IP y, al llegar, el nombre")
    }

    // ───────────── 5 y 14: «NUEVO» solo si hay con qué comparar; router marcado ─────────────

    @Test fun pantallaNuevoSoloDesdeElSegundoAnalisisYRouter() {
        NetProbe.fakeInterfaces = wifi
        NetProbe.fakeBrowse = emptyList()
        NetLab.fakeGateways = listOf("192.168.1.1", "fe80::1")
        var vivos = setOf("192.168.1.1", "192.168.1.30")
        NetLab.fakeEcho = { h, _ -> if (h in vivos) IcmpOutcome(IcmpKind.REPLY, h, 2) else IcmpOutcome(IcmpKind.TIMEOUT) }
        val store = Store()
        rule.setContent { CyberLabScreen(store) {} }
        rule.onNodeWithText("Mi Wi-Fi").performClick()
        tap("inventario-mi-red"); tap("analizar-wifi")
        rule.waitUntil(20_000) { store.data.value.cyberInventory.devices.size == 2 }
        rule.waitForIdle()
        val first = textsOf("aparato-nombre")
        assertEquals(2, first.size)
        assertTrue(first.none { "NUEVO" in it }, "primer análisis: nada es «nuevo»: $first")
        assertEquals("192.168.1.1  · router", first[0])
        vivos = vivos + "192.168.1.77"
        tap("analizar-wifi")
        rule.waitUntil(20_000) { store.data.value.cyberInventory.devices.size == 3 }
        rule.waitForIdle()
        assertEquals(listOf("192.168.1.77  · NUEVO"), textsOf("aparato-nombre").filter { "NUEVO" in it })
        assertTrue(hasText("Aparato nuevo: sin nombre (192.168.1.x)"))
    }

    // ───────────── 6: HSTS con max-age=0 ─────────────

    @Test fun hstsMaxAgeCeroEsDesactivarlo() {
        val r = SecHeaders.analyze("https://x/", 200, mapOf("strict-transport-security" to "max-age=0"))
        val h = r.checks.first { it.name.startsWith("HSTS") }
        assertEquals(HeaderState.MISSING, h.state); assertEquals(0, h.points)
        assertContains(h.detail, "Desactivado")
        assertEquals(Severity.MEDIUM, SecHeaders.findings(r).first { it.title.contains("HSTS") }.severity)
        assertEquals(HeaderState.MISSING, SecHeaders.analyze("https://x/", 200, mapOf("strict-transport-security" to "includeSubDomains")).checks[0].state, "sin max-age no vale")
        assertEquals(HeaderState.WEAK, SecHeaders.analyze("https://x/", 200, mapOf("strict-transport-security" to "max-age=300")).checks[0].state)
    }

    // ───────────── 7: el ping que no sale no cuenta como enviado ─────────────

    @Test fun pingConErrorNoCuentaComoEnviado() = runBlocking<Unit> {
        val r = Ping.run(4, echo = { IcmpOutcome(IcmpKind.ERROR, error = "No se encontró ese nombre (o no tiene IPv4).") })
        assertEquals(1, r.size)
        assertEquals("No se ha enviado ningún eco: no se encontró ese nombre (o no tiene IPv4).", Ping.summary(r))
        val mixed = listOf(IcmpOutcome(IcmpKind.REPLY, "1.1.1.1", 10), IcmpOutcome(IcmpKind.ERROR, error = "No se pudo enviar: sin red."))
        assertEquals("1 enviados · 1 recibidos · 0 % perdidos · mín. 10 ms · media 10 ms · máx. 10 ms", Ping.summary(mixed))
    }

    // ───────────── 10: ADB por Bonjour dentro de LiveContainer ─────────────

    @Test fun dentroDeLiveContainerNoSeBuscaAdbYSeDice() {
        // NSBonjourServices de LiveContainer (main, comprobado el 10-dic): sin los tipos de ADB.
        val lc = listOf("_airplay._tcp", "_raop._tcp", "_companion-link._tcp", "_homekit._tcp", "_googlecast._tcp", "_spotify-connect._tcp", "_daap._tcp",
            "_printer._tcp", "_ipp._tcp", "_ipps._tcp", "_pdl-datastream._tcp", "_scanner._tcp", "_http._tcp", "_https._tcp", "_smb._tcp", "_afpovertcp._tcp",
            "_sftp-ssh._tcp", "_ssh._tcp", "_rfb._tcp", "_hap._tcp")
        val (use, skip) = LanInventory.browseTypes(lc)
        assertEquals(listOf("_adb._tcp", "_adb-tls-connect._tcp"), skip)
        assertFalse(use.any { it.startsWith("_adb") })
        assertEquals(LanInventory.bonjourTypes to emptyList(), LanInventory.browseTypes(null), "si no se sabe, se buscan todos")
        assertEquals("Sin búsqueda de ADB por Bonjour", LanInventory.bonjourFindings(skip, null).single().title)
        // En pantalla.
        NetProbe.fakeInterfaces = wifi
        NetLab.fakeBonjour = lc
        NetProbe.fakeBrowse = listOf(BonjourService("Tele", "_adb-tls-connect._tcp.", null, null, "192.168.1.42"))
        val store = Store()
        rule.setContent { CyberLabScreen(store) {} }
        rule.onNodeWithText("Mi Wi-Fi").performClick()
        tap("inventario-mi-red"); tap("analizar-wifi")
        rule.waitUntil(20_000) { store.data.value.cyberInventory.at > 0 }
        rule.waitForIdle()
        assertTrue(hasText("Sin búsqueda de ADB por Bonjour"))
        assertFalse(hasText("Depuración ADB anunciada en"))
    }

    // ───────────── 12: datos de la Wi-Fi actual con la puerta de enlace ─────────────

    @Test fun wifiActualConRouter() {
        val w = WifiNow.details(wifi + NetInterface("pdp_ip0", "10.20.30.40", 32, false), listOf("192.168.1.1"))!!
        assertEquals("192.168.1.1", w.router); assertEquals("255.255.255.0", w.mask); assertEquals("192.168.1.0/24", w.network)
        assertEquals(listOf("fe80::1c2:3"), w.linkLocalV6)
        assertEquals("IP del iPhone en la Wi-Fi: 192.168.1.23/24", WifiNow.lines(w)[0])
        assertNull(WifiNow.details(listOf(NetInterface("pdp_ip0", "10.0.0.2", 24, false)), emptyList()))
        assertTrue(WifiNow.lines(WifiNow.details(wifi, emptyList())!!).contains("Router (puerta de enlace): iOS no la ha dado"))
        NetProbe.fakeInterfaces = wifi
        NetLab.fakeGateways = listOf("192.168.1.1")
        rule.setContent { CyberLabScreen {} }
        rule.onNodeWithText("Mi Wi-Fi").performClick()
        tap("wifi-datos")
        rule.waitUntil(5_000) { textsOf("wifi-linea").isNotEmpty() }
        assertTrue("Router (puerta de enlace): 192.168.1.1" in textsOf("wifi-linea"))
    }

    // ───────────── 15: permiso de Red local ─────────────

    @Test fun barridoReintentaLoBloqueadoYDetectaElPermiso() = runBlocking<Unit> {
        val plan = LanInventory.plan(wifi).first!!
        val tries = HashMap<String, Int>()
        // Mientras sale el aviso de Red local, las 16 primeras IP (el router incluido) dan «no hay ruta»; al reintentar, ya no.
        val r = LanInventory.sweepFull(plan, { ip ->
            val n = (tries[ip] ?: 0) + 1; tries[ip] = n
            val last = ip.substringAfterLast('.').toInt()
            LanInventory.probe(ip, { h ->
                if (last <= 17 && n == 1) IcmpOutcome(IcmpKind.ERROR, error = "No se pudo enviar: no hay ruta", localDenied = true)
                else if (h == "192.168.1.1") IcmpOutcome(IcmpKind.REPLY, h, 2) else IcmpOutcome(IcmpKind.TIMEOUT)
            }) { _, _ -> TcpOutcome(false, null, "Sin respuesta") }
        }, gateway = "192.168.1.1")
        assertEquals(listOf("192.168.1.1"), r.alive.map { it.ip }, "el router no se pierde")
        assertEquals(0, r.blocked); assertFalse(r.permissionLikely)
        assertEquals(2, tries["192.168.1.1"]); assertEquals(1, tries["192.168.1.100"])
        // Permiso denegado: todo bloqueado.
        val denied = LanInventory.sweepFull(plan, { ip -> LanProbe(ip, false, blocked = true) }, gateway = "192.168.1.1")
        assertTrue(denied.permissionLikely)
        // Solo unas pocas, sin el router: se guarda, con un aviso.
        val few = LanInventory.sweepFull(plan, { ip -> LanProbe(ip, ip == "192.168.1.1", blocked = ip == "192.168.1.200") }, gateway = "192.168.1.1")
        assertFalse(few.permissionLikely)
        assertEquals("1 direcciones sin comprobar", LanInventory.blockedFinding(few)!!.title)
    }

    @Test fun pantallaPermisoDenegadoNoGuardaNada() {
        NetProbe.fakeInterfaces = wifi
        NetProbe.fakeBrowse = emptyList()
        NetLab.fakeGateways = listOf("192.168.1.1")
        NetLab.fakeEcho = { _, _ -> IcmpOutcome(IcmpKind.ERROR, error = "No se pudo enviar: no hay ruta", localDenied = true) }
        NetProbe.fakeTcp = { _, _ -> TcpOutcome(false, null, "Sin respuesta") }
        val store = Store()
        rule.setContent { CyberLabScreen(store) {} }
        rule.onNodeWithText("Mi Wi-Fi").performClick()
        tap("inventario-mi-red"); tap("analizar-wifi")
        rule.waitUntil(20_000) { textsOf("inventario-mensaje").firstOrNull()?.startsWith("iOS ha bloqueado") == true }
        assertEquals(CyberInventory(), store.data.value.cyberInventory, "no se guarda un inventario vacío por culpa del permiso")
    }

    // ───────────── 13: nombres NetBIOS (como Network Analyzer) ─────────────

    private fun nbnsReply(txid: Int): ByteArray {
        val name = ByteArray(34).also { it[0] = 0x20; for (i in 1..32) it[i] = 'A'.code.toByte(); it[1] = 'C'.code.toByte(); it[2] = 'K'.code.toByte() }
        fun entry(n: String, suffix: Int, group: Boolean) = n.padEnd(15).encodeToByteArray() + byteArrayOf(suffix.toByte(), if (group) 0x84.toByte() else 0x04, 0)
        val entries = entry("WORKGROUP", 0, true) + entry("NAS-SALON", 0, false) + entry("NAS-SALON", 0x20, false)
        val stats = byteArrayOf(0x00, 0x11, 0x32, 0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte()) + ByteArray(40)
        val rd = byteArrayOf(3) + entries + stats
        return byteArrayOf((txid ushr 8).toByte(), txid.toByte(), 0x84.toByte(), 0, 0, 0, 0, 1, 0, 0, 0, 0) + name +
            byteArrayOf(0, 0x21, 0, 1, 0, 0, 0, 0, (rd.size ushr 8).toByte(), rd.size.toByte()) + rd
    }

    @Test fun netbiosNombreYFabricante() = runBlocking<Unit> {
        val q = Nbns.nodeStatusRequest(0x1234)
        assertEquals(50, q.size)
        assertEquals("CK" + "A".repeat(30), q.copyOfRange(13, 45).decodeToString(), "«*» codificado (RFC 1001, 14.1)")
        assertEquals(listOf(0, 0, 0x21, 0, 1), q.copyOfRange(45, 50).map { it.toInt() and 255 }, "fin del nombre, tipo NBSTAT y clase IN")
        assertEquals(1, q[5].toInt(), "una pregunta")
        val nb = Nbns.parse(nbnsReply(0x1234), 0x1234)!!
        assertEquals("NAS-SALON", nb.name, "el nombre del equipo, no el del grupo")
        assertEquals("001132AABBCC", nb.mac!!.joinToString("") { "%02X".format(it) })
        assertNull(Nbns.parse(nbnsReply(0x1234), 0x9999), "la respuesta de otra consulta no vale")
        assertNull(Nbns.parse(ByteArray(20), 0))
        // Solo a IP privadas y con el resultado unido al inventario.
        val asked = ArrayList<String>()
        val names = LanInventory.netbiosNames(listOf("192.168.1.2", "8.8.8.8")) { ip, req -> asked += ip; nbnsReply(((req[0].toInt() and 255) shl 8) or (req[1].toInt() and 255)) }
        assertEquals(listOf("192.168.1.2"), asked)
        val plan = LanInventory.plan(wifi).first!!
        val dev = LanInventory.merge(plan, listOf(LanProbe("192.168.1.2", true)), emptyList(), emptyMap(), 5, names).single()
        assertEquals("NAS-SALON", dev.displayName); assertEquals("Synology", dev.vendor); assertEquals(listOf("Windows / NetBIOS"), dev.services)
        assertNotNull(names["192.168.1.2"])
    }
}
