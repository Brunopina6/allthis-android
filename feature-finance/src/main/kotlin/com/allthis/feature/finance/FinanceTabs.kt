package com.allthis.feature.finance

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.data.model.FinBudget
import com.allthis.core.data.model.FinLoan
import com.allthis.core.data.model.FinSubscription
import com.allthis.core.data.model.LoanKind
import com.allthis.core.data.model.SubStatus
import com.allthis.core.designsystem.capsule.HorizontalCapsule
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SectionHeader
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import com.allthis.core.finance.LoanMath
import com.allthis.core.finance.Money
import com.allthis.core.finance.PriceComparator
import com.allthis.core.finance.SubscriptionMath
import com.allthis.core.scan.OcrEngine
import com.allthis.core.scan.rememberDocumentScanner
import java.time.LocalDate
import java.time.YearMonth

/** Verde hasta el 75 %, amarillo hasta el 100 % y melocotón al superarlo (pasteles, sin rojos agresivos). */
internal fun budgetPalette(f: Float) = when {
    f < 0.75f -> EventPalettes.Sage
    f <= 1f -> EventPalettes.Yellow
    else -> EventPalettes.Peach
}

// ------------------------------------------------------------------ Presupuestos

internal fun LazyListScope.budgetsTab(state: FinanceState, vm: FinanceViewModel) {
    val ym = YearMonth.now()
    item(key = "budget-head") { BudgetsHeader(state, vm) }
    val statuses = state.budgetStatuses(ym)
    if (statuses.isEmpty()) item {
        EmptyState(AllThisIcons.Budget, "Sin presupuestos", "Crea un límite mensual para una categoría o para todo tu gasto. Te avisaremos al 50, 75, 90 y 100 %.", Modifier.fillMaxWidth())
    }
    items(statuses, key = { "b${it.budget.id}" }) { st ->
        val b = state.budgets.first { it.id == st.budget.id }
        BudgetCard(b, st, state, vm)
    }
}

@Composable
private fun BudgetsHeader(state: FinanceState, vm: FinanceViewModel) {
    var editing by remember { mutableStateOf<FinBudget?>(null) }
    PrimaryButton("Nuevo presupuesto", { editing = FinBudget(categoryKey = null, limitCents = 0) }, icon = AllThisIcons.Add)
    editing?.let { BudgetEditor(it, state, vm) { editing = null } }
}

