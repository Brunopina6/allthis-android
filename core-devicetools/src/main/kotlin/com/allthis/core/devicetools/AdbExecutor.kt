package com.allthis.core.devicetools

/** Resultado de un comando en el TV. La salida NUNCA se escribe en registros. */
data class ShellResult(val exitCode: Int, val output: String) {
    /** Muchos comandos de `pm`/`am` devuelven 0 aunque fallen: también se mira el texto. */
    val ok: Boolean get() = exitCode == 0 && !FAILURE.containsMatchIn(output)

    companion object {
        private val FAILURE = Regex("(^|\\n)\\s*(Error|Failure|Exception|java\\.lang\\.|Unknown package|Security exception)", RegexOption.IGNORE_CASE)
    }
}

/**
 * Ejecuta comandos de la lista blanca en el equipo conectado. La implementación real (dadb, en Dispatchers.IO,
 * con tiempo límite y cancelación) vive en feature-devicetools; las pruebas usan una falsa.
 */
interface AdbExecutor {
    suspend fun shell(command: ShellCommand): ShellResult
}

/** Fallo de comunicación con el equipo (no un fallo del comando). */
class AdbUnavailableException(message: String, cause: Throwable? = null) : Exception(message, cause)
