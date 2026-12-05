package com.allthis.feature.documents

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.common.text.TextNormalizer
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.Document
import com.allthis.core.data.model.DocumentCategory
import com.allthis.core.data.model.DocumentKind
import com.allthis.core.scan.QrResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Filtro de la lista: todos, por categoría o «caducan pronto» (≤ 60 días o ya caducados). */
sealed interface DocFilter {
    data object All : DocFilter
    data object Expiring : DocFilter
    data class Category(val c: DocumentCategory) : DocFilter
}

data class DocumentsUi(
    val all: List<Document> = emptyList(),
    val filter: DocFilter = DocFilter.All,
    val query: String = "",
    val loaded: Boolean = false,
) {
    val categoriesInUse get() = all.map { it.category }.distinct().sortedBy { it.ordinal }
    val expiringCount get() = all.count { it.isExpiringSoon() }
    val visible: List<Document> get() {
        val q = TextNormalizer.words(query)
        return all.filter { d ->
            when (filter) {
                DocFilter.All -> true
                DocFilter.Expiring -> d.isExpiringSoon()
                is DocFilter.Category -> d.category == filter.c
            }
        }.filter { d ->
            q.isEmpty() || TextNormalizer.normalize("${d.title} ${d.description} ${d.tags.joinToString(" ")} ${d.category.label} ${d.file?.originalName.orEmpty()} ${d.ocrText}").let { h -> q.all { h.contains(it) } }
        }
    }
}

fun Document.isExpiringSoon(now: Long = System.currentTimeMillis()): Boolean = expiresAt?.let { it - now < 60L * 86_400_000 } == true

class DocumentsViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    private val filter = MutableStateFlow<DocFilter>(DocFilter.All)
    private val query = MutableStateFlow("")
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    private val _opened = MutableStateFlow<Long?>(null)
    /** Documento recién creado (escaneo/importación) que la pantalla debe abrir. */
    val opened = _opened.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    val ui: StateFlow<DocumentsUi> = combine(data.documents.observeDocuments(), filter, query) { docs, f, q -> DocumentsUi(docs, f, q, true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DocumentsUi())

    fun setFilter(f: DocFilter) { filter.value = f }
    fun setQuery(q: String) { query.value = q }
    fun consumeMessage() { _message.value = null }
    fun consumeOpened() { _opened.value = null }
    fun showMessage(m: String) { _message.value = m }

    private val stamp = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.forLanguageTag("es-ES"))

    fun importScan(pdf: Uri?, pages: List<Uri>) = viewModelScope.launch {
        _busy.value = true
        runCatching {
            val title = "Escaneo " + stamp.format(LocalDateTime.now())
            val ids = if (pdf != null) {
                listOf(data.documents.createFromFile(data.files.import(pdf).file, title, DocumentCategory.OTHER, kind = DocumentKind.SCAN))
            } else pages.mapIndexed { i, p ->
                data.documents.createFromFile(data.files.import(p).file, if (pages.size > 1) "$title (${i + 1})" else title, DocumentCategory.OTHER, kind = DocumentKind.SCAN)
            }
            ids.firstOrNull()?.let { _opened.value = it }
        }.onFailure { _message.value = "No se pudo guardar el escaneo" }
        _busy.value = false
    }

    fun importFiles(uris: List<Uri>) = viewModelScope.launch {
        _busy.value = true
        var dup = 0; var ok = 0; var lastId: Long? = null
        for (u in uris) {
            runCatching {
                val r = data.files.import(u)
                val existing = if (r.duplicate) data.documents.findByFile(r.file.id) else null
                if (existing != null) { dup++; lastId = existing.id }
                else { lastId = data.documents.createFromFile(r.file, "", DocumentCategory.OTHER); ok++ }
            }
        }
        _busy.value = false
        _message.value = buildString {
            if (ok > 0) append(if (ok == 1) "Archivo guardado" else "$ok archivos guardados")
            if (dup > 0) { if (isNotEmpty()) append(" · "); append(if (dup == 1) "1 ya existía" else "$dup ya existían") }
            if (isEmpty()) append("No se pudo importar")
        }
        if (uris.size == 1) lastId?.let { _opened.value = it }
    }

    fun saveLink(url: String, title: String) = viewModelScope.launch {
        val u = url.trim().let { if (!it.contains("://")) "https://$it" else it }
        _opened.value = data.documents.createLink(u, title)
    }

    /** Toda lectura pasa al historial de códigos (Herramientas › Lector QR), si el usuario no lo ha desactivado. */
    fun recordQr(r: QrResult) = viewModelScope.launch {
        runCatching { data.qrHistory.record(r.raw, r.kind.name, r.format, com.allthis.core.data.model.QrSource.SCAN) }
    }

    fun saveQr(r: QrResult) = viewModelScope.launch {
        val url = r.safeUrl
        if (url != null) { data.documents.createLink(url, "", DocumentCategory.LINKS); _message.value = "Enlace guardado en Archivos" }
        else { data.inbox.capture(r.raw, split = false); _message.value = "Texto del código guardado en tu bandeja" }
    }
}

