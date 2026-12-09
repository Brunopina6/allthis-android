package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** Resumen de la mañana o de la noche (como en Android, `DailySummary.kt`). */
enum class SummaryKind(val label: String) { MORNING("Resumen de la mañana"), EVENING("Resumen de la noche") }

/** Apartados del resumen; cada uno se puede apagar en la pantalla del resumen ([AppData.summaryOff] guarda su nombre). */
enum class SummarySection(val label: String, val kinds: Set<SummaryKind>) {
    TASKS("Tareas de hoy", setOf(SummaryKind.MORNING)),
    EVENTS("Próximos acontecimientos", setOf(SummaryKind.MORNING)),
    ROUTINES("Rutinas de hoy", setOf(SummaryKind.MORNING, SummaryKind.EVENING)),
    ERRANDS("Gestiones", setOf(SummaryKind.MORNING)),
    LASTTIME("Ya toca", setOf(SummaryKind.MORNING)),
    SHOPPING("Compra", setOf(SummaryKind.MORNING)),
    DOCS("Documentos que caducan", setOf(SummaryKind.MORNING)),
    DONE("Hecho hoy", setOf(SummaryKind.EVENING)),
    SPENT("Gastos de hoy", setOf(SummaryKind.EVENING)),
    TOMORROW("Mañana", setOf(SummaryKind.EVENING)),
    /** Las horas más baratas del día (solo con «Precio de la luz» activado y los precios ya descargados). */
    LIGHT("Precio de la luz", setOf(SummaryKind.MORNING)),
}

data class SummaryBlock(val section: SummarySection, val lines: List<String>)

/**
 * Resumen diario hecho con reglas en el propio iPhone (sin IA ni red). Solo usa lo que ya está en AllThis.
 * Nunca incluye datos de salud: medicación, citas médicas, ciclo ni la ficha de emergencia ([sensitive]).
 */
object DailySummary {
    /** Tipos de registro con datos de salud: no salen nunca en el resumen ni en su aviso. */
    internal val sensitive = setOf("med", "appointment", "period", "cycleday", "emergency")

