package com.allthis.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// ---------------- Fase 4 (esquema v4): finanzas y trabajo ----------------
// Dinero SIEMPRE en céntimos (Long). Fechas de calendario como texto ISO (AAAA-MM-DD); instantes como epoch millis.

@Entity(tableName = "fin_categories", indices = [Index(value = ["key"], unique = true)])
data class FinCategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String,
    val name: String,
    val parentKey: String? = null,
    val income: Boolean = false,
    val colorKey: String = "sage",
    val iconKey: String = "other",
    val builtin: Boolean = false,
    val archived: Boolean = false,
    val sortOrder: Int = 0,
)

@Entity(
    tableName = "fin_transactions",
    indices = [Index("occurredAt"), Index("categoryKey"), Index("merchantKey"), Index("status"), Index("fingerprint"), Index("receiptId"), Index("subscriptionId")],
)
data class FinTransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountCents: Long,
    val currency: String = "EUR",
    /** EXPENSE | INCOME | TRANSFER | REFUND */
    val type: String = "EXPENSE",
    /** CONFIRMED | PENDING | REVIEW | CANCELLED | DUPLICATE */
    val status: String = "CONFIRMED",
    val merchant: String = "",
    val merchantKey: String = "",
    val categoryKey: String = "otros",
    /** true si la categoría la puso el clasificador (y no el usuario). */
    val categoryAuto: Boolean = false,
    val note: String = "",
    val occurredAt: Long,
    /** MANUAL | NOTIFICATION | RECEIPT | IMPORT | SUBSCRIPTION | LOAN */
    val source: String = "MANUAL",
    val sourceApp: String? = null,
    val fingerprint: String? = null,
    val cardLast4: String? = null,
    val receiptId: Long? = null,
    val subscriptionId: Long? = null,
    val loanId: Long? = null,
    val duplicateOfId: Long? = null,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Corrección aprendida: «este comercio va en esta categoría». */
@Entity(tableName = "fin_merchant_rules")
data class FinMerchantRuleEntity(
    @PrimaryKey val merchantKey: String,
    val categoryKey: String,
    val updatedAt: Long,
)

@Entity(tableName = "fin_budgets", indices = [Index("categoryKey")])
data class FinBudgetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** null = presupuesto global de gasto. */
    val categoryKey: String? = null,
    val limitCents: Long,
    val thresholds: String = "50,75,90,100",
    /** Periodo (AAAA-MM) y umbral más alto ya avisado: evita repetir el mismo aviso. */
    val alertPeriod: String? = null,
    val alertLevel: Int = 0,
    val active: Boolean = true,
    val isDemo: Boolean = false,
    val createdAt: Long,
)

