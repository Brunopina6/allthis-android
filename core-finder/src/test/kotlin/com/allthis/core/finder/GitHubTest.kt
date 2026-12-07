package com.allthis.core.finder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Lector del JSON de la API REST de GitHub y cliente con respuestas SINTÉTICAS (fixtures escritos a mano con la forma
 * documentada de la API). Ninguna prueba sale a la red.
 */
class GitHubTest {
    private val releasesJson = """
        [
          {
            "tag_name": "v2.10.0", "name": "Versión 2.10", "draft": false, "prerelease": false,
            "created_at": "2024-03-01T10:00:00Z", "published_at": "2024-03-02T12:00:00Z",
            "html_url": "https://github.com/acme/tool/releases/tag/v2.10.0",
            "author": { "login": "dev1" },
            "assets": [
              { "name": "tool-2.10.0-arm64-v8a.apk", "size": 1048576, "download_count": 42, "content_type": "application/vnd.android.package-archive",
                "created_at": "2024-03-02T11:58:00Z", "updated_at": "2024-03-02T11:59:00Z",
                "browser_download_url": "https://github.com/acme/tool/releases/download/v2.10.0/tool-2.10.0-arm64-v8a.apk",
                "uploader": { "login": "ci-bot" } },
              { "name": "tool-2.10.0-x86_64.apk", "size": 1100000,
                "browser_download_url": "https://github.com/acme/tool/releases/download/v2.10.0/tool-2.10.0-x86_64.apk" },
              { "name": "SHA256SUMS", "size": 200, "browser_download_url": "https://github.com/acme/tool/releases/download/v2.10.0/SHA256SUMS" }
            ]
          },
          {
            "tag_name": "v3.0.0-rc.1", "name": null, "draft": false, "prerelease": true,
            "created_at": "2024-04-01T00:00:00Z", "published_at": null,
            "assets": [ { "name": "tool-3.0.0-rc.1.zip", "size": null, "browser_download_url": "https://github.com/acme/tool/releases/download/v3.0.0-rc.1/tool-3.0.0-rc.1.zip", "created_at": "no-es-fecha" } ]
          },
          { "tag_name": "v4-draft", "draft": true, "assets": [ { "name": "x.apk", "browser_download_url": "https://github.com/x.apk" } ] },
          { "name": "sin etiqueta" },
          "basura",
          { "tag_name": "v1.0", "unknown_field": { "nested": [1, 2, {"a": true}] }, "assets": [ { "size": 5 }, { "name": "sin-url.apk" } ] }
        ]
    """.trimIndent()

    @Test fun publicacionesConCamposAusentesYFechasNulas() {
        val rel = GitHubParser.releases(releasesJson)
        assertEquals(listOf("v2.10.0", "v3.0.0-rc.1", "v4-draft", "v1.0"), rel.map { it.tag })
        val r0 = rel[0]
        assertEquals(GitHubParser.date("2024-03-02T12:00:00Z"), r0.publishedAt)
        assertEquals("dev1", r0.author)
        assertEquals(3, r0.assets.size)
        assertEquals(42L, r0.assets[0].downloadCount)
        assertNull(r0.assets[1].downloadCount)
        assertNull(r0.assets[1].createdAt)
        val r1 = rel[1]
        assertNull("published_at nulo se queda nulo", r1.publishedAt)
        assertTrue(r1.prerelease)
        assertNull(r1.name)
        assertNull(r1.assets[0].sizeBytes)
        assertNull("fecha no válida → nula, no inventada", r1.assets[0].createdAt)
        assertTrue(rel[2].draft)

        val files = GitHubParser.toFiles("acme/tool", rel, indexedAt = 7, license = "MIT")
        // Borrador fuera, SHA256SUMS fuera de los resultados, asset sin nombre o sin URL fuera.
        assertEquals(listOf("tool-2.10.0-arm64-v8a.apk", "tool-2.10.0-x86_64.apk", "tool-3.0.0-rc.1.zip"), files.map { it.name })
        val apk = files[0]
        assertEquals(GitHubParser.date("2024-03-02T12:00:00Z"), apk.publishedAt)
        assertEquals(GitHubParser.date("2024-03-02T11:58:00Z"), apk.uploadedAt)
        assertEquals(7L, apk.indexedAt)
        assertTrue("las tres fechas son distintas", apk.publishedAt != apk.uploadedAt && apk.uploadedAt != apk.indexedAt)
        assertEquals("2.10.0", apk.version.normalized)
        assertEquals(1048576L, apk.sizeBytes)
        assertEquals(FileKind.APK, apk.kind)
        assertEquals("dev1", apk.author)
        assertEquals("MIT", apk.license)
        assertEquals(listOf("SHA256SUMS"), apk.checksums.map { it.name })
        val rc = files[2]
        assertNull("sin fecha de publicación: no se sustituye por la de indexación", rc.publishedAt)
        assertTrue(rc.prerelease)
        assertTrue(rc.version.isPrerelease)
    }

