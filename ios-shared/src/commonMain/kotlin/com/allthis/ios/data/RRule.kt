package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.ExperimentalTime

// Reglas de repetición de RFC 5545 (RRULE) para las citas del calendario: leer, escribir, describir y expandir.
// Se calculan en fechas locales (la hora de la cita es la misma todos los días, también tras el cambio de horario).

/** Día de la semana con posición opcional: «MO» (n = 0), «2MO» (2.º lunes), «-1FR» (último viernes). */
internal data class WeekdayNum(val n: Int, val day: DayOfWeek)

/**
 * Una RRULE. [until] es una fecha local (inclusive). [extra]: partes que se leen pero no se usan para calcular
 * (BYWEEKNO, BYYEARDAY, BYHOUR…); se conservan para escribirlas igual al exportar.
 */
internal data class RRule(
    val freq: String,
    val interval: Int = 1,
    val count: Int? = null,
    val until: LocalDate? = null,
    val byDay: List<WeekdayNum> = emptyList(),
    val byMonthDay: List<Int> = emptyList(),
    val byMonth: List<Int> = emptyList(),
    val bySetPos: List<Int> = emptyList(),
    val wkst: DayOfWeek = DayOfWeek.MONDAY,
    val extra: List<String> = emptyList(),
) {
    /**
     * ¿Se sabe expandir? HOURLY, MINUTELY y SECONDLY no tienen sentido en una agenda de días, y BYWEEKNO o BYYEARDAY
     * restringen los días de una forma que no se calcula: entonces solo se muestra el inicio (y la regla se conserva).
     * BYHOUR, BYMINUTE… no cambian los días: se ignoran (una ocurrencia al día).
     */
    val supported get() = freq in RRules.freqs && extra.none { it.startsWith("BYWEEKNO=") || it.startsWith("BYYEARDAY=") }

    /** Texto RRULE; [untilText] permite escribir UNTIL como fecha-hora UTC al exportar. */
    fun text(untilText: String? = until?.let(RRules::date)): String = buildList {
        add("FREQ=$freq")
        if (interval > 1) add("INTERVAL=$interval")
        count?.let { add("COUNT=$it") }
        untilText?.let { add("UNTIL=$it") }
        if (byMonth.isNotEmpty()) add("BYMONTH=" + byMonth.joinToString(","))
        if (byMonthDay.isNotEmpty()) add("BYMONTHDAY=" + byMonthDay.joinToString(","))
        if (byDay.isNotEmpty()) add("BYDAY=" + byDay.joinToString(",") { (if (it.n != 0) it.n.toString() else "") + RRules.code(it.day) })
        if (bySetPos.isNotEmpty()) add("BYSETPOS=" + bySetPos.joinToString(","))
        if (wkst != DayOfWeek.MONDAY) add("WKST=" + RRules.code(wkst))
        addAll(extra)
    }.joinToString(";")
}

internal object RRules {
    val freqs = setOf("DAILY", "WEEKLY", "MONTHLY", "YEARLY")
    private val codes = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")
    private val dayNames = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
    private val monthNames = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")

    /** Límite de periodos recorridos por expansión (seguridad ante reglas que casi nunca coinciden). */
    internal const val maxPeriods = 100_000

    fun code(d: DayOfWeek) = codes[d.ordinal]
    fun dayName(d: DayOfWeek) = dayNames[d.ordinal]
    fun monthName(m: Int) = monthNames[(m - 1).coerceIn(0, 11)]

    private fun two(n: Int) = n.toString().padStart(2, '0')
    fun date(d: LocalDate) = "${d.year.toString().padStart(4, '0')}${two(d.month.ordinal + 1)}${two(d.day)}"

