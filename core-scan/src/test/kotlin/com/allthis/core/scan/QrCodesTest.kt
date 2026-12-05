package com.allthis.core.scan

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class QrCodesTest {
    /** Codifica y vuelve a leer con el lector de ZXing: lo que se genera se puede escanear. */
    private fun roundTrip(text: String): String {
        val q = QrEncoder.encode(text)!!
        val module = 4; val quiet = 4
        val side = (q.size + quiet * 2) * module
        val px = IntArray(side * side) { -1 }
        for (y in 0 until side) for (x in 0 until side) {
            val mx = x / module - quiet; val my = y / module - quiet
            if (mx in 0 until q.size && my in 0 until q.size && q[mx, my]) px[y * side + x] = 0xFF000000.toInt()
        }
        val bmp = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(side, side, px)))
        return QRCodeReader().decode(bmp, mapOf(DecodeHintType.CHARACTER_SET to "UTF-8", DecodeHintType.PURE_BARCODE to true)).text
    }

    @Test fun `el QR generado se vuelve a leer igual, con acentos y eñes`() {
        for (t in listOf("Hola", "https://example.org/a?b=c", "Contraseña: año 2027 · ñandú", QrPayload.wifi(WifiInfo("Casa;1", "cl:a\\ve"))!!)) {
            assertEquals(t, roundTrip(t))
        }
    }

    @Test fun `texto vacío o demasiado largo no se codifica`() {
        assertNull(QrEncoder.encode(""))
        assertNull(QrEncoder.encode("x".repeat(QrEncoder.MAX_CHARS + 1)))
    }

    @Test fun `wifi escapa los caracteres especiales y se puede leer de vuelta`() {
        val raw = QrPayload.wifi(WifiInfo("Mi;Red", "a\"b:c,d\\e", WifiSecurity.WPA, hidden = true))!!
        assertEquals("WIFI:T:WPA;S:Mi\\;Red;P:a\\\"b\\:c\\,d\\\\e;H:true;;", raw)
        val w = QrParse.wifi(raw)!!
        assertEquals("Mi;Red", w.ssid); assertEquals("a\"b:c,d\\e", w.password); assertTrue(w.hidden); assertEquals(WifiSecurity.WPA, w.security)
    }

    @Test fun `wifi sin contraseña y datos incompletos`() {
        assertEquals("WIFI:T:nopass;S:Bar;;", QrPayload.wifi(WifiInfo("Bar", "ignorada", WifiSecurity.NONE)))
        assertNull(QrPayload.wifi(WifiInfo("", "x")))
        assertNull(QrPayload.wifi(WifiInfo("Red", "", WifiSecurity.WPA)))
        assertEquals(WifiSecurity.NONE, QrParse.wifi("WIFI:S:Bar;;")!!.security)
    }

    @Test fun `la contraseña wifi no se muestra salvo que se pida`() {
        val raw = QrPayload.wifi(WifiInfo("Casa", "secreta"))!!
        assertFalse(QrParse.preview(raw).contains("secreta"))
        assertTrue(QrParse.preview(raw, reveal = true).contains("secreta"))
        assertTrue(QrParse.hasSecret(raw))
        assertFalse(QrParse.hasSecret("https://example.org"))
    }

    @Test fun `enlaces web solo http y https`() {
        assertEquals("https://example.org", QrPayload.url("example.org"))
        assertEquals("http://example.org/x", QrPayload.url(" http://example.org/x "))
        assertNull(QrPayload.url("javascript:alert(1)"))
        assertNull(QrPayload.url("intent://x#Intent;end"))
        assertNull(QrPayload.url("ftp://example.org"))
        assertNull(QrPayload.url("no es un enlace"))
        assertNull(QrPayload.url("localhost"))
    }

    @Test fun `contacto en vCard con escapes`() {
        val v = QrPayload.contact(ContactInfo("Ana, López", "+34 600 11 22 33", "ana@example.org", "Taller; S.L."))!!
        assertTrue(v.startsWith("BEGIN:VCARD\nVERSION:3.0\n"))
        assertTrue(v.contains("FN:Ana\\, López\n")); assertTrue(v.contains("TEL:+34600112233\n")); assertTrue(v.contains("ORG:Taller\\; S.L.\n"))
        assertEquals("Contacto: Ana, López", QrParse.preview(v))
        assertNull(QrPayload.contact(ContactInfo("")))
    }

    @Test fun `correo, teléfono y SMS`() {
        assertEquals("mailto:a@example.org?subject=Hola%20y%20adi%C3%B3s", QrPayload.email("a@example.org", "Hola y adiós"))
        assertNull(QrPayload.email("no-es-correo"))
        assertEquals("tel:+34600112233", QrPayload.phone("+34 600-11-22-33"))
        assertEquals("SMSTO:600112233:Llego tarde", QrPayload.sms("600 11 22 33", "Llego tarde"))
        assertNull(QrPayload.phone("12"))
    }

    @Test fun `evento con hora y de día completo`() {
        val e = QrPayload.event(EventInfo("Cena", LocalDateTime.of(2027, 1, 9, 21, 0), LocalDateTime.of(2027, 1, 9, 23, 30), "Casa"))!!
        assertTrue(e.contains("DTSTART:20270109T210000\n")); assertTrue(e.contains("DTEND:20270109T233000\n")); assertTrue(e.contains("LOCATION:Casa\n"))
        val d = QrPayload.event(EventInfo("Vacaciones", LocalDateTime.of(2027, 8, 1, 0, 0), LocalDateTime.of(2027, 8, 3, 0, 0), allDay = true))!!
        assertTrue(d.contains("DTSTART;VALUE=DATE:20270801\n")); assertTrue(d.contains("DTEND;VALUE=DATE:20270804\n"))
        assertNull(QrPayload.event(EventInfo("Mal", LocalDateTime.of(2027, 1, 9, 21, 0), LocalDateTime.of(2027, 1, 9, 20, 0))))
        assertEquals("Evento: Cena", QrParse.preview(e))
    }

    @Test fun `tipo detectado a partir del texto`() {
        assertEquals(QrKind.WIFI, QrParse.kindOf("WIFI:S:x;;"))
        assertEquals(QrKind.URL, QrParse.kindOf("https://example.org"))
        assertEquals(QrKind.PRODUCT, QrParse.kindOf("8410000000000"))
        assertEquals(QrKind.PHONE, QrParse.kindOf("tel:600"))
        assertEquals(QrKind.TEXT, QrParse.kindOf("hola"))
    }
}