    fun build(d: AppData, kind: SummaryKind, today: LocalDate): List<SummaryBlock> {
        val off = d.summaryOff.toSet()
        val records = d.records.filterNot { it.kind in sensitive }
        val iso = today.toString()
        val tomorrow = today.plus(1, DateTimeUnit.DAY)
        val out = mutableListOf<SummaryBlock>()
        for (s in SummarySection.entries) {
            if (kind !in s.kinds || s.name in off) continue
            val lines: List<String> = when (s) {
                SummarySection.TASKS -> d.tasks.filter { !it.done && it.due != null && it.due <= iso }
                    .sortedWith(compareBy({ it.due }, { it.time ?: "99" })).map { t ->
                        when {
                            t.due!! < iso -> "Pendiente desde el ${Format.date(t.due)}: ${t.title}"
                            t.time != null -> "${t.time} · ${t.title}"
                            else -> t.title
                        }
                    }.take(8)
                SummarySection.EVENTS -> AgendaCalendar.items(d.copy(tasks = emptyList(), records = emptyList()), today, today.plus(7, DateTimeUnit.DAY))
                    .filter { it.kind == CalKind.EVENT || it.kind == CalKind.ENTRY }.distinctBy { it.kind to it.refId }
                    .map { i -> dayWord(today, i.date) + (i.time?.let { " a las $it" } ?: "") + ": «${i.title}»" }.take(6)
                SummarySection.ROUTINES -> records.filter { it.kind == "routine" && !it.done && RoutineDays.isDue(it, today) }.map { r ->
                    if (kind == SummaryKind.MORNING) r.title + r.note.lines().count { it.isNotBlank() }.let { n -> if (n > 0) " ($n paso${if (n == 1) "" else "s"})" else "" }
                    else (if (iso in r.history) "✓ " else "Sin completar: ") + r.title
                }.take(8)
                SummarySection.ERRANDS -> records.filter { it.kind == "errand" && !ErrandCalc.closed(it) }.sortedBy { ErrandCalc.rank(it) }.mapNotNull { r ->
                    val n = Days.until(r.date, today)
                    val nr = ErrandCalc.noResponseDay(r)
                    when {
                        n != null && n < 0 -> "Plazo vencido: ${r.title}"
                        n != null && n <= 7 -> "Plazo ${Days.inDays(n)}: ${r.title}"
                        nr != null && nr <= iso -> "Sin respuesta: ${r.title}"
                        else -> null
                    }
                }.take(6)
                SummarySection.LASTTIME -> records.filter { it.kind == "lasttime" && !it.done }.mapNotNull { r ->
                    val due = LastTimeEvery.next(r)?.toString() ?: return@mapNotNull null
                    if (due <= iso) "${r.title} (última: ${Format.date(r.date!!)})" else null
                }.take(6)
                SummarySection.SHOPPING -> d.shopping.count { !it.done }.let { n ->
                    if (n == 0) emptyList() else listOf(if (n == 1) "1 cosa en la lista de la compra" else "$n cosas en la lista de la compra")
                }
                SummarySection.DOCS -> DocExpiry.lines(d, today)
                SummarySection.DONE -> d.tasks.filter { it.done && it.doneAt != null && Format.dayOf(it.doneAt) == iso }.let { done ->
                    if (done.isEmpty()) emptyList() else listOf("${done.size} completada${if (done.size == 1) "" else "s"}") + done.take(5).map { "✓ ${it.title}" }
                }
                SummarySection.SPENT -> d.movements.filter { !it.income && it.date == iso }.let { m ->
                    if (m.isEmpty()) emptyList() else listOf("${Format.money(m.sumOf { it.cents })} en ${m.size} movimiento${if (m.size == 1) "" else "s"}")
                }
                SummarySection.TOMORROW -> {
                    val t = tomorrow.toString()
                    val agenda = AgendaCalendar.items(d.copy(tasks = emptyList(), records = emptyList()), tomorrow, tomorrow)
                        .filter { it.kind == CalKind.EVENT || it.kind == CalKind.ENTRY }
                        .map { i -> if (i.kind == CalKind.EVENT) "Es «${i.title}»" else "Cita: ${i.title}" + (i.time?.let { " a las $it" } ?: "") }
                    val tasks = d.tasks.filter { !it.done && it.due == t }.sortedBy { it.time ?: "99" }
                        .map { if (it.time != null) "${it.time} · ${it.title}" else it.title }
                    (agenda + tasks).take(8)
                }
                SummarySection.LIGHT -> if (!Electricity.active(d)) emptyList() else runCatching { Electricity.summaryLines(today) }.getOrDefault(emptyList())
            }
            if (lines.isNotEmpty()) out += SummaryBlock(s, lines)
        }
        return out
    }

    /** Texto corto para el aviso: lo primero de cada apartado. */
    fun short(blocks: List<SummaryBlock>): String =
        if (blocks.isEmpty()) "Nada destacado. ¡Buen día!" else blocks.joinToString(" · ") { b -> b.lines.first() + if (b.lines.size > 1) " (+${b.lines.size - 1})" else "" }

    /** Texto completo (para leerlo o compartirlo). */
    fun long(blocks: List<SummaryBlock>): String = blocks.joinToString("\n") { b -> b.section.label + ": " + b.lines.joinToString("; ") }

    private fun dayWord(today: LocalDate, day: LocalDate): String = when (val n = today.daysUntilSafe(day)) {
        0 -> "Hoy"
        1 -> "Mañana"
        else -> "En $n días"
    }

    private fun LocalDate.daysUntilSafe(other: LocalDate): Int = Days.until(other.toString(), this) ?: 0
}

/** Documentos ([AppData.docs]) que caducan en [WINDOW] días o menos, o que ya caducaron. */
object DocExpiry {
    internal const val WINDOW = 30
    /** Como mucho estas líneas; el resto se resume en «y N más». */
    internal const val MAX_LINES = 5

    fun soon(d: AppData, today: LocalDate): List<Pair<DocItem, Int>> =
        d.docs.mapNotNull { doc -> Days.until(doc.expires, today)?.takeIf { it <= WINDOW }?.let { doc to it } }.sortedBy { it.second }

    fun line(doc: DocItem, n: Int): String = when {
        n < 0 -> "Documento caducado: «${doc.title}» (el ${Format.date(doc.expires!!)})"
        else -> "Documento caduca ${Days.inDays(n)}: «${doc.title}»"
    }

    fun lines(d: AppData, today: LocalDate): List<String> {
        val all = soon(d, today)
        val shown = all.take(MAX_LINES).map { (doc, n) -> line(doc, n) }
        return if (all.size > MAX_LINES) shown + "Documentos: y ${all.size - MAX_LINES} más" else shown
    }
}
