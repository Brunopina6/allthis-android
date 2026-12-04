package com.allthis.core.finance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** DATOS FICTICIOS para pruebas de cálculo. */
class CalculationsTest {
    private fun f(cents: Long, cat: String, date: LocalDate, type: TxType = TxType.EXPENSE, status: TxStatus = TxStatus.CONFIRMED, merchant: String = "Comercio Ficticio") =
        TxFact(cents, type, status, cat, Merchants.key(merchant), merchant, date)

    @Test fun totalsIgnoreTransfersDuplicatesAndCancelled() {
        val d = LocalDate.of(2027, 3, 10)
        val facts = listOf(
            f(10000, "supermercados", d), f(5000, Categories.TRANSFER, d, TxType.TRANSFER),
            f(2000, "supermercados", d, status = TxStatus.DUPLICATE), f(3000, "ropa", d, status = TxStatus.CANCELLED),
            f(1000, "devoluciones", d, TxType.REFUND), f(200000, Categories.PAYROLL, d, TxType.INCOME),
        )
        val t = FinanceStats.totals(facts, d.withDayOfMonth(1), d)
        assertEquals(10000, t.expenses)
        assertEquals(9000, t.netExpenses)
        assertEquals(200000, t.income)
        assertEquals(191000, t.savings)
        assertEquals(listOf("supermercados"), FinanceStats.byCategory(facts, d.withDayOfMonth(1), d).map { it.key })
    }

    @Test fun summaryComparesSameDaysOfPreviousMonth() {
        val today = LocalDate.of(2027, 4, 15)
        val facts = listOf(
            f(10000, "gasolineras", LocalDate.of(2027, 3, 5)), f(5000, "restaurantes", LocalDate.of(2027, 3, 6)),
            f(99999, "gasolineras", LocalDate.of(2027, 3, 25)), // fuera de los mismos días: no cuenta
            f(8200, "gasolineras", LocalDate.of(2027, 4, 3)), f(5600, "restaurantes", LocalDate.of(2027, 4, 4)),
        )
        val s = FinanceStats.summary(facts, today) { Categories.byKey(it)?.name ?: it }
        assertTrue(s.joinToString(), s.any { "18% menos en gasolineras" in it })
        assertTrue(s.joinToString(), s.any { "12% más en restaurantes" in it })
        assertTrue(FinanceStats.summary(emptyList(), today) { it }.isEmpty())
    }

    @Test fun budgetsCapsuleLevelsAndAlerts() {
        val ym = YearMonth.of(2027, 5)
        val b = BudgetDef(1, "gasolineras", 25000, Budgets.parseThresholds("50, 75,90,100"))
        val facts = listOf(f(12000, "gasolineras", ym.atDay(2)), f(7000, "gasolineras", ym.atDay(9)), f(1000, "gasolineras", ym.atDay(10), TxType.REFUND), f(50000, "ocio", ym.atDay(3)))
        val st = Budgets.status(b, facts, ym)
        assertEquals(18000, st.spentCents)
        assertEquals(72, st.percent)
        assertEquals(50, st.level)
        assertEquals(50, Budgets.alertLevel(st, 0))
        assertNull(Budgets.alertLevel(st, 50))
        val over = Budgets.status(b, facts + f(10000, "gasolineras", ym.atDay(11)), ym)
        assertEquals(100, over.level)
        assertTrue(over.exceeded)
        assertEquals(listOf(50, 75, 90, 100), Budgets.parseThresholds("basura"))
    }

    @Test fun recurringDetectionIsOnlyASuggestion() {
        val facts = (0..3).map { f(1299, Categories.SUBSCRIPTIONS, LocalDate.of(2027, 1, 5).plusMonths(it.toLong()), merchant = "STREAMING FICTICIO") } +
            listOf(f(500, "cafeterias", LocalDate.of(2027, 1, 1), merchant = "Cafe X"), f(700, "cafeterias", LocalDate.of(2027, 1, 3), merchant = "Cafe X"), f(300, "cafeterias", LocalDate.of(2027, 2, 20), merchant = "Cafe X"))
        val s = RecurringDetector.detect(facts, emptySet())
        assertEquals(1, s.size)
        assertEquals("mensual", s.first().periodLabel)
        assertEquals(1299, s.first().typicalCents)
        assertTrue(RecurringDetector.detect(facts, setOf(s.first().merchantKey)).isEmpty())
    }

    @Test fun subscriptionMath() {
        assertEquals(LocalDate.of(2027, 6, 5), SubscriptionMath.upcoming(LocalDate.of(2027, 1, 5), BillingPeriod.MONTHLY, LocalDate.of(2027, 6, 2)))
        assertEquals(1000, SubscriptionMath.monthlyEquivalent(12000, BillingPeriod.YEARLY))
        assertEquals(15588, SubscriptionMath.yearlyEquivalent(1299, BillingPeriod.MONTHLY))
        // Subida de precio en marzo: 2 cobros a 10 € + 3 a 12 €.
        val acc = SubscriptionMath.accumulated(LocalDate.of(2027, 1, 1), BillingPeriod.MONTHLY, listOf(LocalDate.of(2027, 1, 1) to 1000L, LocalDate.of(2027, 3, 1) to 1200L), LocalDate.of(2027, 5, 15))
        assertEquals(5600, acc)
        // Periodo de prueba gratis hasta febrero.
        assertEquals(4800, SubscriptionMath.accumulated(LocalDate.of(2027, 1, 1), BillingPeriod.MONTHLY, listOf(LocalDate.of(2027, 1, 1) to 1200L), LocalDate.of(2027, 5, 15), trialEnd = LocalDate.of(2027, 2, 1)))
    }

