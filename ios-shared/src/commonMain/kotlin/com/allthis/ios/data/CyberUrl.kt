package com.allthis.ios.data

/** Punycode (RFC 3492) sobre puntos de código Unicode. */
object Punycode {
    private const val BASE = 36
    private const val TMIN = 1
    private const val TMAX = 26
    private const val SKEW = 38
    private const val DAMP = 700
    private const val INITIAL_BIAS = 72
    private const val INITIAL_N = 128

    private fun adapt(deltaIn: Long, numPoints: Int, first: Boolean): Int {
        var delta = if (first) deltaIn / DAMP else deltaIn / 2
        delta += delta / numPoints
        var k = 0
        while (delta > ((BASE - TMIN) * TMAX) / 2) { delta /= (BASE - TMIN); k += BASE }
        return (k + (BASE - TMIN + 1) * delta / (delta + SKEW)).toInt()
    }

    private fun digit(d: Int): Char = if (d < 26) 'a' + d else '0' + (d - 26)

    private fun value(c: Char): Int = when (c) {
        in 'a'..'z' -> c - 'a'
        in 'A'..'Z' -> c - 'A'
        in '0'..'9' -> c - '0' + 26
        else -> -1
    }

    private fun threshold(k: Int, bias: Int) = when {
        k <= bias -> TMIN
        k >= bias + TMAX -> TMAX
        else -> k - bias
    }

    /** Codifica una etiqueta (sin el prefijo «xn--»). Devuelve null si se desborda. */
    fun encode(input: String): String? {
        val cps = codePoints(input)
        val out = StringBuilder()
        cps.filter { it < 0x80 }.forEach { out.append(it.toChar()) }
        val b = out.length
        var h = b
        if (b > 0) out.append('-')
        var n = INITIAL_N
        var delta = 0L
        var bias = INITIAL_BIAS
        while (h < cps.size) {
            val m = cps.filter { it >= n }.min()
            delta += (m - n).toLong() * (h + 1)
            if (delta > Int.MAX_VALUE) return null
            n = m
            for (c in cps) {
                if (c < n) { delta++; if (delta > Int.MAX_VALUE) return null }
                if (c == n) {
                    var q = delta
                    var k = BASE
                    while (true) {
                        val t = threshold(k, bias)
                        if (q < t) break
                        out.append(digit((t + (q - t) % (BASE - t)).toInt()))
                        q = (q - t) / (BASE - t)
                        k += BASE
                    }
                    out.append(digit(q.toInt()))
                    bias = adapt(delta, h + 1, h == b)
                    delta = 0
                    h++
                }
            }
            delta++
            n++
        }
        return out.toString()
    }

    /** Decodifica una etiqueta (sin «xn--»). Devuelve null si no es punycode válido. */
    fun decode(input: String): String? {
        val d = input.lastIndexOf('-')
        val out = ArrayList<Int>()
        if (d > 0) {
            for (i in 0 until d) { val c = input[i]; if (c.code >= 0x80) return null; out += c.code }
        }
        var pos = if (d > 0) d + 1 else 0
        var n = INITIAL_N
        var i = 0L
        var bias = INITIAL_BIAS
        while (pos < input.length) {
            val oldI = i
            var w = 1L
            var k = BASE
            while (true) {
                if (pos >= input.length) return null
                val dg = value(input[pos++])
                if (dg < 0) return null
                i += dg * w
                if (i > Int.MAX_VALUE) return null
                val t = threshold(k, bias)
                if (dg < t) break
                w *= (BASE - t)
                if (w > Int.MAX_VALUE) return null
                k += BASE
            }
            val len = out.size + 1
            bias = adapt(i - oldI, len, oldI == 0L)
            n += (i / len).toInt()
            if (n > 0x10FFFF || n in 0xD800..0xDFFF) return null
            i %= len
            out.add(i.toInt(), n)
            i++
        }
        return fromCodePoints(out)
    }

