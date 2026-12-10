package com.allthis.ios.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

// =====================================================================================================
// CyberLab · Utilidades sin red (plan completo, 10-dic): calculadora de subredes IPv4/IPv6, decodificadores (Base64, hex,
// URL, JWT sin verificar la firma), identificador de huellas, Wake-on-LAN (paquete mágico) y fabricante por OUI. Todo se
// calcula en el iPhone; nada sale del teléfono.
// =====================================================================================================

// ───────────────────────────── Calculadora de subredes ─────────────────────────────

/** Resultado de la calculadora: IPv4 o IPv6. */
sealed interface SubnetResult {
    data class V4(
        val ip: String, val prefix: Int, val mask: String, val wildcard: String, val network: String,
        /** Null en /31 y /32 (no tienen difusión, RFC 3021). */
        val broadcast: String?, val firstHost: String, val lastHost: String, val hosts: Long, val cls: AddrClass,
    ) : SubnetResult

    data class V6(val ip: String, val prefix: Int, val network: String, val first: String, val last: String, val size: String, val cls: AddrClass) : SubnetResult
    data class Invalid(val reason: String) : SubnetResult
}

object SubnetCalc {
    internal fun v4(v: Int) = "${(v ushr 24) and 255}.${(v ushr 16) and 255}.${(v ushr 8) and 255}.${v and 255}"

    internal fun maskOf(prefix: Int): Int = if (prefix == 0) 0 else (-1 shl (32 - prefix))

    /** Prefijo de una máscara «255.255.255.0», o null si no es contigua. */
    fun prefixOfMask(mask: String): Int? {
        val m = IpLiteral.parseV4(mask) ?: return null
        val p = m.countOneBits()
        return if (maskOf(p) == m) p else null
    }

    /** IPv6 en forma corta (RFC 5952: minúsculas, sin ceros a la izquierda y «::» en el tramo de ceros más largo de 2 o más). */
    fun formatV6(b: ByteArray): String {
        val w = IntArray(8) { ((b[it * 2].toInt() and 255) shl 8) or (b[it * 2 + 1].toInt() and 255) }
        var bestStart = -1; var bestLen = 0; var i = 0
        while (i < 8) {
            if (w[i] == 0) {
                var j = i
                while (j < 8 && w[j] == 0) j++
                if (j - i > bestLen && j - i >= 2) { bestStart = i; bestLen = j - i }
                i = j
            } else i++
        }
        val sb = StringBuilder()
        i = 0
        while (i < 8) {
            if (i == bestStart) { sb.append("::"); i += bestLen; continue }
            if (sb.isNotEmpty() && !sb.endsWith(":")) sb.append(':')
            sb.append(w[i].toString(16)); i++
        }
        return sb.toString()
    }

