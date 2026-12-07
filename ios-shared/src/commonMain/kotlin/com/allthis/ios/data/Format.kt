package com.allthis.ios.data

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

object Format {
    private val months = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
    private val monthsLong = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")

    @OptIn(ExperimentalTime::class)
    fun today(): LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault())

    fun date(iso: String): String = runCatching { LocalDate.parse(iso) }.getOrNull()?.let { "${it.day} ${months[it.month.ordinal]} ${it.year}" } ?: iso

    fun month(year: Int, month: Int): String = "${monthsLong[month - 1].replaceFirstChar { it.uppercase() }} $year"

    /** 1234567 → «12.345,67 €». */
    fun money(cents: Long): String {
        val neg = cents < 0
        val abs = if (neg) -cents else cents
        val euros = (abs / 100).toString().reversed().chunked(3).joinToString(".").reversed()
        return (if (neg) "−" else "") + euros + "," + (abs % 100).toString().padStart(2, '0') + " €"
    }

    /** «12,5», «12.30», «1.234,56» → céntimos; null si no es un importe positivo válido. */
    fun parseMoney(text: String): Long? {
        val t = text.trim().replace(" ", "").replace("€", "")
        if (t.isEmpty()) return null
        val lastSep = maxOf(t.lastIndexOf(','), t.lastIndexOf('.'))
        val (intPart, decPart) = if (lastSep >= 0 && t.length - lastSep - 1 in 1..2) t.substring(0, lastSep) to t.substring(lastSep + 1) else t to ""
        val digits = intPart.replace(".", "").replace(",", "")
        if (digits.isEmpty() && decPart.isEmpty()) return null
        if (!digits.all { it.isDigit() } || !decPart.all { it.isDigit() } || digits.length > 10) return null
        val cents = (digits.ifEmpty { "0" }.toLong()) * 100 + decPart.padEnd(2, '0').toLong()
        return cents.takeIf { it > 0 }
    }

    /** «AAAA-MM-DD» válido o null. */
    fun parseDate(text: String): String? = runCatching { LocalDate.parse(text.trim()).toString() }.getOrNull()
}
