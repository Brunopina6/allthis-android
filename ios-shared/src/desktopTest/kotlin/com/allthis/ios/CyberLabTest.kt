package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.CharClass
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.CyberRandom
import com.allthis.ios.data.FileHasher
import com.allthis.ios.data.HashMatch
import com.allthis.ios.data.Idn
import com.allthis.ios.data.IpLiteral
import com.allthis.ios.data.MagicBytes
import com.allthis.ios.data.PasswordGenerator
import com.allthis.ios.data.PercentDecoder
import com.allthis.ios.data.Punycode
import com.allthis.ios.data.QrDevice
import com.allthis.ios.data.Severity
import com.allthis.ios.data.SpanishWords
import com.allthis.ios.data.Strength
import com.allthis.ios.data.UrlInspector
import com.allthis.ios.ui.CyberLabScreen
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.net.IDN
import java.net.InetAddress
import java.net.URLDecoder
import java.security.MessageDigest
import kotlin.math.log2
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** CyberLab del iPhone: punycode, decodificación y SHA-256 contra Java; avisos iguales a los del inspector de Android. */
class CyberLabTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-cyberlab").toFile().path)
        com.allthis.ios.data.FileIo.picked = emptyList()
        BackupFiles.sharedText = null
        QrDevice.toScan = null
        Clipboard.text = null
    }

    // ---------- Punycode e IDN contra java.net.IDN ----------

    private val dominios = listOf(
        "bücher.de", "аррӏе.com", "例え.jp", "españa.es", "münchen.de", "ελληνικά.gr", "пример.рф", "faß.de", "café.com",
        "xn--80ak6aa92e.com", "xn--bcher-kva.de", "xn--r8jz45g.jp", "google.com", "a-b.example.org", "аpple.com", "ü😀.com",
    )

    @Test fun punycodeIgualQueJava() {
        for (d in dominios) {
            val java = IDN.toASCII(d, IDN.ALLOW_UNASSIGNED).lowercase()
            assertEquals(java, Idn.toAscii(d)?.lowercase(), "toASCII de $d")
            assertEquals(IDN.toUnicode(java, IDN.ALLOW_UNASSIGNED), Idn.toUnicode(java), "toUnicode de $java")
        }
        assertEquals("bcher-kva", Punycode.encode("bücher"))
        assertEquals("bücher", Punycode.decode("bcher-kva"))
        // RFC 3492, ejemplo (A) árabe y (L) japonés.
        assertEquals("egbpdaj6bu4bxfgehfvwxn", Punycode.encode("ليهمابتكلموشعربي؟"))
        assertEquals("3B-ww4c5e180e575a65lsy2b", Punycode.encode("3年B組金八先生"))
        // Etiqueta punycode mal formada: se deja como está (como Java).
        assertEquals(IDN.toUnicode("xn--zz!.com", IDN.ALLOW_UNASSIGNED), Idn.toUnicode("xn--zz!.com"))
        // Etiqueta demasiado larga: no válida (Java lanza excepción).
        val largo = "a".repeat(64) + ".com"
        assertTrue(runCatching { IDN.toASCII(largo, IDN.ALLOW_UNASSIGNED) }.isFailure)
        assertNull(Idn.toAscii(largo))
    }

    @Test fun punycodeAleatorioIdaYVuelta() {
        val rnd = Random(7)
        val pool = "abcxyz0123-áéíóúüñçßøåæœабвгдеёжзийклмнопрстуфхцчшщъыьэюяαβγδεζηθ中文日本語한국어".toList()
        repeat(300) {
            val label = (1..rnd.nextInt(1, 12)).map { pool[rnd.nextInt(pool.size)] }.joinToString("")
            val enc = Punycode.encode(label)!!
            assertEquals(label, Punycode.decode(enc))
            if (label.any { it.code >= 128 } && !label.startsWith("-") && !label.endsWith("-")) {
                val java = runCatching { IDN.toASCII("$label.com", IDN.ALLOW_UNASSIGNED) }.getOrNull()
                if (java != null && java.lowercase() == java) assertEquals(java, Idn.toAscii("$label.com"), label)
            }
        }
    }

    @Test fun decodificarPorcentajesComoJava() {
        for (s in listOf("https%3A%2F%2Fmalo.example%2Fx", "a+b%20c", "%C3%B1and%C3%BA", "100%25", "%E2%82%AC", "sin-nada")) {
            assertEquals(URLDecoder.decode(s, "UTF-8"), PercentDecoder.decode(s), s)
        }
        for (s in listOf("%", "%4", "%zz")) {
            assertTrue(runCatching { URLDecoder.decode(s, "UTF-8") }.isFailure)
            assertTrue(runCatching { PercentDecoder.decode(s) }.isFailure, s)
        }
    }

    @Test fun literalesIpComoInetAddress() {
        for (t in listOf("::1", "fe80::1", "2001:db8::8a2e:370:7334", "fd00::1", "ff02::1", "::", "1:2:3:4:5:6:7:8", "64:ff9b::1.2.3.4")) {
            assertEquals(InetAddress.getByName(t).address.toList(), IpLiteral.parse(t)?.toList(), t)
        }
        for (t in listOf("1:2:3", "::1::2", "12345::", "1:2:3:4:5:6:7:8:9", "g::1")) assertNull(IpLiteral.parseV6(t), t)
        assertEquals(listOf<Byte>(192.toByte(), 168.toByte(), 1, 1), IpLiteral.parse("192.168.1.1")?.toList())
        assertNull(IpLiteral.parse("0xC0A80101"))
        assertNull(IpLiteral.parse("192.168.01.1"))
    }

    // ---------- Inspector de URL: mismos avisos que en Android ----------

    private fun titles(url: String) = UrlInspector.inspect(url).warnings.map { it.title to it.severity }

    @Test fun avisosComoEnAndroid() {
        assertEquals(listOf("Sin cifrar (http)" to Severity.MEDIUM), titles("http://example.com/"))
        assertEquals(emptyList(), titles("https://www.example.com/hola"))

        val arroba = UrlInspector.inspect("https://www.banco.es@malo.example/login")
        assertEquals(listOf("Contiene «@» antes del servidor" to Severity.HIGH), arroba.warnings.map { it.title to it.severity })
        assertEquals("malo.example", arroba.host)

        assertEquals(listOf("IP escrita de forma ofuscada" to Severity.HIGH), titles("http://0xC0A80101/").filter { it.first != "Sin cifrar (http)" })
        assertEquals(listOf("IP escrita de forma ofuscada" to Severity.HIGH), titles("https://3232235777/"))
        assertEquals(listOf("Dirección IP en lugar de dominio" to Severity.LOW), titles("https://192.168.1.1/"))
        assertEquals(listOf("Dirección IP en lugar de dominio" to Severity.MEDIUM), titles("https://8.8.8.8/"))
        assertEquals(listOf("Dirección IP en lugar de dominio" to Severity.LOW), titles("https://[::1]:443/"))

        assertEquals(listOf("Acortador o redirector conocido (bit.ly)" to Severity.MEDIUM), titles("https://bit.ly/3abcd"))
        assertEquals(listOf("Esquema peligroso: javascript:" to Severity.HIGH), titles("javascript:alert(1)"))
        assertEquals(listOf("Esquema poco habitual: mailto:" to Severity.LOW), titles("mailto:hola@example.com"))
        assertEquals(listOf("Sin esquema" to Severity.INFO), titles("example.com"))

        val homografo = UrlInspector.inspect("https://аpple.com/")
        assertEquals(listOf("Posible homógrafo (letras de varios alfabetos)" to Severity.HIGH), homografo.warnings.map { it.title to it.severity })
        assertEquals("xn--pple-43d.com", homografo.asciiHost)
        assertEquals(listOf("Dominio internacional (IDN)" to Severity.HIGH), titles("https://аррӏе.com/"))
        assertEquals(listOf("Dominio internacional (IDN)" to Severity.LOW), titles("https://bücher.de/"))
        assertEquals("bücher.de", UrlInspector.inspect("https://xn--bcher-kva.de/").unicodeHost)

        assertEquals(listOf("Redirige a otra web" to Severity.MEDIUM), titles("https://example.com/out?redirect=https%3A%2F%2Fmalo.example%2Fx"))
        assertTrue(UrlInspector.inspect("https://example.com/out?redirect=https://malo.example").warnings.single().detail.contains("https://malo.example"))
        assertEquals(listOf("Descarga de un ejecutable" to Severity.HIGH), titles("https://example.com/factura.apk"))
        assertEquals(listOf("Ruta con «..»" to Severity.MEDIUM), titles("https://example.com/a/../../etc/passwd"))
        assertEquals(listOf("Puerto poco habitual: 8080" to Severity.LOW), titles("https://example.com:8080/"))
        assertEquals(listOf("Muchos subdominios (5 niveles)" to Severity.LOW), titles("https://login.banco.es.seguro.example/"))
        assertEquals(listOf("Muchos guiones en el dominio" to Severity.LOW), titles("https://mi-banco-es-acceso-seguro.example/"))
        assertTrue(titles("https://example.com/‮gpj.exe").any { it == ("Caracteres invisibles" to Severity.HIGH) })
        assertTrue(titles("https://example.com/ hola").any { it == ("Contiene espacios o saltos de línea" to Severity.LOW) })

        assertEquals("banco.co.uk", UrlInspector.inspect("https://www.banco.co.uk/").registeredDomain)
        assertEquals(Severity.HIGH, UrlInspector.inspect("http://user@0xC0A80101/x.exe").maxSeverity)
    }

    // ---------- Contraseñas ----------

    @Test fun generadorDeContrasenas() {
        val gen = PasswordGenerator()
        for (len in listOf(8, 20, 64, 128)) {
            val g = gen.password(len, CharClass.entries.toSet())
            assertEquals(len, g.value.length)
            val alphabet = CharClass.entries.joinToString("") { it.chars }
            assertEquals(len * log2(alphabet.length.toDouble()), g.entropyBits, 1e-9)
            CharClass.entries.forEach { c -> assertTrue(g.value.any { it in c.chars }, "falta ${c.label}") }
            assertTrue(g.value.all { it in alphabet })
            assertFalse(g.value.toString() in g.toString())
        }
        val solo = gen.password(16, setOf(CharClass.DIGITS), avoidAmbiguous = false)
        assertEquals(16 * log2(10.0), solo.entropyBits, 1e-9)
        assertTrue(solo.value.all { it.isDigit() })
        assertEquals(Strength.VERY_STRONG, PasswordGenerator.strength(gen.password(20, CharClass.entries.toSet()).entropyBits))

        assertEquals(512, SpanishWords.list.size)
        val f = gen.passphrase(5, "-", capitalize = true, addNumber = true)
        val parts = f.value.split('-')
        assertEquals(6, parts.size)
        assertTrue(parts.take(5).all { it[0].isUpperCase() && it.lowercase() in SpanishWords.list })
        assertTrue(parts.last().toInt() in 10..99)
        assertEquals(5 * 9.0 + log2(90.0), f.entropyBits, 1e-9)

        assertEquals(Strength.VERY_WEAK, PasswordGenerator.strength(PasswordGenerator.estimate("password123")))
        assertTrue(PasswordGenerator.estimate("Tr4!kq9#Lm2@xZ") > 80)
    }

    @Test fun azarUniformeSinSesgo() {
        val counts = IntArray(6)
        repeat(60_000) { counts[CyberRandom.below(6)]++ }
        counts.forEach { assertTrue(it in 9_300..10_700, counts.toList().toString()) }
        repeat(1000) { assertTrue(CyberRandom.below(1_000_000_007) in 0 until 1_000_000_007) }
        assertEquals(0, CyberRandom.below(1))
    }

    // ---------- Archivos ----------

    @Test fun sha256ComoMessageDigest() {
        val rnd = Random(3)
        for (n in listOf(0, 1, 55, 56, 63, 64, 65, 1000, 100_000)) {
            val b = rnd.nextBytes(n)
            assertEquals(MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }, FileHasher.sha256Hex(b), "n=$n")
        }
        val h = FileHasher.sha256Hex("abc".encodeToByteArray())
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", h)
        assertEquals(HashMatch.MATCH, FileHasher.compare(h, "SHA256: " + h.uppercase().chunked(2).joinToString(":")))
        assertEquals(HashMatch.MISMATCH, FileHasher.compare(h, "0".repeat(64)))
        assertEquals(HashMatch.INVALID, FileHasher.compare(h, "d41d8cd98f00b204e9800998ecf8427e"))
        assertEquals("MD5", FileHasher.guessAlgo("d41d8cd98f00b204e9800998ecf8427e"))
    }

    @Test fun tiposDeArchivo() {
        assertEquals(MagicBytes.PDF, MagicBytes.detect("%PDF-1.7\n...".encodeToByteArray()))
        assertEquals(MagicBytes.PNG, MagicBytes.detect(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13)))
        assertEquals(MagicBytes.ZIP, MagicBytes.detect(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 20, 0)))
        val exe = byteArrayOf(0x4D, 0x5A, 0x90.toByte(), 0) + ByteArray(200)
        assertEquals(MagicBytes.PE, MagicBytes.detect(exe))
        assertTrue(MagicBytes.PE.risky)
        assertEquals(MagicBytes.ELF, MagicBytes.detect(byteArrayOf(0x7F, 0x45, 0x4C, 0x46, 2, 1)))
        assertEquals(MagicBytes.JPEG, MagicBytes.detect(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
        assertEquals(MagicBytes.HTML, MagicBytes.detect("  <!DOCTYPE html><html>".encodeToByteArray()))
        assertEquals(MagicBytes.TEXT, MagicBytes.detect("hola, ¿qué tal?".encodeToByteArray()))
        assertEquals(MagicBytes.UNKNOWN, MagicBytes.detect(byteArrayOf(1, 2, 3, 0, 5)))
        assertEquals(MagicBytes.EMPTY, MagicBytes.detect(ByteArray(0)))
        assertTrue(MagicBytes.extensionMismatch("factura.pdf", MagicBytes.PE))
        assertFalse(MagicBytes.extensionMismatch("informe.docx", MagicBytes.ZIP))
        assertFalse(MagicBytes.extensionMismatch("sin-extension", MagicBytes.PE))
        assertEquals("1,5 KB", MagicBytes.size(1536))
        assertEquals("999 B", MagicBytes.size(999))
    }

    // ---------- Pantalla ----------

    private fun scrollTo(tag: String) {
        rule.onNodeWithTag("cyberlab-lista").performScrollToNode(hasTestTag(tag))
    }

    private fun textOf(tag: String): String =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""

    @Test fun pantallaCompleta() {
        rule.setContent { CyberLabScreen {} }
        rule.onNodeWithTag("nota-ios").assertExists()

        // Contraseña
        rule.onNodeWithTag("longitud-mas").performClick()
        rule.onNodeWithTag("generar").performClick()
        val pw = textOf("contrasena")
        assertEquals(21, pw.length)
        assertTrue(textOf("entropia").contains("bits de entropía"))
        rule.onNodeWithTag("copiar-contrasena").performClick()
        assertEquals(pw, Clipboard.text)
        // Frase
        rule.onNodeWithText("Frase de palabras").performClick()
        rule.onNodeWithTag("generar").performClick()
        assertEquals(6, textOf("contrasena").split('-').size)

        // URL
        rule.onNodeWithText("URL y QR").performClick()
        rule.onNodeWithTag("url").performTextInput("http://www.banco.es@0xC0A80101/login")
        rule.onNodeWithTag("inspeccionar").performClick()
        assertEquals("Riesgo máximo: Alto", textOf("riesgo-url"))
        scrollTo("aviso-0")
        rule.onNodeWithText("Alto · Contiene «@» antes del servidor").assertExists()
        scrollTo("aviso-1")
        rule.onNodeWithText("Alto · IP escrita de forma ofuscada").assertExists()
        scrollTo("compartir-url")
        rule.onNodeWithTag("compartir-url").performClick()
        assertTrue(BackupFiles.sharedText!!.contains("Contiene «@» antes del servidor"))
        // QR (simulado)
        QrDevice.toScan = "https://bit.ly/x"
        scrollTo("escanear-qr")
        rule.onNodeWithTag("escanear-qr").performClick()
        scrollTo("aviso-0")
        rule.onNodeWithText("Medio · Acortador o redirector conocido (bit.ly)").assertExists()

        // Archivo (simulado): un «PDF» que en realidad es un ejecutable de Windows.
        val bytes = byteArrayOf(0x4D, 0x5A) + "contenido de prueba".encodeToByteArray()
        // El archivo se lee a trozos desde su ruta (como lo da el selector de iOS).
        com.allthis.ios.data.FileIo.picked = listOf(java.io.File.createTempFile("cyberlab", ".bin").apply { deleteOnExit(); writeBytes(bytes) }.path)
        scrollTo("pestanas")
        rule.onNodeWithText("Archivo").performClick()
        rule.onNodeWithTag("elegir-archivo").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("huella").fetchSemanticsNodes().isNotEmpty() }
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        assertEquals(sha, textOf("huella"))
        assertEquals(MagicBytes.PE.label, textOf("tipo-real"))
        assertEquals("${bytes.size} B", textOf("tamano"))
        rule.onNodeWithTag("aviso-ejecutable").assertExists()
        scrollTo("huella-esperada")
        rule.onNodeWithTag("huella-esperada").performTextInput(sha.uppercase())
        assertTrue(textOf("comparacion").startsWith("Coincide"))
        scrollTo("nombre-archivo")
        rule.onNodeWithTag("nombre-archivo").performTextInput("factura.pdf")
        scrollTo("extension")
        assertTrue(textOf("extension").startsWith("La extensión no coincide"))
        scrollTo("compartir-archivo")
        rule.onNodeWithTag("compartir-archivo").performClick()
        val informe = assertNotNull(BackupFiles.sharedText)
        assertTrue(informe.contains(sha) && informe.contains("La extensión no coincide con el contenido") && informe.contains("La huella SHA-256 coincide"))
    }
}
