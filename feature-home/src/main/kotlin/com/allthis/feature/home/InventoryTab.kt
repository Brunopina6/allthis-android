package com.allthis.feature.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.data.model.HomeItem
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.finance.Money
import com.allthis.core.organize.Deadlines
import com.allthis.core.organize.HomeCategory
import java.time.LocalDate

private const val NO_ROOM = "Sin estancia"

@Composable
internal fun InventoryTab(vm: HomeViewModel, today: LocalDate, edit: (HomeItem?) -> Unit) {
    val items by vm.items.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { vm.exportCsv(context.contentResolver.openOutputStream(it)) }
    }
    val list = items.orEmpty()
    val active = list.filter { !it.archived }
    val archived = list.filter { it.archived }.sortedBy { it.name.lowercase() }
    val byRoom = active.groupBy { it.room.trim().ifBlank { NO_ROOM } }.toSortedMap(compareBy<String>({ it == NO_ROOM }, { it.lowercase() }))

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (items != null && list.isEmpty()) item {
            EmptyState(AllThisIcons.Inventory, "Inventario vacío", "Apunta tus electrodomésticos, muebles y aparatos: marca, número de serie, precio y garantía. Útil para el seguro o una mudanza.")
        }
        byRoom.forEach { (room, group) ->
            item(key = "room-$room") { Text("$room · ${group.size}", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted, modifier = Modifier.padding(start = 4.dp, top = 4.dp)) }
            items(group.sortedBy { it.name.lowercase() }, key = { "item-${it.id}" }) { ItemCard(it, today) { edit(it) } }
        }
        if (archived.isNotEmpty()) {
            item(key = "archived") { Text("Archivados · ${archived.size}", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted, modifier = Modifier.padding(start = 4.dp, top = 4.dp)) }
            items(archived, key = { "item-${it.id}" }) { ItemCard(it, today) { edit(it) } }
        }
        item { PrimaryButton("Añadir objeto", { edit(null) }, Modifier.fillMaxWidth(), icon = AllThisIcons.Add) }
        if (active.isNotEmpty()) item {
            SubtleButton("Exportar inventario (CSV)", { exporter.launch("inventario-hogar-${LocalDate.now()}.csv") }, icon = AllThisIcons.Export)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemCard(i: HomeItem, today: LocalDate, onClick: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().semantics { contentDescription = "Objeto ${i.name}" }, contentPadding = PaddingValues(14.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(AllThisIcons.Inventory, if (i.archived) AllThisColors.SurfaceSubtle else AllThisColors.SageContainer, if (i.archived) AllThisColors.InkMuted else AllThisColors.SageDeep, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(i.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = if (i.archived) AllThisColors.InkMuted else AllThisColors.Ink)
                Text(listOfNotNull(i.subtitle.ifBlank { null }, i.category.label, if (i.isDemo) "Ejemplo" else null).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            i.priceCents?.let { Text(Money.format(it), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink) }
        }
        val d = if (i.archived) null else Deadlines.of(i.warrantyEnd, today)
        if (d != null) {
            Spacer(Modifier.size(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val (bg, fg) = deadlineColors(d.state)
                Pill("Garantía · ${Deadlines.describe(d)}", container = bg, content = fg, icon = AllThisIcons.Warranty)
                Pill("Hasta ${dateText(d.date)}")
            }
        }
    }
}

@Composable
internal fun ItemEditor(initial: HomeItem?, vm: HomeViewModel, today: LocalDate, onDone: () -> Unit) {
    var i by remember { mutableStateOf(initial ?: HomeItem(name = "")) }
    var price by rememberSaveable { mutableStateOf(eurosInput(initial?.priceCents)) }
    var warranty by rememberSaveable { mutableStateOf(if (initial == null) Deadlines.DEFAULT_WARRANTY_MONTHS.toString() else initial.warrantyMonths?.toString() ?: "") }
    var confirmDelete by remember { mutableStateOf(false) }
    val priceInvalid = price.isNotBlank() && euros(price) == null
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text(if (initial == null) "Nuevo objeto" else "Editar objeto", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)) }
        item {
            FormSection("Datos") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(i.name, { i = i.copy(name = it) }, "Nombre", placeholder = "Lavadora, sofá, portátil…")
                    ChoiceChips(HomeCategory.entries, i.category, { it.label }, { i = i.copy(category = it) })
                    AllThisTextField(i.room, { i = i.copy(room = it) }, "Estancia", placeholder = "Cocina, salón…")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) { AllThisTextField(i.brand, { i = i.copy(brand = it) }, "Marca") }
                        Column(Modifier.weight(1f)) { AllThisTextField(i.model, { i = i.copy(model = it) }, "Modelo") }
                    }
                    AllThisTextField(i.serialNumber, { i = i.copy(serialNumber = it) }, "Nº de serie")
                }
            }
        }
        item {
            FormSection("Compra y garantía") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OptionalDate("Fecha de compra", i.purchaseDate, today) { i = i.copy(purchaseDate = it) }
                    AllThisTextField(price, { price = it }, "Precio (€)", number = true, isError = priceInvalid, supporting = if (priceInvalid) "Importe no válido" else null)
                    AllThisTextField(i.store, { i = i.copy(store = it) }, "Tienda")
                    AllThisTextField(warranty, { warranty = it.filter { c -> c.isDigit() }.take(3) }, "Garantía (meses)", number = true,
                        supporting = "La garantía legal en España es de 3 años para productos nuevos")
                    if (i.purchaseDate == null && warranty.isNotBlank()) Text("Añade la fecha de compra para calcular el fin de la garantía.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                }
            }
        }
        item {
            FormSection("Notas") {
                Column {
                    AllThisTextField(i.note, { i = i.copy(note = it) }, "Nota", singleLine = false, minLines = 2)
                    if (initial != null) SwitchRow("Archivar", i.archived, { i = i.copy(archived = it) }, subtitle = "Ya no lo tienes: no sale en el CSV ni avisa de la garantía")
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubtleButton("Cancelar", onDone)
                PrimaryButton("Guardar", {
                    vm.saveItem(i.copy(name = i.name.trim(), priceCents = euros(price), warrantyMonths = warranty.toIntOrNull()?.takeIf { it > 0 }))
                    onDone()
                }, Modifier.weight(1f), enabled = i.name.isNotBlank() && !priceInvalid)
            }
        }
        if (initial != null && initial.id != 0L) item { SubtleButton("Eliminar objeto", { confirmDelete = true }, color = AllThisColors.Danger, icon = AllThisIcons.Delete) }
    }
    if (confirmDelete && initial != null) ConfirmDelete("¿Eliminar ${initial.name}?", "Se borra el objeto y sus mantenimientos; el historial se conserva.",
        onConfirm = { vm.deleteItem(initial.id); onDone() }, onDismiss = { confirmDelete = false })
}
