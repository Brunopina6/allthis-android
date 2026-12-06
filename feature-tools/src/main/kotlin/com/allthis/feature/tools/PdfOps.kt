package com.allthis.feature.tools

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** Error con un mensaje que se puede enseñar tal cual al usuario. */
class PdfToolError(message: String) : Exception(message)

/**
 * Operaciones de «PDF e imágenes» (A2). Todo ocurre en el móvil: nada se sube a ningún sitio y los
 * originales nunca se modifican; el resultado siempre es un archivo nuevo que el usuario decide dónde guardar.
 */
object PdfOps {
    @Volatile private var ready = false

    fun init(context: Context) {
        if (!ready) { PDFBoxResourceLoader.init(context.applicationContext); ready = true }
    }

    private fun mem() = MemoryUsageSetting.setupMixed(32L * 1024 * 1024)

    private fun <T> load(input: InputStream, block: (PDDocument) -> T): T {
        val doc = try { PDDocument.load(input, mem()) } catch (e: InvalidPasswordException) {
            throw PdfToolError("Ese PDF está protegido con contraseña")
        } catch (e: java.io.IOException) {
            throw PdfToolError("No parece un PDF válido")
        }
        return doc.use(block)
    }

    fun pageCount(input: InputStream): Int = load(input) { it.numberOfPages }

    /** Une los PDF en el orden dado. Devuelve el número total de páginas. */
    fun merge(inputs: List<() -> InputStream>, out: OutputStream): Int {
        if (inputs.size < 2) throw PdfToolError("Elige al menos dos PDF")
        PDDocument(mem()).use { dest ->
            val merger = PDFMergerUtility()
            val opened = mutableListOf<PDDocument>()
            try {
                inputs.forEachIndexed { i, open ->
                    val src = try { open().use { PDDocument.load(it, mem()) } } catch (e: InvalidPasswordException) {
                        throw PdfToolError("El PDF nº ${i + 1} está protegido con contraseña")
                    } catch (e: java.io.IOException) { throw PdfToolError("El archivo nº ${i + 1} no parece un PDF válido") }
                    opened += src
                    merger.appendDocument(dest, src)
                }
                dest.save(out)
                return dest.numberOfPages
            } finally { opened.forEach { runCatching { it.close() } } }
        }
    }

    /** Copia a un PDF nuevo solo las páginas indicadas (índices desde 0), en ese orden. */
    fun extract(input: InputStream, pages: List<Int>, out: OutputStream): Int = load(input) { src ->
        if (pages.isEmpty()) throw PdfToolError("No hay páginas que sacar")
        PDDocument(mem()).use { dest ->
            pages.forEach { i -> dest.importPage(src.getPage(i)) }
            dest.save(out)
            dest.numberOfPages
        }
    }

    /**
     * Comprime volviendo a dibujar cada página como imagen JPEG. Va muy bien con documentos escaneados y
     * fotos; a cambio, el texto deja de poder seleccionarse. [dpi] 150 = buena calidad, 100 = más ligero.
     */
    fun compress(pfd: ParcelFileDescriptor, dpi: Int, quality: Float, out: OutputStream): Int {
        val renderer = try { PdfRenderer(pfd) } catch (e: SecurityException) {
            throw PdfToolError("Ese PDF está protegido con contraseña")
        } catch (e: java.io.IOException) { throw PdfToolError("No parece un PDF válido") }
        renderer.use { r ->
            PDDocument(mem()).use { dest ->
                for (i in 0 until r.pageCount) {
                    r.openPage(i).use { page ->
                        val scale = dpi / 72f
                        val w = (page.width * scale).toInt().coerceIn(1, 4000)
                        val h = (page.height * scale).toInt().coerceIn(1, 4000)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        val pdPage = PDPage(PDRectangle(page.width.toFloat(), page.height.toFloat()))
                        dest.addPage(pdPage)
                        val img = JPEGFactory.createFromImage(dest, bmp, quality)
                        PDPageContentStream(dest, pdPage).use { it.drawImage(img, 0f, 0f, page.width.toFloat(), page.height.toFloat()) }
                        bmp.recycle()
                    }
                }
                dest.save(out)
                return dest.numberOfPages
            }
        }
    }

