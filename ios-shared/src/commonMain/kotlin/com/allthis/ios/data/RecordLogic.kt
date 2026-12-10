package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.monthsUntil
import kotlinx.datetime.plus

// =====================================================================================================
// Cálculos de las secciones de registros que en Android están en core-organize (Planner.kt, Records.kt,
// Organize.kt, Cycle.kt). Lógica pura, sin pantallas; se prueba en el ordenador (RegistrosRevisionTest).
// Claves de [Rec.extra] que usan: ver cada objeto. Ninguna cambia los campos que ya existían.
// =====================================================================================================

/** Horas de las tomas de medicación (como `DoseTimes` de Android). AllThis solo recuerda: nunca calcula ni cambia dosis. */
object Doses {
    /** «8, 14:30 y 22h». */
    internal const val TIMES = "times"
    /** «Sí» (o vacío) / «No»: avisar en cada toma. */
    internal const val NOTIFY = "notify"
    /** Tomas que se programan como mucho por medicamento (iOS guarda 64 avisos en total). */
    internal const val MAX_PER_MED = 8

    private val token = Regex("(\\d{1,2})(?:[:.h](\\d{2}))?")

    /** «8, 14:30 y 22h» → 08:00, 14:30, 22:00. Lo que no es una hora válida se ignora. */
    fun parse(text: String): List<LocalTime> =
        token.findAll(text).mapNotNull { m ->
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].ifBlank { "0" }.toInt()
            if (h in 0..23 && min in 0..59) LocalTime(h, min) else null
        }.distinct().sorted().toList()

    fun times(r: Rec): List<LocalTime> = parse(r.x(TIMES))
    fun format(times: List<LocalTime>): String = times.joinToString(", ") { HourMin.text(it) }
    fun notify(r: Rec): Boolean = r.x(NOTIFY) != "No"

    /** ¿Se toma ese día? Entre «Desde» (si tiene) y «Hasta» (si tiene), ambos incluidos. */
    fun active(r: Rec, day: LocalDate): Boolean {
        val start = Days.parse(r.date)
        val end = Days.parse(r.endDate)
        return (start == null || day >= start) && (end == null || day <= end)
    }

    /** Tomas entre [from] (incluida) y [until] (excluida), solo en los días del tratamiento. */
    fun upcoming(r: Rec, from: LocalDateTime, until: LocalDateTime): List<LocalDateTime> {
        val ts = times(r)
        if (ts.isEmpty() || until <= from) return emptyList()
        val out = mutableListOf<LocalDateTime>()
        var day = from.date
        while (day <= until.date) {
            if (active(r, day)) for (t in ts) {
                val at = LocalDateTime(day, t)
                if (at >= from && at < until) out += at
            }
            day = day.plus(1, DateTimeUnit.DAY)
        }
        return out
    }

    /** Próxima toma desde [now] (en los próximos 2 días), o null. */
    fun next(r: Rec, now: LocalDateTime): LocalDateTime? =
        upcoming(r, now, LocalDateTime(now.date.plus(2, DateTimeUnit.DAY), LocalTime(0, 0))).firstOrNull()
}

/** «¿Cuándo fue la última vez?» (como `LastTime` de Android). */
object LastTimes {
    /** «Hoy», «Ayer», «Hace 5 días», «Hace 3 semanas», «Hace 2 meses», «Hace 1 año y 2 meses». */
    fun since(last: LocalDate?, today: LocalDate): String {
        last ?: return "Nunca"
        val days = last.daysUntil(today)
        if (days < 0) return "El ${Format.date(last.toString())}"
        if (days == 0) return "Hoy"
        if (days == 1) return "Ayer"
        if (days < 14) return "Hace $days días"
        val months = last.monthsUntil(today)
        if (months < 2) return "Hace ${days / 7} semanas"
        if (months < 12) return "Hace $months meses"
        val years = months / 12
        val rest = months % 12
        val y = if (years == 1) "1 año" else "$years años"
        return when (rest) {
            0 -> "Hace $y"
            1 -> "Hace $y y 1 mes"
            else -> "Hace $y y $rest meses"
        }
    }

    /** Margen de «toca pronto»: el último 15 % del periodo (al menos 1 día, como mucho 14). */
    fun margin(everyDays: Int): Int = (everyDays * 15 / 100).coerceIn(1, 14)

