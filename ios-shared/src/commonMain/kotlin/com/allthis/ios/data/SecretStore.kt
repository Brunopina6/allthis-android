package com.allthis.ios.data

// Llavero genérico (10-dic, plan 3.0 B4): lo que antes solo hacía la clave de la bóveda ([VaultKeys]), con servicio y cuenta como
// parámetros. Para la contraseña de la copia automática, los tokens de Google Drive, etc. Siempre «solo este dispositivo»: no va a
// iCloud ni a las copias del iPhone. Dentro de LiveContainer el Llavero va aparte por contenedor (LiveContainer, Tweaks/SecItem.m).

/** Cuándo se puede leer un secreto. */
enum class SecretAccess {
    /** Solo con el iPhone desbloqueado (lo normal: AllThis lo usa en primer plano). */
    WHEN_UNLOCKED,
    /** Desde el primer desbloqueo tras encender (para lo que pueda hacerse en segundo plano, instalada directamente). */
    AFTER_FIRST_UNLOCK,
}

/** Secretos en el Llavero de iOS (escritorio: en memoria). Null = bien; si no, el motivo (nunca el secreto). */
expect object SecretStore {
    /** Guarda [value]. Si ya hay uno con ese servicio y cuenta, lo cambia solo si [overwrite]. */
    fun save(service: String, account: String, value: ByteArray, access: SecretAccess, overwrite: Boolean): String?
    fun load(service: String, account: String): ByteArray?
    /** ¿Hay uno guardado? Sin sacarlo del Llavero (para mostrar u ocultar «Olvidar la contraseña guardada»). */
    fun exists(service: String, account: String): Boolean
    /** Lo quita del Llavero (solo cuando la persona lo pide: «Olvidar la contraseña», «Desconectar»). */
    fun delete(service: String, account: String): String?
}

/** Servicios del Llavero de AllThis (un servicio por función; la cuenta distingue dentro). */
object SecretKeys {
    internal const val BACKUP = "com.allthis.ios.copia"
    internal const val DRIVE = "com.allthis.ios.drive"

    fun saveText(service: String, account: String, text: String, access: SecretAccess = SecretAccess.WHEN_UNLOCKED): String? =
        SecretStore.save(service, account, text.encodeToByteArray(), access, overwrite = true)

    fun loadText(service: String, account: String): String? =
        SecretStore.load(service, account)?.let { runCatching { it.decodeToString(throwOnInvalidSequence = true) }.getOrNull() }
}
