package com.allthis.core.finder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class SafeFilesTest {
    @Test fun nombreSeguro() {
        assertEquals("passwd", SafeFileName.sanitize("../../etc/passwd"))
        assertEquals("evil.apk", SafeFileName.sanitize("..\\..\\Windows\\evil.apk"))
        assertEquals("evil.apk", SafeFileName.sanitize("C:\\evil.apk"))
        assertEquals("a_b_c.zip", SafeFileName.sanitize("a<b>c.zip"))
        assertEquals("a_b.txt", SafeFileName.sanitize("a:*?\"|b.txt"))
        assertEquals("descarga", SafeFileName.sanitize(""))
        assertEquals("descarga", SafeFileName.sanitize(null))
        assertEquals("descarga", SafeFileName.sanitize("..."))
        assertEquals("descarga", SafeFileName.sanitize("/"))
        // Sin ocultos ni puntos o espacios al final.
        assertEquals("bashrc", SafeFileName.sanitize(".bashrc"))
        assertEquals("app.apk", SafeFileName.sanitize("  app.apk. "))
        // Caracteres de control y de dirección (el truco «gpj.apk» que se ve como «apk.jpg»).
        assertEquals("fotogpj.apk", SafeFileName.sanitize("foto\u202Egpj.apk"))
        assertEquals("ab.zip", SafeFileName.sanitize("a\u200Bb.zip"))
        assertEquals("a_b.zip", SafeFileName.sanitize("a\u0000b.zip"))
        assertEquals("a b.zip", SafeFileName.sanitize("a \t\n b.zip"))
        // Nombres de dispositivo de Windows.
        assertEquals("_con.txt", SafeFileName.sanitize("con.txt"))
        // Longitud limitada conservando la extensión.
        val long = SafeFileName.sanitize("x".repeat(500) + ".apk")
        assertEquals(SafeFileName.MAX_LENGTH, long.length)
        assertTrue(long.endsWith(".apk"))
        // Unicode normal se respeta.
        assertEquals("Canción ñ 1.0.zip", SafeFileName.sanitize("Canción ñ 1.0.zip"))
    }

    @Test fun nombreDesdeUrlYCabecera() {
        assertEquals("app 1.0.apk", SafeFileName.fromUrl("https://x.test/dl/app%201.0.apk?token=abc#frag"))
        assertEquals("passwd", SafeFileName.fromUrl("https://x.test/dl/..%2F..%2Fetc%2Fpasswd"))
        assertEquals("a+b.zip", SafeFileName.fromUrl("https://x.test/a+b.zip"))
        assertEquals("descarga", SafeFileName.fromUrl("https://x.test/"))
        assertEquals("informe.pdf", SafeFileName.fromContentDisposition("attachment; filename=\"informe.pdf\""))
        assertEquals("passwd", SafeFileName.fromContentDisposition("attachment; filename=\"../../passwd\""))
        assertEquals("canción.pdf", SafeFileName.fromContentDisposition("attachment; filename*=UTF-8''canci%C3%B3n.pdf"))
        assertEquals("x.zip", SafeFileName.fromContentDisposition("attachment; filename=x.zip"))
        assertNull(SafeFileName.fromContentDisposition("inline"))
        assertTrue(SafeFileName.misleadingDoubleExtension("factura.pdf.apk"))
        assertTrue(SafeFileName.misleadingDoubleExtension("FOTO.JPG.EXE"))
        assertFalse(SafeFileName.misleadingDoubleExtension("tool-1.2.apk"))
        assertFalse(SafeFileName.misleadingDoubleExtension("archive.tar.gz"))
    }

    private fun bytes(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }

    @Test fun tipoRealPorBytesMagicos() {
        assertEquals(Magic.ZIP, MagicBytes.detect(bytes(0x50, 0x4B, 0x03, 0x04, 0, 0)))
        assertEquals(Magic.RAR, MagicBytes.detect("Rar!\u001A\u0007\u0001\u0000".toByteArray(Charsets.ISO_8859_1)))
        assertEquals(Magic.SEVEN_Z, MagicBytes.detect(bytes(0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C, 0, 4)))
        assertEquals(Magic.PDF, MagicBytes.detect("%PDF-1.7\n".toByteArray()))
        assertEquals(Magic.GZIP, MagicBytes.detect(bytes(0x1F, 0x8B, 8)))
        assertEquals(Magic.XZ, MagicBytes.detect(bytes(0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00)))
        assertEquals(Magic.PE, MagicBytes.detect("MZ\u0090\u0000".toByteArray(Charsets.ISO_8859_1)))
        assertEquals(Magic.ELF, MagicBytes.detect(bytes(0x7F, 0x45, 0x4C, 0x46, 2)))
        assertEquals(Magic.ANDROID_SPARSE, MagicBytes.detect(bytes(0xED, 0x26, 0xFF, 0x3A, 1, 0)))
        assertEquals(Magic.ANDROID_BOOT, MagicBytes.detect("ANDROID!xxxx".toByteArray()))
        assertEquals(Magic.M3U, MagicBytes.detect("\uFEFF#EXTM3U\n#EXTINF:-1,Canal\nhttp://x\n".toByteArray(Charsets.UTF_8)))
        assertEquals(Magic.HTML, MagicBytes.detect("  <!DOCTYPE html><html>".toByteArray()))
        val iso = ByteArray(MagicBytes.HEADER_BYTES).also { "CD001".toByteArray().copyInto(it, 0x8001) }
        assertEquals(Magic.ISO9660, MagicBytes.detect(iso))
        val tar = ByteArray(600).also { "ustar".toByteArray().copyInto(it, 257) }
        assertEquals(Magic.TAR, MagicBytes.detect(tar))
        assertEquals(Magic.UNKNOWN, MagicBytes.detect(ByteArray(0)))
        assertEquals(Magic.UNKNOWN, MagicBytes.detect(bytes(1, 2, 3)))

        // Extensión frente a contenido.
        assertEquals(TypeMatch.MATCH, MagicBytes.check(FileKind.APK, Magic.ZIP))
        assertEquals(TypeMatch.MATCH, MagicBytes.check(FileKind.ZIP, Magic.ZIP))
        assertEquals(TypeMatch.MISMATCH, MagicBytes.check(FileKind.APK, Magic.PE))
        assertEquals(TypeMatch.MISMATCH, MagicBytes.check(FileKind.PDF, Magic.ZIP))
        assertEquals(TypeMatch.MISMATCH, MagicBytes.check(FileKind.ZIP, Magic.HTML))
        assertEquals(TypeMatch.MISMATCH, MagicBytes.check(FileKind.ISO, Magic.UNKNOWN))
        assertEquals(TypeMatch.MATCH, MagicBytes.check(FileKind.TAR, Magic.GZIP))
        assertEquals(TypeMatch.UNKNOWN, MagicBytes.check(FileKind.IMG, Magic.ANDROID_SPARSE))
        assertEquals(TypeMatch.UNKNOWN, MagicBytes.check(FileKind.M3U, Magic.UNKNOWN))
        assertEquals(TypeMatch.MATCH, MagicBytes.check(FileKind.M3U, Magic.M3U))
        assertEquals(TypeMatch.UNKNOWN, MagicBytes.check(FileKind.OTHER, Magic.ZIP))
    }

    @Test fun tiposPorExtension() {
        assertEquals(FileKind.APK, FileKinds.byName("a.APK"))
        assertEquals(FileKind.TAR, FileKinds.byName("a-1.0.tar.gz"))
        assertEquals("tar.gz", FileKinds.extension("a-1.0.tar.gz"))
        assertEquals("a-1.0", FileKinds.stripExtension("a-1.0.tar.gz"))
        assertEquals(FileKind.SEVEN_Z, FileKinds.byName("x.7z"))
        assertEquals(FileKind.M3U, FileKinds.byName("lista.m3u8"))
        assertEquals(FileKind.IMG, FileKinds.byName("boot.img"))
        assertEquals(FileKind.CHECKSUM, FileKinds.byName("SHA256SUMS"))
        assertEquals(FileKind.CHECKSUM, FileKinds.byName("app.apk.sha256"))
        assertEquals(FileKind.OTHER, FileKinds.byName("README"))
        assertEquals("", FileKinds.extension(".hidden"))
    }

    @Test fun sha256CalculadoYComparado() {
        // Vector conocido: SHA-256("abc").
        val abc = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        assertEquals(abc, Sha256.of("abc".toByteArray()))
        assertEquals(abc, Sha256.of(ByteArrayInputStream("abc".toByteArray())))
        // Flujo grande en bloques y cancelación.
        val big = ByteArray(300_000) { (it % 251).toByte() }
        assertEquals(Sha256.of(big), Sha256.of(ByteArrayInputStream(big)))
        assertNull(Sha256.of(ByteArrayInputStream(big)) { true })

        val sums = Sha256.parseSums(
            """
            # comentario
            $abc  tool-1.0.apk
            ${"0".repeat(64)} *bin/tool-1.0.zip
            SHA256 (tool-1.0.tar.gz) = ${"1".repeat(64)}
            no es una línea válida
            """.trimIndent(),
        )
        assertEquals(abc, sums["tool-1.0.apk"])
        assertEquals("0".repeat(64), sums["tool-1.0.zip"])
        assertEquals("1".repeat(64), sums["tool-1.0.tar.gz"])
        assertEquals(abc, Sha256.publishedFor("TOOL-1.0.APK", sums))
        assertNull(Sha256.publishedFor("otro.apk", sums))
        // Archivo «X.sha256» con solo el hash.
        val single = Sha256.parseSums(abc.uppercase() + "\n")
        assertEquals(abc, Sha256.publishedFor("tool-1.0.apk", single, "tool-1.0.apk.sha256"))
        assertNull(Sha256.publishedFor("otro.apk", single, "tool-1.0.apk.sha256"))
        assertNull(Sha256.publishedFor("tool-1.0.apk", single, "SHA256SUMS"))

        assertEquals(HashMatch.MATCH, Sha256.verify(abc, abc.uppercase()))
        assertEquals(HashMatch.MISMATCH, Sha256.verify(abc, "0".repeat(64)))
        assertEquals(HashMatch.NOT_PUBLISHED, Sha256.verify(abc, null))

        val names = listOf("tool-1.0.apk", "tool-1.0.apk.sha256", "SHA256SUMS", "checksums.txt", "otra.apk.sha256", "notes.txt")
        assertEquals(listOf("tool-1.0.apk.sha256", "SHA256SUMS", "checksums.txt"), Sha256.sumsCandidates("tool-1.0.apk", names))
    }

    @Test fun espacioLibre() {
        val mb = 1024L * 1024
        assertEquals(true, SpaceCheck.enough(200 * mb, 100 * mb))
        assertEquals(false, SpaceCheck.enough(120 * mb, 100 * mb)) // falta el margen de 50 MB
        assertEquals(false, SpaceCheck.enough(4_000 * mb, 4_000 * mb))
        assertEquals(null, SpaceCheck.enough(1, null))
        assertEquals(200 * mb, SpaceCheck.margin(4_000 * mb))
    }

    @Test fun enlacesSinCredenciales() {
        assertEquals("https://x.test/a.apk", LinkParser.extract("Mira esto: https://x.test/a.apk."))
        assertNull(LinkParser.extract("sin enlaces"))
        assertTrue(LinkParser.validate("https://x.test/a.apk") is LinkParser.Result.Ok)
        assertTrue(LinkParser.validate("ftp://x.test/a.apk") is LinkParser.Result.Rejected)
        assertTrue(LinkParser.validate("javascript:alert(1)") is LinkParser.Result.Rejected)
        assertTrue(LinkParser.validate("file:///sdcard/a.apk") is LinkParser.Result.Rejected)
        assertTrue(LinkParser.validate("https://user:pass@x.test/a.apk") is LinkParser.Result.Rejected)
        assertTrue(LinkParser.validate("https://x.test/a.apk?token=abc") is LinkParser.Result.Rejected)
        assertTrue(LinkParser.validate("https://bucket.test/a.zip?X-Amz-Signature=abc&x=1") is LinkParser.Result.Rejected)
        assertTrue(LinkParser.validate("https://x.test/a.apk?version=2") is LinkParser.Result.Ok)
        assertEquals("x.test", LinkParser.host("https://www.x.test/a"))
    }

    @Test fun planDeDescarga() {
        val mb = 1024L * 1024
        val go = DownloadPlanner.plan("https://x.test/dl/..%2Fevil.apk", null, 10 * mb, 1_000 * mb)
        assertTrue(go is DownloadPlanner.Plan.Go)
        assertEquals("evil.apk", (go as DownloadPlanner.Plan.Go).fileName)
        assertFalse(go.sizeUnknown)
        assertTrue(DownloadPlanner.plan("https://x.test/a.apk", null, 990 * mb, 1_000 * mb) is DownloadPlanner.Plan.Refuse)
        assertTrue(DownloadPlanner.plan("https://u:p@x.test/a.apk", null, 1, 1_000 * mb) is DownloadPlanner.Plan.Refuse)
        val unknown = DownloadPlanner.plan("https://x.test/f.pdf.apk", "f.pdf.apk", null, 1)
        assertTrue((unknown as DownloadPlanner.Plan.Go).sizeUnknown)
        assertTrue(unknown.warnDoubleExtension)
    }

    @Test fun verificacionCompleta() {
        val content = byteArrayOf(0x50, 0x4B, 0x03, 0x04) + ByteArray(100)
        val sha = Sha256.of(content)
        val ok = DownloadPlanner.verify("tool-1.0.apk", content, sha, content.size.toLong(), content.size.toLong(), listOf("SHA256SUMS" to "$sha  tool-1.0.apk\n"))
        assertEquals(TypeMatch.MATCH, ok.typeMatch)
        assertEquals(HashMatch.MATCH, ok.hashMatch)
        assertTrue(ok.ok)
        val bad = DownloadPlanner.verify("tool-1.0.apk", "<html>".toByteArray(), sha, 6, 104, listOf("SHA256SUMS" to "${"f".repeat(64)}  tool-1.0.apk"))
        assertEquals(TypeMatch.MISMATCH, bad.typeMatch)
        assertEquals(HashMatch.MISMATCH, bad.hashMatch)
        assertEquals(false, bad.sizeMatches)
        assertEquals(3, bad.warnings.size)
        val none = DownloadPlanner.verify("doc.pdf", "%PDF-1.4".toByteArray(), "ab", 8, null, emptyList())
        assertEquals(HashMatch.NOT_PUBLISHED, none.hashMatch)
        assertTrue(none.ok)
    }

    @Test fun firmaDeApk() {
        val a = ApkFacts("com.acme.tool", "2.0", 20, listOf("aa11"))
        assertEquals(SignerMatch.SAME, ApkCompare.report(a, ApkFacts("com.acme.tool", "1.0", 10, listOf("AA11"))).signer)
        assertEquals(1, ApkCompare.report(a, ApkFacts("com.acme.tool", "1.0", 10, listOf("aa11"))).versionVsInstalled)
        val diff = ApkCompare.report(a, ApkFacts("com.acme.tool", "3.0", 30, listOf("bb22")))
        assertEquals(SignerMatch.DIFFERENT, diff.signer)
        assertEquals(-1, diff.versionVsInstalled)
        assertTrue(diff.versionText.startsWith("Más antigua"))
        // Rotación de claves: comparten un certificado.
        assertEquals(SignerMatch.SAME, ApkCompare.report(ApkFacts("p", null, 1, listOf("aa", "bb")), ApkFacts("p", null, 1, listOf("bb"))).signer)
        assertEquals(SignerMatch.NOT_INSTALLED, ApkCompare.report(a, null).signer)
        assertEquals(SignerMatch.UNKNOWN, ApkCompare.report(a.copy(certSha256 = emptyList()), null).signer)
        assertEquals("AA:BB:CC:DD:EE:FF:00:11…", ApkCompare.shortFingerprint("aabbccddeeff00112233"))
        val v = DownloadPlanner.verify("x.apk", byteArrayOf(0x50, 0x4B, 3, 4), "h", 4, 4, emptyList(), diff)
        assertTrue(v.warnings.any { "firma" in it })
    }
}
