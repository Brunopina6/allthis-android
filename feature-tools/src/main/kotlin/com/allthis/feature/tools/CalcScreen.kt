package com.allthis.feature.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.organize.Calc
import com.allthis.core.organize.MeasureUnit
import com.allthis.core.organize.Percent
import com.allthis.core.organize.SplitBill
import com.allthis.core.organize.UnitGroup
import com.allthis.core.organize.Units
import com.allthis.core.organize.Vat
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

private enum class CalcTab(val label: String) { CALC("Calculadora"), PERCENT("Porcentajes"), VAT("IVA"), SPLIT("Repartir"), UNITS("Unidades"), MONEY("Monedas") }

private val es = Locale.forLanguageTag("es-ES")
internal fun money(cents: Long): String = NumberFormat.getCurrencyInstance(es).format(BigDecimal(cents).movePointLeft(2))

/** «12,5» o «12.50» → 1250 céntimos. null si no es un importe válido. */
internal fun parseCents(s: String): Long? = s.trim().replace(" ", "").replace("€", "").replace(',', '.')
    .takeIf { it.isNotEmpty() }?.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 && it < BigDecimal(1_000_000_000) }
    ?.movePointRight(2)?.setScale(0, RoundingMode.HALF_UP)?.toLong()

internal fun parseNumber(s: String): Double? = s.trim().replace(" ", "").replace(',', '.').takeIf { it.isNotEmpty() }?.toDoubleOrNull()

/** NODE-CNV · Calculadoras y conversores. Todo se calcula en el móvil, sin conexión. */
@Composable
fun CalcScreen(onBack: () -> Unit, vm: ToolsViewModel = viewModel { ToolsViewModel() }) {
    var tab by rememberSaveable { mutableStateOf(CalcTab.CALC) }
    val message by vm.message.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        ScreenTopBar("Calculadoras y conversores", onBack, icon = AllThisIcons.Calculator)
        MessagePill(vm.message, message)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ChoiceChips(CalcTab.entries.toList(), tab, { it.label }, { tab = it })
            when (tab) {
                CalcTab.CALC -> Calculator(vm)
                CalcTab.PERCENT -> Percentages()
                CalcTab.VAT -> VatTab()
                CalcTab.SPLIT -> SplitTab()
                CalcTab.UNITS -> UnitsTab()
                CalcTab.MONEY -> CurrencyTab(vm)
            }
        }
    }
}

// ---------------------------------------------------------------- calculadora

