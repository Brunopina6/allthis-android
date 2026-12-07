package com.allthis.core.organize

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

// =====================================================================================================
// 0.9.20 · NODE-FIC · Fichaje manual y horas. Lógica pura, sin Android, probada en JVM.
// Un fichaje que cruza la medianoche cuenta entero en el día de entrada. Un fichaje (o una pausa) abierto
// cuenta hasta «ahora». Las horas se suman en segundos y se pasan a minutos completos al final.
// =====================================================================================================

/** Una pausa dentro de un fichaje; [end] = null mientras sigue en pausa. */
data class ClockPause(val start: LocalDateTime, val end: LocalDateTime?)

/** Un fichaje: entrada, salida (null = abierto) y pausas. */
data class ClockShift(val start: LocalDateTime, val end: LocalDateTime?, val pauses: List<ClockPause> = emptyList()) {
    val day: LocalDate get() = start.toLocalDate()
    val isOpen get() = end == null
    val onPause get() = end == null && pauses.any { it.end == null }
}

/** Horas de un día de la semana. */
data class ClockDay(val date: LocalDate, val minutes: Long, val shifts: Int)

/** Resumen de una semana: lunes a domingo, total, jornada contratada y diferencia (positiva = horas de más). */
data class ClockWeek(val monday: LocalDate, val days: List<ClockDay>, val totalMinutes: Long, val contractedMinutes: Long) {
    val diffMinutes get() = totalMinutes - contractedMinutes
}

object WorkClock {
    const val DEFAULT_WEEK_MINUTES = 40L * 60

    private fun seconds(a: LocalDateTime, b: LocalDateTime) = Duration.between(a, b).seconds.coerceAtLeast(0)

    /** Segundos de pausa dentro del fichaje (cada pausa recortada a la entrada y la salida). */
    fun pauseSeconds(s: ClockShift, now: LocalDateTime): Long {
        val shiftEnd = s.end ?: now
        return s.pauses.sumOf { p ->
            val a = maxOf(p.start, s.start)
            val b = minOf(p.end ?: now, shiftEnd)
            if (b.isAfter(a)) seconds(a, b) else 0L
        }
    }

    /** Minutos trabajados: de la entrada a la salida (o a ahora, si sigue abierto) menos las pausas. */
    fun workedMinutes(s: ClockShift, now: LocalDateTime): Long =
        ((seconds(s.start, s.end ?: now) - pauseSeconds(s, now)).coerceAtLeast(0)) / 60

    fun pauseMinutes(s: ClockShift, now: LocalDateTime): Long = pauseSeconds(s, now) / 60

    /** Minutos por día (el de entrada de cada fichaje). */
    fun perDay(shifts: List<ClockShift>, now: LocalDateTime): Map<LocalDate, Long> =
        shifts.groupBy { it.day }.mapValues { (_, l) -> l.sumOf { workedMinutes(it, now) } }

    /** Semana de [anyDay] (lunes a domingo) con sus horas y la diferencia con la jornada contratada. */
    fun week(shifts: List<ClockShift>, anyDay: LocalDate, now: LocalDateTime, contractedMinutes: Long = DEFAULT_WEEK_MINUTES): ClockWeek {
        val days = WeekPlan.days(anyDay)
        val inWeek = shifts.filter { it.day in days }
        val per = perDay(inWeek, now)
        val list = days.map { d -> ClockDay(d, per[d] ?: 0L, inWeek.count { it.day == d }) }
        return ClockWeek(days.first(), list, list.sumOf { it.minutes }, contractedMinutes)
    }

    /**
     * Construye un fichaje a partir de lo que se escribe a mano: el día de entrada y horas en minutos del día.
     * Si la salida (o una pausa) es anterior a la entrada, es del día siguiente (cruza la medianoche).
     */
    fun resolve(day: LocalDate, startMinute: Int, endMinute: Int?, pauses: List<Pair<Int, Int?>> = emptyList()): ClockShift {
        fun at(m: Int): LocalDateTime {
            val base = day.atTime(LocalTime.of(m / 60, m % 60))
            return if (m < startMinute) base.plusDays(1) else base
        }
        val start = day.atTime(LocalTime.of(startMinute / 60, startMinute % 60))
        return ClockShift(start, endMinute?.let { e -> if (e == startMinute) start.plusDays(1) else at(e) }, pauses.map { (a, b) -> ClockPause(at(a), b?.let { at(it) }) })
    }

