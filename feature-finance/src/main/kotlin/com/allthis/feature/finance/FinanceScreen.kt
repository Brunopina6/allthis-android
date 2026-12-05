package com.allthis.feature.finance

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.data.model.FinTransaction
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SectionHeader
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import kotlinx.coroutines.launch
import com.allthis.core.finance.FinanceStats
import com.allthis.core.finance.Money
import com.allthis.core.finance.TxStatus
import com.allthis.core.finance.TxType
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Elemento a abrir al entrar (desde el buscador universal): tipo + id. */
data class FinanceTarget(val kind: String?, val id: Long)

data class FinanceActions(
    val onBack: () -> Unit,
    /** Abre un documento (foto/PDF de un ticket) en el nodo de documentos. */
    val openDocument: (Long) -> Unit = {},
)

enum class FinTab(val label: String) { OVERVIEW("Resumen"), MOVES("Movimientos"), BUDGETS("Presupuestos"), RECEIPTS("Tickets y precios"), SUBSCRIPTIONS("Suscripciones"), LOANS("Préstamos") }

internal val es: Locale = Locale.forLanguageTag("es-ES")
internal val dayFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", es)
internal val monthFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", es)
internal fun LocalDate.text() = dayFmt.format(this)
internal fun YearMonth.text() = monthFmt.format(this).replaceFirstChar { it.uppercase() }