@Entity(tableName = "fin_receipts", indices = [Index("occurredAt"), Index("transactionId")])
data class FinReceiptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val merchant: String,
    val merchantKey: String,
    val occurredAt: Long,
    val totalCents: Long,
    val currency: String = "EUR",
    val transactionId: Long? = null,
    /** Documento con la foto o PDF del ticket (nodo de documentos). */
    val documentId: Long? = null,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "fin_receipt_items",
    foreignKeys = [ForeignKey(entity = FinReceiptEntity::class, parentColumns = ["id"], childColumns = ["receiptId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("receiptId"), Index("productKey")],
)
data class FinReceiptItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val receiptId: Long,
    val name: String,
    val productKey: String,
    /** 1 unidad = 1000; 0,532 kg = 532. */
    val quantityMilli: Long = 1000,
    /** UNIT | KG | L */
    val unit: String = "UNIT",
    val unitPriceCents: Long? = null,
    val totalCents: Long,
    val discountCents: Long = 0,
)

@Entity(tableName = "fin_subscriptions", indices = [Index("status"), Index("merchantKey")])
data class FinSubscriptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val amountCents: Long,
    val currency: String = "EUR",
    /** WEEKLY | MONTHLY | QUARTERLY | YEARLY */
    val period: String = "MONTHLY",
    /** Próximo cobro (AAAA-MM-DD). */
    val nextCharge: String? = null,
    val trialEnds: String? = null,
    /** ACTIVE | TRIAL | PAUSED | CANCELLED */
    val status: String = "ACTIVE",
    val categoryKey: String = "suscripciones",
    val merchantKey: String = "",
    val remindDaysBefore: Int? = 2,
    val reminderTaskId: Long? = null,
    val startedOn: String? = null,
    val note: String = "",
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "fin_subscription_prices",
    foreignKeys = [ForeignKey(entity = FinSubscriptionEntity::class, parentColumns = ["id"], childColumns = ["subscriptionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("subscriptionId")],
)
data class FinSubscriptionPriceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subscriptionId: Long,
    val amountCents: Long,
    val since: String,
)

@Entity(tableName = "fin_loans")
data class FinLoanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** LOAN | MORTGAGE */
    val kind: String = "LOAN",
    val lender: String = "",
    val principalCents: Long,
    /** Tipo anual en partes por millón (3,25 % = 32 500). */
    val ratePpm: Long,
    /** FIXED | VARIABLE | MIXED */
    val rateType: String = "FIXED",
    val termMonths: Int,
    /** Fecha de la primera cuota (AAAA-MM-DD). */
    val firstPayment: String,
    val openingFeeCents: Long = 0,
    val note: String = "",
    val active: Boolean = true,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "fin_loan_events",
    foreignKeys = [ForeignKey(entity = FinLoanEntity::class, parentColumns = ["id"], childColumns = ["loanId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("loanId")],
)
data class FinLoanEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val loanId: Long,
    val date: String,
    /** EXTRA_PAYMENT | RATE_CHANGE | FEE | BALANCE_CHECK */
    val kind: String,
    val amountCents: Long = 0,
    val newRatePpm: Long? = null,
    /** REDUCE_TERM | REDUCE_PAYMENT */
    val strategy: String = "REDUCE_TERM",
    val note: String = "",
)

@Entity(tableName = "work_jobs")
data class WorkJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val company: String,
    val position: String = "",
    val weeklyMinutes: Int = 2400,
    val hourlyRateCents: Long? = null,
    val overtimeRateCents: Long? = null,
    val nightRateCents: Long? = null,
    val holidayRateCents: Long? = null,
    /** Meses de las pagas extra, p. ej. «6,12». */
    val extraPayMonths: String = "6,12",
    val active: Boolean = true,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Turno tipo (Mañana, Tarde, Noche…) para rellenar el calendario laboral con un toque. */
@Entity(tableName = "work_shift_types", indices = [Index("jobId")])
data class WorkShiftTypeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val jobId: Long,
    val name: String,
    val startMinute: Int,
    val endMinute: Int,
    val breakMinutes: Int = 0,
    val colorKey: String = "sage",
)

@Entity(tableName = "work_days", indices = [Index(value = ["jobId", "date"], unique = true)])
data class WorkDayEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val jobId: Long,
    val date: String,
    /** WORK | OFF | VACATION | HOLIDAY | HOLIDAY_WORKED | ABSENCE */
    val kind: String = "WORK",
    val shiftTypeId: Long? = null,
    val startMinute: Int? = null,
    val endMinute: Int? = null,
    val breakMinutes: Int = 0,
    val note: String = "",
)

@Entity(tableName = "work_overtime", indices = [Index("jobId"), Index("date")])
data class WorkOvertimeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val jobId: Long,
    val date: String,
    val minutes: Int,
    /** NORMAL | NIGHT | HOLIDAY */
    val kind: String = "NORMAL",
    val rateCentsOverride: Long? = null,
    /** PAY | TIME */
    val compensation: String = "PAY",
    /** Cobrada o disfrutada. */
    val settled: Boolean = false,
    val note: String = "",
    val isDemo: Boolean = false,
    val createdAt: Long,
)

@Entity(tableName = "work_payslips", indices = [Index("jobId"), Index(value = ["year", "month"])])
data class WorkPayslipEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val jobId: Long? = null,
    val year: Int,
    val month: Int,
    /** REGULAR | EXTRA */
    val kind: String = "REGULAR",
    val company: String = "",
    val grossCents: Long? = null,
    val netCents: Long? = null,
    val baseCents: Long? = null,
    val complementsCents: Long? = null,
    val overtimeCents: Long? = null,
    val deductionsCents: Long? = null,
    val irpfCents: Long? = null,
    val socialSecurityCents: Long? = null,
    /** Documento con el PDF o la foto (nodo de documentos). */
    val documentId: Long? = null,
    /** Texto libre del usuario (cifrado con la clave del teléfono). */
    val note: String = "",
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "work_absences", indices = [Index("startDate")])
data class WorkAbsenceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val jobId: Long? = null,
    val startDate: String,
    val endDate: String,
    val startMinute: Int? = null,
    val endMinute: Int? = null,
    /** ILLNESS | SICK_LEAVE | MEDICAL_APPOINTMENT | PAID_LEAVE | UNPAID_LEAVE | PERSONAL | JUSTIFIED | CUSTOM */
    val reason: String,
    /** Motivo personalizado (cifrado si la ausencia es sensible). */
    val customReason: String = "",
    /** Notas privadas (siempre cifradas con la clave del teléfono). */
    val notes: String = "",
    /** Justificante (documento; si la ausencia es sensible, va a la bóveda). */
    val documentId: Long? = null,
    /** NOT_REQUIRED | PENDING | SUBMITTED | ACCEPTED | REJECTED */
    val justification: String = "PENDING",
    /** Motivo médico o sensible: protección reforzada (pide huella para ver el detalle). */
    val sensitive: Boolean = false,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)
