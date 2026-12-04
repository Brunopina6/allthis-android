package com.allthis.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.allthis.core.database.entity.FinBudgetEntity
import com.allthis.core.database.entity.FinCategoryEntity
import com.allthis.core.database.entity.FinLoanEntity
import com.allthis.core.database.entity.FinLoanEventEntity
import com.allthis.core.database.entity.FinMerchantRuleEntity
import com.allthis.core.database.entity.FinReceiptEntity
import com.allthis.core.database.entity.FinReceiptItemEntity
import com.allthis.core.database.entity.FinSubscriptionEntity
import com.allthis.core.database.entity.FinSubscriptionPriceEntity
import com.allthis.core.database.entity.FinTransactionEntity
import com.allthis.core.database.entity.WorkAbsenceEntity
import com.allthis.core.database.entity.WorkDayEntity
import com.allthis.core.database.entity.WorkJobEntity
import com.allthis.core.database.entity.WorkOvertimeEntity
import com.allthis.core.database.entity.WorkPayslipEntity
import com.allthis.core.database.entity.WorkShiftTypeEntity
import kotlinx.coroutines.flow.Flow

/** Fila del historial de precios: línea de ticket + comercio y fecha del ticket. */
data class PriceRow(
    val productKey: String,
    val name: String,
    val quantityMilli: Long,
    val unit: String,
    val unitPriceCents: Long?,
    val totalCents: Long,
    val discountCents: Long,
    val merchant: String,
    val occurredAt: Long,
)

@Dao
interface FinanceDao {
    // ---- categorías
    @Query("SELECT * FROM fin_categories ORDER BY sortOrder, name")
    fun observeCategories(): Flow<List<FinCategoryEntity>>

    @Query("SELECT * FROM fin_categories")
    suspend fun categories(): List<FinCategoryEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCategories(c: List<FinCategoryEntity>)

    @Upsert
    suspend fun upsertCategory(c: FinCategoryEntity): Long

    // ---- movimientos
    @Query("SELECT * FROM fin_transactions ORDER BY occurredAt DESC, id DESC")
    fun observeTransactions(): Flow<List<FinTransactionEntity>>

    @Query("SELECT * FROM fin_transactions WHERE id = :id")
    fun observeTransaction(id: Long): Flow<FinTransactionEntity?>

    @Query("SELECT * FROM fin_transactions WHERE id = :id")
    suspend fun transaction(id: Long): FinTransactionEntity?

    @Query("SELECT * FROM fin_transactions WHERE occurredAt >= :from ORDER BY occurredAt DESC")
    suspend fun transactionsSince(from: Long): List<FinTransactionEntity>

    @Query("SELECT * FROM fin_transactions WHERE occurredAt BETWEEN :from AND :to")
    suspend fun transactionsBetween(from: Long, to: Long): List<FinTransactionEntity>

    @Upsert
    suspend fun upsertTransaction(t: FinTransactionEntity): Long

    @Query("DELETE FROM fin_transactions WHERE id = :id")
    suspend fun deleteTransaction(id: Long)

    @Query("UPDATE fin_transactions SET categoryKey = :category, categoryAuto = 0, updatedAt = :now WHERE merchantKey = :merchantKey AND categoryAuto = 1")
    suspend fun recategorizeAuto(merchantKey: String, category: String, now: Long): Int

    // ---- reglas aprendidas
    @Query("SELECT * FROM fin_merchant_rules")
    suspend fun rules(): List<FinMerchantRuleEntity>

    @Upsert
    suspend fun upsertRule(r: FinMerchantRuleEntity)

    // ---- presupuestos
    @Query("SELECT * FROM fin_budgets ORDER BY categoryKey IS NOT NULL, limitCents DESC")
    fun observeBudgets(): Flow<List<FinBudgetEntity>>

    @Query("SELECT * FROM fin_budgets WHERE active = 1")
    suspend fun activeBudgets(): List<FinBudgetEntity>

    @Upsert
    suspend fun upsertBudget(b: FinBudgetEntity): Long