@Composable
fun FinanceScreen(actions: FinanceActions, target: FinanceTarget? = null, vm: FinanceViewModel = viewModel { FinanceViewModel() }) {
    val state by vm.state.collectAsStateWithLifecycle()
    val review by vm.review.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(FinTab.OVERVIEW) }
    var bank by rememberSaveable { mutableStateOf(false) }
    // Sugerencia de activar la detección de pagos (se oculta al activarla o al cerrarla).
    val bankContext = androidx.compose.ui.platform.LocalContext.current
    val bankSettings = remember { com.allthis.core.bank.BankNotificationSettings(bankContext.applicationContext) }
    val bankPrefs by bankSettings.prefs.collectAsStateWithLifecycle(com.allthis.core.bank.BankDetectionPrefs(tipDismissed = true))
    val bankScope = androidx.compose.runtime.rememberCoroutineScope()
    val showBankTip = !bankPrefs.enabled && !bankPrefs.tipDismissed
    var editTx by remember { mutableStateOf<FinTransaction?>(null) }
    var loanId by rememberSaveable { mutableStateOf<Long?>(null) }
    var subscriptionId by rememberSaveable { mutableStateOf<Long?>(null) }
    var receiptId by rememberSaveable { mutableStateOf<Long?>(null) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(message) { message?.let { snack.showSnackbar(it); vm.message.value = null } }

    // Entrada desde el buscador: se abre el elemento concreto una sola vez.
    var handled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(target, state.loaded) {
        if (handled || target == null || !state.loaded) return@LaunchedEffect
        handled = true
        when (target.kind) {
            "subscription" -> { tab = FinTab.SUBSCRIPTIONS; subscriptionId = target.id }
            "loan" -> { tab = FinTab.LOANS; loanId = target.id }
            "receipt" -> { tab = FinTab.RECEIPTS; receiptId = target.id }
            "new" -> { tab = FinTab.MOVES; editTx = newTx() }
            else -> { tab = FinTab.MOVES; editTx = vm.transaction(target.id) }
        }
    }

    review?.let { r ->
        BackHandler { vm.cancelReview() }
        ReceiptReviewScreen(r, state, onCancel = vm::cancelReview, onConfirm = vm::confirmReceipt)
        return
    }
    if (bank) {
        BackHandler { bank = false }
        BankDetectionScreen(onBack = { bank = false })
        return
    }
    loanId?.let { id ->
        state.loans.firstOrNull { it.id == id }?.let { loan ->
            BackHandler { loanId = null }
            LoanDetailScreen(loan, state.loanEvents.filter { it.loanId == id }, vm, onBack = { loanId = null })
            return
        }
    }

    Box(Modifier.fillMaxSize().background(AllThisColors.Background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            ScreenTopBar("Finanzas", actions.onBack, icon = AllThisIcons.Finances) {
                IconButton({ bank = true }) { Icon(AllThisIcons.Bank, "Detección automática de gastos", tint = AllThisColors.SageDark) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FinTab.entries.forEach { t ->
                    val sel = t == tab
                    // La pestaña elegida (también al llegar desde el buscador) se desplaza hasta quedar visible.
                    val inView = remember { BringIntoViewRequester() }
                    LaunchedEffect(sel) { if (sel) inView.bringIntoView() }
                    val badge = when (t) { FinTab.MOVES -> state.toReview.size + state.duplicates.size; else -> 0 }
                    Pill(if (badge > 0) "${t.label} · $badge" else t.label, Modifier.bringIntoViewRequester(inView).pressable { tab = t }, if (sel) AllThisColors.SageContainer else AllThisColors.Surface, if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft, if (sel) AllThisIcons.Check else null)
                }
            }
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (tab) {
                    FinTab.OVERVIEW -> overview(state, onAdd = { editTx = newTx() }, onBank = { bank = true }, onDemoHint = {}, vm = vm, bankTip = showBankTip, onDismissBankTip = { bankScope.launch { bankSettings.dismissTip() } })
                    FinTab.MOVES -> moves(state, onEdit = { editTx = it }, onAdd = { editTx = newTx() }, vm = vm)
                    FinTab.BUDGETS -> budgetsTab(state, vm)
                    FinTab.RECEIPTS -> receiptsTab(state, vm, busy, onOpenReceipt = { receiptId = it })
                    FinTab.SUBSCRIPTIONS -> subscriptionsTab(state, vm, onOpen = { subscriptionId = it })
                    FinTab.LOANS -> loansTab(state, vm, onOpen = { loanId = it })
                }
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }
    editTx?.let { t -> TransactionEditor(t, state, onDismiss = { editTx = null }, vm = vm) }
    subscriptionId?.let { id -> SubscriptionSheet(state.subscriptions.firstOrNull { it.id == id }, state, vm, onDismiss = { subscriptionId = null }) }
    receiptId?.let { id -> state.receipts.firstOrNull { it.id == id }?.let { r -> ReceiptSheet(r, vm, actions.openDocument, onDismiss = { receiptId = null }) } }
}

private fun newTx() = FinTransaction(amountCents = 0, occurredAt = System.currentTimeMillis())

// ------------------------------------------------------------------ Resumen

private fun LazyListScope.overview(state: com.allthis.feature.finance.FinanceState, onAdd: () -> Unit, onBank: () -> Unit, onDemoHint: () -> Unit, vm: FinanceViewModel, bankTip: Boolean = false, onDismissBankTip: () -> Unit = {}) {
    val today = LocalDate.now()
    val ym = YearMonth.from(today)
    if (state.loaded && state.transactions.isEmpty()) {
        item {
            EmptyState(AllThisIcons.Wallet, "Aún no hay movimientos", "Añade un gasto a mano, escanea un ticket o activa la detección automática con los avisos de tu banco.", Modifier.fillMaxWidth()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    PrimaryButton("Añadir gasto", onAdd, icon = AllThisIcons.Add)
                    SubtleButton("Detección automática", onBank, icon = AllThisIcons.Bank)
                }
            }
        }
        return
    }
    val totals = FinanceStats.totals(state.facts, ym.atDay(1), today)
    item {
        AllThisCard(Modifier.fillMaxWidth()) {
            Text(ym.text(), style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
            Text(Money.format(totals.netExpenses), style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
            Text("gastado este mes", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Ingresos ${Money.format(totals.income)}", container = AllThisColors.SageContainer, content = AllThisColors.SageDeep)
                Pill((if (totals.savings >= 0) "Ahorro " else "Déficit ") + Money.format(kotlin.math.abs(totals.savings)), container = if (totals.savings >= 0) AllThisColors.TealContainer else AllThisColors.PeachContainer, content = if (totals.savings >= 0) AllThisColors.Teal else AllThisColors.Peach)
            }
            state.summary(today).forEach { Text("• $it", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft) }
            Row(Modifier.padding(top = 10.dp)) { PrimaryButton("Añadir", onAdd, icon = AllThisIcons.Add) }
        }
    }
    if (bankTip) item {
        AllThisCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(AllThisIcons.Bank, AllThisColors.TealContainer, AllThisColors.Teal, size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("¿Pagas con el móvil?", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                    Text("AllThis puede anotar solo cada pago de Google Wallet o de tu banco, y verlo al momento en tus gráficos.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton("Activarlo", onBank, icon = AllThisIcons.Bank)
                SubtleButton("Ahora no", onDismissBankTip)
            }
        }
    }
    val byCat = FinanceStats.byCategory(state.facts, ym.atDay(1), today)
    if (byCat.isNotEmpty()) item {
        AllThisCard(Modifier.fillMaxWidth()) {
            SectionHeader(AllThisIcons.Budget, "Por categorías")
            Spacer(Modifier.height(10.dp))
            DonutChart(byCat.map { ChartSlice(state.name(it.key), it.cents, state.category(it.key)?.colorKey ?: "") }, "Total", Money.compact(byCat.sumOf { it.cents }))
        }
    }
    val months = FinanceStats.monthly(state.facts, ym, 6)
    if (months.any { it.expenses > 0 || it.income > 0 }) item {
        AllThisCard(Modifier.fillMaxWidth()) {
            SectionHeader(AllThisIcons.Stats, "Evolución", subtitle = "Gastos (verde) e ingresos (melocotón), últimos 6 meses")
            Spacer(Modifier.height(10.dp))
            BarChart(months.map { DateTimeFormatter.ofPattern("MMM", es).format(it.month) to it.expenses }, secondary = months.map { it.income })
        }
    }
    val merchants = FinanceStats.byMerchant(state.facts, ym.atDay(1), today, 6)
    if (merchants.isNotEmpty()) item {
        AllThisCard(Modifier.fillMaxWidth()) {
            SectionHeader(AllThisIcons.Cart, "Dónde más gastas este mes")
            val max = merchants.maxOf { it.cents }
            merchants.forEach { RankBar(it.key.ifBlank { "Sin comercio" }, it.cents, max, "teal", "${Money.format(it.cents)} · ${it.count}") }
        }
    }
    FinanceStats.annualForecast(state.facts, today)?.let { f ->
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                SectionHeader(AllThisIcons.Trend, "Previsión anual", subtitle = "ESTIMACIÓN a partir de tu ritmo de gasto actual; no es un dato real")
                Text("≈ ${Money.format(f, decimals = false)} al año", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleLarge)
            }
        }
    }
    if (state.suggestions.isNotEmpty()) item {
        AllThisCard(Modifier.fillMaxWidth()) {
            SectionHeader(AllThisIcons.Subscriptions, "¿Son pagos recurrentes?", subtitle = "Detectados por repetición. No se añaden hasta que los confirmes.")
            state.suggestions.take(4).forEach { s ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.merchant, style = MaterialTheme.typography.titleSmall)
                        Text("${Money.format(s.typicalCents)} · ${s.periodLabel} · ${s.occurrences} cobros", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    SubtleButton("Sí", { vm.confirmSuggestion(s) })
                    SubtleButton("No", { vm.dismissSuggestion(s.merchantKey) }, color = AllThisColors.InkSoft)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Movimientos

private enum class MoveFilter(val label: String) { ALL("Todos"), REVIEW("Por revisar"), DUPLICATES("Posibles duplicados"), INCOME("Ingresos") }

private fun LazyListScope.moves(state: com.allthis.feature.finance.FinanceState, onEdit: (FinTransaction) -> Unit, onAdd: () -> Unit, vm: FinanceViewModel) {
    item(key = "moves-head") { MovesHeader(state, onAdd) }
    val list = state.transactions.filter {
        when (moveFilter.value) {
            MoveFilter.ALL -> true
            MoveFilter.REVIEW -> it.status == TxStatus.REVIEW
            MoveFilter.DUPLICATES -> it.status == TxStatus.DUPLICATE
            MoveFilter.INCOME -> it.type == TxType.INCOME || it.type == TxType.REFUND
        }
    }
    if (list.isEmpty()) item { EmptyState(AllThisIcons.Wallet, "Nada por aquí", "No hay movimientos en esta vista.", Modifier.fillMaxWidth()) }
    list.groupBy { it.date }.forEach { (day, l) ->
        item(key = "d$day") { Text(day.text().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted) }
        items(l, key = { "t${it.id}" }) { t -> TxRow(t, state, { onEdit(t) }, vm) }
    }
}

private val moveFilter = mutableStateOf(MoveFilter.ALL)

@Composable
private fun MovesHeader(state: com.allthis.feature.finance.FinanceState, onAdd: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MoveFilter.entries.forEach { f ->
                val n = when (f) { MoveFilter.REVIEW -> state.toReview.size; MoveFilter.DUPLICATES -> state.duplicates.size; else -> 0 }
                val sel = moveFilter.value == f
                Pill(if (n > 0) "${f.label} · $n" else f.label, Modifier.pressable { moveFilter.value = f }, if (sel) AllThisColors.SageContainer else AllThisColors.Surface, if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft)
            }
        }
        PrimaryButton("Añadir movimiento", onAdd, icon = AllThisIcons.Add)
    }
}

@Composable
private fun TxRow(t: FinTransaction, state: com.allthis.feature.finance.FinanceState, onClick: () -> Unit, vm: FinanceViewModel) {
    val cat = state.category(t.categoryKey)
    val pal = EventPalettes.byKey(cat?.colorKey)
    AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(if (t.source == com.allthis.core.finance.TxSource.RECEIPT || t.receiptId != null) AllThisIcons.Receipt else if (t.type == TxType.INCOME) AllThisIcons.Trend else AllThisIcons.Card, pal.container, pal.accent, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.merchant.ifBlank { "Sin comercio" }, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Text(listOfNotNull(state.name(t.categoryKey), t.type.label.takeIf { t.type != TxType.EXPENSE }, t.source.label.takeIf { t.source != com.allthis.core.finance.TxSource.MANUAL }, t.cardLast4?.let { "···· $it" }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 1)
            }
            Text(Money.format(t.signedCents, t.currency, signed = t.type != TxType.TRANSFER), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (t.signedCents > 0) AllThisColors.SageDark else AllThisColors.Ink)
        }
        when (t.status) {
            TxStatus.REVIEW -> Text("Por revisar: el aviso no indicaba el comercio. Toca para completarlo.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = AllThisColors.Peach)
            TxStatus.DUPLICATE -> Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Posible duplicado de otro aviso. No cuenta en los totales.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = AllThisColors.Peach)
                SubtleButton("Es distinto", { vm.keepAsDistinct(t.id) })
                SubtleButton("Borrar", { vm.deleteTransaction(t.id) }, color = AllThisColors.InkSoft)
            }
            TxStatus.PENDING -> Text("Pendiente de confirmar por el banco", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            TxStatus.CANCELLED -> Text("Anulado: no cuenta en los totales", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            else -> {}
        }
        if (t.isDemo) Text("Dato de ejemplo", Modifier.padding(top = 4.dp).clip(RoundedCornerShape(6.dp)), style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
    }
}
