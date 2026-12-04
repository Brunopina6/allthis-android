package com.allthis.core.data.repository

import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.Clock
import com.allthis.core.data.model.FinBudget
import com.allthis.core.data.model.FinCategory
import com.allthis.core.data.model.FinLoan
import com.allthis.core.data.model.FinLoanEvent
import com.allthis.core.data.model.FinReceipt
import com.allthis.core.data.model.FinSubscription
import com.allthis.core.data.model.FinTransaction
import com.allthis.core.data.model.SubStatus
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.model.TaskKind
import com.allthis.core.data.model.localDay
import com.allthis.core.data.model.toEntity
import com.allthis.core.data.model.toLine
import com.allthis.core.data.model.toModel
import com.allthis.core.data.security.ModuleAccess
import com.allthis.core.database.dao.FinanceDao
import com.allthis.core.database.entity.FinBudgetEntity
import com.allthis.core.database.entity.FinCategoryEntity
import com.allthis.core.database.entity.FinLoanEntity
import com.allthis.core.database.entity.FinLoanEventEntity
import com.allthis.core.database.entity.FinMerchantRuleEntity
import com.allthis.core.database.entity.FinReceiptEntity
import com.allthis.core.database.entity.FinReceiptItemEntity
import com.allthis.core.database.entity.FinSubscriptionEntity
import com.allthis.core.database.entity.FinSubscriptionPriceEntity
import com.allthis.core.finance.Budgets
import com.allthis.core.finance.Categories
import com.allthis.core.finance.Classifier
import com.allthis.core.finance.DedupDecision
import com.allthis.core.finance.Deduplicator
import com.allthis.core.finance.Merchants
import com.allthis.core.finance.Money
import com.allthis.core.finance.ParsedOperation
import com.allthis.core.finance.PriceMath
import com.allthis.core.finance.PriceObservation
import com.allthis.core.finance.ReceiptLine
import com.allthis.core.finance.SubscriptionMath
import com.allthis.core.finance.TxSource
import com.allthis.core.finance.TxStatus
import com.allthis.core.finance.TxType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs

/** Contrato con quien publica avisos (core-bank). core-data no conoce Android Notifications. */
fun interface FinanceAlerts { fun budgetReached(budgetId: Long, name: String, percent: Int, spentCents: Long, limitCents: Long) }

sealed interface IngestResult {
    data class Saved(val id: Long, val status: TxStatus) : IngestResult
    data class Repeated(val existingId: Long) : IngestResult
    data class PossibleDuplicate(val id: Long, val of: Long) : IngestResult
}

/** Borrador de ticket confirmado por el usuario. */
data class ReceiptDraft(
    val merchant: String,
    val occurredAt: Long,
    val totalCents: Long,
    val lines: List<ReceiptLine>,
    val documentId: Long?,
    /** Movimiento al que vincularlo (si el usuario eligió uno); si es null se busca uno compatible o se crea. */
    val transactionId: Long? = null,
    val categoryKey: String = "supermercados",
)