    /** Media de días entre las veces hechas (historial y última fecha). Null con menos de dos. */
    fun averageDays(r: Rec): Int? {
        val s = (r.history + listOfNotNull(r.date)).mapNotNull { Days.parse(it) }.distinct().sorted()
        if (s.size < 2) return null
        return s.first().daysUntil(s.last()) / (s.size - 1)
    }

    fun badge(r: Rec, today: LocalDate): Badge {
        val last = Days.parse(r.date) ?: return Badge("Nunca registrado", Tone.INFO)
        val next = LastTimeEvery.next(r) ?: return Badge(since(last, today), Tone.INFO)
        val every = LastTimeEvery.approxDays(r) ?: 1
        val left = today.daysUntil(next)
        return when {
            left < 0 -> Badge("Ya toca (${-left} d de retraso)", Tone.BAD)
            left == 0 -> Badge("Ya toca hoy", Tone.WARN)
            left <= margin(every) -> Badge("Toca pronto · ${Days.inDays(left)}", Tone.WARN)
            else -> Badge("Al día · ${Days.inDays(left)}", Tone.GOOD)
        }
    }
}

/** Rutinas: qué días tocan y a qué hora (como `Routines` de Android). */
object RoutineDays {
    internal const val DAYS = "days"
    internal const val TIME = "time"
    val options = listOf("Todos los días", "De lunes a viernes", "Fines de semana", "Lunes, miércoles y viernes", "Martes y jueves")

    fun isDue(r: Rec, day: LocalDate): Boolean {
        val d = day.dayOfWeek
        val weekend = d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY
        return when (r.x(DAYS)) {
            "De lunes a viernes" -> !weekend
            "Fines de semana" -> weekend
            "Lunes, miércoles y viernes" -> d == DayOfWeek.MONDAY || d == DayOfWeek.WEDNESDAY || d == DayOfWeek.FRIDAY
            "Martes y jueves" -> d == DayOfWeek.TUESDAY || d == DayOfWeek.THURSDAY
            else -> true
        }
    }

    fun time(r: Rec): LocalTime? = HourMin.parse(r.x(TIME))

    /** Días que tocaban seguidos y se hicieron, hasta hoy (si hoy aún no está hecha, cuenta desde el anterior). */
    fun streak(r: Rec, today: LocalDate): Int {
        val done = r.history.toSet()
        var day = today
        if (!isDue(r, day) || day.toString() !in done) day = day.plus(-1, DateTimeUnit.DAY)
        var n = 0
        var guard = 0
        while (guard++ < 400) {
            if (isDue(r, day)) { if (day.toString() in done) n++ else break }
            day = day.plus(-1, DateTimeUnit.DAY)
        }
        return n
    }

    fun steps(r: Rec): Int = r.note.lines().count { it.isNotBlank() }
}

/** Gestiones pendientes: prioridad, plazo y «sin respuesta» (como `Errands` de Android). */
object ErrandCalc {
    internal const val PRIORITY = "priority"
    internal const val SENT = "sent"
    internal const val RESPONSE_DAYS = "respDays"
    val statuses = listOf("Pendiente", "Presentada", "En trámite", "Esperando respuesta", "Resuelta", "Cancelada")
    val priorities = listOf("Normal", "Alta", "Baja")
    private val waiting = setOf("Presentada", "En trámite", "Esperando respuesta")

    fun closed(r: Rec) = r.done || r.status == "Resuelta" || r.status == "Cancelada"
    /** Presentada, en trámite o esperando respuesta: cuenta el plazo de respuesta (como `Errands.isWaiting`). */
    fun isWaiting(status: String) = status in waiting

    /**
     * Al guardar (como `ErrandRepository.save` y `setStatus` de Android): en un estado de espera, «Presentada o esperando
     * desde» se pone hoy si está vacío; y al pasar de un estado que no es de espera a uno que sí, vuelve a empezar hoy,
     * salvo que se haya cambiado a mano en el formulario. Se puede editar después.
     */
    fun fillSent(prev: Rec?, r: Rec, today: LocalDate): Rec {
        if (r.kind != "errand" || !isWaiting(r.status)) return r
        val sent = r.x(SENT)
        val restart = prev != null && !isWaiting(prev.status) && sent == prev.x(SENT)
        return if (sent.isBlank() || restart) r.copy(extra = r.extra + (SENT to today.toString())) else r
    }
    fun rank(r: Rec) = when (r.x(PRIORITY)) { "Alta" -> 0; "Baja" -> 2; else -> 1 }

