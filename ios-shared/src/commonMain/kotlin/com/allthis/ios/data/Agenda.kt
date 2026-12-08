package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.monthsUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearsUntil
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime

// Agenda del iPhone (tareas, cuentas atrás, calendario y avisos): lógica pura, probada en el ordenador.
// Mismas reglas que Android (core-common/time/Recurrence.kt y core-organize): la ocurrencia n se calcula
// siempre desde el ancla (31-ene mensual → 28/29-feb → 31-mar; 29-feb anual → 28-feb en años no bisiestos).

/** Repeticiones; las claves son las de Android (`recurrenceType`). */
internal object Repeat {
    const val NONE = "NONE"
    const val DAILY = "DAILY"
    const val WEEKLY = "WEEKLY"
    const val MONTHLY = "MONTHLY"
    const val YEARLY = "YEARLY"
    const val DAYS = "CUSTOM_DAYS"
    val all = listOf(NONE, DAILY, WEEKLY, MONTHLY, YEARLY, DAYS)

    fun isOn(type: String) = type != NONE && type in all

    fun name(type: String) = when (type) {
        DAILY -> "Diaria"
        WEEKLY -> "Semanal"
        MONTHLY -> "Mensual"
        YEARLY -> "Anual"
        DAYS -> "Cada N días"
        else -> "No se repite"
    }

    fun label(type: String, every: Int): String {
        val n = every.coerceAtLeast(1)
        return when (type) {
            DAILY -> if (n == 1) "Cada día" else "Cada $n días"
            WEEKLY -> if (n == 1) "Cada semana" else "Cada $n semanas"
            MONTHLY -> if (n == 1) "Cada mes" else "Cada $n meses"
            YEARLY -> if (n == 1) "Cada año" else "Cada $n años"
            DAYS -> "Cada $n días"
            else -> "Una sola vez"
        }
    }

    /** Ocurrencia [n] contada desde el ancla; los días que no existen pasan al último día del mes. */
    fun nth(anchor: LocalDate, type: String, every: Int, n: Int): LocalDate {
        val k = n * every.coerceAtLeast(1)
        return when (type) {
            DAILY, DAYS -> anchor.plus(k, DateTimeUnit.DAY)
            WEEKLY -> anchor.plus(k * 7, DateTimeUnit.DAY)
            MONTHLY -> anchor.plus(k, DateTimeUnit.MONTH)
            YEARLY -> anchor.plus(k, DateTimeUnit.YEAR)
            else -> anchor
        }
    }

    /** Primer índice n ≥ [from] cuya fecha es ≥ [day]. */
    fun firstOnOrAfter(anchor: LocalDate, type: String, every: Int, day: LocalDate, from: Int = 0): Int {
        if (!isOn(type)) return from
        val e = every.coerceAtLeast(1)
        val guess = when (type) {
            DAILY, DAYS -> anchor.daysUntil(day) / e
            WEEKLY -> anchor.daysUntil(day) / (7 * e)
            MONTHLY -> anchor.monthsUntil(day) / e
            YEARLY -> anchor.yearsUntil(day) / e
            else -> 0
        }
        var n = maxOf(from, guess - 1)
        var guard = 0
        while (nth(anchor, type, e, n) < day && guard++ < 100_000) n++
        return n
    }
}

/** Horas «HH:MM». */
internal object HourMin {
    fun parse(s: String?): LocalTime? {
        val p = s?.trim()?.split(':') ?: return null
        if (p.size != 2) return null
        val h = p[0].toIntOrNull() ?: return null
        val m = p[1].toIntOrNull() ?: return null
        return if (h in 0..23 && m in 0..59) LocalTime(h, m) else null
    }
    fun text(t: LocalTime) = "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
    fun ofMinutes(m: Int) = text(LocalTime((m / 60).mod(24), m.mod(60)))
    /** «2026-12-08T09:30» (para guardar). */
    fun iso(t: LocalDateTime) = "${t.date}T${text(t.time)}"
    fun parseIso(s: String?): LocalDateTime? = s?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
    /** Suma minutos de reloj (el iPhone interpreta el aviso en hora local). */
    @OptIn(ExperimentalTime::class)
    fun plusMinutes(t: LocalDateTime, minutes: Int): LocalDateTime =
        (t.toInstant(TimeZone.UTC) + minutes.minutes).toLocalDateTime(TimeZone.UTC)
}

