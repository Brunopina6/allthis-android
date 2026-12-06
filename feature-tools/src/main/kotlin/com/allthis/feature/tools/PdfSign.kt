package com.allthis.feature.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.util.Matrix
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.min

/** Dónde se coloca la firma en la página (tal como se ve en pantalla). */
enum class SignSpot(val label: String) {
    BOTTOM_RIGHT("Abajo derecha"), BOTTOM_CENTER("Abajo centro"), BOTTOM_LEFT("Abajo izquierda"), TOP_RIGHT("Arriba derecha"),
}

/** Tamaño de la firma: fracción del ancho de la página. */
enum class SignSize(val label: String, val fraction: Float) { SMALL("Pequeña", 0.22f), MEDIUM("Mediana", 0.32f), LARGE("Grande", 0.45f) }

/** Rectángulo en puntos PDF, con el origen abajo a la izquierda de la página tal como se ve. */
data class SignBox(val x: Float, val y: Float, val w: Float, val h: Float)

/**
 * A2 · Firma visual: dibuja una imagen de la firma (y, si se quiere, un texto con la fecha) encima de una página.
 * Es una firma «de imagen», no una firma digital con certificado: lo dice la pantalla. El original no se toca;
 * el resultado es un PDF nuevo que conserva el texto (no se convierte en imagen).
 */
object PdfSign {
    const val FONT_SIZE = 9f

    /** Calcula dónde va la firma en una página de [pageW]×[pageH] puntos (ya girada como se ve). */
    fun box(pageW: Float, pageH: Float, imgW: Int, imgH: Int, spot: SignSpot, size: SignSize, withText: Boolean): SignBox {
        require(imgW > 0 && imgH > 0)
        val margin = min(pageW, pageH) * 0.06f
        var w = pageW * size.fraction
        var h = w * imgH / imgW
        val maxH = pageH * 0.25f
        if (h > maxH) { h = maxH; w = h * imgW / imgH }
        val textSpace = if (withText) FONT_SIZE + 4f else 0f
        val x = when (spot) {
            SignSpot.BOTTOM_LEFT -> margin
            SignSpot.BOTTOM_CENTER -> (pageW - w) / 2f
            SignSpot.BOTTOM_RIGHT, SignSpot.TOP_RIGHT -> pageW - margin - w
        }
        val y = when (spot) {
            SignSpot.TOP_RIGHT -> pageH - margin - h
            else -> margin + textSpace
        }
        return SignBox(x, y, w, h)
    }

    /**
     * Firma la página [pageIndex] (desde 0) y guarda el PDF resultante en [out].
     * Las páginas giradas (/Rotate 90, 180 o 270) se tienen en cuenta para que la firma salga derecha.
     */
    fun sign(input: InputStream, pageIndex: Int, signature: Bitmap, spot: SignSpot, size: SignSize, text: String?, out: OutputStream): Int {
        val doc = try { PDDocument.load(input, MemoryUsageSetting.setupMixed(32L * 1024 * 1024)) } catch (e: InvalidPasswordException) {
            throw PdfToolError("Ese PDF está protegido con contraseña")
        } catch (e: java.io.IOException) { throw PdfToolError("No parece un PDF válido") }
        doc.use { d ->
            if (d.isEncrypted) throw PdfToolError("Ese PDF tiene restricciones de seguridad y no se puede firmar")
            if (pageIndex !in 0 until d.numberOfPages) throw PdfToolError("Ese PDF no tiene la página ${pageIndex + 1}")
            val page = d.getPage(pageIndex)
            val crop = page.cropBox
            val rot = ((page.rotation % 360) + 360) % 360
            val turned = rot == 90 || rot == 270
            val viewW = if (turned) crop.height else crop.width
            val viewH = if (turned) crop.width else crop.height
            val withText = !text.isNullOrBlank()
            val b = box(viewW, viewH, signature.width, signature.height, spot, size, withText)
            val img = LosslessFactory.createFromImage(d, signature)
            PDPageContentStream(d, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                // Pasa de las coordenadas «como se ve» a las de la página.
                val (llx, lly) = crop.lowerLeftX to crop.lowerLeftY
                val m = when (rot) {
                    90 -> Matrix(0f, 1f, -1f, 0f, llx + crop.width, lly)
                    180 -> Matrix(-1f, 0f, 0f, -1f, llx + crop.width, lly + crop.height)
                    270 -> Matrix(0f, -1f, 1f, 0f, llx, lly + crop.height)
                    else -> Matrix(1f, 0f, 0f, 1f, llx, lly)
                }
                cs.transform(m)
                cs.drawImage(img, b.x, b.y, b.w, b.h)
                if (withText) {
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, FONT_SIZE)
                    cs.setNonStrokingColor(0.1f, 0.12f, 0.2f)
                    cs.newLineAtOffset(b.x, b.y - FONT_SIZE - 2f)
                    cs.showText(latin1(text!!))
                    cs.endText()
                }
            }
            d.save(out)
            return d.numberOfPages
        }
    }

    /** Helvetica estándar solo admite Latin-1: lo que no quepa se cambia por «?». */
    internal fun latin1(s: String) = s.map { if (it.code in 32..255) it else '?' }.joinToString("")

    /**
     * Pasa los trazos dibujados en pantalla (en píxeles) a una imagen con fondo transparente, recortada a lo dibujado.
     * Devuelve null si no hay nada dibujado.
     */
    fun render(strokes: List<List<Pair<Float, Float>>>, strokePx: Float, color: Int = 0xFF1A1F33.toInt()): Bitmap? {
        val pts = strokes.flatten()
        if (pts.isEmpty()) return null
        val pad = strokePx * 2
        val minX = pts.minOf { it.first } - pad; val minY = pts.minOf { it.second } - pad
        val maxX = pts.maxOf { it.first } + pad; val maxY = pts.maxOf { it.second } + pad
        val w = (maxX - minX).toInt().coerceIn(1, 4000); val h = (maxY - minY).toInt().coerceIn(1, 4000)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color; style = Paint.Style.STROKE; strokeWidth = strokePx; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        val canvas = Canvas(bmp)
        strokes.forEach { s ->
            if (s.isEmpty()) return@forEach
            if (s.size == 1) {
                paint.style = Paint.Style.FILL
                canvas.drawCircle(s[0].first - minX, s[0].second - minY, strokePx / 2, paint)
                paint.style = Paint.Style.STROKE
                return@forEach
            }
            val path = Path().apply { moveTo(s[0].first - minX, s[0].second - minY) }
            for (i in 1 until s.size) {
                val (px, py) = s[i - 1]; val (x, y) = s[i]
                path.quadTo(px - minX, py - minY, (px + x) / 2 - minX, (py + y) / 2 - minY)
            }
            path.lineTo(s.last().first - minX, s.last().second - minY)
            canvas.drawPath(path, paint)
        }
        return bmp
    }
}
