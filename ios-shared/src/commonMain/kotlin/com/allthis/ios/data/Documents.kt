package com.allthis.ios.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/**
 * Documento guardado en AllThis (equivale al `Document` de Android): una copia del archivo en la carpeta de la app
 * (`Documentos/…`), con su huella SHA-256 para no guardarlo dos veces. El archivo original (en Archivos, Fotos…) nunca se toca.
 *
 * Las fichas antiguas sin archivo (registros `Rec` de tipo «document», también las traídas de Android) se siguen viendo en la
 * misma pantalla; si se les adjunta un archivo, el documento nuevo apunta a la ficha con [recId] y la ficha se queda como estaba.
 */
@Serializable
data class DocItem(
    val id: String,
    val title: String,
    /** Nombre del archivo ya saneado («Contrato luz.pdf»). */
    val fileName: String,
    /** Ruta relativa a la carpeta de la app. */
    val path: String,
    val mime: String = "",
    val size: Long = 0,
    /** SHA-256 en hexadecimal del archivo guardado. */
    val sha256: String = "",
    /** De dónde vino: «archivo», «foto», «escaneo» o «allthis». */
    val source: String = DocSource.FILE,
    val category: String = "Otros",
    val tags: List<String> = emptyList(),
    val favorite: Boolean = false,
    /** Caducidad AAAA-MM-DD (DNI, carné, seguro…). */
    val expires: String? = null,
    /** Días antes de la caducidad en que avisa para renovarlo. */
    val remindDays: Int = 30,
    /** Número o referencia. */
    val reference: String = "",
    val note: String = "",
    /** Texto leído con OCR (o el texto del PDF), solo para buscar. */
    val ocr: String = "",
    val ocrState: String = OcrState.PENDING,
    /** Ficha antigua («document») a la que se le adjuntó este archivo. */
    val recId: String? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

object DocSource { const val FILE = "archivo"; const val PHOTO = "foto"; const val SCAN = "escaneo"; const val APP = "allthis" }
object OcrState { const val PENDING = ""; const val RUNNING = "leyendo"; const val DONE = "hecho"; const val EMPTY = "sin texto"; const val FAILED = "error" }

/** Leer y elegir archivos de cualquier tipo, y verlos con la vista previa de iOS. */
expect object FileIo {
    /** Elegir uno o varios archivos de cualquier tipo en Archivos. iOS entrega copias temporales: el original no se toca. */
    fun pickAny(onPicked: (List<String>) -> Unit)
    /** Bytes de un archivo (ruta relativa a la carpeta de la app o absoluta), o null si no se puede leer. */
    fun readBytes(path: String): ByteArray?
    fun exists(path: String): Boolean
    /** Vista previa de iOS (QuickLook) de un archivo guardado. */
    fun preview(path: String)
    /** Vista previa de unos bytes (archivo de la bóveda ya descifrado): se escriben en la carpeta temporal y se borran al cerrar. */
    fun previewBytes(bytes: ByteArray, fileName: String)
    /** Compartir unos bytes como archivo (copia de la bóveda): temporal que se borra al cerrar la hoja. */
    fun shareBytes(bytes: ByteArray, fileName: String)
}

/** Reconocimiento de texto (iPhone: Vision, en el propio teléfono). */
expect object Ocr {
    /**
     * Texto de una imagen o de las páginas de un PDF ([path] relativo a la carpeta de la app o absoluto). En los PDF con texto se
     * usa ese texto; en los escaneados, cada página se pasa por OCR. [onResult] recibe (texto, null) o (null, motivo) en el hilo principal.
     */
    fun recognize(path: String, languages: List<String>, onResult: (String?, String?) -> Unit)
}

object Docs {
    val categories = listOf("Identidad", "Coche", "Casa", "Salud", "Trabajo", "Banco", "Seguros", "Estudios", "Facturas", "Otros")
    val ocrLanguages = listOf("es-ES", "en-US")
    private val visionCodes = mapOf("es" to "es-ES", "en" to "en-US", "fr" to "fr-FR", "de" to "de-DE", "it" to "it-IT", "pt" to "pt-BR",
        "zh-Hans" to "zh-Hans", "zh-Hant" to "zh-Hant", "ja" to "ja-JP", "ko" to "ko-KR", "ru" to "ru-RU", "uk" to "uk-UA")

    /** Idiomas para el OCR: primero el del texto (si se sabe), después español e inglés. iOS ignora los que no sepa leer. */
    fun ocrLanguagesFor(code: String?): List<String> = (listOfNotNull(visionCodes[code]) + ocrLanguages).distinct()
    const val DIR = "Documentos"
    /** Tamaño máximo que se copia (se lee entero en memoria para calcular la huella). */
    const val MAX_BYTES = 200L * 1024 * 1024

    private val bad = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

    /** Nombre de archivo seguro: sin rutas ni caracteres prohibidos, sin puntos al principio y como mucho 80 caracteres (con la extensión). */
    fun safeName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\').replace(bad, " ").replace(Regex("\\s+"), " ").trim().trimStart('.').trim()
        if (base.isBlank()) return "documento"
        val ext = base.substringAfterLast('.', "").takeIf { it.isNotEmpty() && it.length <= 8 && it != base }?.lowercase()
        val stem = (if (ext != null) base.dropLast(ext.length + 1) else base).trim().trimEnd('.').ifBlank { "documento" }
        val max = 80 - (ext?.length?.plus(1) ?: 0)
        return stem.take(max).trim() + (ext?.let { ".$it" } ?: "")
    }

    fun mime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "pdf" -> "application/pdf"
        "jpg", "jpeg" -> "image/jpeg"; "png" -> "image/png"; "heic" -> "image/heic"; "gif" -> "image/gif"; "webp" -> "image/webp"; "tif", "tiff" -> "image/tiff"
        "txt", "md", "csv" -> "text/plain"
        "doc" -> "application/msword"; "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xls" -> "application/vnd.ms-excel"; "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "ppt", "pptx" -> "application/vnd.ms-powerpoint"
        "zip" -> "application/zip"
        "m4a", "mp3", "wav" -> "audio/" + name.substringAfterLast('.').lowercase()
        else -> "application/octet-stream"
    }

    /** ¿Se le puede pasar OCR (imagen o PDF)? */
    fun canOcr(mime: String) = mime == "application/pdf" || mime.startsWith("image/")

    fun hex(b: ByteArray): String = b.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    fun sha256(bytes: ByteArray): String = hex(Sha256.digest(bytes))

    /** Título a partir del nombre del archivo («Contrato_luz-2024.pdf» → «Contrato luz 2024»). */
    fun titleFrom(fileName: String): String = fileName.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').replace(Regex("\\s+"), " ").trim().ifBlank { "Documento" }

    /** Día en que avisa para renovarlo, o null si no caduca. */
    fun renewDay(d: DocItem): String? = d.expires?.let { Days.plus(it, -d.remindDays.coerceIn(0, 365)) }

    fun badge(d: DocItem, today: kotlinx.datetime.LocalDate): Badge? = Days.dueBadge(d.expires, today, "Caduca", d.remindDays.coerceAtLeast(7))

    /** Texto limpio de OCR: sin espacios repetidos ni líneas vacías seguidas. */
    fun cleanOcr(text: String): String = text.lines().map { it.replace(Regex("[ \\t]+"), " ").trim() }
        .fold(mutableListOf<String>()) { acc, l -> if (!(l.isEmpty() && acc.lastOrNull()?.isEmpty() == true)) acc += l; acc }
        .joinToString("\n").trim()

    /** Resultado de importar un archivo. */
    sealed interface Imported {
        data class Added(val doc: DocItem) : Imported
        data class Duplicate(val existing: DocItem) : Imported
        data class Failed(val reason: String) : Imported
    }

    /**
     * Copia [bytes] a la carpeta de la app (con nombre saneado) y anota el documento. Si ya hay uno con la misma huella no copia nada.
     * El hash se calcula fuera del hilo principal.
     */
    suspend fun import(store: Store, bytes: ByteArray?, originalName: String, source: String, recId: String? = null): Imported {
        if (bytes == null) return Imported.Failed("No se pudo leer el archivo.")
        if (bytes.isEmpty()) return Imported.Failed("El archivo está vacío.")
        if (bytes.size > MAX_BYTES) return Imported.Failed("El archivo es demasiado grande (más de 200 MB).")
        val hash = withContext(Dispatchers.Default) { sha256(bytes) }
        store.data.value.docs.firstOrNull { it.sha256 == hash }?.let { return Imported.Duplicate(it) }
        val name = safeName(originalName)
        val path = "$DIR/${hash.take(12)}-$name"
        if (!Device.writeBytes(path, bytes)) return Imported.Failed("No se pudo guardar la copia. Comprueba el espacio libre.")
        val rec = recId?.let { id -> store.data.value.records.firstOrNull { it.id == id } }
        val now = Store.now()
        val doc = DocItem(
            id = "", title = rec?.title ?: titleFrom(name), fileName = name, path = path, mime = mime(name), size = bytes.size.toLong(), sha256 = hash,
            source = source, category = rec?.status?.takeIf { it in categories } ?: "Otros", tags = rec?.tags.orEmpty(), expires = rec?.endDate,
            reference = rec?.place.orEmpty(), note = rec?.note.orEmpty(), ocrState = if (canOcr(mime(name))) OcrState.PENDING else OcrState.EMPTY,
            recId = recId, createdAt = now, updatedAt = now,
        )
        return Imported.Added(doc.copy(id = store.addDoc(doc)))
    }

    /** Lee el texto del documento guardado y lo anota para la búsqueda. */
    fun runOcr(store: Store, id: String, onDone: (String?) -> Unit = {}) {
        val d = store.data.value.docs.firstOrNull { it.id == id } ?: return
        if (!canOcr(d.mime)) { onDone(null); return }
        store.setDocOcr(id, d.ocr, OcrState.RUNNING)
        Ocr.recognize(d.path, ocrLanguages) { text, err ->
            val clean = text?.let(::cleanOcr).orEmpty()
            store.setDocOcr(id, clean, when { err != null -> OcrState.FAILED; clean.isBlank() -> OcrState.EMPTY; else -> OcrState.DONE })
            onDone(err)
        }
    }
}

