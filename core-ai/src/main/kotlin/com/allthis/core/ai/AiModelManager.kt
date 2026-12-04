package com.allthis.core.ai

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest

sealed interface ModelState {
    data object NotInstalled : ModelState
    /** [waiting]: motivo por el que está en pausa (p. ej. esperando Wi-Fi), o null si avanza. */
    data class Downloading(val done: Long, val total: Long, val waiting: String?) : ModelState
    data class Verifying(val done: Long, val total: Long) : ModelState
    data class Ready(val file: File) : ModelState
    data class Failed(val message: String) : ModelState
}

/**
 * Descarga, comprobación y borrado de modelos. Usa el gestor de descargas de Android (avanza con la app cerrada,
 * reanuda tras cortes y muestra su propia notificación). Solo descarga cuando el usuario lo pide.
 *
 * Los modelos van en la carpeta privada de la app en el almacenamiento externo (Android/data/…/files/ai):
 * no forman parte de las copias de AllThis ni de la copia de Google, y se borran al desinstalar.
 * La petición es un GET a Hugging Face sin ningún dato del usuario.
 */
class AiModelManager(private val context: Context, private val prefs: AiPrefs) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val verifying = MutableStateFlow<Map<String, Pair<Long, Long>>>(emptyMap())
    private val failures = MutableStateFlow<Map<String, String>>(emptyMap())
    private val jobs = mutableMapOf<String, Job>()

    private val dm: DownloadManager get() = context.getSystemService(DownloadManager::class.java)

    fun dir(): File? = context.getExternalFilesDir("ai")
    fun fileOf(spec: AiModelSpec): File? = dir()?.let { File(it, spec.file) }
    private fun partOf(spec: AiModelSpec): File? = dir()?.let { File(it, spec.file + ".part") }

    fun freeBytes(): Long = dir()?.usableSpace ?: 0L

    /** Estado actual. Si el gestor de descargas ya terminó, lanza la comprobación del archivo. */
    suspend fun refresh(spec: AiModelSpec): ModelState {
        verifying.value[spec.id]?.let { (d, t) -> return ModelState.Verifying(d, t) }
        val file = fileOf(spec) ?: return ModelState.Failed("No hay almacenamiento disponible para guardar el modelo.")
        if (file.exists() && file.length() == spec.sizeBytes) return ModelState.Ready(file)
        val id = prefs.downloadId(spec.id)
        if (id != null) {
            dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
                if (c == null || !c.moveToFirst()) {
                    // Cancelada desde la notificación o borrada por el sistema.
                    prefs.setDownloadId(spec.id, null)
                } else {
                    val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                    val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                    val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)).takeIf { it > 0 } ?: spec.sizeBytes
                    val reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                    when (status) {
                        DownloadManager.STATUS_SUCCESSFUL -> {
                            prefs.setDownloadId(spec.id, null)
                            startVerification(spec)
                            return ModelState.Verifying(0, spec.sizeBytes)
                        }
                        DownloadManager.STATUS_FAILED -> {
                            prefs.setDownloadId(spec.id, null)
                            dm.remove(id)
                            partOf(spec)?.delete()
                            failures.update { it + (spec.id to failureText(reason)) }
                        }
                        DownloadManager.STATUS_PAUSED -> return ModelState.Downloading(done, total, pausedText(reason))
                        DownloadManager.STATUS_PENDING -> return ModelState.Downloading(done, total, "En cola")
                        else -> return ModelState.Downloading(done, total, null)
                    }
                }
            }
        }
        failures.value[spec.id]?.let { return ModelState.Failed(it) }
        return ModelState.NotInstalled
    }

    /** Empieza la descarga. Lanza una excepción con un texto para el usuario si no hay espacio o almacenamiento. */
    suspend fun startDownload(spec: AiModelSpec, wifiOnly: Boolean) {
        val dir = dir() ?: error("No hay almacenamiento disponible para guardar el modelo.")
        val margin = 300L * 1024 * 1024
        if (dir.usableSpace < spec.sizeBytes + margin) {
            error("No hay espacio suficiente: hacen falta ${gb(spec.sizeBytes + margin)} y quedan ${gb(dir.usableSpace)}.")
        }
        prefs.downloadId(spec.id)?.let { dm.remove(it) }
        partOf(spec)?.delete()
        failures.update { it - spec.id }
        val req = DownloadManager.Request(Uri.parse(spec.url))
            .setTitle("AllThis · modelo de IA")
            .setDescription(spec.name)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setAllowedOverMetered(!wifiOnly)
            .setAllowedOverRoaming(false)
            .setDestinationInExternalFilesDir(context, "ai", spec.file + ".part")
        prefs.setDownloadId(spec.id, dm.enqueue(req))
    }

    suspend fun cancel(spec: AiModelSpec) {
        prefs.downloadId(spec.id)?.let { dm.remove(it) }
        prefs.setDownloadId(spec.id, null)
        partOf(spec)?.delete()
    }

    /** Borra el modelo (solo por acción del usuario). Los datos de AllThis no se tocan. */
    suspend fun delete(spec: AiModelSpec) {
        cancel(spec)
        jobs.remove(spec.id)?.cancel()
        verifying.update { it - spec.id }
        failures.update { it - spec.id }
        fileOf(spec)?.delete()
    }

    private fun startVerification(spec: AiModelSpec) {
        if (jobs[spec.id]?.isActive == true) return
        verifying.update { it + (spec.id to (0L to spec.sizeBytes)) }
        jobs[spec.id] = scope.launch {
            val part = partOf(spec)
            val ok = part != null && part.exists() && part.length() == spec.sizeBytes &&
                sha256(part) { done -> verifying.update { m -> m + (spec.id to (done to spec.sizeBytes)) } } == spec.sha256
            if (ok) {
                val target = fileOf(spec)!!
                if (!part!!.renameTo(target)) {
                    part.copyTo(target, overwrite = true); part.delete()
                }
            } else {
                part?.delete()
                failures.update { it + (spec.id to "El archivo descargado no coincide con el publicado y se ha borrado. Vuelve a intentarlo.") }
            }
            verifying.update { it - spec.id }
        }
    }

    private fun failureText(reason: Int) = when (reason) {
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "La descarga se detuvo por falta de espacio."
        DownloadManager.ERROR_DEVICE_NOT_FOUND -> "No se encontró el almacenamiento."
        DownloadManager.ERROR_HTTP_DATA_ERROR, DownloadManager.ERROR_CANNOT_RESUME -> "Se cortó la conexión y no se pudo continuar. Vuelve a intentarlo."
        else -> "La descarga falló (código $reason). Vuelve a intentarlo."
    }

    private fun pausedText(reason: Int) = when (reason) {
        DownloadManager.PAUSED_QUEUED_FOR_WIFI -> "Esperando Wi-Fi"
        DownloadManager.PAUSED_WAITING_FOR_NETWORK -> "Esperando conexión"
        DownloadManager.PAUSED_WAITING_TO_RETRY -> "Reintentando"
        else -> "En pausa"
    }

    companion object {
        fun gb(bytes: Long): String = "%.1f GB".format(java.util.Locale("es", "ES"), bytes / (1024.0 * 1024 * 1024))

        /** Tamaño legible: MB por debajo de 1 GB para que una descarga lenta no se quede en «0,0 GB». */
        fun size(bytes: Long): String = if (bytes >= 1024L * 1024 * 1024) gb(bytes) else "${bytes / (1024 * 1024)} MB"

        /** «Descargado · %, velocidad y tiempo restante» a partir de dos lecturas separadas [elapsedMs]. */
        fun progressText(done: Long, total: Long, bytesPerSec: Double?): String {
            val pct = if (total > 0) (done * 100 / total).toInt() else 0
            val base = "${size(done)} de ${size(total)} · $pct %"
            if (bytesPerSec == null || bytesPerSec <= 0) return base
            val speed = if (bytesPerSec >= 1024 * 1024) "%.1f MB/s".format(java.util.Locale("es", "ES"), bytesPerSec / (1024 * 1024)) else "${(bytesPerSec / 1024).toInt()} KB/s"
            val left = ((total - done) / bytesPerSec).toLong()
            val eta = when {
                left < 90 -> "menos de 2 min"
                left < 3600 -> "unos ${left / 60} min"
                else -> "unas ${left / 3600} h ${(left % 3600) / 60} min"
            }
            return "$base · $speed · quedan $eta"
        }

        /** Por debajo de esto el servidor va lento (visto con Hugging Face en el Redmi: 10–50 KB/s). */
        const val SLOW_BYTES_PER_SEC = 200 * 1024

        fun sha256(file: File, progress: (Long) -> Unit = {}): String {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(1 shl 20)
            var done = 0L
            var lastReport = 0L
            file.inputStream().use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                    done += n
                    if (done - lastReport >= 32L shl 20) { progress(done); lastReport = done }
                }
            }
            progress(done)
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
