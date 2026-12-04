package com.allthis.core.ai

import com.allthis.core.common.text.CaptureType
import com.allthis.core.data.AllThisData
import com.allthis.core.data.repository.SearchCategory
import com.allthis.core.data.repository.SearchHit
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class AskResult(val answer: String, val sources: List<SearchHit>, val usedModel: Boolean)

/**
 * Nodo NODE-AI. Funciones de IA sobre los datos del usuario, siempre en el propio móvil.
 * - Organizar: el modelo separa y titula; las fechas las calcula la lógica convencional; el usuario confirma antes de guardar.
 * - Preguntar: el buscador local elige los datos (respetando los módulos bloqueados) y el modelo solo redacta con ellos.
 * - Mi día: la lista la hace la app; el modelo solo la resume.
 * Los registros de diagnóstico guardan contadores y tiempos, nunca textos.
 */
class AiAssistant(
    private val data: AllThisData,
    private val llm: suspend () -> LocalLlm,
    private val now: () -> LocalDateTime = { LocalDateTime.now() },
) {
    suspend fun organize(text: String): List<OrganizedItem> {
        if (text.isBlank()) return emptyList()
        val t0 = System.currentTimeMillis()
        val raw = llm().generate(AiText.ORGANIZE_SYSTEM, "Texto: ${text.trim()}", 768)
        val items = AiText.parseOrganize(raw, text, now())
        data.diagnostics.log("NODE-AI", "INFO", "organize items=${items.size} ai=${items.count { it.fromAi }} ms=${System.currentTimeMillis() - t0}")
        return items
    }

    /** Guarda lo que el usuario ha confirmado. El texto original queda en la bandeja como «organizado». */
    suspend fun save(items: List<OrganizedItem>): Int {
        var saved = 0
        for (item in items) {
            val id = data.inbox.capture(item.source, split = false).firstOrNull() ?: continue
            when (item.type) {
                CaptureType.TASK -> data.inbox.toTask(id, item.title, item.due, item.hasTime, notify = item.due != null && item.hasTime)
                CaptureType.NOTE -> data.inbox.toNote(id, item.title)
                CaptureType.LINK -> data.inbox.toLink(id, item.url ?: item.source, item.title)
            }
            saved++
        }
        data.diagnostics.log("NODE-AI", "INFO", "organize saved=$saved")
        return saved
    }

    /** [locked]: módulos protegidos sin desbloquear; sus datos no se buscan ni se pasan al modelo. */
    suspend fun ask(question: String, locked: Set<String>): AskResult {
        val sources = findSources(question, locked)
        if (sources.isEmpty()) return AskResult("No he encontrado nada relacionado en tus datos.", emptyList(), usedModel = false)
        val facts = sources.map { h -> "[${h.category.label}] ${h.title}" + if (h.subtitle.isNotBlank()) " — ${h.subtitle}" else "" }
        val t0 = System.currentTimeMillis()
        val answer = AiText.clean(llm().generate(AiText.ASK_SYSTEM, AiText.askPrompt(question, facts), 384)).ifBlank { AiText.NOT_FOUND }
        data.diagnostics.log("NODE-AI", "INFO", "ask sources=${sources.size} ms=${System.currentTimeMillis() - t0}")
        return AskResult(answer, sources, usedModel = true)
    }

    internal suspend fun findSources(question: String, locked: Set<String>, max: Int = 12): List<SearchHit> {
        val score = LinkedHashMap<Pair<SearchCategory, Long>, Pair<SearchHit, Int>>()
        fun add(hits: Collection<SearchHit>, weight: Int) = hits.forEach { h ->
            val k = h.category to h.id
            score[k] = h to ((score[k]?.second ?: 0) + weight)
        }
        // La pregunta entera (entiende meses y años) y cada palabra clave por separado.
        add(data.search.search(question, locked = locked).groups.values.flatten(), 2)
        AiText.keywords(question).forEach { add(data.search.search(it, locked = locked).groups.values.flatten(), 1) }
        return score.values.sortedByDescending { it.second }.map { it.first }.take(max)
    }

    /** Lista del día hecha por la app (sin IA): tareas vencidas y de hoy, y cuentas atrás de los próximos 7 días. */
    suspend fun dayLines(): List<String> {
        val zone = ZoneId.systemDefault()
        val n = now()
        val startToday = n.toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        val endToday = n.toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val week = n.toLocalDate().plusDays(8).atStartOfDay(zone).toInstant().toEpochMilli()
        val hm = DateTimeFormatter.ofPattern("HH:mm")
        fun local(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime()

        val tasks = data.tasks.observeTasks().first().filter { !it.done && it.dueAt != null && it.dueAt!! < endToday }.sortedBy { it.dueAt }
        val lines = mutableListOf<String>()
        tasks.forEach { t ->
            val d = local(t.dueAt!!)
            lines += when {
                t.dueAt!! < startToday -> "Pendiente desde el ${d.dayOfMonth}/${d.monthValue}: ${t.title}"
                t.hasTime -> "A las ${d.format(hm)}: ${t.title}"
                else -> "Hoy: ${t.title}"
            }
        }
        data.events.getActive().filter { it.targetAt in startToday until week }.sortedBy { it.targetAt }.forEach { e ->
            val days = java.time.temporal.ChronoUnit.DAYS.between(n.toLocalDate(), local(e.targetAt).toLocalDate())
            lines += when (days) {
                0L -> "Hoy es «${e.title}»"
                1L -> "Mañana: «${e.title}»"
                else -> "En $days días: «${e.title}»"
            }
        }
        return lines
    }

    suspend fun summarize(lines: List<String>): String? {
        if (lines.isEmpty()) return null
        return AiText.clean(llm().generate(AiText.DAY_SYSTEM, AiText.dayPrompt(lines), 256)).ifBlank { null }
    }
}
