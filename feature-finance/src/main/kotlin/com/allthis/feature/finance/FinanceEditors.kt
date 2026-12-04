package com.allthis.feature.finance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.data.model.FinBudget
import com.allthis.core.data.model.FinLoan
import com.allthis.core.data.model.FinLoanEvent
import com.allthis.core.data.model.FinReceipt
import com.allthis.core.data.model.FinSubscription
import com.allthis.core.data.model.FinTransaction
import com.allthis.core.data.model.LoanKind
import com.allthis.core.data.model.RateType
import com.allthis.core.data.model.SubStatus
import com.allthis.core.data.model.localDay
import com.allthis.core.designsystem.capsule.HorizontalCapsule
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SectionHeader
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import com.allthis.core.finance.BillingPeriod
import com.allthis.core.finance.Budgets
import com.allthis.core.finance.ExtraStrategy
import com.allthis.core.finance.LoanEventKind
import com.allthis.core.finance.LoanMath
import com.allthis.core.finance.Money
import com.allthis.core.finance.QtyUnit
import com.allthis.core.finance.RatePpm
import com.allthis.core.finance.ReceiptLine
import com.allthis.core.finance.SubscriptionMath
import com.allthis.core.finance.TxStatus
import com.allthis.core.finance.TxType
import java.time.LocalDate
import java.time.ZoneId

internal fun centsText(c: Long?) = if (c == null || c == 0L) "" else Money.format(c).removeSuffix(" €").replace(".", "")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Sheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = AllThisColors.Background) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

@Composable
private fun CategoryPicker(state: FinanceState, income: Boolean, selected: String, onSelect: (String) -> Unit, vm: FinanceViewModel) {
    var adding by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    val cats = state.categories.filter { !it.archived && (it.income == income || it.key == selected || it.key == "transferencias") }
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        cats.forEach { c ->
            val pal = EventPalettes.byKey(c.colorKey)
            val sel = c.key == selected
            Pill(c.name, Modifier.pressable { onSelect(c.key) }, if (sel) pal.container else AllThisColors.Surface, if (sel) pal.accent else AllThisColors.InkSoft, if (sel) AllThisIcons.Check else null)
        }
        Pill("Nueva", Modifier.pressable { adding = true }, AllThisColors.Surface, AllThisColors.SageDark, AllThisIcons.Add)
    }
    if (adding) Row(verticalAlignment = Alignment.CenterVertically) {
        AllThisTextField(newName, { newName = it }, "Nombre de la categoría", Modifier.weight(1f))
        SubtleButton("Crear", { if (newName.isNotBlank()) vm.addCategory(newName, income) { onSelect(it) }; adding = false; newName = "" })
    }
}

// ------------------------------------------------------------------ movimiento

