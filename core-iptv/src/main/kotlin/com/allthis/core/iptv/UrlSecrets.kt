package com.allthis.core.iptv

/**
 * Detección y enmascarado de credenciales en URL de listas IPTV.
 *
 * Se consideran secretos:
 * - la parte `usuario:clave@` de la URL;
 * - el valor de parámetros como `username`, `password`, `token`, `key`… (`/get.php?username=…&password=…`);
 * - las rutas al estilo Xtream: `/live/usuario/clave/123.ts`, `/movie/…`, `/series/…`, `/timeshift/…`
 *   y la forma corta `/usuario/clave/123` (puede dar falsos positivos: se enmascara de más, nunca de menos).
 *
 * En pantalla y en registros SIEMPRE se usa [mask] o [maskText]; el valor real solo vive cifrado en disco
 * y en memoria mientras se comprueba la lista.
 */
object UrlSecrets {
    const val MASK = "•••"
    const val DOT = '•'

    private val SENSITIVE_PARAMS = setOf(
        "username", "user", "usuario", "login", "email", "password", "pass", "passwd", "pwd", "clave", "contrasena",
        "token", "access_token", "auth", "auth_token", "authtoken", "key", "apikey", "api_key", "secret", "sig", "signature",
        "hash", "session", "sessionid", "sid", "mac", "serial", "sn", "deviceid", "device_id",
    )
    private val PATH_PREFIXES = setOf("live", "movie", "movies", "series", "timeshift")
    private val SHORT_FORM_LAST = Regex("""^\d+(\.[A-Za-z0-9]{2,4})?$""")

    /** URL dentro de un texto libre (también las «desactivadas» con hxxp, que se enmascaran igual). */
    private val URL_IN_TEXT = Regex("""(?i)\b(?:https?|hxxps?|rtmps?|rtsp|udp|rtp|mms)://[^\s"'<>]+""")

    /** «usuario: pepe», «password=1234», «clave: …» en textos de proveedores o capturas. */
    private val LABELLED = Regex(
        """(?i)\b(?:user(?:name)?|usuario|login|pass(?:word|wd)?|contraseña|contrasena|clave|pwd|token|api[_-]?key)\s*[:=]\s*([^\s,;&"'<>]+)""",
    )

    /** Rangos (índices de [url], desplazados por [base]) que contienen secretos. */
    fun secretRanges(url: String, base: Int = 0): List<IntRange> {
        val sep = url.indexOf("://")
        if (sep <= 0) return emptyList()
        val out = mutableListOf<IntRange>()
        val authStart = sep + 3
        val authEnd = firstOf(url, authStart, '/', '?', '#')
        val at = url.lastIndexOf('@', authEnd - 1).takeIf { it >= authStart }
        if (at != null && at > authStart) out += (base + authStart)..(base + at - 1)

        // Ruta: segmentos con su posición.
        val pathEnd = firstOf(url, authEnd, '?', '#')
        val segments = mutableListOf<Pair<Int, String>>()
        var i = authEnd
        while (i < pathEnd) {
            if (url[i] == '/') { i++; continue }
            val end = firstOf(url, i, '/', '?', '#').coerceAtMost(pathEnd)
            segments += i to url.substring(i, end)
            i = end
        }
        val credSegments: List<Pair<Int, String>> = when {
            segments.size >= 4 && segments[0].second.lowercase() in PATH_PREFIXES -> listOf(segments[1], segments[2])
            segments.size == 3 && SHORT_FORM_LAST.matches(segments[2].second) && segments[0].second.lowercase() !in PATH_PREFIXES ->
                listOf(segments[0], segments[1])
            else -> emptyList()
        }
        credSegments.forEach { (start, s) -> if (s.isNotEmpty()) out += (base + start)..(base + start + s.length - 1) }

        // Parámetros de la consulta.
        if (pathEnd < url.length && url[pathEnd] == '?') {
            val qEnd = url.indexOf('#', pathEnd).let { if (it < 0) url.length else it }
            var p = pathEnd + 1
            while (p < qEnd) {
                val amp = url.indexOf('&', p).let { if (it < 0 || it > qEnd) qEnd else it }
                val eq = url.indexOf('=', p)
                if (eq in p until amp) {
                    val key = url.substring(p, eq).lowercase()
                    if (key in SENSITIVE_PARAMS && amp > eq + 1) out += (base + eq + 1)..(base + amp - 1)
                }
                p = amp + 1
            }
        }
        return out
    }

