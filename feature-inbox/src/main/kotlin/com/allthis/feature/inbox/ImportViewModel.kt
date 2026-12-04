package com.allthis.feature.inbox

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.common.text.CaptureClassifier
import com.allthis.core.data.AllThisData
import com.allthis.core.data.files.FileStore
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.DocumentCategory
import com.allthis.core.data.model.StoredFile
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.model.TaskKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId

sealed interface ImportState {
    data class Copying(val copied: Long, val total: Long?) : ImportState
    data class Ready(val file: StoredFile, val duplicateOf: String?) : ImportState
    data class Failed(val reason: String) : ImportState
}

data class ImportEntry(val key: Int, val name: String, val mime: String, val title: String, val state: ImportState)

data class ImportForm(
    val entries: List<ImportEntry> = emptyList(),
    val text: String = "",
    val url: String? = null,
    val category: DocumentCategory = DocumentCategory.OTHER,
    val description: String = "",
    val tags: String = "",
    val toInbox: Boolean = true,
    val reminder: LocalDateTime? = null,
    val linkedEventId: Long? = null,
    val saving: Boolean = false,
    val done: Boolean = false,
    val error: String? = null,
) {
    val copying get() = entries.any { it.state is ImportState.Copying }
    val readyCount get() = entries.count { it.state is ImportState.Ready }
    val canSave get() = !saving && !copying && (readyCount > 0 || text.isNotBlank() || url != null)
}

/**
 * Importación rápida desde el menú Compartir de Android.
 * Los archivos se copian en cuanto se abre la pantalla (mientras el permiso temporal del URI es válido),
 * por bloques y con SHA-256; si el usuario cancela, se eliminan las copias nuevas que nadie usa.
 */
class ImportViewModel(
    uris: List<Uri>, sharedText: String?, subject: String?,
    private val data: AllThisData = AllThisData.get,
) : ViewModel() {
    private val _form = MutableStateFlow(ImportForm())
    val form: StateFlow<ImportForm> = _form.asStateFlow()
    private val newlyStored = mutableSetOf<Long>()

    val events: StateFlow<List<CountdownEvent>> = data.events.observeEvents().map { l -> l.filter { it.status == com.allthis.core.data.model.EventStatus.ACTIVE } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        val text = listOfNotNull(subject?.takeIf { it.isNotBlank() && sharedText?.contains(it) != true }, sharedText).joinToString("\n").trim()
        val url = if (text.isNotEmpty()) CaptureClassifier.classify(text, LocalDateTime.now()).url else null
        val entries = uris.mapIndexed { i, u ->
            val info = runCatching { data.files.describe(u) }.getOrNull()
            ImportEntry(i, info?.name ?: "archivo", info?.mime ?: "application/octet-stream", FileStore.titleFromName(info?.name ?: "Archivo"), ImportState.Copying(0, info?.size))
        }
        val cat = guessCategory(entries.map { it.mime }, url != null)
        _form.value = ImportForm(entries = entries, text = text, url = url, category = cat)
        uris.forEachIndexed { i, u -> copy(i, u) }
    }

    private fun guessCategory(mimes: List<String>, isLink: Boolean) = when {
        mimes.isEmpty() && isLink -> DocumentCategory.LINKS
        mimes.isNotEmpty() && mimes.all { it.startsWith("image/") } -> DocumentCategory.PHOTOS
        else -> DocumentCategory.OTHER
    }

    private fun copy(index: Int, uri: Uri) = viewModelScope.launch {
        try {
            val r = data.files.import(uri) { c, t -> setState(index, ImportState.Copying(c, t)) }
            if (!r.duplicate) newlyStored += r.file.id
            val dupTitle = if (r.duplicate) data.documents.findByFile(r.file.id)?.title else null
            setState(index, ImportState.Ready(r.file, dupTitle))
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            setState(index, ImportState.Failed(if (t is SecurityException) "Sin permiso para leer el archivo" else "No se pudo copiar el archivo"))
        }
    }

    private fun setState(index: Int, s: ImportState) = _form.update { f -> f.copy(entries = f.entries.map { if (it.key == index) it.copy(state = s) else it }) }

    fun setTitle(key: Int, t: String) = _form.update { f -> f.copy(entries = f.entries.map { if (it.key == key) it.copy(title = t) else it }) }
    fun remove(key: Int) = _form.update { f -> f.copy(entries = f.entries.filterNot { it.key == key }) }
    fun setText(t: String) = _form.update { it.copy(text = t) }
    fun setCategory(c: DocumentCategory) = _form.update { it.copy(category = c) }
    fun setDescription(t: String) = _form.update { it.copy(description = t) }
    fun setTags(t: String) = _form.update { it.copy(tags = t) }
    fun setToInbox(v: Boolean) = _form.update { it.copy(toInbox = v) }
    fun setReminder(v: LocalDateTime?) = _form.update { it.copy(reminder = v) }
    fun setLinkedEvent(id: Long?) = _form.update { it.copy(linkedEventId = id) }

    fun save() = viewModelScope.launch {
        val f = _form.value
        if (!f.canSave) return@launch
        _form.update { it.copy(saving = true) }
        runCatching {
            val tags = f.tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            val savedTitles = mutableListOf<String>()
            for (e in f.entries) {
                val st = e.state as? ImportState.Ready ?: continue
                val id = data.documents.createFromFile(st.file, e.title, f.category, f.description, tags, inInbox = f.toInbox)
                if (f.linkedEventId != null) data.documents.get(id)?.let { data.documents.save(it.copy(linkedEventId = f.linkedEventId)) }
                newlyStored -= st.file.id
                savedTitles += e.title
            }
            if (f.entries.isEmpty() && f.url != null) {
                val title = f.text.replace(f.url, "").trim().lineSequence().firstOrNull().orEmpty().take(80)
                data.documents.createLink(f.url, title, f.category.takeIf { it != DocumentCategory.OTHER } ?: DocumentCategory.LINKS, f.description, inInbox = f.toInbox)
                savedTitles += title.ifEmpty { f.url }
            } else if (f.text.isNotBlank()) {
                data.inbox.capture(f.text, split = false)
            }
            f.reminder?.let { r ->
                data.tasks.save(TaskItem(
                    title = "Revisar: " + (savedTitles.firstOrNull() ?: f.text.take(60)) + if (savedTitles.size > 1) " y ${savedTitles.size - 1} más" else "",
                    kind = TaskKind.REMINDER, dueAt = r.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), hasTime = true, notify = true,
                ))
            }
        }.onSuccess { _form.update { it.copy(saving = false, done = true) } }
            .onFailure { _form.update { it.copy(saving = false, error = "No se pudo guardar. Inténtalo de nuevo.") } }
    }

    /**
     * Al cerrar sin guardar (cancelar, atrás o salir): elimina las copias nuevas que no llegaron a guardarse.
     * Se ejecuta fuera de viewModelScope para que termine aunque la pantalla ya se haya cerrado.
     */
    override fun onCleared() {
        val orphans = newlyStored.toList()
        newlyStored.clear()
        if (orphans.isNotEmpty()) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
                orphans.forEach { runCatching { data.files.deleteIfUnreferenced(it) } }
            }
        }
    }
}
