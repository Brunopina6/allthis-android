package com.allthis.core.finder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FollowAndStoreTest {
    private fun rel(tag: String, at: Long?, pre: Boolean = false, draft: Boolean = false) =
        GhRelease(tag, null, pre, draft, at, at, null, null, emptyList())

    @Test fun primeraComprobacionSoloTomaReferencia() {
        val f = FollowedRepo("acme/tool", addedAt = 1)
        val c = FollowLogic.check(f, listOf(rel("v1.0", 100), rel("v1.1", 200)), now = 1_000)
        assertNull("no se avisa de lo que ya existía", c.notify)
        assertEquals("v1.1", c.updated.lastSeenTag)
        assertEquals(200L, c.updated.lastSeenPublishedAt)
        assertEquals(1_000L, c.updated.lastCheckAt)
    }

    @Test fun avisaUnaSolaVezPorEtiqueta() {
        var f = FollowedRepo("acme/tool", addedAt = 1, lastSeenTag = "v1.1", lastSeenPublishedAt = 200)
        val releases = listOf(rel("v1.1", 200), rel("v1.2", 300))
        val first = FollowLogic.check(f, releases, 2_000)
        assertEquals("v1.2", first.notify?.tag)
        f = first.updated
        assertEquals(listOf("v1.2"), f.notifiedTags)
        // Misma respuesta otra vez (o el trabajo se repite): ningún aviso.
        assertNull(FollowLogic.check(f, releases, 3_000).notify)
        // Se borra v1.2: no se retrocede ni se avisa de v1.1.
        val back = FollowLogic.check(f, listOf(rel("v1.1", 200)), 4_000)
        assertNull(back.notify)
        assertEquals("v1.2", back.updated.lastSeenTag)
        // Re-publican v1.2 con otra fecha: ya se avisó.
        assertNull(FollowLogic.check(f.copy(lastSeenTag = "v1.1", lastSeenPublishedAt = 200), listOf(rel("v1.2", 999)), 5_000).notify)
        // Una nueva sí.
        assertEquals("v1.3", FollowLogic.check(f, releases + rel("v1.3", 400), 6_000).notify?.tag)
    }

    @Test fun prereleasesYBorradoresSoloSiSePiden() {
        val f = FollowedRepo("acme/tool", addedAt = 1, lastSeenTag = "v1.0", lastSeenPublishedAt = 100)
        val releases = listOf(rel("v1.0", 100), rel("v2.0-beta", 200, pre = true), rel("v3.0", 300, draft = true))
        assertNull(FollowLogic.check(f, releases, 1).notify)
        assertEquals("v2.0-beta", FollowLogic.check(f.copy(includePrerelease = true), releases, 1).notify?.tag)
        // Sin fechas: se decide por versión.
        val noDates = FollowedRepo("a/b", 1, lastSeenTag = "v1.9")
        assertEquals("v1.10", FollowLogic.check(noDates, listOf(rel("v1.10", null)), 1).notify?.tag)
        // Sin publicaciones: no pasa nada.
        assertNull(FollowLogic.check(f, emptyList(), 1).notify)
    }

    @Test fun frecuenciaMinimaSeisHoras() {
        assertEquals(6, FollowLogic.clampHours(1))
        assertEquals(6, FollowLogic.clampHours(0))
        assertEquals(24, FollowLogic.clampHours(24))
        assertEquals(168, FollowLogic.clampHours(10_000))
        assertTrue(FollowLogic.choices.all { it >= FollowLogic.MIN_HOURS })
    }

    @Test fun guardarYLeerSinPerderNada() {
        val fav = found("tool-1.0-arm64-v8a.apk", tag = "v1.0").copy(checksums = listOf(ChecksumAsset("SHA256SUMS", "https://x.test/s")))
        val ver = DownloadPlanner.verify(
            "tool-1.0.apk", byteArrayOf(0x50, 0x4B, 3, 4), "ab", 4, 4, emptyList(),
            ApkCompare.report(ApkFacts("com.acme", "1.0", 1, listOf("aa")), ApkFacts("com.acme", "0.9", 0, listOf("bb"))),
        )
        val d = FinderData(
            favorites = listOf(fav),
            history = listOf(HistoryEntry("tool \"con comillas\"", 5, 3)),
            saved = listOf(SavedSearch("Mis APK", "tool", MatchMode.EXACT, FinderFilter(setOf(SourceId.GITHUB), setOf(FileKind.APK), 1, 2, "1.0", null, false), SortOrder(SortKey.VERSION, true), 9)),
            follows = listOf(FollowedRepo("acme/tool", 1, true, "v1.0", 100, listOf("v1.0"), "\"etag\"", 50, null)),
            links = listOf(ManualLink("https://x.test/a.zip", "Título\nraro", LinkOrigin.SHARED, 7, 10, "application/zip", "a.zip", 8, null)),
            downloads = listOf(DownloadRecord(42, "tool-1.0.apk", "https://x.test/t.apk", FileKind.APK, 4, "acme/tool", "v1.0", listOf("https://x.test/s"), 3, DownloadStatus.VERIFIED, null, "content://tree", null, ver)),
            settings = FinderSettings(12, false, "content://tree", false),
        )
        val back = FinderCodec.decode(FinderCodec.encode(d))
        assertEquals(d.favorites.single().copy(version = back.favorites.single().version), back.favorites.single())
        assertEquals("1.0", back.favorites.single().version.normalized)
        assertEquals(d.history, back.history)
        assertEquals(d.saved, back.saved)
        assertEquals(d.follows, back.follows)
        assertEquals(d.links, back.links)
        assertEquals(d.downloads, back.downloads)
        assertEquals(d.settings, back.settings)
        assertEquals(SignerMatch.DIFFERENT, back.downloads.single().verification!!.apk!!.signer)
    }

    @Test fun archivoDanadoOVacioNoRompe() {
        assertEquals(FinderData(), FinderCodec.decode(null))
        assertEquals(FinderData(), FinderCodec.decode("no es json"))
        val partial = FinderCodec.decode("""{"follows":[{"repo":"a/b"},{"sin":"repo"},7],"settings":{"hours":1},"links":"x"}""")
        assertEquals(listOf("a/b"), partial.follows.map { it.fullName })
        assertEquals(6, partial.settings.followHours)
        assertTrue(partial.links.isEmpty())
    }

    @Test fun historialYFavoritos() {
        var d = FinderData()
        d = d.withHistory("tool", 3, 1).withHistory("other", 1, 2).withHistory("TOOL", 4, 3)
        assertEquals(listOf("TOOL", "other"), d.history.map { it.query })
        repeat(60) { d = d.withHistory("q$it", 0, it.toLong()) }
        assertEquals(FinderData.MAX_HISTORY, d.history.size)
        val off = FinderData(settings = FinderSettings(saveHistory = false)).withHistory("x", 1, 1)
        assertTrue(off.history.isEmpty())
        val f = found("a.apk")
        d = d.toggleFavorite(f)
        assertNotNull(d.favorites.singleOrNull())
        d = d.toggleFavorite(f)
        assertTrue(d.favorites.isEmpty())
        val l = ManualLink("https://x.test/a", null, LinkOrigin.PASTED, 1)
        assertEquals(1, FinderData().addLink(l).addLink(l.copy(addedAt = 2)).links.size)
    }
}
