package com.allthis.ios

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import com.allthis.ios.data.Device
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.PdfSign
import com.allthis.ios.data.SignSize
import com.allthis.ios.data.SignSpot
import com.allthis.ios.data.Store
import com.allthis.ios.ui.SignPdfCard
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Firma visual de PDF: misma colocación que Android y el flujo de la tarjeta. */
class PdfSignTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-firma").toFile().path)
        Device.pickedPdfs = emptyList(); Device.pageCounts = emptyMap(); Device.created.clear(); Device.signed = emptyList()
    }

    private fun near(a: Double, b: Double) = assertTrue(abs(a - b) < 1e-6, "$a ≠ $b")

    @Test fun colocacionComoAndroid() {
        // A4 (595×842), firma 300×100 px, mediana: Android da x=595-35.7-190.4, y (desde abajo)=35.7+13.
        val r = PdfSign.box(595.0, 842.0, 300.0, 100.0, SignSpot.BOTTOM_RIGHT, SignSize.MEDIUM, true)
        val margin = 595.0 * 0.06
        near(595.0 * 0.32, r.w); near(r.w / 3, r.h)
        near(595.0 - margin - r.w, r.x)
        // En Android y es el borde inferior medido desde abajo; aquí, el superior medido desde arriba.
        val androidY = margin + PdfSign.FONT_SIZE + 4
        near(842.0 - androidY - r.h, r.y)
        val top = PdfSign.box(595.0, 842.0, 300.0, 100.0, SignSpot.TOP_RIGHT, SignSize.SMALL, false)
        near(margin, top.y)
        val left = PdfSign.box(842.0, 595.0, 300.0, 100.0, SignSpot.BOTTOM_LEFT, SignSize.LARGE, false)
        near(595.0 * 0.06, left.x)
        // Una firma muy alta no pasa del 25 % de la página.
        val tall = PdfSign.box(595.0, 842.0, 50.0, 400.0, SignSpot.BOTTOM_CENTER, SignSize.LARGE, false)
        near(842.0 * 0.25, tall.h); near((595.0 - tall.w) / 2, tall.x)
    }

    @Test fun trazosLlevadosALaPagina() {
        assertNull(PdfSign.place(emptyList(), 3.0, 595.0, 842.0, SignSpot.BOTTOM_RIGHT, SignSize.MEDIUM, false))
        val strokes = listOf(listOf(100.0 to 50.0, 400.0 to 150.0), listOf(250.0 to 100.0))
        val p = assertNotNull(PdfSign.place(strokes, 4.0, 595.0, 842.0, SignSpot.BOTTOM_RIGHT, SignSize.MEDIUM, false))
        val all = p.strokes.flatten()
        assertTrue(all.all { (x, y) -> x >= p.rect.x && x <= p.rect.x + p.rect.w && y >= p.rect.y && y <= p.rect.y + p.rect.h })
        // Proporción conservada: el ancho dibujado (300+4) pasa a ser el de la caja.
        val k = p.rect.w / 304.0
        near(4.0 * k, p.width)
        near(p.rect.x + 2 * k, all.minOf { it.first })
        assertEquals(1, p.strokes[1].size)
    }

    @Test fun tarjetaFirmaYGuarda() {
        Device.pickedPdfs = listOf("/tmp/contrato.pdf"); Device.pageCounts = mapOf("/tmp/contrato.pdf" to 3)
        val store = Store()
        var msg = ""
        rule.setContent { Column(Modifier.verticalScroll(rememberScrollState())) { SignPdfCard(store) { msg = it } } }
        rule.onNodeWithTag("elegir-firmar").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("contrato.pdf · 3 páginas").assertExists()
        rule.onNodeWithTag("firmar").performScrollTo().assertIsNotEnabled()
        rule.onNodeWithTag("recuadro-firma").performScrollTo().performTouchInput { swipe(Offset(40f, 60f), Offset(220f, 110f), 300) }
        rule.waitForIdle()
        rule.onNodeWithTag("pagina-firma").performScrollTo().performTextReplacement("7")
        rule.onNodeWithTag("firmar").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("Elige una página entre 1 y 3.", msg)
        rule.onNodeWithTag("pagina-firma").performTextReplacement("2")
        rule.onNodeWithTag("firmar").performClick()
        rule.waitForIdle()
        assertTrue(msg.startsWith("Firma colocada en la página 2"), msg)
        val f = Store().data.value.files.single()
        assertEquals(FileKind.PDF, f.kind); assertEquals("contrato-firmado", f.name)
        val placed = assertNotNull(Device.signed.single().second)
        assertTrue(placed.strokes.flatten().size >= 2)
        assertTrue(placed.rect.y > 842 / 2, "abajo, por defecto")
    }
}
