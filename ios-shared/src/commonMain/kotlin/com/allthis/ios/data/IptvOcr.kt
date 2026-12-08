package com.allthis.ios.data

/**
 * Lista IPTV leída de una foto (OCR): arregla lo típico antes de enseñarla para revisar (espacios dentro de los enlaces,
 * «htp//», «#EXTlNF», enlaces partidos en dos líneas). La persona la corrige y la revisa antes de guardar.
 */
object IptvOcr {
    private val scheme = Regex("^ht{1,3}p(s?)[:;.,]*/*", RegexOption.IGNORE_CASE)
    private val looksUrl = Regex("^(ht{1,3}ps?[:;.,]*/|www\\.|rtmp|rtsp|udp|rtp)", RegexOption.IGNORE_CASE)
    private val extinf = Regex("^#\\s*e\\s*x\\s*t\\s*[il1|]\\s*n\\s*f", RegexOption.IGNORE_CASE)
    private val extm3u = Regex("^#\\s*e\\s*x\\s*t\\s*m\\s*3\\s*u", RegexOption.IGNORE_CASE)

    private fun url(line: String): String {
        var u = line.replace(Regex("\\s+"), "").replace('，', ',').replace('。', '.')
        if (u.startsWith("www.", ignoreCase = true)) u = "http://$u"
        return u.replace(scheme) { m -> "http${m.groupValues[1].lowercase()}://" }
    }

    private val urlInText = Regex("""(?i)\bhttps?://[^\s"'<>\[\]{}|\\^`]+""")

    /**
     * Correcciones de `UrlExtractor.repair` de Android, que no admiten otra lectura:
     * - «hxxp://» / «hxxps://» (enlaces «desactivados») y también «h**p://» → http / https;
     * - espacios o barras invertidas en el esquema («h t t p s : / /», «http:\\») y espacios tras «//»;
     * - «:» o «/» que faltan («http//», «https:/servidor»);
     * - «[.]», «(.)» y «[dot]» → «.»;
     * - una URL partida en dos líneas cuando la primera acaba en «/», «=», «&» o «?» y la siguiente es un solo trozo.
     * Lo dudoso (espacios en mitad del servidor, letras confundidas) se deja para que la persona lo corrija.
     * Devuelve el texto y si cambió algo.
     */
    fun repair(text: String): Pair<String, Boolean> {
        var s = text.replace('：', ':').replace('／', '/').replace('⁄', '/')
        s = s.replace(Regex("""(?i)\bhxxp(s?)(?=\s*:)""")) { "http" + it.groupValues[1].lowercase() }
        s = s.replace(Regex("""(?i)\bh\*\*p(s?)(?=\s*:)""")) { "http" + it.groupValues[1].lowercase() }
        s = s.replace(Regex("""\[\.]|\(\.\)|\[dot]""", RegexOption.IGNORE_CASE), ".")
        s = s.replace(Regex("""(?i)\bh ?t ?t ?p ?(s?) *: *[/\\] *[/\\] *""")) { "http" + it.groupValues[1].lowercase() + "://" }
        s = s.replace(Regex("""(?i)\b(https?)//""")) { it.groupValues[1].lowercase() + "://" }
        s = s.replace(Regex("""(?i)\b(https?):/(?=[^/\s])""")) { it.groupValues[1].lowercase() + "://" }
        s = joinWrapped(s)
        return s to (s != text)
    }

    private fun joinWrapped(text: String): String {
        val lines = text.split("\r\n", "\n", "\r")
        if (lines.size < 2) return text
        val out = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            var cur = lines[i]
            while (i + 1 < lines.size) {
                val lastUrl = urlInText.findAll(cur).lastOrNull()
                val trimmed = cur.trimEnd()
                val next = lines[i + 1].trim()
                val endsInUrl = lastUrl != null && lastUrl.range.last == trimmed.lastIndex
                val joinable = endsInUrl && trimmed.last() in "/=&?" && next.isNotEmpty() && next.none { it.isWhitespace() } &&
                    !next.contains("://") && !next.startsWith("#")
                if (!joinable) break
                cur = trimmed + next
                i++
            }
            out += cur
            i++
        }
        return out.joinToString("\n")
    }

    /** URL de un texto libre ya corregido, sin la puntuación que las rodea (como `UrlExtractor.extract`). */
    fun urls(text: String): List<String> {
        val trailing = ".,;:!?)]}»”’'\""
        return urlInText.findAll(repair(text).first).mapNotNull { m ->
            var u = m.value
            while (u.isNotEmpty() && u.last() in trailing) u = u.dropLast(1)
            if (u.count { it == '(' } < u.count { it == ')' } && u.endsWith(")")) u = u.dropLast(1)
            u.takeIf { it.substringAfter("://").isNotEmpty() }
        }.toList()
    }

    fun fix(text: String): String {
        val out = mutableListOf<String>()
        for (raw in repair(text).first.lines().map { it.trim() }.filter { it.isNotEmpty() }) {
            val compact = raw.replace(Regex("\\s+"), "")
            when {
                extm3u.containsMatchIn(raw) -> out += "#EXTM3U"
                extinf.containsMatchIn(raw) -> out += raw.replace(extinf, "#EXTINF")
                looksUrl.containsMatchIn(compact) -> out += url(raw)
                // Trozo de un enlace largo que la foto partió en dos líneas.
                out.lastOrNull()?.let { M3u.isUrl(it) } == true && !raw.contains(' ') && !raw.contains("://") && (raw.contains('/') || raw.contains('.') || raw.contains('=')) ->
                    out[out.lastIndex] = out.last() + compact
                // Texto libre con enlaces («Lista: http://…»): un enlace por línea, como Android con un texto que no es M3U.
                urlInText.containsMatchIn(raw) -> out += urls(raw)
                else -> out += raw
            }
        }
        return out.joinToString("\n")
    }
}
