package com.allthis.core.cyberlab

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.net.InetAddress
import java.security.SecureRandom
import java.time.ZoneId

class UrlInspectorTest {
    private fun titles(u: String) = UrlInspector.inspect(u).warnings.map { it.title }

    @Test fun arrobaAntesDelServidor() {
        val r = UrlInspector.inspect("https://www.mibanco.es@malo.example/login")
        assertEquals("malo.example", r.host)
        assertTrue(titles("https://www.mibanco.es@malo.example/login").any { "«@»" in it })
        assertEquals(Severity.HIGH, r.maxSeverity)
    }

    @Test fun idnYHomografos() {
        // «аpple» con «а» cirílica mezclada con letras latinas.
        val r = UrlInspector.inspect("https://аpple.com/")
        assertTrue(r.asciiHost!!.startsWith("xn--"))
        assertTrue(r.warnings.any { it.title.startsWith("Posible homógrafo") && it.severity == Severity.HIGH })
        // Todo en letras cirílicas que imitan latinas.
        assertTrue(UrlInspector.inspect("https://аррӏе.com").warnings.any { it.severity == Severity.HIGH })
        // Un IDN legítimo en un solo alfabeto: aviso leve con su forma real.
        val es = UrlInspector.inspect("https://españa.example/")
        assertEquals("xn--espaa-rta.example", es.asciiHost)
        assertTrue(es.warnings.any { it.title == "Dominio internacional (IDN)" && it.severity == Severity.LOW })
        // Punycode escrito directamente: se muestra la forma Unicode.
        assertEquals("españa.example", UrlInspector.inspect("https://xn--espaa-rta.example").unicodeHost)
    }

    @Test fun ipLiteralYOfuscada() {
        assertTrue(titles("http://203.0.113.5/a").contains("Dirección IP en lugar de dominio"))
        assertTrue(titles("http://3232235777/").contains("IP escrita de forma ofuscada"))
        assertTrue(titles("http://0xC0A80101/").contains("IP escrita de forma ofuscada"))
        assertTrue(titles("http://[fd00::1]:8080/").contains("Dirección IP en lugar de dominio"))
    }

    @Test fun puertosEsquemasYAcortadores() {
        val r = UrlInspector.inspect("https://panel.example:8443/x")
        assertEquals(8443, r.port)
        assertTrue(r.warnings.any { it.title.startsWith("Puerto poco habitual") })
        assertFalse(titles("https://panel.example:443/").any { it.startsWith("Puerto poco habitual") })
        assertTrue(titles("http://ejemplo.example").contains("Sin cifrar (http)"))
        assertEquals(Severity.HIGH, UrlInspector.inspect("javascript:alert(1)").maxSeverity)
        assertTrue(titles("https://bit.ly/abc").any { it.startsWith("Acortador") })
        assertTrue(titles("https://www.google.com/url?q=x&url=https%3A%2F%2Fmalo.example%2F").contains("Redirige a otra web"))
        assertTrue(titles("https://descargas.example/app-gratis.apk").contains("Descarga de un ejecutable"))
        assertTrue(titles("https://a.b.c.d.example.org/").any { it.startsWith("Muchos subdominios") })
        assertTrue(titles("https://x.example/" + "a".repeat(300)).any { it.startsWith("URL muy larga") })
        assertTrue(titles("https://x.example/‮fdp.exe").contains("Caracteres invisibles"))
    }

    @Test fun dominioRegistradoYSinEsquema() {
        val r = UrlInspector.inspect("login.mibanco.com.es.example.co.uk/entrar")
        assertEquals("Sin esquema", r.warnings.first().title)
        assertEquals("example.co.uk", r.registeredDomain)
        assertEquals("example.org", UrlInspector.inspect("https://www.example.org").registeredDomain)
        assertTrue(UrlInspector.inspect("https://www.example.org/").warnings.isEmpty())
    }
}

class FileToolsTest {
    private val abc = "abc".toByteArray()

    @Test fun vectoresConocidos() = runTest {
        val h = FileHasher.hash(ByteArrayInputStream(abc), HashAlgo.entries.toSet())
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", h[HashAlgo.SHA256])
        assertEquals("ddaf35a193617abacc417349ae20413112e6fa4e89a97ea20a9eeee64b55d39a2192992a274fc1a836ba3c23a3feebbd454d4423643ce80e2a9ac94fa54ca49f", h[HashAlgo.SHA512])
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", h[HashAlgo.SHA1])
        assertEquals("900150983cd24fb0d6963f7d28e17f72", h[HashAlgo.MD5])
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", FileHasher.hash(ByteArrayInputStream(ByteArray(0)), setOf(HashAlgo.SHA256))[HashAlgo.SHA256])
        assertFalse(HashAlgo.MD5.secure); assertFalse(HashAlgo.SHA1.secure); assertTrue(HashAlgo.SHA256.secure)
    }

