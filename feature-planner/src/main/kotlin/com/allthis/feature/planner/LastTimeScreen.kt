package com.allthis.feature.planner

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.data.model.LastTimeItem
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.organize.Every
import com.allthis.core.organize.LastTime
import com.allthis.core.organize.LastTimeState
import com.allthis.core.organize.PeriodUnit
import java.time.LocalDate

internal fun lastTimeColors(s: LastTimeState): Pair<Color, Color> = when (s) {
    LastTimeState.DUE -> AllThisColors.PinkContainer to AllThisColors.Pink
    LastTimeState.SOON -> AllThisColors.YellowContainer to AllThisColors.Yellow
    LastTimeState.OK -> AllThisColors.SageContainer to AllThisColors.SageDeep
    LastTimeState.NEVER -> AllThisColors.SurfaceSubtle to AllThisColors.InkSoft
}

/** NODE-ULT · ¿Cuándo fue la última vez? Lo que se hace de vez en cuando, con su historial y aviso opcional cuando toca. */
@Composable
fun LastTimeScreen(onBack: () -> Unit, vm: PlannerViewModel = viewModel { PlannerViewModel() }) {
    var editing by remember { mutableStateOf<LastTimeItem?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    val message by vm.message.collectAsStateWithLifecycle()
    BackHandler(enabled = creating || editing != null) { creating = false; editing = null }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        if (creating || editing != null) {
            ScreenTopBar(if (editing == null) "Nueva actividad" else "Editar actividad", { creating = false; editing = null }, icon = AllThisIcons.History)
            LastTimeEditor(editing, vm, onDone = { creating = false; editing = null })
        } else {
            ScreenTopBar("¿Cuándo fue la última vez?", onBack, icon = AllThisIcons.History)
            MessagePill(vm.message, message)
            LastTimeList(vm, add = { creating = true }, edit = { editing = it })
        }
    }
}

private fun order(s: LastTimeState) = when (s) { LastTimeState.DUE -> 0; LastTimeState.SOON -> 1; LastTimeState.NEVER -> 2; LastTimeState.OK -> 3 }

