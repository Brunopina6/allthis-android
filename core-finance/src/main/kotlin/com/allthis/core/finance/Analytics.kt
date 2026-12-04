package com.allthis.core.finance

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Movimiento mínimo para estadísticas (fecha ya convertida a día local). */
data class TxFact(
    val amountCents: Long,
    val type: TxType,
    val status: TxStatus,
    val categoryKey: String,
    val merchantKey: String,
    val merchant: String,
    val date: LocalDate,
    val id: Long = 0,
)

data class Slice(val key: String, val cents: Long, val count: Int)

data class PeriodTotals(val expenses: Long, val income: Long, val refunds: Long) {
    /** Gasto neto: las devoluciones restan; las transferencias propias no cuentan. */
    val netExpenses get() = (expenses - refunds).coerceAtLeast(0)
    val savings get() = income - netExpenses
}

/** Cálculos deterministas (nada de IA): totales, distribución, evolución y comparativas reales. */
object FinanceStats {
    fun counts(t: TxFact) = t.status.counts

    fun totals(facts: List<TxFact>, from: LocalDate, toInclusive: LocalDate): PeriodTotals {
        val l = facts.filter { counts(it) && !it.date.isBefore(from) && !it.date.isAfter(toInclusive) }
        return PeriodTotals(
            expenses = l.filter { it.type == TxType.EXPENSE }.sumOf { it.amountCents },
            income = l.filter { it.type == TxType.INCOME }.sumOf { it.amountCents },
            refunds = l.filter { it.type == TxType.REFUND }.sumOf { it.amountCents },
        )
    }

    /** Gasto por categoría (las devoluciones se descuentan de la categoría del gasto si se han clasificado igual). */
    fun byCategory(facts: List<TxFact>, from: LocalDate, toInclusive: LocalDate): List<Slice> =
        facts.filter { counts(it) && it.type == TxType.EXPENSE && it.date in from..toInclusive }
            .groupBy { it.categoryKey }
            .map { (k, l) -> Slice(k, l.sumOf { it.amountCents }, l.size) }
            .sortedByDescending { it.cents }

    fun byMerchant(facts: List<TxFact>, from: LocalDate, toInclusive: LocalDate, limit: Int = 8): List<Slice> =
        facts.filter { counts(it) && it.type == TxType.EXPENSE && it.date in from..toInclusive && it.merchantKey.isNotEmpty() }
            .groupBy { it.merchantKey }
            .map { (_, l) -> Slice(l.first().merchant, l.sumOf { it.amountCents }, l.size) }
            .sortedByDescending { it.cents }.take(limit)

    data class MonthPoint(val month: YearMonth, val expenses: Long, val income: Long) { val savings get() = income - expenses }

    /** Evolución de los últimos [months] meses (incluido el actual). */
    fun monthly(facts: List<TxFact>, current: YearMonth, months: Int): List<MonthPoint> =
        (months - 1 downTo 0).map { back ->
            val ym = current.minusMonths(back.toLong())
            val t = totals(facts, ym.atDay(1), ym.atEndOfMonth())
            MonthPoint(ym, t.netExpenses, t.income)
        }

    fun daily(facts: List<TxFact>, ym: YearMonth): List<Pair<LocalDate, Long>> =
        (1..ym.lengthOfMonth()).map { d ->
            val day = ym.atDay(d)
            day to facts.filter { counts(it) && it.type == TxType.EXPENSE && it.date == day }.sumOf { it.amountCents }
        }

