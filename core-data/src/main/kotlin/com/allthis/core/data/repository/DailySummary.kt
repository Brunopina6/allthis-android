package com.allthis.core.data.repository

import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.FinTransaction
import com.allthis.core.data.model.TaskItem
import com.allthis.core.finance.Money
import com.allthis.core.finance.TxType
import com.allthis.core.organize.Errands
import com.allthis.core.organize.LastTimeState
import com.allthis.core.organize.Routines
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

enum class SummaryKind(val label: String) { MORNING("Resumen de la mañana"), EVENING("Resumen de la noche") }

/** Apartados del resumen. [module]: si está desactivado o protegido, el apartado no aparece. */
enum class SummarySection(val label: String, val module: String, val kinds: Set<SummaryKind>) {
    TASKS("Tareas y avisos de hoy", ModuleIds.REMINDERS, setOf(SummaryKind.MORNING)),
    EVENTS("Próximos acontecimientos", ModuleIds.COUNTDOWN, setOf(SummaryKind.MORNING)),
    ROUTINES("Rutinas de hoy", ModuleIds.ROUTINES, setOf(SummaryKind.MORNING, SummaryKind.EVENING)),
    ERRANDS("Gestiones", ModuleIds.ERRANDS, setOf(SummaryKind.MORNING)),
    LASTTIME("Ya toca", ModuleIds.LASTTIME, setOf(SummaryKind.MORNING)),
    SHOPPING("Compra", ModuleIds.SHOPPING, setOf(SummaryKind.MORNING)),
    DONE("Hecho hoy", ModuleIds.REMINDERS, setOf(SummaryKind.EVENING)),
    SPENT("Gastos de hoy", ModuleIds.FINANCES, setOf(SummaryKind.EVENING)),
    TOMORROW("Mañana", ModuleIds.REMINDERS, setOf(SummaryKind.EVENING)),
}

data class SummaryBlock(val section: SummarySection, val lines: List<String>)

/**
 * NODE-RES · Resumen diario hecho con reglas locales (sin IA ni red). Solo usa datos que existen en AllThis:
 * no inventa el tiempo, el correo ni el precio de la luz (llegarán cuando existan sus nodos).
 * [hidden]: módulos que no deben aparecer (desactivados o protegidos). Con un módulo dueño oculto, sus avisos tampoco salen.
 */
