package com.allthis.core.data.repository

import com.allthis.core.common.text.Fuzzy
import com.allthis.core.common.text.TextNormalizer
import com.allthis.core.data.Clock
import com.allthis.core.data.model.InboxStatus
import com.allthis.core.database.dao.SearchDao
import com.allthis.core.database.entity.SearchHistoryEntity
import com.allthis.core.database.entity.SearchIndexEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

enum class SearchCategory(val label: String) {
    EVENTS("Cuentas atrás y eventos"), TASKS("Tareas y recordatorios"), NOTES("Notas"),
    DOCUMENTS("Documentos y archivos"), INBOX("Bandeja de entrada"),
}

data class SearchHit(val category: SearchCategory, val id: Long, val title: String, val subtitle: String, val colorKey: String?)

data class SearchResults(
    val groups: Map<SearchCategory, List<SearchHit>>,
    /** Consulta corregida cuando no hubo resultados exactos («¿Quisiste decir…?»). */
    val correctedQuery: String? = null,
) {
    val isEmpty get() = groups.isEmpty()
    val total get() = groups.values.sumOf { it.size }
    companion object { val Empty = SearchResults(emptyMap()) }
}

/**
 * Nodo NODE-SRC. Buscador universal 100 % local, sin IA y sin Internet.
 * Índice FTS4 propio (tabla search_index) que se reconstruye por tipo cada vez que cambian los datos.
 * Normaliza acentos, interpreta meses/años, autocompleta por prefijo y tolera errores de escritura.
 */
class SearchRepository(
    private val dao: SearchDao,
    private val clock: Clock,
) {
    private val _indexVersion = kotlinx.coroutines.flow.MutableStateFlow(0L)
    /** Cambia cada vez que se actualiza el índice: las búsquedas abiertas se recalculan solas. */
    val indexVersion: kotlinx.coroutines.flow.StateFlow<Long> = _indexVersion
    internal fun onIndexed() { _indexVersion.value = _indexVersion.value + 1 }

    private val months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    private val stop = setOf("de", "del", "la", "el", "los", "las", "en", "y", "a", "un", "una", "mi", "mis")

    data class ParsedQuery(val terms: List<String>, val month: Int?, val year: Int?)

    fun parse(query: String): ParsedQuery {
        var month: Int? = null
        var year: Int? = null
        val terms = mutableListOf<String>()
        for (t in TextNormalizer.words(query)) {
            val m = months.indexOf(t).takeIf { it >= 0 } ?: months.indexOfFirst { t.length >= 4 && it.startsWith(t) }
            when {
                m >= 0 && month == null -> month = m + 1
                t.length == 4 && t.all { it.isDigit() } && t.toInt() in 1900..2200 -> year = t.toInt()
                t in stop -> Unit
                else -> terms += t
            }
        }
        return ParsedQuery(terms, month, year)
    }

    private fun dateMatches(epoch: Long?, q: ParsedQuery): Boolean {
        if (q.month == null && q.year == null) return true
        if (epoch == null) return false
        val d = Instant.ofEpochMilli(epoch).atZone(ZoneId.systemDefault()).toLocalDate()
        return (q.month == null || d.monthValue == q.month) && (q.year == null || d.year == q.year)
    }

    suspend fun search(query: String, only: SearchCategory? = null): SearchResults {
        val q = parse(query)
        if (q.terms.isEmpty() && q.month == null && q.year == null) return SearchResults.Empty
        var rows = find(q)
        var corrected: String? = null
        if (rows.isEmpty() && q.terms.isNotEmpty()) {
            // Tolerancia a errores: corrige cada término con el vocabulario del propio índice.
            val vocab = dao.all().asSequence().flatMap { TextNormalizer.words(it.content).asSequence() }.filter { it.length >= 3 }.toHashSet()
            val fixed = q.terms.map { t -> if (vocab.any { it.startsWith(t) }) t else Fuzzy.correct(t, vocab) ?: t }
            if (fixed != q.terms) {
                val q2 = q.copy(terms = fixed)
                rows = find(q2)
                if (rows.isNotEmpty()) corrected = (fixed + listOfNotNull(q.month?.let { months[it - 1] }, q.year?.toString())).joinToString(" ")
            }
        }
        val first = q.terms.firstOrNull()
        val groups = rows
            .filter { only == null || it.category() == only }
            .sortedWith(compareByDescending<SearchIndexEntity> { first != null && TextNormalizer.normalize(it.title).startsWith(first) }
                .thenByDescending { r -> q.terms.count { TextNormalizer.normalize(r.title).contains(it) } }
                .thenByDescending { it.dateAt ?: 0 })
            .groupBy { it.category() }
            .mapValues { (_, l) -> l.map { SearchHit(it.category(), it.refId, it.title, it.subtitle, it.colorKey) } }
            .toSortedMap(compareBy { it.ordinal })
        return SearchResults(LinkedHashMap(groups), corrected)
    }

    private suspend fun find(q: ParsedQuery): List<SearchIndexEntity> {
        val base = if (q.terms.isEmpty()) dao.all() else dao.match(q.terms.joinToString(" ") { "$it*" })
        return base.filter { dateMatches(it.dateAt, q) }
    }

    /** Autocompletado: palabras del índice que empiezan por el último término escrito. */
    suspend fun suggestions(prefix: String, limit: Int = 6): List<String> {
        val words = TextNormalizer.words(prefix)
        val last = words.lastOrNull()?.takeIf { it.length >= 2 } ?: return emptyList()
        val head = words.dropLast(1).joinToString(" ")
        return dao.match("$last*").asSequence()
            .flatMap { TextNormalizer.words(it.title).asSequence() }
            .filter { it.startsWith(last) && it != last }
            .distinct().take(limit)
            .map { if (head.isEmpty()) it else "$head $it" }.toList()
    }

    fun observeHistory(): Flow<List<String>> = dao.observeHistory().map { l -> l.map { it.query } }
    suspend fun remember(query: String) { query.trim().takeIf { it.length >= 2 }?.let { dao.saveHistory(SearchHistoryEntity(it, clock.now())) } }
    suspend fun forget(query: String) = dao.deleteHistory(query)
    suspend fun clearHistory() = dao.clearHistory()

    private fun SearchIndexEntity.category() = SearchCategory.valueOf(type)
}