    // ------------------------------------------------------------------ fotos

    /** Etiquetas EXIF que revelan dónde se hizo la foto. */
    val GPS_TAGS = listOf(
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_GPS_PROCESSING_METHOD, ExifInterface.TAG_GPS_AREA_INFORMATION, ExifInterface.TAG_GPS_IMG_DIRECTION,
        ExifInterface.TAG_GPS_IMG_DIRECTION_REF, ExifInterface.TAG_GPS_DEST_LATITUDE, ExifInterface.TAG_GPS_DEST_LATITUDE_REF,
        ExifInterface.TAG_GPS_DEST_LONGITUDE, ExifInterface.TAG_GPS_DEST_LONGITUDE_REF, ExifInterface.TAG_GPS_DEST_BEARING,
        ExifInterface.TAG_GPS_DEST_BEARING_REF, ExifInterface.TAG_GPS_DEST_DISTANCE, ExifInterface.TAG_GPS_DEST_DISTANCE_REF,
        ExifInterface.TAG_GPS_SPEED, ExifInterface.TAG_GPS_SPEED_REF, ExifInterface.TAG_GPS_TRACK, ExifInterface.TAG_GPS_TRACK_REF,
        ExifInterface.TAG_GPS_MAP_DATUM, ExifInterface.TAG_GPS_SATELLITES, ExifInterface.TAG_GPS_STATUS, ExifInterface.TAG_GPS_MEASURE_MODE,
        ExifInterface.TAG_GPS_DOP, ExifInterface.TAG_GPS_DIFFERENTIAL, ExifInterface.TAG_GPS_H_POSITIONING_ERROR, ExifInterface.TAG_GPS_VERSION_ID,
    )

    /** Quita la ubicación de un archivo de imagen (JPEG, PNG o WebP). Devuelve true si tenía ubicación. */
    fun stripLocation(file: File): Boolean {
        val exif = ExifInterface(file)
        val had = exif.latLong != null || GPS_TAGS.any { exif.getAttribute(it) != null }
        GPS_TAGS.forEach { exif.setAttribute(it, null) }
        exif.saveAttributes()
        return had
    }

    fun hasLocation(file: File): Boolean = ExifInterface(file).let { e -> e.latLong != null || GPS_TAGS.any { e.getAttribute(it) != null } }

    data class PhotoResult(val saved: Int, val hadLocation: Int, val unsupported: List<String>, val failed: Int)

    /**
     * Hace una copia sin ubicación de cada foto en Imágenes/AllThis. Los originales no se tocan.
     * HEIC y otros formatos que Android no sabe reescribir se avisan aparte.
     */
    fun cleanPhotos(context: Context, uris: List<Uri>): PhotoResult {
        val cr = context.contentResolver
        val dir = File(context.cacheDir, "clean-photos").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        var saved = 0; var had = 0; var failed = 0
        val unsupported = mutableListOf<String>()
        uris.forEachIndexed { i, uri ->
            val mime = cr.getType(uri) ?: "image/jpeg"
            val ext = when (mime) { "image/jpeg" -> "jpg"; "image/png" -> "png"; "image/webp" -> "webp"; else -> null }
            val name = displayName(context, uri)?.substringBeforeLast('.') ?: "foto-${i + 1}"
            if (ext == null) { unsupported += name; return@forEachIndexed }
            val tmp = File(dir, "f$i.$ext")
            try {
                cr.openInputStream(uri)?.use { input -> tmp.outputStream().use { input.copyTo(it) } } ?: throw java.io.IOException()
                if (stripLocation(tmp)) had++
                if (saveToPictures(context, tmp, "$name-sin-ubicacion.$ext", mime)) saved++ else failed++
            } catch (e: Exception) { failed++ } finally { tmp.delete() }
        }
        return PhotoResult(saved, had, unsupported, failed)
    }

    private fun saveToPictures(context: Context, file: File, name: String, mime: String): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/AllThis")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val cr = context.contentResolver
        val uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        return try {
            cr.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } ?: throw java.io.IOException()
            cr.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            true
        } catch (e: Exception) { cr.delete(uri, null, null); false }
    }

    fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    fun size(context: Context, uri: Uri): Long? = runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
        }
    }.getOrNull()
}
