package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.ExperimentalTime

/** Un elemento de calendario (.ics) ya en hora local. */
internal data class IcsItem(
    val uid: String,
    val summary: String,
    val start: LocalDate,
    val startTime: LocalTime? = null,
    val end: LocalDate? = null,
    val endTime: LocalTime? = null,
    val description: String = "",
    val location: String = "",
    val repeat: String = Repeat.NONE,
    val every: Int = 1,
    val until: LocalDate? = null,
    /** VTODO (tarea) en lugar de VEVENT. */
    val todo: Boolean = false,
    val completed: Boolean = false,
    /** La regla tenía partes que no se leen (BYDAY…): se ha quedado en la repetición básica. */
    val simplified: Boolean = false,
)

/**
 * iCalendar (RFC 5545) propio, sin dependencias: VEVENT (y VTODO al leer) con DTSTART, DTEND, SUMMARY,
 * DESCRIPTION, LOCATION y RRULE básica (FREQ=DAILY/WEEKLY/MONTHLY/YEARLY, INTERVAL, UNTIL, COUNT).
 * Al escribir, las horas van en UTC (sufijo Z) para que cualquier calendario las entienda igual.
 */
internal object Ics {
    @OptIn(ExperimentalTime::class)
    fun write(items: List<IcsItem>, zone: TimeZone, stampUtc: LocalDateTime): String {
        val sb = StringBuilder()
        fun line(s: String) = fold(s, sb)
        line("BEGIN:VCALENDAR")
        line("VERSION:2.0")
        line("PRODID:-//AllThis//AllThis iPhone//ES")
        line("CALSCALE:GREGORIAN")
        val stamp = utc(stampUtc)
        for (it in items) {
            line("BEGIN:VEVENT")
            line("UID:${escape(it.uid)}")
            line("DTSTAMP:$stamp")
            line("SUMMARY:${escape(it.summary)}")
            if (it.description.isNotBlank()) line("DESCRIPTION:${escape(it.description)}")
            if (it.location.isNotBlank()) line("LOCATION:${escape(it.location)}")
            if (it.startTime == null) {
                line("DTSTART;VALUE=DATE:${date(it.start)}")
                // DTEND de día entero es exclusivo: el día siguiente al último.
                line("DTEND;VALUE=DATE:${date((it.end?.takeIf { e -> e >= it.start } ?: it.start).plus(1, DateTimeUnit.DAY))}")
            } else {
                val start = LocalDateTime(it.start, it.startTime)
                val end = it.endTime?.let { t -> LocalDateTime(it.end ?: it.start, t) }?.takeIf { e -> e > start } ?: HourMin.plusMinutes(start, 60)
                line("DTSTART:${utc(start.toInstant(zone).toLocalDateTime(TimeZone.UTC))}")
                line("DTEND:${utc(end.toInstant(zone).toLocalDateTime(TimeZone.UTC))}")
            }
            rrule(it)?.let { r -> line("RRULE:$r") }
            line("END:VEVENT")
        }
        line("END:VCALENDAR")
        return sb.toString()
    }

    private fun rrule(it: IcsItem): String? {
        val freq = when (it.repeat) {
            Repeat.DAILY, Repeat.DAYS -> "DAILY"
            Repeat.WEEKLY -> "WEEKLY"
            Repeat.MONTHLY -> "MONTHLY"
            Repeat.YEARLY -> "YEARLY"
            else -> return null
        }
        val i = it.every.coerceAtLeast(1)
        return "FREQ=$freq" + (if (i > 1) ";INTERVAL=$i" else "") + (it.until?.let { u -> ";UNTIL=${date(u)}" } ?: "")
    }

    private fun two(n: Int) = n.toString().padStart(2, '0')
    private fun date(d: LocalDate) = "${d.year.toString().padStart(4, '0')}${two(d.month.ordinal + 1)}${two(d.day)}"
    private fun utc(t: LocalDateTime) = "${date(t.date)}T${two(t.hour)}${two(t.minute)}${two(t.second)}Z"

    /** Líneas de como mucho 75 octetos (UTF-8), sin partir un carácter; las siguientes empiezan con un espacio. */
    internal fun fold(s: String, sb: StringBuilder) {
        var count = 0
        var first = true
        var i = 0
        while (i < s.length) {
            val pair = s[i].isHighSurrogate() && i + 1 < s.length
            val piece = if (pair) s.substring(i, i + 2) else s[i].toString()
            val len = piece.encodeToByteArray().size
            if (count + len > (if (first) 75 else 74)) {
                sb.append("\r\n ")
                count = 0
                first = false
            }
            sb.append(piece)
            count += len
            i += piece.length
        }
        sb.append("\r\n")
    }

