package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AddrClass
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.BonjourService
import com.allthis.ios.data.CyberInventory
import com.allthis.ios.data.Decoders
import com.allthis.ios.data.DnsName
import com.allthis.ios.data.DnsRecord
import com.allthis.ios.data.Doh
import com.allthis.ios.data.HashId
import com.allthis.ios.data.HeaderState
import com.allthis.ios.data.Http
import com.allthis.ios.data.HttpReply
import com.allthis.ios.data.Icmp
import com.allthis.ios.data.IcmpKind
import com.allthis.ios.data.IcmpOutcome
import com.allthis.ios.data.IpLiteral
import com.allthis.ios.data.IpVersions
import com.allthis.ios.data.Jwt
import com.allthis.ios.data.LanDevice
import com.allthis.ios.data.LanInventory
import com.allthis.ios.data.LanProbe
import com.allthis.ios.data.MailAuth
import com.allthis.ios.data.NetInterface
import com.allthis.ios.data.NetLab
import com.allthis.ios.data.NetLink
import com.allthis.ios.data.NetPath
import com.allthis.ios.data.NetProbe
import com.allthis.ios.data.NvdCve
import com.allthis.ios.data.Oui
import com.allthis.ios.data.Ping
import com.allthis.ios.data.RateWindow
import com.allthis.ios.data.Rdap
import com.allthis.ios.data.SecHeaders
import com.allthis.ios.data.Severity
import com.allthis.ios.data.Store
import com.allthis.ios.data.SubnetCalc
import com.allthis.ios.data.SubnetResult
import com.allthis.ios.data.TcpOutcome
import com.allthis.ios.data.Traceroute
import com.allthis.ios.data.WakeOnLan
import com.allthis.ios.data.WolSender
import com.allthis.ios.ui.CyberLabScreen
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.random.Random
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** CyberLab · plan completo (10-dic): Mi Wi-Fi, Consultas y Utilidades. */
class PlanCyberlabTest {
    @get:Rule val rule = createComposeRule()

