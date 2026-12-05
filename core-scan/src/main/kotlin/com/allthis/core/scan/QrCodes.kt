package com.allthis.core.scan

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

// =====================================================================================================
// NODE-QRG · Generar códigos QR (A2). Todo se hace en el móvil, sin conexión.
// Formatos estándar que entienden las cámaras de Android e iPhone: WIFI:, vCard 3.0, VEVENT, mailto:, tel:, SMSTO:.
// =====================================================================================================

enum class WifiSecurity(val key: String, val label: String) {
    WPA("WPA", "WPA / WPA2 / WPA3"),
    WEP("WEP", "WEP (antigua)"),
    NONE("nopass", "Sin contraseña"),
}

data class WifiInfo(val ssid: String, val password: String = "", val security: WifiSecurity = WifiSecurity.WPA, val hidden: Boolean = false)

data class ContactInfo(val name: String, val phone: String = "", val email: String = "", val organization: String = "", val note: String = "")

data class EventInfo(val title: String, val start: LocalDateTime, val end: LocalDateTime? = null, val location: String = "", val allDay: Boolean = false)

/** Construye el texto de cada tipo de código. Devuelve null si faltan datos imprescindibles. */
object QrPayload {
    fun text(t: String): String? = t.takeIf { it.isNotBlank() }

    /** Solo enlaces web: si falta el esquema se añade https://. Otros esquemas (javascript:, intent:…) no se aceptan. */
    fun url(input: String): String? {
        val t = input.trim()
        if (t.isEmpty() || t.any { it.isWhitespace() }) return null
        val lower = t.lowercase()
        val full = when {
            lower.startsWith("https://") || lower.startsWith("http://") -> t
            "://" in t || lower.startsWith("javascript:") || lower.startsWith("intent:") || lower.startsWith("data:") -> return null
            else -> "https://$t"
        }
        val host = full.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        return full.takeIf { host.contains('.') && !host.startsWith('.') && !host.endsWith('.') }
    }

    fun wifi(w: WifiInfo): String? {
        if (w.ssid.isBlank()) return null
        if (w.security != WifiSecurity.NONE && w.password.isEmpty()) return null
        return buildString {
            append("WIFI:T:").append(w.security.key).append(';')
            append("S:").append(escWifi(w.ssid)).append(';')
            if (w.security != WifiSecurity.NONE) append("P:").append(escWifi(w.password)).append(';')
            if (w.hidden) append("H:true;")
            append(';')
        }
    }

    fun contact(c: ContactInfo): String? {
        if (c.name.isBlank() && c.phone.isBlank() && c.email.isBlank()) return null
        return buildString {
            append("BEGIN:VCARD\nVERSION:3.0\n")
            append("N:").append(escVcard(c.name.trim())).append(";;;;\n")
            append("FN:").append(escVcard(c.name.trim())).append('\n')
            if (c.organization.isNotBlank()) append("ORG:").append(escVcard(c.organization.trim())).append('\n')
            if (c.phone.isNotBlank()) append("TEL:").append(cleanPhone(c.phone)).append('\n')
            if (c.email.isNotBlank()) append("EMAIL:").append(c.email.trim()).append('\n')
            if (c.note.isNotBlank()) append("NOTE:").append(escVcard(c.note.trim())).append('\n')
            append("END:VCARD")
        }
    }

    fun email(to: String, subject: String = "", body: String = ""): String? {
        val addr = to.trim()
        if (!EMAIL.matches(addr)) return null
        val q = listOfNotNull(subject.takeIf { it.isNotBlank() }?.let { "subject=" + enc(it) }, body.takeIf { it.isNotBlank() }?.let { "body=" + enc(it) })
        return "mailto:$addr" + if (q.isEmpty()) "" else "?" + q.joinToString("&")
    }

    fun phone(number: String): String? = cleanPhone(number).takeIf { it.count(Char::isDigit) >= 3 }?.let { "tel:$it" }

    fun sms(number: String, body: String = ""): String? = cleanPhone(number).takeIf { it.count(Char::isDigit) >= 3 }?.let { "SMSTO:$it:$body" }

    fun event(e: EventInfo): String? {
        if (e.title.isBlank()) return null
        if (e.end != null && e.end.isBefore(e.start)) return null
        val day = DateTimeFormatter.ofPattern("yyyyMMdd")
        val time = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
        return buildString {
            append("BEGIN:VEVENT\n")
            append("SUMMARY:").append(escVcard(e.title.trim())).append('\n')
            if (e.allDay) {
                append("DTSTART;VALUE=DATE:").append(e.start.format(day)).append('\n')
                append("DTEND;VALUE=DATE:").append((e.end ?: e.start).toLocalDate().plusDays(1).format(day)).append('\n')
            } else {
                append("DTSTART:").append(e.start.format(time)).append('\n')
                e.end?.let { append("DTEND:").append(it.format(time)).append('\n') }
            }
            if (e.location.isNotBlank()) append("LOCATION:").append(escVcard(e.location.trim())).append('\n')
            append("END:VEVENT")
        }
    }

    private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    private fun cleanPhone(s: String) = s.trim().filterIndexed { i, c -> c.isDigit() || (c == '+' && i == 0) }
    internal fun escWifi(s: String) = buildString { s.forEach { c -> if (c in "\\;,:\"") append('\\'); append(c) } }
    private fun escVcard(s: String) = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\n", "\\n")
}

