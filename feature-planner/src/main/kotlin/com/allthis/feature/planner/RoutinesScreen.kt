package com.allthis.feature.planner

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.data.model.Routine
import com.allthis.core.data.model.RoutineRun
import com.allthis.core.data.model.RoutineStep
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
import com.allthis.core.designsystem.component.TimePill
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import com.allthis.core.organize.RoutineKind
import com.allthis.core.organize.Routines
import java.time.DayOfWeek

/** Opciones de insistencia del aviso de una rutina (minutos; null = un solo aviso). */
internal val ROUTINE_NAG: List<Pair<Int?, String>> = listOf(null to "Una vez", 5 to "Cada 5 min", 15 to "Cada 15 min", 60 to "Cada hora")

/** NODE-RUT · Rutinas: mañana, noche, trabajo, limpieza, estudio, deporte o propias, con sus pasos de cada día. */
@Composable
fun RoutinesScreen(onBack: () -> Unit, vm: PlannerViewModel = viewModel { PlannerViewModel() }) {
    var editing by remember { mutableStateOf<Routine?>(null) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    val message by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.loadStreaks() }
    BackHandler(enabled = choosing || editing != null) { choosing = false; editing = null }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        when {
            editing != null -> {
                ScreenTopBar(if (editing!!.id == 0L) "Nueva rutina" else "Editar rutina", { editing = null }, icon = AllThisIcons.Repeat)
                RoutineEditor(editing!!, vm, onDone = { editing = null })
            }
            choosing -> {
                ScreenTopBar("Elige una rutina", { choosing = false }, icon = AllThisIcons.Repeat)
                KindChooser { k ->
                    choosing = false
                    editing = Routine(name = if (k == RoutineKind.CUSTOM) "" else "Rutina de ${k.label.lowercase()}", kind = k, days = k.defaultDays, minute = k.defaultMinute,
                        steps = k.steps.mapIndexed { i, s -> RoutineStep(title = s, sortOrder = i) })
                }
            }
            else -> {
                ScreenTopBar("Rutinas", onBack, icon = AllThisIcons.Repeat)
                MessagePill(vm.message, message)
                RoutineList(vm, add = { choosing = true }, edit = { editing = it })
            }
        }
    }
}

@Composable
private fun KindChooser(onPick: (RoutineKind) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(RoutineKind.entries.toList(), key = { it.name }) { k ->
            AllThisCard(Modifier.fillMaxWidth(), onClick = { onPick(k) }) {
                Text(k.label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                Text(
                    if (k == RoutineKind.CUSTOM) "Empieza en blanco" else "${timeText(k.defaultMinute)} · ${Routines.label(k.defaultDays)} · " + k.steps.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                )
            }
        }
    }
}