    private val wifi = listOf(NetInterface("en0", "192.168.1.23", 24, false), NetInterface("en0", "fe80::1", 64, true))

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-plan-cyberlab").toFile().path)
        Http.handler = null; Http.fullHandler = null; Http.log.clear()
        NetPath.link = NetLink.UNKNOWN
        NetLab.reset()
        NetProbe.fakeInterfaces = null; NetProbe.fakeTcp = null; NetProbe.fakeBrowse = null; NetProbe.tcpLog.clear()
        BackupFiles.sharedText = null
        LanInventory.bonjourMs = 0
        NvdCve.window.clear()
    }

    @After fun despues() {
        Http.fullHandler = null; Http.handler = null; NetLab.reset()
        NetProbe.fakeInterfaces = null; NetProbe.fakeTcp = null; NetProbe.fakeBrowse = null
        LanInventory.bonjourMs = 10_000
    }

    private fun textOf(tag: String): String =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""

    private fun textsOf(tag: String): List<String> = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().map { n ->
        n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""
    }

    /** Pulsa por semántica: el panel es un solo elemento de la lista, más alto que la pantalla. */
    private fun tap(tag: String) = rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)

    private fun scrollTo(tag: String) = rule.onNodeWithTag("cyberlab-lista").performScrollToNode(hasTestTag(tag))

    // ───────────── Calculadora de subredes ─────────────

    @Test fun subredesIpv4() {
        val r = assertIs<SubnetResult.V4>(SubnetCalc.calc("192.168.1.10/24"))
        assertEquals("192.168.1.0", r.network); assertEquals("192.168.1.255", r.broadcast)
        assertEquals("255.255.255.0", r.mask); assertEquals("0.0.0.255", r.wildcard)
        assertEquals("192.168.1.1", r.firstHost); assertEquals("192.168.1.254", r.lastHost); assertEquals(254, r.hosts)
        assertEquals(AddrClass.PRIVATE, r.cls)
        val m = assertIs<SubnetResult.V4>(SubnetCalc.calc("10.0.0.5 255.255.255.252"))
        assertEquals(30, m.prefix); assertEquals("10.0.0.4", m.network); assertEquals(2, m.hosts); assertEquals("10.0.0.7", m.broadcast)
        val p31 = assertIs<SubnetResult.V4>(SubnetCalc.calc("10.0.0.0/31"))
        assertNull(p31.broadcast); assertEquals(2, p31.hosts)
        assertEquals(1, assertIs<SubnetResult.V4>(SubnetCalc.calc("8.8.8.8")).hosts)
        assertEquals(1L shl 32, assertIs<SubnetResult.V4>(SubnetCalc.calc("1.2.3.4/0")).hosts + 2)
        assertIs<SubnetResult.Invalid>(SubnetCalc.calc("192.168.1.1 255.0.255.0"))
        assertIs<SubnetResult.Invalid>(SubnetCalc.calc("192.168.1.1/33"))
        assertIs<SubnetResult.Invalid>(SubnetCalc.calc("hola"))
        assertEquals(24, SubnetCalc.prefixOfMask("255.255.255.0")); assertNull(SubnetCalc.prefixOfMask("255.255.0.255"))
    }

    @Test fun subredesIpv6YFormaCorta() {
        val r = assertIs<SubnetResult.V6>(SubnetCalc.calc("2001:db8::1/64"))
        assertEquals("2001:db8::/64", r.network); assertEquals("2001:db8::ffff:ffff:ffff:ffff", r.last)
        assertEquals("2^64 direcciones", r.size); assertEquals(AddrClass.PUBLIC, r.cls)
        assertEquals("256 direcciones", assertIs<SubnetResult.V6>(SubnetCalc.calc("fd00::1/120")).size)
        assertEquals(AddrClass.ULA_V6, assertIs<SubnetResult.V6>(SubnetCalc.calc("fd00::1/120")).cls)
        assertEquals("2001:db8::ff00:42:8329", SubnetCalc.formatV6(IpLiteral.parseV6("2001:0db8:0000:0000:0000:ff00:0042:8329")!!))
        assertEquals("fe80:0:0:1::1", SubnetCalc.formatV6(IpLiteral.parseV6("fe80:0:0:1:0:0:0:1")!!))
        assertEquals("2001:db8:0:1:1:1:1:1", SubnetCalc.formatV6(IpLiteral.parseV6("2001:db8:0:1:1:1:1:1")!!), "un solo cero no se abrevia")
        assertEquals("::", SubnetCalc.formatV6(ByteArray(16)))
        assertEquals("::1", SubnetCalc.formatV6(IpLiteral.parseV6("::1")!!))
        // Contra Java: misma dirección tras ida y vuelta.
        repeat(200) {
            val b = Random(it).nextBytes(16).also { x -> if (it % 3 == 0) for (i in 4..9) x[i] = 0 }
            assertTrue(java.net.InetAddress.getByAddress(b) == java.net.InetAddress.getByName(SubnetCalc.formatV6(b)), SubnetCalc.formatV6(b))
        }
    }

    // ───────────── Decodificadores, JWT e identificador de huellas ─────────────

    @Test fun base64HexYUrlComoJava() {
        repeat(300) { i ->
            val b = Random(i).nextBytes(1 + i % 40)
            assertEquals(java.util.Base64.getEncoder().encodeToString(b), Decoders.base64Encode(b))
            assertEquals(java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(b), Decoders.base64Encode(b, urlSafe = true))
            assertTrue(b.contentEquals(Decoders.base64Decode(java.util.Base64.getMimeEncoder().encodeToString(b))!!))
            assertTrue(b.contentEquals(Decoders.base64Decode(java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(b))!!))
            assertTrue(b.contentEquals(Decoders.hexDecode(Decoders.hexEncode(b, ":"))!!))
        }
        assertNull(Decoders.base64Decode("a"))
        assertNull(Decoders.base64Decode("no*vale"))
        assertNull(Decoders.hexDecode("abc"))
        assertEquals("Hola", Decoders.decode(Decoders.Kind.BASE64, "SG9sYQ").text)
        assertTrue(Decoders.decode(Decoders.Kind.BASE64, "//79").binary, "bytes no imprimibles en hexadecimal")
        assertEquals("a%20b%2F%C3%B1~", Decoders.urlEncode("a b/ñ~"))
        assertEquals("a b/ñ", Decoders.decode(Decoders.Kind.URL, "a%20b%2F%C3%B1").text)
    }

    private fun b64u(s: String) = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(s.toByteArray())

    @Test fun jwtSinVerificarFirma() {
        val now = 1_800_000_000_000L
        val none = b64u("""{"alg":"none","typ":"JWT"}""") + "." + b64u("""{"sub":"ana","exp":1700000000,"iat":1690000000}""") + "."
        val r = Jwt.decode(none, now)
        assertNull(r.error)
        assertEquals("none", r.alg)
        assertEquals("ana", r.claims["Sujeto (sub)"])
        val titles = r.warnings.map { it.title }
        assertContains(titles, "Algoritmo «none»"); assertContains(titles, "Caducado"); assertContains(titles, "Sin firma")
        assertEquals(Severity.HIGH, r.warnings.first { it.title == "Algoritmo «none»" }.severity)
        val ok = b64u("""{"alg":"HS256"}""") + "." + b64u("""{"exp":1900000000}""") + ".firma"
        val r2 = Jwt.decode("Bearer $ok", now)
        assertFalse(r2.warnings.any { it.title == "Caducado" || it.title == "Algoritmo «none»" })
        assertContains(r2.warnings.map { it.title }, "Firma sin comprobar")
        assertNotNull(Jwt.decode("uno.dos", now).error)
        assertNotNull(Jwt.decode("sinpuntos", now).error)
    }

    @Test fun identificadorDeHuellas() {
        assertContains(HashId.identify("5f4dcc3b5aa765d61d8327deb882cf99")[0], "MD5")
        assertContains(HashId.identify("5baa61e4c9b93f3f0682250b6cf8331b7ee68fd8")[0], "SHA-1")
        assertContains(HashId.identify("5e884898da28047151d0e56f8dc6292773603d0d6aabbdd62a11ef721d1542d8")[0], "SHA-256")
        assertContains(HashId.identify("\$2b\$12\$KIXQJ3jZkq3n9WmKcWqZ6e4l8YzC6mOQ0zv2wM8d1QH4h1x9H5nqS")[0], "bcrypt")
        assertContains(HashId.identify("\$argon2id\$v=19\$m=65536,t=3,p=4\$c2FsdA\$aGFzaA")[0], "Argon2")
        assertContains(HashId.identify("\$6\$sal\$abc")[0], "SHA-512 crypt")
        assertTrue(HashId.identify("hola mundo").isEmpty())
    }

    // ───────────── Wake-on-LAN y OUI ─────────────

    @Test fun wakeOnLanYFabricante() {
        val mac = WakeOnLan.parseMac("b8-27-eb-12-34-56")!!
        assertEquals("B8:27:EB:12:34:56", WakeOnLan.formatMac(mac))
        assertTrue(mac.contentEquals(WakeOnLan.parseMac("B827.EB12.3456")!!))
        assertTrue(mac.contentEquals(WakeOnLan.parseMac("B827EB123456")!!))
        assertNull(WakeOnLan.parseMac("B8:27:EB:12:34"))
        val p = WakeOnLan.magicPacket(mac)
        assertEquals(102, p.size)
        assertTrue(p.take(6).all { it == 0xFF.toByte() })
        for (k in 0 until 16) assertTrue(mac.contentEquals(p.copyOfRange(6 + k * 6, 12 + k * 6)))
        assertEquals("192.168.1.255", WakeOnLan.broadcast(wifi))
        assertNull(WakeOnLan.broadcast(listOf(NetInterface("pdp_ip0", "10.20.30.40", 24, false))), "sin Wi-Fi no hay difusión")
        assertNotNull(WakeOnLan.macProblem(WakeOnLan.parseMac("01:00:5E:00:00:01")!!))
        assertNull(WakeOnLan.macProblem(mac))
        assertEquals("Raspberry Pi", Oui.vendor(mac))
        assertContains(Oui.vendor(WakeOnLan.parseMac("DA:11:22:33:44:55")!!), "privada")
        assertContains(Oui.vendor(WakeOnLan.parseMac("00:00:01:00:00:01")!!), "desconocido")
        assertEquals("Sonos", Oui.vendor(Oui.macFromRaopName("5CAAFD0A0B0C@Salón")!!))
        assertNull(Oui.macFromRaopName("Salón"))
        assertTrue(Oui.table.keys.all { it.length == 6 && it == it.uppercase() && Decoders.hexDecode(it) != null })
    }

    @Test fun wakeOnLanEnviaDirectoYDifusion() = runBlocking<Unit> {
        val mac = WakeOnLan.parseMac("00:11:32:AA:BB:CC")!!
        val sent = ArrayList<Triple<String, ByteArray, Boolean>>()
        val out = WolSender.send(mac, "192.168.1.20", wifi) { ip, port, data, bc ->
            assertEquals(9, port); sent += Triple(ip, data, bc)
            if (bc) "no se pudo enviar: iOS no lo permite." else null
        }
        assertEquals(listOf("192.168.1.20", "192.168.1.255"), sent.map { it.first })
        assertTrue(sent.all { it.second.contentEquals(WakeOnLan.magicPacket(mac)) })
        assertEquals("Enviado directo a 192.168.1.20 (puerto 9).", out[0])
        assertContains(out[1], "usa la IP del equipo")
        val pub = WolSender.send(mac, "8.8.8.8", wifi) { _, _, _, _ -> null }
        assertContains(pub[0], "IPv4 privada", message = "a una IP de Internet no se envía")
    }

    // ───────────── DNS-over-HTTPS y correo ─────────────

    private val dohMx = """{"Status":0,"TC":false,"RD":true,"RA":true,"AD":true,"CD":false,"Question":[{"name":"ejemplo.es","type":15}],
        "Answer":[{"name":"ejemplo.es","type":15,"TTL":300,"data":"10 mx1.ejemplo.es."},{"name":"ejemplo.es","type":46,"TTL":300,"data":"firma"}]}"""

    @Test fun dohLeeLaRespuesta() {
        val a = Doh.parse(dohMx.encodeToByteArray())!!
        assertEquals(0, a.status); assertTrue(a.validated)
        assertEquals(1, a.records.size, "las firmas RRSIG no se enseñan")
        assertEquals("Prioridad 10 · mx1.ejemplo.es", Doh.pretty(a.records[0]))
        assertEquals("v=spf1 include:_spf.google.com ~all", Doh.pretty(DnsRecord("x", "TXT", 1, "\"v=spf1 include:_spf.google.com \" \"~all\"")))
        assertEquals("0 issue \"letsencrypt.org\"", Doh.caa("\\# 22 00 05 69 73 73 75 65 6c 65 74 73 65 6e 63 72 79 70 74 2e 6f 72 67"))
        assertEquals("0 issue \"pki.goog\"", Doh.pretty(DnsRecord("x", "CAA", 1, "0 issue \"pki.goog\"")))
        assertContains(Doh.pretty(DnsRecord("x", "SOA", 1, "ns1.ejemplo.es. hostmaster.ejemplo.es. 2026121001 7200 3600 1209600 300")), "serie 2026121001")
        assertEquals(3, Doh.parse("""{"Status":3,"AD":false}""".encodeToByteArray())!!.status)
        assertNull(Doh.parse("<html>".encodeToByteArray()))
        assertEquals("https://cloudflare-dns.com/dns-query?name=xn--and-6ma2c.es&type=MX", Doh.url(Doh.Provider.CLOUDFLARE, DnsName.normalize("https://Ñandú.es/ruta")!!, "MX").also { assertContains(it, java.net.IDN.toASCII("ñandú.es")) })
        assertEquals("_dmarc.ejemplo.es", DnsName.normalize("_dmarc.ejemplo.es"))
        assertNull(DnsName.normalize("192.168.1.1")); assertNull(DnsName.normalize("localhost")); assertNull(DnsName.normalize("a b.es"))
    }

    @Test fun correoSpfYDmarc() {
        val bad = MailAuth.assess("x.es", listOf("v=spf1 +all"), emptyList())
        assertEquals(Severity.HIGH, bad.first { it.title.startsWith("SPF") }.severity)
        assertTrue(bad.any { it.title == "Sin DMARC" })
        val none = MailAuth.assess("x.es", emptyList(), listOf("v=DMARC1; p=none; rua=mailto:a@x.es"))
        assertTrue(none.any { it.title == "Sin SPF" }); assertTrue(none.any { it.title.startsWith("DMARC solo observa") })
        val good = MailAuth.assess("x.es", listOf("google-site-verification=abc", "v=spf1 mx -all"), listOf("v=DMARC1; p=reject"))
        assertTrue(good.all { it.severity == Severity.INFO })
        assertTrue(MailAuth.assess("x.es", listOf("v=spf1 a -all", "v=spf1 mx -all"), emptyList()).any { it.title == "Varios SPF" })
    }

    // ───────────── RDAP ─────────────

    private val rdapDominio = """{"objectClassName":"domain","ldhName":"EJEMPLO.COM","status":["client delete prohibited","client update prohibited"],
        "events":[{"eventAction":"registration","eventDate":"1997-09-15T04:00:00Z"},{"eventAction":"expiration","eventDate":"2026-12-25T04:00:00Z"},
        {"eventAction":"last changed","eventDate":"2019-09-09T15:39:04Z"}],
        "entities":[{"objectClassName":"entity","roles":["registrar"],"vcardArray":["vcard",[["version",{},"text","4.0"],["fn",{},"text","Registrador Ejemplo S.L."]]]}],
        "nameservers":[{"objectClassName":"nameserver","ldhName":"NS1.EJEMPLO.COM"},{"objectClassName":"nameserver","ldhName":"NS2.EJEMPLO.COM"}],
        "secureDNS":{"delegationSigned":false}}"""

    @Test fun rdapConsultaYLectura() {
        assertIs<Rdap.Query.Rejected>(Rdap.query("192.168.1.1"), "las IP privadas no se envían")
        assertIs<Rdap.Query.Rejected>(Rdap.query("100.64.0.1"))
        assertEquals("https://rdap.org/ip/8.8.8.8", assertIs<Rdap.Query.Ok>(Rdap.query("8.8.8.8")).url)
        assertEquals("https://rdap.org/autnum/15169", assertIs<Rdap.Query.Ok>(Rdap.query("as15169")).url)
        assertEquals("https://rdap.org/domain/ejemplo.co.uk", assertIs<Rdap.Query.Ok>(Rdap.query("https://www.ejemplo.co.uk/x")).url)
        val r = Rdap.parse(rdapDominio.encodeToByteArray())!!
        assertEquals("ejemplo.com", r.name); assertEquals("Registrador Ejemplo S.L.", r.registrar)
        assertEquals(listOf("ns1.ejemplo.com", "ns2.ejemplo.com"), r.nameservers)
        val f = Rdap.findings(r, "2026-12-10")
        assertEquals(Severity.MEDIUM, f.first { it.title.startsWith("Caduca en 15 días") }.severity)
        assertTrue(f.any { it.title == "Sin bloqueo de transferencia" }); assertTrue(f.any { it.title == "Sin DNSSEC" })
        assertEquals(Severity.HIGH, Rdap.findings(r, "2027-01-10").first().severity, "caducado")
        val ip = Rdap.parse("""{"objectClassName":"ip network","handle":"NET-8-8-8-0-2","startAddress":"8.8.8.0","endAddress":"8.8.8.255","name":"GOGL",
            "entities":[{"roles":["registrant"],"vcardArray":["vcard",[["fn",{},"text","Google LLC"]]]}]}""".encodeToByteArray())!!
        assertEquals("8.8.8.0 – 8.8.8.255", ip.range); assertEquals("Google LLC", ip.holder)
        assertContains(Rdap.failure(404), ".es")
    }

    // ───────────── Cabeceras de seguridad ─────────────

    @Test fun cabecerasDeSeguridad() {
        assertEquals("https://ejemplo.com/", SecHeaders.target("ejemplo.com"))
        assertEquals("https://ejemplo.com:8443/panel?x=1", SecHeaders.target("https://ejemplo.com:8443/panel?x=1#a"))
        assertNull(SecHeaders.target("http://ejemplo.com"))
        val best = SecHeaders.analyze("https://x/", 200, mapOf(
            "Strict-Transport-Security" to "max-age=31536000; includeSubDomains", "content-security-policy" to "default-src 'self'; frame-ancestors 'none'",
            "x-content-type-options" to "nosniff", "referrer-policy" to "strict-origin-when-cross-origin", "permissions-policy" to "camera=()", "server" to "nginx"))
        assertEquals(100, best.score); assertEquals("A", best.grade)
        assertTrue(best.checks.none { it.state == HeaderState.INFO }, "«nginx» sin versión no delata nada")
        val worst = SecHeaders.analyze("https://x/", 200, mapOf("server" to "Apache/2.4.29 (Ubuntu)", "x-powered-by" to "PHP/7.2.1"))
        assertEquals(0, worst.score); assertEquals("F", worst.grade)
        assertEquals(2, worst.checks.count { it.state == HeaderState.INFO })
        val mid = SecHeaders.analyze("https://x/", 200, mapOf("strict-transport-security" to "max-age=300", "content-security-policy" to "script-src 'self' 'unsafe-inline'", "x-frame-options" to "DENY"))
        assertEquals(HeaderState.WEAK, mid.checks[0].state); assertEquals(HeaderState.WEAK, mid.checks[1].state); assertEquals(HeaderState.OK, mid.checks[2].state)
        assertEquals(Severity.MEDIUM, SecHeaders.findings(worst).first { it.title.contains("HSTS") }.severity)
    }

    // ───────────── CVE ─────────────

    private val nvd = """{"resultsPerPage":3,"startIndex":0,"totalResults":42,"vulnerabilities":[
        {"cve":{"id":"CVE-2023-0001","published":"2023-01-02T10:00:00.000","descriptions":[{"lang":"en","value":"Low bug."}],
          "metrics":{"cvssMetricV2":[{"cvssData":{"baseScore":4.3},"baseSeverity":"MEDIUM"}]}}},
        {"cve":{"id":"CVE-2024-6387","published":"2024-07-01T13:15:00.000","cisaExploitAdd":"2024-07-10","descriptions":[{"lang":"en","value":"regreSSHion."},{"lang":"es","value":"Fallo de carrera en sshd."}],
          "metrics":{"cvssMetricV31":[{"cvssData":{"baseScore":8.1,"baseSeverity":"HIGH"}}]}}},
        {"cve":{"id":"CVE-2025-9999","published":"2025-01-01T00:00:00.000","descriptions":[{"lang":"en","value":"Critical."}],
          "metrics":{"cvssMetricV40":[{"cvssData":{"baseScore":9.3,"baseSeverity":"CRITICAL"}}],"cvssMetricV31":[{"cvssData":{"baseScore":7.0,"baseSeverity":"HIGH"}}]}}}]}"""

    @Test fun cveDelNvdYLimite() {
        val (total, items) = NvdCve.parse(nvd.encodeToByteArray())!!
        assertEquals(42, total)
        assertEquals(listOf("CVE-2024-6387", "CVE-2025-9999", "CVE-2023-0001"), items.map { it.id }, "primero los explotados (KEV) y luego por gravedad")
        assertEquals("Fallo de carrera en sshd.", items[0].summary, "se prefiere el texto en español")
        assertEquals(9.3, items[1].score); assertEquals("Crítica", items[1].severity)
        assertEquals("Media", items[2].severity)
        assertEquals("openssh 9.6", NvdCve.keywords(" openssh ", "9.6"))
        assertNull(NvdCve.keywords("a;b", "")); assertNull(NvdCve.keywords("x", ""))
        assertEquals("https://services.nvd.nist.gov/rest/json/cves/2.0?keywordSearch=openssh%209.6&resultsPerPage=20", NvdCve.url("openssh 9.6"))
        val w = RateWindow()
        repeat(5) { assertEquals(0, w.tryAcquire(1_000L + it)) }
        assertEquals(29_000, w.tryAcquire(2_000))
        assertEquals(0, w.tryAcquire(31_000))
    }

    @Test fun cveRespetaElLimiteSinRed() = runBlocking<Unit> {
        var calls = 0
        Http.fullHandler = { _, _, _, _ -> calls++; HttpReply(200, nvd.encodeToByteArray()) }
        val base = 5_000_000_000L
        // 42 resultados (más de una página): primera página, la más reciente y los explotados = 3 de las 5 consultas.
        assertIs<NvdCve.Outcome.Ok>(NvdCve.search("openssh", base))
        assertEquals(3, calls)
        assertIs<NvdCve.Outcome.Wait>(NvdCve.search("openssh", base + 10))
        assertEquals(3, calls, "la segunda búsqueda no cabe en el límite y no llega a enviarse")
        Http.fullHandler = { _, _, _, _ -> HttpReply(403, null) }
        assertContains(assertIs<NvdCve.Outcome.Failed>(NvdCve.search("openssh", base + 60_000)).message, "5 cada 30 s")
        NetPath.link = NetLink.OFFLINE
        assertIs<NvdCve.Outcome.Failed>(NvdCve.search("openssh", base + 200_000))
    }

    // ───────────── ICMP, ping y traceroute ─────────────

    @Test fun paquetesIcmp() {
        val req = Icmp.echoRequest(0x1234, 7)
        assertEquals(40, req.size); assertEquals(8, req[0].toInt())
        assertEquals(0, Icmp.checksum(req), "la suma del paquete con su suma da 0")
        // Respuesta con la cabecera IPv4 delante (Darwin la incluye).
        val ip = ByteArray(20).also { it[0] = 0x45 }
        val reply = req.copyOf().also { it[0] = 0 }
        assertEquals(Icmp.Parsed.Echo(0x1234, 7), Icmp.parse(ip + reply))
        assertEquals(Icmp.Parsed.Echo(0x1234, 7), Icmp.parse(reply), "y sin ella")
        // «Tiempo excedido» con la cabecera IP y los 8 primeros bytes del eco original dentro.
        val exceeded = ip + byteArrayOf(11, 0, 0, 0, 0, 0, 0, 0) + ip + req.copyOf(8)
        assertEquals(Icmp.Parsed.Exceeded(0x1234, 7), Icmp.parse(exceeded))
        assertEquals(IcmpKind.TTL_EXCEEDED, Icmp.kindFor(Icmp.parse(exceeded), 0x1234, 7))
        assertNull(Icmp.kindFor(Icmp.parse(exceeded), 0x1235, 7), "el eco de otro programa no cuenta")
        val unreach = ip + byteArrayOf(3, 3, 0, 0, 0, 0, 0, 0) + ip + req.copyOf(8)
        assertEquals(IcmpKind.UNREACHABLE, Icmp.kindFor(Icmp.parse(unreach), 0x1234, 7))
        assertNull(Icmp.parse(ByteArray(4)))
    }

    @Test fun pingYTraceroute() = runBlocking<Unit> {
        val r = Ping.run(3, echo = { seq -> if (seq == 2) IcmpOutcome(IcmpKind.TIMEOUT) else IcmpOutcome(IcmpKind.REPLY, "1.1.1.1", 10L * seq) })
        assertEquals("3 enviados · 2 recibidos · 33 % perdidos · mín. 10 ms · media 20 ms · máx. 30 ms", Ping.summary(r))
        assertEquals("Por ahora el ping y el traceroute son solo IPv4.", Ping.target("2001:db8::1").second)
        assertEquals("ejemplo.com", Ping.target("https://ejemplo.com/x").first)
        val hops = Traceroute.run(probe = { ttl ->
            when (ttl) { 1 -> IcmpOutcome(IcmpKind.TTL_EXCEEDED, "192.168.1.1", 2); 2 -> IcmpOutcome(IcmpKind.TIMEOUT); 3 -> IcmpOutcome(IcmpKind.TTL_EXCEEDED, "80.58.0.1", 9); else -> IcmpOutcome(IcmpKind.REPLY, "1.1.1.1", 15) }
        })
        assertEquals(4, hops.size); assertTrue(Traceroute.reached(hops))
        assertEquals("2  *  (no contesta)", Traceroute.line(hops[1]))
        assertEquals("4  1.1.1.1  15 ms  ← destino", Traceroute.line(hops[3]))
        val silent = Traceroute.run(probe = { ttl -> if (ttl == 1) IcmpOutcome(IcmpKind.TTL_EXCEEDED, "192.168.1.1", 1) else IcmpOutcome(IcmpKind.TIMEOUT) })
        assertEquals(1 + Traceroute.SILENT_STOP, silent.size, "se para tras 6 saltos mudos")
        assertFalse(Traceroute.reached(silent))
    }

    // ───────────── Inventario de la Wi-Fi ─────────────

    @Test fun planDelBarridoSoloRedPrivadaPropia() {
        val (p, err) = LanInventory.plan(wifi)
        assertNull(err)
        p!!
        assertEquals("192.168.1.0/24", p.subnet); assertEquals(253, p.hosts.size)
        assertFalse("192.168.1.23" in p.hosts || "192.168.1.0" in p.hosts || "192.168.1.255" in p.hosts)
        val big = LanInventory.plan(listOf(NetInterface("en0", "10.1.2.3", 16, false))).first!!
        assertEquals("10.1.2.0/24", big.subnet); assertTrue(big.narrowed); assertEquals(253, big.hosts.size)
        assertNotNull(LanInventory.plan(listOf(NetInterface("en0", "100.70.1.2", 24, false))).second, "CGNAT no")
        assertNotNull(LanInventory.plan(listOf(NetInterface("en0", "81.40.1.2", 24, false))).second, "IP pública no")
        assertNotNull(LanInventory.plan(listOf(NetInterface("pdp_ip0", "10.0.0.2", 24, false))).second, "sin Wi-Fi no")
        val small = LanInventory.plan(listOf(NetInterface("en0", "192.168.5.10", 28, false))).first!!
        assertEquals(13, small.hosts.size)
    }

    @Test fun toqueSuaveYBarrido() = runBlocking<Unit> {
        val plan = LanInventory.plan(wifi).first!!
        val tcp = ArrayList<Pair<String, Int>>()
        val probe: suspend (String) -> LanProbe = { ip ->
            LanInventory.probe(ip, { h -> if (h == "192.168.1.1") IcmpOutcome(IcmpKind.REPLY, h, 3) else IcmpOutcome(IcmpKind.TIMEOUT) }) { h, port ->
                tcp += h to port
                when { h == "192.168.1.50" && port == 443 -> TcpOutcome(false, null, "Rechazada"); h == "192.168.1.60" && port == 62078 -> TcpOutcome(true, 4, null); else -> TcpOutcome(false, null, "Sin respuesta") }
            }
        }
        var last = 0 to 0
        val alive = LanInventory.sweep(plan, probe) { d, t -> last = d to t }
        assertEquals(listOf("192.168.1.1", "192.168.1.50", "192.168.1.60"), alive.map { it.ip })
        assertEquals("TCP 443 rechazado", alive[1].via)
        assertEquals(253 to 253, last)
        assertTrue(tcp.all { it.first.startsWith("192.168.1.") && it.second in LanInventory.touchPorts }, "solo la red propia y los 3 puertos")
        assertFalse(tcp.any { it.first == "192.168.1.1" }, "si contesta al ping no se toca por TCP")
        // Un plan manipulado con IP de fuera no se barre.
        val evil = plan.copy(hosts = plan.hosts + "8.8.8.8" + "192.168.2.1")
        val touched = ArrayList<String>()
        LanInventory.sweep(evil, { ip -> touched += ip; LanProbe(ip, false) })
        assertFalse("8.8.8.8" in touched || "192.168.2.1" in touched)
    }

    @Test fun inventarioUneDiferenciaYGuarda() {
        val plan = LanInventory.plan(wifi).first!!
        val bonjour = listOf(
            BonjourService("5CAAFD0A0B0C@Salón", "_raop._tcp.", "salon.local.", 7000, "192.168.1.40"),
            BonjourService("Impresora HP", "_ipp._tcp.", null, null, "192.168.1.41"),
            BonjourService("Tele", "_adb-tls-connect._tcp.", null, null, "192.168.1.42"),
            BonjourService("De otra red", "_http._tcp.", null, null, "10.0.0.5"),
        )
        val cur = LanInventory.merge(plan, listOf(LanProbe("192.168.1.1", true), LanProbe("192.168.1.40", true)), bonjour, mapOf("192.168.1.1" to "router.home."), 100)
        assertEquals(listOf("192.168.1.1", "192.168.1.40", "192.168.1.41", "192.168.1.42"), cur.map { it.ip })
        assertEquals("router.home", cur[0].displayName)
        assertEquals("Salón", cur[1].displayName); assertEquals("Sonos", cur[1].vendor); assertEquals(listOf("Altavoces AirPlay"), cur[1].services)
        assertEquals(listOf("Depuración ADB"), cur[3].services)
        val first = LanInventory.diff(emptyList(), cur)
        assertEquals(4, first.added.size)
        assertFalse(LanInventory.findings(first, true).any { it.title.startsWith("Aparato nuevo") }, "la primera vez no hay «nuevos»")
        assertTrue(LanInventory.findings(first, true).any { it.title.startsWith("Depuración ADB") })
        // Segunda pasada: el altavoz cambió de IP (se reconoce por el nombre), la impresora no está y aparece un móvil.
        val prev = cur.map { if (it.ip == "192.168.1.40") it.copy(alias = "Altavoz") else it }
        val now = listOf(cur[0].copy(firstSeen = 200, lastSeen = 200), cur[1].copy(ip = "192.168.1.45", firstSeen = 200), LanDevice("192.168.1.77", firstSeen = 200, lastSeen = 200))
        val d = LanInventory.diff(prev, now)
        assertEquals(listOf("192.168.1.77"), d.added.map { it.ip })
        assertEquals(setOf("Impresora HP", "Tele"), d.gone.map { it.displayName }.toSet())
        val spk = d.kept.first { it.ip == "192.168.1.45" }
        assertEquals("Altavoz", spk.alias); assertEquals(100, spk.firstSeen)
        val f = LanInventory.findings(d, false)
        assertTrue(f.any { it.title == "Aparato nuevo: sin nombre (192.168.1.x)" }); assertTrue(f.any { it.title == "Ya no visto: Impresora HP" })
        val store = Store()
        LanInventory.save(store, plan.subnet, d, 200)
        val inv = store.data.value.cyberInventory
        assertEquals(5, inv.devices.size, "los ya no vistos se conservan (con su alias)")
        LanInventory.setAlias(store, inv.devices.first { it.ip == "192.168.1.77" }, "  Móvil de Ana  ")
        assertEquals("Móvil de Ana", store.data.value.cyberInventory.devices.first { it.ip == "192.168.1.77" }.alias)
        assertEquals("LanDevice(192.168.1.x, names=0)", LanDevice("192.168.1.77").toString(), "nunca la IP completa en registros")
    }

    @Test fun direccionesDeBonjourYDatosAntiguos() {
        val v4 = byteArrayOf(16, 2, 0x1B, 0x58, 192.toByte(), 168.toByte(), 1, 40) + ByteArray(8)
        assertEquals("192.168.1.40", LanInventory.sockaddrIp(v4))
        val v6 = ByteArray(28).also { it[1] = 30; it[8] = 0xfe.toByte(); it[9] = 0x80.toByte(); it[23] = 1 }
        assertEquals("fe80::1", LanInventory.sockaddrIp(v6))
        assertNull(LanInventory.sockaddrIp(ByteArray(3)))
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        assertEquals(CyberInventory(), json.decodeFromString(AppData.serializer(), "{}").cyberInventory, "los datos de antes leen vacío")
        val d = AppData(cyberInventory = CyberInventory("192.168.1.0/24", 5, listOf(LanDevice("192.168.1.2", listOf("nas"), listOf("SSH"), "Synology", "NAS", 1, 5))))
        assertEquals(d.cyberInventory, json.decodeFromString(AppData.serializer(), json.encodeToString(AppData.serializer(), d)).cyberInventory)
        assertEquals(listOf("2a01:1::5"), IpVersions.localGlobalV6(listOf(NetInterface("en0", "fe80::1", 64, true), NetInterface("en0", "fd00::2", 64, true), NetInterface("pdp_ip0", "2a01:1::5", 64, true))))
    }

    // ───────────── Pantallas ─────────────

    @Test fun pantallaUtilidades() {
        rule.setContent { CyberLabScreen {} }
        rule.onNodeWithText("Utilidades").performClick()
        rule.onNodeWithTag("subred-entrada").performTextInput("192.168.1.10/24")
        tap("subred-calcular")
        assertEquals("Red: 192.168.1.0/24", textOf("subred-red"))
        assertEquals("Equipos: 192.168.1.1 – 192.168.1.254 (254)", textOf("subred-equipos"))
        scrollTo("decod-entrada")
        rule.onNodeWithTag("decod-entrada").performTextInput("SG9sYSBtdW5kbw==")
        tap("decod-decodificar")
        assertEquals("Hola mundo", textOf("decod-salida"))
        scrollTo("hashid-entrada")
        rule.onNodeWithTag("hashid-entrada").performTextInput("5f4dcc3b5aa765d61d8327deb882cf99")
        assertTrue(textOf("hashid-resultado").startsWith("Puede ser: MD5"))
    }

    @Test fun pantallaMiWifiPideConfirmarYGuardaElInventario() {
        NetProbe.fakeInterfaces = wifi
        NetLab.fakeEcho = { h, _ -> if (h == "192.168.1.1") IcmpOutcome(IcmpKind.REPLY, h, 2) else IcmpOutcome(IcmpKind.TIMEOUT) }
        NetProbe.fakeTcp = { h, p -> if (h == "192.168.1.30" && p == 80) TcpOutcome(true, 3, null) else TcpOutcome(false, null, "Sin respuesta") }
        NetProbe.fakeBrowse = listOf(BonjourService("5CAAFD0A0B0C@Salón", "_raop._tcp", "salon.local.", 7000, "192.168.1.40"))
        NetLab.fakeReverse = { if (it == "192.168.1.1") "router.home" else null }
        val store = Store()
        rule.setContent { CyberLabScreen(store) {} }
        rule.onNodeWithText("Mi Wi-Fi").performClick()
        tap("analizar-wifi")
        assertEquals("Marca primero que es tu red o tienes permiso.", textOf("inventario-mensaje"))
        assertTrue(NetLab.echoLog.isEmpty() && NetProbe.tcpLog.isEmpty(), "sin confirmar no se envía nada")
        tap("inventario-mi-red")
        tap("analizar-wifi")
        rule.waitUntil(20_000) { store.data.value.cyberInventory.devices.isNotEmpty() }
        rule.waitForIdle()
        assertEquals("3 aparatos vistos en 192.168.1.0/24.", textOf("inventario-mensaje"))
        assertEquals(listOf("192.168.1.1", "192.168.1.30", "192.168.1.40"), store.data.value.cyberInventory.devices.map { it.ip })
        assertEquals("router.home", store.data.value.cyberInventory.devices[0].names.first())
        assertTrue(NetProbe.tcpLog.all { it.first.startsWith("192.168.1.") }, "solo la red propia")
        assertEquals(253, NetLab.echoLog.size)
        // Alias.
        rule.onAllNodesWithTag("aparato").onFirst().performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag("alias-aparato").performTextInput("Router")
        tap("guardar-alias")
        assertEquals("Router", store.data.value.cyberInventory.devices[0].alias)
        scrollTo("compartir-inventario")
        tap("compartir-inventario")
        val shared = BackupFiles.sharedText!!
        assertFalse("192.168.1.30" in shared, "el informe no lleva IP completas")
        assertContains(shared, "Salón")
    }

    @Test fun pantallaPingYWakeOnLan() {
        NetProbe.fakeInterfaces = wifi
        NetLab.fakeEcho = { h, _ -> IcmpOutcome(IcmpKind.REPLY, "192.168.1.1", 5) }
        NetLab.fakeUdp = { _, _, bc -> if (bc) "no se pudo enviar: iOS no lo permite." else null }
        rule.setContent { CyberLabScreen {} }
        rule.onNodeWithText("Mi Wi-Fi").performClick()
        scrollTo("ping-host")
        rule.onNodeWithTag("ping-host").performTextInput("192.168.1.1")
        tap("ping-iniciar")
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("ping-resumen").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("4 enviados · 4 recibidos · 0 % perdidos · mín. 5 ms · media 5 ms · máx. 5 ms", textOf("ping-resumen"))
        assertEquals(4, textsOf("ping-linea").size)
        scrollTo("wol-mac")
        rule.onNodeWithTag("wol-mac").performTextInput("00:11:32:AA:BB:CC")
        assertEquals("Fabricante: Synology", textOf("wol-fabricante"))
        tap("wol-enviar")
        assertEquals(listOf("Marca primero que el equipo es tuyo o tienes permiso."), textsOf("wol-resultado"))
        assertTrue(NetLab.udpLog.isEmpty())
        rule.onNodeWithTag("wol-ip").performTextInput("192.168.1.20")
        tap("wol-mio")
        tap("wol-enviar")
        rule.waitUntil(5_000) { textsOf("wol-resultado").size == 2 }
        assertEquals("Enviado directo a 192.168.1.20 (puerto 9).", textsOf("wol-resultado")[0])
        assertEquals(listOf("192.168.1.20", "192.168.1.255"), NetLab.udpLog.map { it.first })
    }

    @Test fun pantallaConsultas() {
        val headersOk = mapOf("strict-transport-security" to "max-age=63072000", "x-content-type-options" to "nosniff")
        Http.fullHandler = { method, url, headers, _ ->
            when {
                url.startsWith("https://cloudflare-dns.com/") -> { assertEquals("application/dns-json", headers["accept"]); HttpReply(200, dohMx.encodeToByteArray()) }
                url.startsWith("https://rdap.org/domain/") -> HttpReply(200, rdapDominio.encodeToByteArray())
                url == "https://ejemplo.com/" -> { assertEquals("HEAD", method); HttpReply(200, null, headersOk) }
                url.startsWith("https://services.nvd.nist.gov/") && "hasKev" in url ->
                    HttpReply(200, nvd.replace("\"totalResults\":42", "\"totalResults\":1").encodeToByteArray())
                url.startsWith("https://services.nvd.nist.gov/") -> HttpReply(200, nvd.encodeToByteArray())
                url == "https://api.ipify.org" -> HttpReply(200, "81.40.1.2".encodeToByteArray())
                url == "https://api6.ipify.org" -> HttpReply(0, null)
                else -> HttpReply(404, null)
            }
        }
        NetProbe.fakeInterfaces = wifi
        rule.setContent { CyberLabScreen {} }
        rule.onNodeWithText("Consultas").performClick()
        rule.onNodeWithTag("doh-nombre").performTextInput("ejemplo.es")
        rule.onNodeWithText("MX").performClick()
        tap("doh-consultar")
        rule.waitForIdle()
        assertEquals(listOf("MX · Prioridad 10 · mx1.ejemplo.es  (TTL 300 s)"), textsOf("doh-registro"))
        assertEquals("1 registros. Respuesta validada con DNSSEC.", textOf("doh-estado"))
        assertEquals("https://cloudflare-dns.com/dns-query?name=ejemplo.es&type=MX", Http.log.last().second)

        scrollTo("rdap-consulta")
        rule.onNodeWithTag("rdap-consulta").performTextInput("192.168.1.1")
        tap("rdap-consultar")
        assertContains(textOf("rdap-mensaje"), "no tiene registro público")
        assertFalse(Http.log.any { it.second.contains("192.168") }, "la IP privada no sale del iPhone")

        scrollTo("cabeceras-url")
        rule.onNodeWithTag("cabeceras-url").performTextInput("ejemplo.com")
        tap("cabeceras-comprobar")
        rule.waitForIdle()
        scrollTo("cabeceras-nota")
        assertEquals("Nota D · 40 de 100 (código 200)", textOf("cabeceras-nota"))

        scrollTo("cve-producto")
        rule.onNodeWithTag("cve-producto").performTextInput("openssh")
        tap("cve-buscar")
        rule.waitForIdle()
        scrollTo("cve-total")
        assertEquals("42 resultados. Se muestran los 20 más recientes y el único que se está explotando; primero los explotados y después los más graves. " +
            "Para ver el resto, afina la búsqueda (modelo o versión).", textOf("cve-total"))

        scrollTo("ipv6-comprobar")
        tap("ipv6-comprobar")
        rule.waitForIdle()
        scrollTo("ipv6-resumen")
        assertEquals("IPv4 pública: 81.40.1.2", textOf("ipv4-publica"))
        assertEquals("Solo IPv4: tu operador o tu router no te dan IPv6 en esta conexión.", textOf("ipv6-resumen"))
        scrollTo("nota-no-posible")
    }

    @Test fun pantallaRdapDeUnDominio() {
        Http.fullHandler = { _, url, _, _ -> if (url == "https://rdap.org/domain/ejemplo.com") HttpReply(200, rdapDominio.encodeToByteArray()) else HttpReply(404, null) }
        rule.setContent { CyberLabScreen {} }
        rule.onNodeWithText("Consultas").performClick()
        scrollTo("rdap-consulta")
        rule.onNodeWithTag("rdap-consulta").performTextInput("www.ejemplo.com")
        tap("rdap-consultar")
        rule.waitForIdle()
        scrollTo("rdap-registrador")
        assertEquals("Registrador: Registrador Ejemplo S.L.", textOf("rdap-registrador"))
        assertEquals("Dominio: ejemplo.com", textOf("rdap-nombre"))
    }
}