@Composable
private fun Calculator(vm: ToolsViewModel) {
    val context = LocalContext.current
    var expr by rememberSaveable { mutableStateOf("") }
    var scientific by rememberSaveable { mutableStateOf(false) }
    var degrees by rememberSaveable { mutableStateOf(true) }
    var last by rememberSaveable { mutableStateOf<String?>(null) }
    val live = runCatching { if (expr.isBlank()) null else Calc.format(Calc.eval(expr, degrees)) }
    val preview = live.getOrNull()

    fun press(k: String) {
        expr = when (k) {
            "C" -> { last = null; "" }
            "⌫" -> expr.dropLast(1)
            "=" -> runCatching { val r = Calc.format(Calc.eval(expr, degrees)); last = "$expr ="; r }
                .getOrElse { vm.message.value = it.message ?: "Operación no válida"; expr }
            "sin", "cos", "tan", "ln", "log", "√" -> expr + k + "("
            // Tras «=», un número empieza una operación nueva; un operador sigue con el resultado.
            else -> (if (last != null && (k.first().isDigit() || k == ",")) "" else expr) + k
        }
        if (k != "=" && k != "C") last = null
    }

    AllThisCard(Modifier.fillMaxWidth()) {
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.fillMaxWidth()) {
            Text(last ?: " ", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkMuted, maxLines = 1)
            Text(expr.ifEmpty { "0" }, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink,
                maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.semantics { contentDescription = "Operación: ${expr.ifEmpty { "0" }}" })
            Text(if (preview != null && preview != expr && last == null) "= $preview" else " ", style = MaterialTheme.typography.titleMedium, color = AllThisColors.SageDeep, maxLines = 1)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        ChoiceChips(listOf(false, true), scientific, { if (it) "Científica" else "Básica" }, { scientific = it }, Modifier.weight(1f))
        if (scientific) SubtleButton(if (degrees) "Grados" else "Radianes", { degrees = !degrees }, icon = AllThisIcons.Swap)
    }
    val rows = buildList {
        if (scientific) { add(listOf("sin", "cos", "tan", "√")); add(listOf("ln", "log", "^", "π")) }
        add(listOf("C", "(", ")", "÷")); add(listOf("7", "8", "9", "×")); add(listOf("4", "5", "6", "−"))
        add(listOf("1", "2", "3", "+")); add(listOf("%", "0", ",", "⌫"))
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { r ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                r.forEach { k -> Key(k, Modifier.weight(1f)) { press(k) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Key("Copiar", Modifier.weight(1f), small = true) { (preview ?: expr).takeIf { it.isNotBlank() }?.let { ToolActions.copy(context, "Resultado", it); vm.message.value = "Copiado: $it" } }
            Key("=", Modifier.weight(3f)) { press("=") }
        }
    }
}

@Composable
private fun Key(k: String, modifier: Modifier, small: Boolean = false, onClick: () -> Unit) {
    val (bg, fg) = when {
        k == "=" -> AllThisColors.Sage to AllThisColors.OnAccent
        k == "C" || k == "⌫" -> AllThisColors.PinkContainer to AllThisColors.Pink
        k in listOf("÷", "×", "−", "+", "%", "^", "(", ")") -> AllThisColors.SageContainer to AllThisColors.SageDeep
        k.first().isLetter() || k == "√" || k == "π" -> AllThisColors.LavenderContainer to AllThisColors.Lavender
        else -> AllThisColors.Surface to AllThisColors.Ink
    }
    val spoken = when (k) { "⌫" -> "Borrar"; "C" -> "Borrar todo"; "÷" -> "dividir"; "×" -> "multiplicar"; "−" -> "menos"; "+" -> "más"; "^" -> "elevado a"; "√" -> "raíz cuadrada"; "=" -> "igual"; else -> k }
    Box(
        modifier.height(if (small) 52.dp else 58.dp).clip(RoundedCornerShape(22.dp)).background(bg)
            .semantics { role = Role.Button; contentDescription = spoken }.pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(k, color = fg, fontSize = if (small || k.length > 2) 16.sp else 22.sp, fontWeight = FontWeight.Medium) }
}

// ---------------------------------------------------------------- porcentajes

@Composable
private fun ResultLine(label: String, value: String?, strong: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
        Text(value ?: "—", style = if (strong) MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold) else MaterialTheme.typography.titleMedium,
            color = if (strong) AllThisColors.SageDeep else AllThisColors.Ink)
    }
}

@Composable
private fun TwoFields(a: String, onA: (String) -> Unit, la: String, b: String, onB: (String) -> Unit, lb: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AllThisTextField(a, onA, la, Modifier.weight(1f), number = true)
        AllThisTextField(b, onB, lb, Modifier.weight(1f), number = true)
    }
}

@Composable
private fun Percentages() {
    var p1 by rememberSaveable { mutableStateOf("") }; var b1 by rememberSaveable { mutableStateOf("") }
    var p2 by rememberSaveable { mutableStateOf("") }; var b2 by rememberSaveable { mutableStateOf("") }
    var f3 by rememberSaveable { mutableStateOf("") }; var t3 by rememberSaveable { mutableStateOf("") }
    var pr4 by rememberSaveable { mutableStateOf("") }; var d4 by rememberSaveable { mutableStateOf("") }
    FormSection("¿Cuánto es un % de una cantidad?") {
        TwoFields(p1, { p1 = it }, "%", b1, { b1 = it }, "Cantidad")
        ResultLine("Resultado", parseNumber(p1)?.let { p -> parseNumber(b1)?.let { Calc.format(Percent.of(p, it)) } }, strong = true)
    }
    FormSection("¿Qué % es una parte del total?") {
        TwoFields(p2, { p2 = it }, "Parte", b2, { b2 = it }, "Total")
        ResultLine("Porcentaje", parseNumber(p2)?.let { p -> parseNumber(b2)?.let { t -> Percent.share(p, t)?.let { Calc.format(it) + " %" } } }, strong = true)
    }
    FormSection("Subida o bajada") {
        TwoFields(f3, { f3 = it }, "Antes", t3, { t3 = it }, "Ahora")
        ResultLine("Variación", parseNumber(f3)?.let { a -> parseNumber(t3)?.let { b -> Percent.change(a, b)?.let { (if (it > 0) "+" else "") + Calc.format(it) + " %" } } }, strong = true)
    }
    FormSection("Precio con descuento") {
        TwoFields(pr4, { pr4 = it }, "Precio", d4, { d4 = it }, "Descuento %")
        val price = parseNumber(pr4); val d = parseNumber(d4)
        ResultLine("Pagas", if (price != null && d != null) Calc.format(Percent.discount(price, d)) else null, strong = true)
        ResultLine("Te ahorras", if (price != null && d != null) Calc.format(Percent.of(d, price)) else null)
    }
}

