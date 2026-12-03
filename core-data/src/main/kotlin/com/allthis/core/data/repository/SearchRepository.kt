package com.allthis.core.data.repository

import com.allthis.core.common.text.TextNormalizer
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.Note
import com.allthis.core.data.model.TaskItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Instant
import java.time.ZoneId

enum class SearchCategory(val label: String) { EVENTS("Cuentas atrás y eventos"), TASKS("Tareas y recordatorios"), NOTES("Notas") }

data class SearchHit(val category: SearchCategory, val id: Long, val title: String, val subtitle: String, val colorKey: String?)

/**
 * Nodo NODE-SRC. Buscador universal 100 % local y sin IA.
 * Normaliza acentos/mayúsculas, exige todos los términos e interpreta meses y años
 * («cumpleaños febrero», «2027»).
 */
class SearchRepository(
    private val events: EventRepository,
    private val tasks: TaskRepository,
    private val notes: NoteRepository,
) {
    private val months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")

    data class ParsedQuery(val terms: List<String>, val month: Int?, val year: Int?)

    fun parse(query: String): ParsedQuery {
        var month: Int? = null
        var year: Int? = null
        val terms = mutableListOf<String>()
        for (t in TextNormalizer.tokens(query)) {
            val m = months.indexOfFirst { it == t || (t.length >= 3 && it.startsWith(t) && t != "mar" && t != "ma") }
            when {
                m >= 0 && month == null && t.length >= 4 -> month = m + 1
                t.length == 4 && t.all { it.isDigit() } && t.toInt() in 1900..2200 -> year = t.toInt()
                t in setOf("de", "del", "la", "el", "los", "las", "en") -> Unit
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

    private fun textMatches(text: String, q: ParsedQuery): Boolean {
        val h = TextNormalizer.normalize(text)
        return q.terms.all { h.contains(it) }
    }

    fun search(query: String): Flow<Map<SearchCategory, List<SearchHit>>> =
        combine(events.observeEvents(), tasks.observeTasks(), notes.observeNotes()) { ev, ts, ns ->
            searchIn(query, ev, ts, ns)
        }

    fun searchIn(query: String, ev: List<CountdownEvent>, ts: List<TaskItem>, ns: List<Note>): Map<SearchCategory, List<SearchHit>> {
        val q = parse(query)
        if (q.terms.isEmpty() && q.month == null && q.year == null) return emptyMap()
        val out = linkedMapOf<SearchCategory, List<SearchHit>>()
        ev.filter { textMatches("${it.title} ${it.description} ${it.category}", q) && dateMatches(it.targetAt, q) }
            .map { SearchHit(SearchCategory.EVENTS, it.id, it.title, it.category.ifBlank { it.description }, it.colorKey) }
            .takeIf { it.isNotEmpty() }?.let { out[SearchCategory.EVENTS] = it }
        ts.filter { textMatches("${it.title} ${it.notes}", q) && dateMatches(it.dueAt, q) }
            .map { SearchHit(SearchCategory.TASKS, it.id, it.title, if (it.done) "Completada" else "Pendiente", null) }
            .takeIf { it.isNotEmpty() }?.let { out[SearchCategory.TASKS] = it }
        ns.filter { textMatches("${it.title} ${it.body} ${it.tags.joinToString(" ")}", q) && dateMatches(it.updatedAt, q) }
            .map { SearchHit(SearchCategory.NOTES, it.id, it.title.ifBlank { "Nota sin título" }, it.body.take(80), it.colorKey) }
            .takeIf { it.isNotEmpty() }?.let { out[SearchCategory.NOTES] = it }
        return out
    }
}