@Composable
private fun BudgetCard(b: FinBudget, st: com.allthis.core.finance.BudgetStatus, state: FinanceState, vm: FinanceViewModel) {
    var editing by remember { mutableStateOf(false) }
    val pal = budgetPalette(st.fraction)
    AllThisCard(Modifier.fillMaxWidth(), onClick = { editing = true }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(state.name(b.categoryKey), style = MaterialTheme.typography.titleMedium)
                Text("${Money.format(st.spentCents)} de ${Money.format(b.limitCents)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            Text("${st.percent} %", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = pal.accent)
        }
        Spacer(Modifier.height(10.dp))
        // Cápsula 3D animada: se llena con el gasto del mes.
        HorizontalCapsule(st.fraction.coerceAtMost(1f), pal, Modifier.fillMaxWidth().height(40.dp))
        Text(
            if (st.exceeded) "Superado en ${Money.format(-st.remainingCents)}" else "Quedan ${Money.format(st.remainingCents)} · avisos al ${b.thresholds.joinToString(", ")} %",
            Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = if (st.exceeded) AllThisColors.Peach else AllThisColors.InkSoft,
        )
        if (b.isDemo) Text("Dato de ejemplo", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
    }
    if (editing) BudgetEditor(b, state, vm) { editing = false }
}

// ------------------------------------------------------------------ Tickets y precios

internal fun LazyListScope.receiptsTab(state: FinanceState, vm: FinanceViewModel, busy: Boolean, onOpenReceipt: (Long) -> Unit) {
    item(key = "rc-actions") { ReceiptActions(vm, busy) }
    if (state.receipts.isEmpty()) item {
        EmptyState(AllThisIcons.Receipt, "Sin tickets", "Escanea un ticket: se lee en el teléfono, revisas las líneas y se guarda el historial de precios por supermercado.", Modifier.fillMaxWidth())
    } else item(key = "rc-list") {
        AllThisCard(Modifier.fillMaxWidth()) {
            SectionHeader(AllThisIcons.Receipt, "Tickets", subtitle = "${state.receipts.size} guardados")
            state.receipts.take(30).forEach { r ->
                Row(Modifier.fillMaxWidth().pressable { onOpenReceipt(r.id) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.merchant, style = MaterialTheme.typography.titleSmall)
                        Text(com.allthis.core.data.model.localDay(r.occurredAt).text() + if (r.isDemo) " · ejemplo" else "", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    Text(Money.format(r.totalCents), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
    if (state.prices.isNotEmpty()) item(key = "prices") { PricesCard(state) }
}

@Composable
private fun ReceiptActions(vm: FinanceViewModel, busy: Boolean) {
    val context = LocalContext.current
    val ocr = remember { OcrEngine(context.applicationContext) }
    val scanner = rememberDocumentScanner(
        onResult = { r -> (r.pages.firstOrNull() ?: r.pdf)?.let { vm.importReceipt(ocr, it) } },
        onError = { vm.message.value = it },
    )
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? -> uri?.let { vm.importReceipt(ocr, it) } }
    AllThisCard(Modifier.fillMaxWidth()) {
        SectionHeader(AllThisIcons.Scan, "Añadir un ticket", subtitle = "El texto se lee en el teléfono (sin Internet). Siempre revisas antes de guardar.")
        Spacer(Modifier.height(8.dp))
        if (busy) Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.height(22.dp).width(22.dp), color = AllThisColors.Sage, strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp)); Text("Leyendo el ticket…", color = AllThisColors.InkSoft)
        } else Column {
            PrimaryButton("Escanear ticket", { scanner.launch() }, icon = AllThisIcons.Scan)
            Row {
                SubtleButton("Desde una foto", { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, icon = AllThisIcons.Image)
                SubtleButton("A mano", vm::startManualReceipt, icon = AllThisIcons.Edit)
            }
        }
    }
}

@Composable
private fun PricesCard(state: FinanceState) {
    var query by remember { mutableStateOf("") }
    val byProduct = remember(state.prices) { state.prices.groupBy { it.productKey } }
    AllThisCard(Modifier.fillMaxWidth()) {
        SectionHeader(AllThisIcons.Compare, "Historial y comparación de precios", subtitle = "Precios reales de tus tickets, con la fecha en que los viste")
        Spacer(Modifier.height(8.dp))
        AllThisTextField(query, { query = it }, "Buscar producto", leading = AllThisIcons.Search)
        val q = com.allthis.core.common.text.TextNormalizer.normalize(query)
        val shown = byProduct.entries.filter { q.isBlank() || it.key.contains(q) }.sortedByDescending { e -> e.value.maxOf { it.date } }.take(if (q.isBlank()) 8 else 30)
        shown.forEach { (_, obs) ->
            val quotes = PriceComparator.latestByStore(obs)
            val best = quotes.minByOrNull { it.priceCents }
            Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text(obs.first().productName, style = MaterialTheme.typography.titleSmall)
                quotes.forEach { qt ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(qt.store, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        Text("${Money.format(qt.priceCents)}${if (qt.comparableByUnit) " /kg·l" else ""} · ${qt.date.text()}", style = MaterialTheme.typography.bodySmall,
                            color = if (qt == best && quotes.size > 1) AllThisColors.SageDark else AllThisColors.InkSoft)
                    }
                }
                if (obs.size > quotes.size) Text("${obs.size} precios registrados", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
            }
        }
        val basket = remember(byProduct) { PriceComparator.cheapestBasket(byProduct) }
        if (basket.size > 1) {
            Spacer(Modifier.height(12.dp))
            Text("Cesta de productos comunes (estimación con el último precio visto en cada tienda)", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
            basket.forEach { b ->
                RankBar(b.store, b.totalCents, basket.maxOf { it.totalCents }, if (b == basket.first()) "sage" else "teal", "${Money.format(b.totalCents)} · ${b.covered} productos · desde ${b.oldestDate.text()}")
            }
        }
    }
}

// ------------------------------------------------------------------ Suscripciones

internal fun LazyListScope.subscriptionsTab(state: FinanceState, vm: FinanceViewModel, onOpen: (Long) -> Unit) {
    val active = state.subscriptions.filter { it.status == SubStatus.ACTIVE || it.status == SubStatus.TRIAL }
    item(key = "sub-head") {
        AllThisCard(Modifier.fillMaxWidth()) {
            Text("Gasto fijo en suscripciones", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
            Text("${Money.format(active.sumOf { SubscriptionMath.monthlyEquivalent(it.amountCents, it.period) })} al mes", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
            Text("${Money.format(active.sumOf { SubscriptionMath.yearlyEquivalent(it.amountCents, it.period) })} al año · ${active.size} activas", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            Text("AllThis nunca cancela servicios: solo te recuerda las renovaciones.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            Row(Modifier.padding(top = 8.dp)) { PrimaryButton("Añadir suscripción", { onOpen(0L) }, icon = AllThisIcons.Add) }
        }
    }
    if (state.subscriptions.isEmpty()) item { EmptyState(AllThisIcons.Subscriptions, "Sin suscripciones", "Añade tus pagos recurrentes para ver cuánto suman y recibir avisos antes de cada renovación.", Modifier.fillMaxWidth()) }
    items(state.subscriptions, key = { "s${it.id}" }) { s -> SubscriptionRow(s) { onOpen(s.id) } }
}

@Composable
private fun SubscriptionRow(s: FinSubscription, onClick: () -> Unit) {
    val today = LocalDate.now()
    AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(AllThisIcons.Subscriptions, if (s.status == SubStatus.CANCELLED) AllThisColors.SurfaceSubtle else AllThisColors.LavenderContainer, AllThisColors.Lavender, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(s.name, style = MaterialTheme.typography.titleSmall)
                val next = s.nextCharge?.let { n -> val d = java.time.temporal.ChronoUnit.DAYS.between(today, n); if (d == 0L) "se cobra hoy" else if (d == 1L) "mañana" else "el ${n.text()}" }
                Text(listOfNotNull(s.period.label, s.status.label.takeIf { s.status != SubStatus.ACTIVE }, next).joinToString(" · ") + if (s.isDemo) " · ejemplo" else "",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            Text(Money.format(s.amountCents, s.currency), style = MaterialTheme.typography.titleSmall)
        }
    }
}

// ------------------------------------------------------------------ Préstamos

internal fun LazyListScope.loansTab(state: FinanceState, vm: FinanceViewModel, onOpen: (Long) -> Unit) {
    item(key = "loan-head") { LoansHeader(vm) }
    if (state.loans.isEmpty()) item {
        EmptyState(AllThisIcons.Loan, "Sin préstamos", "Registra un préstamo o tu hipoteca para ver el cuadro de amortización, el capital pendiente y simular amortizaciones anticipadas.", Modifier.fillMaxWidth())
    }
    items(state.loans, key = { "l${it.id}" }) { l -> LoanRow(l, state) { onOpen(l.id) } }
}

@Composable
private fun LoansHeader(vm: FinanceViewModel) {
    var editing by remember { mutableStateOf<FinLoan?>(null) }
    PrimaryButton("Añadir préstamo o hipoteca", { editing = FinLoan(name = "", principalCents = 0, rate = com.allthis.core.finance.RatePpm(0), termMonths = 0, firstPayment = LocalDate.now().plusMonths(1).withDayOfMonth(1)) }, icon = AllThisIcons.Add)
    editing?.let { LoanEditor(it, vm) { editing = null } }
}

@Composable
private fun LoanRow(l: FinLoan, state: FinanceState, onClick: () -> Unit) {
    val today = LocalDate.now()
    val schedule = remember(l, state.loanEvents) { LoanMath.schedule(l.terms(), state.loanEvents.filter { it.loanId == l.id }.map { it.def() }) }
    val outstanding = schedule.outstanding(today, l.principalCents)
    val progress = LoanMath.progress(l.principalCents, outstanding)
    AllThisCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(if (l.kind == LoanKind.MORTGAGE) AllThisIcons.Home else AllThisIcons.Loan, AllThisColors.BlueContainer, AllThisColors.Blue, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(l.name, style = MaterialTheme.typography.titleMedium)
                Text("${l.kind.label} · ${l.rate.percentText} ${l.rateType.label.lowercase()}" + if (l.isDemo) " · ejemplo" else "", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            Icon(AllThisIcons.Arrow, null, tint = AllThisColors.InkMuted)
        }
        Spacer(Modifier.height(10.dp))
        HorizontalCapsule(progress, EventPalettes.Blue, Modifier.fillMaxWidth().height(36.dp))
        Text("Pendiente ≈ ${Money.format(outstanding)} · ${(progress * 100).toInt()} % amortizado (estimación)", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        schedule.next(today)?.let { Text("Próxima cuota ≈ ${Money.format(it.paymentCents)} el ${it.date.text()}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
    }
}