@Composable
private fun LastTimeList(vm: PlannerViewModel, add: () -> Unit, edit: (LastTimeItem) -> Unit) {
    val items by vm.lastTime.collectAsStateWithLifecycle()
    val today = remember { vm.today() }
    val list = items.orEmpty()
    val active = list.filter { !it.archived }.sortedWith(compareBy<LastTimeItem> { order(it.state(today)) }.thenBy { it.nextDue ?: LocalDate.MAX }.thenBy { it.title.lowercase() })
    val archived = list.filter { it.archived }
    var toDelete by remember { mutableStateOf<LastTimeItem?>(null) }
    var otherDay by remember { mutableStateOf<LastTimeItem?>(null) }
    var showArchived by rememberSaveable { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PrimaryButton("Añadir actividad", add, Modifier.fillMaxWidth(), icon = AllThisIcons.Add) }
        if (items != null && active.isEmpty()) item {
            EmptyState(AllThisIcons.History, "Nada apuntado",
                "Apunta lo que haces de vez en cuando (cambiar el filtro, cortar el pelo, revisar las ruedas) y sabrás cuándo fue la última vez y si ya toca.")
        }
        items(active, key = { it.id }) { i -> LastTimeCard(i, today, vm, edit = { edit(i) }, otherDay = { otherDay = i }, delete = { toDelete = i }) }
        if (archived.isNotEmpty()) item {
            SubtleButton(if (showArchived) "Ocultar archivadas" else "Archivadas · ${archived.size}", { showArchived = !showArchived }, icon = AllThisIcons.Archive)
        }
        if (showArchived) items(archived, key = { "a-${it.id}" }) { i ->
            AllThisCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(i.title, style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft)
                        Text("Última vez: ${LastTime.since(i.lastDone, today)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    }
                    SubtleButton("Recuperar", { vm.setLastTimeArchived(i, false) }, icon = AllThisIcons.Unarchive)
                    IconAction(AllThisIcons.Delete, "Eliminar ${i.title}") { toDelete = i }
                }
            }
        }
        item { NoteCard("«Lo he hecho» lo anotas tú. Si activas el aviso, te avisaremos a las 10:00 del día que toque y al pulsar «Hecho» en el aviso se anota como hecho hoy.") }
    }

    otherDay?.let { i ->
        PickDateDialog(today, "¿Qué día lo hiciste?", onPick = { vm.logLastTime(i.id, it) }, onDismiss = { otherDay = null }, notAfter = today)
    }
    toDelete?.let { i ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("¿Eliminar «${i.title}»?") },
            text = { Text("Se borran la actividad, su historial y su aviso.") },
            confirmButton = { TextButton({ vm.deleteLastTime(i.id); toDelete = null }) { Text("Eliminar", color = AllThisColors.Danger) } },
            dismissButton = { TextButton({ toDelete = null }) { Text("Cancelar") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LastTimeCard(i: LastTimeItem, today: LocalDate, vm: PlannerViewModel, edit: () -> Unit, otherDay: () -> Unit, delete: () -> Unit) {
    val state = i.state(today)
    val (bg, fg) = lastTimeColors(state)
    var history by remember { mutableStateOf(false) }
    AllThisCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(AllThisIcons.History, bg, fg, size = 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(i.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                val sub = listOfNotNull(i.category.ifBlank { null }, if (i.isDemo) "Ejemplo" else null).joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            Text(LastTime.since(i.lastDone, today), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
        }
        Spacer(Modifier.size(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(state.label, container = bg, content = fg)
            i.every?.let { Pill(it.label, icon = AllThisIcons.Repeat) }
            i.nextDue?.let { Pill(if (it.isAfter(today)) "Próxima: ${dayMonth(it)}" else "Tocaba el ${dayMonth(it)}", icon = AllThisIcons.CalendarToday) }
            if (i.notify) Pill("Con aviso", icon = AllThisIcons.Bell)
        }
        if (i.note.isNotBlank()) Text(i.note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.size(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            SubtleButton("Lo he hecho hoy", { vm.logLastTime(i.id, today) }, icon = AllThisIcons.Check)
            SubtleButton("Otro día", otherDay, icon = AllThisIcons.CalendarToday)
            SubtleButton(if (history) "Ocultar historial" else "Historial", { history = !history }, icon = AllThisIcons.History)
            Spacer(Modifier.weight(1f))
            IconAction(AllThisIcons.Archive, "Archivar ${i.title}") { vm.setLastTimeArchived(i, true) }
            IconAction(AllThisIcons.Edit, "Editar ${i.title}", edit)
            IconAction(AllThisIcons.Delete, "Eliminar ${i.title}", delete)
        }
        if (history) {
            val logs by remember(i.id) { vm.lastTimeLogs(i.id) }.collectAsState(initial = null)
            val l = logs.orEmpty()
            if (logs != null && l.isEmpty()) Text("Aún no hay registros.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            val avg = LastTime.averageDays(l.map { it.date })
            if (avg != null) Text("De media, cada $avg días", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(bottom = 4.dp))
            l.take(12).forEach { log ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(dateText(log.date) + (if (log.note.isNotBlank()) " · ${log.note}" else ""), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                    IconAction(AllThisIcons.Close, "Borrar el registro del ${dateText(log.date)}") { vm.deleteLastTimeLog(log.id, i.id) }
                }
            }
        }
    }
}

@Composable
private fun LastTimeEditor(initial: LastTimeItem?, vm: PlannerViewModel, onDone: () -> Unit) {
    var title by rememberSaveable { mutableStateOf(initial?.title ?: "") }
    var category by rememberSaveable { mutableStateOf(initial?.category ?: "") }
    var repeats by rememberSaveable { mutableStateOf(initial?.every != null) }
    var amount by rememberSaveable { mutableStateOf((initial?.every?.amount ?: 3).toString()) }
    var unit by rememberSaveable { mutableStateOf(initial?.every?.unit ?: PeriodUnit.MONTHS) }
    var notify by rememberSaveable { mutableStateOf(initial?.notify ?: false) }
    var note by rememberSaveable { mutableStateOf(initial?.note ?: "") }
    val ask = rememberNotificationAsk()
    val n = amount.toIntOrNull()?.takeIf { it in 1..999 }
    val every = if (repeats && n != null) Every(n, unit) else null
    val amountError = repeats && n == null

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            FormSection("Actividad") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(title, { title = it }, "Qué haces", placeholder = "Cambiar el filtro del agua", isError = title.isBlank(),
                        supporting = if (title.isBlank()) "Obligatorio" else null)
                    AllThisTextField(category, { category = it }, "Categoría", placeholder = "Casa, coche, salud…")
                    AllThisTextField(note, { note = it }, "Nota", singleLine = false, minLines = 2)
                }
            }
        }
        item {
            FormSection("Cada cuánto") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SwitchRow("Se repite", repeats, { repeats = it }, subtitle = "Para saber cuándo vuelve a tocar")
                    if (repeats) {
                        AllThisTextField(amount, { amount = it.filter { c -> c.isDigit() }.take(3) }, "Cada", number = true, isError = amountError,
                            supporting = if (amountError) "Escribe un número del 1 al 999" else null)
                        ChoiceChips(PeriodUnit.entries, unit, { it.many }, { unit = it })
                        SwitchRow("Avisarme cuando toque", notify, { v -> notify = v; if (v) ask() }, subtitle = "A las 10:00 del día que toca")
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SubtleButton("Cancelar", onDone)
                PrimaryButton("Guardar", {
                    val base = initial ?: LastTimeItem(title = "")
                    vm.saveLastTime(base.copy(title = title.trim(), category = category.trim(), every = every, notify = notify && every != null, note = note.trim()), onDone)
                }, Modifier.weight(1f), enabled = title.isNotBlank() && !amountError)
            }
        }
    }
}
