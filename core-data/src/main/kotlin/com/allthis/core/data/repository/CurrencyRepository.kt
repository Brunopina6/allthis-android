package com.allthis.core.data.repository

import com.allthis.core.data.Clock
import com.allthis.core.finance.EcbRates
import com.allthis.core.finance.RateTable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Resultado de pedir los tipos: la tabla (puede venir de la caché), cuándo se descargó y si hubo error. */
data class CurrencyData(val table: RateTable?, val downloadedAt: Long, val fromCache: Boolean, val error: String? = null)

/**
 * Tipos de cambio oficiales del BCE (A2 · Monedas). Solo se descarga el XML público del BCE, sin datos del
 * usuario; se guarda en la caché y se reutiliza 6 h. Sin Internet se usan los últimos descargados con su fecha.
 */
class CurrencyRepository(
    cacheDir: File,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository?,
    private val fetcher: () -> DataFetcher,
) {
    private val file = File(cacheDir, "currency/ecb-daily.xml")
    private val lock = Mutex()
    @Volatile private var memory: CurrencyData? = null

    suspend fun rates(force: Boolean = false): CurrencyData = lock.withLock {
        withContext(Dispatchers.IO) {
            val now = clock.now()
            val cached = memory ?: readCache()
            if (!force && cached?.table != null && now - cached.downloadedAt < FRESH_MS) return@withContext cached.copy(fromCache = true)
            try {
                val xml = fetcher().get(EcbRates.URL).use { it.reader(Charsets.UTF_8).readText() }
                val table = EcbRates.parse(xml) ?: throw java.io.IOException("Respuesta del BCE sin tipos")
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, "ecb.tmp")
                tmp.writeText(xml)
                tmp.renameTo(file) || run { tmp.copyTo(file, overwrite = true); tmp.delete() }
                file.setLastModified(now)
                diagnostics?.log("NODE-CNV", "INFO", "ecb rates downloaded n=${table.perEuro.size}")
                CurrencyData(table, now, fromCache = false).also { memory = it }
            } catch (e: Exception) {
                diagnostics?.log("NODE-CNV", "WARN", "ecb download failed ${e.javaClass.simpleName}")
                val msg = if (e is java.net.UnknownHostException || e is java.net.SocketTimeoutException || e is java.net.ConnectException) "Sin conexión" else "No se pudieron descargar los tipos"
                cached?.copy(fromCache = true, error = msg) ?: CurrencyData(null, 0, fromCache = false, error = msg)
            }
        }
    }

    private fun readCache(): CurrencyData? = runCatching {
        if (!file.exists()) return null
        CurrencyData(EcbRates.parse(file.readText()), file.lastModified(), fromCache = true)
    }.getOrNull()

    companion object { const val FRESH_MS = 6 * 60 * 60_000L }
}
