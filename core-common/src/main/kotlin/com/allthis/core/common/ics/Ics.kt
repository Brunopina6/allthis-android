package com.allthis.core.common.ics

import com.allthis.core.common.time.Recurrence
import com.allthis.core.common.time.RecurrenceType
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Elemento de calendario intercambiable (RFC 5545). */
data class IcsItem(
    val uid: String,
    val summary: String,
    val description: String = "",
    /** Fecha/hora local en [zone]. */
    val start: LocalDateTime,
    val zone: ZoneId,
    val allDay: Boolean = false,
    val recurrence: Recurrence = Recurrence.None,
    /** true = VTODO (tarea), false = VEVENT. */
    val isTodo: Boolean = false,
    val completed: Boolean = false,
)

/** Escritura y lectura de iCalendar sin dependencias externas. */
object Ics {
    private val local = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private val dateOnly = DateTimeFormatter.ofPattern("yyyyMMdd")

    fun write(items: List<IcsItem>, now: Instant = Instant.now()): String {
        val sb = StringBuilder()
        fun line(s: String) { fold(s, sb) }
        line("BEGIN:VCALENDAR")
        line("VERSION:2.0")
        line("PRODID:-//AllThis//AllThis Android//ES")
        line("CALSCALE:GREGORIAN")
        val stamp = now.atOffset(ZoneOffset.UTC).format(local) + "Z"
        for (it in items) {
            val comp = if (it.isTodo) "VTODO" else "VEVENT"
            line("BEGIN:$comp")
            line("UID:${escape(it.uid)}")
            line("DTSTAMP:$stamp")
            line("SUMMARY:${escape(it.summary)}")
            if (it.description.isNotBlank()) line("DESCRIPTION:${escape(it.description)}")
            val prop = if (it.isTodo) "DUE" else "DTSTART"
            if (it.allDay) line("$prop;VALUE=DATE:${it.start.toLocalDate().format(dateOnly)}")
            else line("$prop;TZID=${it.zone.id}:${it.start.format(local)}")
            rrule(it.recurrence)?.let { r -> line("RRULE:$r") }
            if (it.isTodo) line("STATUS:${if (it.completed) "COMPLETED" else "NEEDS-ACTION"}")
            line("END:$comp")
        }
        line("END:VCALENDAR")
        return sb.toString()
    }

    private fun rrule(r: Recurrence): String? {
        val i = r.interval.coerceAtLeast(1)
        val freq = when (r.type) {
            RecurrenceType.NONE -> return null
            RecurrenceType.DAILY, RecurrenceType.CUSTOM_DAYS -> "DAILY"
            RecurrenceType.WEEKLY -> "WEEKLY"
            RecurrenceType.MONTHLY -> "MONTHLY"
            RecurrenceType.YEARLY -> "YEARLY"
        }
        return if (i > 1) "FREQ=$freq;INTERVAL=$i" else "FREQ=$freq"
    }

    /** Plegado de líneas a 75 octetos (RFC 5545 §3.1). */
    private fun fold(s: String, sb: StringBuilder) {
        val bytes = s.toByteArray(Charsets.UTF_8)
        if (bytes.size <= 75) { sb.append(s).append("\r\n"); return }
        var count = 0
        var first = true
        val cur = StringBuilder()
        for (ch in s) {
            val len = ch.toString().toByteArray(Charsets.UTF_8).size
            if (count + len > (if (first) 75 else 74)) {
                sb.append(if (first) "" else " ").append(cur).append("\r\n")
                cur.clear(); count = 0; first = false
            }
            cur.append(ch); count += len
        }
        sb.append(if (first) "" else " ").append(cur).append("\r\n")
    }

    private fun escape(s: String) = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r\n", "\\n").replace("\n", "\\n")
    private fun unescape(s: String) = s.replace("\\n", "\n").replace("\\N", "\n").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\")