/** Mantiene el índice al día: cada vez que un tipo de dato cambia, se reconstruye su parte del índice. */
class SearchIndexer(
    private val dao: SearchDao,
    private val search: SearchRepository,
    private val events: EventRepository,
    private val tasks: TaskRepository,
    private val notes: NoteRepository,
    private val documents: DocumentRepository,
    private val inbox: InboxRepository,
) {
    private suspend fun replace(type: String, rows: List<SearchIndexEntity>) { dao.replaceType(type, rows); search.onIndexed() }

    private fun text(vararg parts: String?) = TextNormalizer.words(parts.filterNotNull().joinToString(" ")).joinToString(" ")

    fun start(scope: CoroutineScope) {
        scope.launch {
            events.observeEvents().collect { l ->
                replace(SearchCategory.EVENTS.name, l.map {
                    SearchIndexEntity(type = SearchCategory.EVENTS.name, refId = it.id, title = it.title, subtitle = it.category.ifBlank { it.description.take(80) },
                        content = text(it.title, it.description, it.category), dateAt = it.targetAt, colorKey = it.colorKey)
                })
            }
        }
        scope.launch {
            tasks.observeTasks().collect { l ->
                replace(SearchCategory.TASKS.name, l.map {
                    SearchIndexEntity(type = SearchCategory.TASKS.name, refId = it.id, title = it.title, subtitle = if (it.done) "Completada" else "Pendiente",
                        content = text(it.title, it.notes), dateAt = it.dueAt ?: it.createdAt, colorKey = null)
                })
            }
        }
        scope.launch {
            notes.observeNotes().collect { l ->
                replace(SearchCategory.NOTES.name, l.map {
                    SearchIndexEntity(type = SearchCategory.NOTES.name, refId = it.id, title = it.title.ifBlank { "Nota sin título" }, subtitle = it.body.take(80),
                        content = text(it.title, it.body, it.folder, it.tags.joinToString(" ")), dateAt = it.updatedAt, colorKey = it.colorKey)
                })
            }
        }
        scope.launch {
            documents.observeDocuments().collect { l ->
                replace(SearchCategory.DOCUMENTS.name, l.map {
                    SearchIndexEntity(type = SearchCategory.DOCUMENTS.name, refId = it.id, title = it.title,
                        subtitle = listOfNotNull(it.category.label, it.file?.originalName ?: it.linkUrl).joinToString(" · "),
                        content = text(it.title, it.description, it.category.label, it.tags.joinToString(" "), it.file?.originalName, it.linkUrl, it.ocrText),
                        dateAt = it.createdAt, colorKey = null)
                })
            }
        }
        scope.launch {
            inbox.observeItems().collect { l ->
                replace(SearchCategory.INBOX.name, l.filter { it.status != InboxStatus.ORGANIZED }.map {
                    SearchIndexEntity(type = SearchCategory.INBOX.name, refId = it.id, title = it.text.take(80),
                        subtitle = if (it.status == InboxStatus.ARCHIVED) "Archivado" else "Pendiente de organizar",
                        content = text(it.text), dateAt = it.createdAt, colorKey = null)
                })
            }
        }
    }
}