    @Test fun loanFrenchSchedule() {
        // Hipoteca ficticia: 150.000 € al 3 % a 25 años → cuota conocida 711,32 €.
        val terms = LoanTerms(15_000_000, RatePpm.parsePercent("3")!!, 300, LocalDate.of(2027, 2, 1))
        assertEquals(71132L, LoanMath.payment(terms.principalCents, terms.rate, 300))
        val s = LoanMath.schedule(terms)
        assertEquals(300, s.rows.size)
        assertEquals(0L, s.rows.last().balanceAfterCents)
        assertEquals(15_000_000L, s.rows.sumOf { it.principalCents })
        assertEquals(37500L, s.rows.first().interestCents)
        assertEquals("3 %", RatePpm(30_000).percentText)
        assertEquals(32_500L, RatePpm.parsePercent("3,25")!!.ppm)
    }

    @Test fun loanExtraPaymentsAndRateChanges() {
        val terms = LoanTerms(10_000_000, RatePpm(25_000), 240, LocalDate.of(2027, 1, 1))
        val today = LocalDate.of(2028, 6, 1)
        val term = LoanMath.simulateExtra(terms, emptyList(), LocalDate.of(2028, 6, 15), 1_000_000, ExtraStrategy.REDUCE_TERM, today)
        val pay = LoanMath.simulateExtra(terms, emptyList(), LocalDate.of(2028, 6, 15), 1_000_000, ExtraStrategy.REDUCE_PAYMENT, today)
        assertTrue(term.monthsSaved > 0)
        assertEquals(0, pay.monthsSaved)
        assertNotNull(pay.newPaymentCents)
        assertTrue(pay.newPaymentCents!! < LoanMath.payment(terms.principalCents, terms.rate, 240))
        // Reducir plazo ahorra más intereses que reducir cuota.
        assertTrue(term.interestSavedCents > pay.interestSavedCents && pay.interestSavedCents > 0)
        // Cambio de tipo (variable): sube la cuota a partir de la revisión.
        val withRate = LoanMath.schedule(terms, listOf(LoanEventDef(LocalDate.of(2028, 1, 1), LoanEventKind.RATE_CHANGE, newRate = RatePpm(40_000))))
        assertTrue(withRate.rows[13].paymentCents > withRate.rows[11].paymentCents)
        // Saldo real comunicado por el banco: manda sobre la estimación.
        val withCheck = LoanMath.schedule(terms, listOf(LoanEventDef(LocalDate.of(2027, 12, 1), LoanEventKind.BALANCE_CHECK, 9_000_000)))
        assertTrue(withCheck.rows[11].balanceAfterCents < 9_000_000 && withCheck.rows[11].balanceAfterCents > 8_900_000)
        assertEquals(0.5f, LoanMath.progress(100, 50), 0.001f)
    }

    @Test fun workMath() {
        assertEquals(480, WorkMath.shiftMinutes(22 * 60, 6 * 60))
        assertEquals(450, WorkMath.shiftMinutes(9 * 60, 17 * 60, 30))
        assertEquals("7 h 30 min", WorkMath.hhmm(450))
        val rates = Rates(normal = 1800, night = 2200, holiday = null)
        val e = listOf(
            OvertimeEntry(LocalDate.of(2027, 7, 1), 120, OvertimeKind.NORMAL, null, Compensation.PAY, settled = true),
            OvertimeEntry(LocalDate.of(2027, 7, 2), 90, OvertimeKind.NIGHT, null, Compensation.PAY, settled = false),
            OvertimeEntry(LocalDate.of(2027, 7, 3), 60, OvertimeKind.NORMAL, null, Compensation.TIME, settled = false),
        )
        val s = WorkMath.overtime(e, rates)
        assertEquals(270, s.totalMinutes)
        assertEquals(3600 + 3300L, s.estimatedCents)
        assertEquals(3300L, s.pendingPayCents)
        assertEquals(60, s.pendingTimeOffMinutes)
        // Festiva sin tarifa propia → usa la ordinaria; sin ninguna tarifa no se estima.
        assertEquals(1800L, WorkMath.overtime(listOf(OvertimeEntry(LocalDate.of(2027, 7, 4), 60, OvertimeKind.HOLIDAY, null, Compensation.PAY, false)), rates).estimatedCents)
        assertNull(WorkMath.overtime(e, Rates(null, null, null)).estimatedCents)
        val days = WorkMath.absenceDays(listOf(AbsenceSpan(LocalDate.of(2027, 6, 28), LocalDate.of(2027, 7, 2), AbsenceReason.SICK_LEAVE)), LocalDate.of(2027, 7, 1), LocalDate.of(2027, 7, 31))
        assertEquals(mapOf(AbsenceReason.SICK_LEAVE to 2), days)
        assertEquals(listOf(YearMonth.of(2027, 12), YearMonth.of(2028, 6)), WorkMath.nextExtraPays(LocalDate.of(2027, 7, 10), listOf(6, 12)))
    }
}