    /** Desde este día «no hay respuesta»: presentada o esperando desde [SENT] más [RESPONSE_DAYS] días. */
    fun noResponseDay(r: Rec): String? {
        if (closed(r) || r.status !in waiting) return null
        val n = r.x(RESPONSE_DAYS).trim().toIntOrNull()?.takeIf { it > 0 } ?: return null
        return Days.plus(r.x(SENT).ifBlank { null }, n)
    }

    fun badge(r: Rec, today: LocalDate): Badge {
        if (closed(r)) return Badge(if (r.status == "Cancelada") "Cancelada" else "Resuelta", if (r.status == "Cancelada") Tone.INFO else Tone.GOOD)
        val deadline = Days.dueBadge(r.date, today, "Plazo", 7)
        if (deadline != null && deadline.tone != Tone.INFO) return deadline
        val nr = noResponseDay(r)
        if (nr != null && nr <= today.toString()) return Badge("Sin respuesta desde el ${Format.date(nr)}", Tone.WARN)
        return deadline ?: Badge(r.status.ifBlank { "Pendiente" } + if (rank(r) == 0) " · prioridad alta" else "", if (rank(r) == 0) Tone.WARN else Tone.INFO)
    }
}

/** Hábitos y objetivos (como `Streaks` y `Goals` de Android). */
object HabitCalc {
    fun best(history: List<String>): Int {
        var best = 0; var run = 0; var prev: LocalDate? = null
        for (d in history.mapNotNull { Days.parse(it) }.distinct().sorted()) {
            run = if (prev != null && prev.plus(1, DateTimeUnit.DAY) == d) run + 1 else 1
            best = maxOf(best, run); prev = d
        }
        return best
    }

    /** Días marcados de los últimos [window] días (incluido hoy). */
    fun doneInLast(history: List<String>, today: LocalDate, window: Int = 7): Int {
        val from = today.plus(-(window - 1), DateTimeUnit.DAY)
        return history.mapNotNull { Days.parse(it) }.toSet().count { it in from..today }
    }

    /** Progreso de 0 a 100 (acotado). */
    fun percent(progress: Double, target: Double): Int = if (target <= 0) 0 else (progress.coerceAtLeast(0.0) * 100 / target).toInt().coerceIn(0, 100)
}

/** Familia: cumpleaños (el 29 de febrero se celebra el 28 en años no bisiestos) y edad que cumple. */
object FamilyCalc {
    val yearly = setOf("Cumpleaños", "Aniversario", "Santo")

    /** Próxima vez que toca, hoy incluido. Las fechas sueltas (cole, cita…) no se repiten. */
    fun next(r: Rec, today: LocalDate): LocalDate? = if (r.status in yearly) Days.nextYearly(r.date, today) else Days.parse(r.date)

    /** Años que cumple (o que hace del aniversario) la próxima vez. */
    fun turning(r: Rec, today: LocalDate): Int? {
        if (r.status !in setOf("Cumpleaños", "Aniversario")) return null
        val d = Days.parse(r.date) ?: return null
        val n = next(r, today) ?: return null
        return (n.year - d.year).takeIf { it in 1..130 }
    }
}

/** Ficha de emergencia: apartados en el orden de Android. */
object EmergencyCard {
    val sections = listOf("Grupo sanguíneo", "Alergia", "Enfermedad", "Medicación", "Contacto de emergencia", "Médico", "Seguro médico", "Otros datos")
    fun order(r: Rec): Int = sections.indexOf(r.status).let { if (it < 0) sections.size else it }
}

/** Teléfono para llamar desde la ficha (solo cifras y «+»), o null si no parece un número. */
object Phone {
    fun dialable(text: String): String? {
        val t = text.filter { it.isDigit() || it == '+' }
        return t.takeIf { it.count(Char::isDigit) >= 3 }
    }
}