    /**
     * Acepta «192.168.1.10/24», «192.168.1.10 255.255.255.0», «10.0.0.1» (= /32), «2001:db8::1/64» o «fd00::1» (= /128).
     */
    fun calc(text: String): SubnetResult {
        val t = text.trim().replace(Regex("\\s+"), " ")
        if (t.isEmpty() || t.length > 80) return SubnetResult.Invalid("Escribe una IP con su prefijo (p. ej. 192.168.1.10/24 o 2001:db8::1/64).")
        val (addr, pfx) = when {
            '/' in t -> t.substringBefore('/').trim() to t.substringAfter('/').trim()
            ' ' in t -> t.substringBefore(' ') to t.substringAfter(' ')
            else -> t to ""
        }
        IpLiteral.parseV4(addr)?.let { ip ->
            val prefix = when {
                pfx.isEmpty() -> 32
                '.' in pfx -> prefixOfMask(pfx) ?: return SubnetResult.Invalid("La máscara «$pfx» no es válida (los unos deben ir seguidos, p. ej. 255.255.255.0).")
                else -> pfx.toIntOrNull()?.takeIf { it in 0..32 } ?: return SubnetResult.Invalid("El prefijo IPv4 va de 0 a 32.")
            }
            val m = maskOf(prefix)
            val net = ip and m
            val bc = net or m.inv()
            val size = 1L shl (32 - prefix)
            return if (prefix >= 31) SubnetResult.V4(v4(ip), prefix, v4(m), v4(m.inv()), v4(net), null, v4(net), v4(bc), size, NetPolicy.classifyV4(ip))
            else SubnetResult.V4(v4(ip), prefix, v4(m), v4(m.inv()), v4(net), v4(bc), v4(net + 1), v4(bc - 1), size - 2, NetPolicy.classifyV4(ip))
        }
        val b6 = IpLiteral.parseV6(addr.removePrefix("[").removeSuffix("]"))
            ?: return SubnetResult.Invalid("«$addr» no es una IP válida.")
        val prefix = if (pfx.isEmpty()) 128 else pfx.toIntOrNull()?.takeIf { it in 0..128 } ?: return SubnetResult.Invalid("El prefijo IPv6 va de 0 a 128.")
        val first = ByteArray(16); val last = ByteArray(16)
        for (i in 0 until 16) {
            val bits = (prefix - i * 8).coerceIn(0, 8)
            val mask = if (bits == 0) 0 else (0xFF shl (8 - bits)) and 0xFF
            val v = b6[i].toInt() and 255
            first[i] = (v and mask).toByte()
            last[i] = (v or (mask.inv() and 0xFF)).toByte()
        }
        val hostBits = 128 - prefix
        val size = when {
            hostBits == 0 -> "1 dirección"
            hostBits < 63 -> "${thousandsPlain(1L shl hostBits)} direcciones"
            else -> "2^$hostBits direcciones"
        }
        return SubnetResult.V6(formatV6(b6), prefix, formatV6(first) + "/$prefix", formatV6(first), formatV6(last), size, NetPolicy.classifyV6(b6))
    }
}

/** «12.345.678» sin depender del idioma del sistema. */
private fun thousandsPlain(n: Long): String {
    val s = n.toString()
    val sb = StringBuilder()
    s.forEachIndexed { i, c -> if (i > 0 && (s.length - i) % 3 == 0) sb.append('.'); sb.append(c) }
    return sb.toString()
}

// ───────────────────────────── Decodificadores ─────────────────────────────

/** Resultado de convertir: [text] legible, o [error] con el motivo. [binary] = no era texto y se enseña en hexadecimal. */
data class Decoded(val text: String?, val error: String? = null, val binary: Boolean = false)

