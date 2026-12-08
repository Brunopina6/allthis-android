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

    fun fix(text: String): String {
        val out = mutableListOf<String>()
        for (raw in text.lines().map { it.trim() }.filter { it.isNotEmpty() }) {
            val compact = raw.replace(Regex("\\s+"), "")
            when {
                extm3u.containsMatchIn(raw) -> out += "#EXTM3U"
                extinf.containsMatchIn(raw) -> out += raw.replace(extinf, "#EXTINF")
                looksUrl.containsMatchIn(compact) -> out += url(raw)
                // Trozo de un enlace largo que la foto partió en dos líneas.
                out.lastOrNull()?.let { M3u.isUrl(it) } == true && !raw.contains(' ') && (raw.contains('/') || raw.contains('.') || raw.contains('=')) ->
                    out[out.lastIndex] = out.last() + compact
                else -> out += raw
            }
        }
        return out.joinToString("\n")
    }
}
