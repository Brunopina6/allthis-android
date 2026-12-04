package com.allthis.core.data.repository

import com.allthis.core.common.ics.Ics
import com.allthis.core.common.ics.IcsItem
import com.allthis.core.common.text.TextNormalizer
import com.allthis.core.data.Clock
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.EventStatus
import com.allthis.core.data.model.TaskItem
import kotlinx.coroutines.flow.first
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId

data class IcsImportReport(val events: Int, val tasks: Int, val duplicates: Int, val skipped: Int)

/** Importación/exportación de calendario estándar (.ics) — NODE-CAL. Evita duplicados por título + fecha. */
class IcsService(
    private val events: EventRepository,
    private val tasks: TaskRepository,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
) {
    suspend fun export(out: OutputStream): Int {
        val ev = events.observeEvents().first()
        val ts = tasks.observeTasks().first().filter { it.dueAt != null }
        val zone = ZoneId.systemDefault()
        val items = ev.map {
            IcsItem("event-${it.id}@allthis", it.title, it.description, it.anchor, it.zone, recurrence = it.recurrence)
        } + ts.map {
            val local = Instant.ofEpochMilli(it.dueAt!!).atZone(zone).toLocalDateTime()
            IcsItem("task-${it.id}@allthis", it.title, it.notes, local, zone, allDay = !it.hasTime, isTodo = true, completed = it.done)
        }
        out.bufferedWriter(Charsets.UTF_8).use { it.write(Ics.write(items, Instant.ofEpochMilli(clock.now()))) }
        diagnostics.log("NODE-CAL", "INFO", "ics export ${items.size} items")
        return items.size
    }

    suspend fun import(input: InputStream): IcsImportReport {
        val text = input.bufferedReader(Charsets.UTF_8).use { r ->
            val sb = StringBuilder()
            val buf = CharArray(8192)
            while (true) { val n = r.read(buf); if (n < 0) break; sb.append(buf, 0, n); require(sb.length < 20_000_000) { "Archivo demasiado grande" } }
            sb.toString()
        }
        val parsed = Ics.parse(text)
        val existingEvents = events.observeEvents().first().map { key(it.title, it.anchor.toString()) }.toMutableSet()
        val zone = ZoneId.systemDefault()
        val existingTasks = tasks.observeTasks().first().map { key(it.title, it.dueAt?.let { d -> Instant.ofEpochMilli(d).atZone(zone).toLocalDate().toString() }) }.toMutableSet()
        var ev = 0; var ts = 0; var dup = 0; var skipped = 0
        for (item in parsed) {
            runCatching {
                if (item.isTodo) {
                    val k = key(item.summary, item.start.atZone(item.zone).withZoneSameInstant(zone).toLocalDate().toString())
                    if (!existingTasks.add(k)) { dup++; return@runCatching }
                    tasks.save(TaskItem(title = item.summary, notes = item.description, dueAt = item.start.atZone(item.zone).toInstant().toEpochMilli(), hasTime = !item.allDay, done = item.completed))
                    ts++
                } else {
                    val start = if (item.allDay) item.start.withHour(9) else item.start
                    val local = start.atZone(item.zone).withZoneSameInstant(zone).toLocalDateTime()
                    val k = key(item.summary, local.toString())
                    if (!existingEvents.add(k)) { dup++; return@runCatching }
                    events.save(
                        CountdownEvent(title = item.summary, description = item.description, anchor = local, zone = zone,
                            recurrence = item.recurrence, startAt = clock.now(), category = "Importado", status = EventStatus.ACTIVE),
                        emptyList(),
                    )
                    ev++
                }
            }.onFailure { skipped++ }
        }
        diagnostics.log("NODE-CAL", "INFO", "ics import events=$ev tasks=$ts dup=$dup skipped=$skipped")
        return IcsImportReport(ev, ts, dup, skipped)
    }

    private fun key(title: String, date: String?) = TextNormalizer.normalize(title) + "|" + (date ?: "")
}