    @Test fun enStreamingConArchivoGrande() = runTest {
        // 5 MB en bloques: mismo resultado que de una vez.
        val data = ByteArray(5 * 1024 * 1024 + 17) { (it % 251).toByte() }
        var last = 0L
        val h = FileHasher.hash(ByteArrayInputStream(data), setOf(HashAlgo.SHA256)) { last = it }
        assertEquals(FileHasher.hex(java.security.MessageDigest.getInstance("SHA-256").digest(data)), h[HashAlgo.SHA256])
        assertEquals(data.size.toLong(), last)
    }

    @Test fun verificarHashPegado() {
        val sha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        assertEquals(HashMatch.MATCH, FileHasher.compare(sha, "  SHA256: " + sha.uppercase().chunked(8).joinToString(" "), HashAlgo.SHA256))
        assertEquals(HashMatch.MISMATCH, FileHasher.compare(sha, sha.replace('a', 'b'), HashAlgo.SHA256))
        assertEquals(HashMatch.INVALID, FileHasher.compare(sha, "1234", HashAlgo.SHA256))
        assertEquals(HashAlgo.MD5, FileHasher.guessAlgo("900150983cd24fb0d6963f7d28e17f72"))
        assertEquals(HashAlgo.SHA512, FileHasher.guessAlgo("a".repeat(128)))
    }

    @Test fun tipoRealPorBytes() {
        fun d(vararg b: Int) = MagicBytes.detect(b.map { it.toByte() }.toByteArray())
        assertEquals(MagicBytes.PDF, MagicBytes.detect("%PDF-1.7\n".toByteArray()))
        assertEquals(MagicBytes.PNG, d(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0))
        assertEquals(MagicBytes.JPEG, d(0xFF, 0xD8, 0xFF, 0xE0))
        assertEquals(MagicBytes.ZIP, d(0x50, 0x4B, 0x03, 0x04, 0x14))
        assertEquals(MagicBytes.ELF, d(0x7F, 0x45, 0x4C, 0x46, 2))
        assertEquals(MagicBytes.PE, MagicBytes.detect("MZ\u0090\u0000".toByteArray(Charsets.ISO_8859_1)))
        assertEquals(MagicBytes.DEX, MagicBytes.detect("dex\n035\u0000".toByteArray()))
        assertEquals(MagicBytes.WEBP, MagicBytes.detect("RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".toByteArray()))
        assertEquals(MagicBytes.MP4, MagicBytes.detect("\u0000\u0000\u0000\u0018ftypmp42".toByteArray()))
        assertEquals(MagicBytes.HEIC, MagicBytes.detect("\u0000\u0000\u0000\u0018ftypheic".toByteArray()))
        assertEquals(MagicBytes.SQLITE, MagicBytes.detect("SQLite format 3\u0000".toByteArray()))
        assertEquals(MagicBytes.TEXT, MagicBytes.detect("hola, qué tal\n".toByteArray()))
        assertEquals(MagicBytes.HTML, MagicBytes.detect("  <!DOCTYPE html><html>".toByteArray()))
        assertEquals(MagicBytes.UNKNOWN, d(0x00, 0x13, 0x88, 0x01))
        assertEquals(MagicBytes.EMPTY, d())
    }

    @Test fun extensionQueNoCorresponde() {
        assertTrue(MagicBytes.extensionMismatch("factura.pdf", MagicBytes.PE))
        assertFalse(MagicBytes.extensionMismatch("app.apk", MagicBytes.ZIP))
        assertFalse(MagicBytes.extensionMismatch("notas.txt", MagicBytes.TEXT))
        assertTrue(MagicBytes.extensionMismatch("foto.jpg", MagicBytes.PNG))
        assertTrue(MagicBytes.PE.risky)
    }
}

class PasswordsTest {
    private val gen = PasswordGenerator(SecureRandom())

    @Test fun contrasenaConTodasLasClasesYEntropia() {
        repeat(50) {
            val g = gen.password(16, CharClass.entries.toSet())
            assertEquals(16, g.value.length)
            assertTrue(g.value.any { it.isLowerCase() } && g.value.any { it.isUpperCase() } && g.value.any { it.isDigit() } && g.value.any { !it.isLetterOrDigit() })
            assertFalse(g.value.any { it in "lIO01" })
        }
        val alphabet = CharClass.entries.sumOf { it.chars.length }
        assertEquals(16 * PasswordGenerator.log2(alphabet.toDouble()), gen.password(16, CharClass.entries.toSet()).entropyBits, 1e-9)
        assertEquals(12 * PasswordGenerator.log2(10.0), gen.password(12, setOf(CharClass.DIGITS), avoidAmbiguous = false).entropyBits, 1e-9)
        assertTrue(runCatching { gen.password(4, setOf(CharClass.LOWER)) }.isFailure)
    }

