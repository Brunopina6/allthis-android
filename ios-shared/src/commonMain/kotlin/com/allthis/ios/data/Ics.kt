package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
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
    /**
     * La regla tiene partes que no se usan para calcular las fechas (BYHOUR, BYWEEKNO, FREQ=HOURLY…) o es una tarea
     * con una regla que las tareas no guardan. En las citas la regla se conserva igual para exportarla.
     */
    val simplified: Boolean = false,
    /** RRULE completa (UNTIL como fecha local AAAAMMDD); vacía = se escribe la de [repeat]/[every]/[until]. */
    val rule: String = "",
    /** Ocurrencias quitadas (EXDATE) y fechas sueltas añadidas (RDATE). */
    val exdates: List<LocalDate> = emptyList(),
    val rdates: List<LocalDate> = emptyList(),
)

/**
 * iCalendar (RFC 5545) propio, sin dependencias: VEVENT (y VTODO al leer) con DTSTART, DTEND, SUMMARY,
 * DESCRIPTION, LOCATION, RRULE completa (FREQ, INTERVAL, COUNT, UNTIL, BYDAY con posición, BYMONTHDAY, BYMONTH,
 * BYSETPOS, WKST; el resto se conserva), EXDATE y RDATE (también repetidas o con varias fechas).
 * Al escribir, las horas van en UTC (sufijo Z); las que se repiten van con TZID de la zona del teléfono, para que
 * sigan a la misma hora tras el cambio de horario en cualquier calendario.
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
            val rule = ruleOf(it)
            // Con hora y repetición: hora local con TZID (en UTC, el cambio de horario movería la hora en otros calendarios).
            val tzid = zone.id.takeIf { z -> rule != null && it.startTime != null && z.contains('/') }
            fun stamp(t: LocalDateTime) = if (tzid != null) local(t) else utc(t.toInstant(zone).toLocalDateTime(TimeZone.UTC))
            val tzParam = tzid?.let { z -> ";TZID=$z" }.orEmpty()
            if (it.startTime == null) {
                line("DTSTART;VALUE=DATE:${date(it.start)}")
                // DTEND de día entero es exclusivo: el día siguiente al último.
                line("DTEND;VALUE=DATE:${date((it.end?.takeIf { e -> e >= it.start } ?: it.start).plus(1, DateTimeUnit.DAY))}")
            } else {
                val start = LocalDateTime(it.start, it.startTime)
                val end = it.endTime?.let { t -> LocalDateTime(it.end ?: it.start, t) }?.takeIf { e -> e > start } ?: HourMin.plusMinutes(start, 60)
                line("DTSTART$tzParam:${stamp(start)}")
                line("DTEND$tzParam:${stamp(end)}")
            }
            if (rule != null) {
                // UNTIL: fecha si el inicio es de día entero; si tiene hora, el final de ese día local en UTC (RFC 5545).
                val untilText = rule.until?.let { u ->
                    if (it.startTime == null) date(u) else utc(LocalDateTime(u, LocalTime(23, 59, 59)).toInstant(zone).toLocalDateTime(TimeZone.UTC))
                }
                line("RRULE:${rule.text(untilText)}")
            }
            fun dates(name: String, list: List<LocalDate>) {
                if (list.isEmpty()) return
                if (it.startTime == null) line("$name;VALUE=DATE:" + list.sorted().joinToString(",") { d -> date(d) })
                else line("$name$tzParam:" + list.sorted().joinToString(",") { d -> stamp(LocalDateTime(d, it.startTime)) })
            }
            if (rule != null || it.rdates.isNotEmpty()) {
                dates("EXDATE", it.exdates.distinct())
                dates("RDATE", it.rdates.distinct())
            }
            line("END:VEVENT")
        }
        line("END:VCALENDAR")
        return sb.toString()
    }

    /** La regla completa guardada o la equivalente a la repetición sencilla. */
    private fun ruleOf(it: IcsItem): RRule? =
        RRules.parse(it.rule) ?: RRules.fromSimple(it.repeat, it.every, it.start, it.until)

    private fun two(n: Int) = n.toString().padStart(2, '0')
    private fun date(d: LocalDate) = RRules.date(d)
    private fun local(t: LocalDateTime) = "${date(t.date)}T${two(t.hour)}${two(t.minute)}${two(t.second)}"
    private fun utc(t: LocalDateTime) = local(t) + "Z"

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
        // Cada propiedad puede salir varias veces (EXDATE, RDATE): se guardan todas en orden.
        var props: MutableMap<String, MutableList<Pair<Map<String, String>, String>>>? = null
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
                        cur.getOrPut(key) { mutableListOf() } += params to l.substring(colon + 1)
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

    private fun toItem(all: Map<String, List<Pair<Map<String, String>, String>>>, todo: Boolean, zone: TimeZone): IcsItem? {
        val p = all.mapValues { it.value.first() }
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
        var approx = false
        val rule = RRules.parse(p["RRULE"]?.second, zone)?.let { r ->
            // Si al pasar a la zona del teléfono cambia el día, los días de la semana se mueven con él.
            val shift = parseDate(startProp.second)?.daysUntil(start) ?: 0
            if (shift == 0) r
            else if (r.byMonthDay.isEmpty() && r.byDay.all { it.n == 0 }) r.copy(byDay = r.byDay.map { w -> WeekdayNum(0, kotlinx.datetime.DayOfWeek.entries[(w.day.ordinal + shift).mod(7)]) })
            else { approx = true; r }
        }
        if (p["RRULE"] != null && rule == null) approx = true
        val repeat = rule?.takeIf { it.supported }?.let { RRules.repeatOf(it.freq) } ?: Repeat.NONE
        val every = rule?.interval ?: 1
        val until = rule?.takeIf { repeat != Repeat.NONE }?.let { RRules.lastDate(it, start) }
        fun dateList(name: String): List<LocalDate> = all[name].orEmpty()
            .filterNot { (params, _) -> params["VALUE"].equals("PERIOD", true) }
            .flatMap { (params, raw) -> raw.split(',').mapNotNull { v -> parseWhen(params, v, zone)?.first } }
            .distinct().sorted()
        val exdates = dateList("EXDATE")
        val rdates = dateList("RDATE")
        if (all["RDATE"].orEmpty().any { it.first["VALUE"].equals("PERIOD", true) }) approx = true
        if (rule != null && (rule.extra.isNotEmpty() || !rule.supported)) approx = true
        // Las tareas solo guardan la repetición sencilla.
        if (todo && rule != null && rule.text() != RRule(rule.freq, rule.interval, rule.count, rule.until).text()) approx = true
        if (todo && (exdates.isNotEmpty() || rdates.isNotEmpty())) approx = true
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
            simplified = approx,
            rule = rule?.text().orEmpty(),
            exdates = exdates, rdates = rdates,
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
            IcsItem(c.uid, c.title, day, HourMin.parse(c.time), isoDate(c.endDate), HourMin.parse(c.endTime), c.note, c.place, c.repeat, c.every, isoDate(c.until),
                rule = c.rule, exdates = c.exdates.mapNotNull(::isoDate), rdates = c.rdates.mapNotNull(::isoDate))
        }
        return tasks + events + entries
    }

    /** Claves (UID + fecha) de lo que ya hay, para no importar dos veces lo mismo (ni lo exportado desde aquí). */
    fun existingKeys(d: AppData): Set<String> =
        (d.calendar.map { key(it.uid, it.date) } +
            d.tasks.mapNotNull { t -> t.due?.let { key(taskUid(t.id), it) } } +
            d.events.map { key(eventUid(it.id), it.date) }).toSet()
}