    /**
     * Frases de resumen calculadas con datos reales y comparables: el mes en curso hasta hoy frente a los mismos
     * días del mes anterior. Solo se mencionan categorías con base suficiente (≥ 10 € el mes anterior).
     */
    fun summary(facts: List<TxFact>, today: LocalDate, names: (String) -> String): List<String> {
        val ym = YearMonth.from(today)
        val prev = ym.minusMonths(1)
        val day = today.dayOfMonth.coerceAtMost(prev.lengthOfMonth())
        val curFrom = ym.atDay(1)
        val prevFrom = prev.atDay(1); val prevTo = prev.atDay(day)
        val prevAny = facts.any { it.date in prevFrom..prev.atEndOfMonth() }
        if (!prevAny) return emptyList()
        val cur = byCategory(facts, curFrom, today).associate { it.key to it.cents }
        val before = byCategory(facts, prevFrom, prevTo).associate { it.key to it.cents }
        val out = mutableListOf<String>()
        val tCur = totals(facts, curFrom, today).netExpenses
        val tPrev = totals(facts, prevFrom, prevTo).netExpenses
        Money.change(tPrev, tCur)?.let { ch ->
            out += when {
                ch < 0 -> "Este mes llevas gastado un ${-ch}% menos que a estas alturas del mes pasado."
                ch > 0 -> "Este mes llevas gastado un $ch% más que a estas alturas del mes pasado."
                else -> "Este mes vas igual que a estas alturas del mes pasado."
            }
        }
        val changes = (cur.keys + before.keys).mapNotNull { k ->
            val b = before[k] ?: 0; val c = cur[k] ?: 0
            if (b < 1000) null else Money.change(b, c)?.let { k to it }
        }.filter { abs(it.second) >= 10 }.sortedByDescending { abs(it.second) }.take(2)
        if (changes.isNotEmpty()) {
            out += "Este mes has gastado " + changes.joinToString(" y ") { (k, ch) ->
                if (ch < 0) "un ${-ch}% menos en ${names(k).lowercase()}" else "un $ch% más en ${names(k).lowercase()}"
            } + "."
        }
        return out
    }

    /**
     * Previsión anual ESTIMADA: gasto medio diario de los últimos 90 días con datos × días del año.
     * Devuelve null si hay menos de 30 días de historial (no sería una estimación honesta).
     */
    fun annualForecast(facts: List<TxFact>, today: LocalDate): Long? {
        val exp = facts.filter { counts(it) && it.type == TxType.EXPENSE }
        val first = exp.minOfOrNull { it.date } ?: return null
        val span = ChronoUnit.DAYS.between(first, today).toInt() + 1
        if (span < 30) return null
        val window = minOf(span, 90)
        val from = today.minusDays(window.toLong() - 1)
        val sum = totals(facts, from, today).netExpenses
        return BigDecimal(sum).multiply(BigDecimal(today.lengthOfYear())).divide(BigDecimal(window), 0, RoundingMode.HALF_UP).toLong()
    }
}

/** Presupuesto por categoría (o global si [categoryKey] es null) y periodo mensual. */
data class BudgetDef(val id: Long, val categoryKey: String?, val limitCents: Long, val thresholds: List<Int>)

data class BudgetStatus(val budget: BudgetDef, val spentCents: Long) {
    val fraction: Float get() = if (budget.limitCents <= 0) 0f else (spentCents.toFloat() / budget.limitCents).coerceAtLeast(0f)
    val percent get() = Money.percent(spentCents, budget.limitCents)
    val remainingCents get() = budget.limitCents - spentCents
    val exceeded get() = spentCents > budget.limitCents
    /** Mayor umbral alcanzado (0 si ninguno). */
    val level get() = budget.thresholds.filter { percent >= it }.maxOrNull() ?: 0
}

object Budgets {
    val DEFAULT_THRESHOLDS = listOf(50, 75, 90, 100)

    fun parseThresholds(s: String): List<Int> =
        s.split(',', ';', ' ').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..500 }.distinct().sorted().ifEmpty { DEFAULT_THRESHOLDS }

    fun status(b: BudgetDef, facts: List<TxFact>, ym: YearMonth): BudgetStatus {
        val from = ym.atDay(1); val to = ym.atEndOfMonth()
        val l = facts.filter { it.status.counts && it.date in from..to && (b.categoryKey == null || it.categoryKey == b.categoryKey) }
        val spent = l.filter { it.type == TxType.EXPENSE }.sumOf { it.amountCents } - l.filter { it.type == TxType.REFUND }.sumOf { it.amountCents }
        return BudgetStatus(b, spent.coerceAtLeast(0))
    }

    /** Umbral nuevo que hay que avisar, o null. [alreadyNotified]: mayor umbral ya avisado en este periodo. */
    fun alertLevel(status: BudgetStatus, alreadyNotified: Int): Int? = status.level.takeIf { it > alreadyNotified }
}

/** Posible cobro recurrente detectado: es una SUGERENCIA, nunca se convierte en suscripción sin confirmar. */
data class RecurringSuggestion(val merchantKey: String, val merchant: String, val typicalCents: Long, val periodDays: Int, val occurrences: Int, val lastDate: LocalDate) {
    val periodLabel get() = when (periodDays) { in 6..8 -> "semanal"; in 27..33 -> "mensual"; in 85..95 -> "trimestral"; else -> "anual" }
}