/** Nodo NODE-FIN: movimientos, categorías aprendidas, presupuestos, tickets, precios, suscripciones y préstamos. */
class FinanceRepository(
    private val dao: FinanceDao,
    private val tasks: TaskRepository,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
    private val access: () -> ModuleAccess,
    private val alerts: () -> FinanceAlerts,
) {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private fun today(): LocalDate = localDay(clock.now(), zone)

    // ------------------------------------------------------------------ categorías

    suspend fun ensureCategories() {
        dao.insertCategories(Categories.builtin.mapIndexed { i, c -> FinCategoryEntity(key = c.key, name = c.name, parentKey = c.parentKey, income = c.income, colorKey = c.colorKey, iconKey = c.iconKey, builtin = true, sortOrder = i) })
    }

    fun observeCategories(): Flow<List<FinCategory>> = dao.observeCategories().map { l -> l.map { it.toModel() } }

    suspend fun saveCategory(name: String, parentKey: String?, income: Boolean, colorKey: String): String {
        val base = com.allthis.core.common.text.TextNormalizer.words(name).joinToString("_").take(30).ifEmpty { "categoria" }
        val existing = dao.categories().map { it.key }.toSet()
        var key = base; var i = 2
        while (key in existing) key = "${base}_${i++}"
        dao.upsertCategory(FinCategoryEntity(key = key, name = name.trim(), parentKey = parentKey, income = income, colorKey = colorKey, iconKey = "other", builtin = false, sortOrder = 1000))
        return key
    }

    suspend fun renameCategory(cat: FinCategory, name: String, archived: Boolean) {
        dao.categories().firstOrNull { it.key == cat.key }?.let { dao.upsertCategory(it.copy(name = name.trim().ifEmpty { it.name }, archived = archived)) }
    }

    // ------------------------------------------------------------------ movimientos

    fun observeTransactions(): Flow<List<FinTransaction>> = dao.observeTransactions().map { l -> l.map { it.toModel() } }
    fun observeTransaction(id: Long): Flow<FinTransaction?> = dao.observeTransaction(id).map { it?.toModel() }
    suspend fun transaction(id: Long): FinTransaction? = dao.transaction(id)?.toModel()

    suspend fun learnedRules(): Map<String, String> = dao.rules().associate { it.merchantKey to it.categoryKey }

    /**
     * Guarda un movimiento. Si [userCategory] es true y el comercio es conocido, se recuerda la categoría para
     * futuras compras de ese comercio y se corrigen los movimientos que el clasificador había puesto solo.
     */
    suspend fun save(tx: FinTransaction, userCategory: Boolean = true): Long {
        val now = clock.now()
        val key = Merchants.key(tx.merchant)
        var t = tx.copy(merchantKey = key, updatedAt = now, createdAt = if (tx.id == 0L) now else tx.createdAt.takeIf { it > 0 } ?: now)
        if (!userCategory && tx.id == 0L) {
            val c = Classifier.classify(tx.merchant, learnedRules(), tx.type)
            t = t.copy(categoryKey = c.categoryKey, categoryAuto = true)
        } else if (userCategory) t = t.copy(categoryAuto = false)
        // Un movimiento «por revisar» que ya tiene comercio pasa a confirmado al guardarlo el usuario.
        if (userCategory && t.status == TxStatus.REVIEW && t.merchant.isNotBlank()) t = t.copy(status = TxStatus.CONFIRMED)
        val id = dao.upsertTransaction(t.toEntity()).let { if (t.id != 0L) t.id else it }
        if (userCategory && key.isNotEmpty() && t.type == TxType.EXPENSE) learn(key, t.categoryKey)
        diagnostics.log("NODE-FIN", "INFO", if (tx.id == 0L) "tx created #$id" else "tx updated #$id")
        checkBudgets()
        return id
    }

    private suspend fun learn(merchantKey: String, categoryKey: String) {
        dao.upsertRule(FinMerchantRuleEntity(merchantKey, categoryKey, clock.now()))
        dao.recategorizeAuto(merchantKey, categoryKey, clock.now())
    }

    suspend fun delete(id: Long) { dao.deleteTransaction(id); diagnostics.log("NODE-FIN", "INFO", "tx deleted #$id"); checkBudgets() }

    /** El usuario confirma que NO era un duplicado: pasa a contar. */
    suspend fun keepAsDistinct(id: Long) {
        dao.transaction(id)?.let { dao.upsertTransaction(it.copy(status = if (it.merchant.isBlank()) TxStatus.REVIEW.name else TxStatus.CONFIRMED.name, duplicateOfId = null, updatedAt = clock.now())) }
        checkBudgets()
    }

    /** Aviso bancario ya interpretado por core-finance. Nunca se guarda el texto original del aviso. */
    suspend fun ingest(op: ParsedOperation): IngestResult {
        val recent = dao.transactionsSince(op.occurredAt - Deduplicator.SAME_NOTIFICATION_WINDOW_MS - 60_000).map { it.toModel().snapshot() }
        val decision = Deduplicator.decide(op, recent)
        if (decision is DedupDecision.SameNotification) return IngestResult.Repeated(decision.existingId)
        val merchant = op.merchant.orEmpty()
        val c = Classifier.classify(merchant, learnedRules(), op.type)
        val now = clock.now()
        val status = if (decision is DedupDecision.LikelyDuplicate) TxStatus.DUPLICATE else op.status
        val e = FinTransaction(
            amountCents = op.amountCents, currency = op.currency, type = op.type, status = status, merchant = merchant, merchantKey = Merchants.key(merchant),
            categoryKey = if (merchant.isBlank() && op.type == TxType.EXPENSE) Categories.OTHER else c.categoryKey, categoryAuto = true,
            occurredAt = op.occurredAt, source = TxSource.NOTIFICATION, sourceApp = op.sourceApp, fingerprint = op.fingerprint, cardLast4 = op.cardLast4,
            duplicateOfId = (decision as? DedupDecision.LikelyDuplicate)?.existingId, createdAt = now, updatedAt = now,
        )
        val id = dao.upsertTransaction(e.toEntity())
        diagnostics.log("NODE-BNK", "INFO", "notification tx #$id status=${status.name} profile=${op.profile}")
        checkBudgets()
        return if (decision is DedupDecision.LikelyDuplicate) IngestResult.PossibleDuplicate(id, decision.existingId) else IngestResult.Saved(id, status)
    }

    // ------------------------------------------------------------------ presupuestos

    fun observeBudgets(): Flow<List<FinBudget>> = dao.observeBudgets().map { l -> l.map { it.toModel() } }

    suspend fun saveBudget(b: FinBudget): Long {
        val id = dao.upsertBudget(FinBudgetEntity(b.id, b.categoryKey, b.limitCents, b.thresholds.joinToString(","), b.alertPeriod, b.alertLevel, b.active, b.isDemo, clock.now()))
        checkBudgets()
        return if (b.id != 0L) b.id else id
    }

    suspend fun deleteBudget(id: Long) = dao.deleteBudget(id)

    /** Comprueba umbrales (50/75/90/100 % o personalizados) y avisa UNA vez por umbral y mes. */
    suspend fun checkBudgets() {
        val ym = YearMonth.from(today())
        val period = ym.toString()
        val budgets = dao.activeBudgets()
        if (budgets.isEmpty()) return
        val from = ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = ym.atEndOfMonth().atTime(LocalTime.MAX).atZone(zone).toInstant().toEpochMilli()
        val facts = dao.transactionsBetween(from, to).map { it.toModel().fact() }
        val names = dao.categories().associate { it.key to it.name }
        for (be in budgets) {
            val b = be.toModel()
            val st = Budgets.status(b.def(), facts, ym)
            val already = if (be.alertPeriod == period) be.alertLevel else 0
            val level = Budgets.alertLevel(st, already)
            if (level != null) {
                dao.setBudgetAlert(be.id, period, level)
                runCatching { alerts().budgetReached(be.id, b.categoryKey?.let { names[it] ?: it } ?: "Gasto total", st.percent, st.spentCents, b.limitCents) }
            } else if (be.alertPeriod != period && st.level == 0 && be.alertLevel != 0) {
                dao.setBudgetAlert(be.id, period, 0)
            }
        }
    }

    // ------------------------------------------------------------------ tickets y precios

    fun observeReceipts(): Flow<List<FinReceipt>> = dao.observeReceipts().map { l -> l.map { it.toModel() } }
    suspend fun receipt(id: Long): FinReceipt? = dao.receipt(id)?.toModel()
    suspend fun receiptLines(id: Long): List<ReceiptLine> = dao.receiptItems(id).map { it.toLine() }

    /** Movimiento ya registrado que corresponde a este ticket (mismo importe, ±2 días, comercio compatible). */
    suspend fun findMatchingTransaction(totalCents: Long, occurredAt: Long, merchant: String): FinTransaction? {
        val day = 86_400_000L
        return dao.transactionsBetween(occurredAt - 2 * day, occurredAt + 2 * day).map { it.toModel() }
            .filter { it.type == TxType.EXPENSE && it.amountCents == totalCents && it.receiptId == null && it.status != TxStatus.CANCELLED && it.status != TxStatus.DUPLICATE }
            .filter { Deduplicator.merchantsCompatible(it.merchant, merchant) }
            .minByOrNull { abs(it.occurredAt - occurredAt) }
    }

    /** Guarda el ticket confirmado y lo vincula al gasto existente sin duplicarlo (o crea el gasto si no existe). */
    suspend fun saveReceipt(d: ReceiptDraft): Long {
        val now = clock.now()
        val linked = d.transactionId?.let { transaction(it) } ?: findMatchingTransaction(d.totalCents, d.occurredAt, d.merchant)
        val receiptId = dao.upsertReceipt(FinReceiptEntity(merchant = d.merchant.trim(), merchantKey = Merchants.key(d.merchant), occurredAt = d.occurredAt, totalCents = d.totalCents, transactionId = null, documentId = d.documentId, createdAt = now, updatedAt = now))
        dao.replaceReceiptItems(receiptId, d.lines.map { l ->
            FinReceiptItemEntity(receiptId = receiptId, name = l.name.trim(), productKey = PriceMath.productKey(l.name), quantityMilli = l.quantityMilli, unit = l.unit.name, unitPriceCents = l.unitPriceCents, totalCents = l.totalCents, discountCents = l.discountCents)
        })
        val txId = if (linked != null) {
            save(linked.copy(receiptId = receiptId, merchant = linked.merchant.ifBlank { d.merchant }, status = if (linked.status == TxStatus.REVIEW) TxStatus.CONFIRMED else linked.status), userCategory = false)
            linked.id
        } else {
            save(FinTransaction(amountCents = d.totalCents, merchant = d.merchant, categoryKey = d.categoryKey, occurredAt = d.occurredAt, source = TxSource.RECEIPT, receiptId = receiptId), userCategory = true)
        }
        dao.upsertReceipt(dao.receipt(receiptId)!!.copy(transactionId = txId))
        diagnostics.log("NODE-FIN", "INFO", "receipt #$receiptId items=${d.lines.size} linked=${linked != null}")
        return receiptId
    }

    /** Borra el ticket (y su historial de precios). El gasto se conserva: solo se desvincula. */
    suspend fun deleteReceipt(id: Long) {
        dao.receipt(id)?.transactionId?.let { tid -> dao.transaction(tid)?.let { dao.upsertTransaction(it.copy(receiptId = null)) } }
        dao.deleteReceipt(id)
    }

    fun observePrices(): Flow<List<PriceObservation>> = dao.observePriceRows().map { rows ->
        rows.map { r ->
            val line = ReceiptLine(r.name, r.quantityMilli, com.allthis.core.finance.QtyUnit.of(r.unit), r.unitPriceCents, r.totalCents, r.discountCents)
            PriceObservation(r.productKey, r.name, r.merchant, localDay(r.occurredAt), PriceMath.perItem(line), PriceMath.perStandardUnit(line))
        }
    }

    // ------------------------------------------------------------------ suscripciones

    fun observeSubscriptions(): Flow<List<FinSubscription>> = dao.observeSubscriptions().map { l -> l.map { it.toModel() } }
    fun observeSubscriptionPrices(): Flow<Map<Long, List<Pair<LocalDate, Long>>>> = dao.observeSubscriptionPrices().map { l ->
        l.groupBy { it.subscriptionId }.mapValues { (_, v) -> v.mapNotNull { p -> runCatching { LocalDate.parse(p.since) to p.amountCents }.getOrNull() } }
    }

    /**
     * Guarda una suscripción, su historial de precios (si cambia el importe) y el aviso previo a la renovación
     * o al final del periodo de prueba (reutiliza los recordatorios con alarma del nodo de tareas).
     */
    suspend fun saveSubscription(s: FinSubscription): Long {
        val now = clock.now()
        val today = today()
        val prev = if (s.id != 0L) dao.subscription(s.id) else null
        val next = s.nextCharge?.let { SubscriptionMath.upcoming(it, s.period, today) }
        var reminderId = prev?.reminderTaskId
        val alertDay = when {
            s.status == SubStatus.TRIAL && s.trialEnds != null -> s.trialEnds
            s.status == SubStatus.ACTIVE -> next
            else -> null
        }
        if (alertDay != null && s.remindDaysBefore != null) {
            val due = alertDay.minusDays(s.remindDaysBefore.toLong()).atTime(LocalTime.of(10, 0)).atZone(zone).toInstant().toEpochMilli()
            val hidden = runCatching { access().isProtected(ModuleIds.FINANCES) }.getOrDefault(false)
            val what = if (s.status == SubStatus.TRIAL) "Termina la prueba" else "Renovación"
            val existing = reminderId?.let { tasks.get(it) }
            val task = (existing ?: TaskItem(title = "", kind = TaskKind.REMINDER)).copy(
                // Si Finanzas está protegido, el recordatorio no revela el servicio ni el importe.
                title = if (hidden) "$what de una suscripción" else "$what: ${s.name.trim()}",
                notes = if (hidden) "Abre Finanzas para ver el detalle" else "${Money.format(s.amountCents, s.currency)} el ${alertDay.dayOfMonth}/${alertDay.monthValue}",
                dueAt = due, hasTime = true, notify = due > now, done = false,
            )
            reminderId = tasks.save(task)
        } else if (reminderId != null) { tasks.delete(reminderId); reminderId = null }
        val e = FinSubscriptionEntity(
            s.id, s.name.trim(), s.amountCents, s.currency, s.period.name, next?.toString(), s.trialEnds?.toString(), s.status.name, s.categoryKey,
            Merchants.key(s.name), s.remindDaysBefore, reminderId, (s.startedOn ?: prev?.startedOn?.let(LocalDate::parse) ?: today).toString(), s.note, s.isDemo,
            prev?.createdAt ?: now, now,
        )
        val id = dao.upsertSubscription(e).let { if (s.id != 0L) s.id else it }
        if (prev == null || prev.amountCents != s.amountCents) dao.insertSubscriptionPrice(FinSubscriptionPriceEntity(subscriptionId = id, amountCents = s.amountCents, since = (if (prev == null) e.startedOn else today.toString()) ?: today.toString()))
        diagnostics.log("NODE-FIN", "INFO", "subscription saved #$id")
        return id
    }

    suspend fun deleteSubscription(id: Long) {
        dao.subscription(id)?.reminderTaskId?.let { tasks.delete(it) }
        dao.deleteSubscription(id)
    }

    /** Registra el cobro de hoy como gasto real vinculado y avanza la próxima fecha. */
    suspend fun recordCharge(id: Long): Long? {
        val s = dao.subscription(id)?.toModel() ?: return null
        val txId = save(FinTransaction(amountCents = s.amountCents, currency = s.currency, merchant = s.name, categoryKey = s.categoryKey, occurredAt = clock.now(), source = TxSource.SUBSCRIPTION, subscriptionId = id), userCategory = true)
        val base = s.nextCharge ?: today()
        saveSubscription(s.copy(nextCharge = SubscriptionMath.next(base, s.period)))
        return txId
    }

    /** Avanza las fechas de cobro ya pasadas (y su aviso). Idempotente. */
    suspend fun refreshSubscriptions() {
        val today = today()
        dao.observeSubscriptions().first().map { it.toModel() }
            .filter { it.status == SubStatus.ACTIVE && it.nextCharge != null && it.nextCharge.isBefore(today) }
            .forEach { saveSubscription(it) }
    }

    // ------------------------------------------------------------------ préstamos

    fun observeLoans(): Flow<List<FinLoan>> = dao.observeLoans().map { l -> l.map { it.toModel() } }
    fun observeLoanEvents(): Flow<List<FinLoanEvent>> = dao.observeLoanEvents().map { l -> l.map { it.toModel() } }

    suspend fun saveLoan(l: FinLoan): Long {
        val now = clock.now()
        val prev = if (l.id != 0L) dao.loan(l.id) else null
        val id = dao.upsertLoan(FinLoanEntity(l.id, l.name.trim(), l.kind.name, l.lender.trim(), l.principalCents, l.rate.ppm, l.rateType.name, l.termMonths, l.firstPayment.toString(), l.openingFeeCents, l.note, l.active, l.isDemo, prev?.createdAt ?: now, now))
        return if (l.id != 0L) l.id else id
    }

    suspend fun deleteLoan(id: Long) = dao.deleteLoan(id)

    suspend fun addLoanEvent(e: FinLoanEvent): Long = dao.insertLoanEvent(FinLoanEventEntity(0, e.loanId, e.date.toString(), e.kind.name, e.amountCents, e.newRate?.ppm, e.strategy.name, e.note))
    suspend fun deleteLoanEvent(id: Long) = dao.deleteLoanEvent(id)
}