    /** Lee VEVENT y VTODO. Ignora componentes no soportados sin fallar. */
    fun parse(text: String, defaultZone: ZoneId = ZoneId.systemDefault()): List<IcsItem> {
        val lines = text.replace("\r\n", "\n").replace("\r", "\n").split("\n")
        val unfolded = mutableListOf<String>()
        for (l in lines) {
            if ((l.startsWith(" ") || l.startsWith("\t")) && unfolded.isNotEmpty()) unfolded[unfolded.size - 1] += l.substring(1)
            else if (l.isNotEmpty()) unfolded += l
        }
        val out = mutableListOf<IcsItem>()
        var props: MutableMap<String, Pair<Map<String, String>, String>>? = null
        var comp: String? = null
        var depth = 0
        for (l in unfolded) {
            when {
                l.equals("BEGIN:VEVENT", true) || l.equals("BEGIN:VTODO", true) -> { comp = l.substringAfter(':').uppercase(); props = linkedMapOf(); depth = 0 }
                props != null && l.startsWith("BEGIN:", true) -> depth++ // VALARM u otros anidados
                props != null && depth > 0 && l.startsWith("END:", true) -> depth--
                props != null && l.equals("END:$comp", true) -> {
                    toItem(props!!, comp == "VTODO", defaultZone)?.let { out += it }
                    props = null; comp = null
                }
                props != null && depth == 0 -> {
                    val colon = indexOfValueColon(l)
                    if (colon > 0) {
                        val head = l.substring(0, colon)
                        val value = l.substring(colon + 1)
                        val parts = head.split(';')
                        val params = parts.drop(1).mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].uppercase() to it[1].trim('"') } }.toMap()
                        props!!.putIfAbsent(parts[0].uppercase(), params to value)
                    }
                }
            }
        }
        return out
    }

    /** Primer ':' fuera de comillas (los parámetros pueden contener ':' entre comillas). */
    private fun indexOfValueColon(l: String): Int {
        var q = false
        for (i in l.indices) { val c = l[i]; if (c == '"') q = !q else if (c == ':' && !q) return i }
        return -1
    }

    private fun toItem(p: Map<String, Pair<Map<String, String>, String>>, todo: Boolean, defaultZone: ZoneId): IcsItem? {
        val summary = p["SUMMARY"]?.second?.let(::unescape)?.trim().orEmpty()
        val dt = p[if (todo) "DUE" else "DTSTART"] ?: p["DTSTART"] ?: return null
        val (params, raw) = dt
        val allDay = params["VALUE"].equals("DATE", true) || raw.length == 8
        val zone = params["TZID"]?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: defaultZone
        val start: LocalDateTime = runCatching {
            when {
                allDay -> LocalDate.parse(raw.take(8), dateOnly).atStartOfDay()
                raw.endsWith("Z") -> LocalDateTime.parse(raw.dropLast(1), local).atOffset(ZoneOffset.UTC).atZoneSameInstant(zone).toLocalDateTime()
                else -> LocalDateTime.parse(raw.take(15), local)
            }
        }.getOrNull() ?: return null
        val rr = p["RRULE"]?.second?.split(';')?.mapNotNull { it.split('=', limit = 2).takeIf { x -> x.size == 2 }?.let { x -> x[0].uppercase() to x[1].uppercase() } }?.toMap().orEmpty()
        val interval = rr["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val type = when (rr["FREQ"]) {
            "DAILY" -> RecurrenceType.DAILY
            "WEEKLY" -> RecurrenceType.WEEKLY
            "MONTHLY" -> RecurrenceType.MONTHLY
            "YEARLY" -> RecurrenceType.YEARLY
            else -> RecurrenceType.NONE
        }
        return IcsItem(
            uid = p["UID"]?.second?.let(::unescape) ?: "${summary.hashCode()}-$raw",
            summary = summary.ifEmpty { "(Sin título)" },
            description = p["DESCRIPTION"]?.second?.let(::unescape).orEmpty(),
            start = start, zone = zone, allDay = allDay,
            recurrence = if (type == RecurrenceType.NONE) Recurrence.None else Recurrence(type, interval),
            isTodo = todo,
            completed = p["STATUS"]?.second.equals("COMPLETED", true),
        )
    }
}
