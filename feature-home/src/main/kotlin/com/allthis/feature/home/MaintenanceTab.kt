package com.allthis.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.allthis.core.data.model.HomeMaintenanceItem
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.organize.Deadlines
import com.allthis.core.organize.HomeMaintenance
import java.time.LocalDate

private const val CUSTOM = "custom"

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MaintenanceTab(vm: HomeViewModel, today: LocalDate, edit: (HomeMaintenanceItem?) -> Unit) {
    val list by vm.maintenance.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val names = items.orEmpty().associate { it.id to it.name }
    var done by remember { mutableStateOf<HomeMaintenanceItem?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (list != null && list!!.isEmpty()) item {
            EmptyState(AllThisIcons.Build, "Sin mantenimientos", "Programa revisiones periódicas: caldera, detectores de humo, filtros… Te aviso cuando toque.")
        }
        items(list.orEmpty().sortedBy { it.nextDue }, key = { "m-${it.id}" }) { m ->
            val d = Deadlines.of(m.nextDue, today, soonDays = 14)
            AllThisCard(Modifier.fillMaxWidth().semantics { contentDescription = "Mantenimiento ${m.title}" }, contentPadding = PaddingValues(14.dp), onClick = { edit(m) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(AllThisIcons.Build, AllThisColors.PeachContainer, AllThisColors.Peach, size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                        Text(listOfNotNull(m.intervalText, m.itemId?.let { names[it] }, m.provider.ifBlank { null }, if (m.isDemo) "Ejemplo" else null).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                }
                Spacer(Modifier.size(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    if (d != null) {
                        val (bg, fg) = deadlineColors(d.state)
                        Pill("${dateText(m.nextDue)} · ${Deadlines.describe(d)}", container = bg, content = fg, icon = AllThisIcons.CalendarToday)
                    }
                    Pill("Hecho", Modifier.semantics { contentDescription = "Marcar ${m.title} como hecho" }.pressable { done = m },
                        AllThisColors.SageContainer, AllThisColors.SageDeep, AllThisIcons.Check)
                }
                m.lastDone?.let { Text("Última vez: ${dateText(it)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) }
            }
        }
        item { PrimaryButton("Añadir mantenimiento", { edit(null) }, Modifier.fillMaxWidth(), icon = AllThisIcons.Add) }
        if (!list.isNullOrEmpty()) item {
            Text("Los intervalos son orientativos: manda el fabricante o el instalador.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        }
    }
    done?.let { m -> DoneDialog(m, vm, today) { done = null } }
}

@Composable
private fun DoneDialog(m: HomeMaintenanceItem, vm: HomeViewModel, today: LocalDate, onDismiss: () -> Unit) {
    var date by remember { mutableStateOf(today) }
    var cost by rememberSaveable { mutableStateOf("") }
    var provider by rememberSaveable { mutableStateOf(m.provider) }
    var note by rememberSaveable { mutableStateOf("") }
    var financeChoice by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val costCents = euros(cost)
    val costInvalid = cost.isNotBlank() && costCents == null
    val toFinance = financeChoice ?: (costCents != null && costCents > 0)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(m.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("¿Cuándo se hizo?", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                DateTimeRow(date, null, { date = it }, null)
                AllThisTextField(cost, { cost = it }, "Coste (€, opcional)", number = true, isError = costInvalid, supporting = if (costInvalid) "Importe no válido" else null)
                AllThisTextField(provider, { provider = it }, "Empresa o técnico")
                AllThisTextField(note, { note = it }, "Nota", singleLine = false)
                SwitchRow("Apuntar el gasto en Finanzas", toFinance && costCents != null && costCents > 0, { financeChoice = it }, enabled = costCents != null && costCents > 0,
                    subtitle = "Si ya estaba, se enlaza sin duplicar")
                Text("Próxima vez: ${dateText(HomeMaintenance.next(date, m.intervalMonths, today))}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
        },
        confirmButton = {
            TextButton({ vm.markDone(m.id, date, costCents, provider.trim(), note.trim(), toFinance && costCents != null && costCents > 0); onDismiss() }, enabled = !costInvalid) { Text("Guardar") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
}

@Composable
internal fun MaintenanceEditor(initial: HomeMaintenanceItem?, items: List<HomeItem>, vm: HomeViewModel, today: LocalDate, onDone: () -> Unit) {
    var m by remember { mutableStateOf(initial ?: HomeMaintenanceItem(title = "", nextDue = today)) }
    var months by rememberSaveable { mutableStateOf(m.intervalMonths.toString()) }
    var confirmDelete by remember { mutableStateOf(false) }
    val interval = months.toIntOrNull()?.takeIf { it > 0 }
    val nextDue = HomeMaintenance.next(m.lastDone, interval ?: 1, today)
    val template = HomeMaintenance.template(m.templateKey)
    val linkable = items.filter { !it.archived || it.id == m.itemId }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text(if (initial == null) "Nuevo mantenimiento" else "Editar mantenimiento", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)) }
        item {
            FormSection("Tipo") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChips(HomeMaintenance.templates.map { it.key } + CUSTOM, m.templateKey ?: CUSTOM,
                        { k -> HomeMaintenance.template(k)?.title ?: "Personalizado" },
                        { k ->
                            val t = HomeMaintenance.template(k)
                            m = if (t != null) m.copy(templateKey = t.key, title = t.title, intervalMonths = t.months) else m.copy(templateKey = null)
                            if (t != null) months = t.months.toString()
                        })
                    if (template != null && template.note.isNotBlank()) Text("${template.note} Intervalo orientativo.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
        }
        item {
            FormSection("Detalle") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(m.title, { m = m.copy(title = it) }, "Título")
                    AllThisTextField(months, { months = it.filter { c -> c.isDigit() }.take(3) }, "Cada cuántos meses", number = true,
                        isError = months.isNotBlank() && interval == null, supporting = interval?.let { HomeMaintenance.intervalText(it) })
                    AllThisTextField(m.provider, { m = m.copy(provider = it) }, "Empresa o técnico")
                    AllThisTextField(m.note, { m = m.copy(note = it) }, "Nota", singleLine = false)
                }
            }
        }
        if (linkable.isNotEmpty()) item {
            FormSection("Objeto del inventario (opcional)") {
                ChoiceChips(listOf<Long?>(null) + linkable.map { it.id }, m.itemId, { id -> if (id == null) "Ninguno" else linkable.first { it.id == id }.name }, { m = m.copy(itemId = it) })
            }
        }
        item {
            FormSection("Fechas") {
                Column {
                    OptionalDate("Última vez que se hizo", m.lastDone, today) { m = m.copy(lastDone = it) }
                    Text("Próxima vez: ${dateText(nextDue)}" + if (m.lastDone == null) " (sin fecha anterior, cuenta desde hoy)" else "",
                        style = MaterialTheme.typography.bodyMedium, color = AllThisColors.SageDeep)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubtleButton("Cancelar", onDone)
                PrimaryButton("Guardar", {
                    vm.saveMaintenance(m.copy(title = m.title.trim(), intervalMonths = interval ?: 1, nextDue = nextDue))
                    onDone()
                }, Modifier.weight(1f), enabled = m.title.isNotBlank() && interval != null)
            }
        }
        if (initial != null && initial.id != 0L) item { SubtleButton("Eliminar mantenimiento", { confirmDelete = true }, color = AllThisColors.Danger, icon = AllThisIcons.Delete) }
    }
    if (confirmDelete && initial != null) ConfirmDelete("¿Eliminar ${initial.title}?", "Se borran el mantenimiento y su aviso. Lo ya anotado en el historial se conserva.",
        onConfirm = { vm.deleteMaintenance(initial.id); onDone() }, onDismiss = { confirmDelete = false })
}
