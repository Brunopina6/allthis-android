package com.allthis.core.data.model

import com.allthis.core.database.entity.FinBudgetEntity
import com.allthis.core.database.entity.FinCategoryEntity
import com.allthis.core.database.entity.FinLoanEntity
import com.allthis.core.database.entity.FinLoanEventEntity
import com.allthis.core.database.entity.FinReceiptEntity
import com.allthis.core.database.entity.FinReceiptItemEntity
import com.allthis.core.database.entity.FinSubscriptionEntity
import com.allthis.core.database.entity.FinTransactionEntity
import com.allthis.core.database.entity.WorkAbsenceEntity
import com.allthis.core.database.entity.WorkDayEntity
import com.allthis.core.database.entity.WorkJobEntity
import com.allthis.core.database.entity.WorkOvertimeEntity
import com.allthis.core.database.entity.WorkPayslipEntity
import com.allthis.core.database.entity.WorkShiftTypeEntity
import com.allthis.core.finance.AbsenceReason
import com.allthis.core.finance.BillingPeriod
import com.allthis.core.finance.Budgets
import com.allthis.core.finance.Compensation
import com.allthis.core.finance.DayKind
import com.allthis.core.finance.ExtraStrategy
import com.allthis.core.finance.Justification
import com.allthis.core.finance.LoanEventDef
import com.allthis.core.finance.LoanEventKind
import com.allthis.core.finance.LoanTerms
import com.allthis.core.finance.OvertimeEntry
import com.allthis.core.finance.OvertimeKind
import com.allthis.core.finance.QtyUnit
import com.allthis.core.finance.RatePpm
import com.allthis.core.finance.Rates
import com.allthis.core.finance.ReceiptLine
import com.allthis.core.finance.TxFact
import com.allthis.core.finance.TxSnapshot
import com.allthis.core.finance.TxSource
import com.allthis.core.finance.TxStatus
import com.allthis.core.finance.TxType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private fun day(s: String?): LocalDate? = s?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
fun localDay(epoch: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(epoch).atZone(zone).toLocalDate()

data class FinCategory(val key: String, val name: String, val income: Boolean, val colorKey: String, val iconKey: String, val parentKey: String?, val builtin: Boolean, val archived: Boolean, val id: Long = 0)

fun FinCategoryEntity.toModel() = FinCategory(key, name, income, colorKey, iconKey, parentKey, builtin, archived, id)

data class FinTransaction(
    val id: Long = 0,
    val amountCents: Long,
    val currency: String = "EUR",
    val type: TxType = TxType.EXPENSE,
    val status: TxStatus = TxStatus.CONFIRMED,
    val merchant: String = "",
    val merchantKey: String = "",
    val categoryKey: String = "otros",
    val categoryAuto: Boolean = false,
    val note: String = "",
    val occurredAt: Long,
    val source: TxSource = TxSource.MANUAL,
    val sourceApp: String? = null,
    val fingerprint: String? = null,
    val cardLast4: String? = null,
    val receiptId: Long? = null,
    val subscriptionId: Long? = null,
    val loanId: Long? = null,
    val duplicateOfId: Long? = null,
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    val date: LocalDate get() = localDay(occurredAt)
    fun fact() = TxFact(amountCents, type, status, categoryKey, merchantKey, merchant, date, id)
    fun snapshot() = TxSnapshot(id, amountCents, currency, type, merchant.ifBlank { null }, occurredAt, sourceApp, fingerprint, cardLast4, status)
    /** Importe con signo para listas: gastos en negativo. */
    val signedCents: Long get() = when (type) { TxType.EXPENSE -> -amountCents; TxType.INCOME, TxType.REFUND -> amountCents; TxType.TRANSFER -> 0 }
}

fun FinTransactionEntity.toModel() = FinTransaction(
    id, amountCents, currency, TxType.of(type), TxStatus.of(status), merchant, merchantKey, categoryKey, categoryAuto, note, occurredAt,
    TxSource.of(source), sourceApp, fingerprint, cardLast4, receiptId, subscriptionId, loanId, duplicateOfId, isDemo, createdAt, updatedAt,
)

fun FinTransaction.toEntity() = FinTransactionEntity(
    id, amountCents, currency, type.name, status.name, merchant, merchantKey, categoryKey, categoryAuto, note, occurredAt,
    source.name, sourceApp, fingerprint, cardLast4, receiptId, subscriptionId, loanId, duplicateOfId, isDemo, createdAt, updatedAt,
)

data class FinBudget(val id: Long = 0, val categoryKey: String?, val limitCents: Long, val thresholds: List<Int> = Budgets.DEFAULT_THRESHOLDS, val active: Boolean = true, val alertPeriod: String? = null, val alertLevel: Int = 0, val isDemo: Boolean = false) {
    fun def() = com.allthis.core.finance.BudgetDef(id, categoryKey, limitCents, thresholds)
}

fun FinBudgetEntity.toModel() = FinBudget(id, categoryKey, limitCents, Budgets.parseThresholds(thresholds), active, alertPeriod, alertLevel, isDemo)

data class FinReceipt(val id: Long, val merchant: String, val occurredAt: Long, val totalCents: Long, val transactionId: Long?, val documentId: Long?, val isDemo: Boolean)

fun FinReceiptEntity.toModel() = FinReceipt(id, merchant, occurredAt, totalCents, transactionId, documentId, isDemo)

fun FinReceiptItemEntity.toLine() = ReceiptLine(name, quantityMilli, QtyUnit.of(unit), unitPriceCents, totalCents, discountCents)

enum class SubStatus(val label: String) { ACTIVE("Activa"), TRIAL("En prueba"), PAUSED("En pausa"), CANCELLED("Cancelada"); companion object { fun of(s: String?) = entries.firstOrNull { it.name == s } ?: ACTIVE } }

data class FinSubscription(
    val id: Long = 0,
    val name: String,
    val amountCents: Long,
    val currency: String = "EUR",
    val period: BillingPeriod = BillingPeriod.MONTHLY,
    val nextCharge: LocalDate? = null,
    val trialEnds: LocalDate? = null,
    val status: SubStatus = SubStatus.ACTIVE,
    val categoryKey: String = "suscripciones",
    val merchantKey: String = "",
    val remindDaysBefore: Int? = 2,
    val reminderTaskId: Long? = null,
    val startedOn: LocalDate? = null,
    val note: String = "",
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
)

fun FinSubscriptionEntity.toModel() = FinSubscription(
    id, name, amountCents, currency, BillingPeriod.of(period), day(nextCharge), day(trialEnds), SubStatus.of(status), categoryKey, merchantKey,
    remindDaysBefore, reminderTaskId, day(startedOn), note, isDemo, createdAt,
)

enum class LoanKind(val label: String) { LOAN("Préstamo"), MORTGAGE("Hipoteca"); companion object { fun of(s: String?) = entries.firstOrNull { it.name == s } ?: LOAN } }
enum class RateType(val label: String) { FIXED("Fijo"), VARIABLE("Variable"), MIXED("Mixto"); companion object { fun of(s: String?) = entries.firstOrNull { it.name == s } ?: FIXED } }

data class FinLoan(
    val id: Long = 0,
    val name: String,
    val kind: LoanKind = LoanKind.LOAN,
    val lender: String = "",
    val principalCents: Long,
    val rate: RatePpm,
    val rateType: RateType = RateType.FIXED,
    val termMonths: Int,
    val firstPayment: LocalDate,
    val openingFeeCents: Long = 0,
    val note: String = "",
    val active: Boolean = true,
    val isDemo: Boolean = false,
) {
    fun terms() = LoanTerms(principalCents, rate, termMonths, firstPayment)
}

fun FinLoanEntity.toModel() = FinLoan(id, name, LoanKind.of(kind), lender, principalCents, RatePpm(ratePpm), RateType.of(rateType), termMonths, day(firstPayment) ?: LocalDate.now(), openingFeeCents, note, active, isDemo)

data class FinLoanEvent(val id: Long, val loanId: Long, val date: LocalDate, val kind: LoanEventKind, val amountCents: Long, val newRate: RatePpm?, val strategy: ExtraStrategy, val note: String) {
    fun def() = LoanEventDef(date, kind, amountCents, newRate, strategy)
}

fun FinLoanEventEntity.toModel() = FinLoanEvent(id, loanId, day(date) ?: LocalDate.now(), LoanEventKind.of(kind), amountCents, newRatePpm?.let(::RatePpm),
    ExtraStrategy.entries.firstOrNull { it.name == strategy } ?: ExtraStrategy.REDUCE_TERM, note)

// ---------------- Trabajo ----------------

data class WorkJob(
    val id: Long = 0,
    val company: String,
    val position: String = "",
    val weeklyMinutes: Int = 2400,
    val hourlyRateCents: Long? = null,
    val overtimeRateCents: Long? = null,
    val nightRateCents: Long? = null,
    val holidayRateCents: Long? = null,
    val extraPayMonths: List<Int> = listOf(6, 12),
    val active: Boolean = true,
    val isDemo: Boolean = false,
) {
    fun rates() = Rates(overtimeRateCents ?: hourlyRateCents, nightRateCents, holidayRateCents)
}

fun WorkJobEntity.toModel() = WorkJob(id, company, position, weeklyMinutes, hourlyRateCents, overtimeRateCents, nightRateCents, holidayRateCents,
    extraPayMonths.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..12 }, active, isDemo)

