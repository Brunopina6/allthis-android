package com.allthis.core.finder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Archivos sintéticos (nombres inventados): no hay datos reales ni red. */
internal fun found(
    name: String,
    project: String? = "acme/tool",
    tag: String? = null,
    size: Long? = 1_000,
    published: Long? = 1_000,
    uploaded: Long? = published,
    prerelease: Boolean = false,
    source: SourceId = SourceId.GITHUB,
    url: String = "https://example.test/$project/$name",
    downloads: Long? = null,
) = FoundFile(
    name = name, kind = FileKinds.byName(name), sizeBytes = size, version = VersionDetector.forAsset(tag, name), tag = tag,
    releaseName = null, prerelease = prerelease, publishedAt = published, uploadedAt = uploaded, indexedAt = 99_999,
    project = project, author = null, pageUrl = null, downloadUrl = url, downloads = downloads, contentType = null, source = source,
)

class SearchTest {
    @Test fun modosDeCoincidencia() {
        val f = found("Super-Player-2.0.apk", project = "acme/super-player")
        assertNotNull(QueryMatcher.score("super player", MatchMode.EXACT, f))
        assertNull(QueryMatcher.score("player super", MatchMode.EXACT, f))
        assertNotNull(QueryMatcher.score("player super", MatchMode.ALL_WORDS, f))
        assertNull(QueryMatcher.score("player mega", MatchMode.ALL_WORDS, f))
        // Prefijo de palabra en «todas las palabras».
        assertNotNull(QueryMatcher.score("sup play", MatchMode.ALL_WORDS, f))
        // Aproximada: erratas.
        assertNotNull(QueryMatcher.score("supr playre", MatchMode.APPROX, f))
        assertNull(QueryMatcher.score("supr playre", MatchMode.ALL_WORDS, f))
        assertNull(QueryMatcher.score("xylophone", MatchMode.APPROX, f))
        // Acentos y mayúsculas no importan.
        assertNotNull(QueryMatcher.score("SÚPER", MatchMode.ALL_WORDS, f))
        // Consulta vacía coincide con todo.
        assertEquals(0.0, QueryMatcher.score("  ", MatchMode.EXACT, f))
        // Exacta en el nombre puntúa más que en el proyecto.
        val inName = QueryMatcher.score("super player", MatchMode.EXACT, f)!!
        val inProject = QueryMatcher.score("super player", MatchMode.EXACT, found("sp-2.0.apk", project = "acme/super-player"))!!
        assertTrue(inName > inProject)
    }

    @Test fun filtros() {
        val files = listOf(
            found("a-1.0.apk", tag = "v1.0", published = 100),
            found("a-2.0.zip", tag = "v2.0", published = 200),
            found("a-3.0-beta.apk", tag = "v3.0-beta", published = 300, prerelease = true),
            found("a.pdf", tag = "latest", published = null, source = SourceId.MANUAL),
            found("disk.iso", tag = "v2.5", published = 250),
        )
        fun names(f: FinderFilter) = files.filter(f::accepts).map { it.name }
        assertEquals(files.map { it.name }, names(FinderFilter()))
        assertEquals(listOf("a-1.0.apk", "a-3.0-beta.apk"), names(FinderFilter(kinds = setOf(FileKind.APK))))
        assertEquals(listOf("a.pdf"), names(FinderFilter(sources = setOf(SourceId.MANUAL))))
        // Fecha: por publicación; sin fecha conocida queda fuera.
        assertEquals(listOf("a-2.0.zip", "disk.iso"), names(FinderFilter(publishedFrom = 150, publishedTo = 260)))
        // Versión: las desconocidas quedan fuera.
        assertEquals(listOf("a-2.0.zip", "a-3.0-beta.apk", "disk.iso"), names(FinderFilter(minVersion = "2.0")))
        assertEquals(listOf("a-1.0.apk", "a-2.0.zip"), names(FinderFilter(maxVersion = "v2.0")))
        assertEquals(listOf("a-2.0.zip", "disk.iso"), names(FinderFilter(minVersion = "2", maxVersion = "2.9")))
        assertFalse("a-3.0-beta.apk" in names(FinderFilter(includePrerelease = false)))
        assertTrue(FinderFilter(includePrerelease = false).active)
        assertFalse(FinderFilter().active)
    }

