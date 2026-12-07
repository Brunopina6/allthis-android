package com.allthis.core.cleandroid

/**
 * Clasificación de seguridad de un candidato. Política DenyByDefault: solo lo que una regla conoce y permite puede
 * llegar a ser una acción; lo desconocido y lo protegido nunca lo son.
 */
enum class SafetyClass(val label: String, val description: String) {
    SAFE_REGENERABLE("Seguro regenerable", "Se puede recuperar o hay otra copia; aun así pasa por la confirmación del sistema"),
    NEEDS_REVIEW("Requiere revisión", "Puede ser tuyo: solo si lo eliges tú, uno a uno"),
    PROTECTED("Protegido", "CleanDroid nunca propone tocarlo"),
    UNKNOWN("Desconocido", "No se sabe qué es: no se ofrece ninguna acción"),
}

/** Única acción que existe en esta entrega: mandar a la papelera del sistema (reversible, con confirmación de Android). */
enum class CleanAction { NONE, SYSTEM_TRASH }

/** Lo que se sabe de un candidato además de su ruta (lo aporta quien lo analiza). */
enum class CandidateContext {
    NONE,
    /** Copia de un grupo de duplicados que NO se conserva (hay otra idéntica que sí). */
    DUPLICATE_EXTRA_COPY,
    /** Copia de un grupo de duplicados que se conserva: nunca es acción. */
    DUPLICATE_KEPT,
    /** APK cuya app ya está instalada con la misma versión o una más nueva. */
    APK_ALREADY_INSTALLED,
    /** APK más nueva que la instalada, sin instalar o ilegible: decide el usuario. */
    APK_OTHER,
}

data class Candidate(
    /** Ruta absoluta («/storage/emulated/0/DCIM/x.jpg») o relativa al volumen («DCIM/x.jpg»). */
    val location: String,
    val mime: String? = null,
    val sizeBytes: Long = 0,
    /** true si el archivo es un enlace simbólico (o su ruta real no coincide). Se rechaza siempre. */
    val isSymlink: Boolean = false,
    val context: CandidateContext = CandidateContext.NONE,
)

data class Verdict(
    val safety: SafetyClass,
    val reason: String,
    /** Regla que decidió (para pruebas y diagnóstico; nunca incluye la ruta). */
    val rule: String,
    /** Ruta rechazada por insegura o ambigua. */
    val rejected: Boolean = false,
    val path: StoragePath? = null,
) {
    val action: CleanAction get() = if (!rejected && (safety == SafetyClass.SAFE_REGENERABLE || safety == SafetyClass.NEEDS_REVIEW)) CleanAction.SYSTEM_TRASH else CleanAction.NONE
    val actionable: Boolean get() = action != CleanAction.NONE
    /** Solo lo «seguro regenerable» puede salir marcado de antemano en un lote (y siempre se puede desmarcar). */
    val preselected: Boolean get() = actionable && safety == SafetyClass.SAFE_REGENERABLE
}

/**
 * Motor de políticas de CleanDroid. Orden de evaluación:
 * 1. Ruta válida (sin `..`, enlaces simbólicos ni ambigüedades) → si no, rechazada (desconocido).
 * 2. Exclusiones con prioridad absoluta → PROTEGIDO, diga lo que diga el contexto.
 * 3. Carpetas sincronizadas con la nube → REQUIERE REVISIÓN como máximo.
 * 4. Zonas conocidas de archivos del usuario → REQUIERE REVISIÓN; con contexto (copia duplicada, APK ya instalada) → SEGURO REGENERABLE.
 * 5. Todo lo demás → DESCONOCIDO.
 */