object Decoders {
    private const val B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    fun base64Encode(bytes: ByteArray, urlSafe: Boolean = false): String {
        val sb = StringBuilder()
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 255
            val b1 = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 255 else -1
            val b2 = if (i + 2 < bytes.size) bytes[i + 2].toInt() and 255 else -1
            sb.append(B64[b0 ushr 2])
            sb.append(B64[((b0 and 3) shl 4) or (if (b1 < 0) 0 else b1 ushr 4)])
            sb.append(if (b1 < 0) '=' else B64[((b1 and 15) shl 2) or (if (b2 < 0) 0 else b2 ushr 6)])
            sb.append(if (b2 < 0) '=' else B64[b2 and 63])
            i += 3
        }
        val s = sb.toString()
        return if (urlSafe) s.replace('+', '-').replace('/', '_').trimEnd('=') else s
    }

    /** Base64 normal o «URL» (con - y _), con o sin relleno y con espacios o saltos de línea. Null si no es Base64. */
    fun base64Decode(text: String): ByteArray? {
        val t = text.filterNot { it.isWhitespace() }.replace('-', '+').replace('_', '/').trimEnd('=')
        if (t.isEmpty() || t.length % 4 == 1 || t.any { it !in B64 }) return null
        val out = ArrayList<Byte>(t.length * 3 / 4)
        var buf = 0; var bits = 0
        for (c in t) {
            buf = (buf shl 6) or B64.indexOf(c); bits += 6
            if (bits >= 8) { bits -= 8; out += ((buf ushr bits) and 255).toByte() }
        }
        return out.toByteArray()
    }

    fun hexEncode(bytes: ByteArray, sep: String = ""): String = bytes.joinToString(sep) { (it.toInt() and 255).toString(16).padStart(2, '0') }

    /** Admite «48 65 6c», «48:65:6c», «0x48656c» y mayúsculas. */
    fun hexDecode(text: String): ByteArray? {
        val t = text.trim().removePrefix("0x").removePrefix("0X").filterNot { it.isWhitespace() || it == ':' || it == '-' }
        if (t.isEmpty() || t.length % 2 != 0 || t.any { it.digitToIntOrNull(16) == null }) return null
        return ByteArray(t.length / 2) { ((t[it * 2].digitToInt(16) shl 4) or t[it * 2 + 1].digitToInt(16)).toByte() }
    }

    /** Codifica para una URL (RFC 3986: solo letras, números y «-._~» quedan igual). */
    fun urlEncode(text: String): String = buildString {
        for (b in text.encodeToByteArray()) {
            val c = b.toInt() and 255
            if (c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code || c.toChar() in "-._~") append(c.toChar())
            else append('%').append(c.toString(16).uppercase().padStart(2, '0'))
        }
    }

    fun urlDecode(text: String): Decoded = runCatching { Decoded(PercentDecoder.decode(text)) }.getOrElse { Decoded(null, it.message ?: "Codificación % no válida.") }

    /** Bytes a texto si son UTF-8 legible; si no, en hexadecimal. */
    fun readable(bytes: ByteArray): Decoded {
        val s = runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }.getOrNull()
        val printable = s != null && s.all { it == '\n' || it == '\r' || it == '\t' || !it.isISOControl() }
        return if (printable) Decoded(s) else Decoded(hexEncode(bytes, " "), binary = true)
    }

    enum class Kind(val label: String) { BASE64("Base64"), HEX("Hexadecimal"), URL("URL (%)"), JWT("JWT") }

    fun decode(kind: Kind, text: String): Decoded = when (kind) {
        Kind.BASE64 -> base64Decode(text)?.let { readable(it) } ?: Decoded(null, "No es Base64 válido.")
        Kind.HEX -> hexDecode(text)?.let { readable(it) } ?: Decoded(null, "No es hexadecimal válido (pares de 0-9 y a-f).")
        Kind.URL -> urlDecode(text)
        Kind.JWT -> Jwt.decode(text).let { r -> if (r.error != null) Decoded(null, r.error) else Decoded(r.pretty()) }
    }

    fun encode(kind: Kind, text: String): Decoded = when (kind) {
        Kind.BASE64 -> Decoded(base64Encode(text.encodeToByteArray()))
        Kind.HEX -> Decoded(hexEncode(text.encodeToByteArray()))
        Kind.URL -> Decoded(urlEncode(text))
        Kind.JWT -> Decoded(null, "Un JWT no se crea aquí: necesitaría una clave para firmarlo.")
    }
}

// ───────────────────────────── JWT ─────────────────────────────

/** JWT leído SIN verificar la firma: sirve para ver qué lleva, no para fiarse de él. */
data class JwtInfo(
    val header: String = "", val payload: String = "", val alg: String? = null,
    val claims: Map<String, String> = emptyMap(), val warnings: List<Finding> = emptyList(), val error: String? = null,
) {
    fun pretty(): String = buildString {
        append("Cabecera:\n").append(header).append("\n\nContenido:\n").append(payload)
        if (claims.isNotEmpty()) { append("\n\n"); claims.forEach { (k, v) -> append("$k: $v\n") } }
        warnings.forEach { append("\n• ${it.severity.label}: ${it.title}") }
    }.trimEnd()
}