    internal fun codePoints(s: String): List<Int> {
        val out = ArrayList<Int>(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate()) {
                out += ((c.code - 0xD800) shl 10) + (s[i + 1].code - 0xDC00) + 0x10000
                i += 2
            } else { out += c.code; i++ }
        }
        return out
    }

    internal fun fromCodePoints(cps: List<Int>): String = buildString {
        for (cp in cps) {
            if (cp >= 0x10000) {
                val v = cp - 0x10000
                append((0xD800 + (v shr 10)).toChar()); append((0xDC00 + (v and 0x3FF)).toChar())
            } else append(cp.toChar())
        }
    }
}

/**
 * Dominios internacionales (IDNA) como `java.net.IDN` con ALLOW_UNASSIGNED: etiquetas Unicode ↔ «xn--…».
 * La preparación de nombres es simplificada: minúsculas, quitar los caracteres que se ignoran y rechazar los prohibidos
 * (controles, espacios, privados, dirección del texto). No aplica la normalización NFKC completa.
 */
object Idn {
    private const val ACE = "xn--"
    private val DOTS = charArrayOf('.', '。', '．', '｡')

    private fun ignored(cp: Int) = cp == 0xAD || cp == 0x34F || cp == 0x1806 || cp in 0x180B..0x180D || cp in 0x200B..0x200D || cp == 0x2060 || cp in 0xFE00..0xFE0F || cp == 0xFEFF

    private fun prohibited(cp: Int) = cp < 0x20 || cp in 0x7F..0xA0 || cp == 0x1680 || cp in 0x2000..0x200A || cp in 0x200E..0x200F ||
        cp in 0x2028..0x202F || cp == 0x205F || cp in 0x2066..0x206F || cp == 0x3000 || cp in 0xD800..0xDFFF || cp in 0xE000..0xF8FF ||
        cp in 0xFFF9..0xFFFF || cp >= 0xF0000 || cp == 0x340 || cp == 0x341

    private fun labels(host: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        for (c in host) if (c in DOTS) { out += sb.toString(); sb.clear() } else sb.append(c)
        out += sb.toString()
        return out
    }

    private fun labelToAscii(label: String): String? {
        var l = label
        if (l.any { it.code >= 0x80 }) {
            // Plegado de mayúsculas de IDNA2003: «ß» → «ss» y sigma final «ς» → «σ».
            val cps = Punycode.codePoints(l.lowercase()).filterNot(::ignored)
                .flatMap { when (it) { 0xDF -> listOf(0x73, 0x73); 0x3C2 -> listOf(0x3C3); else -> listOf(it) } }
            if (cps.any(::prohibited)) return null
            l = Punycode.fromCodePoints(cps)
        }
        if (l.any { it.code >= 0x80 }) {
            if (l.startsWith(ACE, ignoreCase = true)) return null
            l = ACE + (Punycode.encode(l) ?: return null)
        }
        if (l.length > 63) return null
        return l
    }

    /** Forma ASCII; null si el nombre no es válido (como la excepción de `IDN.toASCII`). */
    fun toAscii(host: String): String? {
        val parts = labels(host)
        return parts.mapIndexed { i, l ->
            // Una etiqueta vacía solo se admite al final (el punto final de un FQDN).
            if (l.isEmpty()) { if (i == parts.lastIndex) "" else return null } else labelToAscii(l) ?: return null
        }.joinToString(".")
    }

    /** Forma Unicode legible; como `IDN.toUnicode`, si una etiqueta no se puede decodificar se deja como estaba. */
    fun toUnicode(host: String): String = labels(host).joinToString(".") { label ->
        if (!label.startsWith(ACE, ignoreCase = true) || label.any { it.code >= 0x80 }) return@joinToString label
        val decoded = Punycode.decode(label.substring(ACE.length)) ?: return@joinToString label
        if (labelToAscii(decoded)?.equals(label, ignoreCase = true) == true) decoded else label
    }
}