internal fun isoDate(s: String?): LocalDate? = s?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

/** Horas de descanso: no se avisa entre [from] y [to] (minutos del día; pueden cruzar la medianoche). */
internal object Quiet {
    fun contains(t: LocalTime, from: Int, to: Int): Boolean {
        val m = t.hour * 60 + t.minute
        return when {
            from == to -> false
            from < to -> m in from until to
            else -> m >= from || m < to
        }
    }

    /** El aviso que cae dentro del descanso pasa al final del descanso. */
    fun shift(at: LocalDateTime, from: Int, to: Int): LocalDateTime {
        if (!contains(at.time, from, to)) return at
        val m = at.hour * 60 + at.minute
        val day = if (from > to && m >= from) at.date.plus(1, DateTimeUnit.DAY) else at.date
        return LocalDateTime(day, LocalTime((to / 60).mod(24), to.mod(60)))
    }

    fun label(from: Int, to: Int) = "De ${HourMin.ofMinutes(from)} a ${HourMin.ofMinutes(to)}"
}

/**
 * Serie de fechas (una sola o repetida) con hora opcional y fin opcional. La usan las cuentas atrás y las citas.
 */
internal class Series(val anchor: LocalDate, val repeat: String, val every: Int, val time: LocalTime?, val until: LocalDate? = null) {
    val repeating get() = Repeat.isOn(repeat)

    fun date(n: Int): LocalDate = Repeat.nth(anchor, repeat, every, n)
    fun at(n: Int): LocalDateTime = LocalDateTime(date(n), time ?: LocalTime(0, 0))

    /** ¿Ya pasó la ocurrencia [n]? Sin hora dura todo el día. */
    fun passed(n: Int, now: LocalDateTime): Boolean = if (time == null) date(n) < now.date else at(n) < now

    /** Índice de la ocurrencia actual (la primera que no ha pasado), o null si la serie terminó. */
    fun index(now: LocalDateTime): Int? {
        if (!repeating) return if (passed(0, now)) null else 0
        var n = Repeat.firstOnOrAfter(anchor, repeat, every, now.date)
        if (passed(n, now)) n = Repeat.firstOnOrAfter(anchor, repeat, every, now.date.plus(1, DateTimeUnit.DAY), n + 1)
        return n.takeIf { until == null || date(it) <= until }
    }

    /** Fechas de la serie entre [from] y [to] (incluidos), como mucho [limit]. */
    fun between(from: LocalDate, to: LocalDate, limit: Int = 400): List<Pair<Int, LocalDate>> {
        if (!repeating) return if (anchor in from..to) listOf(0 to anchor) else emptyList()
        val out = mutableListOf<Pair<Int, LocalDate>>()
        var n = Repeat.firstOnOrAfter(anchor, repeat, every, maxOf(from, anchor))
        while (out.size < limit) {
            val d = date(n)
            if (d > to || (until != null && d > until)) break
            out += n to d
            n++
        }
        return out
    }
}

/** Avisos de cuentas atrás y citas: «0» en el momento, «1d», «2d», «1w», «1m», «30min», «2h»… */
internal object Alerts {
    val presets = listOf("0", "1d", "2d", "1w", "1m")
    /** Los avisos de siempre (antes de poder elegirlos): el día antes y el mismo día. */
    val legacy = listOf("1d", "0")
    private val re = Regex("^(\\d{1,4})(min|h|d|w|m)?$")

    fun parse(code: String): Pair<Int, String>? {
        val m = re.matchEntire(code.trim()) ?: return null
        val n = m.groupValues[1].toInt()
        val u = m.groupValues[2].ifEmpty { "d" }
        return if (n == 0) 0 to "d" else n to u
    }

