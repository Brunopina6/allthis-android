package com.allthis.core.organize

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

// =====================================================================================================
// Bloque A1 de la ampliación (Agenda): «¿Cuándo fue la última vez?», gestiones pendientes, recordatorios
// persistentes (insistencia con horas de descanso) y rutinas. Lógica pura, sin Android, probada en JVM.
// =====================================================================================================

// ---------------- Periodos («cada 3 meses») ----------------

enum class PeriodUnit(val one: String, val many: String) {
    DAYS("día", "días"), WEEKS("semana", "semanas"), MONTHS("mes", "meses"), YEARS("año", "años");
}

data class Every(val amount: Int, val unit: PeriodUnit) {
    init { require(amount > 0) }

    fun after(from: LocalDate): LocalDate = when (unit) {
        PeriodUnit.DAYS -> from.plusDays(amount.toLong())
        PeriodUnit.WEEKS -> from.plusWeeks(amount.toLong())
        PeriodUnit.MONTHS -> from.plusMonths(amount.toLong())
        PeriodUnit.YEARS -> from.plusYears(amount.toLong())
    }

    /** Días aproximados del periodo (para decidir cuándo «toca pronto»). */
    val approxDays: Long get() = when (unit) {
        PeriodUnit.DAYS -> amount.toLong()
        PeriodUnit.WEEKS -> amount * 7L
        PeriodUnit.MONTHS -> amount * 30L
        PeriodUnit.YEARS -> amount * 365L
    }

    val label: String get() = if (amount == 1) "Cada ${unit.one}" else "Cada $amount ${unit.many}"

    /** Forma guardada en la base de datos: «3:MONTHS». */
    val key: String get() = "$amount:${unit.name}"

    companion object {
        fun parse(key: String?): Every? {
            val (a, u) = key?.split(':')?.takeIf { it.size == 2 } ?: return null
            val n = a.toIntOrNull()?.takeIf { it > 0 } ?: return null
            return runCatching { Every(n, PeriodUnit.valueOf(u)) }.getOrNull()
        }
    }
}

// ---------------- ¿Cuándo fue la última vez? ----------------

enum class LastTimeState(val label: String) { NEVER("Nunca registrado"), OK("Al día"), SOON("Toca pronto"), DUE("Ya toca") }

object LastTime {
    /** «Hoy», «Ayer», «Hace 5 días», «Hace 3 semanas», «Hace 2 meses», «Hace 1 año y 2 meses». */
    fun since(last: LocalDate?, today: LocalDate): String {
        last ?: return "Nunca"
        val days = ChronoUnit.DAYS.between(last, today)
        if (days < 0) return "El ${last.dayOfMonth}/${last.monthValue}/${last.year}"
        if (days == 0L) return "Hoy"
        if (days == 1L) return "Ayer"
        if (days < 14) return "Hace $days días"
        val months = ChronoUnit.MONTHS.between(last, today)
        if (months < 2) return "Hace ${days / 7} semanas"
        if (months < 12) return "Hace $months meses"
        val years = months / 12
        val rest = months % 12
        val y = if (years == 1L) "1 año" else "$years años"
        return when (rest) {
            0L -> "Hace $y"
            1L -> "Hace $y y 1 mes"
            else -> "Hace $y y $rest meses"
        }
    }

    fun nextDue(last: LocalDate?, every: Every?): LocalDate? = if (last == null || every == null) null else every.after(last)

    /** «Toca pronto» en el último 15 % del periodo (al menos 1 día, como mucho 14). */
    fun state(last: LocalDate?, every: Every?, today: LocalDate): LastTimeState {
        last ?: return LastTimeState.NEVER
        val next = nextDue(last, every) ?: return LastTimeState.OK
        if (!today.isBefore(next)) return LastTimeState.DUE
        val margin = (every!!.approxDays * 15 / 100).coerceIn(1, 14)
        return if (!today.isBefore(next.minusDays(margin))) LastTimeState.SOON else LastTimeState.OK
    }