/** Decodificador de «%XX» en UTF-8 y «+» como espacio (como `URLDecoder`). Lanza si un «%» está mal formado. */
object PercentDecoder {
    fun decode(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '+' -> { sb.append(' '); i++ }
                c == '%' -> {
                    val bytes = ArrayList<Byte>()
                    while (i < s.length && s[i] == '%') {
                        require(i + 2 < s.length) { "«%» incompleto" }
                        val v = s.substring(i + 1, i + 3).toIntOrNull(16)
                        require(v != null && v >= 0) { "«%» no válido" }
                        bytes += v.toByte()
                        i += 3
                    }
                    sb.append(bytes.toByteArray().decodeToString())
                }
                else -> { sb.append(c); i++ }
            }
        }
        return sb.toString()
    }
}

enum class AddressClass(val label: String) {
    PRIVATE("Red privada"),
    ULA_V6("IPv6 local única (fc00::/7)"),
    LOOPBACK("Este mismo teléfono (loopback)"),
    LINK_LOCAL("Enlace local (169.254/16 o fe80::/10)"),
    CGNAT("CGNAT del operador (100.64/10)"),
    UNSPECIFIED("Sin especificar (0.0.0.0/8 o ::)"),
    MULTICAST("Multidifusión"),
    RESERVED("Reservada"),
    PUBLIC("Pública (Internet)"),
    INVALID("No es una IP válida"),
}

/** Literales IP sin DNS: IPv4 estricta «a.b.c.d» e IPv6 (4 o 16 bytes). */
object IpLiteral {
    /** Literal estricto: 4 números de 0 a 255, sin ceros a la izquierda ni formas octales/hexadecimales/abreviadas. */
    fun parseV4(text: String): Int? {
        val parts = text.trim().split('.')
        if (parts.size != 4) return null
        var v = 0
        for (p in parts) {
            if (p.isEmpty() || p.length > 3 || !p.all { it in '0'..'9' }) return null
            if (p.length > 1 && p[0] == '0') return null
            val n = p.toInt()
            if (n > 255) return null
            v = (v shl 8) or n
        }
        return v
    }

    fun parseV6(text: String): ByteArray? {
        val t = text.substringBefore('%')
        if (t.isEmpty() || t.count { it == ':' } < 2) return null
        val dbl = t.indexOf("::")
        if (dbl >= 0 && t.indexOf("::", dbl + 1) >= 0) return null
        fun groups(s: String): List<Int>? {
            if (s.isEmpty()) return emptyList()
            val out = ArrayList<Int>()
            val ps = s.split(':')
            for ((idx, p) in ps.withIndex()) {
                if (idx == ps.lastIndex && '.' in p) {
                    val v4 = parseV4(p) ?: return null
                    out += (v4 ushr 16) and 0xFFFF; out += v4 and 0xFFFF
                } else {
                    if (p.isEmpty() || p.length > 4 || !p.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
                    out += p.toInt(16)
                }
            }
            return out
        }
        val words: List<Int> = if (dbl >= 0) {
            val head = groups(t.substring(0, dbl)) ?: return null
            val tail = groups(t.substring(dbl + 2)) ?: return null
            if (head.size + tail.size > 7) return null
            head + List(8 - head.size - tail.size) { 0 } + tail
        } else {
            groups(t)?.takeIf { it.size == 8 } ?: return null
        }
        return ByteArray(16) { i -> (words[i / 2] ushr (if (i % 2 == 0) 8 else 0)).toByte() }
    }

    /** Convierte un literal (IPv4 estricta o IPv6 entre corchetes o no) sin consultar DNS: 4 o 16 bytes. */
    fun parse(text: String): ByteArray? {
        val t = text.trim().removePrefix("[").removeSuffix("]")
        if (t.isEmpty() || t.length > 64) return null
        parseV4(t)?.let { v -> return byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte()) }
        if (':' !in t || t.any { !(it.isLetterOrDigit() || it == ':' || it == '.' || it == '%') }) return null
        val b = parseV6(t) ?: return null
        // Como InetAddress en Android: «::ffff:a.b.c.d» se convierte en IPv4 y no cuenta como literal IPv6.
        if (b.take(10).all { it.toInt() == 0 } && (b[10].toInt() and 255) == 255 && (b[11].toInt() and 255) == 255) return null
        return b
    }