    fun days(n: Int) = if (n == 0) "0" else "${n}d"

    fun label(code: String): String {
        val (n, u) = parse(code) ?: return code
        if (n == 0) return "En el momento"
        val word = when (u) {
            "min" -> if (n == 1) "minuto" else "minutos"
            "h" -> if (n == 1) "hora" else "horas"
            "w" -> if (n == 1) "semana" else "semanas"
            "m" -> if (n == 1) "mes" else "meses"
            else -> if (n == 1) "día" else "días"
        }
        return "$n $word antes"
    }

    /** Momento del aviso. Sin hora del acontecimiento, los avisos por días van a [hour]. */
    fun at(day: LocalDate, time: LocalTime?, code: String, hour: Int): LocalDateTime? {
        val (n, u) = parse(code) ?: return null
        val base = LocalDateTime(day, time ?: LocalTime(hour.coerceIn(0, 23), 0))
        return when (u) {
            "min" -> HourMin.plusMinutes(base, -n)
            "h" -> HourMin.plusMinutes(base, -n * 60)
            "w" -> LocalDateTime(day.minus(n * 7, DateTimeUnit.DAY), base.time)
            "m" -> LocalDateTime(day.minus(n, DateTimeUnit.MONTH), base.time)
            else -> LocalDateTime(day.minus(n, DateTimeUnit.DAY), base.time)
        }
    }

    fun body(code: String, time: LocalTime?): String {
        val (n, u) = parse(code) ?: return ""
        val at = time?.let { " a las ${HourMin.text(it)}" }.orEmpty()
        return when {
            n == 0 -> if (time == null) "Es hoy" else "Es ahora (${HourMin.text(time)})"
            u == "min" -> "Empieza en $n min"
            u == "h" -> "Empieza en $n h"
            u == "d" && n == 1 -> "Es mañana$at"
            u == "d" -> "Faltan $n días"
            u == "w" -> if (n == 1) "Falta 1 semana" else "Faltan $n semanas"
            else -> if (n == 1) "Falta 1 mes" else "Faltan $n meses"
        }
    }
}

/** Cuentas atrás: ciclo actual, progreso de la cápsula y textos. */
internal object Countdowns {
    fun series(e: CountdownEvent): Series? = isoDate(e.date)?.let { Series(it, e.repeat, e.every, HourMin.parse(e.time)) }

    /** Ciclo actual (la ocurrencia que aún no ha pasado). En las de una sola vez es siempre 0. */
    fun index(e: CountdownEvent, now: LocalDateTime): Int = series(e)?.let { s -> if (s.repeating) s.index(now) ?: 0 else 0 } ?: 0

    /** Fecha de la ocurrencia actual (o la única, aunque haya pasado). */
    fun next(e: CountdownEvent, now: LocalDateTime): LocalDate? = series(e)?.date(index(e, now))

    fun isPast(e: CountdownEvent, now: LocalDateTime): Boolean = series(e)?.let { !it.repeating && it.passed(0, now) } ?: false

    /** Inicio del ciclo: en el primero, el día en que se creó; después, la ocurrencia anterior. */
    fun cycleStart(e: CountdownEvent, now: LocalDateTime): LocalDate? {
        val s = series(e) ?: return null
        val n = index(e, now)
        return if (n > 0) s.date(n - 1) else isoDate(e.start) ?: s.anchor
    }

    /** Cápsula: vacía lejos, llena al acercarse (por días; el día del acontecimiento, llena). */
    fun progress(e: CountdownEvent, now: LocalDateTime): Float {
        val target = next(e, now) ?: return 0f
        val start = cycleStart(e, now) ?: return 0f
        val total = start.daysUntil(target)
        val left = now.date.daysUntil(target)
        return if (left <= 0) 1f else if (total <= 0) 0f else (1f - left.toFloat() / total).coerceIn(0f, 0.999f)
    }