    @Test fun busquedaDeRepositorios() {
        val page = GitHubParser.repos(
            """{"total_count": 1234, "incomplete_results": false, "items": [
                 {"full_name": "acme/tool", "description": "Una herramienta", "stargazers_count": 10, "license": {"spdx_id": "Apache-2.0"}, "archived": false, "pushed_at": "2024-01-01T00:00:00Z"},
                 {"full_name": "acme/old", "license": {"spdx_id": "NOASSERTION", "name": "Otra"}, "archived": true},
                 {"description": "sin nombre"}
               ]}""",
        )
        assertEquals(1234L, page.total)
        assertEquals(listOf("acme/tool", "acme/old"), page.repos.map { it.fullName })
        assertEquals("Apache-2.0", page.repos[0].license)
        assertEquals("Otra", page.repos[1].license)
        assertTrue(page.repos[1].archived)
        assertEquals(0L, GitHubParser.repos("{}").total)
    }

    @Test fun jsonDanadoNoRompe() {
        try { GitHubParser.releases("{\"a\": 1}"); fail() } catch (e: FinderException) { assertEquals(FinderErrorKind.INVALID, e.kind) }
        try { MiniJson.parse("[1, 2"); fail() } catch (_: MiniJson.JsonError) { }
        assertEquals(listOf(1L, "é\n", true, null, 2.5), MiniJson.parse("[1, \"\\u00e9\\n\", true, null, 2.5]"))
        val round = MiniJson.write(mapOf("a" to listOf(1, "x\"y", null), "b" to mapOf("c" to false)))
        assertEquals(mapOf("a" to listOf(1L, "x\"y", null), "b" to mapOf("c" to false)), MiniJson.parse(round))
    }

    @Test fun paginacionConLink() {
        val link = "<https://api.github.com/repositories/1/releases?per_page=10&page=2>; rel=\"next\", " +
            "<https://api.github.com/repositories/1/releases?per_page=10&page=5>; rel=\"last\""
        val parsed = LinkHeader.parse(link)
        assertEquals(setOf("next", "last"), parsed.keys)
        assertEquals(2, LinkHeader.pageOf(LinkHeader.next(link)))
        assertEquals(5, LinkHeader.pageOf(parsed["last"]))
        assertNull(LinkHeader.next("<https://x/?page=1>; rel=\"prev\""))
        assertNull(LinkHeader.next(null))
        assertEquals(emptyMap<String, String>(), LinkHeader.parse("basura"))
    }

    // ---- Cliente con red falsa ----

    private class FakeHttp(val handler: (HttpRequest) -> HttpResponse) : FinderHttp {
        val requests = mutableListOf<HttpRequest>()
        override fun send(req: HttpRequest): HttpResponse { requests += req; return handler(req) }
    }

    private fun rateHeaders(remaining: Int, reset: Long = 2_000, resource: String = "core", limit: Int = 60) = mapOf(
        "x-ratelimit-limit" to "$limit", "x-ratelimit-remaining" to "$remaining", "x-ratelimit-reset" to "$reset", "x-ratelimit-resource" to resource,
    )

