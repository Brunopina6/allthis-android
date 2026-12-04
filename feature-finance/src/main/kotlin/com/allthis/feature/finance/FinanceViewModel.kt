package com.allthis.feature.finance

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.DocumentCategory
import com.allthis.core.data.model.DocumentKind
import com.allthis.core.data.model.FinBudget
import com.allthis.core.data.model.FinCategory
import com.allthis.core.data.model.FinLoan
import com.allthis.core.data.model.FinLoanEvent
import com.allthis.core.data.model.FinReceipt
import com.allthis.core.data.model.FinSubscription
import com.allthis.core.data.model.FinTransaction
import com.allthis.core.data.model.OcrState
import com.allthis.core.data.repository.ReceiptDraft
import com.allthis.core.finance.BudgetStatus
import com.allthis.core.finance.Budgets
import com.allthis.core.finance.FinanceStats
import com.allthis.core.finance.ParsedReceipt
import com.allthis.core.finance.PriceObservation
import com.allthis.core.finance.ReceiptLine
import com.allthis.core.finance.ReceiptParser
import com.allthis.core.finance.RecurringDetector
import com.allthis.core.finance.RecurringSuggestion
import com.allthis.core.finance.TxFact
import com.allthis.core.scan.OcrEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Todo lo que pinta la pantalla de Finanzas, calculado a partir de datos reales (nada inventado). */
data class FinanceState(
    val loaded: Boolean = false,
    val transactions: List<FinTransaction> = emptyList(),
    val categories: List<FinCategory> = emptyList(),
    val budgets: List<FinBudget> = emptyList(),
    val receipts: List<FinReceipt> = emptyList(),
    val prices: List<PriceObservation> = emptyList(),
    val subscriptions: List<FinSubscription> = emptyList(),
    val subscriptionPrices: Map<Long, List<Pair<LocalDate, Long>>> = emptyMap(),
    val loans: List<FinLoan> = emptyList(),
    val loanEvents: List<FinLoanEvent> = emptyList(),
    val dismissedSuggestions: Set<String> = emptySet(),
) {
    val facts: List<TxFact> by lazy { transactions.map { it.fact() } }
    val names: Map<String, String> by lazy { categories.associate { it.key to it.name } }
    fun name(key: String?) = key?.let { names[it] ?: it } ?: "Gasto total"
    fun category(key: String) = categories.firstOrNull { it.key == key }
    val toReview get() = transactions.filter { it.status == com.allthis.core.finance.TxStatus.REVIEW }
    val duplicates get() = transactions.filter { it.status == com.allthis.core.finance.TxStatus.DUPLICATE }
    fun budgetStatuses(ym: YearMonth): List<BudgetStatus> = budgets.filter { it.active }.map { Budgets.status(it.def(), facts, ym) }
    val suggestions: List<RecurringSuggestion> by lazy {
        RecurringDetector.detect(facts, subscriptions.map { it.merchantKey }.toSet()).filter { it.merchantKey !in dismissedSuggestions }
    }
    fun summary(today: LocalDate) = FinanceStats.summary(facts, today) { name(it) }
}

/** Borrador de ticket leído por OCR, pendiente de que el usuario lo confirme o corrija. */
data class ReceiptReview(val parsed: ParsedReceipt, val documentId: Long?, val ocrEmpty: Boolean)

class FinanceViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    private val zone = ZoneId.systemDefault()
    private val dismissed = MutableStateFlow<Set<String>>(emptySet())
    val message = MutableStateFlow<String?>(null)
    val review = MutableStateFlow<ReceiptReview?>(null)
    val busy = MutableStateFlow(false)

    private val base = combine(data.finance.observeTransactions(), data.finance.observeCategories(), data.finance.observeBudgets(), data.finance.observeReceipts(), data.finance.observePrices()) { t, c, b, r, p ->
        FinanceState(true, t, c, b, r, p)
    }
    private val extra = combine(data.finance.observeSubscriptions(), data.finance.observeSubscriptionPrices(), data.finance.observeLoans(), data.finance.observeLoanEvents(), dismissed) { s, sp, l, le, d ->
        listOf(s, sp, l, le, d)
    }

    @Suppress("UNCHECKED_CAST")
    val state: StateFlow<FinanceState> = combine(base, extra) { b, e ->
        b.copy(
            subscriptions = e[0] as List<FinSubscription>, subscriptionPrices = e[1] as Map<Long, List<Pair<LocalDate, Long>>>,
            loans = e[2] as List<FinLoan>, loanEvents = e[3] as List<FinLoanEvent>, dismissedSuggestions = e[4] as Set<String>,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FinanceState())

    init {
        viewModelScope.launch {
            runCatching { data.finance.ensureCategories() }
            runCatching { data.finance.refreshSubscriptions() }
        }
    }

    private fun launch(ok: String? = null, block: suspend () -> Unit) = viewModelScope.launch {
        runCatching { block() }.onSuccess { if (ok != null) message.value = ok }.onFailure { message.value = it.message ?: "No se pudo guardar" }
    }

    // movimientos
    fun saveTransaction(t: FinTransaction, categoryChanged: Boolean) = launch("Guardado") { data.finance.save(t, userCategory = categoryChanged || t.id == 0L) }
    fun deleteTransaction(id: Long) = launch("Movimiento eliminado") { data.finance.delete(id) }
    fun keepAsDistinct(id: Long) = launch("Se mantiene como gasto distinto") { data.finance.keepAsDistinct(id) }
    fun addCategory(name: String, income: Boolean, onKey: (String) -> Unit) = launch { onKey(data.finance.saveCategory(name, null, income, "sage")) }

    // presupuestos
    fun saveBudget(b: FinBudget) = launch("Presupuesto guardado") { data.finance.saveBudget(b); data.finance.checkBudgets() }
    fun deleteBudget(id: Long) = launch("Presupuesto eliminado") { data.finance.deleteBudget(id) }

    // suscripciones
    fun saveSubscription(s: FinSubscription) = launch("Suscripción guardada") { data.finance.saveSubscription(s) }
    fun deleteSubscription(id: Long) = launch("Suscripción eliminada") { data.finance.deleteSubscription(id) }
    fun recordCharge(id: Long) = launch("Cobro registrado como gasto") { data.finance.recordCharge(id) }
    /** La sugerencia SOLO se convierte en suscripción si el usuario la confirma. */
    fun confirmSuggestion(s: RecurringSuggestion) = launch("Suscripción añadida") {
        val period = when (s.periodDays) { in 6..8 -> com.allthis.core.finance.BillingPeriod.WEEKLY; in 27..33 -> com.allthis.core.finance.BillingPeriod.MONTHLY; in 85..95 -> com.allthis.core.finance.BillingPeriod.QUARTERLY; else -> com.allthis.core.finance.BillingPeriod.YEARLY }
        data.finance.saveSubscription(FinSubscription(name = s.merchant, amountCents = s.typicalCents, period = period, nextCharge = com.allthis.core.finance.SubscriptionMath.next(s.lastDate, period)))
    }
    fun dismissSuggestion(key: String) { dismissed.value = dismissed.value + key }

    // préstamos
    fun saveLoan(l: FinLoan) = launch("Préstamo guardado") { data.finance.saveLoan(l) }
    fun deleteLoan(id: Long) = launch("Préstamo eliminado") { data.finance.deleteLoan(id) }
    fun addLoanEvent(e: FinLoanEvent) = launch("Registrado") { data.finance.addLoanEvent(e) }
    fun deleteLoanEvent(id: Long) = launch { data.finance.deleteLoanEvent(id) }

    // tickets
    /** Guarda la foto/PDF del ticket en Archivos, la lee con OCR en el teléfono y propone un borrador para revisar. */
    fun importReceipt(ocr: OcrEngine, uri: Uri) = viewModelScope.launch {
        busy.value = true
        try {
            val stored = data.files.import(uri).file
            val docId = data.documents.createFromFile(stored, "Ticket", DocumentCategory.TICKETS, kind = DocumentKind.SCAN)
            val text = runCatching { ocr.recognize(data.files.fileOf(stored), stored.mimeType) }.getOrDefault("")
            if (text.isNotBlank()) data.documents.setOcr(docId, text, OcrState.DONE)
            review.value = ReceiptReview(ReceiptParser.parse(text), docId, text.isBlank())
        } catch (e: Exception) {
            message.value = e.message ?: "No se pudo leer el ticket"
        } finally { busy.value = false }
    }

    fun startManualReceipt() { review.value = ReceiptReview(ParsedReceipt(null, null, null, emptyList(), 0), null, true) }
    fun cancelReview() { review.value = null }

    fun confirmReceipt(merchant: String, date: LocalDate, totalCents: Long, lines: List<ReceiptLine>, categoryKey: String, documentId: Long?) = launch("Ticket guardado") {
        val at = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        data.finance.saveReceipt(ReceiptDraft(merchant.ifBlank { "Comercio sin nombre" }, at, totalCents, lines, documentId, categoryKey = categoryKey))
        if (documentId != null) runCatching {
            data.documents.get(documentId)?.let { d -> data.documents.save(d.copy(title = "Ticket · ${merchant.ifBlank { "comercio" }} · $date")) }
        }
        review.value = null
    }

    fun deleteReceipt(id: Long) = launch("Ticket eliminado (el gasto se conserva)") { data.finance.deleteReceipt(id) }
    suspend fun receiptLines(id: Long) = data.finance.receiptLines(id)
    suspend fun transaction(id: Long) = data.finance.transaction(id)
    suspend fun current() = state.first { it.loaded }
}
