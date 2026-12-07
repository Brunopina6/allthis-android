package com.allthis.feature.devicetools

import android.content.Context
import com.allthis.core.devicetools.AdbCommands
import com.allthis.core.devicetools.AdbExecutor
import com.allthis.core.devicetools.AdbKeys
import com.allthis.core.devicetools.AdbUnavailableException
import com.allthis.core.devicetools.DeviceCodec
import com.allthis.core.devicetools.HistoryCodec
import com.allthis.core.devicetools.HistoryEntry
import com.allthis.core.devicetools.LanEndpoint
import com.allthis.core.devicetools.SavedDevice
import com.allthis.core.devicetools.ShellCommand
import com.allthis.core.devicetools.ShellResult
import com.allthis.core.security.AndroidKeystoreWrapper
import com.allthis.core.security.SecretStore
import dadb.AdbAuthException
import dadb.AdbConnectException
import dadb.AdbKeyPair
import dadb.Dadb
import dadb.InstallResult
import dadb.SyncResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.ForwardingSource
import okio.Source
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Conexión ADB clásica por TCP (la de `adb tcpip 5555`) con la biblioteca dadb.
 * - Cada operación corre en Dispatchers.IO con tiempo límite; si se cancela o vence, se CIERRA el socket para que la
 *   llamada bloqueada termine de verdad (un hilo interrumpido no despierta de una lectura de socket).
 * - dadb vuelve a abrir la conexión sola en la siguiente operación: eso es la reconexión.
 * - Solo acepta [ShellCommand] de la lista blanca de core-devicetools; nunca texto libre.
 */
internal class AdbSession(endpoint: LanEndpoint, keyPair: AdbKeyPair) : AdbExecutor, Closeable {
    private val dadb: Dadb = Dadb.create(endpoint.host, endpoint.port, keyPair, CONNECT_TIMEOUT_MS, AUTH_WAIT_MS, true)

    /** Primera operación: provoca el diálogo de autorización en el TV y espera hasta [AUTH_WAIT_MS]. */
    suspend fun handshake(): ShellResult = call(AUTH_WAIT_MS + 5_000L) { d -> d.shell(AdbCommands.echoOk().text).let { ShellResult(it.exitCode, it.allOutput) } }

    override suspend fun shell(command: ShellCommand): ShellResult = call(SHELL_TIMEOUT_MS) { d ->
        val r = d.shell(command.text)
        ShellResult(r.exitCode, r.allOutput.take(MAX_OUTPUT))
    }

    /** `screencap -p` por `exec:` para recibir el PNG en binario (por el shell se estropearía). */
    suspend fun screencap(): ByteArray = call(SHELL_TIMEOUT_MS) { d ->
        d.execCmd(*AdbCommands.screencap().argv.toTypedArray()).use { s -> s.source.readByteArray() }
    }

    suspend fun push(source: Source, remotePath: String, onProgress: (Long) -> Unit, cancelled: () -> Boolean): String? =
        call(TRANSFER_TIMEOUT_MS) { d ->
            val counting = Counting(source, onProgress, cancelled)
            when (val r = d.push(counting, remotePath, 420 /* 0644 */, System.currentTimeMillis())) {
                is SyncResult.Failure -> r.reason.take(200)
                else -> null
            }
        }

    suspend fun install(apk: File): String? = call(TRANSFER_TIMEOUT_MS) { d ->
        when (val r = d.install(apk)) {
            is InstallResult.Failure -> r.reason.take(200)
            else -> null
        }
    }

    override fun close() { runCatching { dadb.close() } }

    private suspend fun <T> call(timeoutMs: Long, block: (Dadb) -> T): T = withContext(Dispatchers.IO) {
        val finished = AtomicBoolean(false)
        val timedOut = AtomicBoolean(false)
        val watchdog = launch {
            try { delay(timeoutMs); timedOut.set(true) } finally { if (!finished.get()) close() }
        }
        try {
            runInterruptible { block(dadb) }
        } catch (e: IOException) {
            throw describe(e, timedOut.get())
        } catch (e: IllegalStateException) {
            throw AdbUnavailableException("Conexión perdida", e)
        } finally {
            finished.set(true)
            watchdog.cancel()
        }
    }

