package com.allthis.ios

import com.allthis.ios.data.QrCode
import com.allthis.ios.data.QrPayload
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Test
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** El generador QR propio se comprueba leyendo sus códigos con ZXing (lector de referencia). */
class QrTest {
    private fun decode(m: Array<BooleanArray>): String {
        val scale = 4; val margin = 4
        val n = (m.size + margin * 2) * scale
        val px = ByteArray(n * n) { i ->
            val x = i % n / scale - margin; val y = i / n / scale - margin
            if (y in m.indices && x in m.indices && m[y][x]) 0 else -1
        }
        val src = object : LuminanceSource(n, n) {
            override fun getRow(y: Int, row: ByteArray?): ByteArray = px.copyOfRange(y * n, y * n + n)
            override fun getMatrix(): ByteArray = px
        }
        return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(src)), mapOf(DecodeHintType.CHARACTER_SET to "UTF-8", DecodeHintType.PURE_BARCODE to true)).text
    }

    @Test fun seLeenTodasLasLongitudes() {
        val samples = listOf(
            "A", "https://allthis.app", "Hola, ¿qué tal? Ñandú 😀",
            QrPayload.wifi("Casa Pérez", "clave;segura", "WPA"),
            "x".repeat(150), // versión 7 (información de versión)
            "Lorem ipsum ".repeat(40), // ~480 bytes, varios bloques
            "0123456789".repeat(150), // versión alta
        )
        for (s in samples) {
            val m = QrCode.encode(s)!!
            assertEquals(s, decode(m), "No se lee el QR de ${s.length} caracteres (tamaño ${m.size})")
        }
    }

    @Test fun todasLasVersiones() {
        for (len in listOf(10, 20, 40, 60, 90, 120, 160, 200, 260, 320, 400, 500, 650, 800, 1000, 1300, 1600, 2000)) {
            val s = (0 until len).map { 'a' + it % 26 }.joinToString("")
            val m = QrCode.encode(s)!!
            assertEquals(s, decode(m), "Falla con $len bytes (tamaño ${m.size})")
        }
        assertNull(QrCode.encode("x".repeat(3000)))
    }

    @Test fun entiendeLoLeido() {
        val w = QrPayload.parse(QrPayload.wifi("Casa Pérez", "clave;segura"))
        assertEquals("Wi-Fi", w.kind); assertEquals("Casa Pérez", w.title); assertEquals("clave;segura", w.secret)
        val web = QrPayload.parse("http://ejemplo.com/a?b=1")
        assertEquals("Web", web.kind); assertEquals("ejemplo.com", web.title)
        assertEquals("No es una conexión segura (http)", web.details.last().second)
        assertEquals("Contacto", QrPayload.parse(QrPayload.contact("Ana", "+34600", "a@b.es")).kind)
        assertEquals("EAN-13", QrPayload.parse("8410000000000").details.single().second)
        assertEquals("mailto:a@b.es?subject=Hola%20t%C3%BA", QrPayload.email("a@b.es", "Hola tú", ""))
    }
}

class QrScreensTest {
    @get:org.junit.Rule val rule = androidx.compose.ui.test.junit4.createComposeRule()

    @org.junit.Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-qr").toFile().path)
        com.allthis.ios.data.QrDevice.toScan = null; com.allthis.ios.data.QrDevice.sharedImage = null
        com.allthis.ios.data.Clipboard.text = null; com.allthis.ios.data.Links.opened = null
    }

    @Test fun crearWifiYGuardar() {
        val store = com.allthis.ios.data.Store()
        rule.setContent { AllThisIosApp(store, Screen.QrGen) }
        rule.onNodeWithText("Wi-Fi").performClick()
        rule.onNodeWithTag("qr-campo-0").performTextInput("Casa")
        rule.onNodeWithTag("qr-campo-1").performTextInput("secreta1")
        rule.waitForIdle()
        rule.onNodeWithTag("qr").assertExists()
        rule.onNodeWithText("Compartir imagen").performClick()
        kotlin.test.assertTrue(com.allthis.ios.data.QrDevice.sharedImage!!.endsWith(".png"))
        rule.onNodeWithTag("guardar-qr").performClick()
        rule.waitForIdle()
        assertEquals("WIFI:T:WPA;S:Casa;P:secreta1;;", com.allthis.ios.data.Store().data.value.qr.single().text)
    }

    @Test fun leerMuestraAntesDeAbrir() {
        com.allthis.ios.data.QrDevice.toScan = "WIFI:T:WPA;S:Bar;P:abc123;;"
        val store = com.allthis.ios.data.Store()
        rule.setContent { AllThisIosApp(store, Screen.QrRead) }
        rule.onNodeWithTag("escanear").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Contraseña: ••••••••").assertExists()
        rule.onNodeWithText("Mostrar").performClick()
        rule.onNodeWithText("Contraseña: abc123").assertExists()
        rule.onNodeWithTag("copiar-qr").performClick()
        assertEquals("abc123", com.allthis.ios.data.Clipboard.text)
        com.allthis.ios.data.QrDevice.toScan = "https://ejemplo.com/x"
        rule.onNodeWithTag("desde-foto").performClick()
        rule.waitForIdle()
        kotlin.test.assertNull(com.allthis.ios.data.Links.opened) // nada se abre solo
        rule.onNodeWithTag("abrir-qr").performClick()
        assertEquals("https://ejemplo.com/x", com.allthis.ios.data.Links.opened)
        assertEquals(2, com.allthis.ios.data.Store().data.value.qr.size)
    }

    @Test fun sinCamaraAvisa() {
        rule.setContent { AllThisIosApp(com.allthis.ios.data.Store(), Screen.QrRead) }
        rule.onNodeWithTag("escanear").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("mensaje-qr").assertExists()
    }
}
