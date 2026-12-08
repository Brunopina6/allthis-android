package com.allthis.ios.data

import kotlinx.serialization.Serializable

/** Archivo guardado por la app (nota de voz, escaneo, PDF). [path] es relativo a la carpeta de documentos de la app. */
@Serializable
data class StoredFile(
    val id: String,
    val kind: String,
    val name: String,
    val path: String,
    val at: Long,
    val seconds: Double? = null,
    val pages: Int? = null,
    /** Transcripción de una nota de voz. */
    val text: String = "",
)

object FileKind { const val VOICE = "voz"; const val SCAN = "escaneo"; const val PDF = "pdf"; const val IMAGE = "imagen"; const val OTHER = "archivo" }

/** Funciones del teléfono que trabajan con archivos (micrófono, cámara de documentos, PDF, fotos). */
expect object Device {
    fun requestMic(onResult: (Boolean) -> Unit)
    fun startRecording(path: String): Boolean
    /** Para la grabación; devuelve los segundos grabados o null si falló. */
    fun stopRecording(): Double?
    /** Nivel de sonido 0–1 mientras se graba. */
    fun recordingLevel(): Float
    fun play(path: String, onEnd: () -> Unit): Boolean
    fun stopPlaying()
    /** Transcribe en el propio iPhone cuando el sistema lo permite. */
    fun transcribe(path: String, onResult: (String?, String?) -> Unit)

    /** Escanea con la cámara de documentos de iOS y guarda un PDF en [path]. */
    fun scanDocument(path: String, onResult: (Int?, String?) -> Unit)

    /** Elige PDF (copiados a la carpeta temporal); devuelve sus rutas absolutas. */
    fun pickPdfs(multiple: Boolean, onPicked: (List<String>) -> Unit)
    fun pdfPageCount(absPath: String): Int
    fun mergePdfs(absPaths: List<String>, outPath: String): Int?
    /** Páginas desde 1. Devuelve cuántas tiene el nuevo PDF. */
    fun extractPages(absPath: String, pages: List<Int>, outPath: String): Int?
    /** Rehace cada página como imagen comprimida con la calidad [quality]. Devuelve los bytes del resultado. */
    fun compressPdf(absPath: String, outPath: String, quality: PdfQuality): Long?
    /** Pinta la firma en la página [pageIndex] (desde 0) y guarda un PDF nuevo; el original no cambia. Devuelve un error o null si fue bien. */
    fun signPdf(absPath: String, pageIndex: Int, strokes: List<Stroke>, strokeWidth: Double, spot: SignSpot, size: SignSize, text: String?, outPath: String): String?
    /** Elige una foto y la guarda sin ubicación ni datos de la cámara; devuelve la ruta absoluta del archivo limpio. */
    fun photoWithoutLocation(onResult: (String?, String?) -> Unit)
    /** Elige hasta [max] fotos (capturas) y las guarda sin ubicación ni datos de la cámara en archivos temporales; lista vacía si se cancela. */
    fun photosWithoutLocation(max: Int, onResult: (List<String>, String?) -> Unit)

    fun fileSize(path: String): Long?
    /** Compartir (ruta relativa a documentos o absoluta). */
    fun share(path: String)
    /** Comparte varios archivos a la vez (rutas absolutas); desde la hoja de iOS se pueden guardar en Fotos. */
    fun shareMany(paths: List<String>)
    fun delete(path: String)
    /** Guarda bytes en [path] (relativo a la carpeta de la app), creando las carpetas. Escritura atómica y protegida por iOS. */
    fun writeBytes(path: String, bytes: ByteArray): Boolean
}

/** Páginas escritas como «1-3, 5, 8-9». Null si hay algo mal o fuera de 1..[max]. */
object PageRanges {
    fun parse(text: String, max: Int): List<Int>? {
        val out = mutableListOf<Int>()
        for (part in text.split(',').map { it.trim() }.filter { it.isNotEmpty() }) {
            val r = part.split('-').map { it.trim().toIntOrNull() ?: return null }
            when (r.size) {
                1 -> out += r[0]
                2 -> if (r[0] <= r[1]) out += (r[0]..r[1]) else return null
                else -> return null
            }
        }
        return out.distinct().takeIf { it.isNotEmpty() && it.all { p -> p in 1..max } }
    }
}