    fun classifyV4(v: Int): AddressClass {
        val a = (v ushr 24) and 255
        val b = (v ushr 16) and 255
        return when {
            a == 0 -> AddressClass.UNSPECIFIED
            a == 10 -> AddressClass.PRIVATE
            a == 127 -> AddressClass.LOOPBACK
            a == 169 && b == 254 -> AddressClass.LINK_LOCAL
            a == 172 && b in 16..31 -> AddressClass.PRIVATE
            a == 192 && b == 168 -> AddressClass.PRIVATE
            a == 100 && b in 64..127 -> AddressClass.CGNAT
            a in 224..239 -> AddressClass.MULTICAST
            a >= 240 -> AddressClass.RESERVED
            else -> AddressClass.PUBLIC
        }
    }

    fun classify(b: ByteArray): AddressClass {
        if (b.size == 4) return classifyV4(((b[0].toInt() and 255) shl 24) or ((b[1].toInt() and 255) shl 16) or ((b[2].toInt() and 255) shl 8) or (b[3].toInt() and 255))
        if (b.size != 16) return AddressClass.INVALID
        val first = b[0].toInt() and 255
        val second = b[1].toInt() and 255
        return when {
            b.all { it.toInt() == 0 } -> AddressClass.UNSPECIFIED
            b.take(15).all { it.toInt() == 0 } && b[15].toInt() == 1 -> AddressClass.LOOPBACK
            first == 0xFE && (second and 0xC0) == 0x80 -> AddressClass.LINK_LOCAL
            first == 0xFF -> AddressClass.MULTICAST
            (first and 0xFE) == 0xFC -> AddressClass.ULA_V6
            else -> AddressClass.PUBLIC
        }
    }
}

data class UrlWarning(val title: String, val detail: String, val severity: Severity)

data class UrlReport(
    val input: String,
    val scheme: String?,
    /** Servidor tal cual aparece (Unicode si venía en Unicode). */
    val host: String?,
    /** Forma ASCII/punycode («xn--…»), la que usa de verdad el navegador. */
    val asciiHost: String?,
    /** Forma Unicode legible del servidor. */
    val unicodeHost: String?,
    /** Dominio registrado aproximado (las dos últimas etiquetas; tres con «co.uk», «com.es»…). */
    val registeredDomain: String?,
    val port: Int?,
    val path: String,
    val length: Int,
    val warnings: List<UrlWarning>,
) {
    val maxSeverity: Severity get() = warnings.maxByOrNull { it.severity.rank }?.severity ?: Severity.INFO
}

/**
 * Inspección estática de una URL o texto (pegado o de un QR). NUNCA abre la URL ni consulta DNS: solo analiza el texto.
 * Mismos avisos y gravedades que el inspector de Android.
 */
object UrlInspector {
    const val MAX_TEXT_LENGTH = 8_192