class DocumentDetailViewModel(val id: Long, private val data: AllThisData = AllThisData.get) : ViewModel() {
    val doc: StateFlow<Document?> = data.documents.observe(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    private val _deleted = MutableStateFlow(false)
    val deleted = _deleted.asStateFlow()
    fun consumeMessage() { _message.value = null }

    /** Archivo legible para vista previa/compartir. En la bóveda es una copia descifrada temporal. */
    private val _plain = MutableStateFlow<java.io.File?>(null)
    val plain = _plain.asStateFlow()
    private var plainFor: Long? = null

    /** La pantalla lo llama cuando el documento se puede mostrar (fuera de la bóveda o ya desbloqueada). */
    fun preparePlain(d: Document) {
        val f = d.file ?: run { release(); return }
        if (plainFor == f.id && _plain.value != null) return
        viewModelScope.launch {
            release()
            plainFor = f.id
            _plain.value = runCatching { data.files.plainFile(f) }.getOrNull()
        }
    }

    private fun release() { data.files.releasePlain(_plain.value); _plain.value = null; plainFor = null }

    override fun onCleared() { release() }

    fun moveToVault() = viewModelScope.launch {
        runCatching { data.documents.moveToVault(id) }
            .onSuccess { release(); _message.value = "Movido a la bóveda: cifrado y fuera del buscador" }
            .onFailure { _message.value = "No se pudo mover a la bóveda" }
    }

    fun removeFromVault() = viewModelScope.launch {
        runCatching { data.documents.removeFromVault(id) }
            .onSuccess { release(); _message.value = "Sacado de la bóveda" }
            .onFailure { _message.value = "No se pudo sacar de la bóveda" }
    }

    fun update(transform: (Document) -> Document) = viewModelScope.launch { doc.value?.let { data.documents.save(transform(it)) } }
    fun setFavorite(v: Boolean) = viewModelScope.launch { data.documents.setFavorite(id, v) }
    fun markOrganized() = viewModelScope.launch { data.documents.setInbox(id, false); _message.value = "Organizado" }
    fun retryOcr() = viewModelScope.launch { data.documents.retryOcr(id); _message.value = "Leyendo el texto en segundo plano…" }
    fun delete() = viewModelScope.launch { data.documents.delete(id); _deleted.value = true }

    fun setExpiry(day: java.time.LocalDate?, remindDays: Int?) = update {
        it.copy(expiresAt = day?.atStartOfDay(ZoneId.systemDefault())?.toInstant()?.toEpochMilli(), remindDaysBefore = if (day == null) null else remindDays)
    }

    fun expiryDay(d: Document) = d.expiresAt?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }

    fun exportTo(out: OutputStream?) = viewModelScope.launch {
        val f = doc.value?.file ?: return@launch
        runCatching {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                out!!.use { o -> data.files.openPlain(f).use { it.copyTo(o, 64 * 1024) } }
            }
        }.onSuccess { _message.value = "Exportado" }.onFailure { _message.value = "No se pudo exportar" }
    }
}


class VaultViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    val docs: StateFlow<List<Document>?> = data.documents.observeVault().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