@Composable
internal fun TransactionEditor(initial: FinTransaction, state: FinanceState, onDismiss: () -> Unit, vm: FinanceViewModel) {
    val zone = ZoneId.systemDefault()
    var amount by remember { mutableStateOf(centsText(initial.amountCents)) }
    var type by remember { mutableStateOf(initial.type) }
    var merchant by remember { mutableStateOf(initial.merchant) }
    var category by remember { mutableStateOf(initial.categoryKey) }
    var note by remember { mutableStateOf(initial.note) }
    var date by remember { mutableStateOf(localDay(initial.occurredAt)) }
    var status by remember { mutableStateOf(initial.status) }
    val parsed = Money.parse(amount)
    Sheet(onDismiss) {
        Text(if (initial.id == 0L) "Nuevo movimiento" else "Editar movimiento", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
        if (initial.id != 0L && initial.source != com.allthis.core.finance.TxSource.MANUAL) Text("Origen: ${initial.source.label}" + (initial.cardLast4?.let { " · tarjeta ···· $it" } ?: ""), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        ChoiceChips(TxType.entries, type, { it.label }, { type = it; if (it == TxType.TRANSFER) category = "transferencias" })
        AllThisTextField(amount, { amount = it }, "Importe (€)", number = true, isError = amount.isNotBlank() && parsed == null, supporting = if (amount.isNotBlank() && parsed == null) "Escribe un importe como 12,50" else null)
        AllThisTextField(merchant, { merchant = it }, if (type == TxType.INCOME) "Origen (empresa, persona…)" else "Comercio", leading = AllThisIcons.Cart)
        DateTimeRow(date, null, { date = it }, null)
        FormSection("Categoría") { CategoryPicker(state, type == TxType.INCOME, category, { category = it }, vm) }
        AllThisTextField(note, { note = it }, "Nota (opcional)", singleLine = false)
        if (initial.id != 0L) ChoiceChips(listOf(TxStatus.CONFIRMED, TxStatus.PENDING, TxStatus.CANCELLED), if (status == TxStatus.REVIEW || status == TxStatus.DUPLICATE) TxStatus.CONFIRMED else status, { it.label }, { status = it })
        PrimaryButton("Guardar", {
            val cents = parsed ?: return@PrimaryButton
            val keepTime = localDay(initial.occurredAt) == date && initial.id != 0L
            val at = if (keepTime) initial.occurredAt else date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            val newStatus = if (initial.status == TxStatus.DUPLICATE) TxStatus.DUPLICATE else if (status == TxStatus.REVIEW && merchant.isNotBlank()) TxStatus.CONFIRMED else status
            vm.saveTransaction(initial.copy(amountCents = cents, type = type, merchant = merchant.trim(), categoryKey = category, note = note.trim(), occurredAt = at, status = newStatus), category != initial.categoryKey)
            onDismiss()
        }, Modifier.fillMaxWidth(), enabled = parsed != null && parsed > 0)
        if (initial.id != 0L && category != initial.categoryKey && merchant.isNotBlank())
            Text("AllThis recordará que «${merchant.trim()}» va en ${state.name(category)} y lo aplicará a los próximos gastos automáticos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        if (initial.id != 0L) SubtleButton("Eliminar movimiento", { vm.deleteTransaction(initial.id); onDismiss() }, color = AllThisColors.Peach, icon = AllThisIcons.Delete)
    }
}

// ------------------------------------------------------------------ presupuesto

@Composable
internal fun BudgetEditor(initial: FinBudget, state: FinanceState, vm: FinanceViewModel, onDismiss: () -> Unit) {
    var category by remember { mutableStateOf(initial.categoryKey) }
    var limit by remember { mutableStateOf(centsText(initial.limitCents)) }
    var thresholds by remember { mutableStateOf(initial.thresholds.joinToString(", ")) }
    val parsed = Money.parse(limit)
    Sheet(onDismiss) {
        Text(if (initial.id == 0L) "Nuevo presupuesto mensual" else "Editar presupuesto", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
        FormSection("¿Para qué?") {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Todo el gasto", Modifier.pressable { category = null }, if (category == null) AllThisColors.SageContainer else AllThisColors.Surface, if (category == null) AllThisColors.SageDeep else AllThisColors.InkSoft)
                state.categories.filter { !it.income && !it.archived && it.key != "transferencias" }.forEach { c ->
                    val sel = c.key == category
                    Pill(c.name, Modifier.pressable { category = c.key }, if (sel) AllThisColors.SageContainer else AllThisColors.Surface, if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft)
                }
            }
        }
        AllThisTextField(limit, { limit = it }, "Límite al mes (€)", number = true)
        AllThisTextField(thresholds, { thresholds = it }, "Avisar al (%)", supporting = "Separados por comas. Por defecto 50, 75, 90, 100.")
        PrimaryButton("Guardar", {
            val l = parsed ?: return@PrimaryButton
            val th = Budgets.parseThresholds(thresholds).ifEmpty { Budgets.DEFAULT_THRESHOLDS }
            vm.saveBudget(initial.copy(categoryKey = category, limitCents = l, thresholds = th))
            onDismiss()
        }, Modifier.fillMaxWidth(), enabled = parsed != null && parsed > 0)
        if (initial.id != 0L) SubtleButton("Eliminar presupuesto", { vm.deleteBudget(initial.id); onDismiss() }, color = AllThisColors.Peach, icon = AllThisIcons.Delete)
    }
}

// ------------------------------------------------------------------ suscripción

@Composable
internal fun SubscriptionSheet(initial: FinSubscription?, state: FinanceState, vm: FinanceViewModel, onDismiss: () -> Unit) {
    val s0 = initial ?: FinSubscription(name = "", amountCents = 0, nextCharge = LocalDate.now().plusDays(1))
    var name by remember { mutableStateOf(s0.name) }
    var amount by remember { mutableStateOf(centsText(s0.amountCents)) }
    var period by remember { mutableStateOf(s0.period) }
    var next by remember { mutableStateOf(s0.nextCharge ?: LocalDate.now()) }
    var status by remember { mutableStateOf(s0.status) }
    var trialEnds by remember { mutableStateOf(s0.trialEnds ?: LocalDate.now().plusDays(7)) }
    var remind by remember { mutableStateOf(s0.remindDaysBefore != null) }
    var category by remember { mutableStateOf(s0.categoryKey) }
    val parsed = Money.parse(amount)
    Sheet(onDismiss) {
        Text(if (s0.id == 0L) "Nueva suscripción" else s0.name, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
        if (s0.id != 0L) {
            val prices = state.subscriptionPrices[s0.id].orEmpty()
            val acc = s0.startedOn?.let { SubscriptionMath.accumulated(it, s0.period, prices, LocalDate.now(), s0.trialEnds) }
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("${Money.format(SubscriptionMath.monthlyEquivalent(s0.amountCents, s0.period))} al mes · ${Money.format(SubscriptionMath.yearlyEquivalent(s0.amountCents, s0.period))} al año", style = MaterialTheme.typography.titleSmall)
                acc?.let { Text("Pagado desde ${s0.startedOn!!.text()} ≈ ${Money.format(it)} (estimación según el periodo)", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
                if (prices.size > 1) Text("Historial de precio: " + prices.joinToString(" → ") { "${Money.format(it.second)} (${it.first.text()})" }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                if (s0.status == SubStatus.ACTIVE) SubtleButton("Registrar el cobro de hoy como gasto", { vm.recordCharge(s0.id); onDismiss() }, icon = AllThisIcons.Check)
            }
        }
        AllThisTextField(name, { name = it }, "Servicio")
        AllThisTextField(amount, { amount = it }, "Importe (€)", number = true)
        ChoiceChips(BillingPeriod.entries, period, { it.label }, { period = it })
        ChoiceChips(SubStatus.entries, status, { it.label }, { status = it })
        FormSection(if (status == SubStatus.TRIAL) "Fin de la prueba" else "Próximo cobro") {
            if (status == SubStatus.TRIAL) DateTimeRow(trialEnds, null, { trialEnds = it }, null) else DateTimeRow(next, null, { next = it }, null)
        }
        SwitchRow("Avisarme 2 días antes", remind, { remind = it }, subtitle = "Crea un recordatorio. Si Finanzas está protegido, el aviso no muestra el servicio ni el importe.")
        FormSection("Categoría") { CategoryPicker(state, false, category, { category = it }, vm) }
        PrimaryButton("Guardar", {
            val c = parsed ?: return@PrimaryButton
            vm.saveSubscription(s0.copy(name = name.trim(), amountCents = c, period = period, nextCharge = next, status = status, trialEnds = if (status == SubStatus.TRIAL) trialEnds else null,
                remindDaysBefore = if (remind) 2 else null, categoryKey = category))
            onDismiss()
        }, Modifier.fillMaxWidth(), enabled = parsed != null && parsed > 0 && name.isNotBlank())
        if (s0.id != 0L) SubtleButton("Eliminar suscripción", { vm.deleteSubscription(s0.id); onDismiss() }, color = AllThisColors.Peach, icon = AllThisIcons.Delete)
    }
}

// ------------------------------------------------------------------ ticket guardado

@Composable
internal fun ReceiptSheet(r: FinReceipt, vm: FinanceViewModel, openDocument: (Long) -> Unit, onDismiss: () -> Unit) {
    var lines by remember { mutableStateOf<List<ReceiptLine>?>(null) }
    LaunchedEffect(r.id) { lines = vm.receiptLines(r.id) }
    Sheet(onDismiss) {
        Text(r.merchant, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
        Text("${localDay(r.occurredAt).text()} · ${Money.format(r.totalCents)}", color = AllThisColors.InkSoft)
        lines?.forEach { l ->
            Row {
                Text(l.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(qtyText(l) + "  " + Money.format(l.totalCents), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
            }
        }
        r.documentId?.let { d -> SubtleButton("Ver foto o PDF del ticket", { onDismiss(); openDocument(d) }, icon = AllThisIcons.Image) }
        SubtleButton("Eliminar ticket", { vm.deleteReceipt(r.id); onDismiss() }, color = AllThisColors.Peach, icon = AllThisIcons.Delete)
        Text("Al eliminar el ticket se borra su historial de precios. El gasto vinculado se conserva.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
    }
}

internal fun qtyText(l: ReceiptLine): String = when (l.unit) {
    QtyUnit.UNIT -> if (l.quantityMilli == 1000L) "" else "${l.quantityMilli / 1000} ud"
    else -> "%s %s".format(java.math.BigDecimal(l.quantityMilli).movePointLeft(3).stripTrailingZeros().toPlainString().replace('.', ','), l.unit.label)
}

// ------------------------------------------------------------------ revisión de ticket (OCR)

private class LineDraft(name: String, qty: String, total: String, val unit: QtyUnit, val unitPrice: Long?, val discount: Long) {
    var name by mutableStateOf(name); var qty by mutableStateOf(qty); var total by mutableStateOf(total)
}

@Composable
internal fun ReceiptReviewScreen(r: ReceiptReview, state: FinanceState, onCancel: () -> Unit, onConfirm: (String, LocalDate, Long, List<ReceiptLine>, String, Long?) -> Unit) {
    var merchant by remember { mutableStateOf(r.parsed.merchant.orEmpty()) }
    var date by remember { mutableStateOf(r.parsed.dateTime?.toLocalDate() ?: LocalDate.now()) }
    var total by remember { mutableStateOf(centsText(r.parsed.totalCents)) }
    var category by remember { mutableStateOf("supermercados") }
    val lines = remember {
        mutableStateListOf<LineDraft>().apply {
            r.parsed.lines.forEach { add(LineDraft(it.name, java.math.BigDecimal(it.quantityMilli).movePointLeft(3).stripTrailingZeros().toPlainString().replace('.', ','), centsText(it.totalCents), it.unit, it.unitPriceCents, it.discountCents)) }
        }
    }
    val totalCents = Money.parse(total)
    val linesSum = lines.sumOf { (Money.parse(it.total) ?: 0L) - it.discount }
    Column(Modifier.fillMaxSize().background(AllThisColors.Background).statusBarsPadding().imePadding()) {
        ScreenTopBar("Revisar ticket", onCancel, icon = AllThisIcons.Receipt)
        LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 120.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text(
                    if (r.ocrEmpty) "No se ha podido leer texto. Escribe los datos a mano: nada se rellena por suposición."
                    else "Comprueba lo leído y corrige lo que haga falta. Lo que no se ha leído queda vacío.",
                    style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft,
                )
            }
            item { AllThisTextField(merchant, { merchant = it }, "Comercio", leading = AllThisIcons.Cart) }
            item { DateTimeRow(date, null, { date = it }, null) }
            item { AllThisTextField(total, { total = it }, "Total pagado (€)", number = true) }
            item { FormSection("Categoría") { Row { ChoiceChips(state.categories.filter { !it.income && it.key in setOf("supermercados", "alimentacion", "hogar", "farmacias", "ropa", "otros") }.map { it.key }.ifEmpty { listOf("supermercados") }, category, { state.name(it) }, { category = it }) } } }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Productos (${lines.size})", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    SubtleButton("Añadir", { lines.add(LineDraft("", "1", "", QtyUnit.UNIT, null, 0)) }, icon = AllThisIcons.Add)
                }
                if (totalCents != null && lines.isNotEmpty() && linesSum != totalCents)
                    Text("La suma de productos (${Money.format(linesSum)}) no coincide con el total. Revisa las líneas.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Peach)
            }
            itemsIndexed(lines) { i, l ->
                AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AllThisTextField(l.name, { l.name = it }, "Producto", Modifier.weight(1f))
                        IconButton({ lines.removeAt(i) }) { Icon(AllThisIcons.Delete, "Quitar", tint = AllThisColors.InkMuted) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AllThisTextField(l.qty, { l.qty = it }, "Cantidad (${l.unit.label})", Modifier.weight(1f), number = true)
                        AllThisTextField(l.total, { l.total = it }, "Importe €", Modifier.weight(1f), number = true)
                    }
                    if (l.discount > 0) Text("Descuento −${Money.format(l.discount)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDark)
                }
            }
            item {
                PrimaryButton("Guardar ticket", {
                    val t = totalCents ?: return@PrimaryButton
                    val out = lines.mapNotNull { d ->
                        val c = Money.parse(d.total) ?: return@mapNotNull null
                        val q = d.qty.replace(',', '.').toBigDecimalOrNull()?.movePointRight(3)?.toLong()?.takeIf { it > 0 } ?: 1000L
                        if (d.name.isBlank()) null else ReceiptLine(d.name.trim(), q, d.unit, d.unitPrice, c, d.discount)
                    }
                    onConfirm(merchant.trim(), date, t, out, category, r.documentId)
                }, Modifier.fillMaxWidth(), enabled = totalCents != null && totalCents > 0)
                Text("Si ya tenías este gasto (p. ej. detectado por el aviso del banco), el ticket se vincula a él sin duplicarlo.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
        }
    }
}

// ------------------------------------------------------------------ préstamos

@Composable
internal fun LoanEditor(initial: FinLoan, vm: FinanceViewModel, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var kind by remember { mutableStateOf(initial.kind) }
    var lender by remember { mutableStateOf(initial.lender) }
    var principal by remember { mutableStateOf(centsText(initial.principalCents)) }
    var rate by remember { mutableStateOf(if (initial.rate.ppm == 0L) "" else initial.rate.percentText.removeSuffix(" %")) }
    var rateType by remember { mutableStateOf(initial.rateType) }
    var years by remember { mutableStateOf(if (initial.termMonths == 0) "" else (initial.termMonths / 12.0).toString().removeSuffix(".0").replace('.', ',')) }
    var first by remember { mutableStateOf(initial.firstPayment) }
    val p = Money.parse(principal)
    val r = RatePpm.parsePercent(rate)
    val months = years.replace(',', '.').toBigDecimalOrNull()?.multiply(java.math.BigDecimal(12))?.toInt()
    Sheet(onDismiss) {
        Text(if (initial.id == 0L) "Nuevo préstamo" else "Editar préstamo", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
        ChoiceChips(LoanKind.entries, kind, { it.label }, { kind = it })
        AllThisTextField(name, { name = it }, "Nombre", placeholder = "Ej.: Hipoteca piso, Préstamo coche")
        AllThisTextField(lender, { lender = it }, "Entidad (opcional)")
        AllThisTextField(principal, { principal = it }, "Capital inicial (€)", number = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AllThisTextField(rate, { rate = it }, "Tipo anual (%)", Modifier.weight(1f), number = true)
            AllThisTextField(years, { years = it }, "Plazo (años)", Modifier.weight(1f), number = true)
        }
        ChoiceChips(RateType.entries, rateType, { it.label }, { rateType = it })
        if (rateType != RateType.FIXED) Text("Para tipos variables, registra cada revisión como «Cambio de tipo» en el detalle del préstamo.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        FormSection("Primera cuota") { DateTimeRow(first, null, { first = it }, null) }
        if (p != null && r != null && months != null && months > 0) Text("Cuota estimada: ${Money.format(LoanMath.payment(p, r, months))} al mes", style = MaterialTheme.typography.titleSmall, color = AllThisColors.SageDark)
        PrimaryButton("Guardar", {
            if (p == null || r == null || months == null) return@PrimaryButton
            vm.saveLoan(initial.copy(name = name.trim().ifEmpty { kind.label }, kind = kind, lender = lender.trim(), principalCents = p, rate = r, rateType = rateType, termMonths = months, firstPayment = first))
            onDismiss()
        }, Modifier.fillMaxWidth(), enabled = p != null && p > 0 && r != null && months != null && months in 1..600)
    }
}

@Composable
internal fun LoanDetailScreen(loan: FinLoan, events: List<FinLoanEvent>, vm: FinanceViewModel, onBack: () -> Unit) {
    val today = LocalDate.now()
    val schedule = remember(loan, events) { LoanMath.schedule(loan.terms(), events.map { it.def() }) }
    val outstanding = schedule.outstanding(today, loan.principalCents)
    var editing by remember { mutableStateOf(false) }
    var addEvent by remember { mutableStateOf(false) }
    var simAmount by remember { mutableStateOf("") }
    var strategy by remember { mutableStateOf(ExtraStrategy.REDUCE_TERM) }
    var showAll by remember { mutableStateOf(false) }
    val simCents = Money.parse(simAmount)
    val sim = remember(simCents, strategy, schedule) {
        simCents?.takeIf { it in 1..outstanding }?.let { LoanMath.simulateExtra(loan.terms(), events.map { it.def() }, schedule.next(today)?.date ?: today, it, strategy, today) }
    }
    Column(Modifier.fillMaxSize().background(AllThisColors.Background).statusBarsPadding().imePadding()) {
        ScreenTopBar(loan.name, onBack, icon = AllThisIcons.Loan) { IconButton({ editing = true }) { Icon(AllThisIcons.Edit, "Editar", tint = AllThisColors.SageDark) } }
        LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Capital pendiente (estimación)", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                    Text(Money.format(outstanding), style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
                    Spacer(Modifier.height(8.dp))
                    HorizontalCapsule(LoanMath.progress(loan.principalCents, outstanding), EventPalettes.Blue, Modifier.fillMaxWidth().height(40.dp))
                    Spacer(Modifier.height(8.dp))
                    schedule.next(today)?.let { Text("Próxima cuota ≈ ${Money.format(it.paymentCents)} el ${it.date.text()} (intereses ${Money.format(it.interestCents)})", style = MaterialTheme.typography.bodyMedium) }
                    Text("Cuotas pagadas ${schedule.paidRows(today)} de ${schedule.rows.size} · fin ${schedule.endDate?.text() ?: "—"}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    Text("Intereses totales ≈ ${Money.format(schedule.totalInterest)} · total a pagar ≈ ${Money.format(schedule.totalPaid)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    Text("Cálculo con el sistema francés a partir de tus datos. Tu banco puede redondear distinto: registra el capital que te indique para corregir.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    SectionHeader(AllThisIcons.Trend, "Simular amortización anticipada", subtitle = "SIMULACIÓN: no cambia tus datos")
                    Spacer(Modifier.height(8.dp))
                    AllThisTextField(simAmount, { simAmount = it }, "Importe a amortizar (€)", number = true)
                    ChoiceChips(ExtraStrategy.entries, strategy, { it.label }, { strategy = it })
                    sim?.let { s ->
                        Text("Ahorro en intereses ≈ ${Money.format(s.interestSavedCents)}", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium, color = AllThisColors.SageDark)
                        if (s.monthsSaved > 0) Text("Terminarías ${s.monthsSaved} meses antes (${s.simulated.endDate?.text() ?: "—"})", style = MaterialTheme.typography.bodyMedium)
                        s.newPaymentCents?.let { Text("Nueva cuota ≈ ${Money.format(it)}", style = MaterialTheme.typography.bodyMedium) }
                        SubtleButton("Registrar esta amortización como real", {
                            vm.addLoanEvent(FinLoanEvent(0, loan.id, schedule.next(today)?.date ?: today, LoanEventKind.EXTRA_PAYMENT, simCents ?: 0, null, strategy, ""))
                            simAmount = ""
                        }, icon = AllThisIcons.Check)
                    }
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    SectionHeader(AllThisIcons.History, "Movimientos del préstamo", trailing = { SubtleButton("Añadir", { addEvent = true }, icon = AllThisIcons.Add) })
                    if (events.isEmpty()) Text("Amortizaciones, cambios de tipo, comisiones o el capital pendiente que te indique el banco.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    events.forEach { e ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(e.kind.label, style = MaterialTheme.typography.titleSmall)
                                Text(e.date.text() + " · " + when (e.kind) { LoanEventKind.RATE_CHANGE -> e.newRate?.percentText ?: ""; else -> Money.format(e.amountCents) } +
                                    if (e.kind == LoanEventKind.EXTRA_PAYMENT) " · ${e.strategy.label.lowercase()}" else "", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            }
                            IconButton({ vm.deleteLoanEvent(e.id) }) { Icon(AllThisIcons.Delete, "Eliminar", tint = AllThisColors.InkMuted) }
                        }
                    }
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    SectionHeader(AllThisIcons.Agenda, "Cuadro de amortización", subtitle = "Estimación")
                    val rows = if (showAll) schedule.rows else schedule.rows.filter { !it.date.isBefore(today.minusMonths(1)) }.take(12)
                    rows.forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Text("${row.number}", Modifier.width(36.dp), style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
                            Text(row.date.text(), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            Text(Money.format(row.paymentCents), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            Text(Money.format(row.balanceAfterCents), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                    }
                    if (!showAll && schedule.rows.size > rows.size) SubtleButton("Ver las ${schedule.rows.size} cuotas", { showAll = true })
                }
            }
            item { SubtleButton("Eliminar préstamo", { vm.deleteLoan(loan.id); onBack() }, color = AllThisColors.Peach, icon = AllThisIcons.Delete) }
        }
    }
    if (editing) LoanEditor(loan, vm) { editing = false }
    if (addEvent) LoanEventEditor(loan.id, vm) { addEvent = false }
}

@Composable
private fun LoanEventEditor(loanId: Long, vm: FinanceViewModel, onDismiss: () -> Unit) {
    var kind by remember { mutableStateOf(LoanEventKind.EXTRA_PAYMENT) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var amount by remember { mutableStateOf("") }
    var rate by remember { mutableStateOf("") }
    var strategy by remember { mutableStateOf(ExtraStrategy.REDUCE_TERM) }
    val cents = Money.parse(amount)
    val newRate = RatePpm.parsePercent(rate)
    Sheet(onDismiss) {
        Text("Añadir al préstamo", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
        ChoiceChips(LoanEventKind.entries, kind, { it.label }, { kind = it })
        DateTimeRow(date, null, { date = it }, null)
        if (kind == LoanEventKind.RATE_CHANGE) AllThisTextField(rate, { rate = it }, "Nuevo tipo anual (%)", number = true)
        else AllThisTextField(amount, { amount = it }, if (kind == LoanEventKind.BALANCE_CHECK) "Capital pendiente según el banco (€)" else "Importe (€)", number = true)
        if (kind == LoanEventKind.EXTRA_PAYMENT) ChoiceChips(ExtraStrategy.entries, strategy, { it.label }, { strategy = it })
        val ok = if (kind == LoanEventKind.RATE_CHANGE) newRate != null else cents != null && cents > 0
        PrimaryButton("Guardar", {
            vm.addLoanEvent(FinLoanEvent(0, loanId, date, kind, if (kind == LoanEventKind.RATE_CHANGE) 0 else cents ?: 0, if (kind == LoanEventKind.RATE_CHANGE) newRate else null, strategy, ""))
            onDismiss()
        }, Modifier.fillMaxWidth(), enabled = ok)
    }
}