object Jwt {
    private val json = Json { prettyPrint = true; prettyPrintIndent = "  " }

    private fun prettyJson(bytes: ByteArray): Pair<String, JsonObject?> {
        val s = bytes.decodeToString()
        val el = runCatching { Json.parseToJsonElement(s) }.getOrNull() ?: return s to null
        return json.encodeToString(JsonElement.serializer(), el) to (el as? JsonObject)
    }

    /** [now] en milisegundos, para decir si ha caducado. */
    fun decode(token: String, now: Long = Store.now()): JwtInfo {
        val parts = token.trim().removePrefix("Bearer ").trim().split('.')
        if (parts.size !in 2..3 || parts[0].isEmpty() || parts[1].isEmpty()) return JwtInfo(error = "Un JWT tiene tres partes separadas por puntos (cabecera.contenido.firma).")
        val h = Decoders.base64Decode(parts[0]) ?: return JwtInfo(error = "La cabecera no es Base64 URL.")
        val p = Decoders.base64Decode(parts[1]) ?: return JwtInfo(error = "El contenido no es Base64 URL.")
        val (hs, ho) = prettyJson(h)
        val (ps, po) = prettyJson(p)
        if (ho == null) return JwtInfo(error = "La cabecera no es JSON: no parece un JWT.")
        val alg = (ho["alg"] as? JsonPrimitive)?.content
        val claims = LinkedHashMap<String, String>()
        val warn = ArrayList<Finding>()
        fun time(name: String, label: String): Long? {
            val v = (po?.get(name) as? JsonPrimitive)?.longOrNull ?: return null
            claims[label] = formatMillis(v * 1000)
            return v * 1000
        }
        (po?.get("iss") as? JsonPrimitive)?.content?.let { claims["Emisor (iss)"] = it }
        (po?.get("sub") as? JsonPrimitive)?.content?.let { claims["Sujeto (sub)"] = it }
        time("iat", "Emitido (iat)")
        time("nbf", "Válido desde (nbf)")
        val exp = time("exp", "Caduca (exp)")
        if (alg.equals("none", ignoreCase = true)) warn += Finding("Algoritmo «none»", "El token no está firmado: cualquiera puede fabricarlo. Un servidor nunca debería aceptarlo.", Severity.HIGH, true)
        if (parts.size == 2 || parts.getOrNull(2).isNullOrEmpty()) warn += Finding("Sin firma", "El token no trae la tercera parte (firma).", Severity.MEDIUM, true)
        if (exp == null) warn += Finding("No caduca", "No lleva «exp»: si alguien lo copia, le sirve para siempre.", Severity.LOW, true)
        else if (exp < now) warn += Finding("Caducado", "Caducó el ${formatMillis(exp)}.", Severity.INFO, true)
        warn += Finding("Firma sin comprobar", "AllThis solo lo lee: no verifica la firma (necesitaría la clave del emisor).", Severity.INFO, true)
        return JwtInfo(hs, ps, alg, claims, warn)
    }
}

// ───────────────────────────── Identificador de huellas ─────────────────────────────