    @Query("UPDATE fin_budgets SET alertPeriod = :period, alertLevel = :level WHERE id = :id")
    suspend fun setBudgetAlert(id: Long, period: String, level: Int)

    @Query("DELETE FROM fin_budgets WHERE id = :id")
    suspend fun deleteBudget(id: Long)

    // ---- tickets
    @Query("SELECT * FROM fin_receipts ORDER BY occurredAt DESC")
    fun observeReceipts(): Flow<List<FinReceiptEntity>>

    @Query("SELECT * FROM fin_receipts WHERE id = :id")
    suspend fun receipt(id: Long): FinReceiptEntity?

    @Query("SELECT * FROM fin_receipt_items WHERE receiptId = :id ORDER BY id")
    suspend fun receiptItems(id: Long): List<FinReceiptItemEntity>

    @Upsert
    suspend fun upsertReceipt(r: FinReceiptEntity): Long

    @Insert
    suspend fun insertItems(items: List<FinReceiptItemEntity>)

    @Query("DELETE FROM fin_receipt_items WHERE receiptId = :id")
    suspend fun deleteItems(id: Long)

    @Query("DELETE FROM fin_receipts WHERE id = :id")
    suspend fun deleteReceipt(id: Long)

    @Query(
        "SELECT i.productKey, i.name, i.quantityMilli, i.unit, i.unitPriceCents, i.totalCents, i.discountCents, r.merchant, r.occurredAt " +
            "FROM fin_receipt_items i JOIN fin_receipts r ON r.id = i.receiptId ORDER BY r.occurredAt DESC",
    )
    fun observePriceRows(): Flow<List<PriceRow>>

    // ---- suscripciones
    @Query("SELECT * FROM fin_subscriptions ORDER BY status = 'CANCELLED', nextCharge")
    fun observeSubscriptions(): Flow<List<FinSubscriptionEntity>>

    @Query("SELECT * FROM fin_subscriptions WHERE id = :id")
    suspend fun subscription(id: Long): FinSubscriptionEntity?

    @Upsert
    suspend fun upsertSubscription(s: FinSubscriptionEntity): Long

    @Query("DELETE FROM fin_subscriptions WHERE id = :id")
    suspend fun deleteSubscription(id: Long)

    @Query("SELECT * FROM fin_subscription_prices WHERE subscriptionId = :id ORDER BY since")
    suspend fun subscriptionPrices(id: Long): List<FinSubscriptionPriceEntity>

    @Query("SELECT * FROM fin_subscription_prices ORDER BY since")
    fun observeSubscriptionPrices(): Flow<List<FinSubscriptionPriceEntity>>

    @Insert
    suspend fun insertSubscriptionPrice(p: FinSubscriptionPriceEntity)

    // ---- préstamos
    @Query("SELECT * FROM fin_loans ORDER BY active DESC, createdAt")
    fun observeLoans(): Flow<List<FinLoanEntity>>

    @Query("SELECT * FROM fin_loans WHERE id = :id")
    suspend fun loan(id: Long): FinLoanEntity?

    @Upsert
    suspend fun upsertLoan(l: FinLoanEntity): Long

    @Query("DELETE FROM fin_loans WHERE id = :id")
    suspend fun deleteLoan(id: Long)

    @Query("SELECT * FROM fin_loan_events ORDER BY date")
    fun observeLoanEvents(): Flow<List<FinLoanEventEntity>>

    @Insert
    suspend fun insertLoanEvent(e: FinLoanEventEntity): Long

    @Query("DELETE FROM fin_loan_events WHERE id = :id")
    suspend fun deleteLoanEvent(id: Long)

    // ---- datos de ejemplo (solo los marcados isDemo)
    @Query("DELETE FROM fin_transactions WHERE isDemo = 1") suspend fun deleteDemoTransactions()
    @Query("DELETE FROM fin_budgets WHERE isDemo = 1") suspend fun deleteDemoBudgets()
    @Query("DELETE FROM fin_receipts WHERE isDemo = 1") suspend fun deleteDemoReceipts()
    @Query("SELECT id FROM fin_subscriptions WHERE isDemo = 1") suspend fun demoSubscriptionIds(): List<Long>
    @Query("DELETE FROM fin_loans WHERE isDemo = 1") suspend fun deleteDemoLoans()

