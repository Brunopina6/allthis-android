package com.allthis.feature.tools

import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** Firma visual con PDF y trazos generados en la prueba (ningún documento real). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PdfSignTest {
    @Before fun setUp() { PdfOps.init(ApplicationProvider.getApplicationContext()) }

    /** PDF A4 de [n] páginas, cada una con el texto «Página i». */
    private fun pdf(n: Int, rotation: Int = 0): ByteArray = ByteArrayOutputStream().also { out ->
        PDDocument().use { d ->
            repeat(n) { i ->
                val p = PDPage(PDRectangle.A4).apply { this.rotation = rotation }
                d.addPage(p)
                PDPageContentStream(d, p).use { cs ->
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 700f); cs.showText("Pagina ${i + 1}"); cs.endText()
                }
            }
            d.save(out)
        }
    }.toByteArray()

    private val strokes = listOf(listOf(10f to 10f, 60f to 40f, 110f to 15f), listOf(130f to 30f))

    private fun images(d: PDDocument, page: Int) = d.getPage(page).resources.xObjectNames.count { d.getPage(page).resources.getXObject(it) is PDImageXObject }

    @Test fun boxBottomRightKeepsMarginsAndRatio() {
        val b = PdfSign.box(600f, 800f, 200, 100, SignSpot.BOTTOM_RIGHT, SignSize.MEDIUM, withText = false)
        assertEquals(600f * 0.32f, b.w, 0.01f)
        assertEquals(b.w / 2, b.h, 0.01f)
        assertEquals(600f - 36f - b.w, b.x, 0.01f) // margen = 6 % del lado corto
        assertEquals(36f, b.y, 0.01f)
    }

    @Test fun boxLeavesRoomForDateAndLimitsHeight() {
        val withText = PdfSign.box(600f, 800f, 200, 100, SignSpot.BOTTOM_LEFT, SignSize.SMALL, withText = true)
        assertEquals(36f, withText.x, 0.01f)
        assertEquals(36f + PdfSign.FONT_SIZE + 4f, withText.y, 0.01f)
        // Una firma muy alta no pasa del 25 % de la página.
        val tall = PdfSign.box(600f, 800f, 50, 400, SignSpot.TOP_RIGHT, SignSize.LARGE, withText = false)
        assertEquals(200f, tall.h, 0.01f)
        assertEquals(800f - 36f - 200f, tall.y, 0.01f)
    }

    @Test fun renderCropsToDrawingWithTransparentBackground() {
        val bmp = PdfSign.render(strokes, 6f)!!
        assertEquals((120 + 24), bmp.width) // de x=10 a x=130 más 2×(2×6) de margen
        assertEquals(0, bmp.getPixel(0, 0) ushr 24) // fondo transparente
        assertNull(PdfSign.render(emptyList(), 6f))
    }

    @Test fun signAddsImageOnChosenPageAndKeepsText() {
        val out = ByteArrayOutputStream()
        val n = PdfSign.sign(ByteArrayInputStream(pdf(3)), 2, PdfSign.render(strokes, 6f)!!, SignSpot.BOTTOM_RIGHT, SignSize.MEDIUM, "Firmado el 06/12/2026", out)
        assertEquals(3, n)
        PDDocument.load(out.toByteArray()).use { d ->
            assertEquals(0, images(d, 0)); assertEquals(0, images(d, 1)); assertEquals(1, images(d, 2))
            val text = PDFTextStripper().getText(d)
            assertTrue(text.contains("Pagina 1") && text.contains("Pagina 3"))
            assertTrue(text.contains("Firmado el 06/12/2026"))
        }
    }

    @Test fun rotatedPageIsSigned() {
        val out = ByteArrayOutputStream()
        PdfSign.sign(ByteArrayInputStream(pdf(1, rotation = 90)), 0, PdfSign.render(strokes, 6f)!!, SignSpot.BOTTOM_CENTER, SignSize.SMALL, null, out)
        PDDocument.load(out.toByteArray()).use { d -> assertEquals(1, images(d, 0)); assertEquals(90, d.getPage(0).rotation) }
    }

    @Test fun wrongPageOrNotPdfGivesClearMessage() {
        val bmp = PdfSign.render(strokes, 6f)!!
        val e = runCatching { PdfSign.sign(ByteArrayInputStream(pdf(1)), 4, bmp, SignSpot.BOTTOM_RIGHT, SignSize.SMALL, null, ByteArrayOutputStream()) }.exceptionOrNull()
        assertEquals("Ese PDF no tiene la página 5", e?.message)
        val e2 = runCatching { PdfSign.sign(ByteArrayInputStream("hola".toByteArray()), 0, bmp, SignSpot.BOTTOM_RIGHT, SignSize.SMALL, null, ByteArrayOutputStream()) }.exceptionOrNull()
        assertNotNull(e2); assertEquals("No parece un PDF válido", e2?.message)
    }

    @Test fun latin1ReplacesUnsupportedCharacters() {
        assertEquals("Firmado el 06/12/2026 ?", PdfSign.latin1("Firmado el 06/12/2026 ✓"))
        assertEquals("Peña", PdfSign.latin1("Peña"))
    }
}