// ---------------------------------------------------------------- IVA

@Composable
private fun VatTab() {
    var amount by rememberSaveable { mutableStateOf("") }
    var withVat by rememberSaveable { mutableStateOf(false) }
    var rate by rememberSaveable { mutableStateOf(21) }
    val cents = parseCents(amount)
    val b = cents?.let { if (withVat) Vat.fromTotal(it, rate) else Vat.fromBase(it, rate) }
    FormSection("Importe") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AllThisTextField(amount, { amount = it }, if (withVat) "Total con IVA (€)" else "Importe sin IVA (€)", number = true, leading = AllThisIcons.Wallet)
            ChoiceChips(listOf(false, true), withVat, { if (it) "Ya lleva IVA" else "Sin IVA" }, { withVat = it })
            ChoiceChips(Vat.RATES, rate, { "$it %" }, { rate = it })
            Text("General 21 %, reducido 10 %, superreducido 4 %.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        }
    }
    AllThisCard(Modifier.fillMaxWidth()) {
        Column {
            ResultLine("Base imponible", b?.let { money(it.baseCents) })
            ResultLine("IVA ($rate %)", b?.let { money(it.vatCents) })
            ResultLine("Total", b?.let { money(it.totalCents) }, strong = true)
        }
    }
}

// ---------------------------------------------------------------- repartir

@Composable
private fun SplitTab() {
    var amount by rememberSaveable { mutableStateOf("") }
    var people by rememberSaveable { mutableStateOf(2) }
    var tip by rememberSaveable { mutableStateOf(0) }
    val cents = parseCents(amount)
    val r = cents?.let { SplitBill.split(it, people, tip) }
    FormSection("La cuenta") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AllThisTextField(amount, { amount = it }, "Total de la cuenta (€)", number = true, leading = AllThisIcons.Receipt)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Personas", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                Key("−", Modifier.size(52.dp)) { if (people > 1) people-- }
                Text("$people", style = MaterialTheme.typography.titleLarge, modifier = Modifier.width(52.dp), textAlign = TextAlign.Center)
                Key("+", Modifier.size(52.dp)) { if (people < 100) people++ }
            }
            Text("Propina", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
            ChoiceChips(listOf(0, 5, 10, 15), tip, { if (it == 0) "Sin propina" else "$it %" }, { tip = it })
        }
    }
    AllThisCard(Modifier.fillMaxWidth()) {
        Column {
            if (r != null && tip > 0) ResultLine("Propina", money(r.tipCents))
            ResultLine("Total", r?.let { money(it.totalCents) })
            val groups = r?.shares?.groupingBy { it }?.eachCount()?.entries?.sortedByDescending { it.key }
            if (groups == null) ResultLine("Cada uno", null, strong = true)
            else if (groups.size == 1) ResultLine("Cada uno paga", money(groups.first().key), strong = true)
            else groups.forEach { (c, n) -> ResultLine(if (n == 1) "1 persona paga" else "$n personas pagan", money(c), strong = true) }
            if (groups != null && groups.size > 1) {
                Spacer(Modifier.height(4.dp))
                Text("Los céntimos que sobran se reparten de uno en uno para que la suma cuadre exacta.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
        }
    }
}

// ---------------------------------------------------------------- unidades

@Composable
private fun UnitsTab() {
    var group by rememberSaveable { mutableStateOf(UnitGroup.LENGTH) }
    var from by rememberSaveable { mutableStateOf(MeasureUnit.KM) }
    var value by rememberSaveable { mutableStateOf("1") }
    if (from.group != group) from = MeasureUnit.of(group).first()
    val v = parseNumber(value)
    ChoiceChips(UnitGroup.entries.toList(), group, { it.label }, { group = it; from = MeasureUnit.of(it).first() })
    FormSection("Convertir") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AllThisTextField(value, { value = it }, "Cantidad en ${from.label}", number = true)
            ChoiceChips(MeasureUnit.of(group), from, { it.symbol }, { from = it })
        }
    }
    AllThisCard(Modifier.fillMaxWidth()) {
        Column {
            MeasureUnit.of(group).filter { it != from }.forEach { u ->
                ResultLine(u.label, v?.let { Units.convert(it, from, u) }?.let { Calc.format(it, significant = 6) + " " + u.symbol })
            }
        }
    }
    if (group == UnitGroup.VOLUME) Text("Cucharada = 15 ml y cucharadita = 5 ml (medidas de cocina habituales).", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
}