    internal fun escape(s: String) = buildString {
        for (c in s.replace("\r\n", "\n")) when (c) {
            '\\' -> append("\\\\")
            ';' -> append("\\;")
            ',' -> append("\\,")
            '\n' -> append("\\n")
            else -> append(c)
        }
    }

    internal fun unescape(s: String) = buildString {
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (val n = s[i + 1]) {
                    'n', 'N' -> append('\n')
                    else -> append(n)
                }
                i += 2
            } else { append(c); i++ }
        }
    }

    /** Lee VEVENT y VTODO de [text]; lo que no entiende lo salta sin fallar. Las horas se pasan a [zone]. */
    fun parse(text: String, zone: TimeZone): List<IcsItem> {
        val unfolded = mutableListOf<String>()
        for (l in text.replace("\r\n", "\n").replace("\r", "\n").split("\n")) {
            if ((l.startsWith(" ") || l.startsWith("\t")) && unfolded.isNotEmpty()) unfolded[unfolded.lastIndex] += l.substring(1)
            else if (l.isNotEmpty()) unfolded += l
        }
        val out = mutableListOf<IcsItem>()
        var props: MutableMap<String, Pair<Map<String, String>, String>>? = null
        var comp = ""
        var depth = 0
        for (l in unfolded) {
            val upper = l.uppercase()
            val cur = props
            when {
                cur == null && (upper == "BEGIN:VEVENT" || upper == "BEGIN:VTODO") -> { comp = upper.substringAfter(':'); props = linkedMapOf(); depth = 0 }
                cur == null -> {}
                upper.startsWith("BEGIN:") -> depth++ // VALARM y otros anidados
                depth > 0 && upper.startsWith("END:") -> depth--
                upper == "END:$comp" -> { runCatching { toItem(cur, comp == "VTODO", zone) }.getOrNull()?.let { out += it }; props = null }
                depth == 0 -> {
                    val colon = valueColon(l)
                    if (colon > 0) {
                        val parts = l.substring(0, colon).split(';')
                        val params = parts.drop(1).mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].uppercase() to it[1].trim('"') } }.toMap()
                        val key = parts[0].uppercase()
                        if (key !in cur) cur[key] = params to l.substring(colon + 1)
                    }
                }
            }
        }
        return out
    }

    /** Primer «:» fuera de comillas (los parámetros pueden llevar «:» entre comillas). */
    private fun valueColon(l: String): Int {
        var q = false
        for (i in l.indices) { val c = l[i]; if (c == '"') q = !q else if (c == ':' && !q) return i }
        return -1
    }

    private fun parseDate(raw: String): LocalDate? {
        val r = raw.trim()
        if (r.length < 8 || !r.take(8).all { it.isDigit() }) return null
        return runCatching { LocalDate(r.take(4).toInt(), r.substring(4, 6).toInt(), r.substring(6, 8).toInt()) }.getOrNull()
    }

    /** DATE o DATE-TIME (local, con TZID o en UTC con Z) pasado a [zone]. */
    @OptIn(ExperimentalTime::class)
    private fun parseWhen(params: Map<String, String>, raw: String, zone: TimeZone): Pair<LocalDate, LocalTime?>? {
        val r = raw.trim()
        val d = parseDate(r) ?: return null
        if (params["VALUE"].equals("DATE", true) || r.length == 8) return d to null
        if (r.length < 15 || r[8] != 'T') return null
        val t = runCatching { LocalTime(r.substring(9, 11).toInt(), r.substring(11, 13).toInt(), r.substring(13, 15).toInt()) }.getOrNull() ?: return null
        val local = LocalDateTime(d, t)
        val src = when {
            r.endsWith("Z", true) -> TimeZone.UTC
            params["TZID"] != null -> runCatching { TimeZone.of(params["TZID"]!!) }.getOrNull()
            else -> null // hora «flotante»: ya es local
        }
        val inZone = if (src == null) local else local.toInstant(src).toLocalDateTime(zone)
        return inZone.date to LocalTime(inZone.hour, inZone.minute)
    }

    private fun toItem(p: Map<String, Pair<Map<String, String>, String>>, todo: Boolean, zone: TimeZone): IcsItem? {
        val startProp = (if (todo) p["DUE"] ?: p["DTSTART"] else p["DTSTART"]) ?: return null
        val (start, startTime) = parseWhen(startProp.first, startProp.second, zone) ?: return null
        var end: LocalDate? = null
        var endTime: LocalTime? = null
        p["DTEND"]?.let { (params, raw) ->
            parseWhen(params, raw, zone)?.let { (d, t) ->
                if (startTime == null && t == null) { if (d > start.plus(1, DateTimeUnit.DAY)) end = d.minus(1, DateTimeUnit.DAY) }
                else if (t != null) { if (d != start) end = d; endTime = HourMin.parse(HourMin.text(t)) }
            }
        }
        val rr = p["RRULE"]?.second?.split(';')?.mapNotNull { it.split('=', limit = 2).takeIf { x -> x.size == 2 }?.let { x -> x[0].uppercase().trim() to x[1].uppercase().trim() } }?.toMap().orEmpty()
        val repeat = when (rr["FREQ"]) {
            "DAILY" -> Repeat.DAILY
            "WEEKLY" -> Repeat.WEEKLY
            "MONTHLY" -> Repeat.MONTHLY
            "YEARLY" -> Repeat.YEARLY
            else -> Repeat.NONE
        }
        val every = rr["INTERVAL"]?.toIntOrNull()?.coerceIn(1, 999) ?: 1
        val until = when {
            repeat == Repeat.NONE -> null
            rr["UNTIL"] != null -> parseDate(rr["UNTIL"]!!)
            rr["COUNT"]?.toIntOrNull() != null -> Repeat.nth(start, repeat, every, (rr["COUNT"]!!.toInt() - 1).coerceAtLeast(0))
            else -> null
        }
        val known = setOf("FREQ", "INTERVAL", "UNTIL", "COUNT", "WKST")
        val summary = p["SUMMARY"]?.second?.let(::unescape)?.trim().orEmpty()
        val uid = p["UID"]?.second?.let(::unescape)?.trim()?.takeIf { it.isNotEmpty() } ?: "sin-uid-${summary.hashCode()}-$start"
        return IcsItem(
            uid = uid,
            summary = summary.ifEmpty { "(Sin título)" },
            start = start, startTime = startTime, end = end, endTime = endTime,
            description = p["DESCRIPTION"]?.second?.let(::unescape).orEmpty(),
            location = p["LOCATION"]?.second?.let(::unescape).orEmpty(),
            repeat = repeat, every = every, until = until,
            todo = todo,
            completed = p["STATUS"]?.second.equals("COMPLETED", true),
            simplified = (p["RRULE"] != null && (repeat == Repeat.NONE || rr.keys.any { it !in known })) || p["RDATE"] != null || p["EXDATE"] != null,
        )
    }

    /** Clave para no duplicar: UID + fecha de inicio. */
    fun key(uid: String, date: String) = "$uid|$date"

    fun taskUid(id: String) = "allthis-task-$id"
    fun eventUid(id: String) = "allthis-event-$id"

    /** Todo lo que tiene fecha en la agenda del iPhone, listo para exportar. */
    fun fromData(d: AppData): List<IcsItem> {
        val tasks = d.tasks.mapNotNull { t ->
            val day = isoDate(t.due) ?: return@mapNotNull null
            IcsItem(taskUid(t.id), t.title, day, HourMin.parse(t.time), description = t.notes,
                repeat = if (t.done) Repeat.NONE else t.repeat, every = t.every, completed = t.done)
        }
        val events = d.events.mapNotNull { e ->
            val day = isoDate(e.date) ?: return@mapNotNull null
            IcsItem(eventUid(e.id), e.title, day, HourMin.parse(e.time), description = e.note, repeat = e.repeat, every = e.every)
        }
        val entries = d.calendar.mapNotNull { c ->
            val day = isoDate(c.date) ?: return@mapNotNull null
            IcsItem(c.uid, c.title, day, HourMin.parse(c.time), isoDate(c.endDate), HourMin.parse(c.endTime), c.note, c.place, c.repeat, c.every, isoDate(c.until))
        }
        return tasks + events + entries
    }

    /** Claves (UID + fecha) de lo que ya hay, para no importar dos veces lo mismo (ni lo exportado desde aquí). */
    fun existingKeys(d: AppData): Set<String> =
        (d.calendar.map { key(it.uid, it.date) } +
            d.tasks.mapNotNull { t -> t.due?.let { key(taskUid(t.id), it) } } +
            d.events.map { key(eventUid(it.id), it.date) }).toSet()
}