    @Test fun ordenAscYDescConDesconocidosAlFinal() {
        val files = listOf(
            found("b-2.10.apk", tag = "v2.10", size = 300, published = 30),
            found("a-2.9.apk", tag = "v2.9", size = null, published = 10),
            found("c.apk", tag = "nightly", size = 100, published = null, uploaded = null),
            found("d-1.0.apk", tag = "v1.0", size = 200, published = 20),
        )
        fun order(k: SortKey, asc: Boolean) = Sorter.apply("", MatchMode.ALL_WORDS, FinderFilter(), SortOrder(k, asc), files).map { it.file.name }
        assertEquals(listOf("d-1.0.apk", "a-2.9.apk", "b-2.10.apk", "c.apk"), order(SortKey.VERSION, true))
        assertEquals(listOf("b-2.10.apk", "a-2.9.apk", "d-1.0.apk", "c.apk"), order(SortKey.VERSION, false))
        assertEquals(listOf("a-2.9.apk", "d-1.0.apk", "b-2.10.apk", "c.apk"), order(SortKey.DATE, true))
        assertEquals(listOf("b-2.10.apk", "d-1.0.apk", "a-2.9.apk", "c.apk"), order(SortKey.DATE, false))
        assertEquals(listOf("c.apk", "d-1.0.apk", "b-2.10.apk", "a-2.9.apk"), order(SortKey.SIZE, true))
        assertEquals(listOf("b-2.10.apk", "d-1.0.apk", "c.apk", "a-2.9.apk"), order(SortKey.SIZE, false))
        assertEquals(listOf("a-2.9.apk", "b-2.10.apk", "c.apk", "d-1.0.apk"), order(SortKey.NAME, true))
        assertEquals(listOf("d-1.0.apk", "c.apk", "b-2.10.apk", "a-2.9.apk"), order(SortKey.NAME, false))
    }

    @Test fun relevanciaPrimeroLoMasParecido() {
        val files = listOf(
            found("other-tool-1.0.zip", project = "acme/player-utils"),
            found("player-1.0.apk", project = "acme/player"),
            found("player-1.0-beta.apk", project = "acme/player", prerelease = true),
        )
        val r = Sorter.apply("player", MatchMode.ALL_WORDS, FinderFilter(), SortOrder(SortKey.RELEVANCE, false), files).map { it.file.name }
        assertEquals("player-1.0.apk", r.first())
        assertEquals("other-tool-1.0.zip", r.last())
    }

    @Test fun variantesYDuplicadosSinPerderFuentes() {
        val files = listOf(
            found("app-1.2-arm64-v8a.apk", tag = "v1.2", size = 10),
            found("app-1.2-armeabi-v7a.apk", tag = "v1.2", size = 11),
            found("app-1.2-x86_64.apk", tag = "v1.2", size = 12),
            found("app-1.2-src.zip", tag = "v1.2", size = 13),
            found("app-1.1-arm64-v8a.apk", tag = "v1.1", size = 14),
            // El mismo archivo pegado a mano desde un espejo: mismo nombre y tamaño.
            found("app-1.2-arm64-v8a.apk", tag = null, size = 10, source = SourceId.MANUAL, url = "https://mirror.test/app-1.2-arm64-v8a.apk", published = null),
            // Mismo enlace repetido.
            found("app-1.2-x86_64.apk", tag = "v1.2", size = 12),
        )
        val deduped = Grouping.dedupe(files)
        assertEquals(5, deduped.size)
        val arm = deduped.first { it.name == "app-1.2-arm64-v8a.apk" }
        assertEquals(setOf(SourceId.GITHUB, SourceId.MANUAL), arm.sources)
        assertEquals(2, arm.origins.size)
        assertEquals(1_000L, arm.publishedAt)

        val groups = Grouping.group(files)
        assertEquals(3, groups.size)
        val g = groups.first()
        assertEquals(listOf("arm64-v8a", "armeabi-v7a", "x86_64"), g.archs)
        assertEquals("1.2", g.version.normalized)
        assertEquals(listOf("app-1.2-src.zip"), groups[1].files.map { it.name })
        assertEquals(listOf("app-1.1-arm64-v8a.apk"), groups[2].files.map { it.name })
        // Mismo nombre en dos proyectos distintos: no se agrupan como variantes.
        val two = Grouping.group(listOf(found("x-1.0.apk", project = "a/x", size = 1), found("x-1.0.apk", project = "b/x", size = 2)))
        assertEquals(2, two.size)
    }

    @Test fun cacheConCaducidad() {
        var now = 0L
        val c = TtlCache<String, Int>(1_000, maxEntries = 2) { now }
        c.put("a", 1)
        assertEquals(1, c.get("a"))
        now = 1_001
        assertNull(c.get("a"))
        c.put("a", 1); c.put("b", 2); c.put("c", 3)
        assertEquals(2, c.size())
        assertNull(c.get("a"))
    }
}