    /** Media de días entre registros (para sugerir un periodo). Null con menos de dos registros. */
    fun averageDays(dates: List<LocalDate>): Long? {
        val s = dates.distinct().sorted()
        if (s.size < 2) return null
        return ChronoUnit.DAYS.between(s.first(), s.last()) / (s.size - 1)
    }
}

// ---------------- Gestiones pendientes ----------------

enum class ErrandStatus(val label: String, val step: Int, val open: Boolean) {
    PENDING("Por empezar", 0, true),
    PREPARING("Preparando", 1, true),
    SUBMITTED("Presentada", 2, true),
    WAITING("Esperando respuesta", 3, true),
    IN_PROGRESS("En trámite", 3, true),
    RESOLVED("Resuelta", 4, false),
    CANCELLED("Cancelada", 4, false);

    companion object { fun of(key: String?) = entries.firstOrNull { it.name == key } ?: PENDING }
}

enum class ErrandPriority(val label: String) {
    LOW("Baja"), NORMAL("Normal"), HIGH("Alta");
    companion object { fun of(key: String?) = entries.firstOrNull { it.name == key } ?: NORMAL }
}

object Errands {
    const val STEPS = 4

    /** Avance para la cápsula (0..1). Cancelada no cuenta como completada. */
    fun progress(status: ErrandStatus): Float = if (status == ErrandStatus.CANCELLED) 0f else status.step.toFloat() / STEPS

    /** Fecha a partir de la cual «no hay respuesta»: desde que se presentó o se quedó esperando, más los días de margen. */
    fun noResponseDate(waitingSince: LocalDate?, responseDays: Int?): LocalDate? =
        if (waitingSince == null || responseDays == null || responseDays <= 0) null else waitingSince.plusDays(responseDays.toLong())

    fun isWaiting(status: ErrandStatus) = status == ErrandStatus.SUBMITTED || status == ErrandStatus.WAITING || status == ErrandStatus.IN_PROGRESS

    /** Estado del plazo límite (reutiliza los estados de plazos). Null si no tiene límite o ya está cerrada. */
    fun deadline(limit: LocalDate?, status: ErrandStatus, today: LocalDate): Deadline? =
        if (limit == null || !status.open) null else Deadlines.of(limit, today, soonDays = 7)

    /** Orden de la lista: abiertas primero; dentro, prioridad alta y luego el plazo más cercano. */
    fun sortKey(status: ErrandStatus, priority: ErrandPriority, limit: LocalDate?): String =
        "${if (status.open) 0 else 1}-${2 - priority.ordinal}-${limit ?: "9999-12-31"}"
}

// ---------------- Recordatorios persistentes ----------------

/** Horas de descanso: no se insiste entre [startMinute] y [endMinute] (pueden cruzar la medianoche). */
data class QuietHours(val startMinute: Int, val endMinute: Int) {
    fun contains(t: LocalTime): Boolean {
        val m = t.hour * 60 + t.minute
        return if (startMinute == endMinute) false
        else if (startMinute < endMinute) m in startMinute until endMinute
        else m >= startMinute || m < endMinute
    }

    /** Primer momento fuera del descanso a partir de [at]. */
    fun after(at: LocalDateTime): LocalDateTime {
        if (!contains(at.toLocalTime())) return at
        val end = LocalTime.of(endMinute / 60, endMinute % 60)
        val sameDay = at.toLocalDate().atTime(end)
        return if (sameDay.isAfter(at)) sameDay else sameDay.plusDays(1)
    }

    companion object { val DEFAULT = QuietHours(22 * 60, 8 * 60) }
}

/**
 * Insistencia de un recordatorio hasta que se completa. [intervalMinutes]: cada cuánto se repite;
 * [maxRepeats]: límite (nunca infinito); [escalate]: cada dos repeticiones el intervalo se reduce a la mitad (mínimo 5 min).
 * Cerrar la notificación NO completa ni pospone: solo «Hecho» completa y «Posponer» mueve la hora.
 */
data class Persistence(val intervalMinutes: Int, val maxRepeats: Int = DEFAULT_MAX, val escalate: Boolean = false) {
    companion object {
        const val DEFAULT_MAX = 12
        const val MIN_INTERVAL = 5
        val PRESETS = listOf(5 to "Cada 5 min", 15 to "Cada 15 min", 60 to "Cada hora", 1440 to "Cada día")
    }
}