    private val shorteners = setOf(
        "bit.ly", "t.co", "tinyurl.com", "goo.gl", "ow.ly", "is.gd", "buff.ly", "rebrand.ly", "cutt.ly", "shorturl.at", "lnkd.in",
        "t.ly", "rb.gy", "s.id", "tiny.cc", "v.gd", "bl.ink", "short.io", "qrco.de", "urlz.fr", "shorturl.com", "trib.al", "dlvr.it",
        "linktr.ee", "x.gd", "u.to", "amzn.to", "youtu.be", "wa.me", "forms.gle", "maps.app.goo.gl", "l.facebook.com", "lm.facebook.com",
        "l.instagram.com", "out.reddit.com", "href.li", "click.redditmail.com",
    )
    private val redirectParams = setOf("url", "u", "redirect", "redirect_uri", "redirect_url", "redir", "next", "target", "dest", "destination", "continue", "return", "returnurl", "goto", "link", "out", "to")
    private val normalPorts = mapOf("http" to 80, "https" to 443)
    private val twoLevelSuffixes = setOf("co.uk", "org.uk", "ac.uk", "gov.uk", "com.es", "org.es", "nom.es", "gob.es", "edu.es", "com.br", "com.ar", "com.mx", "co.jp", "com.au", "co.nz", "co.za", "com.tr", "com.cn")
    private val dangerousSchemes = setOf("javascript", "data", "vbscript", "file", "blob", "intent", "content")

    fun inspect(raw: String): UrlReport {
        val text = raw.trim().take(MAX_TEXT_LENGTH)
        val w = ArrayList<UrlWarning>()
        if (raw.length > MAX_TEXT_LENGTH) w += UrlWarning("Texto recortado", "Se analizan solo los primeros $MAX_TEXT_LENGTH caracteres.", Severity.INFO)
        if (text.any { it.isWhitespace() }) w += UrlWarning("Contiene espacios o saltos de línea", "Una URL real no lleva espacios: puede ser un texto con varias cosas o un intento de engaño.", Severity.LOW)
        if (text.any { it in INVISIBLE }) w += UrlWarning("Caracteres invisibles", "Hay caracteres de control o de dirección del texto (RTL) que pueden ocultar la URL real.", Severity.HIGH)

        val schemeMatch = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):").find(text)
        val scheme = schemeMatch?.groupValues?.get(1)?.lowercase()
        when {
            scheme == null -> w += UrlWarning("Sin esquema", "No empieza por https:// ni http://; se analiza como si fuera https.", Severity.INFO)
            scheme in dangerousSchemes -> w += UrlWarning("Esquema peligroso: $scheme:", "Este tipo de enlace puede ejecutar código o abrir archivos del dispositivo. No lo abras.", Severity.HIGH)
            scheme == "http" -> w += UrlWarning("Sin cifrar (http)", "Lo que envíes se puede leer o modificar por el camino. Prefiere https.", Severity.MEDIUM)
            scheme !in setOf("https", "http") -> w += UrlWarning("Esquema poco habitual: $scheme:", "No es una página web normal; abrirá otra app o hará otra acción.", Severity.LOW)
        }
        if (text.length > 200) w += UrlWarning("URL muy larga (${text.length} caracteres)", "Las URL muy largas a veces esconden el destino real o datos de seguimiento.", Severity.LOW)

        val forParse = if (scheme == null) "https://$text" else text
        val authority = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://([^/?#]*)").find(forParse)?.groupValues?.get(1)
            ?: return UrlReport(text, scheme, null, null, null, null, null, "", text.length, w)
        var hostPort = authority
        if ('@' in authority) {
            val user = authority.substringBeforeLast('@')
            hostPort = authority.substringAfterLast('@')
            w += UrlWarning("Contiene «@» antes del servidor", "Todo lo que va antes de «@» (${user.take(40)}) se ignora: el destino real es «${hostPort.take(60)}». Truco clásico de suplantación.", Severity.HIGH)
        }
        val (hostRaw, portText) = splitHostPort(hostPort)
        val port = portText?.toIntOrNull()
        if (portText != null && (port == null || port !in 1..65535)) w += UrlWarning("Puerto no válido", "«$portText» no es un puerto.", Severity.MEDIUM)
        val host = hostRaw.trimEnd('.').lowercase()
        val path = forParse.substring(forParse.indexOf(authority) + authority.length)
        if (host.isEmpty()) return UrlReport(text, scheme, null, null, null, null, port, path, text.length, w + UrlWarning("Sin servidor", "No hay dominio en la URL.", Severity.MEDIUM))

