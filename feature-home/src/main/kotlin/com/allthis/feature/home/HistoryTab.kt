package com.allthis.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.data.model.HomeItem
import com.allthis.core.data.model.HomeLog
import com.allthis.core.data.model.HomeLogKind
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.finance.Money
import java.time.LocalDate

@Composable
internal fun HistoryTab(vm: HomeViewModel, edit: (HomeLog?) -> Unit) {
    val logs by vm.logs.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val names = items.orEmpty().associate { it.id to it.name }
    val list = logs.orEmpty().sortedWith(compareByDescending<HomeLog> { it.date }.thenByDescending { it.id })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (logs != null && list.isEmpty()) item {
            EmptyState(AllThisIcons.History, "Historial vacío", "Aquí quedan las revisiones, reparaciones y limpiezas de tu casa, con su coste y quién las hizo.")
        }
        items(list, key = { "log-${it.id}" }) { l ->
            AllThisCard(Modifier.fillMaxWidth().semantics { contentDescription = "${l.kind.label}: ${l.title}" }, contentPadding = PaddingValues(14.dp), onClick = { edit(l) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(when (l.kind) { HomeLogKind.REPAIR -> AllThisIcons.Build; HomeLogKind.SERVICE -> AllThisIcons.Check; else -> AllThisIcons.History },
                        AllThisColors.SurfaceSubtle, AllThisColors.InkSoft, size = 38.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${l.kind.label} · ${l.title}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                        Text(listOfNotNull(dateText(l.date), l.provider.ifBlank { null }, l.itemId?.let { names[it] }, if (l.isDemo) "Ejemplo" else null).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    l.costCents?.let { Text(Money.format(it), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)) }
                }
                if (l.transactionId != null) Text("En Finanzas", style = MaterialTheme.typography.labelSmall, color = AllThisColors.SageDeep, modifier = Modifier.padding(start = 48.dp))
            }
        }
        item { PrimaryButton("Añadir al historial", { edit(null) }, Modifier.fillMaxWidth(), icon = AllThisIcons.Add) }
    }
}

@Composable
internal fun LogEditor(initial: HomeLog?, items: List<HomeItem>, vm: HomeViewModel, today: LocalDate, onDone: () -> Unit) {
    var l by remember { mutableStateOf(initial ?: HomeLog(kind = HomeLogKind.REPAIR, title = "", date = today)) }
    var cost by rememberSaveable { mutableStateOf(eurosInput(initial?.costCents)) }
    var financeChoice by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val costCents = euros(cost)
    val costInvalid = cost.isNotBlank() && costCents == null
    val linked = l.transactionId != null
    val canFinance = !linked && costCents != null && costCents > 0
    val toFinance = canFinance && (financeChoice ?: !l.isDemo)
    val linkable = items.filter { !it.archived || it.id == l.itemId }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text(if (initial == null) "Nuevo registro" else "Editar registro", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)) }
        item {
            FormSection("Detalle") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChips(HomeLogKind.entries, l.kind, { it.label }, { l = l.copy(kind = it) })
                    AllThisTextField(l.title, { l = l.copy(title = it) }, "Qué se hizo", placeholder = "Cambio de la junta del grifo…")
                    DateTimeRow(l.date, null, { l = l.copy(date = it) }, null)
                    AllThisTextField(cost, { cost = it }, "Coste (€, opcional)", number = true, isError = costInvalid, supporting = if (costInvalid) "Importe no válido" else null)
                    AllThisTextField(l.provider, { l = l.copy(provider = it) }, "Empresa o técnico")
                    AllThisTextField(l.note, { l = l.copy(note = it) }, "Nota", singleLine = false)
                }
            }
        }
        if (linkable.isNotEmpty()) item {
            FormSection("Objeto del inventario (opcional)") {
                ChoiceChips(listOf<Long?>(null) + linkable.map { it.id }, l.itemId, { id -> if (id == null) "Ninguno" else linkable.first { it.id == id }.name }, { l = l.copy(itemId = it) })
            }
        }
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                SwitchRow("Apuntar el gasto en Finanzas", if (linked) true else toFinance, { financeChoice = it }, enabled = canFinance,
                    subtitle = when {
                        linked -> "Ya está en Finanzas"
                        costCents == null || costCents == 0L -> "Escribe el coste para poder anotarlo"
                        else -> "Si ya estaba, se enlaza sin duplicar"
                    })
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubtleButton("Cancelar", onDone)
                PrimaryButton("Guardar", {
                    vm.saveLog(l.copy(title = l.title.trim(), costCents = costCents), toFinance)
                    onDone()
                }, Modifier.weight(1f), enabled = l.title.isNotBlank() && !costInvalid)
            }
        }
        if (initial != null && initial.id != 0L) item { SubtleButton("Eliminar registro", { confirmDelete = true }, color = AllThisColors.Danger, icon = AllThisIcons.Delete) }
    }
    if (confirmDelete && initial != null) ConfirmDelete("¿Eliminar este registro?", "Si estaba anotado en Finanzas, el movimiento se conserva allí.",
        onConfirm = { vm.deleteLog(initial.id); onDone() }, onDismiss = { confirmDelete = false })
}