    @Transaction
    suspend fun replaceReceiptItems(receiptId: Long, items: List<FinReceiptItemEntity>) {
        deleteItems(receiptId)
        insertItems(items.map { it.copy(id = 0, receiptId = receiptId) })
    }
}

@Dao
interface WorkDao {
    @Query("SELECT * FROM work_jobs ORDER BY active DESC, createdAt")
    fun observeJobs(): Flow<List<WorkJobEntity>>

    @Query("SELECT * FROM work_jobs WHERE id = :id")
    suspend fun job(id: Long): WorkJobEntity?

    @Upsert
    suspend fun upsertJob(j: WorkJobEntity): Long

    @Query("SELECT * FROM work_shift_types ORDER BY startMinute")
    fun observeShiftTypes(): Flow<List<WorkShiftTypeEntity>>

    @Upsert
    suspend fun upsertShiftType(s: WorkShiftTypeEntity): Long

    @Query("DELETE FROM work_shift_types WHERE id = :id")
    suspend fun deleteShiftType(id: Long)

    @Query("SELECT * FROM work_days ORDER BY date")
    fun observeDays(): Flow<List<WorkDayEntity>>

    @Query("SELECT * FROM work_days WHERE jobId = :jobId AND date = :date")
    suspend fun day(jobId: Long, date: String): WorkDayEntity?

    @Upsert
    suspend fun upsertDay(d: WorkDayEntity): Long

    @Query("DELETE FROM work_days WHERE jobId = :jobId AND date = :date")
    suspend fun deleteDay(jobId: Long, date: String)

    @Query("SELECT * FROM work_overtime ORDER BY date DESC, id DESC")
    fun observeOvertime(): Flow<List<WorkOvertimeEntity>>

    @Upsert
    suspend fun upsertOvertime(o: WorkOvertimeEntity): Long

    @Query("DELETE FROM work_overtime WHERE id = :id")
    suspend fun deleteOvertime(id: Long)

    @Query("SELECT * FROM work_payslips ORDER BY year DESC, month DESC, kind")
    fun observePayslips(): Flow<List<WorkPayslipEntity>>

    @Query("SELECT * FROM work_payslips WHERE id = :id")
    suspend fun payslip(id: Long): WorkPayslipEntity?

    @Upsert
    suspend fun upsertPayslip(p: WorkPayslipEntity): Long

    @Query("DELETE FROM work_payslips WHERE id = :id")
    suspend fun deletePayslip(id: Long)

    @Query("SELECT * FROM work_absences ORDER BY startDate DESC")
    fun observeAbsences(): Flow<List<WorkAbsenceEntity>>

    @Query("SELECT * FROM work_absences WHERE id = :id")
    suspend fun absence(id: Long): WorkAbsenceEntity?

    @Upsert
    suspend fun upsertAbsence(a: WorkAbsenceEntity): Long

    @Query("DELETE FROM work_absences WHERE id = :id")
    suspend fun deleteAbsence(id: Long)

    // ---- datos de ejemplo (solo los marcados isDemo)
    @Query("SELECT id FROM work_jobs WHERE isDemo = 1") suspend fun demoJobIds(): List<Long>
    @Query("DELETE FROM work_jobs WHERE isDemo = 1") suspend fun deleteDemoJobs()
    @Query("DELETE FROM work_shift_types WHERE jobId IN (:jobs)") suspend fun deleteShiftTypesOf(jobs: List<Long>)
    @Query("DELETE FROM work_days WHERE jobId IN (:jobs)") suspend fun deleteDaysOf(jobs: List<Long>)
    @Query("DELETE FROM work_overtime WHERE isDemo = 1") suspend fun deleteDemoOvertime()
    @Query("DELETE FROM work_payslips WHERE isDemo = 1") suspend fun deleteDemoPayslips()
    @Query("DELETE FROM work_absences WHERE isDemo = 1") suspend fun deleteDemoAbsences()
}