object HashId {
    /** Posibles algoritmos de una huella o un hash de contraseña, por su forma. No se intenta romperla. */
    fun identify(text: String): List<String> {
        val t = text.trim()
        if (t.isEmpty()) return emptyList()
        when {
            Regex("^\\$2[abxy]?\\$\\d{2}\\$[./A-Za-z0-9]{53}$").matches(t) -> return listOf("bcrypt (hash de contraseña con sal; lento a propósito: bien)")
            t.startsWith("\$argon2id\$") || t.startsWith("\$argon2i\$") || t.startsWith("\$argon2d\$") -> return listOf("Argon2 (hash de contraseña moderno: bien)")
            t.startsWith("\$scrypt\$") || t.startsWith("\$7\$") -> return listOf("scrypt (hash de contraseña: bien)")
            t.startsWith("\$6\$") -> return listOf("SHA-512 crypt (Linux /etc/shadow)")
            t.startsWith("\$5\$") -> return listOf("SHA-256 crypt (Linux /etc/shadow)")
            t.startsWith("\$1\$") -> return listOf("MD5 crypt (antiguo y débil)")
            t.startsWith("\$apr1\$") -> return listOf("MD5 de Apache (antiguo y débil)")
            t.startsWith("pbkdf2_sha256\$") -> return listOf("PBKDF2-SHA256 de Django (bien)")
            t.startsWith("{SSHA}") -> return listOf("SHA-1 con sal de LDAP (débil)")
        }
        val hex = t.all { it.digitToIntOrNull(16) != null }
        if (hex) return when (t.length) {
            8 -> listOf("CRC-32 (no es seguro: solo detecta errores)")
            32 -> listOf("MD5 (débil)", "NTLM (contraseñas de Windows)", "MD4")
            40 -> listOf("SHA-1 (débil)", "RIPEMD-160")
            56 -> listOf("SHA-224", "SHA3-224")
            64 -> listOf("SHA-256", "SHA3-256", "BLAKE2s")
            96 -> listOf("SHA-384", "SHA3-384")
            128 -> listOf("SHA-512", "SHA3-512", "BLAKE2b", "Whirlpool")
            else -> listOf("Hexadecimal de ${t.length / 2} bytes: no corresponde a una huella habitual")
        }
        Decoders.base64Decode(t)?.let { b ->
            return when (b.size) {
                16 -> listOf("MD5 en Base64 (débil)")
                20 -> listOf("SHA-1 en Base64 (débil)")
                32 -> listOf("SHA-256 en Base64")
                64 -> listOf("SHA-512 en Base64")
                else -> emptyList()
            }
        }
        return emptyList()
    }
}

// ───────────────────────────── Wake-on-LAN ─────────────────────────────

object WakeOnLan {
    internal const val PORT = 9

    /** MAC «AA:BB:CC:DD:EE:FF», «aa-bb-…», «aabb.ccdd.eeff» o «AABBCCDDEEFF» → 6 bytes. */
    fun parseMac(text: String): ByteArray? {
        val t = text.trim().filterNot { it == ':' || it == '-' || it == '.' || it == ' ' }
        if (t.length != 12) return null
        return Decoders.hexDecode(t)
    }

    fun formatMac(mac: ByteArray): String = mac.joinToString(":") { (it.toInt() and 255).toString(16).uppercase().padStart(2, '0') }

    /** Paquete mágico: 6 bytes 0xFF y la MAC 16 veces (102 bytes). */
    fun magicPacket(mac: ByteArray): ByteArray {
        require(mac.size == 6)
        return ByteArray(102) { i -> if (i < 6) 0xFF.toByte() else mac[(i - 6) % 6] }
    }

    /** Dirección de difusión de la Wi-Fi (en0, IPv4 privada), p. ej. 192.168.1.255; null si no hay Wi-Fi conocida. */
    fun broadcast(ifaces: List<NetInterface>): String? {
        val w = ifaces.firstOrNull { it.name == "en0" && !it.v6 && it.prefix != null } ?: return null
        val ip = IpLiteral.parseV4(w.address) ?: return null
        if (NetPolicy.classifyV4(ip) != AddrClass.PRIVATE || w.prefix!! !in 8..30) return null
        return SubnetCalc.v4(ip or SubnetCalc.maskOf(w.prefix).inv())
    }

    /** Problema de la MAC (de grupo o vacía), o null si vale. */
    fun macProblem(mac: ByteArray): String? = when {
        mac.all { it.toInt() == 0 } -> "Esa MAC es todo ceros."
        (mac[0].toInt() and 1) == 1 -> "Es una MAC de grupo (multidifusión), no la de un equipo."
        else -> null
    }
}

// ───────────────────────────── Fabricante por OUI (sin conexión) ─────────────────────────────