    @Test fun fraseDePalabras() {
        val list = SpanishWords.list
        assertTrue("lista de ${list.size}", list.size >= 400)
        assertEquals(list.size, list.toSet().size)
        assertTrue(list.all { w -> w.all { it in 'a'..'z' } })
        val g = gen.passphrase(6, "-")
        assertEquals(6, g.value.split('-').size)
        assertTrue(g.value.split('-').all { it in list })
        assertEquals(6 * PasswordGenerator.log2(list.size.toDouble()), g.entropyBits, 1e-9)
        assertTrue(gen.passphrase(4, " ", capitalize = true, addNumber = true).value.split(' ').last().toInt() in 10..99)
    }

    @Test fun estimacion() {
        assertEquals(Strength.VERY_WEAK, PasswordGenerator.strength(PasswordGenerator.estimate("123456")))
        assertEquals(Strength.VERY_WEAK, PasswordGenerator.strength(PasswordGenerator.estimate("Password2024")))
        assertTrue(PasswordGenerator.estimate("aaaaaaaa") < PasswordGenerator.estimate("akxqmwpz"))
        assertTrue(PasswordGenerator.strength(PasswordGenerator.estimate("T7#qLm!9vR2@xZp4")) >= Strength.STRONG)
        assertEquals(0.0, PasswordGenerator.estimate(""), 0.0)
        // toString nunca muestra la contraseña.
        assertFalse(gen.password(20, setOf(CharClass.LOWER)).let { it.toString().contains(it.value) })
    }
}

class ReportAndDiagnosisTest {
    private val report = Report(
        "r1", ReportKind.PORTS, 1_765_000_000_000, "192.168.1.20 (NAS)", "Equipo propio, autorizado por el usuario",
        listOf(
            Finding("Puerto 443 abierto · probablemente HTTPS", "Acepta conexiones.", Severity.INFO, true),
            Finding("Puerto 23 abierto · probablemente Telnet", "Acepta conexiones.", Severity.HIGH, true, "Desactívalo."),
            Finding("Servicio dudoso", "", Severity.MEDIUM, false),
        ),
        listOf("La MAC no está disponible en Android 10+."),
    )

    @Test fun markdownConFechaAlcanceSeveridadYOrden() {
        val md = ReportFormatter.markdown(report, ZoneId.of("Europe/Madrid"))
        assertTrue(md.startsWith("# CyberLab · Puertos de un equipo"))
        assertTrue(md.contains("**Alcance autorizado:** Equipo propio"))
        assertTrue(md.contains("**Severidad máxima:** Alto"))
        assertTrue(md.indexOf("Telnet") < md.indexOf("Servicio dudoso") && md.indexOf("Servicio dudoso") < md.indexOf("HTTPS"))
        assertTrue(md.contains("Alto · confirmado"))
        assertTrue(md.contains("Medio · indicio"))
        assertTrue(md.contains("Recomendación: Desactívalo."))
        assertTrue(md.contains("## Notas"))
        val txt = ReportFormatter.plain(report, ZoneId.of("Europe/Madrid"))
        assertFalse(txt.contains("**"))
        assertTrue(txt.contains("[Alto] [confirmado]"))
        assertTrue(ReportFormatter.fileName(report, true, ZoneId.of("UTC")).matches(Regex("cyberlab-ports-\\d{8}-\\d{4}\\.md")))
        assertFalse(report.toString().contains("192.168"))
    }

    private class Fake(val net: Boolean = true, val gw: Boolean = true, val dns: Boolean = true, val https: Boolean = true) : DiagChecks {
        val calls = mutableListOf<String>()
        override suspend fun network() = (net to "Wi-Fi").also { calls += "net" }
        override suspend fun gateway() = (gw to "router").also { calls += "gw" }
        override suspend fun dns(host: String) = (dns to host).also { calls += "dns" }
        override suspend fun https(host: String) = (https to host).also { calls += "https" }
    }

