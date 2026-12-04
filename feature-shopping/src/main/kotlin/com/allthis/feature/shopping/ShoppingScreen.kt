package com.allthis.feature.shopping

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.ShoppingItem
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.finance.Money
import com.allthis.core.shopping.Aisle
import com.allthis.core.shopping.Estimate
import com.allthis.core.shopping.Suggestion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ReceiptMatch(val receiptTitle: String, val items: List<ShoppingItem>)

class ShoppingViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    val items = data.shopping.observeList().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val suggestions = MutableStateFlow<List<Suggestion>>(emptyList())
    val estimate = MutableStateFlow<Estimate?>(null)
    val match = MutableStateFlow<ReceiptMatch?>(null)
    val message = MutableStateFlow<String?>(null)
    val leaveHome = data.mobilityPrefs.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch { data.shopping.observeList().collect { l -> refresh(l) } }
    }

    private suspend fun refresh(l: List<ShoppingItem>) {
        suggestions.value = runCatching { data.shopping.suggestions() }.getOrDefault(emptyList())
        estimate.value = runCatching { data.shopping.estimate(l.filter { !it.purchased }) }.getOrNull()
    }

    fun add(text: String) = viewModelScope.launch { if (text.isNotBlank()) data.shopping.addText(text) }
    fun toggle(i: ShoppingItem) = viewModelScope.launch { data.shopping.setPurchased(i.id, !i.purchased) }
    fun delete(i: ShoppingItem) = viewModelScope.launch { data.shopping.delete(i.id) }
    fun clearPurchased() = viewModelScope.launch { val n = data.shopping.clearPurchased(); message.value = "$n ${if (n == 1) "producto retirado" else "productos retirados"} de la lista" }

    /** Busca en el último ticket los productos pendientes. No marca nada hasta que el usuario confirma. */
    fun checkLastReceipt() = viewModelScope.launch {
        val r = data.finance.observeReceipts().first().maxByOrNull { it.occurredAt }
        if (r == null) { message.value = "Aún no has guardado ningún ticket en Finanzas"; return@launch }
        val m = data.shopping.matchesInReceipt(r.id)
        if (m.isEmpty()) message.value = "Ningún producto pendiente aparece en el ticket de ${r.merchant}" else match.value = ReceiptMatch("Ticket de ${r.merchant}", m)
    }

    fun confirmMatch(ids: Set<Long>) = viewModelScope.launch {
        ids.forEach { data.shopping.setPurchased(it, true) }
        match.value = null
        message.value = "${ids.size} marcados como comprados"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShoppingScreen(onBack: () -> Unit, openPlaces: () -> Unit, vm: ShoppingViewModel = viewModel { ShoppingViewModel() }) {
    val items by vm.items.collectAsStateWithLifecycle()
    val suggestions by vm.suggestions.collectAsStateWithLifecycle()
    val estimate by vm.estimate.collectAsStateWithLifecycle()
    val match by vm.match.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val settings by vm.leaveHome.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf("") }
    val list = items.orEmpty()
    val pending = list.filter { !it.purchased }
    val bought = list.filter { it.purchased }

    LaunchedEffect(message) { if (message != null) { kotlinx.coroutines.delay(3500); vm.message.value = null } }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        ScreenTopBar("Lista de la compra", onBack, icon = AllThisIcons.Cart)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    AllThisTextField(text, { text = it }, "Añadir productos", placeholder = "Leche x2, pan, tomates…", leading = AllThisIcons.Add,
                        supporting = "Separa varios con comas. Si ya está en la lista, no se duplica.")
                    Spacer(Modifier.size(8.dp))
                    PrimaryButton("Añadir", { vm.add(text); text = "" }, Modifier.fillMaxWidth(), enabled = text.isNotBlank(), icon = AllThisIcons.Add)
                }
            }
            message?.let { m -> item { Pill(m, container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, icon = AllThisIcons.Info) } }
            item {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).pressable(onClick = openPlaces).background(AllThisColors.BlueContainer).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(AllThisIcons.Place, null, tint = AllThisColors.Blue)
                    Spacer(Modifier.width(10.dp))
                    Text(if (settings?.leaveHomeAlert == true) "Te avisaré al salir de casa si hay productos pendientes" else "Activa el aviso al salir de casa",
                        style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                    Icon(AllThisIcons.ChevronRight, null, tint = AllThisColors.InkMuted)
                }
            }
            estimate?.takeIf { it.pricedItems > 0 }?.let { e ->
                item {
                    AllThisCard(Modifier.fillMaxWidth()) {
                        Text("Coste estimado", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkMuted)
                        Text("≈ ${Money.format(e.totalCents)}", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                        Text("Con tus últimos precios de ${e.pricedItems} ${if (e.pricedItems == 1) "producto" else "productos"}" + if (e.unpricedItems > 0) " · ${e.unpricedItems} sin precio conocido" else "",
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        if (e.bestStore != null && e.byStore.size > 1) Text("Más barato en ${e.bestStore}: ${Money.format(e.bestStoreCents ?: 0)}", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.SageDeep)
                    }
                }
            }
            if (suggestions.isNotEmpty()) item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Quizá necesites", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                    Text("Según cada cuánto lo compras. Solo es una sugerencia.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    Spacer(Modifier.size(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        suggestions.take(8).forEach { s ->
                            Row(Modifier.clip(RoundedCornerShape(50)).background(AllThisColors.SageContainer).pressable { vm.add(s.name) }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(AllThisIcons.Add, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("${s.name} · cada ${s.everyDays} d", style = MaterialTheme.typography.labelLarge, color = AllThisColors.SageDeep)
                            }
                        }
                    }
                }
            }
            if (items != null && list.isEmpty()) item {
                EmptyState(AllThisIcons.Cart, "Lista vacía", "Añade lo que necesitas comprar. Al salir de casa puedo recordártelo.")
            }
            Aisle.entries.forEach { aisle ->
                val group = pending.filter { it.aisle == aisle }
                if (group.isNotEmpty()) item(key = "aisle-${aisle.name}") {
                    AllThisCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                        Text("${aisle.label} · ${group.size}", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                        group.forEach { ItemRow(it, vm) }
                    }
                }
            }
            if (bought.isNotEmpty()) item(key = "bought") {
                AllThisCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    Text("Comprado · ${bought.size}", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                    bought.forEach { ItemRow(it, vm) }
                    SubtleButton("Retirar los comprados", vm::clearPurchased, icon = AllThisIcons.Archive)
                }
            }
            if (pending.isNotEmpty()) item {
                SubtleButton("Marcar desde mi último ticket", vm::checkLastReceipt, icon = AllThisIcons.Receipt)
            }
        }
    }

    match?.let { m ->
        var chosen by remember(m) { mutableStateOf(m.items.map { it.id }.toSet()) }
        AlertDialog(
            onDismissRequest = { vm.match.value = null },
            title = { Text(m.receiptTitle) },
            text = {
                Column {
                    Text("Estos productos pendientes aparecen en el ticket. ¿Los marco como comprados?", style = MaterialTheme.typography.bodyMedium)
                    m.items.forEach { i ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(i.id in chosen, { c -> chosen = if (c) chosen + i.id else chosen - i.id })
                            Text(i.name)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ vm.confirmMatch(chosen) }, enabled = chosen.isNotEmpty()) { Text("Marcar") } },
            dismissButton = { TextButton({ vm.match.value = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun ItemRow(i: ShoppingItem, vm: ShoppingViewModel) {
    Row(Modifier.fillMaxWidth().semantics { contentDescription = "Producto ${i.name}" }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(i.purchased, { vm.toggle(i) }, colors = CheckboxDefaults.colors(checkedColor = AllThisColors.Sage))
        Column(Modifier.weight(1f)) {
            Text(i.name, style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (i.purchased) TextDecoration.LineThrough else null),
                color = if (i.purchased) AllThisColors.InkMuted else AllThisColors.Ink)
            if (i.quantity.isNotBlank() || i.isDemo) Text(listOfNotNull(i.quantity.ifBlank { null }, if (i.isDemo) "Ejemplo" else null).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
        Box(Modifier.size(40.dp).clip(CircleShape).pressable { vm.delete(i) }, contentAlignment = Alignment.Center) {
            Icon(AllThisIcons.Close, "Quitar ${i.name}", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp))
        }
    }
}