    /**
     * Comprueba un fichaje antes de guardarlo. Devuelve el aviso o null si está bien:
     * salida después de la entrada y como mucho 24 h; pausas dentro del fichaje, sin solaparse y solo una abierta;
     * sin solaparse con otros fichajes; nada en el futuro.
     */
    fun check(s: ClockShift, others: List<ClockShift>, now: LocalDateTime): String? {
        if (s.start.isAfter(now)) return "La entrada no puede ser en el futuro"
        s.end?.let { e ->
            if (!e.isAfter(s.start)) return "La salida tiene que ser después de la entrada"
            if (Duration.between(s.start, e).toHours() >= 24) return "Un fichaje no puede durar 24 horas o más"
            if (e.isAfter(now)) return "La salida no puede ser en el futuro"
        }
        val end = s.end ?: now
        val sortedPauses = s.pauses.sortedBy { it.start }
        sortedPauses.forEach { p ->
            if (p.start.isBefore(s.start) || p.start.isAfter(end)) return "Cada pausa tiene que estar dentro del fichaje"
            p.end?.let { pe -> if (!pe.isAfter(p.start)) return "Una pausa termina antes de empezar"; if (pe.isAfter(end)) return "Cada pausa tiene que estar dentro del fichaje" }
            if (p.end == null && s.end != null) return "Termina la pausa antes de fichar la salida"
        }
        if (sortedPauses.count { it.end == null } > 1) return "Solo puede haber una pausa sin terminar"
        sortedPauses.zipWithNext().forEach { (a, b) -> if (a.end == null || b.start.isBefore(a.end)) return "Las pausas se solapan" }
        if (s.end == null && others.any { it.end == null }) return "Ya hay un fichaje abierto: ficha la salida primero"
        others.forEach { o ->
            val oEnd = o.end ?: now
            if (s.start.isBefore(oEnd) && o.start.isBefore(end)) return "Se solapa con otro fichaje del ${o.day.dayOfMonth}/${o.day.monthValue}"
        }
        return null
    }

    /** «7 h 05 min», «45 min», «8 h». */
    fun format(minutes: Long): String {
        val m = kotlin.math.abs(minutes)
        val h = m / 60; val r = m % 60
        val s = when { h == 0L -> "$r min"; r == 0L -> "$h h"; else -> "$h h %02d min".format(r) }
        return if (minutes < 0) "−$s" else s
    }

    /** Diferencia con la jornada: «+2 h 30 min de más», «faltan 3 h», «justo». */
    fun formatDiff(diffMinutes: Long): String = when {
        diffMinutes > 0 -> "+${format(diffMinutes)} de más"
        diffMinutes < 0 -> "faltan ${format(-diffMinutes)}"
        else -> "justo la jornada"
    }

    /** «37,5» o «37:30» → minutos (hasta 168 h). */
    fun parseHours(text: String): Long? {
        val t = text.trim()
        Regex("""^(\d{1,3}):([0-5]\d)$""").find(t)?.let { m -> return (m.groupValues[1].toLong() * 60 + m.groupValues[2].toLong()).takeIf { it in 1..168 * 60 } }
        if (!Regex("""^\d{1,3}([.,]\d{1,2})?$""").matches(t)) return null
        val min = t.replace(',', '.').toBigDecimal().multiply(BigDecimal(60)).setScale(0, RoundingMode.HALF_UP).toLong()
        return min.takeIf { it in 1..168 * 60 }
    }

    /** Minutos como horas decimales con coma: 465 → «7,75». */
    fun decimalHours(minutes: Long): String =
        BigDecimal(minutes).divide(BigDecimal(60), 2, RoundingMode.HALF_UP).toPlainString().replace('.', ',')

    private fun hm(t: LocalDateTime) = "%02d:%02d".format(t.hour, t.minute)

    /**
     * CSV de los fichajes (con «;», como el resto de exportaciones): fecha de entrada, entrada, salida
     * («+1» si es del día siguiente), pausas, horas (h:mm y decimales) y nota. Ordenado por entrada.
     */
    fun csv(shifts: List<Pair<ClockShift, String>>, now: LocalDateTime): String {
        val rows = shifts.sortedBy { it.first.start }.map { (s, note) ->
            val worked = workedMinutes(s, now)
            val end = s.end?.let { e -> hm(e) + if (e.toLocalDate().isAfter(s.day)) " (+1)" else "" } ?: "abierto"
            listOf(s.day.toString(), hm(s.start), end, pauseMinutes(s, now).toString(), "%d:%02d".format(worked / 60, worked % 60), decimalHours(worked), note)
        }
        return Csv.table(listOf("Fecha", "Entrada", "Salida", "Pausas (min)", "Horas", "Horas (decimal)", "Nota"), rows)
    }
}