    @Test fun diagnosticoPorPasos() = runTest {
        val ok = ConnectionDiagnosis.run(Fake(), "example.org")
        assertEquals(4, ok.size); assertTrue(ok.all { it.state == StepState.OK })
        val f = Fake(dns = false)
        val r = ConnectionDiagnosis.run(f, "example.org")
        assertEquals(listOf(StepState.OK, StepState.OK, StepState.FAIL, StepState.SKIPPED), r.map { it.state })
        assertEquals(listOf("net", "gw", "dns"), f.calls)
        assertTrue(r[2].advice.isNotBlank())
        assertEquals(3, ConnectionDiagnosis.findings(r).size)
    }

    @Test fun pingYDns() = runTest {
        val out = """
            PING 192.168.1.1 (192.168.1.1) 56(84) bytes of data.
            64 bytes from 192.168.1.1: icmp_seq=1 ttl=64 time=3.41 ms
            64 bytes from 192.168.1.1: icmp_seq=2 ttl=64 time=12 ms
            --- 192.168.1.1 ping statistics ---
            rtt min/avg/max/mdev = 3.410/7.705/12.000/4.295 ms
        """.trimIndent()
        assertEquals(listOf(3.41, 12.0), Ping.parseTimes(out))
        assertNull(Ping.validHost("-f 192.168.1.1"))
        assertNull(Ping.validHost("a b"))
        assertEquals("192.168.1.1", Ping.validHost(" 192.168.1.1 "))
        assertEquals("example.org", Ping.validHost("https://Example.org/x"))
        val p = PingResult("h", 4, 3, listOf(1.0, 2.0, 3.0), "TCP 443")
        assertEquals(25, p.lossPercent); assertEquals(2.0, p.avg!!, 0.0)
        val dns = Dns.lookup("ejemplo.test") { listOf(InetAddress.getByName("192.0.2.1"), InetAddress.getByName("2001:db8::1")) }
        assertEquals(listOf("192.0.2.1"), dns.v4); assertEquals(1, dns.v6.size); assertNull(dns.error)
        assertEquals("No se encontró el nombre.", Dns.lookup("no.test") { throw java.net.UnknownHostException() }.error)
    }

    @Test fun certificados() {
        assertTrue(CertInspector.hostMatches("www.example.org", listOf("*.example.org")))
        assertFalse(CertInspector.hostMatches("a.b.example.org", listOf("*.example.org")))
        assertFalse(CertInspector.hostMatches("example.org", listOf("*.example.org")))
        assertTrue(CertInspector.hostMatches("Example.org.", listOf("example.org")))
        assertNull(CertInspector.normalizeHost("user@example.org"))
        assertEquals("example.org", CertInspector.normalizeHost("https://example.org:8443/ruta"))
        val now = 1_000_000_000_000
        val leaf = CertSummary("CN=router", "CN=router", now - 10, now - 1, listOf("router.lan"), "SHA1withRSA", "RSA 1024 bits", "AA", selfSigned = true, isCa = false)
        val f = CertInspector.assess("192.168.1.1", listOf(leaf), trusted = false, error = "no confiable", now = now).map { it.title }
        assertTrue(f.contains("Certificado caducado")); assertTrue(f.contains("El nombre no coincide")); assertTrue(f.contains("Autofirmado"))
        assertTrue(f.any { it.startsWith("Firma débil") }); assertTrue(f.any { it.startsWith("Clave RSA corta") })
    }

    @Test fun senalesDeApk() {
        val a = AppFacts(
            "com.ejemplo.app", "Ejemplo", "1.0", 1, 21, 26,
            listOf("android.permission.READ_SMS", "android.permission.READ_CONTACTS", "android.permission.INTERNET", "android.permission.REQUEST_INSTALL_PACKAGES"),
            listOf("AB:CD"), debuggable = true, installer = null, exported = emptyList(), system = false, installed = true,
        )
        val s = ApkSignals.signals(a).map { it.title }
        assertTrue(s.contains("Compilada como depurable"))
        assertTrue(s.any { it.contains("Instalar otras apps") })
        assertTrue(s.contains("2 permisos sensibles declarados"))
        assertTrue(s.contains("SMS junto a contactos o llamadas"))
        assertTrue(s.any { it.startsWith("Hecha para Android antiguo") })
        assertTrue(s.contains("Instalada fuera de una tienda"))
        assertEquals(ApkSignals.SignatureCompare.SAME, ApkSignals.compareSigners(listOf("ab:cd"), listOf("AB:CD")))
        assertEquals(ApkSignals.SignatureCompare.DIFFERENT, ApkSignals.compareSigners(listOf("AB:CD"), listOf("EF:01")))
        assertEquals(ApkSignals.SignatureCompare.NOT_INSTALLED, ApkSignals.compareSigners(listOf("AB:CD"), null))
    }
}