    /** Minutos que faltan a la ocurrencia actual teniendo en cuenta el cambio de horario de [tz]. */
    @OptIn(ExperimentalTime::class)
    fun minutesLeft(e: CountdownEvent, now: LocalDateTime, tz: TimeZone): Long? {
        val s = series(e) ?: return null
        val at = s.at(index(e, now))
        return (at.toInstant(tz) - now.toInstant(tz)).inWholeMinutes
    }

    /**
     * Lo que falta con segundos («3 d 04:05:06» o «04:05:06»), para «Mostrar segundos en las cuentas atrás».
     * Null si ya pasó. Sin hora, cuenta hasta las 00:00 del día.
     */
    @OptIn(ExperimentalTime::class)
    fun clockText(e: CountdownEvent, now: LocalDateTime, tz: TimeZone = TimeZone.currentSystemDefault()): String? {
        if (isPast(e, now)) return null
        val s = series(e) ?: return null
        val secs = (s.at(index(e, now)).toInstant(tz) - now.toInstant(tz)).inWholeSeconds
        if (secs < 0) return null
        fun two(n: Long) = n.toString().padStart(2, '0')
        val d = secs / 86_400
        return (if (d > 0) "$d d " else "") + "${two(secs % 86_400 / 3600)}:${two(secs % 3600 / 60)}:${two(secs % 60)}"
    }

    fun remainingText(e: CountdownEvent, now: LocalDateTime, tz: TimeZone = TimeZone.currentSystemDefault()): String {
        val target = next(e, now) ?: return ""
        val days = now.date.daysUntil(target)
        if (isPast(e, now)) return when (days) { 0 -> "Hoy (ya pasó)"; -1 -> "Fue ayer"; else -> "Hace ${-days} días" }
        val time = HourMin.parse(e.time)
        if (time != null && days <= 1) {
            val m = minutesLeft(e, now, tz) ?: 0
            if (m < 1) return "Ahora"
            if (m < 24 * 60) return if (m < 60) "En $m min" else "En ${m / 60} h ${(m % 60).toString().padStart(2, '0')} min"
        }
        return when (days) { 0 -> "Hoy"; 1 -> "Mañana"; else -> "$days días" }
    }

    fun whenText(e: CountdownEvent, now: LocalDateTime): String {
        val d = next(e, now) ?: return e.date
        return listOfNotNull(Format.date(d.toString()), e.time, if (Repeat.isOn(e.repeat)) Repeat.label(e.repeat, e.every) else null).joinToString(" · ")
    }
}

internal enum class TaskView(val label: String) {
    ALL("Todas"), TODAY("Hoy"), OVERDUE("Vencidas"), UPCOMING("Próximas"), UNDATED("Sin fecha"), DONE("Hechas")
}

/** [MIN10] es el «Posponer» corto: dura [AppData.snoozeMinutes] (10 min si no se cambia). */
internal enum class Snooze(val label: String) {
    MIN10("10 min"), HOUR("1 h"), TOMORROW("Mañana");

    fun label(shortMinutes: Int): String = if (this == MIN10) Prefs.minutesText(shortMinutes) else label
}

/** Tareas: vistas, completar (con repetición), posponer y momento del aviso. */
internal object Tasks {
    val priorities = listOf(0 to "Normal", 1 to "Alta", 2 to "Urgente")
    val order = compareBy<TaskItem>({ it.due ?: "9999" }, { it.time ?: "99" }, { -it.priority }, { it.createdAt })

    fun view(t: TaskItem, today: String): TaskView = when {
        t.done -> TaskView.DONE
        t.due == null -> TaskView.UNDATED
        t.due < today -> TaskView.OVERDUE
        t.due == today -> TaskView.TODAY
        else -> TaskView.UPCOMING
    }

    fun list(tasks: List<TaskItem>, v: TaskView, today: String): List<TaskItem> = when (v) {
        TaskView.ALL -> tasks.filter { !it.done }.sortedWith(order)
        TaskView.DONE -> tasks.filter { it.done }.sortedByDescending { it.doneAt ?: 0 }
        else -> tasks.filter { view(it, today) == v }.sortedWith(order)
    }

