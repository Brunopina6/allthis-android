package com.allthis.core.finder

/** Tipos de archivo que File Finder sabe filtrar y verificar. */
enum class FileKind(val label: String, val extensions: List<String>, val mime: String) {
    APK("APK", listOf("apk", "apks", "xapk", "apkm"), "application/vnd.android.package-archive"),
    AAB("AAB", listOf("aab"), "application/octet-stream"),
    ZIP("ZIP", listOf("zip", "jar"), "application/zip"),
    RAR("RAR", listOf("rar"), "application/vnd.rar"),
    SEVEN_Z("7Z", listOf("7z"), "application/x-7z-compressed"),
    TAR("TAR", listOf("tar", "tar.gz", "tgz", "tar.xz", "txz", "tar.bz2", "tbz2", "tar.zst"), "application/x-tar"),
    GZ("GZ", listOf("gz"), "application/gzip"),
    XZ("XZ", listOf("xz"), "application/x-xz"),
    PDF("PDF", listOf("pdf"), "application/pdf"),
    ISO("ISO", listOf("iso"), "application/x-iso9660-image"),
    IMG("IMG", listOf("img", "bin"), "application/octet-stream"),
    M3U("M3U", listOf("m3u", "m3u8"), "audio/x-mpegurl"),
    EXE("EXE/MSI", listOf("exe", "msi"), "application/vnd.microsoft.portable-executable"),
    DEB("DEB", listOf("deb"), "application/vnd.debian.binary-package"),
    APPIMAGE("AppImage", listOf("appimage"), "application/octet-stream"),
    DMG("DMG", listOf("dmg"), "application/x-apple-diskimage"),
    CHECKSUM("Suma", listOf("sha256", "sha256sum", "sha256sums", "sha512", "md5", "asc", "sig"), "text/plain"),
    OTHER("Otro", emptyList(), "application/octet-stream");

    companion object {
        /** Tipos que se ofrecen como filtro (los de suma de comprobación no se filtran: acompañan a los demás). */
        val filterable: List<FileKind> = entries.filter { it != CHECKSUM && it != OTHER }
    }
}

object FileKinds {
    private val compound = listOf("tar.gz", "tar.xz", "tar.bz2", "tar.zst")

    /** Extensión en minúsculas («tar.gz» cuenta como una). */
    fun extension(name: String): String {
        val n = name.substringAfterLast('/').substringAfterLast('\\').lowercase()
        compound.firstOrNull { n.endsWith(".$it") }?.let { return it }
        val dot = n.lastIndexOf('.')
        return if (dot <= 0 || dot == n.length - 1) "" else n.substring(dot + 1)
    }

    fun stripExtension(name: String): String {
        val ext = extension(name)
        return if (ext.isEmpty()) name else name.dropLast(ext.length + 1)
    }

    fun byName(name: String): FileKind {
        val lower = name.lowercase()
        if (lower.endsWith("sha256sums") || lower.endsWith("sha256sums.txt") || lower == "checksums.txt" || lower.endsWith(".sha256.txt")) return FileKind.CHECKSUM
        val ext = extension(name)
        if (ext.isEmpty()) return FileKind.OTHER
        return FileKind.entries.firstOrNull { ext in it.extensions } ?: FileKind.OTHER
    }
}

/** Lo que dicen los primeros bytes de un archivo (firma mágica). */
enum class Magic(val label: String) {
    ZIP("ZIP (también APK, JAR, AAB)"), RAR("RAR"), SEVEN_Z("7Z"), PDF("PDF"), GZIP("GZIP"), XZ("XZ"), BZIP2("BZIP2"), ZSTD("Zstandard"),
    TAR("TAR"), ISO9660("ISO 9660"), ANDROID_SPARSE("Imagen dispersa de Android"), ANDROID_BOOT("Imagen de arranque de Android"),
    PE("Ejecutable de Windows"), ELF("Ejecutable ELF"), DEB("Paquete DEB"), M3U("Lista M3U"), PNG("PNG"), JPEG("JPEG"),
    HTML("Página web (HTML)"), UNKNOWN("Desconocido"),
}

/** Resultado de comparar la extensión con la firma real. */
enum class TypeMatch(val label: String) { MATCH("El tipo real coincide"), MISMATCH("¡El contenido no es lo que dice la extensión!"), UNKNOWN("No se puede comprobar el tipo") }

object MagicBytes {
    /** Bytes que hay que leer como mínimo (la marca de ISO 9660 está en 0x8001). */
    const val HEADER_BYTES = 0x8006

