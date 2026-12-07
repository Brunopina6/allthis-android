package com.allthis.feature.iptv

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.data.AllThisData
import com.allthis.core.iptv.CheckConfig
import com.allthis.core.iptv.CheckRun
import com.allthis.core.iptv.ImportPreview
import com.allthis.core.iptv.ImportSource
import com.allthis.core.iptv.IptvChannel
import com.allthis.core.iptv.IptvEntry
import com.allthis.core.iptv.IptvImporter
import com.allthis.core.iptv.IptvPlaylist
import com.allthis.core.iptv.M3uParser
import com.allthis.core.iptv.M3uWriter
import com.allthis.core.iptv.StreamChecker
import com.allthis.core.scan.OcrEngine
import com.allthis.core.security.KeyUnavailableException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Lista recién importada que el usuario revisa y corrige antes de guardarla. */
data class PreviewState(
    val source: ImportSource,
    /** Texto editable (con los secretos enmascarados en pantalla). null si el archivo es demasiado grande para editarlo. */
    val text: String?,
    val result: ImportPreview,
    val entries: List<IptvEntry>,
    val name: String,
)

data class CheckProgress(val done: Int, val total: Int)

data class IptvUiState(
    val loading: Boolean = true,
    val loadError: String? = null,
    val playlists: List<PlaylistSummary> = emptyList(),
    /** Trabajo en curso que bloquea la pantalla («Leyendo el archivo…»). */
    val busy: String? = null,
    val preview: PreviewState? = null,
    val open: IptvPlaylist? = null,
    val progress: CheckProgress? = null,
    val offline: Boolean = false,
)

class IptvViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()
    private val store by lazy { IptvStore(File(ctx.filesDir, "iptv")) { AllThisData.get.secrets.getOrCreateKey(KEY) } }
    val state = MutableStateFlow(IptvUiState())
    val message = MutableStateFlow<String?>(null)
    private var checkJob: Job? = null

    init {
        refresh()
        viewModelScope.launch { IptvInbox.pending.collect { p -> if (p != null) { IptvInbox.pending.value = null; importBytes(p.bytes, ImportSource.SHARE) } } }
    }

    private fun log(text: String) = viewModelScope.launch(Dispatchers.IO) { runCatching { AllThisData.get.diagnostics.log(NODE, "INFO", text) } }

    private fun loadErrorText(t: Throwable) = when (t) {
        is KeyUnavailableException -> "No se pueden abrir las listas: la clave de este teléfono no está disponible. No se ha borrado nada."
        else -> "No se pudieron leer las listas guardadas. No se ha borrado nada."
    }

    fun refresh() = viewModelScope.launch {
        val r = withContext(Dispatchers.IO) { runCatching { store.summaries() } }
        state.update { s -> r.fold({ s.copy(loading = false, playlists = it, loadError = null) }, { s.copy(loading = false, loadError = loadErrorText(it)) }) }
    }

    // ---------------- Importar
    fun analyzeText(text: String, source: ImportSource) = viewModelScope.launch {
        if (text.isBlank()) { message.value = "No hay texto que analizar"; return@launch }
        state.update { it.copy(busy = "Analizando la lista…") }
        val fromOcr = source == ImportSource.OCR
        val r = withContext(Dispatchers.Default) { IptvImporter.analyze(text, fromOcr) }
        val shown = if (fromOcr && r.corrected) com.allthis.core.iptv.UrlExtractor.repair(text).first else text
        showPreview(source, shown.takeIf { it.length <= TEXT_EDIT_MAX }, r)
    }

    private fun importBytes(bytes: ByteArray, source: ImportSource) = viewModelScope.launch {
        state.update { it.copy(busy = "Analizando la lista…") }
        val (r, text) = withContext(Dispatchers.Default) {
            IptvImporter.analyzeBytes(bytes) to M3uParser.decode(bytes).first.takeIf { it.length <= TEXT_EDIT_MAX }
        }
        showPreview(source, text, r)
    }

    private fun showPreview(source: ImportSource, text: String?, r: ImportPreview) {
        val name = state.value.preview?.name?.takeIf { it.isNotBlank() } ?: defaultName(source)
        state.update { it.copy(busy = null, preview = PreviewState(source, text, r, r.entries, name)) }
        if (r.isEmpty) message.value = "No se ha encontrado ninguna dirección de canal"
    }

    private fun defaultName(source: ImportSource) = when (source) {
        ImportSource.OCR -> "Lista desde una foto"
        ImportSource.FILE -> "Lista importada"
        ImportSource.SHARE -> "Lista compartida"
        ImportSource.PASTE -> "Lista pegada"
    }

    fun importUri(uri: Uri) = viewModelScope.launch {
        state.update { it.copy(busy = "Leyendo el archivo…") }
        val bytes = withContext(Dispatchers.IO) { runCatching { IptvInbox.readLimited(ctx, uri) }.getOrNull() }
        if (bytes == null) { state.update { it.copy(busy = null) }; message.value = "No se pudo leer el archivo"; return@launch }
        importBytes(bytes, ImportSource.FILE)
    }

    /** Foto o captura: se copia a la caché, se reconoce con el OCR local (sin Internet) y se borra la copia. */
    fun importImage(uri: Uri) = viewModelScope.launch {
        state.update { it.copy(busy = "Reconociendo el texto de la imagen…") }
        val dir = File(ctx.cacheDir, "iptv-ocr").apply { mkdirs() }
        val tmp = File(dir, "img-${System.nanoTime()}")
        val text = try {
            withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)?.use { i -> tmp.outputStream().use { i.copyTo(it) } } ?: error("sin datos") }
            OcrEngine(ctx).recognize(tmp, "image/*")
        } catch (e: CancellationException) { throw e } catch (t: Throwable) { null } finally { withContext(NonCancellable + Dispatchers.IO) { tmp.delete() } }
        if (text.isNullOrBlank()) { state.update { it.copy(busy = null) }; message.value = "No se ha encontrado texto en la imagen"; return@launch }
        analyzeText(text, ImportSource.OCR)
    }

    fun setPreviewName(name: String) = state.update { s -> s.copy(preview = s.preview?.copy(name = name.take(80))) }
    fun removePreviewEntry(index: Int) = state.update { s -> s.copy(preview = s.preview?.let { p -> p.copy(entries = p.entries.filterIndexed { i, _ -> i != index }) }) }
    fun editPreviewEntry(index: Int, name: String, group: String, url: String) = state.update { s ->
        s.copy(preview = s.preview?.let { p ->
            p.copy(entries = p.entries.mapIndexed { i, e ->
                if (i != index) e else e.copy(name = name.trim().ifEmpty { e.name }, group = group.trim().ifEmpty { null }, url = url.trim().ifEmpty { e.url })
            })
        })
    }
    fun cancelPreview() = state.update { it.copy(preview = null) }

    fun savePreview() = viewModelScope.launch {
        val p = state.value.preview ?: return@launch
        if (p.entries.isEmpty()) { message.value = "La lista está vacía"; return@launch }
        val now = System.currentTimeMillis()
        val result = p.result.copy(entries = p.entries)
        val playlist = IptvPlaylist.build(UUID.randomUUID().toString(), p.name.trim().ifEmpty { defaultName(p.source) }, now, p.source, result) { "c$it" }
        val ok = withContext(Dispatchers.IO) { runCatching { store.save(playlist) }.isSuccess }
        if (!ok) { message.value = "No se pudo guardar la lista"; return@launch }
        log("list saved source=${p.source.name} entries=${playlist.channels.size} invalid=${playlist.invalidLines} secrets=${playlist.withSecrets}")
        state.update { it.copy(preview = null, open = playlist) }
        message.value = "Lista guardada"
        refresh()
    }

    // ---------------- Listas guardadas
    fun open(id: String) = viewModelScope.launch {
        state.update { it.copy(busy = "Abriendo la lista…") }
        val p = withContext(Dispatchers.IO) { runCatching { store.load(id) } }
        state.update { s -> p.fold({ s.copy(busy = null, open = it) }, { s.copy(busy = null) }) }
        p.exceptionOrNull()?.let { message.value = loadErrorText(it) }
    }

    fun close() { cancelCheck(); state.update { it.copy(open = null, offline = false) } }

    private fun updateOpen(save: Boolean = true, f: (IptvPlaylist) -> IptvPlaylist) {
        val p = state.value.open ?: return
        val n = f(p)
        state.update { it.copy(open = n) }
        if (save) viewModelScope.launch(Dispatchers.IO) { runCatching { store.save(n) }.onFailure { message.value = "No se pudo guardar el cambio" } }
    }

    fun setPermission(v: Boolean) = updateOpen { it.copy(permissionConfirmed = v, localNetwork = if (v) it.localNetwork else false) }
    fun setLocalNetwork(v: Boolean) = updateOpen { it.copy(localNetwork = v) }
    fun rename(name: String) = updateOpen { it.copy(name = name.trim().take(80).ifEmpty { it.name }) }
    fun toggleFavorite(channelId: String) = updateOpen { p -> p.copy(channels = p.channels.map { if (it.id == channelId) it.copy(favorite = !it.favorite) else it }) }

    /** Solo cuando el usuario lo confirma en pantalla. */
    fun delete(id: String) = viewModelScope.launch {
        withContext(Dispatchers.IO) { runCatching { store.delete(id) } }
        if (state.value.open?.id == id) state.update { it.copy(open = null) }
        log("list deleted")
        refresh()
    }

    // ---------------- Diagnóstico
    private fun connected(): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return true
        return cm.activeNetwork != null
    }

    /** Comprueba [channels] (los que se ven con el filtro actual), como mucho [MAX_PER_RUN] por pasada. */
    fun startCheck(channels: List<IptvChannel>) {
        val p = state.value.open ?: return
        if (!p.permissionConfirmed) { message.value = "Marca antes «Tengo permiso para comprobar esta lista»"; return }
        if (checkJob?.isActive == true) return
        if (!connected()) { state.update { it.copy(offline = true) }; return }
        val targets = channels.take(MAX_PER_RUN)
        if (targets.isEmpty()) return
        if (channels.size > MAX_PER_RUN) message.value = "Se comprueban los $MAX_PER_RUN primeros; filtra para elegir otros"
        state.update { it.copy(offline = false, progress = CheckProgress(0, targets.size)) }
        val checker = StreamChecker(CheckConfig(allowLocalNetwork = p.localNetwork))
        val results = HashMap<String, com.allthis.core.iptv.CheckResult>()
        val batch = HashMap<String, com.allthis.core.iptv.CheckResult>()
        // Los resultados se aplican por tandas: una lista grande no se recorre entera con cada respuesta.
        fun flush() {
            if (batch.isEmpty()) return
            val b = HashMap(batch); batch.clear()
            updateOpen(save = false) { pl -> pl.copy(channels = pl.channels.map { c -> b[c.id]?.let { c.withResult(it) } ?: c }) }
            state.update { it.copy(progress = CheckProgress(results.size, targets.size)) }
        }
        checkJob = viewModelScope.launch {
            var cancelled = false
            var lastFlush = 0L
            try {
                checker.checkAll(targets.map { it.id to it.entry.url }).collect { (id, r) ->
                    results[id] = r; batch[id] = r
                    val now = System.currentTimeMillis()
                    if (batch.size >= 8 || now - lastFlush > 400) { flush(); lastFlush = now }
                }
            } catch (e: CancellationException) { cancelled = true }
            withContext(NonCancellable) {
                flush()
                val counts = results.values.groupingBy { it.status }.eachCount()
                val run = CheckRun(System.currentTimeMillis(), results.size, counts, cancelled)
                updateOpen { pl -> pl.copy(runs = (pl.runs + run).takeLast(IptvPlaylist.MAX_RUNS)) }
                state.update { it.copy(progress = null) }
                log("check run total=${results.size} ok=${results.values.count { it.status.ok }} cancelled=$cancelled")
                refresh()
            }
        }
    }

    fun cancelCheck() { checkJob?.cancel() }

    // ---------------- Exportar
    /** Escribe la lista en la caché para compartirla. Por defecto SIN credenciales. */
    suspend fun exportFile(includeCredentials: Boolean): File? {
        val p = state.value.open ?: return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(ctx.cacheDir, "iptv-share").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() } // solo la última exportación
                val safe = p.name.replace(Regex("""[^\p{L}\p{N} _-]"""), "").trim().ifEmpty { "lista" }.take(40)
                File(dir, "$safe.m3u").apply { writeText(M3uWriter.write(p.name, p.channels, p.epgUrls, includeCredentials)) }
            }.getOrNull()
        }.also { if (it != null) log("list exported credentials=$includeCredentials entries=${p.channels.size}") }
    }

    companion object {
        const val NODE = "NODE-IPT"
        const val KEY = "iptv-dek"
        const val TEXT_EDIT_MAX = 64_000
        const val MAX_PER_RUN = 500
    }
}