    @Test fun limiteDeTasa() {
        var now = 1_000_000L
        val http = FakeHttp { HttpResponse(200, rateHeaders(remaining = 1, reset = 1_500) + ("link" to ""), releasesJson) }
        val gh = GitHubClient(http, now = { now })
        gh.releases("acme/tool")
        val rl = gh.rate.get("core")!!
        assertEquals(60, rl.limit)
        assertEquals(1, rl.remaining)
        assertEquals(1_500_000L, rl.resetAtMillis)

        // Se gasta la última; a partir de ahí no se hace ninguna petición hasta el reinicio.
        val http2 = FakeHttp { HttpResponse(200, rateHeaders(remaining = 0, reset = 1_500), "[]") }
        val gh2 = GitHubClient(http2, now = { now })
        gh2.releases("acme/tool")
        try { gh2.releases("acme/tool"); fail() } catch (e: FinderException) {
            assertEquals(FinderErrorKind.RATE_LIMITED, e.kind)
            assertEquals(1_500_000L, e.resetAt)
        }
        assertEquals("la segunda no llegó a enviarse", 1, http2.requests.size)
        now = 1_500_001
        gh2.releases("acme/tool")
        assertEquals(2, http2.requests.size)

        // 403 de límite (sin cabeceras previas) y límite secundario con Retry-After.
        val limited = GitHubClient(FakeHttp { HttpResponse(403, rateHeaders(0, 9_999), """{"message":"API rate limit exceeded for 1.2.3.4"}""") }, now = { now })
        try { limited.releases("acme/tool"); fail() } catch (e: FinderException) { assertEquals(FinderErrorKind.RATE_LIMITED, e.kind) }
        val secondary = FakeHttp { HttpResponse(429, mapOf("retry-after" to "60"), """{"message":"You have exceeded a secondary rate limit"}""") }
        val gh3 = GitHubClient(secondary, now = { now })
        try { gh3.releases("acme/tool"); fail() } catch (e: FinderException) { assertEquals(FinderErrorKind.RATE_LIMITED, e.kind) }
        try { gh3.releases("acme/tool"); fail() } catch (e: FinderException) { assertEquals(FinderErrorKind.RATE_LIMITED, e.kind) }
        assertEquals(1, secondary.requests.size)

        // La búsqueda tiene su propio límite: agotarla no bloquea las publicaciones.
        val tracker = RateLimitTracker()
        tracker.update(rateHeaders(0, 9_999, "search", 10), now)
        assertTrue(tracker.blockedUntil("search", now) != null)
        assertNull(tracker.blockedUntil("core", now))
    }

    @Test fun erroresConMensajeYSinToken() {
        fun kind(code: Int): FinderErrorKind = try {
            GitHubClient(FakeHttp { HttpResponse(code, emptyMap(), "{}") }, token = { "ghp_SECRETO" }).releases("acme/tool"); error("no lanzó")
        } catch (e: FinderException) {
            assertFalse("el token nunca aparece en el mensaje", e.message!!.contains("SECRETO"))
            e.kind
        }
        assertEquals(FinderErrorKind.AUTH, kind(401))
        assertEquals(FinderErrorKind.NOT_FOUND, kind(404))
        assertEquals(FinderErrorKind.INVALID, kind(422))
        assertEquals(FinderErrorKind.SERVER, kind(502))
        // Nombres de repositorio raros no llegan a la red.
        val http = FakeHttp { HttpResponse(200, emptyMap(), "[]") }
        try { GitHubClient(http).releases("../../etc"); fail() } catch (_: IllegalArgumentException) { }
        assertTrue(http.requests.isEmpty())
    }

    @Test fun tokenSoloSiExisteYCabecerasOficiales() {
        val http = FakeHttp { HttpResponse(200, emptyMap(), """{"total_count":0,"items":[]}""") }
        GitHubClient(http).searchRepositories("player")
        val anon = http.requests.single()
        assertFalse("Authorization" in anon.headers)
        assertEquals("application/vnd.github+json", anon.headers["Accept"])
        assertTrue(anon.url.startsWith("https://api.github.com/search/repositories?q="))
        GitHubClient(http, token = { " tok " }).searchRepositories("player")
        assertEquals("Bearer tok", http.requests.last().headers["Authorization"])
        // Consulta vacía: ninguna petición.
        GitHubClient(http).searchRepositories("   ")
        assertEquals(2, http.requests.size)
    }

    @Test fun peticionCondicionalConEtag() {
        val http = FakeHttp { req ->
            if (req.headers["If-None-Match"] == "\"abc\"") HttpResponse(304, emptyMap(), "") else HttpResponse(200, mapOf("etag" to "\"abc\""), releasesJson)
        }
        val gh = GitHubClient(http)
        val first = gh.releasesIfChanged("acme/tool", null)
        assertTrue(first is Conditional.Fresh)
        assertEquals("\"abc\"", (first as Conditional.Fresh).etag)
        assertEquals(Conditional.NotModified, gh.releasesIfChanged("acme/tool", first.etag))
    }