    private fun describe(e: IOException, timedOut: Boolean): AdbUnavailableException = when {
        e is AdbAuthException -> AdbUnavailableException(UNAUTHORIZED, e)
        timedOut || e is SocketTimeoutException -> AdbUnavailableException("El equipo no responde. Si el TV muestra «¿Permitir la depuración?», acéptalo y vuelve a intentarlo.", e)
        e is AdbConnectException -> AdbUnavailableException("No se pudo conectar. Comprueba que el TV está encendido, en la misma red y con la depuración ADB por red activada.", e)
        else -> AdbUnavailableException("Conexión perdida", e)
    }

    /** Cuenta los bytes enviados y corta si el usuario cancela. */
    private class Counting(delegate: Source, val onProgress: (Long) -> Unit, val cancelled: () -> Boolean) : ForwardingSource(delegate) {
        private var total = 0L
        override fun read(sink: Buffer, byteCount: Long): Long {
            if (cancelled()) throw IOException("Cancelado")
            val n = super.read(sink, byteCount)
            if (n > 0) { total += n; onProgress(total) }
            return n
        }
    }

    companion object {
        const val CONNECT_TIMEOUT_MS = 5_000
        /** Tiempo para aceptar el diálogo del TV (también es el límite de lectura del socket). */
        const val AUTH_WAIT_MS = 60_000
        const val SHELL_TIMEOUT_MS = 30_000L
        const val TRANSFER_TIMEOUT_MS = 60L * 60_000
        const val MAX_OUTPUT = 400_000
        const val UNAUTHORIZED = "El TV no ha autorizado a AllThis. Acepta «¿Permitir la depuración?» en la pantalla del TV y vuelve a conectar."
    }
}

/**
 * Clave ADB de cada equipo: RSA 2048 generada en el móvil, guardada SOLO la privada (PKCS#8) cifrada con una clave AES
 * no exportable de Android Keystore propia de Device Tools (alias distinto de la de la bóveda) en noBackupFilesDir.
 */
internal class DeviceKeys(context: Context) {
    private val store = SecretStore(context, AndroidKeystoreWrapper("allthis-devicetools-v1"))
    private fun name(id: String) = "devtools-adbkey-$id"

    fun keyPair(id: String): AdbKeyPair {
        val pkcs8 = store.get(name(id)) ?: AdbKeys.generatePkcs8().also { store.put(name(id), it) }
        return AdbKeyPair(AdbKeys.privateKey(pkcs8), AdbKeys.adbPublicKeyBytes(AdbKeys.publicKey(pkcs8)))
    }

    fun fingerprint(id: String): String? = store.getOrNullQuietly(name(id))?.let { AdbKeys.fingerprint(AdbKeys.publicKey(it)) }

    /** «Olvidar equipo»: la clave desaparece del móvil y esa autorización del TV ya no sirve a nadie. */
    fun forget(id: String) = store.remove(name(id))
}

/** Lista de equipos e historial de optimización por equipo en filesDir/devicetools (sin claves, sin salidas). */
internal class DeviceStore(context: Context) {
    private val dir = File(context.filesDir, "devicetools")
    private val devicesFile get() = File(dir, "equipos.tsv")
    private fun historyFile(id: String) = File(dir, "historial-$id.tsv")

    @Synchronized fun load(): List<SavedDevice> = runCatching { DeviceCodec.decode(devicesFile.takeIf { it.exists() }?.readText().orEmpty()) }.getOrDefault(emptyList())

    @Synchronized fun save(devices: List<SavedDevice>) {
        dir.mkdirs()
        val tmp = File(dir, "equipos.tmp")
        tmp.writeText(DeviceCodec.encode(devices))
        if (!tmp.renameTo(devicesFile)) { tmp.copyTo(devicesFile, overwrite = true); tmp.delete() }
    }

    @Synchronized fun history(id: String): List<HistoryEntry> = if (!SavedDevice.isValidId(id)) emptyList()
    else runCatching { HistoryCodec.decode(historyFile(id).takeIf { it.exists() }?.readText().orEmpty()) }.getOrDefault(emptyList())

    @Synchronized fun append(id: String, entries: List<HistoryEntry>) {
        if (!SavedDevice.isValidId(id) || entries.isEmpty()) return
        dir.mkdirs()
        historyFile(id).appendText(entries.joinToString("") { HistoryCodec.encode(it) + "\n" })
    }
}