object RecurringDetector {
    fun detect(facts: List<TxFact>, knownMerchantKeys: Set<String>): List<RecurringSuggestion> =
        facts.filter { it.status.counts && it.type == TxType.EXPENSE && it.merchantKey.isNotEmpty() && it.merchantKey !in knownMerchantKeys }
            .groupBy { it.merchantKey }
            .mapNotNull { (key, l) ->
                val sorted = l.sortedBy { it.date }
                if (sorted.size < 3) return@mapNotNull null
                val gaps = sorted.zipWithNext { a, b -> ChronoUnit.DAYS.between(a.date, b.date).toInt() }
                val med = gaps.sorted()[gaps.size / 2]
                val period = listOf(7, 30, 91, 365).firstOrNull { p -> abs(med - p) <= maxOf(2, p / 10) } ?: return@mapNotNull null
                if (gaps.count { abs(it - period) <= maxOf(3, period / 8) } < gaps.size - 1) return@mapNotNull null
                val amounts = sorted.map { it.amountCents }.sorted()
                val typical = amounts[amounts.size / 2]
                if (amounts.any { abs(it - typical) * 10 > typical }) return@mapNotNull null // ±10 %
                RecurringSuggestion(key, sorted.last().merchant, typical, period, sorted.size, sorted.last().date)
            }
            .sortedByDescending { it.lastDate }
}

enum class BillingPeriod(val label: String, val months: Int, val days: Int) {
    WEEKLY("Semanal", 0, 7), MONTHLY("Mensual", 1, 0), QUARTERLY("Trimestral", 3, 0), YEARLY("Anual", 12, 0);

    companion object { fun of(s: String?) = entries.firstOrNull { it.name == s } ?: MONTHLY }
}

object SubscriptionMath {
    fun next(from: LocalDate, period: BillingPeriod): LocalDate =
        if (period == BillingPeriod.WEEKLY) from.plusDays(7) else from.plusMonths(period.months.toLong())

    /** Próximo cobro a partir de una fecha conocida, avanzando periodos ya pasados. */
    fun upcoming(known: LocalDate, period: BillingPeriod, today: LocalDate): LocalDate {
        var d = known
        var guard = 0
        while (d.isBefore(today) && guard++ < 2000) d = next(d, period)
        return d
    }

    fun monthlyEquivalent(cents: Long, period: BillingPeriod): Long = when (period) {
        BillingPeriod.WEEKLY -> BigDecimal(cents).multiply(BigDecimal(52)).divide(BigDecimal(12), 0, RoundingMode.HALF_UP).toLong()
        BillingPeriod.MONTHLY -> cents
        BillingPeriod.QUARTERLY -> BigDecimal(cents).divide(BigDecimal(3), 0, RoundingMode.HALF_UP).toLong()
        BillingPeriod.YEARLY -> BigDecimal(cents).divide(BigDecimal(12), 0, RoundingMode.HALF_UP).toLong()
    }

    fun yearlyEquivalent(cents: Long, period: BillingPeriod): Long = when (period) {
        BillingPeriod.WEEKLY -> cents * 52
        BillingPeriod.MONTHLY -> cents * 12
        BillingPeriod.QUARTERLY -> cents * 4
        BillingPeriod.YEARLY -> cents
    }

    /**
     * Coste acumulado desde [start] hasta [today] con el historial de precios ([prices]: desde qué fecha rige cada precio).
     * Cuenta cada cobro con el precio vigente ese día. Es una estimación si no se registró cada cargo real.
     */
    fun accumulated(start: LocalDate, period: BillingPeriod, prices: List<Pair<LocalDate, Long>>, today: LocalDate, trialEnd: LocalDate? = null): Long {
        if (prices.isEmpty()) return 0
        val sorted = prices.sortedBy { it.first }
        var d = trialEnd?.takeIf { it.isAfter(start) } ?: start
        var total = 0L
        var guard = 0
        while (!d.isAfter(today) && guard++ < 5000) {
            total += (sorted.lastOrNull { !it.first.isAfter(d) } ?: sorted.first()).second
            d = next(d, period)
        }
        return total
    }
}