object Nag {
    fun interval(p: Persistence, count: Int): Int {
        val base = p.intervalMinutes.coerceAtLeast(Persistence.MIN_INTERVAL)
        if (!p.escalate) return base
        val halvings = (count / 2).coerceAtMost(10)
        return (base shr halvings).coerceAtLeast(Persistence.MIN_INTERVAL)
    }

    /**
     * Siguiente aviso tras haber avisado [count] veces (el primero, a su hora, es count = 0 → aún no ha insistido).
     * Null si se alcanzó el límite. Nunca cae en horas de descanso.
     */
    fun next(now: LocalDateTime, p: Persistence, count: Int, quiet: QuietHours?): LocalDateTime? {
        if (count >= p.maxRepeats) return null
        val at = now.plusMinutes(interval(p, count).toLong())
        return quiet?.after(at) ?: at
    }
}

// ---------------- Rutinas ----------------

enum class RoutineKind(val label: String, val defaultMinute: Int, val defaultDays: Int, val steps: List<String>) {
    MORNING("Mañana", 7 * 60 + 30, Routines.EVERY_DAY, listOf("Beber agua", "Hacer la cama", "Revisar la agenda de hoy")),
    NIGHT("Noche", 22 * 60 + 30, Routines.EVERY_DAY, listOf("Preparar la ropa de mañana", "Cargar el móvil", "Revisar la alarma")),
    WORK("Trabajo", 8 * 60 + 30, Routines.WEEKDAYS, listOf("Revisar correo y tareas", "Elegir las 3 prioridades del día")),
    CLEANING("Limpieza", 10 * 60, Routines.WEEKEND, listOf("Aspirar", "Baño", "Cocina", "Sacar la basura")),
    STUDY("Estudio", 18 * 60, Routines.WEEKDAYS, listOf("Repasar lo de ayer", "Bloque de estudio", "Apuntar dudas")),
    SPORT("Deporte", 19 * 60, Routines.mask(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY), listOf("Calentar", "Entrenamiento", "Estirar")),
    WEEKEND("Fin de semana", 10 * 60, Routines.WEEKEND, listOf("Planificar la semana", "Compra semanal")),
    CUSTOM("Personalizada", 9 * 60, Routines.EVERY_DAY, emptyList());

    companion object { fun of(key: String?) = entries.firstOrNull { it.name == key } ?: CUSTOM }
}

object Routines {
    const val EVERY_DAY = 0b1111111
    const val WEEKDAYS = 0b0011111
    const val WEEKEND = 0b1100000

    /** Bit 0 = lunes … bit 6 = domingo. */
    fun mask(vararg days: DayOfWeek): Int = days.fold(0) { acc, d -> acc or (1 shl (d.value - 1)) }
    fun has(mask: Int, d: DayOfWeek) = mask and (1 shl (d.value - 1)) != 0

    fun label(mask: Int): String = when (mask and EVERY_DAY) {
        EVERY_DAY -> "Todos los días"
        WEEKDAYS -> "De lunes a viernes"
        WEEKEND -> "Fines de semana"
        0 -> "Ningún día"
        else -> DayOfWeek.entries.filter { has(mask, it) }.joinToString(", ") { SHORT[it.value - 1] }
    }
    private val SHORT = listOf("L", "M", "X", "J", "V", "S", "D")

    /** Próxima vez estrictamente después de [after] (hasta una semana vista). Null si no tiene días. */
    fun next(mask: Int, minute: Int, after: LocalDateTime): LocalDateTime? {
        if (mask and EVERY_DAY == 0) return null
        val time = LocalTime.of(minute / 60 % 24, minute % 60)
        for (i in 0..7) {
            val d = after.toLocalDate().plusDays(i.toLong())
            val at = d.atTime(time)
            if (has(mask, d.dayOfWeek) && at.isAfter(after)) return at
        }
        return null
    }

    /** ¿Le toca hoy? */
    fun isDue(mask: Int, day: LocalDate) = has(mask, day.dayOfWeek)
}
