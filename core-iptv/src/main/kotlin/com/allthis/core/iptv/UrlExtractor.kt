package com.allthis.core.iptv

/**
 * Saca URL http/https de un texto libre o de un texto leído con OCR.
 *
 * Solo corrige errores que no admiten otra lectura:
 * - «hxxp://» / «hxxps://» (enlaces «desactivados») → http / https;
 * - espacios dentro del esquema o tras él: «http : //», «h t t p s://», «http:// servidor» → «http://…»;
 * - dos puntos o barra que faltan: «http//», «https:/servidor» → «http://», «https://servidor»;
 * - barras invertidas del OCR en el esquema («http:\\») y «[.]» → «.»;
 * - una URL partida en dos líneas cuando la primera acaba en «/», «=», «&» o «?» y la siguiente es un solo trozo.
 * Cualquier otra cosa dudosa (espacios en medio del servidor, letras confundidas) se deja tal cual para que el
 * usuario la corrija a mano en la vista previa.
 */
object UrlExtractor {
    data class Result(val urls: List<String>, val corrected: Boolean, val repairedText: String)

    private val URL = Regex("""(?i)\bhttps?://[^\s"'<>\[\]{}|\\^`]+""")
    private val TRAILING = ".,;:!?)]}»”’'\""

    /** Corrige el texto (ver arriba). Devuelve el texto nuevo y si cambió algo. */
    fun repair(text: String): Pair<String, Boolean> {
        var s = text
            .replace('：', ':').replace('／', '/').replace('⁄', '/')
        s = s.replace(Regex("""(?i)\bhxxp(s?)(?=\s*:)""")) { "http" + it.groupValues[1].lowercase() }
        s = s.replace(Regex("""\[\.]|\(\.\)|\[dot]""", RegexOption.IGNORE_CASE), ".")
        // Esquema con espacios o barras invertidas: «h t t p s : / /», «http:\\», y espacios justo después de «//».
        s = s.replace(Regex("""(?i)\bh ?t ?t ?p ?(s?) *: *[/\\] *[/\\] *""")) { "http" + it.groupValues[1].lowercase() + "://" }
        // Falta «:» o una «/».
        s = s.replace(Regex("""(?i)\b(https?)//""")) { it.groupValues[1].lowercase() + "://" }
        s = s.replace(Regex("""(?i)\b(https?):/(?=[^/\s])""")) { it.groupValues[1].lowercase() + "://" }
        s = joinWrapped(s)
        return s to (s != text)
    }

    /** Une «http://servidor/ruta/» + salto de línea + «resto» si la primera línea acaba en un separador de URL. */
    private fun joinWrapped(text: String): String {
        val lines = text.split("\r\n", "\n", "\r")
        if (lines.size < 2) return text
        val out = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            var cur = lines[i]
            while (i + 1 < lines.size) {
                val lastUrl = URL.findAll(cur).lastOrNull()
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

    /** URL en el orden en que aparecen (los duplicados los cuenta [IptvNormalize.dedupe]), sin la puntuación que las rodea. */
    fun extract(text: String, fix: Boolean = true): Result {
        val (t, corrected) = if (fix) repair(text) else text to false
        val urls = mutableListOf<String>()
        URL.findAll(t).forEach { m ->
            var u = m.value
            while (u.isNotEmpty() && u.last() in TRAILING) u = u.dropLast(1)
            // «(http://x)» → sin el paréntesis de cierre, pero «…/foo(bar)» se respeta.
            if (u.count { it == '(' } < u.count { it == ')' } && u.endsWith(")")) u = u.dropLast(1)
            if (u.substringAfter("://").isNotEmpty()) urls += u
        }
        return Result(urls.toList(), corrected, t)
    }
}

/** Importación: decide si el texto es una lista M3U o un texto libre, quita duplicados y resume lo encontrado. */
object IptvImporter {
    private val CHECKABLE = setOf("http", "https")

    fun looksLikeM3u(text: String): Boolean {
        val head = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t').take(4096)
        return head.startsWith("#EXTM3U", ignoreCase = true) || head.contains("#EXTINF", ignoreCase = true)
    }

    /**
     * [fromOcr]: el texto viene de una foto; se corrigen los errores típicos del OCR antes de leerlo.
     * Un texto libre (correo del proveedor, captura) se convierte en una entrada por URL.
     */
    fun analyze(text: String, fromOcr: Boolean = false, limits: M3uLimits = M3uLimits()): ImportPreview {
        val (fixed, corrected) = if (fromOcr) UrlExtractor.repair(text) else text to false
        return if (looksLikeM3u(fixed)) fromParse(M3uParser.parse(fixed, limits), corrected) else fromFreeText(fixed, corrected, limits)
    }

    fun analyzeBytes(bytes: ByteArray, limits: M3uLimits = M3uLimits()): ImportPreview {
        val (text, cut) = M3uParser.decode(bytes, limits)
        return if (looksLikeM3u(text)) fromParse(M3uParser.parse(text, limits, alreadyCut = cut), false)
        else fromFreeText(text, false, limits).let { if (cut) it.copy(truncated = true, limit = LimitHit.SIZE) else it }
    }

    private fun fromParse(r: ParseResult, corrected: Boolean): ImportPreview {
        val merged = IptvNormalize.dedupe(IptvNormalize.unifyGroups(r.entries))
        return ImportPreview(
            entries = merged.entries, epgUrls = r.epgUrls, invalid = r.invalid, invalidCount = r.invalidCount,
            duplicatesMerged = merged.removed, truncated = r.truncated, limit = r.limit, wasM3u = true, corrected = corrected,
            withSecrets = merged.entries.count { it.hasSecrets }, notCheckable = merged.entries.count { it.scheme !in CHECKABLE },
        )
    }

    private fun fromFreeText(text: String, corrected: Boolean, limits: M3uLimits): ImportPreview {
        val r = UrlExtractor.extract(text, fix = false)
        var limit: LimitHit? = null
        val urls = if (r.urls.size > limits.maxEntries) { limit = LimitHit.ENTRIES; r.urls.take(limits.maxEntries) } else r.urls
        val entries = urls.map { IptvEntry(name = IptvNormalize.nameFromUrl(it), url = it) }
        val merged = IptvNormalize.dedupe(entries)
        return ImportPreview(
            entries = merged.entries, epgUrls = emptyList(), invalid = emptyList(), invalidCount = 0, duplicatesMerged = merged.removed,
            truncated = false, limit = limit, wasM3u = false, corrected = corrected,
            withSecrets = merged.entries.count { it.hasSecrets }, notCheckable = 0,
        )
    }
}