    @Test fun busquedaFederadaParcialCacheYCancelacion() {
        val http = FakeHttp { req ->
            when {
                req.url.contains("/search/repositories") -> HttpResponse(
                    200, rateHeaders(9, resource = "search", limit = 10),
                    """{"total_count": 3, "items": [{"full_name":"acme/tool"},{"full_name":"acme/broken"},{"full_name":"acme/other"}]}""",
                )
                req.url.contains("/repos/acme/broken/") -> HttpResponse(500, emptyMap(), "{}")
                req.url.contains("/repos/acme/other/") -> HttpResponse(200, rateHeaders(50), """[{"tag_name":"v1","published_at":"2024-01-01T00:00:00Z","assets":[{"name":"other-1.pdf","size":3,"browser_download_url":"https://github.com/acme/other/o.pdf"}]}]""")
                else -> HttpResponse(200, rateHeaders(51), releasesJson)
            }
        }
        val links = listOf(ManualLink("https://mirror.test/files/tool-manual.pdf", null, LinkOrigin.PASTED, 5))
        val search = FederatedSearch(GitHubClient(http), { links }, now = { 1 })
        val partials = mutableListOf<Int>()
        val page = search.search("tool", emptySet(), onPartial = { partials += it.size })
        assertEquals(listOf("tool-manual.pdf", "tool-2.10.0-arm64-v8a.apk", "tool-2.10.0-x86_64.apk", "tool-3.0.0-rc.1.zip", "other-1.pdf"), page.files.map { it.name })
        assertTrue("un repositorio falló: resultados parciales", page.partial)
        assertEquals(1, page.errors.size)
        assertTrue(page.errors.single().startsWith("acme/broken"))
        assertEquals(listOf(1, 4, 5), partials)
        assertFalse(page.hasMore)
        assertNull("un repositorio roto no marca el conector como caído", page.githubError)

        // Límite agotado en la búsqueda: el conector queda «limitado» y no se gasta nada más.
        val limitedHttp = FakeHttp { HttpResponse(403, rateHeaders(0, 9_999, "search", 10), """{"message":"API rate limit exceeded"}""") }
        val limitedPage = FederatedSearch(GitHubClient(limitedHttp), { emptyList() }).search("tool", setOf(SourceId.GITHUB))
        assertEquals(FinderErrorKind.RATE_LIMITED, limitedPage.githubError?.kind)
        assertTrue(limitedPage.files.isEmpty())

        // Caché: repetir la búsqueda no gasta peticiones (salvo el repositorio que falló).
        val before = http.requests.size
        search.search("tool", emptySet())
        assertEquals(before + 1, http.requests.size)

        // Cancelación entre peticiones.
        search.clearCache()
        var calls = 0
        val cancelled = search.search("tool", setOf(SourceId.GITHUB), cancelled = { calls++ >= 1 })
        assertTrue(cancelled.cancelled)
        assertEquals(3, cancelled.files.size)

        // «owner/repo» o URL de GitHub va directo a sus publicaciones, sin gastar búsqueda.
        val n = http.requests.size
        val direct = search.search("https://github.com/acme/other", setOf(SourceId.GITHUB))
        assertEquals(listOf("other-1.pdf"), direct.files.map { it.name })
        assertEquals(n + 1, http.requests.size)
        assertFalse(http.requests.last().url.contains("search"))

        // Solo enlaces manuales: ninguna petición.
        val m = http.requests.size
        assertEquals(listOf("tool-manual.pdf"), search.search("manual", setOf(SourceId.MANUAL)).files.map { it.name })
        assertEquals(m, http.requests.size)
    }

    @Test fun repositorioDesdeTexto() {
        assertEquals("acme/tool", GitHubRepoRef.parse("acme/tool"))
        assertEquals("acme/tool", GitHubRepoRef.parse("https://github.com/acme/tool/releases/tag/v1"))
        assertEquals("acme/tool", GitHubRepoRef.parse("https://www.github.com/acme/tool.git"))
        assertNull(GitHubRepoRef.parse("super player"))
        assertNull(GitHubRepoRef.parse("https://gitlab.com/acme/tool"))
        assertNull(GitHubRepoRef.parse("acme/.."))
    }
}
