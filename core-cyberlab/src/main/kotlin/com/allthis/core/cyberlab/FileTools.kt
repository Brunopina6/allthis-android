package com.allthis.core.cyberlab

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.InputStream
import java.security.MessageDigest

enum class HashAlgo(val label: String, val jca: String, val secure: Boolean, val hexLength: Int) {
    SHA256("SHA-256", "SHA-256", true, 64),
    SHA512("SHA-512", "SHA-512", true, 128),
    SHA1("SHA-1", "SHA-1", false, 40),
    MD5("MD5", "MD5", false, 32),
}

enum class HashMatch { MATCH, MISMATCH, INVALID }

object FileHasher {
    /**
     * Calcula varios hashes a la vez leyendo el archivo una sola vez en bloques de 64 KB (sin cargarlo en memoria).
     * Cancelable entre bloques. [onProgress] recibe los bytes leídos.
     */
    suspend fun hash(input: InputStream, algos: Set<HashAlgo>, onProgress: (Long) -> Unit = {}): Map<HashAlgo, String> {
        require(algos.isNotEmpty())
        val digests = algos.associateWith { MessageDigest.getInstance(it.jca) }
        val buf = ByteArray(64 * 1024)
        var total = 0L
        var lastReport = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buf)
            if (n < 0) break
            digests.values.forEach { it.update(buf, 0, n) }
            total += n
            if (total - lastReport >= 1_048_576) { onProgress(total); lastReport = total }
        }
        onProgress(total)
        return digests.mapValues { (_, d) -> hex(d.digest()) }
    }

    fun hex(b: ByteArray): String = buildString(b.size * 2) { b.forEach { append("%02x".format(it.toInt() and 255)) } }

    /** Limpia un hash pegado: sin espacios, «:», «-» ni prefijos como «sha256:»; en minúsculas. */
    fun normalize(expected: String): String {
        var t = expected.trim()
        val prefix = Regex("^(?i)(sha-?256|sha-?512|sha-?1|md5)\\s*[:=]\\s*").find(t)
        if (prefix != null) t = t.substring(prefix.range.last + 1)
        return t.filter { !it.isWhitespace() && it != ':' && it != '-' }.lowercase()
    }

    /** Compara el hash calculado con el que pega el usuario (en tiempo constante). */
    fun compare(actualHex: String, expected: String, algo: HashAlgo): HashMatch {
        val e = normalize(expected)
        if (e.length != algo.hexLength || !e.all { it in '0'..'9' || it in 'a'..'f' }) return HashMatch.INVALID
        return if (MessageDigest.isEqual(e.toByteArray(), actualHex.lowercase().toByteArray())) HashMatch.MATCH else HashMatch.MISMATCH
    }

    /** Qué algoritmo parece un hash pegado por su longitud. */
    fun guessAlgo(expected: String): HashAlgo? = normalize(expected).length.let { len -> HashAlgo.entries.firstOrNull { it.hexLength == len } }
}

data class FileKind(val label: String, val mime: String, val extensions: Set<String>, val risky: Boolean = false)

/** Tipo real de un archivo por sus primeros bytes («números mágicos»), sin fiarse del nombre ni del MIME declarado. */
object MagicBytes {
    const val HEADER_SIZE = 64

    private fun k(label: String, mime: String, vararg ext: String, risky: Boolean = false) = FileKind(label, mime, ext.toSet(), risky)

    val PDF = k("Documento PDF", "application/pdf", "pdf")
    val PNG = k("Imagen PNG", "image/png", "png")
    val JPEG = k("Imagen JPEG", "image/jpeg", "jpg", "jpeg", "jfif")
    val GIF = k("Imagen GIF", "image/gif", "gif")
    val WEBP = k("Imagen WebP", "image/webp", "webp")
    val BMP = k("Imagen BMP", "image/bmp", "bmp")
    val HEIC = k("Imagen HEIF/HEIC", "image/heic", "heic", "heif", "avif")
    val MP4 = k("Vídeo o audio MP4/MOV", "video/mp4", "mp4", "m4a", "m4v", "mov", "3gp")
    val MKV = k("Vídeo Matroska/WebM", "video/x-matroska", "mkv", "webm")
    val MP3 = k("Audio MP3", "audio/mpeg", "mp3")
    val OGG = k("Audio Ogg/Opus", "audio/ogg", "ogg", "opus", "oga")
    val FLAC = k("Audio FLAC", "audio/flac", "flac")
    val WAV = k("Audio WAV", "audio/wav", "wav")
    val ZIP = k("Archivo ZIP (también APK, DOCX, XLSX, JAR, EPUB…)", "application/zip", "zip", "apk", "apks", "xapk", "docx", "xlsx", "pptx", "odt", "ods", "jar", "epub", "aab", "kmz")
    val GZIP = k("Comprimido GZIP", "application/gzip", "gz", "tgz")
    val SEVENZ = k("Comprimido 7-Zip", "application/x-7z-compressed", "7z")
    val RAR = k("Comprimido RAR", "application/vnd.rar", "rar")
    val XZ = k("Comprimido XZ", "application/x-xz", "xz")
    val ELF = k("Ejecutable Linux/Android (ELF)", "application/x-elf", "so", "elf", "bin", "", risky = true)
    val PE = k("Ejecutable de Windows (EXE/DLL)", "application/vnd.microsoft.portable-executable", "exe", "dll", "scr", "sys", "msi", "com", risky = true)
    val DEX = k("Código Android (DEX)", "application/x-dex", "dex", risky = true)
    val CLASS = k("Clase Java", "application/java-vm", "class", risky = true)
    val SQLITE = k("Base de datos SQLite", "application/vnd.sqlite3", "db", "sqlite", "sqlite3")
    val OLE = k("Documento Office antiguo (DOC/XLS/PPT/MSI)", "application/x-ole-storage", "doc", "xls", "ppt", "msi", "msg")
    val RTF = k("Texto enriquecido RTF", "application/rtf", "rtf")
    val SCRIPT = k("Script (#!)", "text/x-shellscript", "sh", "py", "pl", "", risky = true)
    val HTML = k("Página HTML", "text/html", "html", "htm", "xhtml")
    val XML = k("XML/SVG", "application/xml", "xml", "svg", "plist", "gpx", "kml")
    val TEXT = k("Texto", "text/plain", "txt", "csv", "md", "json", "log", "m3u", "m3u8", "ics", "vcf", "ini", "conf", "srt")
    val EMPTY = k("Archivo vacío", "application/octet-stream")
    val UNKNOWN = k("Desconocido (binario)", "application/octet-stream")