data class WorkShiftType(val id: Long = 0, val jobId: Long, val name: String, val startMinute: Int, val endMinute: Int, val breakMinutes: Int = 0, val colorKey: String = "sage")

fun WorkShiftTypeEntity.toModel() = WorkShiftType(id, jobId, name, startMinute, endMinute, breakMinutes, colorKey)

data class WorkDay(val id: Long = 0, val jobId: Long, val date: LocalDate, val kind: DayKind, val shiftTypeId: Long? = null, val startMinute: Int? = null, val endMinute: Int? = null, val breakMinutes: Int = 0, val note: String = "") {
    val workedMinutes: Int get() = if (kind.worked && startMinute != null && endMinute != null) com.allthis.core.finance.WorkMath.shiftMinutes(startMinute, endMinute, breakMinutes) else 0
}

fun WorkDayEntity.toModel() = WorkDay(id, jobId, day(date) ?: LocalDate.now(), DayKind.of(kind), shiftTypeId, startMinute, endMinute, breakMinutes, note)

data class WorkOvertime(val id: Long = 0, val jobId: Long, val date: LocalDate, val minutes: Int, val kind: OvertimeKind = OvertimeKind.NORMAL, val rateCentsOverride: Long? = null, val compensation: Compensation = Compensation.PAY, val settled: Boolean = false, val note: String = "", val isDemo: Boolean = false) {
    fun entry() = OvertimeEntry(date, minutes, kind, rateCentsOverride, compensation, settled)
}

