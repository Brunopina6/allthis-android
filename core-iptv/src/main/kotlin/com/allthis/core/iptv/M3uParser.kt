package com.allthis.core.iptv

/**
 * Lector tolerante de listas M3U / M3U8 (también «M3U extendido» de IPTV).
 *
 * - Acepta BOM (UTF-8 y UTF-16), CRLF / CR / LF, líneas en blanco, comillas dobles o simples en atributos,
 *   atributos sin comillas, comas dentro de valores entrecomillados y títulos con comas.
 * - Nunca lanza por un archivo corrupto o truncado: las líneas que no entiende se cuentan en [ParseResult.invalid]
 *   (con la línea enmascarada) y sigue leyendo.
 * - Respeta [M3uLimits]: tamaño máximo (se lee solo el principio) y número máximo de entradas.
 */
object M3uParser {
    private val ATTR = Regex("""([A-Za-z0-9_:\-.]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,"']+))""")
    private val SCHEME = Regex("""^[A-Za-z][A-Za-z0-9+.\-]*://\S+$""")
    private val EPG_KEYS = listOf("url-tvg", "x-tvg-url", "tvg-url")

    /** Decodifica bytes (UTF-8 por defecto; UTF-16 si trae su BOM) respetando el tamaño máximo. */
    fun decode(bytes: ByteArray, limits: M3uLimits = M3uLimits()): Pair<String, Boolean> {
        val cut = bytes.size > limits.maxBytes
        val data = if (cut) bytes.copyOf(limits.maxBytes.toInt()) else bytes
        val text = when {
            data.size >= 3 && data[0] == 0xEF.toByte() && data[1] == 0xBB.toByte() && data[2] == 0xBF.toByte() ->
                String(data, 3, data.size - 3, Charsets.UTF_8)
            data.size >= 2 && data[0] == 0xFE.toByte() && data[1] == 0xFF.toByte() -> String(data, 2, data.size - 2, Charsets.UTF_16BE)
            data.size >= 2 && data[0] == 0xFF.toByte() && data[1] == 0xFE.toByte() -> String(data, 2, data.size - 2, Charsets.UTF_16LE)
            else -> String(data, Charsets.UTF_8)
        }
        return text to cut
    }

    fun parseBytes(bytes: ByteArray, limits: M3uLimits = M3uLimits()): ParseResult {
        val (text, cut) = decode(bytes, limits)
        return parse(text, limits, cut)
    }