class DailySummaryBuilder(
    private val tasks: TaskRepository,
    private val events: EventRepository,
    private val routines: RoutineRepository,
    private val errands: ErrandRepository,
    private val lastTime: LastTimeRepository,
    private val shopping: ShoppingRepository,
    private val finance: FinanceRepository,
) {
    private val hm = DateTimeFormatter.ofPattern("HH:mm")

    suspend fun build(kind: SummaryKind, now: LocalDateTime, hidden: Set<String>, off: Set<String> = emptySet()): List<SummaryBlock> {
        val zone = ZoneId.systemDefault()
        val today = now.toLocalDate()
        fun ms(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
        fun local(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime()
        val visible = SummarySection.entries.filter { kind in it.kinds && it.module !in hidden && it.name !in off }
        // El aviso del ciclo menstrual nunca sale en el resumen (dato de salud sensible).
        val raw = if (visible.any { it.module == ModuleIds.REMINDERS }) tasks.allRaw().filter { (it.ownerModule == null || it.ownerModule !in hidden) && it.ownerModule != ModuleIds.CYCLE } else emptyList()
        // Los avisos de gestiones, «ya toca» y rutinas tienen su propio apartado: no se repiten como tareas.
        val plain = raw.filter { it.ownerModule !in OWN_SECTIONS }
        val blocks = mutableListOf<SummaryBlock>()
        for (s in visible) {
            val lines: List<String> = runCatching {
                when (s) {
                    SummarySection.TASKS -> plain.filter { !it.done && it.dueAt != null && it.dueAt < ms(today.plusDays(1)) }.sortedBy { it.dueAt }.map { t ->
                        val d = local(t.dueAt!!)
                        when {
                            d.toLocalDate().isBefore(today) -> "Pendiente desde el ${d.dayOfMonth}/${d.monthValue}: ${t.title}"
                            t.hasTime -> "${d.format(hm)} · ${t.title}"
                            else -> t.title
                        }
                    }.take(8)
                    SummarySection.EVENTS -> if (ModuleIds.CALENDAR in hidden) emptyList() else
                        events.getActive().filter { it.targetAt in ms(today) until ms(today.plusDays(8)) }.sortedBy { it.targetAt }.map { e -> eventLine(e, today, local(e.targetAt).toLocalDate()) }.take(6)
                    SummarySection.ROUTINES -> routines.all().filter { it.active && Routines.isDue(it.days, today) }.sortedBy { it.minute }.let { rs ->
                        if (kind == SummaryKind.MORNING) rs.map { "${it.timeText} · ${it.name}" + if (it.steps.isNotEmpty()) " (${it.steps.size} pasos)" else "" }
                        else {
                            val runs = routines.observeRuns(today).first()
                            rs.map { r -> (if (runs[r.id]?.completedAt != null) "✓ " else "Sin completar: ") + r.name }
                        }
                    }
                    SummarySection.ERRANDS -> errands.all().filter { it.status.open }.mapNotNull { e ->
                        val dl = e.deadline?.let { ChronoUnit.DAYS.between(today, it) }
                        when {
                            dl != null && dl < 0 -> "Plazo vencido: ${e.title}"
                            dl != null && dl <= 7 -> "Plazo en $dl días: ${e.title}".replace("en 0 días", "hoy").replace("en 1 días", "mañana")
                            e.nextActionDate != null && !e.nextActionDate.isAfter(today) && e.nextAction.isNotBlank() -> "Hoy: ${e.nextAction} (${e.title})"
                            e.noResponseDate?.let { !it.isAfter(today) } == true -> "Sin respuesta: ${e.title}"
                            else -> null
                        }
                    }.take(6)
                    SummarySection.LASTTIME -> lastTime.items().filter { !it.archived && it.state(today) == LastTimeState.DUE }.map { "${it.title} (última: ${it.lastDone?.let { d -> "${d.dayOfMonth}/${d.monthValue}" } ?: "nunca"})" }.take(6)
                    SummarySection.SHOPPING -> shopping.pendingCount().let { n -> if (n == 0) emptyList() else listOf(if (n == 1) "1 cosa en la lista de la compra" else "$n cosas en la lista de la compra") }
                    SummarySection.DONE -> raw.filter { it.done && it.doneAt != null && it.doneAt >= ms(today) }.let { d ->
                        if (d.isEmpty()) emptyList() else listOf("${d.size} completada${if (d.size == 1) "" else "s"}") + d.take(5).map { "✓ ${it.title}" }
                    }
                    SummarySection.SPENT -> spentToday(finance.observeTransactions().first(), ms(today), ms(today.plusDays(1)))
                    SummarySection.TOMORROW -> {
                        val t = today.plusDays(1)
                        val ts = plain.filter { !it.done && it.dueAt != null && it.dueAt in ms(t) until ms(t.plusDays(1)) }.sortedBy { it.dueAt }
                            .map { if (it.hasTime) "${local(it.dueAt!!).format(hm)} · ${it.title}" else it.title }
                        val ev = if (ModuleIds.COUNTDOWN in hidden || ModuleIds.CALENDAR in hidden) emptyList() else
                            events.getActive().filter { it.targetAt in ms(t) until ms(t.plusDays(1)) }.map { "Es «${it.title}»" }
                        (ev + ts).take(8)
                    }
                }
            }.getOrDefault(emptyList())
            if (lines.isNotEmpty()) blocks += SummaryBlock(s, lines)
        }
        return blocks
    }

    private fun eventLine(e: CountdownEvent, today: LocalDate, day: LocalDate): String = when (val n = ChronoUnit.DAYS.between(today, day)) {
        0L -> "Hoy: «${e.title}»"
        1L -> "Mañana: «${e.title}»"
        else -> "En $n días: «${e.title}»"
    }

    private fun spentToday(txs: List<FinTransaction>, from: Long, to: Long): List<String> {
        val today = txs.filter { it.occurredAt in from until to && it.status.counts && it.type == TxType.EXPENSE && it.duplicateOfId == null }
        if (today.isEmpty()) return emptyList()
        return listOf("${Money.format(today.sumOf { it.amountCents })} en ${today.size} movimiento${if (today.size == 1) "" else "s"}")
    }

    companion object {
        private val OWN_SECTIONS = setOf(ModuleIds.ERRANDS, ModuleIds.LASTTIME, ModuleIds.ROUTINES, ModuleIds.TIMERS)

        /** Texto corto para la notificación: el primer elemento de cada apartado. */
        fun short(blocks: List<SummaryBlock>): String =
            if (blocks.isEmpty()) "Nada destacado. ¡Buen día!" else blocks.joinToString(" · ") { b -> b.lines.first() + if (b.lines.size > 1) " (+${b.lines.size - 1})" else "" }

        fun long(blocks: List<SummaryBlock>): String = blocks.joinToString("\n") { b -> b.section.label + ": " + b.lines.joinToString("; ") }
    }
}