    private fun ints(v: String, range: IntRange) = v.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it != 0 && kotlin.math.abs(it) in range }

    /**
     * Lee una RRULE («FREQ=WEEKLY;BYDAY=MO,WE»). UNTIL puede ser fecha o fecha-hora; si va en UTC (Z) y se da [zone],
     * se pasa a la fecha local. Devuelve null si no hay FREQ.
     */
    @OptIn(ExperimentalTime::class)
    fun parse(raw: String?, zone: TimeZone? = null): RRule? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.trim().removePrefix("RRULE:").split(';').mapNotNull { p ->
            p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim().uppercase() to it[1].trim().uppercase() }
        }
        val map = parts.toMap()
        val freq = map["FREQ"]?.takeIf { it.isNotEmpty() } ?: return null
        val until = map["UNTIL"]?.let { u ->
            val d = runCatching { LocalDate(u.take(4).toInt(), u.substring(4, 6).toInt(), u.substring(6, 8).toInt()) }.getOrNull() ?: return@let null
            if (u.length >= 15 && u[8] == 'T' && u.endsWith("Z") && zone != null) {
                runCatching {
                    LocalDateTime(d.year, d.month, d.day, u.substring(9, 11).toInt(), u.substring(11, 13).toInt(), u.substring(13, 15).toInt())
                        .toInstant(TimeZone.UTC).toLocalDateTime(zone).date
                }.getOrNull() ?: d
            } else d
        }
        val known = setOf("FREQ", "INTERVAL", "COUNT", "UNTIL", "BYDAY", "BYMONTHDAY", "BYMONTH", "BYSETPOS", "WKST")
        val byDay = map["BYDAY"]?.split(',')?.mapNotNull { s ->
            val t = s.trim()
            if (t.length < 2) return@mapNotNull null
            val day = codes.indexOf(t.takeLast(2)).takeIf { it >= 0 }?.let { DayOfWeek.entries[it] } ?: return@mapNotNull null
            val num = t.dropLast(2).removePrefix("+")
            val n = if (num.isEmpty()) 0 else num.toIntOrNull()?.takeIf { kotlin.math.abs(it) in 1..53 } ?: return@mapNotNull null
            WeekdayNum(n, day)
        }.orEmpty()
        return RRule(
            freq = freq,
            interval = map["INTERVAL"]?.toIntOrNull()?.coerceIn(1, 999) ?: 1,
            count = map["COUNT"]?.toIntOrNull()?.coerceIn(1, 100_000),
            until = until,
            byDay = byDay,
            byMonthDay = map["BYMONTHDAY"]?.let { ints(it, 1..31) }.orEmpty(),
            byMonth = map["BYMONTH"]?.let { ints(it, 1..12) }?.filter { it > 0 }.orEmpty(),
            bySetPos = map["BYSETPOS"]?.let { ints(it, 1..366) }.orEmpty(),
            wkst = map["WKST"]?.let { codes.indexOf(it) }?.takeIf { it >= 0 }?.let { DayOfWeek.entries[it] } ?: DayOfWeek.MONDAY,
            extra = parts.filter { it.first !in known }.map { "${it.first}=${it.second}" },
        )
    }

    private fun lengthOf(y: Int, m: Int): Int = LocalDate(y, m, 1).plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY).day

    /** ¿Coincide [d] con BYDAY? [index]/[fromEnd]: posición del día dentro del mes o del año (1.º…, -1 = último). */
    private fun matches(byDay: List<WeekdayNum>, d: LocalDate, index: Int, fromEnd: Int): Boolean =
        byDay.any { it.day == d.dayOfWeek && (it.n == 0 || it.n == index || it.n == fromEnd) }

    /** Días de un mes según BYMONTHDAY y BYDAY (con posiciones dentro del mes); sin ninguno, el día de [start]. */
    private fun inMonth(r: RRule, y: Int, m: Int, start: LocalDate): List<LocalDate> {
        val len = lengthOf(y, m)
        val days = when {
            r.byMonthDay.isNotEmpty() -> r.byMonthDay.map { if (it > 0) it else len + it + 1 }.filter { it in 1..len }
            r.byDay.isEmpty() -> listOf(start.day).filter { it <= len } // RFC 5545: el 31 no existe en abril y se salta
            else -> (1..len).toList()
        }
        return days.map { LocalDate(y, m, it) }.filter { d ->
            r.byDay.isEmpty() || matches(r.byDay, d, (d.day - 1) / 7 + 1, -((len - d.day) / 7 + 1))
        }
    }

    private fun weekStart(d: LocalDate, wkst: DayOfWeek) = d.minus((d.dayOfWeek.ordinal - wkst.ordinal).mod(7), DateTimeUnit.DAY)

    /** Primer día del periodo [k] (para saber cuándo parar). */
    private fun periodStart(r: RRule, start: LocalDate, k: Int): LocalDate = when (r.freq) {
        "DAILY" -> start.plus(k * r.interval, DateTimeUnit.DAY)
        "WEEKLY" -> weekStart(start, r.wkst).plus(k * r.interval * 7, DateTimeUnit.DAY)
        "MONTHLY" -> LocalDate(start.year, start.month, 1).plus(k * r.interval, DateTimeUnit.MONTH)
        else -> LocalDate(start.year + k * r.interval, 1, 1)
    }

    /** Fechas candidatas del periodo [k], ordenadas y con BYSETPOS aplicado. */
    private fun candidates(r: RRule, start: LocalDate, k: Int): List<LocalDate> {
        val p = periodStart(r, start, k)
        val list: List<LocalDate> = when (r.freq) {
            "DAILY" -> listOf(p).filter { d ->
                (r.byMonth.isEmpty() || d.month.ordinal + 1 in r.byMonth) &&
                    (r.byMonthDay.isEmpty() || r.byMonthDay.any { md -> val len = lengthOf(d.year, d.month.ordinal + 1); (if (md > 0) md else len + md + 1) == d.day }) &&
                    (r.byDay.isEmpty() || r.byDay.any { it.day == d.dayOfWeek })
            }
            "WEEKLY" -> {
                val days = r.byDay.map { it.day }.ifEmpty { listOf(start.dayOfWeek) }
                (0..6).map { p.plus(it, DateTimeUnit.DAY) }.filter { d -> d.dayOfWeek in days && (r.byMonth.isEmpty() || d.month.ordinal + 1 in r.byMonth) }
            }
            "MONTHLY" -> if (r.byMonth.isNotEmpty() && p.month.ordinal + 1 !in r.byMonth) emptyList() else inMonth(r, p.year, p.month.ordinal + 1, start)
            else -> {
                if (r.byMonth.isEmpty() && r.byMonthDay.isEmpty() && r.byDay.isNotEmpty()) {
                    // «20MO» con FREQ=YEARLY y sin BYMONTH: posición dentro del año.
                    val first = LocalDate(p.year, 1, 1)
                    val total = first.daysUntil(LocalDate(p.year + 1, 1, 1))
                    (0 until total).map { first.plus(it, DateTimeUnit.DAY) }.filter { d ->
                        val i = first.daysUntil(d)
                        matches(r.byDay, d, i / 7 + 1, -((total - 1 - i) / 7 + 1))
                    }
                } else {
                    val months = r.byMonth.ifEmpty { if (r.byMonthDay.isNotEmpty()) (1..12).toList() else listOf(start.month.ordinal + 1) }
                    months.sorted().flatMap { inMonth(r, p.year, it, start) }
                }
            }
        }
        val sorted = list.distinct().sorted()
        if (r.bySetPos.isEmpty() || sorted.isEmpty()) return sorted
        return r.bySetPos.mapNotNull { pos -> if (pos > 0) sorted.getOrNull(pos - 1) else sorted.getOrNull(sorted.size + pos) }.distinct().sorted()
    }

    /** Periodo desde el que empezar a buscar [from] sin recorrer toda la serie (solo sin COUNT). */
    private fun skip(r: RRule, start: LocalDate, from: LocalDate): Int {
        if (from <= start) return 0
        val units = when (r.freq) {
            "DAILY" -> start.daysUntil(from)
            "WEEKLY" -> weekStart(start, r.wkst).daysUntil(from) / 7
            "MONTHLY" -> (from.year - start.year) * 12 + (from.month.ordinal - start.month.ordinal)
            else -> from.year - start.year
        }
        return (units / r.interval - 1).coerceAtLeast(0)
    }

    /**
     * Ocurrencias de [r] que empiezan en [start] (DTSTART, siempre la primera y cuenta para COUNT) entre [from] y [to],
     * incluidos, como mucho [limit]. Sin EXDATE ni RDATE (eso lo añade quien llama).
     */
    fun expand(r: RRule, start: LocalDate, from: LocalDate, to: LocalDate, limit: Int = 1000): List<LocalDate> {
        val out = mutableListOf<LocalDate>()
        if (start in from..to) out += start
        if (!r.supported || limit <= 0) return out.take(limit)
        if (r.until != null && r.until <= start) return out
        var produced = 1
        var k = if (r.count == null) skip(r, start, from) else 0
        var periods = 0
        while (periods++ < maxPeriods && out.size < limit) {
            val ps = periodStart(r, start, k)
            if (ps > to || (r.until != null && ps > r.until)) break
            for (c in candidates(r, start, k)) {
                if (c <= start) continue
                if (r.until != null && c > r.until) return out
                if (r.count != null && produced >= r.count) return out
                produced++
                if (c > to) return out
                if (c >= from) { out += c; if (out.size >= limit) return out }
            }
            k++
        }
        return out
    }

    /** Última fecha de una serie con COUNT o UNTIL (null si no termina). */
    fun lastDate(r: RRule, start: LocalDate): LocalDate? {
        if (r.count == null && r.until == null) return null
        if (r.count == null) return r.until
        return expand(r, start, start, start.plus(1000, DateTimeUnit.YEAR), r.count).lastOrNull()
    }

    /** Posición de [d] en su mes: 1.º, 2.º… */
    fun nthInMonth(d: LocalDate) = (d.day - 1) / 7 + 1

    /** ¿Es [d] el último de su día de la semana en el mes? */
    fun lastInMonth(d: LocalDate) = d.day + 7 > lengthOf(d.year, d.month.ordinal + 1)

    private fun ordinal(n: Int) = when (n) {
        -1 -> "último"
        -2 -> "penúltimo"
        else -> if (n > 0) "$n.º" else "${-n}.º por el final"
    }

    private fun joinY(items: List<String>) = if (items.size <= 1) items.joinToString("") else items.dropLast(1).joinToString(", ") + " y " + items.last()

    /** Texto para la persona: «Cada 2 semanas: lunes y miércoles · 10 veces». */
    fun describe(r: RRule, start: LocalDate): String {
        if (!r.supported) return "Regla de repetición que aquí no se calcula (solo se muestra el primer día); se conserva al exportar"
        val type = when (r.freq) { "DAILY" -> Repeat.DAILY; "WEEKLY" -> Repeat.WEEKLY; "MONTHLY" -> Repeat.MONTHLY; else -> Repeat.YEARLY }
        val sb = StringBuilder(Repeat.label(type, r.interval))
        val days = r.byDay.map { if (it.n == 0) dayName(it.day) else "el ${ordinal(it.n)} ${dayName(it.day)}" }
        val monthDays = r.byMonthDay.map { if (it == -1) "el último día" else if (it < 0) "el día ${-it}.º por el final" else "el día $it" }
        val clamp = r.bySetPos == listOf(-1) && r.byDay.isEmpty() && r.byMonthDay.size > 1 && r.byMonthDay.all { it in 28..31 }
        when {
            clamp -> sb.append(", el día ${r.byMonthDay.max()} (o el último del mes)")
            r.freq == "WEEKLY" && days.isNotEmpty() -> sb.append(": ").append(joinY(days))
            else -> {
                if (monthDays.isNotEmpty()) sb.append(", ").append(joinY(monthDays))
                if (days.isNotEmpty()) sb.append(if (monthDays.isEmpty()) ", " else " si es ").append(joinY(days.map { if (it.startsWith("el ")) it else "los $it" }))
                if (r.bySetPos.isNotEmpty()) sb.append(" (solo ${joinY(r.bySetPos.map { "el ${ordinal(it)}" })})")
            }
        }
        if (r.byMonth.isNotEmpty()) sb.append(" de ").append(joinY(r.byMonth.map(::monthName)))
        else if (r.freq == "YEARLY" && r.byDay.isEmpty() && r.byMonthDay.isEmpty()) sb.append(", el ${start.day} de ${monthName(start.month.ordinal + 1)}")
        r.count?.let { sb.append(" · $it ${if (it == 1) "vez" else "veces"}") }
        r.until?.let { sb.append(" · hasta el ${Format.date(it.toString())}") }
        if (r.extra.isNotEmpty()) sb.append(" · con más condiciones importadas")
        return sb.toString()
    }

    /** Frecuencia RFC de una repetición de la app (las «cada N días» son DAILY). */
    fun freqOf(repeat: String): String? = when (repeat) {
        Repeat.DAILY, Repeat.DAYS -> "DAILY"
        Repeat.WEEKLY -> "WEEKLY"
        Repeat.MONTHLY -> "MONTHLY"
        Repeat.YEARLY -> "YEARLY"
        else -> null
    }

    fun repeatOf(freq: String): String = when (freq) {
        "DAILY" -> Repeat.DAILY
        "WEEKLY" -> Repeat.WEEKLY
        "MONTHLY" -> Repeat.MONTHLY
        "YEARLY" -> Repeat.YEARLY
        else -> Repeat.NONE
    }

    /**
     * La repetición sencilla de la app como RRULE equivalente. En la app, «cada mes desde el 31» cae el último día de los
     * meses cortos (y el 29-feb anual, el 28 en años no bisiestos); RFC 5545 se los salta, así que se escribe
     * BYMONTHDAY=28,…,31;BYSETPOS=-1 para que otros calendarios vean lo mismo.
     */
    fun fromSimple(repeat: String, every: Int, start: LocalDate, until: LocalDate? = null, count: Int? = null): RRule? {
        val freq = freqOf(repeat) ?: return null
        val base = RRule(freq, every.coerceIn(1, 999), count = count, until = until)
        return when {
            freq == "MONTHLY" && start.day > 28 -> base.copy(byMonthDay = (28..start.day).toList(), bySetPos = listOf(-1))
            freq == "YEARLY" && start.month.ordinal == 1 && start.day == 29 -> base.copy(byMonth = listOf(2), byMonthDay = listOf(28, 29), bySetPos = listOf(-1))
            else -> base
        }
    }
}