    /**
     * Marca o desmarca. Una tarea que se repite no se queda hecha: avanza al siguiente ciclo (desde el ancla, sin deriva)
     * y deja una copia hecha en el historial. Devuelve las tareas que sustituyen a [t].
     */
    fun toggle(t: TaskItem, today: LocalDate, now: Long): List<TaskItem> {
        if (t.done) return listOf(t.copy(done = false, doneAt = null))
        val due = isoDate(t.due)
        if (!Repeat.isOn(t.repeat) || due == null) return listOf(t.copy(done = true, doneAt = now, snoozeUntil = null))
        val anchor = isoDate(t.anchor) ?: due
        val after = maxOf(due.plus(1, DateTimeUnit.DAY), today)
        val next = Repeat.nth(anchor, t.repeat, t.every, Repeat.firstOnOrAfter(anchor, t.repeat, t.every, after))
        val doneCopy = t.copy(id = "${t.id}-${t.due}", done = true, doneAt = now, repeat = Repeat.NONE, anchor = null, snoozeUntil = null, nagMinutes = null)
        return listOf(t.copy(due = next.toString(), anchor = anchor.toString(), snoozeUntil = null), doneCopy)
    }

    /** Posponer solo mueve el aviso: no cambia la fecha ni avanza la repetición. */
    fun snooze(t: TaskItem, s: Snooze, now: LocalDateTime, hour: Int, shortMinutes: Int = 10): TaskItem {
        val at = when (s) {
            Snooze.MIN10 -> HourMin.plusMinutes(now, shortMinutes.coerceIn(1, 240))
            Snooze.HOUR -> HourMin.plusMinutes(now, 60)
            Snooze.TOMORROW -> LocalDateTime(now.date.plus(1, DateTimeUnit.DAY), HourMin.parse(t.time) ?: LocalTime(hour.coerceIn(0, 23), 0))
        }
        return t.copy(snoozeUntil = HourMin.iso(at))
    }

    /** Momento del aviso: el pospuesto o la fecha con su hora (o la hora general). */
    fun reminderAt(t: TaskItem, hour: Int): LocalDateTime? =
        HourMin.parseIso(t.snoozeUntil) ?: isoDate(t.due)?.let { LocalDateTime(it, HourMin.parse(t.time) ?: LocalTime(hour.coerceIn(0, 23), 0)) }

    fun whenText(t: TaskItem, today: String): String? {
        val due = t.due ?: return HourMin.parseIso(t.snoozeUntil)?.let { "Pospuesta a ${Format.date(it.date.toString())} ${HourMin.text(it.time)}" }
        val day = when { due == today -> "Hoy"; !t.done && due < today -> "Vencida · ${Format.date(due)}"; else -> Format.date(due) }
        return listOfNotNull(day, t.time, if (Repeat.isOn(t.repeat)) Repeat.label(t.repeat, t.every) else null,
            HourMin.parseIso(t.snoozeUntil)?.let { "pospuesta a las ${HourMin.text(it.time)}" }).joinToString(" · ")
    }
}

internal enum class CalKind(val label: String) { TASK("Tarea"), EVENT("Cuenta atrás"), ENTRY("Cita"), RECORD("Registro"), APPLE("Calendario de Apple") }

/** Lo que se ve en el calendario. [kindKey]: tipo de registro (para abrirlo). */
internal data class CalItem(
    val date: LocalDate,
    val time: String?,
    val title: String,
    val kind: CalKind,
    val refId: String,
    val done: Boolean = false,
    val detail: String = "",
    val kindKey: String = "",
)

internal object AgendaCalendar {
    fun entrySeries(e: CalendarEntry): Series? = isoDate(e.date)?.let { Series(it, e.repeat, e.every, HourMin.parse(e.time), isoDate(e.until)) }

    /** ¿Tiene la cita más de una fecha (repetición o fechas sueltas)? */
    fun repeats(e: CalendarEntry): Boolean = Repeat.isOn(e.repeat) || e.rule.isNotBlank() || e.rdates.isNotEmpty()

