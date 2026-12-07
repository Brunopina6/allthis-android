package com.allthis.core.finder

import java.io.InputStream
import java.net.URLDecoder
import java.security.MessageDigest

/**
 * Nombre de archivo seguro para guardar una descarga: sin rutas («../», «a/b», «C:\»), sin caracteres de control,
 * invisibles o de dirección (bidi), sin caracteres reservados, sin punto inicial (oculto) y con longitud limitada.
 */
object SafeFileName {
    const val MAX_LENGTH = 120
    private val reserved = Regex("[<>:\"|?*\\u0000-\\u001F\\u007F]")
    /** Controles de dirección, ancho cero y similares: pueden disfrazar «gpj.apk» como «apk.jpg». */
    private val invisible = Regex("[\\u00AD\\u061C\\u180E\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u206F\\uFEFF\\uFFF9-\\uFFFB]")
    private val windowsDevices = setOf("con", "prn", "aux", "nul") + (1..9).flatMap { listOf("com$it", "lpt$it") }

    fun sanitize(raw: String?, fallback: String = "descarga"): String {
        var s = raw.orEmpty()
        // Solo el último segmento: nunca se respeta una ruta que venga del servidor o del enlace.
        s = s.replace('\\', '/').substringAfterLast('/')
        s = invisible.replace(s, "")
        s = s.replace(Regex("\\s+"), " ").trim()
        s = reserved.replace(s, "_")
        s = s.trim('.', ' ')
        s = s.replace(Regex("_+"), "_")
        if (s.isEmpty() || s.all { it == '_' || it == '.' }) s = fallback
        if (FileKinds.stripExtension(s).lowercase() in windowsDevices) s = "_$s"
        if (s.length > MAX_LENGTH) {
            val ext = FileKinds.extension(s)
            val keep = if (ext.isNotEmpty() && ext.length < 16) ".$ext" else ""
            s = s.take(MAX_LENGTH - keep.length).trimEnd('.', ' ') + keep
        }
        return s
    }

    /** Nombre a partir de la URL (último segmento descodificado una sola vez, sin consulta ni fragmento). */
    fun fromUrl(url: String, fallback: String = "descarga"): String {
        val rawPath = runCatching { java.net.URI(url).rawPath }.getOrNull()
            ?: url.substringBefore('#').substringBefore('?').substringAfter("://", "").substringAfter('/', "")
        val path = rawPath.trimEnd('/').substringAfterLast('/')
        val decoded = runCatching { URLDecoder.decode(path.replace("+", "%2B"), "UTF-8") }.getOrDefault(path)
        return sanitize(decoded, fallback)
    }

    /** Nombre de la cabecera Content-Disposition (filename* de RFC 5987 o filename), saneado. */
    fun fromContentDisposition(header: String?): String? {
        header ?: return null
        Regex("(?i)filename\\*\\s*=\\s*(?:UTF-8|ISO-8859-1)?'[^']*'([^;]+)").find(header)?.let { m ->
            return runCatching { URLDecoder.decode(m.groupValues[1].trim().replace("+", "%2B"), "UTF-8") }.getOrNull()?.let { sanitize(it) }
        }
        Regex("(?i)filename\\s*=\\s*\"([^\"]*)\"|(?i)filename\\s*=\\s*([^;]+)").find(header)?.let { m ->
            val v = m.groupValues[1].ifEmpty { m.groupValues[2] }.trim()
            return v.takeIf { it.isNotEmpty() }?.let { sanitize(it) }
        }
        return null
    }

    /** Doble extensión engañosa («foto.jpg.apk», «factura.pdf.exe»). Solo se avisa: el nombre no se cambia. */
    fun misleadingDoubleExtension(name: String): Boolean {
        val parts = name.lowercase().split('.')
        if (parts.size < 3) return false
        val last = parts.last()
        val before = parts[parts.size - 2]
        val docs = setOf("jpg", "jpeg", "png", "gif", "pdf", "doc", "docx", "txt", "mp3", "mp4", "zip")
        val exec = setOf("apk", "exe", "msi", "bat", "cmd", "scr", "js", "vbs", "sh", "appimage", "xapk")
        return before in docs && last in exec
    }
}