    private fun starts(b: ByteArray, vararg sig: Int, at: Int = 0) = b.size >= at + sig.size && sig.indices.all { (b[at + it].toInt() and 255) == sig[it] }
    private fun ascii(b: ByteArray, s: String, at: Int = 0) = starts(b, *s.map { it.code }.toIntArray(), at = at)

    fun detect(header: ByteArray): FileKind {
        val b = header
        return when {
            b.isEmpty() -> EMPTY
            ascii(b, "%PDF-") -> PDF
            starts(b, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> PNG
            starts(b, 0xFF, 0xD8, 0xFF) -> JPEG
            ascii(b, "GIF87a") || ascii(b, "GIF89a") -> GIF
            ascii(b, "RIFF") && ascii(b, "WEBP", 8) -> WEBP
            ascii(b, "RIFF") && ascii(b, "WAVE", 8) -> WAV
            ascii(b, "BM") && b.size >= 14 -> BMP
            ascii(b, "ftyp", 4) && (ascii(b, "heic", 8) || ascii(b, "heix", 8) || ascii(b, "mif1", 8) || ascii(b, "avif", 8) || ascii(b, "msf1", 8)) -> HEIC
            ascii(b, "ftyp", 4) -> MP4
            starts(b, 0x1A, 0x45, 0xDF, 0xA3) -> MKV
            ascii(b, "ID3") || (b.size >= 2 && (b[0].toInt() and 255) == 0xFF && (b[1].toInt() and 0xE0) == 0xE0) -> MP3
            ascii(b, "OggS") -> OGG
            ascii(b, "fLaC") -> FLAC
            starts(b, 0x50, 0x4B, 0x03, 0x04) || starts(b, 0x50, 0x4B, 0x05, 0x06) -> ZIP
            starts(b, 0x1F, 0x8B) -> GZIP
            starts(b, 0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C) -> SEVENZ
            ascii(b, "Rar!") -> RAR
            starts(b, 0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00) -> XZ
            starts(b, 0x7F, 0x45, 0x4C, 0x46) -> ELF
            ascii(b, "MZ") -> PE
            ascii(b, "dex\n") -> DEX
            starts(b, 0xCA, 0xFE, 0xBA, 0xBE) -> CLASS
            ascii(b, "SQLite format 3") -> SQLITE
            starts(b, 0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1) -> OLE
            ascii(b, "{\\rtf") -> RTF
            ascii(b, "#!") -> SCRIPT
            else -> textKind(b)
        }
    }

    private fun textKind(b: ByteArray): FileKind {
        var i = 0
        if (starts(b, 0xEF, 0xBB, 0xBF)) i = 3
        val s = runCatching { String(b, i, b.size - i, Charsets.UTF_8) }.getOrDefault("")
        val printable = b.drop(i).count { val c = it.toInt() and 255; c == 9 || c == 10 || c == 13 || c >= 32 }
        if (b.size - i == 0 || printable < (b.size - i) * 0.95 || b.any { it.toInt() == 0 }) return UNKNOWN
        val t = s.trimStart().lowercase()
        return when {
            t.startsWith("<!doctype html") || t.startsWith("<html") -> HTML
            t.startsWith("<?xml") || t.startsWith("<svg") -> XML
            else -> TEXT
        }
    }

    /** Aviso si la extensión del nombre no corresponde al contenido real (p. ej. «factura.pdf» que es un .exe). */
    fun extensionMismatch(fileName: String, kind: FileKind): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext.isEmpty() || kind == UNKNOWN || kind == EMPTY) return false
        if (kind == TEXT && ext in setOf("txt", "csv", "md", "json", "log", "xml", "html", "htm", "svg", "m3u", "m3u8", "ics", "vcf", "ini", "conf", "srt", "kt", "java", "js", "py", "sh", "yaml", "yml", "properties", "gpx", "kml", "css")) return false
        return ext !in kind.extensions
    }
}
