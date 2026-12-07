package com.allthis.core.iptv

/**
 * Una entrada de una lista M3U/M3U8. [url] puede llevar credenciales: [toString] nunca las muestra
 * (ni los atributos, que pueden contener otras URL con secretos).
 */
data class IptvEntry(
    val name: String,
    val url: String,
    val group: String? = null,
    val tvgId: String? = null,
    val tvgName: String? = null,
    val logo: String? = null,
    /** Duración del #EXTINF en segundos (-1 = emisión en directo o desconocida). */
    val duration: Double = -1.0,
    val attributes: Map<String, String> = emptyMap(),
    /** Nombres y logotipos de las entradas duplicadas que se fusionaron con esta (no se pierden). */
    val altNames: List<String> = emptyList(),
    val altLogos: List<String> = emptyList(),
    /** Línea del archivo donde empieza (1 = primera). 0 si no viene de un archivo. */
    val line: Int = 0,
) {
    val maskedUrl: String get() = UrlSecrets.mask(url)
    val hasSecrets: Boolean get() = UrlSecrets.hasSecrets(url)
    val scheme: String get() = url.substringBefore("://", "").lowercase()

    override fun toString(): String = "IptvEntry(name=$name, url=$maskedUrl, group=$group, line=$line)"
}

/** Línea que no se pudo interpretar. [preview] ya va enmascarado. */
data class InvalidLine(val line: Int, val reason: String, val preview: String)

enum class LimitHit(val label: String) {
    SIZE("El archivo supera el tamaño máximo; se ha leído solo el principio"),
    ENTRIES("La lista supera el máximo de entradas; se han leído las primeras"),
}

data class M3uLimits(
    val maxBytes: Long = 20L * 1024 * 1024,
    val maxEntries: Int = 100_000,
    val maxLineLength: Int = 32 * 1024,
    /** Líneas inválidas que se guardan con detalle (el resto solo se cuentan). */
    val maxInvalidDetails: Int = 200,
)

data class ParseResult(
    val entries: List<IptvEntry>,
    val hasHeader: Boolean,
    val epgUrls: List<String>,
    val invalid: List<InvalidLine>,
    val invalidCount: Int,
    /** El archivo termina a medias (un #EXTINF sin su URL, o se cortó por tamaño). */
    val truncated: Boolean,
    val limit: LimitHit?,
)

/** De dónde llegó la lista (solo informativo). */
enum class ImportSource(val label: String) { PASTE("Texto pegado"), SHARE("Compartido desde otra app"), FILE("Archivo"), OCR("Foto o captura (OCR)") }

/** Resultado del análisis antes de guardar: el usuario lo revisa y lo corrige. */
data class ImportPreview(
    val entries: List<IptvEntry>,
    val epgUrls: List<String>,
    val invalid: List<InvalidLine>,
    val invalidCount: Int,
    val duplicatesMerged: Int,
    val truncated: Boolean,
    val limit: LimitHit?,
    /** true si el texto era una lista M3U; false si se sacaron las URL de un texto libre. */
    val wasM3u: Boolean,
    /** Se corrigieron errores típicos del OCR (espacios en «http : //», «hxxp»…). */
    val corrected: Boolean,
    val withSecrets: Int,
    /** Entradas con un esquema que no se puede comprobar (rtmp, udp…). Se guardan igual. */
    val notCheckable: Int,
) {
    val isEmpty get() = entries.isEmpty()
}