/**
 * Previsión del ciclo con el propio historial (como `CycleMath` de Android): media de los últimos 6 ciclos plausibles
 * (15–60 días), con 28 días por defecto hasta tener 2 ciclos completos. Es una estimación: nunca un método anticonceptivo.
 */
data class CycleForecast(
    val cycleLength: Int,
    val periodLength: Int,
    val fromHistory: Boolean,
    val lastStart: LocalDate,
    /** Próxima regla estimada (con retraso, hoy). */
    val nextStart: LocalDate,
    /** Primera fecha esperada (sin mover por el retraso). */
    val expected: LocalDate,
    val lateDays: Int,
    val cycleDay: Int,
    val fertileStart: LocalDate,
    val fertileEnd: LocalDate,
)

/** Recordatorios que no caben en el aviso único de [KindSpec.reminder]: tomas, rutinas, gestiones sin respuesta y ciclo. */
internal object RecordReminders {
    /**
     * [body] oculta el texto si la sección está protegida. Devuelve (grupo, aviso). [dry] recibe cuándo se acaban los avisos sueltos
     * de algo que sigue después (para el aviso de seguridad, [Watchdog]).
     * Desde el 10-dic (plan 3.2 b), las tomas sin fecha de fin y las rutinas van con avisos que iOS repite solo ([RepeatRule]): siguen
     * llegando aunque no se abra AllThis. Con fecha de fin, avisos sueltos (no avisa de un tratamiento ya terminado).
     */
    fun plan(d: AppData, now: LocalDateTime, body: (String, String) -> String, dry: (LocalDateTime) -> Unit = {}): List<Pair<String, PlannedReminder>> {
        val out = mutableListOf<Pair<String, PlannedReminder>>()
        val p = ReminderPlan.PREFIX
        val time = LocalTime(d.reminderHour.coerceIn(0, 23), 0)
        val until = LocalDateTime(now.date.plus(2, DateTimeUnit.DAY), LocalTime(0, 0))
        d.records.forEach { r ->
            when (r.kind) {
                "med" -> if (Doses.notify(r)) {
                    val text = "Toma: ${r.title}" + r.place.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                    if (RepeatingReminders.doseRepeats(r, now.date)) {
                        RepeatingReminders.doses(d, r, now).forEach { (rule, at) ->
                            out += "dose.${r.id}" to PlannedReminder("${p}rec.${r.id}.dose.cada.${rule.key}", "Medicación", body("health.main", text), at, repeat = rule)
                        }
                    } else {
                        // Ventana de 2 días desde hoy o, si el tratamiento empieza más tarde, desde el día que empieza (revisión del
                        // 10-dic: si no, una toma que empieza pasado mañana se quedaba sin ningún aviso).
                        val start = Days.parse(r.date)
                        val from = if (start != null && start > now.date) LocalDateTime(start, LocalTime(0, 0)) else now
                        val to = if (from == now) until else LocalDateTime(start!!.plus(2, DateTimeUnit.DAY), LocalTime(0, 0))
                        val loose = Doses.upcoming(r, from, to).take(Doses.MAX_PER_MED)
                        loose.forEach { at ->
                            out += "dose.${r.id}" to PlannedReminder("${p}rec.${r.id}.dose.${at.date}T${HourMin.text(at.time)}", "Medicación", body("health.main", text), at)
                        }
                        // El tratamiento sigue después de la ventana: el aviso de seguridad tiene que llegar antes de quedarse sin avisos.
                        if (loose.isNotEmpty() && Doses.active(r, to.date)) dry(loose.last())
                    }
                }
                "routine" -> {
                    val t = RoutineDays.time(r) ?: return@forEach
                    if (r.done) return@forEach
                    // Repetitivo salvo que hoy toque, ya esté hecha y aún no haya pasado su hora (iOS la avisaría igual).
                    val repeating = RepeatingReminders.routineRepeats(d, r, t, now)
                    if (repeating) RepeatingReminders.routines(d, r, t, now).forEach { (rule, at) ->
                        val steps = RoutineDays.steps(r)
                        val text = "Toca: ${r.title}" + if (steps > 0) " ($steps paso${if (steps == 1) "" else "s"})" else ""
                        out += "routine.${r.id}" to PlannedReminder("${p}rec.${r.id}.routine.cada.${rule.key}", "Rutina", body("agenda.routines", text), at, repeat = rule)
                    }
                    var lastLoose: LocalDateTime? = null
                    var first = true
                    // Sin repetitivos (hoy ya hecha), si no vuelve a tocar en los 2 días siguientes se busca el siguiente día que toca
                    // dentro de una semana (revisión del 10-dic: «Lunes, miércoles y viernes» hecha el viernes se quedaba sin avisos).
                    for (i in 0..7) {
                        if (i > 2 && (repeating || lastLoose != null)) break
                        val day = now.date.plus(i, DateTimeUnit.DAY)
                        if (!RoutineDays.isDue(r, day) || day.toString() in r.history) continue
                        val steps = RoutineDays.steps(r)
                        val text = "Toca: ${r.title}" + if (steps > 0) " ($steps paso${if (steps == 1) "" else "s"})" else ""
                        val at = LocalDateTime(day, t)
                        if (!repeating) { out += "routine.${r.id}" to PlannedReminder("${p}rec.${r.id}.routine.$day", "Rutina", body("agenda.routines", text), at); lastLoose = at }
                        // Insistencia (como Android): solo la próxima vez que toca, como mucho 6 veces y nunca en las horas de descanso.
                        val every = RoutineSteps.nagMinutes(r)
                        if (first && every != null) for (k in 1..RoutineSteps.NAG_MAX) {
                            val n = HourMin.plusMinutes(at, every * k)
                            if (d.quietOn && Quiet.contains(n.time, d.quietFrom, d.quietTo)) continue
                            out += "routine.${r.id}" to PlannedReminder("${p}rec.${r.id}.routine.$day.n$k", "Rutina sin hacer", body("agenda.routines", text), n)
                        }
                        first = false
                    }
                    // Bucle de 3 días (hoy ya hecha): la rutina sigue, así que el aviso de seguridad llega tras el último.
                    lastLoose?.let(dry)
                }
                // Fin de la garantía de un objeto del inventario: 30 días antes (u hoy si queda menos), como Android.
                "inventory" -> {
                    // Los demás mantenimientos con aviso (el más urgente ya va en `rec.<id>`, con [KindSpec.reminder]).
                    InventoryMaint.reminders(r, now.date).drop(1).forEach { (m, day) ->
                        out += "maint.${r.id}.${m.id}" to PlannedReminder("${p}rec.${r.id}.maint.${m.id}", "AllThis", body("home.inventory", InventoryMaint.reminderText(r, m)), LocalDateTime(day, time))
                    }
                    val day = InventoryMore.warrantyNoticeDay(r, now.date) ?: return@forEach
                    val end = InventoryMore.warrantyEnd(r) ?: return@forEach
                    out += "warranty.inv.${r.id}" to PlannedReminder("${p}rec.${r.id}.warranty", "Garantía", body("home.inventory", "La garantía de ${r.title} acaba el ${Format.date(end.toString())}"), LocalDateTime(day, time))
                }
                "errand" -> {
                    val day = ErrandCalc.noResponseDay(r)?.let { Days.parse(it) } ?: return@forEach
                    val at = LocalDateTime(maxOf(day, now.date), time)
                    out += "errand.nr.${r.id}" to PlannedReminder("${p}rec.${r.id}.noresp", "Gestión sin respuesta", body("agenda.errands", "Sin respuesta: ${r.title}. ¿Reclamas o llamas?"), at)
                }
            }
        }
        // Itinerario (si se pide), citas médicas con su hora y citas de las mascotas.
        out += ListReminders.plan(d, now, body)
        // Ciclo: solo si se activa; el texto dice de qué es solo si se pide (como en Android).
        if (d.cycleReminder) {
            val f = Cycle.forecast(d.records.filter { it.kind == "period" || it.kind == "cycleday" }, now.date)
            if (f != null && f.lateDays == 0) {
                val day = f.nextStart.plus(-1, DateTimeUnit.DAY)
                val text = if (d.cycleReminderSay) "Tu periodo podría empezar mañana" else "Recordatorio de AllThis"
                out += "cycle" to PlannedReminder("${p}cycle.${f.nextStart}", "AllThis", if (d.cycleReminderSay) body("health.cycle", text) else text, LocalDateTime(day, time))
            }
        }
        return out
    }
}