    fun hasSecrets(url: String): Boolean = secretRanges(url).isNotEmpty()

    /** Rangos con secretos en un texto libre (varias URL, etiquetas «usuario:»/«clave:»). */
    fun secretRangesInText(text: String): List<IntRange> {
        val out = mutableListOf<IntRange>()
        URL_IN_TEXT.findAll(text).forEach { m -> out += secretRanges(m.value, m.range.first) }
        LABELLED.findAll(text).forEach { m -> m.groups[1]?.range?.let { out += it } }
        return merge(out)
    }

    /** URL con cada secreto sustituido por «•••». Es lo único que se enseña o se registra. */
    fun mask(url: String): String = replace(url, merge(secretRanges(url)))

    /** Texto libre con los secretos sustituidos por «•••». */
    fun maskText(text: String): String = replace(text, secretRangesInText(text))

    /**
     * Misma longitud que [text], con cada carácter secreto cambiado por «•». Sirve para un campo editable:
     * el usuario puede corregir el texto sin ver nunca la contraseña (las posiciones no cambian).
     */
    fun visualMask(text: String): String {
        val ranges = secretRangesInText(text)
        if (ranges.isEmpty()) return text
        val chars = text.toCharArray()
        ranges.forEach { r -> for (k in r) if (k in chars.indices) chars[k] = DOT }
        return String(chars)
    }

    /**
     * Quita las credenciales para exportar «sin credenciales»: sin `usuario:clave@`, sin parámetros sensibles y con
     * las rutas Xtream cambiadas por `usuario/clave` (así se ve dónde hay que escribirlas). Esas URL no funcionarán
     * en un reproductor hasta que el usuario ponga sus datos: se avisa en pantalla.
     */
    fun strip(url: String): String {
        val sep = url.indexOf("://")
        if (sep <= 0) return url
        val authStart = sep + 3
        val authEnd = firstOf(url, authStart, '/', '?', '#')
        val at = url.lastIndexOf('@', authEnd - 1).takeIf { it >= authStart }
        val prefix = url.substring(0, authStart)
        val host = if (at != null) url.substring(at + 1, authEnd) else url.substring(authStart, authEnd)
        val pathEnd = firstOf(url, authEnd, '?', '#')
        var path = url.substring(authEnd, pathEnd)
        // Rutas con credenciales: se reemplazan por marcadores.
        val ranges = secretRanges(url).filter { it.first >= authEnd && it.last < pathEnd }
        if (ranges.isNotEmpty()) {
            val sb = StringBuilder(path)
            val names = listOf("usuario", "clave")
            ranges.sortedByDescending { it.first }.forEachIndexed { idx, r ->
                val name = names.getOrElse(ranges.size - 1 - idx) { "secreto" }
                sb.replace(r.first - authEnd, r.last - authEnd + 1, name)
            }
            path = sb.toString()
        }
        val rest = url.substring(pathEnd)
        val query: String
        val fragment: String
        if (rest.startsWith("?")) {
            val h = rest.indexOf('#')
            val q = if (h < 0) rest.substring(1) else rest.substring(1, h)
            fragment = if (h < 0) "" else rest.substring(h)
            val kept = q.split('&').filter { it.isNotEmpty() && it.substringBefore('=').lowercase() !in SENSITIVE_PARAMS }
            query = if (kept.isEmpty()) "" else "?" + kept.joinToString("&")
        } else { query = ""; fragment = rest }
        return prefix + host + path + query + fragment
    }

    private fun firstOf(s: String, from: Int, vararg chars: Char): Int {
        for (k in from until s.length) if (s[k] in chars) return k
        return s.length
    }

    private fun merge(ranges: List<IntRange>): List<IntRange> {
        if (ranges.isEmpty()) return ranges
        val sorted = ranges.filter { !it.isEmpty() }.sortedBy { it.first }
        val out = mutableListOf<IntRange>()
        for (r in sorted) {
            val last = out.lastOrNull()
            if (last != null && r.first <= last.last + 1) out[out.size - 1] = last.first..maxOf(last.last, r.last) else out += r
        }
        return out
    }

    private fun replace(s: String, ranges: List<IntRange>): String {
        if (ranges.isEmpty()) return s
        val sb = StringBuilder()
        var pos = 0
        ranges.forEach { r ->
            if (r.first < pos || r.first > s.length) return@forEach
            sb.append(s, pos, r.first).append(MASK)
            pos = (r.last + 1).coerceAtMost(s.length)
        }
        sb.append(s, pos, s.length)
        return sb.toString()
    }
}