/** Espacio libre antes de empezar una descarga: tamaño + margen (5 % o 50 MB, lo mayor). */
object SpaceCheck {
    const val MIN_MARGIN = 50L * 1024 * 1024

    fun margin(size: Long): Long = maxOf(MIN_MARGIN, size / 20)

    /** null = no se sabe el tamaño (se permite, avisando); true/false = cabe o no cabe. */
    fun enough(freeBytes: Long, sizeBytes: Long?): Boolean? {
        if (sizeBytes == null || sizeBytes <= 0) return null
        return freeBytes >= sizeBytes + margin(sizeBytes)
    }
}

enum class HashMatch(val label: String) {
    MATCH("SHA-256 verificado: coincide con el publicado"),
    MISMATCH("¡El SHA-256 NO coincide con el publicado!"),
    NOT_PUBLISHED("No hay SHA-256 publicado: calculado, sin verificar"),
}

/** SHA-256 en bloques (no carga el archivo en memoria) y lectura de los archivos de sumas publicados. */
object Sha256 {
    private val HEX64 = Regex("(?i)^[0-9a-f]{64}$")

    fun of(input: InputStream, cancelled: () -> Boolean = { false }): String? {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        while (true) {
            if (cancelled()) return null
            val n = input.read(buf)
            if (n < 0) break
            md.update(buf, 0, n)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun of(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun isHash(s: String) = HEX64.matches(s.trim())

    /**
     * Lee un archivo de sumas (formatos de `sha256sum`, `shasum`, BSD «SHA256 (archivo) = …» o solo el hash)
     * y devuelve archivo → hash en minúsculas. Un archivo con un único hash sin nombre se guarda con la clave «».
     */
    fun parseSums(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
            Regex("(?i)^SHA-?256\\s*\\((.+)\\)\\s*=\\s*([0-9a-f]{64})$").find(line)?.let {
                out[baseName(it.groupValues[1])] = it.groupValues[2].lowercase(); return@forEach
            }
            Regex("(?i)^([0-9a-f]{64})\\s+[* ]?(.+)$").find(line)?.let {
                out[baseName(it.groupValues[2].trim())] = it.groupValues[1].lowercase(); return@forEach
            }
            if (isHash(line)) out.putIfAbsent("", line.lowercase())
        }
        return out
    }

    private fun baseName(s: String) = s.trim().removePrefix("*").replace('\\', '/').substringAfterLast('/')

    /** Hash publicado para [fileName]; un archivo «X.sha256» con un solo hash vale para «X». */
    fun publishedFor(fileName: String, sums: Map<String, String>, sumsFileName: String? = null): String? {
        sums[fileName]?.let { return it }
        sums.entries.firstOrNull { it.key.equals(fileName, ignoreCase = true) }?.let { return it.value }
        val single = sums[""] ?: return null
        sumsFileName ?: return null
        val target = Regex("(?i)\\.(?:sha256|sha256sum|sha256\\.txt)$").replace(sumsFileName, "")
        return single.takeIf { target != sumsFileName && target.equals(fileName, ignoreCase = true) }
    }

    fun verify(computed: String, published: String?): HashMatch = when {
        published == null -> HashMatch.NOT_PUBLISHED
        computed.equals(published.trim(), ignoreCase = true) -> HashMatch.MATCH
        else -> HashMatch.MISMATCH
    }

    /** Archivos de una publicación que pueden traer sumas para [fileName] (el propio «.sha256» o un SHA256SUMS general). */
    fun sumsCandidates(fileName: String, assetNames: List<String>): List<String> {
        val lower = fileName.lowercase()
        val own = assetNames.filter { it.lowercase() == "$lower.sha256" || it.lowercase() == "$lower.sha256sum" || it.lowercase() == "$lower.sha256.txt" }
        val general = assetNames.filter {
            val n = it.lowercase()
            n == "sha256sums" || n == "sha256sums.txt" || n == "checksums.txt" || n == "checksums.sha256" || n.endsWith("_checksums.txt") ||
                n.endsWith("-checksums.txt") || n.endsWith(".sha256sums") || n == "sha256sum.txt"
        }
        return own + general
    }
}
