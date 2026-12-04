package com.allthis.feature.planner

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.data.model.Errand
import com.allthis.core.designsystem.capsule.HorizontalCapsule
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
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalette
import com.allthis.core.designsystem.theme.EventPalettes
import com.allthis.core.organize.Deadlines
import com.allthis.core.organize.ErrandPriority
import com.allthis.core.organize.ErrandStatus
import com.allthis.core.organize.Errands
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

internal fun errandColors(s: ErrandStatus): Pair<Color, Color> = when (s) {
    ErrandStatus.PENDING -> AllThisColors.SurfaceSubtle to AllThisColors.InkSoft
    ErrandStatus.PREPARING -> AllThisColors.LavenderContainer to AllThisColors.Lavender
    ErrandStatus.SUBMITTED, ErrandStatus.WAITING, ErrandStatus.IN_PROGRESS -> AllThisColors.BlueContainer to AllThisColors.Blue
    ErrandStatus.RESOLVED -> AllThisColors.SageContainer to AllThisColors.SageDeep
    ErrandStatus.CANCELLED -> AllThisColors.SurfaceSubtle to AllThisColors.InkMuted
}

private fun errandPalette(s: ErrandStatus): EventPalette = when (s) {
    ErrandStatus.RESOLVED -> EventPalettes.Sage
    ErrandStatus.PREPARING -> EventPalettes.Lavender
    ErrandStatus.CANCELLED, ErrandStatus.PENDING -> EventPalettes.Peach
    else -> EventPalettes.Blue
}

/** NODE-GES · Gestiones pendientes: trámites con estado, plazos, próxima acción y aviso si no responden. */
@Composable
fun ErrandsScreen(onBack: () -> Unit, vm: PlannerViewModel = viewModel { PlannerViewModel() }) {
    var editing by remember { mutableStateOf<Errand?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    val message by vm.message.collectAsStateWithLifecycle()
    BackHandler(enabled = creating || editing != null) { creating = false; editing = null }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        if (creating || editing != null) {
            ScreenTopBar(if (editing == null) "Nueva gestión" else "Editar gestión", { creating = false; editing = null }, icon = AllThisIcons.Receipt)
            ErrandEditor(editing, vm, onDone = { creating = false; editing = null })
        } else {
            ScreenTopBar("Gestiones pendientes", onBack, icon = AllThisIcons.Receipt)
            MessagePill(vm.message, message)
            ErrandList(vm, add = { creating = true }, edit = { editing = it })
        }
    }
}

@Composable
private fun ErrandList(vm: PlannerViewModel, add: () -> Unit, edit: (Errand) -> Unit) {
    val errands by vm.errands.collectAsStateWithLifecycle()
    val today = remember { vm.today() }
    val list = errands.orEmpty()
    val open = list.filter { it.status.open }
    val closed = list.filter { !it.status.open }
    var toDelete by remember { mutableStateOf<Errand?>(null) }
    var logFor by remember { mutableStateOf<Errand?>(null) }
    var showClosed by rememberSaveable { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PrimaryButton("Añadir gestión", add, Modifier.fillMaxWidth(), icon = AllThisIcons.Add) }
        if (errands != null && list.isEmpty()) item {
            EmptyState(AllThisIcons.Receipt, "Sin gestiones",
                "Apunta trámites con el ayuntamiento, el banco, el seguro o la Seguridad Social: en qué punto están, el plazo, la próxima acción y cuándo reclamar.")
        }
        if (open.isNotEmpty()) {
            item { SectionTitle("En marcha · ${open.size}") }
            items(open, key = { it.id }) { e -> ErrandCard(e, today, vm, { edit(e) }, { logFor = e }, { toDelete = e }) }
        }
        if (closed.isNotEmpty()) {
            item { SubtleButton(if (showClosed) "Ocultar cerradas" else "Resueltas y canceladas · ${closed.size}", { showClosed = !showClosed }, icon = AllThisIcons.Archive) }
            if (showClosed) items(closed, key = { "c-${it.id}" }) { e -> ErrandCard(e, today, vm, { edit(e) }, { logFor = e }, { toDelete = e }) }
        }
        item { NoteCard("AllThis no se conecta con ningún organismo: el estado lo cambias tú. Te avisamos 3 días antes del plazo, el día de la próxima acción y cuando pasan los días sin respuesta que indiques.") }
    }

    logFor?.let { e ->
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { logFor = null },
            title = { Text("Anotar en «${e.title}»") },
            text = { AllThisTextField(text, { text = it }, "Qué ha pasado", singleLine = false, minLines = 2, placeholder = "He llamado; dicen que en 15 días") },
            confirmButton = { TextButton({ vm.addErrandLog(e.id, text); logFor = null }, enabled = text.isNotBlank()) { Text("Anotar") } },
            dismissButton = { TextButton({ logFor = null }) { Text("Cancelar") } },
        )
    }
    toDelete?.let { e ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("¿Eliminar «${e.title}»?") },
            text = { Text("Se borran la gestión, su historial y sus avisos. Los documentos enlazados no se tocan.") },
            confirmButton = { TextButton({ vm.deleteErrand(e.id); toDelete = null }) { Text("Eliminar", color = AllThisColors.Danger) } },
            dismissButton = { TextButton({ toDelete = null }) { Text("Cancelar") } },
        )
    }
}

