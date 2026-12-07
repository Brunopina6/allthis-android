package com.allthis.core.finder

import com.allthis.core.common.text.Fuzzy
import com.allthis.core.common.text.TextNormalizer
import kotlin.math.ln

enum class MatchMode(val label: String) { ALL_WORDS("Todas las palabras"), EXACT("Exacta"), APPROX("Aproximada") }

/** Coincidencia y relevancia de un archivo con la consulta. Sin IA: palabras normalizadas y distancia de edición. */
object QueryMatcher {
    private fun words(s: String?) = s?.let { TextNormalizer.words(it) }.orEmpty()

    /** Puntuación (mayor = más relevante) o null si no coincide. Una consulta vacía coincide con todo (puntuación 0). */
    fun score(query: String, mode: MatchMode, f: FoundFile): Double? {
        val q = words(query)
        if (q.isEmpty()) return 0.0
        val name = words(FileKinds.stripExtension(f.name))
        val project = words(f.project?.replace('/', ' '))
        val extra = words(listOfNotNull(f.releaseName, f.tag).joinToString(" "))
        val base = when (mode) {
            MatchMode.EXACT -> exact(q, name, project, extra)
            MatchMode.ALL_WORDS -> allWords(q, name, project, extra)
            MatchMode.APPROX -> approx(q, name + project + extra, name)
        } ?: return null
        // Pequeños desempates: versiones finales y archivos más descargados primero.
        val bonus = (if (!f.prerelease) 2.0 else 0.0) + (f.downloads?.let { ln(1.0 + it) } ?: 0.0) / 4
        return base + bonus
    }

    private fun containsPhrase(hay: List<String>, q: List<String>): Boolean =
        hay.size >= q.size && (0..hay.size - q.size).any { i -> q.indices.all { hay[i + it] == q[it] } }

    private fun exact(q: List<String>, name: List<String>, project: List<String>, extra: List<String>): Double? = when {
        name == q -> 100.0
        containsPhrase(name, q) -> 80.0
        containsPhrase(project, q) -> 60.0
        containsPhrase(extra, q) -> 40.0
        else -> null
    }

    private fun allWords(q: List<String>, name: List<String>, project: List<String>, extra: List<String>): Double? {
        val all = name + project + extra
        if (!q.all { w -> all.any { it.startsWith(w) } }) return null
        val inName = q.count { w -> name.any { it.startsWith(w) } }
        return 50.0 + inName * 10 + (if (containsPhrase(name, q)) 15 else 0)
    }

    private fun approx(q: List<String>, all: List<String>, name: List<String>): Double? {
        var total = 0.0
        for (w in q) {
            val max = Fuzzy.allowedErrors(w).coerceAtLeast(if (w.length >= 3) 1 else 0)
            val best = all.minOfOrNull { t ->
                if (t.startsWith(w)) 0 else {
                    val cut = if (t.length > w.length + max) t.substring(0, w.length) else t
                    Fuzzy.distance(w, cut, max)
                }
            } ?: return null
            if (best > max) return null
            total += 10.0 - best * 3 + (if (name.any { Fuzzy.distance(w, it.take(w.length + max), max) <= max }) 5 else 0)
        }
        return 20.0 + total
    }
}

/** Filtros. Vacío = sin filtrar. La fecha filtra por PUBLICACIÓN; sin fecha conocida no entra si hay filtro de fecha. */
data class FinderFilter(
    val sources: Set<SourceId> = emptySet(),
    val kinds: Set<FileKind> = emptySet(),
    val publishedFrom: Long? = null,
    val publishedTo: Long? = null,
    val minVersion: String? = null,
    val maxVersion: String? = null,
    val includePrerelease: Boolean = true,
) {
    val active: Boolean get() = sources.isNotEmpty() || kinds.isNotEmpty() || publishedFrom != null || publishedTo != null ||
        !minVersion.isNullOrBlank() || !maxVersion.isNullOrBlank() || !includePrerelease

    fun accepts(f: FoundFile): Boolean {
        if (sources.isNotEmpty() && f.sources.none { it in sources }) return false
        if (kinds.isNotEmpty() && f.kind !in kinds) return false
        if (!includePrerelease && (f.prerelease || f.version.isPrerelease)) return false
        if (publishedFrom != null || publishedTo != null) {
            val p = f.publishedAt ?: return false
            if (publishedFrom != null && p < publishedFrom) return false
            if (publishedTo != null && p > publishedTo) return false
        }
        val min = minVersion?.takeIf { it.isNotBlank() }?.let(Version::parse)?.takeIf { it.known }
        val max = maxVersion?.takeIf { it.isNotBlank() }?.let(Version::parse)?.takeIf { it.known }
        if (min != null || max != null) {
            if (!f.version.known) return false
            if (min != null && f.version < min) return false
            if (max != null && f.version > max) return false
        }
        return true
    }
}

