package com.allthis.core.iptv

import java.text.Normalizer as JNormalizer

/** Limpieza de nombres y categorías, clave de URL para duplicados y fusión sin perder nombres ni logotipos. */
object IptvNormalize {
    const val NO_GROUP = "Sin categoría"
    private val SPACES = Regex("""\s+""")
    private val CONTROL = Regex("""[\p{Cc}\p{Cf}&&[^\t]]""")
    private val EDGE_SEPARATORS = Regex("""^[\s|:;\-_=*•·.]+|[\s|:;\-_=*•·.]+$""")

    /** Nombre limpio: sin caracteres de control ni espacios repetidos. null si queda vacío. */
    fun name(raw: String?): String? {
        raw ?: return null
        val s = CONTROL.replace(raw, "").replace(SPACES, " ").trim()
        return s.ifEmpty { null }
    }

    /** Categoría limpia para mostrar («  | DEPORTES |» → «DEPORTES»). null si queda vacía. */
    fun group(raw: String?): String? {
        raw ?: return null
        val s = EDGE_SEPARATORS.replace(CONTROL.replace(raw, "").replace(SPACES, " "), "").trim()
        return s.ifEmpty { null }
    }

    /** Clave de comparación: minúsculas, sin tildes ni espacios repetidos. «Deportes», «DEPORTES » y «deportes» son la misma. */
    fun key(raw: String?): String {
        val g = group(raw) ?: return ""
        val noAccents = JNormalizer.normalize(g, JNormalizer.Form.NFD).replace(Regex("""\p{Mn}+"""), "")
        return noAccents.lowercase()
    }

    /**
     * Unifica las variantes de una misma categoría con la primera forma que aparece en la lista.
     * Las entradas sin categoría quedan en null (la interfaz enseña [NO_GROUP]).
     */
    fun unifyGroups(entries: List<IptvEntry>): List<IptvEntry> {
        val first = LinkedHashMap<String, String>()
        entries.forEach { e -> group(e.group)?.let { g -> first.putIfAbsent(key(g), g) } }
        return entries.map { e ->
            val g = group(e.group)
            val unified = g?.let { first[key(it)] }
            if (unified == e.group) e else e.copy(group = unified)
        }
    }

    /**
     * URL normalizada para detectar duplicados: esquema y servidor en minúsculas, sin puerto por defecto,
     * sin fragmento ni «/» o «?» sobrantes al final. La ruta y la consulta conservan mayúsculas (pueden importar).
     */
    fun urlKey(url: String): String {
        val u = url.trim()
        val sep = u.indexOf("://")
        if (sep <= 0) return u
        val scheme = u.substring(0, sep).lowercase()
        val rest = u.substring(sep + 3).substringBefore('#')
        val authEnd = rest.indexOfFirst { it == '/' || it == '?' }.let { if (it < 0) rest.length else it }
        var authority = rest.substring(0, authEnd)
        val at = authority.lastIndexOf('@')
        val userInfo = if (at >= 0) authority.substring(0, at + 1) else ""
        var host = if (at >= 0) authority.substring(at + 1) else authority
        host = host.lowercase()
        if (scheme == "http" && host.endsWith(":80")) host = host.removeSuffix(":80")
        if (scheme == "https" && host.endsWith(":443")) host = host.removeSuffix(":443")
        authority = userInfo + host
        var tail = rest.substring(authEnd)
        while (tail.endsWith("?") || tail.endsWith("&")) tail = tail.dropLast(1)
        if (tail == "/") tail = ""
        return "$scheme://$authority$tail"
    }

    /** Resultado de quitar duplicados: la primera entrada se queda y acumula nombres y logotipos alternativos. */
    data class Merged(val entries: List<IptvEntry>, val removed: Int)

    fun dedupe(entries: List<IptvEntry>): Merged {
        val byKey = LinkedHashMap<String, IptvEntry>()
        var removed = 0
        entries.forEach { e ->
            val k = urlKey(e.url)
            val prev = byKey[k]
            if (prev == null) { byKey[k] = e; return@forEach }
            removed++
            val names = (prev.altNames + listOfNotNull(e.name) + e.altNames).filter { it != prev.name }.distinct()
            val logos = (prev.altLogos + listOfNotNull(e.logo) + e.altLogos).filter { it != prev.logo }.distinct()
            byKey[k] = prev.copy(
                altNames = names, altLogos = logos,
                // Lo que la primera no tenía se completa con la duplicada.
                group = prev.group ?: e.group, tvgId = prev.tvgId ?: e.tvgId, tvgName = prev.tvgName ?: e.tvgName,
                logo = prev.logo ?: e.logo,
            ).let { m -> if (prev.logo == null && e.logo != null) m.copy(altLogos = logos.filter { it != e.logo }) else m }
        }
        return Merged(byKey.values.toList(), removed)
    }

    /** Nombre para una URL sin #EXTINF: el último trozo de la ruta o el servidor (nunca credenciales). */
    fun nameFromUrl(url: String): String {
        val masked = UrlSecrets.mask(url)
        val rest = masked.substringAfter("://").substringBefore('?').substringBefore('#')
        val host = rest.substringBefore('/').substringAfterLast('@')
        val last = rest.substringAfter('/', "").trimEnd('/').substringAfterLast('/')
        return when {
            last.isNotEmpty() && UrlSecrets.MASK !in last -> "$host · $last"
            else -> host.ifEmpty { "Canal sin nombre" }
        }
    }
}