object PolicyEngine {
    private val mediaExt = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "dng", "avif",
        "mp4", "mkv", "webm", "3gp", "mov", "avi", "m4v", "ts",
        "mp3", "m4a", "aac", "ogg", "opus", "flac", "wav", "amr", "mid", "midi",
    )
    private val encryptedExt = Regex("^(crypt\\d*|aes|enc|gpg|pgp|kdbx|kdb|p12|pfx|jks|keystore|bks|vault|axx|hc|tc|age|asc|key|pem)$")
    private val databaseExt = Regex("^(db|sqlite|sqlite3|db-wal|db-shm|db-journal|realm)$")
    private val backupExt = setOf("bak", "backup", "ab", "nbu", "sbk", "allthis", "tibkp", "old")
    private val messaging = listOf("whatsapp", "telegram", "signal", "com.whatsapp", "org.telegram", "org.thoughtcrime.securesms", "org.thunderdog.challegram", "viber", "threema")
    private val synced = setOf(
        "google drive", "drive", "onedrive", "dropbox", "mega", "megasync", "mega downloads", "syncthing", "nextcloud", "owncloud",
        "pcloud", "box", "icloud drive", "sync", "foldersync", "autosync", "resilio sync", "seafile",
    )
    private val tones = setOf("ringtones", "notifications", "alarms")
    /** Subcarpetas de Imágenes que no son fotos personales (capturas): se pueden revisar, nunca se preseleccionan. */
    private val reviewablePictureDirs = setOf("screenshots", "screen recordings", "screenrecorder", "screenrecords", "screen recorder")
    private val userMediaRoots = setOf("movies", "music", "podcasts", "audiobooks", "recordings")

    /**
     * Multimedia solo si la EXTENSIÓN lo dice (y el tipo MIME, si existe, no lo contradice): un tipo MIME falso no
     * convierte un documento personal en algo revisable.
     */
    fun isMedia(ext: String, mime: String?) =
        ext in mediaExt && (mime == null || mime.startsWith("image/") || mime.startsWith("video/") || mime.startsWith("audio/") || mime == "application/octet-stream")

    fun isApk(ext: String, mime: String?) =
        ext == "apk" && (mime == null || mime == "application/vnd.android.package-archive" || mime == "application/octet-stream")

    fun classify(c: Candidate): Verdict {
        val path = when (val check = StoragePaths.parse(c.location)) {
            is PathCheck.Rejected -> return Verdict(SafetyClass.UNKNOWN, "Ruta rechazada: ${check.reason}", "path.rejected", rejected = true)
            is PathCheck.Ok -> check.path
        }
        if (c.isSymlink) return Verdict(SafetyClass.UNKNOWN, "Enlace simbólico: no se sigue", "path.symlink", rejected = true, path = path)
        protectedReason(path, c.mime)?.let { (rule, reason) -> return Verdict(SafetyClass.PROTECTED, reason, rule, path = path) }
        if (c.context == CandidateContext.DUPLICATE_KEPT) return Verdict(SafetyClass.PROTECTED, "Es la copia que se conserva", "dup.kept", path = path)

        val base = baseVerdict(path, c.mime) ?: return Verdict(SafetyClass.UNKNOWN, "No se sabe qué es este archivo", "unknown", path = path)
        if (base.rule == "synced") return base // Borrar en una carpeta sincronizada puede borrar en la nube: nunca pasa de «revisión».
        return when (c.context) {
            CandidateContext.DUPLICATE_EXTRA_COPY -> base.copy(safety = SafetyClass.SAFE_REGENERABLE, reason = "Hay otra copia idéntica que se conserva", rule = "dup.extra")
            CandidateContext.APK_ALREADY_INSTALLED ->
                if (isApk(path.extension, c.mime)) base.copy(safety = SafetyClass.SAFE_REGENERABLE, reason = "La app ya está instalada con esta versión o una más nueva", rule = "apk.installed")
                else base
            else -> base
        }
    }

    /** Exclusiones con prioridad absoluta. Devuelve (regla, motivo) o null. */
    internal fun protectedReason(p: StoragePath, mime: String?): Pair<String, String>? {
        val s = p.lower
        val root = s.first()
        val dirs = p.lowerDirs
        val name = p.lower.last()
        val ext = p.extension
        return when {
            root == "android" && s.getOrNull(1) in setOf("data", "obb") -> "android.private" to "Datos privados de otras apps (Android/data u obb)"
            name.startsWith(".trashed-") || name.startsWith(".pending-") -> "system.managed" to "Ya lo gestiona el sistema (papelera o archivo a medias)"
            s.any { seg -> messaging.any { seg == it || seg.startsWith("$it ") || seg.startsWith("$it.") } } -> "messaging" to "WhatsApp, Telegram u otra mensajería (fotos, audios y bases de datos)"
            s.any { it == "allthis" || it.startsWith("allthis ") || it.startsWith("com.allthis") } -> "allthis" to "Carpeta de AllThis"
            dirs.any { "backup" in it || "copia de seguridad" in it || "copias de seguridad" in it || it == "copias" } ||
                ext in backupExt || "backup" in name || name.startsWith("msgstore") -> "backup" to "Copia de seguridad"
            encryptedExt.matches(ext) -> "encrypted" to "Archivo cifrado o de claves"
            databaseExt.matches(ext) || "databases" in dirs -> "database" to "Base de datos"
            root == "dcim" -> "dcim" to "Fotos y vídeos de la cámara (DCIM)"
            root == "documents" -> "documents" to "Documentos personales"
            root == "pictures" && dirs.getOrNull(1) !in reviewablePictureDirs -> "pictures" to "Imágenes personales"
            (root == "download" || root == "downloads") && !isMedia(ext, mime) && !isApk(ext, mime) -> "download.personal" to "Descarga personal (documento, archivo comprimido…)"
            root in tones -> "tones" to "Tonos del teléfono"
            else -> null
        }
    }

    private fun baseVerdict(p: StoragePath, mime: String?): Verdict? {
        val s = p.lower
        val root = s.first()
        val ext = p.extension
        if (s.any { it in synced } || s.any { it.startsWith("com.dropbox") || it.startsWith("com.microsoft.skydrive") || it.startsWith("com.google.android.apps.docs") }) {
            return Verdict(SafetyClass.NEEDS_REVIEW, "Carpeta sincronizada: borrar aquí puede borrarlo también en la nube", "synced", path = p)
        }
        if (p.lowerDirs.any { it.startsWith(".") }) return null // Carpeta oculta de una app: no se sabe qué es.
        return when {
            (root == "download" || root == "downloads") && isApk(ext, mime) -> Verdict(SafetyClass.NEEDS_REVIEW, "Instalador APK descargado", "apk", path = p)
            (root == "download" || root == "downloads") && isMedia(ext, mime) -> Verdict(SafetyClass.NEEDS_REVIEW, "Foto, vídeo o audio descargado", "download.media", path = p)
            root == "pictures" && isMedia(ext, mime) -> Verdict(SafetyClass.NEEDS_REVIEW, "Captura de pantalla o grabación", "screenshots", path = p)
            root in userMediaRoots && isMedia(ext, mime) -> Verdict(SafetyClass.NEEDS_REVIEW, "Vídeo, música o grabación", "user.media", path = p)
            else -> null
        }
    }
}
