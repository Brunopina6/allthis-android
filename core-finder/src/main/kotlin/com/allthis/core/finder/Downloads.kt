package com.allthis.core.finder

/** Datos de un APK leídos con PackageManager (en el módulo de UI) y comparados aquí, sin Android. */
data class ApkFacts(
    val packageName: String,
    val versionName: String?,
    val versionCode: Long?,
    /** SHA-256 de cada certificado de firma, en hexadecimal. */
    val certSha256: List<String>,
)

enum class SignerMatch(val label: String) {
    SAME("Misma firma que la app instalada"),
    DIFFERENT("¡Firma distinta de la app instalada! Android no dejará actualizar y puede ser un APK modificado"),
    NOT_INSTALLED("La app no está instalada (o no es visible para AllThis)"),
    UNKNOWN("No se ha podido leer la firma"),
}

data class ApkReport(val archive: ApkFacts, val installed: ApkFacts?, val signer: SignerMatch, val versionVsInstalled: Int?) {
    val versionText: String get() = when {
        installed == null -> "No instalada"
        versionVsInstalled == null -> "Instalada: ${installed.versionName ?: "?"}"
        versionVsInstalled > 0 -> "Más nueva que la instalada (${installed.versionName ?: installed.versionCode})"
        versionVsInstalled < 0 -> "Más antigua que la instalada (${installed.versionName ?: installed.versionCode})"
        else -> "La misma versión que la instalada"
    }
}

object ApkCompare {
    fun report(archive: ApkFacts, installed: ApkFacts?): ApkReport {
        val signer = when {
            archive.certSha256.isEmpty() -> SignerMatch.UNKNOWN
            installed == null -> SignerMatch.NOT_INSTALLED
            installed.certSha256.isEmpty() -> SignerMatch.UNKNOWN
            installed.certSha256.map { it.lowercase() }.toSet() == archive.certSha256.map { it.lowercase() }.toSet() -> SignerMatch.SAME
            // Rotación de claves (APK v3): basta con que compartan algún certificado.
            installed.certSha256.any { i -> archive.certSha256.any { it.equals(i, true) } } -> SignerMatch.SAME
            else -> SignerMatch.DIFFERENT
        }
        val cmp = if (installed?.versionCode != null && archive.versionCode != null) archive.versionCode.compareTo(installed.versionCode) else null
        return ApkReport(archive, installed, signer, cmp)
    }

    /** «AB:CD:…» corto para enseñar (los 8 primeros bytes). */
    fun shortFingerprint(hex: String): String = hex.chunked(2).take(8).joinToString(":").uppercase() + "…"
}

/** Resultado de verificar una descarga terminada. Nada se abre, descomprime ni instala automáticamente. */
data class Verification(
    val magic: Magic,
    val typeMatch: TypeMatch,
    val sha256: String?,
    val hashMatch: HashMatch,
    val publishedSha256: String?,
    val sizeBytes: Long,
    val expectedSize: Long?,
    val apk: ApkReport? = null,
    val doubleExtension: Boolean = false,
) {
    val sizeMatches: Boolean? get() = expectedSize?.let { it == sizeBytes }

    /** Hay algo que el usuario debe mirar antes de abrir el archivo. */
    val warnings: List<String> get() = buildList {
        if (typeMatch == TypeMatch.MISMATCH) add("El contenido real es ${magic.label}, no lo que dice la extensión")
        if (hashMatch == HashMatch.MISMATCH) add("El SHA-256 no coincide con el publicado: el archivo puede estar dañado o alterado")
        if (sizeMatches == false) add("El tamaño no coincide con el anunciado")
        if (apk?.signer == SignerMatch.DIFFERENT) add("La firma del APK es distinta de la app instalada")
        if (doubleExtension) add("El nombre tiene una doble extensión engañosa")
    }
    val ok: Boolean get() = warnings.isEmpty()
}

enum class DownloadStatus(val label: String) {
    QUEUED("En cola"), RUNNING("Descargando"), PAUSED("En pausa (la gestiona Android)"), DONE("Descargado"),
    VERIFIED("Verificado"), FAILED("Error"), CANCELLED("Cancelado"),
}

/** Una descarga pedida por el usuario (el DownloadManager del sistema la gestiona; aquí solo se recuerda). */
data class DownloadRecord(
    val systemId: Long,
    val fileName: String,
    val url: String,
    val kind: FileKind,
    val expectedSize: Long?,
    val project: String?,
    val tag: String?,
    val checksumUrls: List<String>,
    val startedAt: Long,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val error: String? = null,
    /** Carpeta elegida con el selector del sistema (SAF), si el usuario no quiere Descargas. */
    val targetTree: String? = null,
    val copiedTo: String? = null,
    val verification: Verification? = null,
)

object DownloadPlanner {
    sealed interface Plan {
        data class Go(val fileName: String, val warnDoubleExtension: Boolean, val sizeUnknown: Boolean) : Plan
        data class Refuse(val reason: String) : Plan
    }

    /** Comprobaciones antes de pedir nada al sistema: enlace válido, nombre seguro y espacio libre suficiente. */
    fun plan(url: String, suggestedName: String?, sizeBytes: Long?, freeBytes: Long): Plan {
        val ok = LinkParser.validate(url)
        if (ok is LinkParser.Result.Rejected) return Plan.Refuse(ok.reason)
        if (!url.startsWith("https://", ignoreCase = true) && !url.startsWith("http://", ignoreCase = true)) return Plan.Refuse("Solo http o https")
        val name = SafeFileName.sanitize(suggestedName ?: SafeFileName.fromUrl(url))
        return when (SpaceCheck.enough(freeBytes, sizeBytes)) {
            false -> Plan.Refuse("No hay espacio libre suficiente (hace falta el tamaño del archivo y un margen)")
            null -> Plan.Go(name, SafeFileName.misleadingDoubleExtension(name), sizeUnknown = true)
            true -> Plan.Go(name, SafeFileName.misleadingDoubleExtension(name), sizeUnknown = false)
        }
    }

    /** Verificación con lo leído del archivo descargado (cabecera, hash calculado y sumas publicadas). */
    fun verify(
        fileName: String,
        header: ByteArray,
        sha256: String?,
        sizeBytes: Long,
        expectedSize: Long?,
        sums: List<Pair<String, String>>,
        apk: ApkReport? = null,
    ): Verification {
        val magic = MagicBytes.detect(header)
        val published = sums.firstNotNullOfOrNull { (sumsName, text) -> Sha256.publishedFor(fileName, Sha256.parseSums(text), sumsName) }
        return Verification(
            magic = magic, typeMatch = MagicBytes.check(FileKinds.byName(fileName), magic),
            sha256 = sha256, hashMatch = if (sha256 == null) HashMatch.NOT_PUBLISHED else Sha256.verify(sha256, published),
            publishedSha256 = published, sizeBytes = sizeBytes, expectedSize = expectedSize, apk = apk,
            doubleExtension = SafeFileName.misleadingDoubleExtension(fileName),
        )
    }
}