    /**
     * Fechas de la cita entre [from] y [to] (incluidos), como mucho [limit]: la regla completa (RRULE) si la tiene o la
     * repetición sencilla, más las fechas sueltas (RDATE) y sin las ocurrencias borradas (EXDATE).
     */
    fun entryDays(e: CalendarEntry, from: LocalDate, to: LocalDate, limit: Int = 400): List<LocalDate> {
        val start = isoDate(e.date) ?: return emptyList()
        val ex = e.exdates.toSet()
        val want = limit + ex.size
        val rule = RRules.parse(e.rule)
        val base = if (rule != null) RRules.expand(rule, start, from, to, want)
        else Series(start, e.repeat, e.every, null, isoDate(e.until)).between(from, to, want).map { it.second }
        val extra = e.rdates.mapNotNull(::isoDate).filter { it in from..to }
        return (base + extra).filter { it.toString() !in ex }.distinct().sorted().take(limit)
    }

    /** Las próximas [n] ocurrencias que no han pasado (sin hora duran todo el día). */
    fun upcoming(e: CalendarEntry, now: LocalDateTime, n: Int): List<LocalDate> {
        val time = HourMin.parse(e.time)
        return entryDays(e, now.date, now.date.plus(200, DateTimeUnit.YEAR), n + 1)
            .filter { d -> if (time == null) d >= now.date else LocalDateTime(d, time) >= now }.take(n)
    }

    /** Tareas, cuentas atrás (con sus repeticiones), citas y registros con fecha entre [from] y [to]. */
    // [apple]: eventos del Calendario de Apple (solo lectura y sin repetir lo que ya está en AllThis).
    fun items(d: AppData, from: LocalDate, to: LocalDate, apple: List<AppleEvent> = emptyList()): List<CalItem> {
        val out = mutableListOf<CalItem>()
        AppleMerge.visible(apple, d).forEach { e ->
            val day = isoDate(e.date) ?: return@forEach
            if (day in from..to) out += CalItem(day, if (e.allDay) null else e.time, e.title, CalKind.APPLE, e.id + "@" + e.date + "@" + e.time.orEmpty(),
                detail = listOf(e.calendar, e.place, e.endTime?.takeIf { !e.allDay }?.let { "hasta las $it" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "))
        }
        d.tasks.forEach { t ->
            val day = isoDate(t.due) ?: return@forEach
            if (day in from..to) out += CalItem(day, t.time, t.title, CalKind.TASK, t.id, t.done, if (t.done) "Hecha" else Tasks.priorities.first { it.first == t.priority.coerceIn(0, 2) }.second.takeIf { t.priority > 0 }.orEmpty())
        }
        d.events.forEach { e ->
            Countdowns.series(e)?.between(from, to)?.forEach { (_, day) -> out += CalItem(day, e.time, e.title, CalKind.EVENT, e.id, detail = if (Repeat.isOn(e.repeat)) Repeat.label(e.repeat, e.every) else "") }
        }
        d.calendar.forEach { c ->
            entryDays(c, from, to).forEach { day ->
                out += CalItem(day, c.time, c.title, CalKind.ENTRY, c.id, detail = listOf(c.place, c.endTime?.let { "hasta las $it" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "))
            }
        }
        d.records.forEach { r ->
            val day = isoDate(r.date) ?: return@forEach
            if (day in from..to) out += CalItem(day, null, r.title, CalKind.RECORD, r.id, r.done, RecordSpecs.kind(r.kind)?.tab.orEmpty(), kindKey = r.kind)
        }
        return out.sortedWith(compareBy<CalItem>({ it.date }, { it.time ?: "" }, { it.kind.ordinal }, { it.title.lowercase() }))
    }

    /** Lunes de la semana de [d]. */
    fun weekStart(d: LocalDate): LocalDate = d.minus(d.dayOfWeek.ordinal, DateTimeUnit.DAY)
}
