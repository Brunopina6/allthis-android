package com.allthis.ios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.allthis.ios.data.Device
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.PageRanges
import com.allthis.ios.data.Store
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Grabadora, escáner y herramientas PDF (en el ordenador, el micrófono y la cámara se simulan). */
class MediaTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-media").toFile().path)
        Device.micAllowed = true; Device.recordSeconds = 4.0; Device.transcript = "hola mundo"; Device.scanPages = 2
        Device.pickedPdfs = emptyList(); Device.pageCounts = emptyMap(); Device.created.clear(); Device.deleted.clear(); Device.shared = null
    }

    @Test fun rangosDePaginas() {
        assertEquals(listOf(1, 2, 3, 5), PageRanges.parse("1-3, 5", 6))
        assertNull(PageRanges.parse("4-2", 6))
        assertNull(PageRanges.parse("7", 6))
        assertNull(PageRanges.parse("a", 6))
    }

    @Test fun grabarEscucharTranscribirYBorrar() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Recorder) }
        rule.onNodeWithTag("grabar").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("tiempo-grabando").assertExists()
        rule.onNodeWithTag("parar").performClick()
        rule.waitForIdle()
        val f = Store().data.value.files.single()
        assertEquals(FileKind.VOICE, f.kind)
        assertEquals(4.0, f.seconds)
        assertTrue(f.path.startsWith("Grabaciones/") && f.path.endsWith(".m4a"))
        rule.onNodeWithTag("escuchar").performClick()
        assertEquals(f.path, Device.playing)
        rule.onNodeWithTag("transcribir").performClick()
        rule.waitForIdle()
        assertEquals("hola mundo", Store().data.value.files.single().text)
        rule.onNodeWithContentDescription("Compartir").performClick()
        assertEquals(f.path, Device.shared)
        rule.onNodeWithContentDescription("Borrar").performClick()
        rule.onNodeWithText("Borrar").performClick()
        rule.waitForIdle()
        assertTrue(Store().data.value.files.isEmpty())
        assertEquals(listOf(f.path), Device.deleted)
    }

    @Test fun sinMicrofonoAvisa() {
        Device.micAllowed = false
        rule.setContent { AllThisIosApp(Store(), Screen.Recorder) }
        rule.onNodeWithTag("grabar").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("mensaje-grabadora").assertExists()
    }

    @Test fun escanearGuardaUnPdf() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Scanner) }
        rule.onNodeWithTag("escanear-documento").performClick()
        rule.waitForIdle()
        val f = Store().data.value.files.single()
        assertEquals(2, f.pages)
        rule.onNodeWithText("Renombrar").performClick()
        rule.onNodeWithTag("renombrar").performTextReplacement("Contrato luz")
        rule.onNodeWithText("Guardar nombre").performClick()
        rule.waitForIdle()
        assertEquals("Contrato luz", Store().data.value.files.single().name)
    }

    @Test fun unirYSacarPaginas() {
        Device.pickedPdfs = listOf("/tmp/a.pdf", "/tmp/b.pdf"); Device.pageCounts = mapOf("/tmp/a.pdf" to 3, "/tmp/b.pdf" to 2)
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.PdfTools) }
        rule.onNodeWithTag("unir-pdf").performClick()
        // Desde que se puede reordenar y quitar antes de unir, unir es un segundo paso.
        rule.onNodeWithTag("unir-ahora").performClick()
        rule.waitForIdle()
        assertEquals(5, Store().data.value.files.single().pages)
        rule.onNodeWithTag("elegir-pdf").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("paginas").performTextInput("2-3")
        rule.onNodeWithTag("sacar-paginas").performClick()
        rule.waitForIdle()
        assertEquals(listOf(2, 5), Store().data.value.files.map { it.pages })
        rule.onNodeWithTag("paginas").performTextInput("9")
        rule.onNodeWithTag("sacar-paginas").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Escribe páginas entre 1 y 3.").assertExists()
    }
}
