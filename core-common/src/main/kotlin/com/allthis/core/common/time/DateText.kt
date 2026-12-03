package com.allthis.core.common.time

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Formatos de fecha en español, deterministas (no dependen de la ICU del dispositivo). */
object DateText {
    private val daysShort = listOf("Lun", "Mar", "Mié", "Jue", "Vie", "Sáb", "Dom")
    private val daysLong = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
    private val monthsShort = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
    val monthsLong = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    val weekdayInitials = listOf("L", "M", "X", "J", "V", "S", "D")

    fun local(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDateTime = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDateTime()

    /** «Vie, 24 de ene» */
    fun shortDay(d: LocalDate): String = "${daysShort[d.dayOfWeek.value - 1]}, ${d.dayOfMonth} de ${monthsShort[d.monthValue - 1]}"

    /** «29 de enero de 2027» */
    fun longDate(d: LocalDate): String = "${d.dayOfMonth} de ${monthsLong[d.monthValue - 1]} de ${d.year}"

    /** «Viernes, 24 de enero» */
    fun weekdayLong(d: LocalDate): String = "${daysLong[d.dayOfWeek.value - 1].replaceFirstChar { it.uppercase() }}, ${d.dayOfMonth} de ${monthsLong[d.monthValue - 1]}"

    fun monthYear(year: Int, month: Int): String = "${monthsLong[month - 1].replaceFirstChar { it.uppercase() }} $year"

    fun time(t: LocalDateTime): String = "%02d:%02d".format(t.hour, t.minute)

    /** «Hoy», «Mañana», «En 4 días», «Hace 2 días» */
    fun relativeDays(target: LocalDate, today: LocalDate): String {
        val d = ChronoUnit.DAYS.between(today, target)
        return when {
            d == 0L -> "Hoy"
            d == 1L -> "Mañana"
            d == -1L -> "Ayer"
            d > 1 -> "En $d días"
            else -> "Hace ${-d} días"
        }
    }

    fun plural(n: Long, one: String, many: String) = if (n == 1L) one else many
}