        // IP literal (también en formas raras: decimal, hexadecimal, octal).
        val literal = IpLiteral.parse(host)
        val oddNumeric = literal == null && looksNumericHost(host)
        if (literal != null) {
            val cls = IpLiteral.classify(literal)
            w += UrlWarning("Dirección IP en lugar de dominio", "Apunta a ${cls.label.lowercase()} ($host). Las webs legítimas casi siempre usan un nombre.", if (cls == AddressClass.PUBLIC) Severity.MEDIUM else Severity.LOW)
        } else if (oddNumeric) {
            w += UrlWarning("IP escrita de forma ofuscada", "«$host» es una IP disfrazada (decimal, hexadecimal u octal). Señal típica de engaño.", Severity.HIGH)
        }

        if (port != null && port != normalPorts[scheme ?: "https"]) w += UrlWarning("Puerto poco habitual: $port", "Las webs normales no indican puerto. Puede ser un panel o un servidor improvisado.", Severity.LOW)

        var ascii: String? = null
        var unicode: String? = null
        if (literal == null && !oddNumeric) {
            ascii = Idn.toAscii(host)?.lowercase()
            unicode = ascii?.let { Idn.toUnicode(it) }
            if (ascii == null) w += UrlWarning("Dominio no válido", "El nombre del servidor no es un dominio válido.", Severity.MEDIUM)
            val labels = (unicode ?: host).split('.')
            val hasPuny = ascii?.split('.')?.any { it.startsWith("xn--") } == true
            if (hasPuny) {
                val mixed = labels.filter { mixedScripts(it) }
                w += if (mixed.isNotEmpty())
                    UrlWarning("Posible homógrafo (letras de varios alfabetos)", "«${mixed.first()}» mezcla alfabetos (p. ej. latino y cirílico): puede imitar a otro dominio. Forma real: $ascii", Severity.HIGH)
                else UrlWarning("Dominio internacional (IDN)", "Se muestra como «$unicode» pero su forma real es «$ascii». Compruébalo con cuidado.", if (labels.any { lookalikeOnly(it) }) Severity.HIGH else Severity.LOW)
            }
            if (labels.size >= 5) w += UrlWarning("Muchos subdominios (${labels.size} niveles)", "Los engaños suelen poner una marca conocida al principio: lo que cuenta es el final del dominio.", Severity.LOW)
            if (host.count { it == '-' } >= 4) w += UrlWarning("Muchos guiones en el dominio", "Patrón habitual en dominios de suplantación.", Severity.LOW)
            if (host in shorteners || shorteners.any { host.endsWith(".$it") && it.count { c -> c == '.' } >= 2 })
                w += UrlWarning("Acortador o redirector conocido ($host)", "No se ve el destino final. AllThis no lo abre para averiguarlo.", Severity.MEDIUM)
        }
        val query = path.substringAfter('?', "").substringBefore('#')
        val redirectTarget = query.split('&').mapNotNull { kv ->
            val k = kv.substringBefore('=').lowercase()
            val v = runCatching { PercentDecoder.decode(kv.substringAfter('=', "")) }.getOrDefault("")
            v.takeIf { k in redirectParams && Regex("^(https?:)?//", RegexOption.IGNORE_CASE).containsMatchIn(it) }
        }.firstOrNull()
        if (redirectTarget != null) w += UrlWarning("Redirige a otra web", "Lleva otra dirección dentro (${redirectTarget.take(80)}). El destino real puede ser ese.", Severity.MEDIUM)
        if (Regex("\\.(apk|exe|scr|bat|cmd|msi|js|vbs|jar|ps1)(\\?|#|$)", RegexOption.IGNORE_CASE).containsMatchIn(path))
            w += UrlWarning("Descarga de un ejecutable", "El enlace parece descargar un programa o una app.", Severity.HIGH)
        if (Regex("(%2e%2e|\\.\\./)", RegexOption.IGNORE_CASE).containsMatchIn(path)) w += UrlWarning("Ruta con «..»", "Intenta salir de la carpeta: patrón de ataque a servidores.", Severity.MEDIUM)