    private fun ByteArray.startsWith(vararg b: Int, at: Int = 0): Boolean =
        size >= at + b.size && b.indices.all { this[at + it] == b[it].toByte() }

    private fun ByteArray.ascii(at: Int, s: String) = startsWith(*s.map { it.code }.toIntArray(), at = at)

    fun detect(header: ByteArray): Magic = when {
        header.startsWith(0x50, 0x4B, 0x03, 0x04) || header.startsWith(0x50, 0x4B, 0x05, 0x06) -> Magic.ZIP
        header.ascii(0, "Rar!\u001A\u0007") -> Magic.RAR
        header.startsWith(0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C) -> Magic.SEVEN_Z
        header.ascii(0, "%PDF-") -> Magic.PDF
        header.startsWith(0x1F, 0x8B) -> Magic.GZIP
        header.startsWith(0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00) -> Magic.XZ
        header.ascii(0, "BZh") -> Magic.BZIP2
        header.startsWith(0x28, 0xB5, 0x2F, 0xFD) -> Magic.ZSTD
        header.startsWith(0xED, 0x26, 0xFF, 0x3A) -> Magic.ANDROID_SPARSE
        header.ascii(0, "ANDROID!") -> Magic.ANDROID_BOOT
        header.ascii(0, "MZ") -> Magic.PE
        header.startsWith(0x7F, 0x45, 0x4C, 0x46) -> Magic.ELF
        header.ascii(0, "!<arch>\ndebian") -> Magic.DEB
        header.startsWith(0x89, 0x50, 0x4E, 0x47) -> Magic.PNG
        header.startsWith(0xFF, 0xD8, 0xFF) -> Magic.JPEG
        header.ascii(257, "ustar") -> Magic.TAR
        header.ascii(0x8001, "CD001") -> Magic.ISO9660
        text(header).trimStart('﻿', ' ', '\n', '\r', '\t').startsWith("#EXTM3U") -> Magic.M3U
        text(header).trimStart().let { it.startsWith("<!DOCTYPE html", true) || it.startsWith("<html", true) } -> Magic.HTML
        else -> Magic.UNKNOWN
    }

    private fun text(b: ByteArray) = String(b, 0, minOf(b.size, 64), Charsets.UTF_8)

    /** Firmas que valen para cada tipo declarado por la extensión. */
    private fun expected(kind: FileKind): Set<Magic>? = when (kind) {
        FileKind.APK, FileKind.AAB, FileKind.ZIP -> setOf(Magic.ZIP)
        FileKind.RAR -> setOf(Magic.RAR)
        FileKind.SEVEN_Z -> setOf(Magic.SEVEN_Z)
        FileKind.PDF -> setOf(Magic.PDF)
        FileKind.GZ -> setOf(Magic.GZIP)
        FileKind.XZ -> setOf(Magic.XZ)
        FileKind.TAR -> setOf(Magic.TAR, Magic.GZIP, Magic.XZ, Magic.BZIP2, Magic.ZSTD)
        FileKind.ISO -> setOf(Magic.ISO9660)
        FileKind.EXE -> setOf(Magic.PE, Magic.UNKNOWN) // los .msi son contenedores OLE: no se distinguen aquí
        FileKind.DEB -> setOf(Magic.DEB)
        FileKind.APPIMAGE -> setOf(Magic.ELF)
        FileKind.M3U -> setOf(Magic.M3U, Magic.UNKNOWN) // listas simples sin cabecera #EXTM3U
        // .img/.bin y .dmg no tienen una firma única al principio: no se puede afirmar nada.
        FileKind.IMG, FileKind.DMG, FileKind.CHECKSUM, FileKind.OTHER -> null
    }

    /**
     * Compara la extensión con la firma real. Una página HTML donde se esperaba un binario es siempre
     * [TypeMatch.MISMATCH] (típico de un enlace que devuelve una página de error o de anuncios).
     */
    fun check(kind: FileKind, magic: Magic): TypeMatch {
        if (magic == Magic.HTML && kind != FileKind.OTHER && kind != FileKind.CHECKSUM) return TypeMatch.MISMATCH
        val ok = expected(kind) ?: return TypeMatch.UNKNOWN
        if (magic == Magic.UNKNOWN && Magic.UNKNOWN !in ok) return TypeMatch.MISMATCH
        if (magic == Magic.UNKNOWN) return TypeMatch.UNKNOWN
        return if (magic in ok) TypeMatch.MATCH else TypeMatch.MISMATCH
    }
}
