package com.allthis.core.data

import com.allthis.core.data.model.FinBudget
import com.allthis.core.data.model.FinLoan
import com.allthis.core.data.model.FinSubscription
import com.allthis.core.data.model.FinTransaction
import com.allthis.core.data.model.LoanKind
import com.allthis.core.data.model.WorkAbsence
import com.allthis.core.data.model.WorkJob
import com.allthis.core.data.model.WorkOvertime
import com.allthis.core.data.model.WorkPayslip
import com.allthis.core.data.model.WorkShiftType
import com.allthis.core.data.repository.FinanceRepository
import com.allthis.core.data.repository.ReceiptDraft
import com.allthis.core.data.repository.WorkRepository
import com.allthis.core.database.dao.FinanceDao
import com.allthis.core.database.dao.WorkDao
import com.allthis.core.finance.AbsenceReason
import com.allthis.core.finance.BillingPeriod
import com.allthis.core.finance.Compensation
import com.allthis.core.finance.DayKind
import com.allthis.core.finance.Justification
import com.allthis.core.finance.OvertimeKind
import com.allthis.core.finance.QtyUnit
import com.allthis.core.finance.RatePpm
import com.allthis.core.finance.ReceiptLine
import com.allthis.core.finance.TxType
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Datos de EJEMPLO de finanzas y trabajo: comercios y empresas ficticios, marcados isDemo y eliminables.
 * Solo se crean cuando el usuario pide ver la app con datos de ejemplo.
 */
