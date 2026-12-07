package com.allthis.core.finder

/** Fuentes del buscador federado. Solo APIs oficiales; las que no tienen API pública sin credenciales no se implementan. */
enum class SourceId(val label: String, val implemented: Boolean) {
    GITHUB("GitHub", true),
    MANUAL("Enlaces manuales", true),
    REDDIT("Reddit", false),
    TELEGRAM("Telegram", false),
    WEB("Buscador web", false),
}

/** Estado visible de cada conector. */
enum class ConnectorState(val label: String) {
    CONNECTED("Conectado"),
    LIMITED("Límite alcanzado"),
    ERROR("Error"),
    UNAVAILABLE("No disponible — requiere cuenta de desarrollador/API oficial"),
    LOCAL("Local"),
}

/** Dónde se encontró un archivo. Un mismo archivo puede venir de varias fuentes: no se pierde ninguna al agrupar. */
data class Origin(
    val source: SourceId,
    val project: String?,
    /** Página original (publicación de GitHub, enlace pegado…). */
    val pageUrl: String?,
    val downloadUrl: String,
)

/** Archivo de sumas publicado junto a otros (p. ej. SHA256SUMS en la misma publicación). */
data class ChecksumAsset(val name: String, val url: String)

/**
 * Un archivo publicado. Tres fechas distintas que nunca se confunden:
 * - [publishedAt]: cuándo se PUBLICÓ la versión (GitHub `published_at`);
 * - [uploadedAt]: cuándo se SUBIÓ este archivo (GitHub `assets[].created_at`);
 * - [indexedAt]: cuándo lo obtuvo AllThis (no es una fecha del archivo y nunca se muestra como publicación).
 * Cualquiera puede ser null si la fuente no la da: se muestra «fecha desconocida», no se inventa.
 */
data class FoundFile(
    val name: String,
    val kind: FileKind,
    val sizeBytes: Long?,
    val version: Version,
    val tag: String?,
    val releaseName: String?,
    val prerelease: Boolean,
    val publishedAt: Long?,
    val uploadedAt: Long?,
    val indexedAt: Long,
    val project: String?,
    val author: String?,
    val pageUrl: String?,
    val downloadUrl: String,
    val downloads: Long?,
    val contentType: String?,
    val source: SourceId,
    val origins: List<Origin> = listOf(Origin(source, project, pageUrl, downloadUrl)),
    val checksums: List<ChecksumAsset> = emptyList(),
    val license: String? = null,
) {
    val id: String get() = "${source.name}:$downloadUrl"
    val sources: Set<SourceId> get() = origins.map { it.source }.toSet()
    val arch: String? get() = Arch.of(name)
}

enum class LinkOrigin(val label: String) { PASTED("Pegado"), SHARED("Compartido desde otra app") }

/** Enlace añadido a mano. Se guarda con su origen; el tamaño y el tipo solo si el usuario pidió comprobarlos (HEAD). */
data class ManualLink(
    val url: String,
    val title: String?,
    val origin: LinkOrigin,
    val addedAt: Long,
    val sizeBytes: Long? = null,
    val contentType: String? = null,
    val serverName: String? = null,
    val checkedAt: Long? = null,
    val checkError: String? = null,
) {
    val fileName: String get() = serverName ?: SafeFileName.fromUrl(url, "enlace")

    fun toFound(): FoundFile = FoundFile(
        name = fileName, kind = FileKinds.byName(fileName), sizeBytes = sizeBytes,
        version = VersionDetector.fromFileName(fileName), tag = null, releaseName = title, prerelease = false,
        // Un enlace suelto no tiene fecha de publicación conocida: la de «añadido» es de AllThis, no del archivo.
        publishedAt = null, uploadedAt = null, indexedAt = addedAt,
        project = LinkParser.host(url), author = null, pageUrl = url, downloadUrl = url, downloads = null,
        contentType = contentType, source = SourceId.MANUAL,
    )
}

/** Respuesta de un HEAD opcional: tamaño, tipo y nombre que anuncia el servidor (no se fía de ellos para verificar). */
data class HeadInfo(val code: Int, val sizeBytes: Long?, val contentType: String?, val fileName: String?) {
    companion object {
        fun from(code: Int, headers: Map<String, String>): HeadInfo {
            val h = headers.mapKeys { it.key.lowercase() }
            return HeadInfo(
                code,
                h["content-length"]?.trim()?.toLongOrNull()?.takeIf { it >= 0 },
                h["content-type"]?.substringBefore(';')?.trim()?.takeIf { it.isNotEmpty() },
                SafeFileName.fromContentDisposition(h["content-disposition"]),
            )
        }
    }
}

/** Enlaces: solo http/https, sin credenciales ni claves de acceso (no se indexan secretos). */
object LinkParser {
    private val URL = Regex("(?i)\\bhttps?://[^\\s<>\"'`]+")
    private val SENSITIVE_KEYS = setOf(
        "token", "access_token", "auth", "authorization", "key", "api_key", "apikey", "password", "passwd", "pwd", "secret",
        "client_secret", "sig", "signature", "x-amz-signature", "x-amz-credential", "x-goog-signature", "session", "sessionid",
    )

    sealed interface Result {
        data class Ok(val url: String) : Result
        data class Rejected(val reason: String) : Result
    }

    /** Primer enlace http/https de un texto compartido o pegado (quita la puntuación final). */
    fun extract(text: String?): String? = text?.let { URL.find(it)?.value?.trimEnd('.', ',', ';', ')', ']', '!', '?', '»', '”') }

    fun validate(raw: String?): Result {
        val url = extract(raw) ?: return Result.Rejected("No hay ningún enlace http o https")
        val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return Result.Rejected("El enlace no es válido")
        if (uri.scheme?.lowercase() !in setOf("http", "https")) return Result.Rejected("Solo se aceptan enlaces http o https")
        if (uri.host.isNullOrBlank()) return Result.Rejected("El enlace no tiene servidor")
        if (!uri.rawUserInfo.isNullOrEmpty()) return Result.Rejected("El enlace lleva usuario o contraseña: no se guarda")
        val keys = uri.rawQuery.orEmpty().split('&').mapNotNull { it.substringBefore('=').lowercase().takeIf(String::isNotEmpty) }
        if (keys.any { it in SENSITIVE_KEYS }) return Result.Rejected("El enlace lleva una clave de acceso: no se guarda")
        return Result.Ok(url)
    }

    fun host(url: String): String? = runCatching { java.net.URI(url).host }.getOrNull()?.removePrefix("www.")
}

/** Reconoce un repositorio de GitHub en un texto: «owner/repo» o una URL de github.com. */
object GitHubRepoRef {
    private val NAME = "[A-Za-z0-9](?:[A-Za-z0-9-]{0,38})"
    private val REPO = "[A-Za-z0-9._-]{1,100}"
    private val PLAIN = Regex("^($NAME)/($REPO)$")
    private val URL = Regex("(?i)^https?://(?:www\\.)?github\\.com/($NAME)/($REPO)(?:[/?#].*)?$")

    fun parse(text: String): String? {
        val t = text.trim()
        val m = URL.find(t) ?: PLAIN.find(t) ?: return null
        val repo = m.groupValues[2].removeSuffix(".git")
        if (repo == "." || repo == ".." || repo.isEmpty()) return null
        return "${m.groupValues[1]}/$repo"
    }
}
