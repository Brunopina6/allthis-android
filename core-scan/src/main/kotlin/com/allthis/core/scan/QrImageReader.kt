package com.allthis.core.scan

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.Result
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer

/**
 * NODE-QR · Lee un código QR o de barras de una imagen ya cargada (por ejemplo, una foto de la galería),
 * en el móvil y sin conexión, con ZXing core. No abre nada: devuelve el contenido para mostrarlo antes.
 */
object QrImageReader {
    /** Lado máximo con el que conviene cargar la foto: suficiente para leer el código y sin agotar la memoria. */
    const val MAX_SIDE = 1_600

    private val FORMATS = listOf(
        BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC, BarcodeFormat.PDF_417,
        BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E,
        BarcodeFormat.CODE_128, BarcodeFormat.CODE_39, BarcodeFormat.ITF,
    )
    private val HINTS = mapOf(
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.POSSIBLE_FORMATS to FORMATS,
        DecodeHintType.CHARACTER_SET to "UTF-8",
    )

    /** [pixels] en ARGB (como `Bitmap.getPixels`). Devuelve null si no hay ningún código legible. */
    fun decode(pixels: IntArray, width: Int, height: Int): QrResult? {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return null
        val source = RGBLuminanceSource(width, height, pixels)
        // Primero normal; después invertido (códigos claros sobre fondo oscuro).
        return attempt(source) ?: attempt(source.invert())
    }

    private fun attempt(source: LuminanceSource): QrResult? {
        val reader = MultiFormatReader().apply { setHints(HINTS) }
        for (bitmap in listOf(BinaryBitmap(HybridBinarizer(source)), BinaryBitmap(GlobalHistogramBinarizer(source)))) {
            try {
                return toResult(reader.decodeWithState(bitmap))
            } catch (_: NotFoundException) {
            } catch (_: ReaderException) {
            } finally {
                reader.reset()
            }
        }
        return null
    }

    internal fun toResult(r: Result): QrResult? {
        val raw = r.text?.takeIf { it.isNotEmpty() } ?: return null
        val product = r.barcodeFormat in setOf(BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E)
        val kind = if (product) QrKind.PRODUCT else QrParse.kindOf(raw)
        return QrResult(raw, kind, formatLabel(r.barcodeFormat))
    }

    fun formatLabel(f: BarcodeFormat): String = when (f) {
        BarcodeFormat.QR_CODE -> "QR"
        BarcodeFormat.EAN_13, BarcodeFormat.EAN_8 -> "EAN"
        BarcodeFormat.UPC_A, BarcodeFormat.UPC_E -> "UPC"
        BarcodeFormat.CODE_128 -> "Code 128"
        BarcodeFormat.CODE_39 -> "Code 39"
        BarcodeFormat.DATA_MATRIX -> "Data Matrix"
        BarcodeFormat.PDF_417 -> "PDF417"
        BarcodeFormat.AZTEC -> "Aztec"
        else -> "Código"
    }
}