object Oui {
    /**
     * Tabla corta de fabricantes habituales en casa (prefijos MA-L del registro del IEEE, comprobados uno a uno el 10-dic-2026 en
     * maclookup.app, que publica el registro del IEEE). No es completa: un prefijo que no está sale como «desconocido».
     */
    internal val table: Map<String, String> = mapOf(
        "000393" to "Apple", "000A95" to "Apple", "0017F2" to "Apple", "28CFE9" to "Apple", "3C0754" to "Apple", "3C2EFF" to "Apple", "ACBC32" to "Apple",
        "001132" to "Synology", "245EBE" to "QNAP",
        "B827EB" to "Raspberry Pi", "DCA632" to "Raspberry Pi", "E45F01" to "Raspberry Pi",
        "240AC4" to "Espressif (ESP32/ESP8266)", "30AEA4" to "Espressif (ESP32/ESP8266)", "84F3EB" to "Espressif (ESP32/ESP8266)",
        "000E58" to "Sonos", "5CAAFD" to "Sonos",
        "005056" to "VMware (máquina virtual)", "000C29" to "VMware (máquina virtual)",
        "F4F5D8" to "Google", "001A11" to "Google", "7C2EBD" to "Google", "D8EB46" to "Google", "18B430" to "Google Nest",
        "001788" to "Philips Hue (Signify)", "ECB5FA" to "Philips Hue (Signify)",
        "50C7BF" to "TP-Link", "14CC20" to "TP-Link", "B0BE76" to "TP-Link", "6C5AB0" to "TP-Link",
        "34CE00" to "Xiaomi", "640980" to "Xiaomi",
        "3CA62F" to "AVM (FRITZ!Box)", "00040E" to "AVM (FRITZ!Box)",
        "0026AB" to "Epson", "000048" to "Epson", "001BA9" to "Brother",
        "18E829" to "Ubiquiti", "DC9FDB" to "Ubiquiti", "B4FBE4" to "Ubiquiti",
        "7C034C" to "Sagemcom (router de operador)", "3C81D8" to "Sagemcom (router de operador)",
        "7CB733" to "Askey (router de operador)", "0026B6" to "Askey (router de operador)", "4C1B86" to "Arcadyan (router de operador)",
        "B4A5EF" to "Sercomm (router de operador)", "CC5D4E" to "Zyxel", "E84D74" to "Huawei", "001882" to "Huawei",
        "001E58" to "D-Link", "F48CEB" to "D-Link", "E865D4" to "Tenda",
        "FCA667" to "Amazon", "74C246" to "Amazon", "44650D" to "Amazon",
        "B8BC5B" to "Samsung", "0019C5" to "Sony PlayStation", "0017AB" to "Nintendo",
        "0050F2" to "Microsoft", "001DD8" to "Microsoft", "9C8E99" to "HP", "3C5282" to "HP",
        "001B21" to "Intel", "A0369F" to "Intel", "B88584" to "Dell", "000420" to "Logitech (Slim Devices)",
    )

    /** MAC «administrada localmente» (bit 0x02 del primer byte): las MAC privadas o aleatorias de iPhone y Android. */
    fun isLocal(mac: ByteArray): Boolean = (mac[0].toInt() and 2) != 0

    fun vendor(mac: ByteArray): String = when {
        isLocal(mac) -> "MAC privada (aleatoria): no se sabe el fabricante"
        else -> table[Decoders.hexEncode(mac.copyOf(3)).uppercase()] ?: "Fabricante desconocido (no está en la tabla corta sin conexión)"
    }

    /**
     * Los altavoces AirPlay (RAOP) anuncian su servicio como «AABBCCDDEEFF@Nombre», con la MAC delante. Es un indicio: algunos
     * equipos ponen otro identificador.
     */
    fun macFromRaopName(name: String): ByteArray? {
        val head = name.substringBefore('@', "")
        if (head.length != 12) return null
        return Decoders.hexDecode(head)
    }
}