fun WorkOvertimeEntity.toModel() = WorkOvertime(id, jobId, day(date) ?: LocalDate.now(), minutes, OvertimeKind.of(kind), rateCentsOverride, Compensation.of(compensation), settled, note, isDemo)

data class WorkPayslip(
    val id: Long = 0,
    val jobId: Long? = null,
    val year: Int,
    val month: Int,
    val extra: Boolean = false,
    val company: String = "",
    val grossCents: Long? = null,
    val netCents: Long? = null,
    val baseCents: Long? = null,
    val complementsCents: Long? = null,
    val overtimeCents: Long? = null,
    val deductionsCents: Long? = null,
    val irpfCents: Long? = null,
    val socialSecurityCents: Long? = null,
    val documentId: Long? = null,
    val note: String = "",
    val isDemo: Boolean = false,
)

data class WorkAbsence(
    val id: Long = 0,
    val jobId: Long? = null,
    val start: LocalDate,
    val end: LocalDate,
    val startMinute: Int? = null,
    val endMinute: Int? = null,
    val reason: AbsenceReason,
    val customReason: String = "",
    val notes: String = "",
    val documentId: Long? = null,
    val justification: Justification = Justification.PENDING,
    val sensitive: Boolean = reason.sensitive,
    val isDemo: Boolean = false,
) {
    val reasonLabel get() = if (reason == AbsenceReason.CUSTOM && customReason.isNotBlank()) customReason else reason.label
    val days get() = java.time.temporal.ChronoUnit.DAYS.between(start, end).toInt() + 1
}
