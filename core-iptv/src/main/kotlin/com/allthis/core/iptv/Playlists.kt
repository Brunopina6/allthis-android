package com.allthis.core.iptv

import java.text.Normalizer

/** Un canal guardado: la entrada, si es favorito y su historial local de comprobaciones (las últimas [HISTORY]). */
data class IptvChannel(
    val id: String,
    val entry: IptvEntry,
    val favorite: Boolean = false,
    val importedAt: Long = 0,
    val history: List<CheckResult> = emptyList(),
) {
    val last: CheckResult? get() = history.lastOrNull()
    val groupLabel: String get() = entry.group ?: IptvNormalize.NO_GROUP

    fun withResult(r: CheckResult) = copy(history = (history + r).takeLast(HISTORY))

    override fun toString(): String = "IptvChannel(id=$id, entry=$entry, favorite=$favorite)"

    companion object { const val HISTORY = 10 }
}

/** Una pasada de comprobación (para el historial de la lista). Solo recuentos. */
data class CheckRun(val at: Long, val total: Int, val counts: Map<CheckStatus, Int>, val cancelled: Boolean)

data class IptvPlaylist(
    val id: String,
    val name: String,
    val importedAt: Long,
    val source: ImportSource,
    val channels: List<IptvChannel>,
    val epgUrls: List<String> = emptyList(),
    /** El usuario marcó «Tengo permiso para comprobar esta lista». Sin esto no se hace ninguna petición. */
    val permissionConfirmed: Boolean = false,
    /** El usuario marcó «es un equipo de mi red»: se permiten IP privadas y loopback. */
    val localNetwork: Boolean = false,
    val invalidLines: Int = 0,
    val runs: List<CheckRun> = emptyList(),
) {
    val withSecrets: Int get() = channels.count { it.entry.hasSecrets }
    override fun toString(): String = "IptvPlaylist(id=$id, name=$name, channels=${channels.size})"

    companion object {
        const val MAX_RUNS = 20

        fun build(id: String, name: String, now: Long, source: ImportSource, preview: ImportPreview, newId: (Int) -> String): IptvPlaylist =
            IptvPlaylist(
                id = id, name = name, importedAt = now, source = source,
                channels = preview.entries.mapIndexed { i, e -> IptvChannel(newId(i), e, importedAt = now) },
                epgUrls = preview.epgUrls, invalidLines = preview.invalidCount,
            )
    }
}

enum class ChannelSort(val label: String) { NAME("Nombre"), CATEGORY("Categoría"), IMPORTED("Importación"), STATUS("Estado"), LATENCY("Latencia") }

data class ChannelFilter(
    val text: String = "",
    val group: String? = null,
    val status: CheckStatus? = null,
    val onlyFavorites: Boolean = false,
    val onlyUnchecked: Boolean = false,
)

/** Orden, filtros y buscador interno (sin tildes ni mayúsculas). La URL no se busca: puede llevar secretos. */
object ChannelQuery {
    private fun fold(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("""\p{Mn}+"""), "").lowercase()

    fun apply(channels: List<IptvChannel>, filter: ChannelFilter, sort: ChannelSort): List<IptvChannel> {
        val q = fold(filter.text.trim())
        val groupKey = filter.group?.let { IptvNormalize.key(it) }
        val filtered = channels.filter { c ->
            (!filter.onlyFavorites || c.favorite) &&
                (!filter.onlyUnchecked || c.last == null) &&
                (filter.status == null || c.last?.status == filter.status) &&
                (groupKey == null || IptvNormalize.key(c.groupLabel) == groupKey) &&
                (q.isEmpty() || listOfNotNull(c.entry.name, c.entry.group, c.entry.tvgName, c.entry.tvgId).plus(c.entry.altNames).any { fold(it).contains(q) })
        }
        val byName = compareBy<IptvChannel> { fold(it.entry.name) }
        val cmp: Comparator<IptvChannel> = when (sort) {
            ChannelSort.NAME -> byName
            ChannelSort.CATEGORY -> compareBy<IptvChannel> { if (it.entry.group == null) 1 else 0 }.thenBy { fold(it.groupLabel) }.then(byName)
            ChannelSort.IMPORTED -> compareByDescending<IptvChannel> { it.importedAt }.thenBy { it.entry.line }
            ChannelSort.STATUS -> compareBy<IptvChannel> { it.last?.status?.ordinal ?: Int.MAX_VALUE }.then(byName)
            ChannelSort.LATENCY -> compareBy<IptvChannel> { c -> c.last?.takeIf { it.status.ok }?.latencyMs ?: Long.MAX_VALUE }.then(byName)
        }
        return filtered.sortedWith(cmp)
    }

    /** Categorías con su número de canales, en el orden de la lista. */
    fun groups(channels: List<IptvChannel>): List<Pair<String, Int>> {
        val counts = LinkedHashMap<String, Pair<String, Int>>()
        channels.forEach { c ->
            val k = IptvNormalize.key(c.groupLabel)
            val prev = counts[k]
            counts[k] = (prev?.first ?: c.groupLabel) to ((prev?.second ?: 0) + 1)
        }
        return counts.values.toList()
    }

    fun summary(channels: List<IptvChannel>): Map<CheckStatus, Int> =
        channels.mapNotNull { it.last?.status }.groupingBy { it }.eachCount()
}

/** Exportación a M3U. Por defecto SIN credenciales (ver [UrlSecrets.strip]). */
object M3uWriter {
    fun write(name: String?, channels: List<IptvChannel>, epgUrls: List<String>, includeCredentials: Boolean = false): String {
        fun u(url: String) = if (includeCredentials) url else UrlSecrets.strip(url)
        fun clean(s: String) = s.replace('"', '\'').replace(Regex("""[\r\n]+"""), " ").trim()
        val sb = StringBuilder("#EXTM3U")
        if (epgUrls.isNotEmpty()) sb.append(" url-tvg=\"").append(clean(epgUrls.joinToString(",") { u(it) })).append('"')
        sb.append('\n')
        if (!name.isNullOrBlank()) sb.append("#PLAYLIST:").append(clean(name)).append('\n')
        channels.forEach { c ->
            val e = c.entry
            sb.append("#EXTINF:").append(if (e.duration == -1.0 || e.duration.isNaN()) "-1" else e.duration.toBigDecimal().stripTrailingZeros().toPlainString())
            e.tvgId?.let { sb.append(" tvg-id=\"").append(clean(it)).append('"') }
            e.tvgName?.let { sb.append(" tvg-name=\"").append(clean(it)).append('"') }
            e.logo?.let { sb.append(" tvg-logo=\"").append(clean(u(it))).append('"') }
            e.group?.let { sb.append(" group-title=\"").append(clean(it)).append('"') }
            sb.append(',').append(clean(e.name)).append('\n')
            sb.append(u(e.url).trim()).append('\n')
        }
        return sb.toString()
    }
}