/** Interpreta el texto de un código ya leído o guardado. Solo lee: nunca ejecuta nada. */
object QrParse {
    fun kindOf(raw: String): QrKind {
        val t = raw.trim()
        val u = t.uppercase()
        return when {
            u.startsWith("WIFI:") -> QrKind.WIFI
            u.startsWith("BEGIN:VCARD") || u.startsWith("MECARD:") -> QrKind.CONTACT
            u.startsWith("BEGIN:VEVENT") || u.startsWith("BEGIN:VCALENDAR") -> QrKind.EVENT
            u.startsWith("MAILTO:") || u.startsWith("MATMSG:") -> QrKind.EMAIL
            u.startsWith("TEL:") -> QrKind.PHONE
            u.startsWith("SMSTO:") || u.startsWith("SMS:") -> QrKind.SMS
            u.startsWith("GEO:") -> QrKind.GEO
            t.matches(Regex("(?i)^https?://\\S+$")) -> QrKind.URL
            t.matches(Regex("^\\d{8,14}$")) -> QrKind.PRODUCT
            else -> QrKind.TEXT
        }
    }

    /** Campos de un código Wi-Fi (WIFI:T:WPA;S:red;P:clave;;), con los caracteres escapados resueltos. */
    fun wifi(raw: String): WifiInfo? {
        val t = raw.trim()
        if (!t.uppercase().startsWith("WIFI:")) return null
        val fields = mutableMapOf<String, String>()
        val cur = StringBuilder()
        var i = 5
        fun flush() {
            val f = cur.toString(); cur.clear()
            val colon = firstUnescaped(f, ':')
            if (colon > 0) fields[f.substring(0, colon).uppercase()] = unescape(f.substring(colon + 1))
        }
        while (i < t.length) {
            val c = t[i]
            if (c == '\\' && i + 1 < t.length) { cur.append(c).append(t[i + 1]); i += 2; continue }
            if (c == ';') flush() else cur.append(c)
            i++
        }
        if (cur.isNotEmpty()) flush()
        val ssid = fields["S"]?.takeIf { it.isNotEmpty() } ?: return null
        val sec = when (fields["T"]?.uppercase()) {
            null, "", "NOPASS" -> if (fields["P"].isNullOrEmpty()) WifiSecurity.NONE else WifiSecurity.WPA
            "WEP" -> WifiSecurity.WEP
            else -> WifiSecurity.WPA
        }
        return WifiInfo(ssid, fields["P"].orEmpty(), sec, fields["H"].equals("true", ignoreCase = true))
    }

    /** Texto legible para listas e historial. Las contraseñas Wi-Fi se ocultan salvo que se pida verlas. */
    fun preview(raw: String, kind: QrKind = kindOf(raw), reveal: Boolean = false): String = when (kind) {
        QrKind.WIFI -> wifi(raw)?.let { w ->
            "Red «${w.ssid}»" + when {
                w.security == WifiSecurity.NONE -> " · sin contraseña"
                reveal -> " · contraseña: ${w.password}"
                else -> " · contraseña oculta"
            }
        } ?: raw
        QrKind.CONTACT -> Regex("(?m)^FN:(.*)$").find(raw)?.groupValues?.get(1)?.let { "Contacto: " + it.replace("\\,", ",").replace("\\;", ";") }
            ?: Regex("(?i)MECARD:N:([^;]*)").find(raw)?.groupValues?.get(1)?.let { "Contacto: $it" } ?: raw
        QrKind.EVENT -> Regex("(?m)^SUMMARY:(.*)$").find(raw)?.groupValues?.get(1)?.let { "Evento: " + it.replace("\\,", ",") } ?: raw
        else -> raw.trim()
    }

    /** ¿El contenido es secreto (contraseña Wi-Fi)? Se usa para ocultarlo y no compartirlo por descuido. */
    fun hasSecret(raw: String): Boolean = wifi(raw)?.let { it.security != WifiSecurity.NONE && it.password.isNotEmpty() } == true

    private fun firstUnescaped(s: String, ch: Char): Int {
        var i = 0
        while (i < s.length) { if (s[i] == '\\') { i += 2; continue }; if (s[i] == ch) return i; i++ }
        return -1
    }
    private fun unescape(s: String) = buildString {
        var i = 0
        while (i < s.length) { if (s[i] == '\\' && i + 1 < s.length) { append(s[i + 1]); i += 2 } else { append(s[i]); i++ } }
    }
}

/** Matriz de módulos de un QR (true = oscuro), sin margen. */
class QrMatrix(val size: Int, private val bits: BooleanArray) {
    operator fun get(x: Int, y: Int): Boolean = bits[y * size + x]
}

object QrEncoder {
    /** Límite prudente: con más texto el código sale tan denso que muchas cámaras no lo leen. */
    const val MAX_CHARS = 1_000

    fun encode(text: String): QrMatrix? {
        if (text.isEmpty() || text.length > MAX_CHARS) return null
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 0,
        )
        val m = runCatching { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints) }.getOrNull() ?: return null
        val n = m.width
        return QrMatrix(n, BooleanArray(n * n) { m.get(it % n, it / n) })
    }

    /** Imagen para compartir o guardar: negro sobre blanco y margen de 4 módulos, como pide la norma. */
    fun toBitmap(q: QrMatrix, module: Int = 16, quiet: Int = 4): Bitmap {
        val side = (q.size + quiet * 2) * module
        val px = IntArray(side * side) { Color.WHITE }
        for (y in 0 until q.size) for (x in 0 until q.size) if (q[x, y]) {
            val ox = (x + quiet) * module; val oy = (y + quiet) * module
            for (dy in 0 until module) { val row = (oy + dy) * side + ox; for (dx in 0 until module) px[row + dx] = Color.BLACK }
        }
        return Bitmap.createBitmap(px, side, side, Bitmap.Config.ARGB_8888)
    }
}
