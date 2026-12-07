package com.allthis.core.finder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionsTest {
    private fun v(s: String) = Version.parse(s)
    private fun assertNewer(newer: String, older: String) = assertTrue("$newer debería ser mayor que $older", v(newer) > v(older))

    @Test fun numerosNoComoTexto() {
        assertNewer("v2.10", "v2.9")
        assertNewer("2.10.0", "2.9.9")
        assertNewer("1.0.10", "1.0.9")
        assertNewer("10.0", "9.99.99")
        assertNewer("1.2.3.4", "1.2.3")
        assertEquals(0, v("1.0").compareTo(v("1.0.0")))
        assertEquals(0, v("v1.2.0").compareTo(v("V1.2")))
    }

    @Test fun prefijosVyTextoDelante() {
        assertEquals(listOf(2L, 10L, 1L), v("v2.10.1").numbers)
        assertEquals(listOf(2L, 10L, 1L), v("V2.10.1").numbers)
        assertEquals(listOf(1L, 4L), v("release-1.4").numbers)
        assertEquals(Confidence.HIGH, v("release-1.4").confidence)
        assertEquals(listOf(3L, 0L), v("myapp@3.0").numbers)
        assertEquals(Confidence.MEDIUM, v("myapp@3.0").confidence)
        assertEquals(Confidence.HIGH, v("v1.2.3").confidence)
        assertEquals("2.10.1", v("v2.10.1").normalized)
    }

    @Test fun prereleasesEnOrden() {
        val ordered = listOf("1.0-dev", "1.0-alpha", "1.0-alpha.2", "1.0-beta", "1.0-beta.3", "1.0-rc1", "1.0-rc.2", "1.0", "1.0.1-alpha", "1.0.1")
        val shuffled = ordered.shuffled(java.util.Random(4))
        assertEquals(ordered, shuffled.map(::v).sorted().map { it.raw })
        assertTrue(v("1.0-beta").isPrerelease)
        assertFalse(v("1.0").isPrerelease)
        assertEquals(PreStage.RC, v("2.0.0-preview3").pre!!.stage)
        assertEquals(PreStage.ALPHA, v("1.0a1").pre!!.stage)
        assertEquals(PreStage.BETA, v("1.0b2").pre!!.stage)
        assertEquals(2L, v("1.0b2").pre!!.number)
        assertEquals(PreStage.DEV, v("3.1-SNAPSHOT").pre!!.stage)
        assertEquals(PreStage.DEV, v("v5.0.0-nightly.20240101").pre!!.stage)
        assertNewer("2.0.0", "2.0.0-rc.10")
        assertNewer("2.0.0-rc.10", "2.0.0-rc.9")
    }

    @Test fun sufijosDeCompilacionNoCambianLaPrecedencia() {
        assertTrue(v("1.0.0+build.5").samePrecedence(v("1.0.0")))
        assertTrue(v("1.0.0+20130313144700").samePrecedence(v("1.0.0+exp.sha.5114f85")))
        // Solo desempatan, y numéricamente.
        assertNewer("1.0.0+12", "1.0.0+5")
        assertNewer("1.0.1+1", "1.0.0+999")
        assertEquals("5", v("1.0.0-build.5").build)
        assertEquals(PreStage.BETA, v("1.0.0-beta.2+build.7").pre!!.stage)
        assertEquals("build.7", v("1.0.0-beta.2+build.7").build)
    }

    @Test fun fechasComoVersion() {
        val d = v("20240101")
        assertEquals(VersionKind.DATE, d.kind)
        assertEquals(Confidence.MEDIUM, d.confidence)
        assertNewer("20240315", "20240101")
        assertNewer("2024.03.15", "2024.01.31")
        assertEquals(VersionKind.DATE, v("2024.03.15").kind)
        // No es fecha: mes 13.
        assertEquals(VersionKind.SEMANTIC, v("20241301").kind)
    }

    @Test fun desconocidasAlFinalEnLosDosSentidos() {
        val items = listOf("latest", "v1.0", "nightly-build", "v2.0", "v1.5")
        val asc = VersionSort.sort(items, ascending = true) { v(it) }
        val desc = VersionSort.sort(items, ascending = false) { v(it) }
        assertEquals(listOf("v1.0", "v1.5", "v2.0", "latest", "nightly-build"), asc)
        assertEquals(listOf("v2.0", "v1.5", "v1.0", "latest", "nightly-build"), desc)
        assertFalse(v("latest").known)
        assertEquals(Confidence.NONE, v("").confidence)
        assertTrue(v("1.0") > v("latest"))
    }

    @Test fun firmwareAmbiguoConConfianzaBaja() {
        val miui = v("V12.0.3.0.TKHMIXM")
        assertEquals(VersionKind.AMBIGUOUS, miui.kind)
        assertEquals(Confidence.LOW, miui.confidence)
        val many = v("1.2.3.4.5.6")
        assertEquals(VersionKind.AMBIGUOUS, many.kind)
        assertEquals(Confidence.LOW, many.confidence)
        val glued = v("r21")
        assertEquals(VersionKind.AMBIGUOUS, glued.kind)
        assertEquals(listOf(21L), glued.numbers)
        assertTrue(v("r22") > glued)
        // Sufijos inocuos no bajan la confianza.
        assertEquals(Confidence.HIGH, v("v1.4.0-release").confidence)
        assertEquals(Confidence.HIGH, v("2.3.1-stable").confidence)
        // Una sola cifra: se entiende, pero con menos seguridad.
        assertEquals(Confidence.MEDIUM, v("v5").confidence)
    }

    @Test fun deteccionDesdeElNombreDelArchivo() {
        fun d(n: String) = VersionDetector.fromFileName(n)
        assertEquals("2.10.1", d("MyApp-v2.10.1-arm64-v8a-release.apk").normalized)
        assertEquals(Confidence.HIGH, d("MyApp-v2.10.1-arm64-v8a-release.apk").confidence)
        assertEquals("1.4.2", d("tool_1.4.2_x86_64.tar.gz").normalized)
        assertEquals("3.0.0-beta.2", d("app-3.0.0-beta.2-universal.apk").normalized)
        assertEquals("0.9", d("app-armeabi-v7a-0.9.apk").normalized)
        // La API mínima, la resolución y el códec no son versiones.
        assertEquals("1.2", d("Player-1.2-minapi21-1080p.apk").normalized)
        assertEquals("4.1", d("video-x264-4.1.zip").normalized)
        // Fecha en el nombre.
        val dated = d("backup_20240101.zip")
        assertEquals(VersionKind.DATE, dated.kind)
        assertEquals(Confidence.MEDIUM, dated.confidence)
        // Un solo número suelto: confianza baja.
        assertEquals(Confidence.LOW, d("installer-5.exe").confidence)
        // Sin números: desconocida.
        assertFalse(d("README.pdf").known)
        assertFalse(d("arm64-v8a.apk").known)
        // Firmware tipo MIUI.
        assertEquals(Confidence.LOW, d("miui_V12.0.3.0.TKHMIXM_signed.zip").confidence)
        // Varias versiones posibles en el nombre: confianza media.
        assertEquals(Confidence.MEDIUM, d("plugin-1.2-for-host-3.4.zip").confidence)
        // Rutas en el nombre no confunden.
        assertEquals("2.0", d("../dir/app-2.0.apk").normalized)
    }

    @Test fun laEtiquetaManda() {
        assertEquals("1.5.0", VersionDetector.forAsset("v1.5.0", "app-latest.apk").normalized)
        assertEquals("2.1", VersionDetector.forAsset("latest", "app-2.1.apk").normalized)
        assertFalse(VersionDetector.forAsset(null, "app.apk").known)
    }

    @Test fun arquitecturas() {
        assertEquals("arm64-v8a", Arch.of("app-arm64-v8a.apk"))
        assertEquals("arm64-v8a", Arch.of("tool-aarch64.tar.gz"))
        assertEquals("armeabi-v7a", Arch.of("app-armeabi-v7a.apk"))
        assertEquals("x86_64", Arch.of("app-x86_64.apk"))
        assertEquals("x86_64", Arch.of("tool-amd64.deb"))
        assertEquals("x86", Arch.of("app-x86.apk"))
        assertEquals("universal", Arch.of("app-universal.apk"))
        assertEquals(null, Arch.of("app.apk"))
    }
}