enum class SortKey(val label: String) { RELEVANCE("Relevancia"), DATE("Fecha de publicación"), NAME("Nombre"), VERSION("Versión"), SIZE("Tamaño") }

data class SortOrder(val key: SortKey = SortKey.RELEVANCE, val ascending: Boolean = false)

data class Scored(val file: FoundFile, val score: Double)

object Sorter {
    /** Ordena; los valores desconocidos (sin fecha, sin tamaño, versión desconocida) van al final en los dos sentidos. */
    fun sort(items: List<Scored>, order: SortOrder): List<Scored> {
        fun <K : Comparable<K>> by(key: (Scored) -> K?): List<Scored> {
            val (known, unknown) = items.partition { key(it) != null }
            val sorted = known.sortedWith(compareBy<Scored> { key(it)!! }.thenBy { it.file.name.lowercase() })
            return (if (order.ascending) sorted else sorted.reversed()) + unknown
        }
        return when (order.key) {
            SortKey.RELEVANCE -> by { it.score }
            SortKey.DATE -> by { it.file.publishedAt ?: it.file.uploadedAt }
            SortKey.NAME -> by { TextNormalizer.normalize(it.file.name) }
            SortKey.SIZE -> by { it.file.sizeBytes }
            SortKey.VERSION -> VersionSort.sort(items, order.ascending) { it.file.version }
        }
    }

    fun apply(query: String, mode: MatchMode, filter: FinderFilter, order: SortOrder, files: List<FoundFile>): List<Scored> =
        sort(files.filter(filter::accepts).mapNotNull { f -> QueryMatcher.score(query, mode, f)?.let { Scored(f, it) } }, order)
}

/** Variantes (misma versión de un proyecto en distintas arquitecturas) agrupadas, sin perder las fuentes de los duplicados. */
data class FileGroup(val key: String, val project: String?, val version: Version, val tag: String?, val files: List<FoundFile>) {
    val archs: List<String> get() = files.mapNotNull { it.arch }.distinct()
    val head: FoundFile get() = files.first()
}

object Grouping {
    private fun norm(s: String?) = TextNormalizer.normalize(s.orEmpty())

    /**
     * Junta duplicados: mismo enlace de descarga, o mismo nombre y mismo tamaño conocido (en otra fuente o espejo).
     * El resultado conserva TODOS los orígenes y el primer dato no nulo de cada fecha.
     */
    fun dedupe(files: List<FoundFile>): List<FoundFile> {
        val out = ArrayList<FoundFile>()
        val byUrl = HashMap<String, Int>()
        val byNameSize = HashMap<String, Int>()
        for (f in files) {
            val nsKey = f.sizeBytes?.takeIf { it > 0 }?.let { "${norm(f.name)}|$it" }
            val idx = byUrl[f.downloadUrl] ?: nsKey?.let { byNameSize[it] }
            if (idx == null) {
                out += f
                byUrl[f.downloadUrl] = out.lastIndex
                nsKey?.let { byNameSize[it] = out.lastIndex }
            } else {
                val a = out[idx]
                out[idx] = a.copy(
                    origins = (a.origins + f.origins).distinctBy { it.source to it.downloadUrl },
                    publishedAt = a.publishedAt ?: f.publishedAt,
                    uploadedAt = a.uploadedAt ?: f.uploadedAt,
                    downloads = listOfNotNull(a.downloads, f.downloads).maxOrNull(),
                    checksums = (a.checksums + f.checksums).distinctBy { it.url },
                )
                byUrl[f.downloadUrl] = idx
            }
        }
        return out
    }

    /** Clave de variante: proyecto + versión + nombre sin arquitectura ni versión + tipo. */
    fun variantKey(f: FoundFile): String {
        val base = FileKinds.stripExtension(Arch.strip(f.name)).lowercase()
            .replace(f.tag.orEmpty().lowercase().removePrefix("v"), "")
            .replace(f.version.normalized.lowercase(), "")
            .replace(Regex("[^a-z]+"), "")
        return listOf(norm(f.project), f.version.normalized.lowercase(), base, f.kind.name).joinToString("|")
    }

    /** Agrupa manteniendo el orden del primer archivo de cada grupo (el orden elegido por el usuario). */
    fun group(files: List<FoundFile>): List<FileGroup> {
        val map = LinkedHashMap<String, MutableList<FoundFile>>()
        dedupe(files).forEach { map.getOrPut(variantKey(it)) { mutableListOf() } += it }
        return map.map { (k, v) -> FileGroup(k, v.first().project, v.first().version, v.first().tag, v) }
    }
}

