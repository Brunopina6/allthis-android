package com.allthis.core.finder

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant

// ---------------------------------------------------------------------------------------------
// Red: interfaz mínima (las pruebas usan respuestas sintéticas; nunca se llama a la red real).
// ---------------------------------------------------------------------------------------------

data class HttpRequest(val method: String, val url: String, val headers: Map<String, String> = emptyMap(), val maxBytes: Int = 4 * 1024 * 1024)

/** Cabeceras con el nombre en minúsculas. */
data class HttpResponse(val code: Int, val headers: Map<String, String>, val body: String) {
    fun header(name: String): String? = headers[name.lowercase()]
}

fun interface FinderHttp { fun send(req: HttpRequest): HttpResponse }

enum class FinderErrorKind { RATE_LIMITED, NETWORK, NOT_FOUND, AUTH, INVALID, SERVER, CANCELLED }

/** Error con un mensaje para el usuario. Nunca contiene el token. */
class FinderException(message: String, val kind: FinderErrorKind, val resetAt: Long? = null, cause: Throwable? = null) : Exception(message, cause)

/** HttpURLConnection sin bibliotecas extra (mismo estilo que core-cloud y core-data). El token nunca se registra. */
class UrlConnectionFinderHttp(private val userAgent: String) : FinderHttp {
    override fun send(req: HttpRequest): HttpResponse {
        val c = try { URL(req.url).openConnection() as HttpURLConnection } catch (e: IOException) {
            throw FinderException("Sin conexión", FinderErrorKind.NETWORK, cause = e)
        }
        try {
            c.requestMethod = req.method
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", userAgent)
            req.headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            val code = c.responseCode
            val headers = c.headerFields.filterKeys { it != null }.mapKeys { it.key.lowercase() }.mapValues { it.value.joinToString(", ") }
            if (req.method == "HEAD") return HttpResponse(code, headers, "")
            val stream = if (code >= 400) c.errorStream else c.inputStream
            val body = stream?.use { s ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = s.read(buf); if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > req.maxBytes) throw FinderException("Respuesta demasiado grande", FinderErrorKind.INVALID)
                }
                out.toString(Charsets.UTF_8.name())
            }.orEmpty()
            return HttpResponse(code, headers, body)
        } catch (e: FinderException) {
            throw e
        } catch (e: IOException) {
            throw FinderException("Sin conexión o el servidor no responde", FinderErrorKind.NETWORK, cause = e)
        } finally {
            c.disconnect()
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Límite de tasa (cabeceras X-RateLimit-*). GitHub sin token: 60 peticiones/h (core) y 10/min (search).
// ---------------------------------------------------------------------------------------------

data class RateLimit(val resource: String, val limit: Int, val remaining: Int, val resetAtMillis: Long, val observedAt: Long) {
    fun exhausted(now: Long): Boolean = remaining <= 0 && now < resetAtMillis

    companion object {
        fun from(headers: Map<String, String>, now: Long): RateLimit? {
            val h = headers.mapKeys { it.key.lowercase() }
            val limit = h["x-ratelimit-limit"]?.trim()?.toIntOrNull() ?: return null
            val remaining = h["x-ratelimit-remaining"]?.trim()?.toIntOrNull() ?: return null
            val reset = h["x-ratelimit-reset"]?.trim()?.toLongOrNull()?.times(1000) ?: (now + 3_600_000)
            return RateLimit(h["x-ratelimit-resource"]?.trim()?.ifEmpty { null } ?: "core", limit, remaining, reset, now)
        }
    }
}

/** Recuerda el último límite visto de cada recurso y frena antes de gastar una petición que fallaría. */
class RateLimitTracker {
    private val limits = LinkedHashMap<String, RateLimit>()
    /** Bloqueo por «Retry-After» (límite secundario). */
    private var retryAfterUntil: Long = 0

    @Synchronized fun update(headers: Map<String, String>, now: Long) {
        RateLimit.from(headers, now)?.let { limits[it.resource] = it }
        headers.entries.firstOrNull { it.key.equals("retry-after", true) }?.value?.trim()?.toLongOrNull()?.let {
            retryAfterUntil = now + it.coerceIn(1, 3600) * 1000
        }
    }

    @Synchronized fun get(resource: String): RateLimit? = limits[resource]
    @Synchronized fun all(): List<RateLimit> = limits.values.toList()

    /** null si se puede pedir; si no, el momento en que se podrá. */
    @Synchronized fun blockedUntil(resource: String, now: Long): Long? {
        if (now < retryAfterUntil) return retryAfterUntil
        val l = limits[resource] ?: return null
        return if (l.exhausted(now)) l.resetAtMillis else null
    }

    @Synchronized fun clear() { limits.clear(); retryAfterUntil = 0 }
}

/** Cabecera Link de paginación: `<https://…&page=2>; rel="next", <…>; rel="last"`. */
object LinkHeader {
    private val PART = Regex("<([^>]+)>\\s*;\\s*rel=\"?([a-zA-Z ]+)\"?")

    fun parse(header: String?): Map<String, String> {
        header ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        PART.findAll(header).forEach { m -> m.groupValues[2].split(' ').filter { it.isNotBlank() }.forEach { out[it] = m.groupValues[1] } }
        return out
    }

    fun next(header: String?): String? = parse(header)["next"]

    /** Número de página de una URL (`page=3`). */
    fun pageOf(url: String?): Int? = url?.let { Regex("[?&]page=(\\d+)").find(it)?.groupValues?.get(1)?.toIntOrNull() }
}

// ---------------------------------------------------------------------------------------------
// Modelos y lector del JSON de la API REST de GitHub.
// ---------------------------------------------------------------------------------------------

data class GhRepo(
    val fullName: String,
    val description: String?,
    val htmlUrl: String?,
    val stars: Long?,
    val license: String?,
    val archived: Boolean,
    val pushedAt: Long?,
)

data class GhAsset(
    val name: String,
    val sizeBytes: Long?,
    val downloadCount: Long?,
    val contentType: String?,
    /** Fecha de subida del archivo (`created_at` del asset). */
    val createdAt: Long?,
    val updatedAt: Long?,
    val downloadUrl: String?,
    val uploader: String?,
)

data class GhRelease(
    val tag: String,
    val name: String?,
    val prerelease: Boolean,
    val draft: Boolean,
    /** Fecha de publicación (`published_at`; null en borradores o si GitHub no la da). */
    val publishedAt: Long?,
    val createdAt: Long?,
    val htmlUrl: String?,
    val author: String?,
    val assets: List<GhAsset>,
)

data class RepoPage(val total: Long, val incomplete: Boolean, val repos: List<GhRepo>)

data class ReleasePage(val releases: List<GhRelease>, val nextPage: Int?)

object GitHubParser {
    fun date(s: String?): Long? = s?.takeIf { it.isNotBlank() }?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

    fun repos(json: String): RepoPage {
        val root = MiniJson.parse(json).obj() ?: throw FinderException("Respuesta de GitHub no válida", FinderErrorKind.INVALID)
        val items = root["items"].arr().orEmpty().mapNotNull { repo(it.obj()) }
        return RepoPage(root.long("total_count") ?: items.size.toLong(), root.bool("incomplete_results") ?: false, items)
    }

    fun repo(o: Map<String, Any?>?): GhRepo? {
        o ?: return null
        val full = o.str("full_name") ?: return null
        return GhRepo(
            full, o.str("description"), o.str("html_url"), o.long("stargazers_count"),
            o["license"].obj()?.let { it.str("spdx_id")?.takeIf { s -> s != "NOASSERTION" } ?: it.str("name") },
            o.bool("archived") ?: false, date(o.str("pushed_at")),
        )
    }

    fun releases(json: String): List<GhRelease> {
        val arr = MiniJson.parse(json).arr() ?: throw FinderException("Respuesta de GitHub no válida", FinderErrorKind.INVALID)
        return arr.mapNotNull { release(it.obj()) }
    }

    fun release(o: Map<String, Any?>?): GhRelease? {
        o ?: return null
        val tag = o.str("tag_name") ?: return null
        return GhRelease(
            tag = tag, name = o.str("name"), prerelease = o.bool("prerelease") ?: false, draft = o.bool("draft") ?: false,
            publishedAt = date(o.str("published_at")), createdAt = date(o.str("created_at")), htmlUrl = o.str("html_url"),
            author = o["author"].obj()?.str("login"),
            assets = o["assets"].arr().orEmpty().mapNotNull { a ->
                val m = a.obj() ?: return@mapNotNull null
                val name = m.str("name") ?: return@mapNotNull null
                GhAsset(
                    name, m.long("size")?.takeIf { it >= 0 }, m.long("download_count"), m.str("content_type"),
                    date(m.str("created_at")), date(m.str("updated_at")), m.str("browser_download_url"), m["uploader"].obj()?.str("login"),
                )
            },
        )
    }

    /**
     * Pasa las publicaciones de un repositorio a archivos. Los borradores no se muestran; los archivos de sumas
     * (SHA256SUMS, *.sha256) no salen como resultado: acompañan a los demás para verificar la descarga.
     */
    fun toFiles(repo: String, releases: List<GhRelease>, indexedAt: Long, license: String? = null): List<FoundFile> =
        releases.filter { !it.draft }.flatMap { r ->
            val names = r.assets.map { it.name }
            r.assets.filter { it.downloadUrl != null && FileKinds.byName(it.name) != FileKind.CHECKSUM }.map { a ->
                val checks = Sha256.sumsCandidates(a.name, names).mapNotNull { n -> r.assets.firstOrNull { it.name == n }?.downloadUrl?.let { ChecksumAsset(n, it) } }
                FoundFile(
                    name = a.name, kind = FileKinds.byName(a.name), sizeBytes = a.sizeBytes,
                    version = VersionDetector.forAsset(r.tag, a.name), tag = r.tag, releaseName = r.name, prerelease = r.prerelease,
                    publishedAt = r.publishedAt, uploadedAt = a.createdAt, indexedAt = indexedAt,
                    project = repo, author = r.author ?: a.uploader, pageUrl = r.htmlUrl, downloadUrl = a.downloadUrl!!,
                    downloads = a.downloadCount, contentType = a.contentType, source = SourceId.GITHUB, checksums = checks, license = license,
                )
            }
        }
}

// ---------------------------------------------------------------------------------------------
// Cliente de la API REST oficial (https://docs.github.com/rest). Sin token: datos públicos y 60 peticiones/h.
// ---------------------------------------------------------------------------------------------

sealed interface Conditional<out T> {
    data class Fresh<T>(val value: T, val etag: String?) : Conditional<T>
    data object NotModified : Conditional<Nothing>
}

class GitHubClient(
    private val http: FinderHttp,
    private val token: () -> String? = { null },
    private val now: () -> Long = System::currentTimeMillis,
    val rate: RateLimitTracker = RateLimitTracker(),
) {
    companion object {
        const val API = "https://api.github.com"
        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        private val SAFE_REPO = Regex("^[A-Za-z0-9-]{1,39}/[A-Za-z0-9._-]{1,100}$")
    }

    private fun headers(extra: Map<String, String> = emptyMap()): Map<String, String> {
        val h = linkedMapOf("Accept" to "application/vnd.github+json", "X-GitHub-Api-Version" to "2022-11-28")
        token()?.trim()?.takeIf { it.isNotEmpty() }?.let { h["Authorization"] = "Bearer $it" }
        return h + extra
    }

    private fun call(resource: String, url: String, extra: Map<String, String> = emptyMap()): HttpResponse {
        rate.blockedUntil(resource, now())?.let {
            throw FinderException("Límite de GitHub alcanzado: espera a que se reinicie", FinderErrorKind.RATE_LIMITED, it)
        }
        val res = http.send(HttpRequest("GET", url, headers(extra)))
        rate.update(res.headers, now())
        if (res.code in 200..299 || res.code == 304) return res
        val message = runCatching { MiniJson.parse(res.body).obj()?.str("message") }.getOrNull().orEmpty()
        val limit = RateLimit.from(res.headers, now())
        throw when {
            res.code == 401 -> FinderException("GitHub no acepta el token guardado: revísalo o bórralo", FinderErrorKind.AUTH)
            (res.code == 403 || res.code == 429) && (limit?.remaining == 0 || message.contains("rate limit", true) || res.header("retry-after") != null) ->
                FinderException("Límite de GitHub alcanzado: espera a que se reinicie", FinderErrorKind.RATE_LIMITED, rate.blockedUntil(resource, now()) ?: limit?.resetAtMillis)
            res.code == 403 -> FinderException("GitHub ha denegado la petición", FinderErrorKind.AUTH)
            res.code == 404 -> FinderException("No existe o no es público", FinderErrorKind.NOT_FOUND)
            res.code == 422 -> FinderException("La búsqueda no es válida para GitHub", FinderErrorKind.INVALID)
            res.code >= 500 -> FinderException("GitHub no responde ahora", FinderErrorKind.SERVER)
            else -> FinderException("GitHub respondió ${res.code}", FinderErrorKind.SERVER)
        }
    }

    /** Busca repositorios (recurso «search», 10/min sin token). */
    fun searchRepositories(query: String, page: Int = 1, perPage: Int = 5): RepoPage {
        val q = query.trim().take(200)
        if (q.isEmpty()) return RepoPage(0, false, emptyList())
        val url = "$API/search/repositories?q=${enc("$q in:name,description,topics")}&per_page=${perPage.coerceIn(1, 50)}&page=${page.coerceIn(1, 100)}"
        return GitHubParser.repos(call("search", url).body)
    }

    fun repository(fullName: String): GhRepo {
        require(SAFE_REPO.matches(fullName)) { "Repositorio no válido" }
        return GitHubParser.repo(MiniJson.parse(call("core", "$API/repos/$fullName").body).obj())
            ?: throw FinderException("Respuesta de GitHub no válida", FinderErrorKind.INVALID)
    }

    /** Publicaciones con sus archivos, paginadas con la cabecera Link. */
    fun releases(fullName: String, page: Int = 1, perPage: Int = 10): ReleasePage {
        require(SAFE_REPO.matches(fullName)) { "Repositorio no válido" }
        val res = call("core", "$API/repos/$fullName/releases?per_page=${perPage.coerceIn(1, 100)}&page=${page.coerceIn(1, 1000)}")
        return ReleasePage(GitHubParser.releases(res.body), LinkHeader.pageOf(LinkHeader.next(res.header("link"))))
    }

    /** Para el seguimiento: petición condicional con ETag (un 304 no gasta límite cuando nada cambió). */
    fun releasesIfChanged(fullName: String, etag: String?, perPage: Int = 10): Conditional<List<GhRelease>> {
        require(SAFE_REPO.matches(fullName)) { "Repositorio no válido" }
        val res = call("core", "$API/repos/$fullName/releases?per_page=$perPage", etag?.let { mapOf("If-None-Match" to it) } ?: emptyMap())
        if (res.code == 304) return Conditional.NotModified
        return Conditional.Fresh(GitHubParser.releases(res.body), res.header("etag"))
    }
}
