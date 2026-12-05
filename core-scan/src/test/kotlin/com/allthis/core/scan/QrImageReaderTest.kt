package com.allthis.core.scan

import com.google.zxing.BarcodeFormat
import com.google.zxing.oned.EAN13Writer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Leer códigos desde una imagen (fotos de la galería) con ZXing, sin Android ni red. Datos ficticios. */
class QrImageReaderTest {
    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()

    /** Dibuja el QR dentro de una «foto» mayor, desplazado y con fondo gris claro, como una captura real. */
    private fun photoOf(text: String, module: Int = 6, w: Int = 900, h: Int = 700, ox: Int = 210, oy: Int = 130, invert: Boolean = false): IntArray {
        val q = QrEncoder.encode(text)!!
        val bg = if (invert) black else 0xFFEEEEEE.toInt()
        val dark = if (invert) white else black
        val light = if (invert) black else white
        val px = IntArray(w * h) { bg }
        val quiet = 4
        val side = (q.size + quiet * 2) * module
        for (y in 0 until side) for (x in 0 until side) {
            val mx = x / module - quiet; val my = y / module - quiet
            val on = mx in 0 until q.size && my in 0 until q.size && q[mx, my]
            px[(oy + y) * w + ox + x] = if (on) dark else light
        }
        return px
    }

    @Test fun `lee un QR dentro de una foto mayor y desplazado`() {
        val r = QrImageReader.decode(photoOf("https://example.org/carta"), 900, 700)!!
        assertEquals("https://example.org/carta", r.raw)
        assertEquals(QrKind.URL, r.kind)
        assertEquals("QR", r.format)
    }

    @Test fun `lee Wi-Fi con acentos y detecta el tipo`() {
        val raw = QrPayload.wifi(WifiInfo("Café Prueba", "clave-ficticia", WifiSecurity.WPA, false))!!
        val r = QrImageReader.decode(photoOf(raw), 900, 700)!!
        assertEquals(raw, r.raw)
        assertEquals(QrKind.WIFI, r.kind)
    }

    @Test fun `lee un QR claro sobre fondo oscuro`() {
        val r = QrImageReader.decode(photoOf("Texto de prueba", invert = true), 900, 700)!!
        assertEquals("Texto de prueba", r.raw)
        assertEquals(QrKind.TEXT, r.kind)
    }

    @Test fun `lee un código de barras EAN-13 como producto`() {
        val m = EAN13Writer().encode("4006381333931", BarcodeFormat.EAN_13, 400, 120)
        val w = m.width + 40; val h = m.height + 40
        val px = IntArray(w * h) { white }
        for (y in 0 until m.height) for (x in 0 until m.width) if (m.get(x, y)) px[(y + 20) * w + x + 20] = black
        val r = QrImageReader.decode(px, w, h)!!
        assertEquals("4006381333931", r.raw)
        assertEquals(QrKind.PRODUCT, r.kind)
        assertEquals("EAN", r.format)
    }

    @Test fun `sin código o datos inválidos devuelve null`() {
        assertNull(QrImageReader.decode(IntArray(300 * 200) { 0xFFDDDDDD.toInt() }, 300, 200))
        assertNull(QrImageReader.decode(IntArray(10), 0, 10))
        assertNull(QrImageReader.decode(IntArray(10), 100, 100))
    }
}
