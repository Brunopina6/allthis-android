package com.allthis.core.data.repository

import com.allthis.core.common.text.CaptureClassifier
import com.allthis.core.common.text.CaptureSplitter
import com.allthis.core.common.text.CaptureSuggestion
import com.allthis.core.data.Clock
import com.allthis.core.data.model.InboxItem
import com.allthis.core.data.model.InboxKind
import com.allthis.core.data.model.InboxStatus
import com.allthis.core.data.model.Note
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.model.TaskKind
import com.allthis.core.data.model.toModel
import com.allthis.core.database.dao.InboxDao
import com.allthis.core.database.entity.InboxItemEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Nodo NODE-INB: bandeja de entrada y «Vaciar mi mente».
 * Captura sin IA; las sugerencias son reglas locales y el usuario decide siempre. Nunca borra nada automáticamente.
 */
class InboxRepository(
    private val dao: InboxDao,
    private val tasks: TaskRepository,
    private val notes: NoteRepository,
    private val documents: DocumentRepository,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
) {
    fun observeItems(): Flow<List<InboxItem>> = dao.observeAll().map { l -> l.map { it.toModel() } }
    suspend fun get(id: Long): InboxItem? = dao.get(id)?.toModel()

    fun suggest(text: String): CaptureSuggestion =
        CaptureClassifier.classify(text, Instant.ofEpochMilli(clock.now()).atZone(ZoneId.systemDefault()).toLocalDateTime())

    /** Guarda el texto como uno o varios asuntos (si [split]). Devuelve los ids creados. */
    suspend fun capture(text: String, split: Boolean, kind: InboxKind = InboxKind.TEXT): List<Long> {
        val parts = if (split) CaptureSplitter.split(text) else listOf(text.trim()).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return emptyList()
        val now = clock.now()
        val ids = dao.insertAll(parts.mapIndexed { i, p ->
            InboxItemEntity(text = p, kind = (if (suggest(p).url != null) InboxKind.LINK else kind).name, createdAt = now + i, updatedAt = now + i)
        })
        diagnostics.log("NODE-INB", "INFO", "captured ${ids.size} item(s)")
        return ids
    }

    suspend fun update(id: Long, text: String) { dao.get(id)?.let { dao.upsert(it.copy(text = text.trim(), updatedAt = clock.now())) } }

    suspend fun toTask(id: Long, title: String, due: LocalDateTime?, hasTime: Boolean, notify: Boolean): Long {
        val item = dao.get(id) ?: error("Elemento no encontrado")
        val taskId = tasks.save(TaskItem(
            title = title.trim().ifEmpty { item.text }, kind = if (notify) TaskKind.REMINDER else TaskKind.TASK,
            dueAt = due?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli(), hasTime = hasTime, notify = notify && due != null,
        ))
        dao.setStatus(id, InboxStatus.ORGANIZED.name, "TASK", taskId, clock.now())
        return taskId
    }

    suspend fun toNote(id: Long, title: String): Long {
        val item = dao.get(id) ?: error("Elemento no encontrado")
        val noteId = notes.save(Note(title = title.trim(), body = item.text))
        dao.setStatus(id, InboxStatus.ORGANIZED.name, "NOTE", noteId, clock.now())
        return noteId
    }

    suspend fun toLink(id: Long, url: String, title: String): Long {
        val docId = documents.createLink(url, title)
        dao.setStatus(id, InboxStatus.ORGANIZED.name, "DOCUMENT", docId, clock.now())
        return docId
    }

    suspend fun archive(id: Long) = dao.setStatus(id, InboxStatus.ARCHIVED.name, null, null, clock.now())
    suspend fun restore(id: Long) = dao.setStatus(id, InboxStatus.PENDING.name, null, null, clock.now())

    /** Solo por acción explícita del usuario. */
    suspend fun delete(id: Long) = dao.delete(id)
}