// ---------------------------------------------------------------- monedas (BCE)

/** Conversor con los tipos de referencia del BCE. Sin Internet usa los últimos descargados y lo dice. */
@Composable
private fun CurrencyTab(vm: ToolsViewModel) {
    val data by vm.currency.collectAsStateWithLifecycle()
    val loading by vm.currencyLoading.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(Unit) { if (vm.currency.value == null) vm.loadRates() }
    var amount by rememberSaveable { mutableStateOf("100") }
    var from by rememberSaveable { mutableStateOf("EUR") }
    var to by rememberSaveable { mutableStateOf("USD") }
    var picking by rememberSaveable { mutableStateOf<String?>(null) } // "from" | "to"
    val table = data?.table
    val v = parseNumber(amount)?.let { BigDecimal.valueOf(it) }
    FormSection("Convertir") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AllThisTextField(amount, { amount = it }, "Cantidad en $from", number = true, leading = AllThisIcons.Wallet)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CurrencyButton(from, Modifier.weight(1f)) { picking = "from" }
                IconAction(AllThisIcons.Swap, "Intercambiar monedas", AllThisColors.SageDark) { val f = from; from = to; to = f }
                CurrencyButton(to, Modifier.weight(1f)) { picking = "to" }
            }
        }
    }
    AllThisCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val result = if (table != null && v != null) table.convert(v, from, to) else null
            Text(
                result?.let { fmt(com.allthis.core.finance.EcbRates.display(it)) + " " + to } ?: if (table == null) "—" else "Escribe una cantidad",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink,
                modifier = Modifier.semantics { contentDescription = "Resultado" },
            )
            table?.unit(from, to)?.let { Text("1 $from = ${fmt(com.allthis.core.finance.EcbRates.display(it))} $to", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft) }
            table?.unit(to, from)?.let { Text("1 $to = ${fmt(com.allthis.core.finance.EcbRates.display(it))} $from", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft) }
        }
    }
    val d = data
    val status = when {
        loading && table == null -> "Descargando los tipos del BCE…"
        table == null -> (d?.error ?: "Sin tipos") + ". Hace falta Internet la primera vez."
        else -> "Tipos del BCE del ${table.date.format(java.time.format.DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", es))}" +
            (d?.error?.let { " · $it: se usan los últimos guardados" } ?: "")
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(status, style = MaterialTheme.typography.bodySmall, color = if (d?.error != null) AllThisColors.Peach else AllThisColors.InkMuted, modifier = Modifier.weight(1f))
        SubtleButton(if (loading) "Actualizando…" else "Actualizar", { vm.loadRates(force = true) }, icon = AllThisIcons.Refresh)
    }
    NoteCard("Son los tipos de referencia oficiales del Banco Central Europeo, que se publican los días laborables. Tu banco o tu tarjeta aplican su propio cambio y comisiones, así que el importe final puede variar.")
    picking?.let { which ->
        CurrencyPicker(table?.currencies ?: listOf("EUR"), onDismiss = { picking = null }) { c -> if (which == "from") from = c else to = c; picking = null }
    }
}

private fun fmt(v: BigDecimal): String = NumberFormat.getNumberInstance(es).apply { maximumFractionDigits = v.scale().coerceAtLeast(0); minimumFractionDigits = minOf(2, v.scale().coerceAtLeast(0)) }.format(v)

@Composable
private fun CurrencyButton(code: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(AllThisColors.SageContainer).pressable(onClick = onClick)
            .semantics { role = Role.Button; contentDescription = "Moneda $code, ${com.allthis.core.finance.CurrencyNames.name(code)}. Cambiar" }
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(code, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.SageDeep)
        Text(com.allthis.core.finance.CurrencyNames.name(code), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CurrencyPicker(codes: List<String>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val common = com.allthis.core.finance.CurrencyNames.common.filter { it in codes }
    val rest = codes.filter { it !in common }.sortedBy { com.allthis.core.finance.CurrencyNames.name(it) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { SubtleButton("Cerrar", onDismiss) },
        title = { Text("Elige una moneda") },
        text = {
            androidx.compose.foundation.lazy.LazyColumn(Modifier.height(420.dp)) {
                items(common + rest, key = { it }) { c ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable { onPick(c) }.padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(c, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.SageDeep, modifier = Modifier.width(52.dp))
                        Text(com.allthis.core.finance.CurrencyNames.name(c), style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
                    }
                }
            }
        },
    )
}
