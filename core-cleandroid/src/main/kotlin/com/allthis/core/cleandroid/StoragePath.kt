package com.allthis.core.cleandroid

/**
 * Ruta de un archivo del almacenamiento compartido, ya validada y relativa a su volumen
 * («DCIM/Camera/IMG_1.jpg» en el volumen «primary»).
 *
 * Solo se construye a través de [StoragePaths]: una ruta con `..`, segmentos vacíos, caracteres de control,
 * barras invertidas, caracteres invisibles o fuera de un volumen conocido se rechaza y nunca llega a clasificarse
 * como algo sobre lo que actuar.
 */
class StoragePath internal constructor(val volume: String, val segments: List<String>) {
    val relative: String get() = segments.joinToString("/")
    val name: String get() = segments.last()
    val extension: String get() = name.substringAfterLast('.', "").lowercase()
    /** Segmentos en minúsculas (Android trata el almacenamiento compartido sin distinguir mayúsculas). */
    val lower: List<String> = segments.map { it.lowercase() }
    val lowerDirs: List<String> get() = lower.dropLast(1)

    override fun equals(other: Any?) = other is StoragePath && other.volume == volume && other.lower == lower
    override fun hashCode() = 31 * volume.hashCode() + lower.hashCode()
    override fun toString() = "$volume:$relative"
}

sealed interface PathCheck {
    data class Ok(val path: StoragePath) : PathCheck
    data class Rejected(val reason: String) : PathCheck
}

object StoragePaths {
    const val PRIMARY = "primary"
    private const val MAX_DEPTH = 48

    private val primaryAliases = listOf("/sdcard/", "/storage/self/primary/", "/mnt/sdcard/")
    private val emulated = Regex("^/storage/emulated/(\\d+)/(.+)$")
    private val sdCard = Regex("^/storage/([0-9A-Fa-f]{4}-[0-9A-Fa-f]{4})/(.+)$")

    /** Caracteres invisibles o de dirección de texto que pueden disfrazar una ruta («gpj.exe» que se ve como «exe.jpg»). */
    private fun isInvisible(c: Char) = c in '​'..'‏' || c in '‪'..'‮' || c in '⁦'..'⁩' || c == '﻿' || c == '­'

    /** Ruta absoluta (columna DATA de MediaStore o `File.absolutePath`). */
    fun fromAbsolute(path: String?): PathCheck {
        if (path.isNullOrEmpty()) return PathCheck.Rejected("Ruta vacía")
        if (!path.startsWith("/")) return PathCheck.Rejected("Ruta relativa ambigua")
        primaryAliases.firstOrNull { path.startsWith(it) }?.let { return split(PRIMARY, path.removePrefix(it)) }
        emulated.matchEntire(path)?.let { m ->
            val user = m.groupValues[1]
            return split(if (user == "0") PRIMARY else "user$user", m.groupValues[2])
        }
        sdCard.matchEntire(path)?.let { m -> return split(m.groupValues[1].uppercase(), m.groupValues[2]) }
        return PathCheck.Rejected("Fuera del almacenamiento compartido")
    }

    /** Ruta de MediaStore: RELATIVE_PATH («DCIM/Camera/») y DISPLAY_NAME. */
    fun fromRelative(volume: String?, relativeDir: String?, name: String?): PathCheck {
        if (name.isNullOrEmpty()) return PathCheck.Rejected("Archivo sin nombre")
        if (name.contains('/')) return PathCheck.Rejected("Nombre con barras")
        val dir = relativeDir.orEmpty()
        if (dir.startsWith("/")) return PathCheck.Rejected("Ruta relativa ambigua")
        val vol = when (val v = volume?.trim().orEmpty()) { "", "external", "external_primary" -> PRIMARY; else -> v }
        val joined = if (dir.isEmpty()) name else (if (dir.endsWith("/")) dir else "$dir/") + name
        return split(vol, joined)
    }

    /** «primary:DCIM/x.jpg» o «DCIM/x.jpg» (pruebas y candidatos internos). */
    fun parse(location: String): PathCheck =
        if (location.startsWith("/")) fromAbsolute(location)
        else {
            val vol = location.substringBefore(':', "").takeIf { ':' in location && it.isNotEmpty() && '/' !in it }
            if (vol != null) split(vol, location.substringAfter(':')) else split(PRIMARY, location)
        }

    private fun split(volume: String, rest: String): PathCheck {
        if (rest.isEmpty()) return PathCheck.Rejected("Ruta sin archivo")
        if (rest.any { it.code < 0x20 || it.code == 0x7F }) return PathCheck.Rejected("Caracteres de control en la ruta")
        if ('\\' in rest) return PathCheck.Rejected("Barra invertida en la ruta")
        if (rest.any(::isInvisible)) return PathCheck.Rejected("Caracteres invisibles en la ruta")
        val lower = rest.lowercase()
        if ("%2e" in lower || "%2f" in lower || "%5c" in lower || "%00" in lower) return PathCheck.Rejected("Ruta codificada ambigua")
        val parts = rest.split('/')
        // Una barra final («DCIM/») no es un archivo; un segmento vacío en medio («DCIM//x») es ambiguo.
        if (parts.any { it.isEmpty() }) return PathCheck.Rejected("Segmento vacío en la ruta")
        if (parts.any { it == "." || it == ".." }) return PathCheck.Rejected("La ruta contiene «..» o «.»")
        if (parts.any { it != it.trim() || it.endsWith(".") }) return PathCheck.Rejected("Segmento con espacios o punto final")
        if (parts.size > MAX_DEPTH) return PathCheck.Rejected("Ruta demasiado profunda")
        return PathCheck.Ok(StoragePath(volume, parts))
    }
}
