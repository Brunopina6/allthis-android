package com.allthis.core.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

/**
 * OCR local con ML Kit (modelo latino incluido en la APK: sin Internet ni coste).
 * Imágenes: se decodifican reducidas (≤ 2400 px) y con la rotación EXIF aplicada.
 * PDF: se renderizan hasta [MAX_PDF_PAGES] páginas con PdfRenderer y se reconocen una a una.
 */
class OcrEngine(private val context: Context) {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun recognize(file: File, mime: String): String = when {
        mime.startsWith("image/") -> recognizeImage(file)
        mime == "application/pdf" -> recognizePdf(file)
        else -> throw IllegalArgumentException("Tipo no compatible con OCR")
    }

    private suspend fun recognizeBitmap(bmp: Bitmap): String =
        recognizer.process(InputImage.fromBitmap(bmp, 0)).await().text

    private suspend fun recognizeImage(file: File): String {
        val bmp = withContext(Dispatchers.IO) { decodeScaled(file, 2400) } ?: error("Imagen no legible")
        return try { recognizeBitmap(bmp) } finally { bmp.recycle() }
    }

    private suspend fun recognizePdf(file: File): String {
        val out = StringBuilder()
        withContext(Dispatchers.IO) { ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY) }.use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                for (i in 0 until minOf(renderer.pageCount, MAX_PDF_PAGES)) {
                    val bmp = renderer.openPage(i).use { page ->
                        val scale = 1600f / page.width.coerceAtLeast(1)
                        val w = (page.width * scale).toInt().coerceIn(1, 2400)
                        val h = (page.height * scale).toInt().coerceIn(1, 3400)
                        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                            it.eraseColor(Color.WHITE)
                            page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                    try {
                        val t = recognizeBitmap(bmp)
                        if (t.isNotBlank()) out.append(t).append("\n\n")
                    } finally { bmp.recycle() }
                    if (out.length > MAX_CHARS) break
                }
            }
        }
        return out.toString().take(MAX_CHARS).trim()
    }

    companion object {
        const val MAX_PDF_PAGES = 15
        const val MAX_CHARS = 100_000

        /** Decodifica una imagen sin cargarla entera a resolución completa y la endereza según EXIF. */
        fun decodeScaled(file: File, maxSide: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            if (bounds.outWidth <= 0) return null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
            val bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
            val rotation = runCatching { ExifInterface(file.path).rotationDegrees }.getOrDefault(0)
            if (rotation == 0) return bmp
            val m = Matrix().apply { postRotate(rotation.toFloat()) }
            return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also { if (it !== bmp) bmp.recycle() }
        }
    }
}