private val logTime = SimpleDateFormat("d/M HH:mm", Locale.forLanguageTag("es-ES"))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ErrandCard(e: Errand, today: LocalDate, vm: PlannerViewModel, edit: () -> Unit, addLog: () -> Unit, delete: () -> Unit) {
    val (bg, fg) = errandColors(e.status)
    var statusMenu by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }
    AllThisCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(AllThisIcons.Receipt, bg, fg, size = 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(e.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                val sub = listOfNotNull(e.organism.ifBlank { null }, e.fileNumber.ifBlank { null }?.let { "Exp. $it" }, if (e.isDemo) "Ejemplo" else null).joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
        }
        Spacer(Modifier.size(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics { contentDescription = "Avance: ${e.status.label}" }) {
            HorizontalCapsule(e.progress, errandPalette(e.status), Modifier.weight(1f).height(12.dp))
            Spacer(Modifier.width(8.dp))
            Text("${(e.progress * 100).toInt()} %", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
        }
        Spacer(Modifier.size(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(e.status.label, container = bg, content = fg)
            if (e.priority == ErrandPriority.HIGH) Pill("Prioridad alta", container = AllThisColors.PeachContainer, content = AllThisColors.Peach, icon = AllThisIcons.Warning)
            Errands.deadline(e.deadline, e.status, today)?.let { d ->
                val (dbg, dfg) = deadlineColors(d.state)
                Pill("Plazo: ${Deadlines.describe(d)}", container = dbg, content = dfg, icon = AllThisIcons.Expiry)
            }
            e.noResponseDate?.let { d ->
                if (!d.isAfter(today)) Pill("Sin respuesta desde el ${dayMonth(e.waitingSince ?: d)}", container = AllThisColors.YellowContainer, content = AllThisColors.Yellow, icon = AllThisIcons.Bell)
                else Pill("Reclamar el ${dayMonth(d)} si no responden", icon = AllThisIcons.Bell)
            }
        }
        if (e.nextAction.isNotBlank() && e.status.open) {
            Text("Próxima acción: ${e.nextAction}" + (e.nextActionDate?.let { " (${dayMonth(it)})" } ?: ""), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink,
                modifier = Modifier.padding(top = 8.dp))
        }
        if (e.contact.isNotBlank()) Text("Contacto: ${e.contact}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
        if (e.note.isNotBlank()) Text(e.note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.size(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Box {
                SubtleButton("Estado", { statusMenu = true }, icon = AllThisIcons.Tune)
                DropdownMenu(statusMenu, { statusMenu = false }) {
                    ErrandStatus.entries.forEach { s ->
                        DropdownMenuItem(
                            text = { Text(s.label, fontWeight = if (s == e.status) FontWeight.SemiBold else FontWeight.Normal) },
                            onClick = { statusMenu = false; if (s != e.status) vm.setErrandStatus(e.id, s) },
                            leadingIcon = if (s == e.status) { { Icon(AllThisIcons.Check, null, tint = AllThisColors.SageDeep) } } else null,
                        )
                    }
                }
            }
            SubtleButton("Anotar", addLog, icon = AllThisIcons.Note)
            SubtleButton(if (history) "Ocultar historial" else "Historial", { history = !history }, icon = AllThisIcons.History)
            Spacer(Modifier.weight(1f))
            IconAction(AllThisIcons.Edit, "Editar ${e.title}", edit)
            IconAction(AllThisIcons.Delete, "Eliminar ${e.title}", delete)
        }
        if (history) {
            val logs by remember(e.id) { vm.errandLogs(e.id) }.collectAsState(initial = emptyList())
            logs.take(20).forEach { l ->
                Text("${logTime.format(Date(l.at))} · ${l.text}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    }
}

@Composable
private fun ErrandEditor(initial: Errand?, vm: PlannerViewModel, onDone: () -> Unit) {
    val today = remember { vm.today() }
    var e by remember { mutableStateOf(initial ?: Errand(title = "")) }
    var days by rememberSaveable { mutableStateOf(initial?.responseDays?.toString() ?: "") }
    val ask = rememberNotificationAsk()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            FormSection("Gestión") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(e.title, { e = e.copy(title = it) }, "Qué gestión es", placeholder = "Renovar el DNI", isError = e.title.isBlank(),
                        supporting = if (e.title.isBlank()) "Obligatorio" else null)
                    AllThisTextField(e.organism, { e = e.copy(organism = it) }, "Organismo o empresa", placeholder = "Ayuntamiento, banco, seguro…")
                    AllThisTextField(e.fileNumber, { e = e.copy(fileNumber = it) }, "Nº de expediente o referencia")
                    AllThisTextField(e.contact, { e = e.copy(contact = it) }, "Contacto", placeholder = "Persona, teléfono o correo")
                }
            }
        }
        item { FormSection("Estado") { ChoiceChips(ErrandStatus.entries, e.status, { it.label }, { e = e.copy(status = it) }) } }
        item { FormSection("Prioridad") { ChoiceChips(ErrandPriority.entries, e.priority, { it.label }, { e = e.copy(priority = it) }) } }
        item {
            FormSection("Plazos y próxima acción") {
                Column {
                    OptionalDate("Plazo límite", e.deadline, today) { e = e.copy(deadline = it) }
                    AllThisTextField(e.nextAction, { e = e.copy(nextAction = it) }, "Próxima acción", placeholder = "Llevar el justificante")
                    OptionalDate("Día de la próxima acción", e.nextActionDate, today) { e = e.copy(nextActionDate = it) }
                    AllThisTextField(days, { days = it.filter { c -> c.isDigit() }.take(3) }, "Avisarme si no responden en (días)", number = true,
                        supporting = "Cuenta desde que la presentas o pasa a «Esperando respuesta»")
                }
            }
        }
        item { FormSection("Notas") { AllThisTextField(e.note, { e = e.copy(note = it) }, "Nota", singleLine = false, minLines = 2) } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SubtleButton("Cancelar", onDone)
                PrimaryButton("Guardar", {
                    val out = e.copy(title = e.title.trim(), responseDays = days.toIntOrNull()?.takeIf { it > 0 })
                    if (out.deadline != null || out.nextActionDate != null || out.responseDays != null) ask()
                    vm.saveErrand(out, onDone)
                }, Modifier.weight(1f), enabled = e.title.isNotBlank())
            }
        }
    }
}