/** Caché en memoria con caducidad (respuestas de la API; evita gastar el límite al repetir una búsqueda). */
class TtlCache<K, V>(private val ttlMillis: Long, private val maxEntries: Int = 64, private val now: () -> Long = System::currentTimeMillis) {
    private data class Entry<V>(val value: V, val at: Long)
    private val map = LinkedHashMap<K, Entry<V>>(16, 0.75f, true)

    @Synchronized fun get(key: K): V? {
        val e = map[key] ?: return null
        if (now() - e.at > ttlMillis) { map.remove(key); return null }
        return e.value
    }

    @Synchronized fun put(key: K, value: V) {
        map[key] = Entry(value, now())
        while (map.size > maxEntries) map.remove(map.keys.first())
    }

    @Synchronized fun clear() = map.clear()
    @Synchronized fun size() = map.size
}

/** Una página de resultados del buscador federado. */
data class FinderPage(
    val files: List<FoundFile>,
    val page: Int,
    val hasMore: Boolean,
    /** Errores por fuente o repositorio: los demás resultados se muestran igual (resultados parciales). */
    val errors: List<String> = emptyList(),
    val partial: Boolean = false,
    val cancelled: Boolean = false,
    /** Último error de GitHub (para el estado del conector: límite, error…). */
    val githubError: FinderException? = null,
)

/**
 * Buscador federado. GitHub: busca repositorios y lee las publicaciones de los primeros; un «owner/repo» o una URL
 * de github.com va directo a sus publicaciones. Enlaces manuales: se buscan en local.
 * Cada repositorio que termina se entrega con [onPartial]; [cancelled] se consulta entre peticiones.
 */
class FederatedSearch(
    private val github: GitHubClient,
    private val manualLinks: () -> List<ManualLink>,
    private val now: () -> Long = System::currentTimeMillis,
    cacheTtlMillis: Long = 15 * 60_000L,
    private val reposPerPage: Int = 4,
    private val releasesPerRepo: Int = 10,
) {
    private val repoCache = TtlCache<String, RepoPage>(cacheTtlMillis, now = now)
    private val releaseCache = TtlCache<String, ReleasePage>(cacheTtlMillis, now = now)

    fun clearCache() { repoCache.clear(); releaseCache.clear() }

    fun search(
        query: String,
        sources: Set<SourceId>,
        page: Int = 1,
        cancelled: () -> Boolean = { false },
        onPartial: (List<FoundFile>) -> Unit = {},
    ): FinderPage {
        val use = sources.ifEmpty { SourceId.entries.filter { it.implemented }.toSet() }
        val files = ArrayList<FoundFile>()
        val errors = ArrayList<String>()
        var ghError: FinderException? = null
        var hasMore = false
        if (SourceId.MANUAL in use && page == 1) {
            val local = manualLinks().map { it.toFound() }.filter { QueryMatcher.score(query, MatchMode.ALL_WORDS, it) != null || query.isBlank() }
            files += local
            if (local.isNotEmpty()) onPartial(files.toList())
        }
        if (SourceId.GITHUB in use && query.isNotBlank()) {
            val direct = GitHubRepoRef.parse(query)
            val repos: List<Pair<String, String?>> = try {
                if (direct != null) {
                    listOf(direct to null)
                } else {
                    val key = "${query.trim().lowercase()}|$page"
                    val rp = repoCache.get(key) ?: github.searchRepositories(query, page, reposPerPage).also { repoCache.put(key, it) }
                    hasMore = page * reposPerPage < minOf(rp.total, 1000)
                    rp.repos.filter { !it.archived || rp.repos.size == 1 }.map { it.fullName to it.license }
                }
            } catch (e: FinderException) { errors += "GitHub: ${e.message}"; ghError = e; emptyList() }
            for ((repo, license) in repos) {
                if (cancelled()) return FinderPage(files, page, hasMore, errors, partial = true, cancelled = true, githubError = ghError)
                try {
                    val relPage = if (direct != null) page else 1
                    val key = "$repo|$relPage"
                    val rel = releaseCache.get(key) ?: github.releases(repo, relPage, releasesPerRepo).also { releaseCache.put(key, it) }
                    if (direct != null) hasMore = rel.nextPage != null
                    files += GitHubParser.toFiles(repo, rel.releases, now(), license)
                    onPartial(files.toList())
                } catch (e: FinderException) {
                    errors += "$repo: ${e.message}"
                    // Un repositorio roto no es un fallo del conector; el límite, la red o el token sí.
                    if (e.kind == FinderErrorKind.RATE_LIMITED || e.kind == FinderErrorKind.AUTH || e.kind == FinderErrorKind.NETWORK) ghError = e
                    if (e.kind == FinderErrorKind.RATE_LIMITED) break
                }
            }
        }
        return FinderPage(files, page, hasMore, errors, partial = errors.isNotEmpty(), githubError = ghError)
    }
}
