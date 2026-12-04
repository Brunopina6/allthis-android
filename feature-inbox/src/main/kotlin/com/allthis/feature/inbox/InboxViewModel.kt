package com.allthis.feature.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.common.text.CaptureSplitter
import com.allthis.core.common.text.CaptureSuggestion
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.Document
import com.allthis.core.data.model.InboxItem
import com.allthis.core.data.model.InboxKind
import com.allthis.core.data.model.InboxStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDateTime

enum class InboxTab(val label: String) { PENDING("Pendientes"), ARCHIVED("Archivados"), ORGANIZED("Organizados") }

data class InboxUi(
    val items: List<InboxItem> = emptyList(),
    val pendingFiles: List<Document> = emptyList(),
    val loaded: Boolean = false,
) {
    fun of(tab: InboxTab) = items.filter {
        when (tab) {
            InboxTab.PENDING -> it.status == InboxStatus.PENDING
            InboxTab.ARCHIVED -> it.status == InboxStatus.ARCHIVED
            InboxTab.ORGANIZED -> it.status == InboxStatus.ORGANIZED
        }
    }
    val pendingCount get() = items.count { it.status == InboxStatus.PENDING } + pendingFiles.size
}

class InboxViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    val ui: StateFlow<InboxUi> = combine(data.inbox.observeItems(), data.documents.observeDocuments()) { items, docs ->
        InboxUi(items, docs.filter { it.inInbox }, true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InboxUi())

    private val _draft = MutableStateFlow("")
    val draft = _draft.asStateFlow()
    private val _split = MutableStateFlow(true)
    val split = _split.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    fun setDraft(t: String) { _draft.value = t }
    fun appendDictation(t: String) { _draft.value = listOf(_draft.value.trimEnd(), t.trim()).filter { it.isNotEmpty() }.joinToString("\n") }
    fun setSplit(v: Boolean) { _split.value = v }
    fun consumeMessage() { _message.value = null }

    fun previewCount(): Int = if (_split.value) CaptureSplitter.split(_draft.value).size else if (_draft.value.isBlank()) 0 else 1

    fun saveDraft(kind: InboxKind = InboxKind.TEXT) = viewModelScope.launch {
        val ids = data.inbox.capture(_draft.value, _split.value, kind)
        if (ids.isNotEmpty()) {
            _draft.value = ""
            _message.value = if (ids.size == 1) "Guardado en tu bandeja" else "${ids.size} asuntos guardados en tu bandeja"
        }
    }

    fun suggest(item: InboxItem): CaptureSuggestion = data.inbox.suggest(item.text)

    fun toTask(item: InboxItem, title: String, due: LocalDateTime?, hasTime: Boolean, notify: Boolean) = viewModelScope.launch {
        data.inbox.toTask(item.id, title, due, hasTime, notify); _message.value = "Convertido en tarea"
    }
    fun toNote(item: InboxItem, title: String) = viewModelScope.launch { data.inbox.toNote(item.id, title); _message.value = "Convertido en nota" }
    fun toLink(item: InboxItem, url: String) = viewModelScope.launch {
        data.inbox.toLink(item.id, url, item.text.replace(url, "").trim().take(60)); _message.value = "Enlace guardado en Archivos"
    }
    fun archive(item: InboxItem) = viewModelScope.launch { data.inbox.archive(item.id) }
    fun restore(item: InboxItem) = viewModelScope.launch { data.inbox.restore(item.id) }
    fun delete(item: InboxItem) = viewModelScope.launch { data.inbox.delete(item.id); _message.value = "Eliminado" }
    fun edit(item: InboxItem, text: String) = viewModelScope.launch { data.inbox.update(item.id, text) }
    fun fileOrganized(doc: Document) = viewModelScope.launch { data.documents.setInbox(doc.id, false); _message.value = "Movido a Archivos" }
}