// ── Cambios en los datos (documentos) ──

fun Store.addDoc(d: DocItem): String {
    val id = d.id.ifBlank { "d" + Store.now().toString(36) + kotlin.random.Random.nextLong(0, Long.MAX_VALUE).toString(36).take(6) }
    update { it.copy(docs = listOf(d.copy(id = id)) + it.docs) }
    return id
}

fun Store.saveDoc(d: DocItem) = update { a -> a.copy(docs = a.docs.map { if (it.id == d.id) d.copy(title = d.title.trim().ifBlank { it.title }, updatedAt = Store.now()) else it }) }
fun Store.toggleDocFav(id: String) = update { a -> a.copy(docs = a.docs.map { if (it.id == id) it.copy(favorite = !it.favorite) else it }) }
fun Store.setDocOcr(id: String, text: String, state: String) = update { a -> a.copy(docs = a.docs.map { if (it.id == id) it.copy(ocr = text, ocrState = state) else it }) }

/** Borra la copia de AllThis (el original de Archivos o Fotos sigue donde estaba). */
fun Store.deleteDoc(id: String) {
    data.value.docs.firstOrNull { it.id == id }?.let { d -> if (data.value.docs.none { it.id != id && it.path == d.path }) runCatching { Device.delete(d.path) } }
    update { a -> a.copy(docs = a.docs.filterNot { it.id == id }) }
}