    /** [alreadyCut]: el texto ya se cortó por tamaño al leerlo (la última línea puede estar a medias). */
    fun parse(input: String, limits: M3uLimits = M3uLimits(), alreadyCut: Boolean = false): ParseResult {
        var text = input
        var sizeCut = alreadyCut
        // Límite de tamaño también para texto pegado (en caracteres).
        if (text.length > limits.maxBytes) { text = text.take(limits.maxBytes.toInt()); sizeCut = true }
        if (text.startsWith('﻿')) text = text.substring(1)

        val entries = ArrayList<IptvEntry>()
        val invalid = ArrayList<InvalidLine>()
        var invalidCount = 0
        val epg = LinkedHashSet<String>()
        var hasHeader = false
        var seenContent = false
        var pending: Pending? = null
        var limit: LimitHit? = if (sizeCut) LimitHit.SIZE else null

        fun bad(line: Int, reason: String, raw: String) {
            invalidCount++
            if (invalid.size < limits.maxInvalidDetails) invalid += InvalidLine(line, reason, UrlSecrets.maskText(raw.take(160)))
        }

        val lines = text.split("\r\n", "\n", "\r")
        // Si el texto no acaba en salto de línea, la última línea puede estar cortada.
        val endsClean = text.isEmpty() || text.endsWith("\n") || text.endsWith("\r")
        for ((idx, rawLine) in lines.withIndex()) {
            val lineNo = idx + 1
            val line = rawLine.trim().trimStart('﻿')
            if (line.isEmpty()) continue
            if (line.length > limits.maxLineLength) { bad(lineNo, "Línea demasiado larga", line); continue }
            if (!seenContent) {
                seenContent = true
                if (line.startsWith("#EXTM3U", ignoreCase = true)) {
                    hasHeader = true
                    val attrs = attributes(line.substring(7))
                    EPG_KEYS.forEach { k -> attrs[k]?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.forEach { epg += it } }
                    continue
                }
            }
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    pending?.let { bad(it.line, "#EXTINF sin URL", it.raw) }
                    pending = parseExtinf(line, lineNo) ?: run { bad(lineNo, "#EXTINF mal formado", line); null }
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    val g = IptvNormalize.group(line.substring(8))
                    pending?.let { if (it.group == null) pending = it.copy(group = g) }
                }
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    // Cabecera repetida (listas concatenadas): se aprovechan sus guías.
                    val attrs = attributes(line.substring(7))
                    EPG_KEYS.forEach { k -> attrs[k]?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.forEach { epg += it } }
                }
                line.startsWith("#") -> Unit // #EXTVLCOPT, #KODIPROP, #EXT-X-…, comentarios: se ignoran.
                else -> {
                    val isLast = idx == lines.lastIndex
                    when {
                        line.any { it.isWhitespace() } -> bad(lineNo, "URL con espacios", line)
                        !SCHEME.matches(line) -> bad(lineNo, if (line.contains("://")) "URL mal formada" else "URL relativa o texto suelto", line)
                        isLast && !endsClean && sizeCut -> bad(lineNo, "URL cortada al final del archivo", line)
                        else -> {
                            if (entries.size >= limits.maxEntries) { limit = LimitHit.ENTRIES; pending = null; break }
                            val p = pending
                            entries += if (p != null) {
                                IptvEntry(
                                    name = p.name ?: p.attrs["tvg-name"]?.let { IptvNormalize.name(it) } ?: IptvNormalize.nameFromUrl(line),
                                    url = line, group = p.group ?: IptvNormalize.group(p.attrs["group-title"]),
                                    tvgId = p.attrs["tvg-id"]?.takeIf { it.isNotBlank() }, tvgName = p.attrs["tvg-name"]?.takeIf { it.isNotBlank() },
                                    logo = (p.attrs["tvg-logo"] ?: p.attrs["logo"])?.takeIf { it.isNotBlank() }, duration = p.duration,
                                    attributes = p.attrs, line = p.line,
                                )
                            } else IptvEntry(name = IptvNormalize.nameFromUrl(line), url = line, line = lineNo)
                            pending = null
                        }
                    }
                }
            }
        }
        var truncated = sizeCut
        pending?.let { bad(it.line, "#EXTINF sin URL (archivo truncado)", it.raw); truncated = true }
        return ParseResult(entries, hasHeader, epg.toList(), invalid, invalidCount, truncated, limit)
    }

    private data class Pending(val line: Int, val raw: String, val duration: Double, val attrs: Map<String, String>, val name: String?, val group: String?)

    /** `#EXTINF:-1 tvg-id="x" group-title="A, B",Nombre, con coma` */
    private fun parseExtinf(line: String, lineNo: Int): Pending? {
        val colon = line.indexOf(':')
        if (colon < 0) return null
        val body = line.substring(colon + 1)
        // La coma del título es la primera fuera de comillas.
        var quote: Char? = null
        var titleComma = -1
        for ((i, c) in body.withIndex()) {
            if (quote != null) { if (c == quote) quote = null; continue }
            if (c == '"' || c == '\'') {
                // Solo abre comillas si va tras «=» (un apóstrofo en un nombre no cuenta).
                val prev = body.substring(0, i).trimEnd().lastOrNull()
                if (prev == '=') quote = c
                continue
            }
            if (c == ',') { titleComma = i; break }
        }
        val head = if (titleComma >= 0) body.substring(0, titleComma) else body
        val title = if (titleComma >= 0) body.substring(titleComma + 1) else null
        val durationToken = head.trimStart().takeWhile { !it.isWhitespace() && it != ',' }
        val duration = durationToken.toDoubleOrNull() ?: -1.0
        val attrs = attributes(head.trimStart().substring(durationToken.length))
        return Pending(lineNo, line, duration, attrs, IptvNormalize.name(title), IptvNormalize.group(attrs["group-title"]))
    }

    private fun attributes(s: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        ATTR.findAll(s).forEach { m ->
            val key = m.groupValues[1].lowercase()
            val value = m.groups[2]?.value ?: m.groups[3]?.value ?: m.groups[4]?.value ?: ""
            out.putIfAbsent(key, value.trim())
        }
        return out
    }
}
