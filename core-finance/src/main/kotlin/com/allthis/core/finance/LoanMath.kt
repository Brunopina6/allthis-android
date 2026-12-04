package com.allthis.core.finance

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate

/** Tipo de interés anual en partes por millón (3,25 % = 32 500). Evita decimales binarios. */
@JvmInline
value class RatePpm(val ppm: Long) {
    val percentText: String get() = BigDecimal(ppm).divide(BigDecimal(10_000), 4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().replace('.', ',') + " %"

    companion object {
        /** «3,25» o «3.25» (por ciento) → 32 500 ppm. */
        fun parsePercent(s: String): RatePpm? {
            val v = s.trim().removeSuffix("%").trim().replace(',', '.').toBigDecimalOrNull() ?: return null
            if (v < BigDecimal.ZERO || v > BigDecimal(100)) return null
            return RatePpm(v.multiply(BigDecimal(10_000)).setScale(0, RoundingMode.HALF_UP).toLong())
        }
    }
}

enum class LoanEventKind(val label: String) {
    EXTRA_PAYMENT("Amortización anticipada"), RATE_CHANGE("Cambio de tipo"), FEE("Comisión"),
    BALANCE_CHECK("Capital pendiente según el banco");

    companion object { fun of(s: String?) = entries.firstOrNull { it.name == s } ?: EXTRA_PAYMENT }
}

enum class ExtraStrategy(val label: String) { REDUCE_TERM("Reducir plazo"), REDUCE_PAYMENT("Reducir cuota") }

data class LoanEventDef(val date: LocalDate, val kind: LoanEventKind, val amountCents: Long = 0, val newRate: RatePpm? = null, val strategy: ExtraStrategy = ExtraStrategy.REDUCE_TERM)

data class LoanTerms(
    val principalCents: Long,
    val rate: RatePpm,
    val termMonths: Int,
    /** Fecha de la PRIMERA cuota. */
    val firstPaymentDate: LocalDate,
)

data class ScheduleRow(val number: Int, val date: LocalDate, val paymentCents: Long, val interestCents: Long, val principalCents: Long, val balanceAfterCents: Long)

data class LoanSchedule(val rows: List<ScheduleRow>, val feesCents: Long, val extraPaidCents: Long) {
    val totalInterest get() = rows.sumOf { it.interestCents }
    val totalPaid get() = rows.sumOf { it.paymentCents } + extraPaidCents + feesCents
    val endDate: LocalDate? get() = rows.lastOrNull()?.date
    fun next(today: LocalDate) = rows.firstOrNull { !it.date.isBefore(today) }
    /** Capital pendiente tras la última cuota vencida hasta [today] (estimación según el cuadro). */
    fun outstanding(today: LocalDate, principal: Long) = rows.lastOrNull { !it.date.isAfter(today) }?.balanceAfterCents ?: principal
    fun paidRows(today: LocalDate) = rows.count { !it.date.isAfter(today) }
}

data class SimulationResult(
    val baseline: LoanSchedule,
    val simulated: LoanSchedule,
    val interestSavedCents: Long,
    val monthsSaved: Int,
    val newPaymentCents: Long?,
)

/**
 * Cuadro de amortización francés (cuota constante) con amortizaciones anticipadas, cambios de tipo
 * y comprobaciones de saldo real. Todo en céntimos con BigDecimal; los resultados son ESTIMACIONES
 * (el banco puede redondear distinto o aplicar comisiones no registradas).
 */
object LoanMath {
    private val MC = MathContext(24, RoundingMode.HALF_EVEN)

    fun monthlyRate(rate: RatePpm): BigDecimal = BigDecimal(rate.ppm).divide(BigDecimal(12_000_000), MC)

    /** Cuota mensual para [principal] en [months] meses. */
    fun payment(principalCents: Long, rate: RatePpm, months: Int): Long {
        if (months <= 0) return principalCents
        if (principalCents <= 0) return 0
        val i = monthlyRate(rate)
        if (i.signum() == 0) return BigDecimal(principalCents).divide(BigDecimal(months), 0, RoundingMode.CEILING).toLong()
        val factor = BigDecimal.ONE.subtract(BigDecimal.ONE.add(i).pow(-months, MC), MC)
        return BigDecimal(principalCents).multiply(i, MC).divide(factor, MC).setScale(0, RoundingMode.HALF_EVEN).toLong()
    }

    fun schedule(terms: LoanTerms, events: List<LoanEventDef> = emptyList()): LoanSchedule {
        val ev = events.sortedBy { it.date }.toMutableList()
        var balance = terms.principalCents
        var rate = terms.rate
        var remaining = terms.termMonths
        var pay = payment(balance, rate, remaining)
        val rows = mutableListOf<ScheduleRow>()
        var fees = 0L
        var extra = 0L
        var n = 0
        var prevDate = terms.firstPaymentDate.minusMonths(1)
        while (balance > 0 && remaining > 0 && n < 1200) {
            val date = terms.firstPaymentDate.plusMonths(n.toLong())
            // Eventos ocurridos desde la cuota anterior (incluida la fecha de esta cuota).
            while (ev.isNotEmpty() && !ev.first().date.isAfter(date)) {
                val e = ev.removeAt(0)
                if (e.date.isBefore(prevDate) && n > 0) continue
                when (e.kind) {
                    LoanEventKind.RATE_CHANGE -> e.newRate?.let { rate = it; pay = payment(balance, rate, remaining) }
                    LoanEventKind.EXTRA_PAYMENT -> {
                        val amt = e.amountCents.coerceIn(0, balance)
                        balance -= amt; extra += amt
                        if (e.strategy == ExtraStrategy.REDUCE_PAYMENT) pay = payment(balance, rate, remaining)
                    }
                    LoanEventKind.FEE -> fees += e.amountCents
                    LoanEventKind.BALANCE_CHECK -> if (e.amountCents >= 0) balance = e.amountCents
                }
            }
            if (balance <= 0) break
            val interest = BigDecimal(balance).multiply(monthlyRate(rate), MC).setScale(0, RoundingMode.HALF_EVEN).toLong()
            var principalPart = pay - interest
            if (principalPart <= 0) principalPart = 0 // cuota que no cubre intereses: se refleja tal cual
            if (remaining == 1 || principalPart > balance) principalPart = balance
            val thisPay = interest + principalPart
            balance -= principalPart
            remaining--
            n++
            rows += ScheduleRow(n, date, thisPay, interest, principalPart, balance)
            prevDate = date
        }
        return LoanSchedule(rows, fees, extra)
    }

    /** Simula una amortización anticipada en [date] por [amount] con la [strategy] elegida. */
    fun simulateExtra(terms: LoanTerms, events: List<LoanEventDef>, date: LocalDate, amountCents: Long, strategy: ExtraStrategy, today: LocalDate): SimulationResult {
        val base = schedule(terms, events)
        val sim = schedule(terms, events + LoanEventDef(date, LoanEventKind.EXTRA_PAYMENT, amountCents, strategy = strategy))
        val newPay = if (strategy == ExtraStrategy.REDUCE_PAYMENT) sim.rows.firstOrNull { it.date.isAfter(date) && it.date.isAfter(today.minusDays(1)) }?.paymentCents else null
        return SimulationResult(base, sim, base.totalInterest - sim.totalInterest, base.rows.size - sim.rows.size, newPay)
    }

    /** Progreso de amortización (0..1) para la cápsula: capital devuelto / capital inicial. */
    fun progress(principalCents: Long, outstandingCents: Long): Float =
        if (principalCents <= 0) 0f else ((principalCents - outstandingCents).toFloat() / principalCents).coerceIn(0f, 1f)
}