// ---------- Formulario de repetición de una cita ----------

internal enum class MonthMode { DAY, NTH, LAST }

internal enum class EndMode(val label: String) { NEVER("Nunca"), ON("El día…"), AFTER("Tras N veces") }

/**
 * Lo que se elige en la pantalla de una cita. [weekdays] vacío = el día de la semana de la fecha.
 * [custom]: regla importada que el formulario no sabe mostrar; se conserva tal cual mientras no se cambie la repetición.
 */
internal data class RuleForm(
    val repeat: String = Repeat.NONE,
    val every: Int = 1,
    val weekdays: Set<DayOfWeek> = emptySet(),
    val month: MonthMode = MonthMode.DAY,
    val end: EndMode = EndMode.NEVER,
    val until: String? = null,
    val count: Int = 10,
    val custom: String = "",
) {
    /** Campos de la cita: repetición, cada cuántos, último día (informativo) y regla completa (vacía si basta la sencilla). */
    data class Fields(val repeat: String, val every: Int, val until: String?, val rule: String)

    fun rule(date: LocalDate): RRule? {
        if (custom.isNotBlank()) return RRules.parse(custom)
        val freq = RRules.freqOf(repeat) ?: return null
        val untilDate = if (end == EndMode.ON) isoDate(until) else null
        val cnt = if (end == EndMode.AFTER) count.coerceIn(1, 999) else null
        val simple = RRules.fromSimple(repeat, every, date, untilDate, cnt)!!
        return when {
            freq == "WEEKLY" && weekdays.isNotEmpty() && weekdays != setOf(date.dayOfWeek) ->
                simple.copy(byDay = weekdays.sortedBy { it.ordinal }.map { WeekdayNum(0, it) })
            (freq == "MONTHLY" || freq == "YEARLY") && month != MonthMode.DAY -> RRule(
                freq, every.coerceIn(1, 999), cnt, untilDate,
                byDay = listOf(WeekdayNum(if (month == MonthMode.LAST) -1 else RRules.nthInMonth(date), date.dayOfWeek)),
                byMonth = if (freq == "YEARLY") listOf(date.month.ordinal + 1) else emptyList(),
            )
            else -> simple
        }
    }

    /** ¿Basta con la repetición sencilla (repeat/every/until) para guardarla? */
    private fun simple(date: LocalDate) = custom.isBlank() && end != EndMode.AFTER &&
        !(repeat == Repeat.WEEKLY && weekdays.isNotEmpty() && weekdays != setOf(date.dayOfWeek)) &&
        !((repeat == Repeat.MONTHLY || repeat == Repeat.YEARLY) && month != MonthMode.DAY)

    fun fields(date: LocalDate): Fields {
        if (!Repeat.isOn(repeat) && custom.isBlank()) return Fields(Repeat.NONE, 1, null, "")
        val r = rule(date) ?: return Fields(Repeat.NONE, 1, null, "")
        if (simple(date)) return Fields(repeat, every.coerceIn(1, 999), if (end == EndMode.ON) until?.takeIf { isoDate(it) != null } else null, "")
        val type = if (custom.isBlank()) repeat else if (r.supported) RRules.repeatOf(r.freq) else Repeat.NONE
        return Fields(type, r.interval, RRules.lastDate(r, date)?.toString(), r.text())
    }

    fun describe(date: LocalDate): String {
        if (!Repeat.isOn(repeat) && custom.isBlank()) return "No se repite"
        val r = rule(date) ?: return "No se repite"
        return RRules.describe(r, date)
    }

    companion object {
        /** Formulario de una cita guardada (o de una nueva). */
        fun of(e: CalendarEntry?): RuleForm {
            if (e == null) return RuleForm()
            val date = isoDate(e.date)
            val plain = RuleForm(e.repeat, e.every, end = if (e.until != null) EndMode.ON else EndMode.NEVER, until = e.until)
            val r = RRules.parse(e.rule) ?: return plain
            if (date == null) return plain.copy(custom = e.rule)
            val end = when { r.count != null -> EndMode.AFTER; r.until != null -> EndMode.ON; else -> EndMode.NEVER }
            val base = RuleForm(
                repeat = if (!r.supported) Repeat.NONE else if (e.repeat == Repeat.DAYS && r.freq == "DAILY") Repeat.DAYS else RRules.repeatOf(r.freq),
                every = r.interval, end = end, until = r.until?.toString(), count = r.count ?: 10,
            )
            val custom = base.copy(custom = e.rule)
            if (r.extra.isNotEmpty() || !r.supported || r.wkst != DayOfWeek.MONDAY) return custom
            val clampMonth = r.byDay.isEmpty() && r.bySetPos == listOf(-1) && date.day > 28 && r.byMonthDay == (28..date.day).toList()
            val clampFeb = r.byDay.isEmpty() && r.bySetPos == listOf(-1) && date.month.ordinal == 1 && date.day == 29 && r.byMonthDay == listOf(28, 29) && r.byMonth == listOf(2)
            return when (r.freq) {
                "DAILY" -> if (r.byDay.isEmpty() && r.byMonthDay.isEmpty() && r.byMonth.isEmpty() && r.bySetPos.isEmpty()) base else custom
                "WEEKLY" -> if (r.byMonthDay.isEmpty() && r.byMonth.isEmpty() && r.bySetPos.isEmpty() && r.byDay.all { it.n == 0 }) base.copy(weekdays = r.byDay.map { it.day }.toSet()) else custom
                else -> {
                    val monthOk = r.byMonth.isEmpty() || (r.freq == "YEARLY" && r.byMonth == listOf(date.month.ordinal + 1)) || clampFeb
                    val d = r.byDay.singleOrNull()
                    when {
                        !monthOk -> custom
                        clampMonth && r.freq == "MONTHLY" || clampFeb && r.freq == "YEARLY" -> base
                        r.byDay.isEmpty() && r.byMonthDay.isEmpty() && r.bySetPos.isEmpty() ->
                            // Sin BYMONTHDAY, RFC 5545 se salta los meses sin ese día: no es la repetición sencilla de la app.
                            if ((r.freq == "MONTHLY" && date.day > 28) || (r.freq == "YEARLY" && date.month.ordinal == 1 && date.day == 29)) custom else base
                        d != null && r.byMonthDay.isEmpty() && r.bySetPos.isEmpty() && d.day == date.dayOfWeek && d.n == RRules.nthInMonth(date) -> base.copy(month = MonthMode.NTH)
                        d != null && r.byMonthDay.isEmpty() && r.bySetPos.isEmpty() && d.day == date.dayOfWeek && d.n == -1 && RRules.lastInMonth(date) -> base.copy(month = MonthMode.LAST)
                        else -> custom
                    }
                }
            }
        }
    }
}
