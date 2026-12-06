package com.allthis.feature.tools

import android.graphics.Bitmap
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.io.File

/** PDF e imágenes con archivos generados en la prueba (sin documentos reales). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PdfOpsTest {
    @Before fun setUp() { PdfOps.init(ApplicationProvider.getApplicationContext()) }

    /** PDF de [n] páginas; el ancho de cada página codifica su número (100 + i) para comprobar el orden. */
    private fun pdf(n: Int, base: Int = 100): ByteArray = ByteArrayOutputStream().also { out ->
        PDDocument().use { d -> repeat(n) { i -> d.addPage(PDPage(PDRectangle((base + i).toFloat(), 500f))) }; d.save(out) }
    }.toByteArray()

    private fun widths(bytes: ByteArray) = PDDocument.load(bytes).use { d -> (0 until d.numberOfPages).map { d.getPage(it).mediaBox.width.toInt() } }

    @Test fun mergeKeepsOrderAndPages() {
        val a = pdf(2, 100); val b = pdf(3, 200)
        val out = ByteArrayOutputStream()
        val n = PdfOps.merge(listOf({ ByteArrayInputStream(b) }, { ByteArrayInputStream(a) }), out)
        assertEquals(5, n)
        assertEquals(listOf(200, 201, 202, 100, 101), widths(out.toByteArray()))
    }

    @Test fun mergeNeedsTwo() {
        val e = runCatching { PdfOps.merge(listOf({ ByteArrayInputStream(pdf(1)) }), ByteArrayOutputStream()) }.exceptionOrNull()
        assertTrue(e is PdfToolError)
    }

    @Test fun extractSelectedPagesInOrder() {
        val out = ByteArrayOutputStream()
        assertEquals(3, PdfOps.extract(ByteArrayInputStream(pdf(6)), listOf(4, 0, 2), out))
        assertEquals(listOf(104, 100, 102), widths(out.toByteArray()))
        assertEquals(6, PdfOps.pageCount(ByteArrayInputStream(pdf(6))))
    }

    @Test fun notAPdfGivesClearMessage() {
        val e = runCatching { PdfOps.pageCount(ByteArrayInputStream("hola".toByteArray())) }.exceptionOrNull()
        assertEquals("No parece un PDF válido", e?.message)
    }

    @Test fun stripsGpsFromJpeg() {
        val f = File.createTempFile("foto", ".jpg")
        Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, f.outputStream())
        ExifInterface(f).apply {
            setLatLong(43.2630, -2.9350) // coordenadas ficticias
            setAttribute(ExifInterface.TAG_MAKE, "Prueba")
            saveAttributes()
        }
        assertTrue(PdfOps.hasLocation(f))
        assertTrue(PdfOps.stripLocation(f))
        val e = ExifInterface(f)
        assertNull(e.latLong)
        assertFalse(PdfOps.hasLocation(f))
        assertEquals("Prueba", e.getAttribute(ExifInterface.TAG_MAKE)) // el resto de datos se conserva
        assertFalse(PdfOps.stripLocation(f)) // segunda vez: ya no tenía
        f.delete()
    }

    @Test fun sizeTextIsSpanish() {
        assertEquals("1,5 MB", sizeText(1_572_864))
        assertEquals("200 KB", sizeText(204_800))
    }
}