class Phase4Demo(
    private val finance: FinanceRepository,
    private val work: WorkRepository,
    private val financeDao: FinanceDao,
    private val workDao: WorkDao,
    private val tasks: com.allthis.core.data.repository.TaskRepository,
) {
    suspend fun seed() {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        fun at(d: LocalDate, h: Int = 12) = d.atTime(LocalTime.of(h, 0)).atZone(zone).toInstant().toEpochMilli()
        finance.ensureCategories()
        val rows = listOf(
            Triple(0L, "Supermercado Ejemplo", 5_430L), Triple(1L, "Gasolinera Ejemplo", 6_000L), Triple(2L, "Cafetería Ejemplo", 360L),
            Triple(4L, "Supermercado Ejemplo", 3_215L), Triple(6L, "Restaurante Ejemplo", 4_850L), Triple(9L, "Farmacia Ejemplo", 1_290L),
            Triple(12L, "Tienda de Ropa Ejemplo", 3_999L), Triple(15L, "Gasolinera Ejemplo", 5_500L), Triple(33L, "Supermercado Ejemplo", 6_120L),
            Triple(36L, "Gasolinera Ejemplo", 7_000L), Triple(40L, "Restaurante Ejemplo", 3_900L), Triple(45L, "Cafetería Ejemplo", 420L),
        )
        val cats = mapOf("Supermercado" to "supermercados", "Gasolinera" to "gasolineras", "Cafetería" to "cafeterias", "Restaurante" to "restaurantes", "Farmacia" to "farmacias", "Tienda de Ropa" to "ropa")
        for ((days, merchant, cents) in rows) {
            val cat = cats.entries.first { merchant.startsWith(it.key) }.value
            finance.save(FinTransaction(amountCents = cents, merchant = merchant, categoryKey = cat, occurredAt = at(today.minusDays(days)), isDemo = true), userCategory = false)
        }
        finance.save(FinTransaction(amountCents = 165_000, type = TxType.INCOME, merchant = "Nómina Empresa Ejemplo", categoryKey = "nomina", occurredAt = at(today.withDayOfMonth(1)), isDemo = true), userCategory = false)
        finance.saveBudget(FinBudget(categoryKey = "supermercados", limitCents = 40_000, isDemo = true))
        finance.saveBudget(FinBudget(categoryKey = "gasolineras", limitCents = 25_000, isDemo = true))
        finance.saveBudget(FinBudget(categoryKey = "restaurantes", limitCents = 10_000, isDemo = true))
        finance.saveSubscription(FinSubscription(name = "Streaming Ejemplo", amountCents = 1_299, period = BillingPeriod.MONTHLY, nextCharge = today.plusDays(5), startedOn = today.minusMonths(7), isDemo = true))
        finance.saveSubscription(FinSubscription(name = "Gimnasio Ejemplo", amountCents = 3_490, period = BillingPeriod.MONTHLY, nextCharge = today.plusDays(12), categoryKey = "ocio", startedOn = today.minusMonths(3), isDemo = true))
        finance.saveLoan(FinLoan(name = "Hipoteca de ejemplo", kind = LoanKind.MORTGAGE, lender = "Banco Ejemplo", principalCents = 15_000_000, rate = RatePpm(25_000), termMonths = 300,
            firstPayment = today.minusYears(3).withDayOfMonth(1), isDemo = true))
        finance.saveReceipt(ReceiptDraft("Supermercado Ejemplo", at(today), 5_430, listOf(
            ReceiptLine("LECHE ENTERA 1,5L", 4000, QtyUnit.UNIT, 125, 500), ReceiptLine("PAN DE BARRA", 1000, QtyUnit.UNIT, 95, 95),
            ReceiptLine("PLATANO", 1100, QtyUnit.KG, 199, 219), ReceiptLine("ACEITE OLIVA 1L", 1000, QtyUnit.UNIT, 895, 895),
            ReceiptLine("OTROS PRODUCTOS DE EJEMPLO", 1000, QtyUnit.UNIT, 3721, 3721),
        ), documentId = null))
        // Marca como demo el ticket creado (saveReceipt no recibe isDemo para no complicar la API pública).
        markReceiptsDemo()

        val job = work.saveJob(WorkJob(company = "Empresa Ejemplo S.L.", position = "Puesto de ejemplo", hourlyRateCents = 1_500, overtimeRateCents = 1_800, nightRateCents = 2_200, isDemo = true))
        val morning = work.saveShiftType(WorkShiftType(jobId = job, name = "Mañana", startMinute = 7 * 60, endMinute = 15 * 60, breakMinutes = 30, colorKey = "yellow"))
        work.saveShiftType(WorkShiftType(jobId = job, name = "Tarde", startMinute = 15 * 60, endMinute = 23 * 60, breakMinutes = 30, colorKey = "lavender"))
        val monday = today.with(java.time.DayOfWeek.MONDAY)
        work.applyShift(job, (0L..4L).map { monday.plusDays(it) }, WorkShiftType(morning, job, "Mañana", 7 * 60, 15 * 60, 30), DayKind.WORK)
        work.applyShift(job, listOf(monday.plusDays(5), monday.plusDays(6)), null, DayKind.OFF)
        work.saveOvertime(WorkOvertime(jobId = job, date = today.minusDays(3), minutes = 120, isDemo = true))
        work.saveOvertime(WorkOvertime(jobId = job, date = today.minusDays(10), minutes = 90, kind = OvertimeKind.NIGHT, isDemo = true))
        work.saveOvertime(WorkOvertime(jobId = job, date = today.minusDays(20), minutes = 60, compensation = Compensation.TIME, isDemo = true))
        val last = today.minusMonths(1)
        work.savePayslip(WorkPayslip(jobId = job, year = last.year, month = last.monthValue, company = "Empresa Ejemplo S.L.", grossCents = 205_000, netCents = 165_000,
            baseCents = 180_000, complementsCents = 15_000, overtimeCents = 10_000, deductionsCents = 40_000, irpfCents = 26_000, socialSecurityCents = 14_000, isDemo = true))
        work.saveAbsence(WorkAbsence(jobId = job, start = today.minusDays(14), end = today.minusDays(14), reason = AbsenceReason.PERSONAL, justification = Justification.NOT_REQUIRED, notes = "Ejemplo", isDemo = true))
    }

    private suspend fun markReceiptsDemo() {
        financeDao.observeReceipts().first().filter { it.merchant == "Supermercado Ejemplo" }.forEach { r ->
            financeDao.upsertReceipt(r.copy(isDemo = true))
            r.transactionId?.let { tid -> financeDao.transaction(tid)?.let { financeDao.upsertTransaction(it.copy(isDemo = true)) } }
        }
    }

    suspend fun removeDemo() {
        financeDao.demoSubscriptionIds().forEach { finance.deleteSubscription(it) }
        financeDao.deleteDemoReceipts()
        financeDao.deleteDemoTransactions()
        financeDao.deleteDemoBudgets()
        financeDao.deleteDemoLoans()
        val jobs = workDao.demoJobIds()
        if (jobs.isNotEmpty()) { workDao.deleteShiftTypesOf(jobs); workDao.deleteDaysOf(jobs) }
        workDao.deleteDemoOvertime(); workDao.deleteDemoPayslips(); workDao.deleteDemoAbsences(); workDao.deleteDemoJobs()
    }
}