@Composable
private fun RoutineList(vm: PlannerViewModel, add: () -> Unit, edit: (Routine) -> Unit) {
    val routines by vm.routines.collectAsStateWithLifecycle()
    val runs by vm.runs.collectAsStateWithLifecycle()
    val streaks by vm.streaks.collectAsStateWithLifecycle()
    val today = remember { vm.today() }
    val list = routines.orEmpty()
    val todays = list.filter { it.active && Routines.isDue(it.days, today) }.sortedBy { it.minute }
    val others = list.filter { it !in todays }.sortedBy { it.minute }
    var toDelete by remember { mutableStateOf<Routine?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PrimaryButton("Añadir rutina", add, Modifier.fillMaxWidth(), icon = AllThisIcons.Add) }
        if (routines != null && list.isEmpty()) item {
            EmptyState(AllThisIcons.Repeat, "Sin rutinas", "Crea una rutina de mañana, de noche, de limpieza o la tuya propia y marca sus pasos cada día.")
        }
        if (todays.isNotEmpty()) {
            item { SectionTitle("Hoy · ${todays.size}") }
            items(todays, key = { it.id }) { r -> TodayRoutineCard(r, runs[r.id], streaks[r.id] ?: 0, vm, { edit(r) }) }
        }
        if (others.isNotEmpty()) {
            item { SectionTitle("Otros días y en pausa") }
            items(others, key = { "o-${it.id}" }) { r ->
                AllThisCard(Modifier.fillMaxWidth()) {
                    RoutineHeader(r)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (r.active) "Activa" else "En pausa", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
                        SubtleButton(if (r.active) "Pausar" else "Activar", { vm.setRoutineActive(r, !r.active) }, icon = if (r.active) AllThisIcons.Snooze else AllThisIcons.Check)
                        IconAction(AllThisIcons.Edit, "Editar ${r.name}") { edit(r) }
                        IconAction(AllThisIcons.Delete, "Eliminar ${r.name}") { toDelete = r }
                    }
                }
            }
        }
        item { NoteCard("Al marcar todos los pasos, la rutina de hoy queda hecha y se programa la siguiente. «Hecho» en el aviso también la completa. Si eliges insistir, no avisa en tus horas de descanso.") }
    }

    toDelete?.let { r ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("¿Eliminar «${r.name}»?") },
            text = { Text("Se borran la rutina, sus pasos, su historial y su aviso.") },
            confirmButton = { TextButton({ vm.deleteRoutine(r.id); toDelete = null }) { Text("Eliminar", color = AllThisColors.Danger) } },
            dismissButton = { TextButton({ toDelete = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun RoutineHeader(r: Routine) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconBadge(AllThisIcons.Repeat, AllThisColors.SageContainer, AllThisColors.SageDeep, size = 42.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(r.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
            val sub = listOfNotNull(r.timeText, Routines.label(r.days), if (r.notify) (ROUTINE_NAG.firstOrNull { it.first == r.persistMinutes }?.second ?: "Con aviso") else "Sin aviso",
                if (r.isDemo) "Ejemplo" else null).joinToString(" · ")
            Text(sub, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodayRoutineCard(r: Routine, run: RoutineRun?, streak: Int, vm: PlannerViewModel, edit: () -> Unit) {
    val done = run?.completedAt != null
    val doneSteps = run?.doneSteps.orEmpty()
    val progress = when {
        done -> 1f
        r.steps.isEmpty() -> 0f
        else -> r.steps.count { it.id in doneSteps }.toFloat() / r.steps.size
    }
    AllThisCard(Modifier.fillMaxWidth()) {
        RoutineHeader(r)
        Spacer(Modifier.size(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics { contentDescription = if (done) "Rutina de hoy hecha" else "Avance de hoy ${(progress * 100).toInt()} %" }) {
            HorizontalCapsule(progress, EventPalettes.Sage, Modifier.weight(1f).height(12.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (done) "Hecha" else "${(progress * 100).toInt()} %", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
        }
        Spacer(Modifier.size(8.dp))
        r.steps.forEach { s ->
            val checked = done || s.id in doneSteps
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .semantics { role = Role.Checkbox; stateDescription = if (checked) "Hecho" else "Pendiente" }
                    .pressable(enabled = !done) { vm.toggleStep(r.id, s.id) }.padding(vertical = 8.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(24.dp).clip(CircleShape).background(if (checked) AllThisColors.Sage else AllThisColors.Surface)
                        .border(1.5.dp, if (checked) AllThisColors.Sage else AllThisColors.Outline, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { if (checked) Icon(AllThisIcons.Check, null, tint = AllThisColors.Surface, modifier = Modifier.size(16.dp)) }
                Spacer(Modifier.width(12.dp))
                Text(s.title, style = MaterialTheme.typography.bodyLarge, color = if (checked) AllThisColors.InkSoft else AllThisColors.Ink,
                    textDecoration = if (checked) TextDecoration.LineThrough else null)
            }
        }
        Spacer(Modifier.size(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            if (!done) SubtleButton(if (r.steps.isEmpty()) "Hecha hoy" else "Completar todo", { vm.completeRoutine(r.id) }, icon = AllThisIcons.Check)
            Pill(if (streak == 1) "1 día de los últimos 7" else "$streak días de los últimos 7", icon = AllThisIcons.Star)
            Spacer(Modifier.weight(1f))
            IconAction(AllThisIcons.Edit, "Editar ${r.name}", edit)
        }
    }
}

private val DAY_LETTERS = listOf("L", "M", "X", "J", "V", "S", "D")
private val DAY_NAMES = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoutineEditor(initial: Routine, vm: PlannerViewModel, onDone: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var days by rememberSaveable { mutableStateOf(initial.days) }
    var minute by rememberSaveable { mutableStateOf(initial.minute) }
    var notify by rememberSaveable { mutableStateOf(initial.notify) }
    var nag by remember { mutableStateOf(initial.persistMinutes) }
    val steps = remember { mutableStateListOf<RoutineStep>().apply { addAll(initial.steps) } }
    var newStep by rememberSaveable { mutableStateOf("") }
    val ask = rememberNotificationAsk()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            FormSection("Rutina") {
                AllThisTextField(name, { name = it }, "Nombre", placeholder = "Rutina de mañana", isError = name.isBlank(), supporting = if (name.isBlank()) "Obligatorio" else null)
            }
        }
        item {
            FormSection("Cuándo") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        DayOfWeek.entries.forEachIndexed { i, d ->
                            val on = Routines.has(days, d)
                            Box(
                                Modifier.size(44.dp).clip(CircleShape).background(if (on) AllThisColors.SageContainer else AllThisColors.Surface)
                                    .border(1.dp, if (on) AllThisColors.Sage else AllThisColors.Outline, CircleShape)
                                    .semantics { role = Role.Checkbox; selected = on; contentDescription = DAY_NAMES[i] }
                                    .pressable { days = days xor (1 shl i) },
                                contentAlignment = Alignment.Center,
                            ) { Text(DAY_LETTERS[i], fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, color = if (on) AllThisColors.SageDeep else AllThisColors.InkSoft) }
                        }
                    }
                    Text(Routines.label(days), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Hora", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted, modifier = Modifier.weight(1f))
                        TimePill(minute, { minute = it }, title = "Hora de la rutina")
                    }
                }
            }
        }
        item {
            FormSection("Pasos") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    steps.forEachIndexed { i, s ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { AllThisTextField(s.title, { t -> steps[i] = s.copy(title = t) }, "Paso ${i + 1}") }
                            IconAction(AllThisIcons.Close, "Quitar el paso ${i + 1}") { steps.removeAt(i) }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { AllThisTextField(newStep, { newStep = it }, "Nuevo paso", placeholder = "Beber agua") }
                        IconAction(AllThisIcons.Add, "Añadir paso") { if (newStep.isNotBlank()) { steps.add(RoutineStep(title = newStep.trim(), sortOrder = steps.size)); newStep = "" } }
                    }
                }
            }
        }
        item {
            FormSection("Aviso") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SwitchRow("Avisarme", notify, { v -> notify = v; if (v) ask() }, subtitle = "A la hora de la rutina, los días elegidos")
                    if (notify) {
                        Text("Si no la completas", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                        ChoiceChips(ROUTINE_NAG.map { it.first }, nag, { m -> ROUTINE_NAG.first { it.first == m }.second }, { nag = it })
                        if (nag != null) Text("Insiste como mucho 6 veces y nunca en tus horas de descanso.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SubtleButton("Cancelar", onDone)
                PrimaryButton("Guardar", {
                    val all = steps.toList() + if (newStep.isNotBlank()) listOf(RoutineStep(title = newStep.trim())) else emptyList()
                    vm.saveRoutine(initial.copy(name = name.trim(), days = days, minute = minute, notify = notify, persistMinutes = if (notify) nag else null,
                        steps = all.filter { it.title.isNotBlank() }.mapIndexed { i, s -> s.copy(sortOrder = i) }), onDone)
                }, Modifier.weight(1f), enabled = name.isNotBlank() && days and Routines.EVERY_DAY != 0)
            }
        }
    }
}