        return UrlReport(text, scheme, host, ascii, unicode, registered(unicode ?: host, literal != null || oddNumeric), port, path, text.length, w)
    }

    private fun splitHostPort(hp: String): Pair<String, String?> {
        if (hp.startsWith("[")) {
            val end = hp.indexOf(']')
            if (end < 0) return hp to null
            val port = hp.substring(end + 1).removePrefix(":").ifEmpty { null }
            return hp.substring(0, end + 1) to port
        }
        val i = hp.lastIndexOf(':')
        return if (i >= 0) hp.substring(0, i) to hp.substring(i + 1) else hp to null
    }

    /** 3232235777, 0xC0A80101, 0300.0250.1.1, 192.168.257… (formas que los navegadores aceptan como IP). */
    private fun looksNumericHost(h: String): Boolean {
        val parts = h.split('.')
        if (parts.size > 4 || parts.isEmpty()) return false
        val hex = Regex("^0x[0-9a-f]+$", RegexOption.IGNORE_CASE)
        return parts.all { p -> p.isNotEmpty() && (p.all(Char::isDigit) || hex.matches(p)) }
    }

    private fun registered(host: String, isIp: Boolean): String? {
        if (isIp) return null
        val l = host.split('.').filter { it.isNotEmpty() }
        if (l.size <= 2) return l.joinToString(".")
        val last2 = l.takeLast(2).joinToString(".")
        return if (last2 in twoLevelSuffixes) l.takeLast(3).joinToString(".") else last2
    }

    /**
     * Alfabeto de una letra por rangos Unicode: latino, cirílico, griego u «otro». Dígitos, guiones, signos y marcas
     * combinables no cuentan (como COMMON e INHERITED en Java).
     */
    internal fun script(c: Char): String? {
        val x = c.code
        return when {
            c in 'a'..'z' || c in 'A'..'Z' -> "latin"
            c.isDigit() || c == '-' -> null
            !c.isLetter() -> null
            x == 0xAA || x == 0xBA || x in 0xC0..0x24F || x in 0x250..0x2AF || x in 0x1D00..0x1D7F || x in 0x1E00..0x1EFF ||
                x in 0x2C60..0x2C7F || x in 0xA720..0xA7FF || x in 0xAB30..0xAB6F || x in 0xFF21..0xFF3A || x in 0xFF41..0xFF5A -> "latin"
            x in 0x400..0x52F || x in 0x1C80..0x1C8F || x in 0x2DE0..0x2DFF || x in 0xA640..0xA69F -> "cyrillic"
            x in 0x370..0x3FF || x in 0x1F00..0x1FFF -> "greek"
            else -> "other"
        }
    }

    internal fun mixedScripts(label: String): Boolean = label.mapNotNull(::script).toSet().size > 1

    /** Etiqueta escrita solo con letras cirílicas/griegas que se parecen a las latinas («аррӏе»). */
    private fun lookalikeOnly(label: String): Boolean {
        val letters = label.filter { it.isLetter() }
        return letters.isNotEmpty() && letters.all { it in LOOKALIKES }
    }

    private const val LOOKALIKES = "аеорсухіјѕԁԛԝӏіАВЕКМНОРСТХΑΒΕΖΗΙΚΜΝΟΡΤΥΧοοѵ"
    private val INVISIBLE = setOf('​', '‌', '‍', '‎', '‏', '‪', '‫', '‬', '‭', '‮', '⁦', '⁧', '⁨', '⁩', '﻿')

    /** Para el informe: advertencias como hallazgos (todo son indicios). */
    fun findings(r: UrlReport): List<Finding> = r.warnings.map { Finding(it.title, it.detail, it.severity, confirmed = false) }
}
