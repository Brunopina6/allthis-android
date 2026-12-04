package com.allthis.core.finance

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Dinero SIEMPRE en céntimos (Long): nunca Float/Double para importes.
 * Los cálculos con porcentajes o intereses usan BigDecimal y redondeo bancario (HALF_EVEN) solo al final.
 */
object Money {
    const val DEFAULT_CURRENCY = "EUR"

    private val symbols = mapOf("EUR" to "€", "USD" to "$", "GBP" to "£")

    /** 123456 → «1.234,56 €». [signed] añade «+» a los positivos. */
    fun format(cents: Long, currency: String = DEFAULT_CURRENCY, signed: Boolean = false, decimals: Boolean = true): String {
        val neg = cents < 0
        val a = abs(cents)
        val euros = a / 100
        val rest = a % 100
        val grouped = euros.toString().reversed().chunked(3).joinToString(".").reversed()
        val number = if (decimals) "$grouped,${rest.toString().padStart(2, '0')}" else grouped
        val sign = when { neg -> "−"; signed && cents > 0 -> "+"; else -> "" }
        return "$sign$number ${symbols[currency] ?: currency}"
    }

    /** Formato compacto para ejes de gráficos: «1,2 mil €», «350 €». */
    fun compact(cents: Long, currency: String = DEFAULT_CURRENCY): String {
        val euros = cents / 100.0
        val sym = symbols[currency] ?: currency
        return when {
            abs(euros) >= 1_000_000 -> "${oneDecimal(euros / 1_000_000)} M $sym"
            abs(euros) >= 1_000 -> "${oneDecimal(euros / 1_000)} mil $sym"
            else -> "${euros.toLong()} $sym"
        }
    }

    private fun oneDecimal(v: Double) = BigDecimal(v).setScale(1, RoundingMode.HALF_UP).toPlainString().replace('.', ',').removeSuffix(",0")

    /**
     * Interpreta importes escritos a mano o leídos de avisos/tickets: «12,34», «1.234,56», «1,234.56», «12.5», «-3,20», «12 €».
     * Devuelve céntimos o null si no es un importe válido.
     */
    fun parse(raw: String): Long? {
        var s = raw.trim().replace("€", "").replace("EUR", "", ignoreCase = true).replace(" ", "").replace(" ", "")
            .replace('−', '-').replace('–', '-')
        if (s.isEmpty()) return null
        val negative = s.startsWith("-") || s.endsWith("-")
        s = s.trim('-', '+')
        if (s.isEmpty() || !s.all { it.isDigit() || it == '.' || it == ',' }) return null
        val lastComma = s.lastIndexOf(',')
        val lastDot = s.lastIndexOf('.')
        val decimalSep: Char? = when {
            lastComma >= 0 && lastDot >= 0 -> if (lastComma > lastDot) ',' else '.'
            lastComma >= 0 -> if (s.length - lastComma - 1 in 1..2) ',' else null
            lastDot >= 0 -> if (s.length - lastDot - 1 in 1..2 && s.count { it == '.' } == 1) '.' else null
            else -> null
        }
        val (intPart, fracPart) = if (decimalSep != null) {
            val i = s.lastIndexOf(decimalSep)
            s.substring(0, i) to s.substring(i + 1)
        } else s to ""
        val digits = intPart.replace(".", "").replace(",", "")
        if (digits.isEmpty() && fracPart.isEmpty()) return null
        if (digits.length > 13) return null
        val euros = digits.ifEmpty { "0" }.toLong()
        val cents = when (fracPart.length) { 0 -> 0L; 1 -> fracPart.toLong() * 10; else -> fracPart.take(2).toLong() }
        val total = euros * 100 + cents
        return if (negative) -total else total
    }

    /** Porcentaje entero redondeado de [part] sobre [whole] (0 si whole ≤ 0). */
    fun percent(part: Long, whole: Long): Int =
        if (whole <= 0) 0 else BigDecimal(part).multiply(BigDecimal(100)).divide(BigDecimal(whole), 0, RoundingMode.HALF_UP).toInt()

    /** Cambio porcentual de [before] a [now] (null si no hay base). */
    fun change(before: Long, now: Long): Int? =
        if (before <= 0) null else BigDecimal(now - before).multiply(BigDecimal(100)).divide(BigDecimal(before), 0, RoundingMode.HALF_UP).toInt()

    /** Multiplica céntimos por un factor decimal exacto (p. ej. horas × precio) redondeando a céntimos. */
    fun times(cents: Long, factor: BigDecimal): Long = BigDecimal(cents).multiply(factor).setScale(0, RoundingMode.HALF_EVEN).toLong()
}

/** Tipo de operación. Las transferencias propias no cuentan como gasto ni ingreso (no inflan estadísticas). */
enum class TxType(val label: String) {
    EXPENSE("Gasto"), INCOME("Ingreso"), TRANSFER("Transferencia propia"), REFUND("Devolución");

    companion object { fun of(s: String?) = entries.firstOrNull { it.name == s } ?: EXPENSE }
}

/**
 * Estado: CONFIRMED (normal), PENDING (el banco la marca como pendiente o retenida), REVIEW (faltan datos: revisar),
 * CANCELLED (anulada/denegada: no cuenta), DUPLICATE (posible aviso repetido: no cuenta hasta que el usuario decida).
 */
enum class TxStatus(val label: String, val counts: Boolean) {
    CONFIRMED("Confirmado", true), PENDING("Pendiente", true), REVIEW("Por revisar", true),
    CANCELLED("Anulado", false), DUPLICATE("Posible duplicado", false);

    companion object { fun of(s: String?) = entries.firstOrNull { it.name == s } ?: CONFIRMED }
}

enum class TxSource(val label: String) {
    MANUAL("Manual"), NOTIFICATION("Aviso del banco"), RECEIPT("Ticket"), IMPORT("Importado"), SUBSCRIPTION("Suscripción"), LOAN("Préstamo"), VEHICLE("Garaje"), ORDER("Pedido"), HOME("Hogar");

    companion object { fun of(s: String?) = entries.firstOrNull { it.name == s } ?: MANUAL }
}
