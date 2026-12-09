package com.allthis.ios

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTextContains
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.CleanDupes
import com.allthis.ios.data.CleanItem
import com.allthis.ios.data.Digests
import com.allthis.ios.data.DiskArea
import com.allthis.ios.data.DownloadQueue
import com.allthis.ios.data.Downloader
import com.allthis.ios.data.DupeReview
import com.allthis.ios.data.FileGroup
import com.allthis.ios.data.FinderFileFavs
import com.allthis.ios.data.GitHub
import com.allthis.ios.data.Net
import com.allthis.ios.data.Store
import com.allthis.ios.data.Trash
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Herramientas de archivos (9-dic): archivos favoritos de File Finder y revisión de duplicados uno a uno con deshacer. */
class Herramientas9DicTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File

    @Before fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-herr9").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        Net.fake = null; Downloader.fake = null; Downloader.hold = false; DownloadQueue.reset(); AppDisk.fakeSpace = null
    }

    // ───────────── File Finder: archivos favoritos ─────────────

    private val zip = GitHub.Asset("app-2.0.zip", 5, 1, "https://github.com/u/app/releases/download/v2.0/app-2.0.zip")
    private val releases = """[{"tag_name":"v2.0","name":"v2.0","published_at":"2026-12-01T09:00:00Z","prerelease":false,"draft":false,"html_url":"x",
        "assets":[{"name":"app-2.0.zip","size":5,"download_count":1,"browser_download_url":"${zip.url}","digest":"sha256:DIGEST"}]}]"""

    @Test fun favoritosDeArchivosPorEnlace() {
        val a = FinderFileFavs.toggle(emptyList(), "u/app", "v2.0", zip, 10)
        assertEquals(listOf("app-2.0.zip"), a.map { it.name })
        assertTrue(FinderFileFavs.isFav(a, zip.url))
        val other = GitHub.Asset("app-1.0.zip", 4, 0, "https://github.com/u/app/releases/download/v1.0/app-1.0.zip")
        val b = FinderFileFavs.toggle(a, "u/app", "v1.0", other, 20)
        assertEquals(listOf("app-1.0.zip", "app-2.0.zip"), b.map { it.name }) // el último, el primero
        assertEquals(listOf("app-1.0.zip"), FinderFileFavs.toggle(b, "u/app", "v2.0", zip, 30).map { it.name })
        // Se puede volver a pedir la descarga con su huella.
        val f = a.single()
        assertEquals(zip.url, f.asset().url); assertEquals("v2.0", f.release().tag)
    }

    @Test fun marcarUnArchivoFavoritoYDescargarloDesdeFavoritos() {
        val content = "hola!".encodeToByteArray()
        val digest = Digests.sha256(content)
        Net.fake = { url -> if (url == GitHub.releasesUrl("u/app")) releases.replace("DIGEST", digest) else null }
        Downloader.fake = { content }
        val store = Store()
        store.update { it.copy(finderFavs = listOf("u/app")) }
        rule.setContent { AllThisIosApp(store, Screen.Finder) }
        rule.onNodeWithText("u/app").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("fav-archivo-app-2.0.zip").performScrollTo().performClick()
        rule.waitForIdle()
        val fav = store.data.value.finderFileFavs.single()
        assertEquals("u/app", fav.repo); assertEquals("v2.0", fav.tag); assertEquals("sha256:$digest", fav.digest)
        // Volver a File Finder: sale en «Archivos favoritos» y se descarga comprobado.
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("archivo-favorito"))
        rule.onNodeWithTag("descargar-favorito-app-2.0.zip").performClick()
        rule.waitUntil(10_000) { store.data.value.finderDownloads.isNotEmpty() }
        assertEquals(true, store.data.value.finderDownloads.single().verified)
        // Quitar el favorito no borra la descarga.
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("quitar-favorito-app-2.0.zip"))
        rule.onNodeWithTag("quitar-favorito-app-2.0.zip").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.finderFileFavs.isEmpty())
        assertEquals(1, store.data.value.finderDownloads.size)
    }

    // ───────────── CleanThis: duplicados uno a uno ─────────────

    private fun item(path: String, modified: Long, protected: String? = null) =
        CleanItem(path, DiskArea.DOCS, path, 100, modified, FileGroup.OTHER, protected)

    @Test fun revisionUnoAUnoConDeshacer() {
        val g1 = listOf(item("a1", 1), item("a2", 2), item("a3", 3))
        val g2 = listOf(item("b1", 5), item("b2", 4, protected = "En uso"))
        val r0 = DupeReview.of(listOf(g1, g2), CleanDupes.Keep.OLDEST)
        // Solo las copias que sobran; la que se conserva (o la protegida) nunca se revisa.
        assertEquals(listOf("a2", "a3", "b1"), r0.items.map { it.path })
        assertEquals("a1", r0.keptFor.getValue("a3").path); assertEquals("b2", r0.keptFor.getValue("b1").path)
        val r1 = r0.trash().keep()
        assertEquals("b1", r1.current!!.path); assertEquals(2, r1.reviewed)
        assertEquals(listOf("a2"), r1.toTrash.map { it.path }); assertEquals(100, r1.toTrashBytes)
        val r2 = r1.undo()
        assertEquals("a3", r2.current!!.path); assertEquals(listOf("a2"), r2.toTrash.map { it.path })
        val r3 = r2.trash().trash()
        assertTrue(r3.finished); assertEquals(listOf("a2", "a3", "b1"), r3.toTrash.map { it.path })
        assertEquals(r3, r3.trash(), "terminada, no cambia")
        assertEquals(r0, r0.undo(), "sin nada que deshacer, no cambia")
        // Conservar la más reciente: se revisan las antiguas.
        assertEquals(listOf("a1", "a2"), DupeReview.of(listOf(g1), CleanDupes.Keep.NEWEST).items.map { it.path })
    }

    private fun put(rel: String, bytes: ByteArray, modified: Long) =
        File(AppDisk.documents(), rel).apply { parentFile.mkdirs(); writeBytes(bytes); setLastModified(modified) }

    @Test fun revisarDuplicadosUnoAUnoYMoverALaPapelera() {
        val same = ByteArray(70_000) { (it % 13).toByte() } // 9-dic: los duplicados se buscan desde 64 KB, como Android
        put("Descargas/foto.jpg", same, 1_700_000_000_000)
        put("Descargas/foto (1).jpg", same, 1_700_000_100_000)
        put("Descargas/foto (2).jpg", same, 1_700_000_200_000)
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.CleanThis) }
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("grupo").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Duplicados").performClick()
        rule.onNodeWithTag("buscar-duplicados").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("revisar-uno-a-uno").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("revisar-uno-a-uno").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("revision-actual").assertTextEquals("foto (1).jpg")
        rule.onNodeWithTag("revisar-papelera").performClick()
        rule.onNodeWithTag("revision-actual").assertTextEquals("foto (2).jpg")
        rule.onNodeWithTag("revisar-conservar").performClick()
        // Me equivoqué: deshacer y mandarla también a la papelera.
        rule.onNodeWithTag("revisar-deshacer").performScrollTo().performClick()
        rule.onNodeWithTag("revision-actual").assertTextEquals("foto (2).jpg")
        rule.onNodeWithTag("revisar-papelera").performClick()
        rule.onNodeWithTag("progreso-revision").assertTextContains("2 de 2 revisados · 2 para la papelera", substring = true)
        // Nada se ha movido todavía.
        assertTrue(File(AppDisk.documents(), "Descargas/foto (1).jpg").exists())
        rule.onNodeWithTag("revision-mover").performScrollTo().performClick()
        rule.onNodeWithTag("confirmar").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("mensaje-limpieza").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(File(AppDisk.documents(), "Descargas/foto.jpg").exists(), "se conserva la más antigua")
        assertFalse(File(AppDisk.documents(), "Descargas/foto (1).jpg").exists())
        assertFalse(File(AppDisk.documents(), "Descargas/foto (2).jpg").exists())
        assertEquals(2, Trash.entries().size, "se pueden restaurar desde la papelera")
    }
}
