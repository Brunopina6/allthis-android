package com.allthis.core.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * NODE-QR · Leer un código desde una foto elegida por el usuario con el selector de fotos de Android
 * (no necesita permisos de almacenamiento). La foto no se copia ni se guarda: solo se lee en memoria.
 */
object ImageCodeReader {
    sealed interface Outcome {
        data class Found(val result: QrResult) : Outcome
        data object NotFound : Outcome
        data object Unreadable : Outcome
    }

    suspend fun read(context: Context, uri: Uri): Outcome = withContext(Dispatchers.Default) {
        val bmp = runCatching { load(context, uri, QrImageReader.MAX_SIDE) }.getOrNull() ?: return@withContext Outcome.Unreadable
        try {
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            QrImageReader.decode(px, bmp.width, bmp.height)?.let { Outcome.Found(it) } ?: Outcome.NotFound
        } finally {
            bmp.recycle()
        }
    }

    /** Carga la imagen reducida (lado ≤ [maxSide]) y enderezada según su EXIF. */
    private fun load(context: Context, uri: Uri, maxSide: Int): Bitmap? {
        val cr = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val bmp = cr.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 })
        } ?: return null
        val rotation = runCatching { cr.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0 }.getOrDefault(0)
        if (rotation == 0) return bmp
        val m = Matrix().apply { postRotate(rotation.toFloat()) }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also { if (it !== bmp) bmp.recycle() }
    }
}
