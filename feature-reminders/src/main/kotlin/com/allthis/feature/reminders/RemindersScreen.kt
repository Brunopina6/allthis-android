@file:OptIn(ExperimentalMaterial3Api::class)

package com.allthis.feature.reminders

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.common.time.DateText
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.model.TaskKind
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.component.rememberNow
import com.allthis.core.designsystem.component.softShadow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

class RemindersViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    val tasks = data.tasks.observeTasks().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun toggle(id: Long, done: Boolean) = viewModelScope.launch { data.tasks.setDone(id, done) }
    fun save(t: TaskItem) = viewModelScope.launch { data.tasks.save(t) }
    fun delete(id: Long) = viewModelScope.launch { data.tasks.delete(id) }
}

private val priorities = listOf(0 to "Normal", 1 to "Alta", 2 to "Urgente")

@Composable
fun RemindersScreen(
    onBack: (() -> Unit)?,
    startCreating: Boolean = false,
    vm: RemindersViewModel = viewModel { RemindersViewModel() },
) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val now by rememberNow(60_000)
    var editing by remember { mutableStateOf<TaskItem?>(null) }
    LaunchedEffect(startCreating) { if (startCreating) editing = TaskItem(title = "") }
    val zone = ZoneId.systemDefault()
    val today = DateText.local(now, zone).toLocalDate()
    val all = tasks.orEmpty()
    val pending = all.filter { !it.done }
    val sections = listOf(
        "Vencidas" to pending.filter { t -> t.dueAt?.let { DateText.local(it, zone).toLocalDate() < today } == true },
        "Hoy" to pending.filter { t -> t.dueAt?.let { DateText.local(it, zone).toLocalDate() == today } == true },
        "Próximas" to pending.filter { t -> t.dueAt?.let { DateText.local(it, zone).toLocalDate() > today } == true },
        "Sin fecha" to pending.filter { it.dueAt == null },
        "Completadas" to all.filter { it.done }.sortedByDescending { it.doneAt }.take(50),
    )
    Box(Modifier.fillMaxSize().background(AllThisColors.Background)) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 140.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { ScreenTopBar("Recordatorios", onBack, icon = AllThisIcons.Reminders) }
            if (tasks != null && all.isEmpty()) item {
                EmptyState(AllThisIcons.Reminders, "Sin tareas ni recordatorios", "Añade lo que tengas pendiente y te avisaremos a la hora indicada.", Modifier.fillMaxWidth())
            }
            sections.filter { it.second.isNotEmpty() }.forEach { (title, list) ->
                item(key = title) {
                    AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
                        Text("$title · ${list.size}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = if (title == "Vencidas") AllThisColors.Danger else AllThisColors.InkMuted, modifier = Modifier.padding(start = 6.dp, bottom = 4.dp))
                        list.forEach { t -> TaskLine(t, zone, today, onToggle = { vm.toggle(t.id, !t.done) }, onOpen = { editing = t }) }
                    }
                }
            }
        }
        Box(
            Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 110.dp).size(58.dp).softShadow(12.dp, CircleShape).clip(CircleShape)
                .background(Brush.verticalGradient(listOf(AllThisColors.Sage, AllThisColors.SageDark))).pressable { editing = TaskItem(title = "") },
            contentAlignment = Alignment.Center,
        ) { Icon(AllThisIcons.Add, "Nueva tarea", tint = AllThisColors.OnAccent, modifier = Modifier.size(28.dp)) }
    }
    editing?.let { t ->
        TaskEditorSheet(t, onDismiss = { editing = null }, onSave = { vm.save(it); editing = null }, onDelete = if (t.id != 0L) ({ vm.delete(t.id); editing = null }) else null)
    }
}

@Composable
private fun TaskLine(t: TaskItem, zone: ZoneId, today: LocalDate, onToggle: () -> Unit, onOpen: () -> Unit) {
    val bg by animateColorAsState(if (t.done) AllThisColors.SageContainer else Color.Transparent, label = "bg")
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg).pressable(onClick = onOpen).padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (t.kind == TaskKind.TASK) {
            val shape = RoundedCornerShape(6.dp)
            Box(
                Modifier.size(26.dp).clip(shape).background(if (t.done) AllThisColors.Sage else AllThisColors.Surface).border(1.6.dp, if (t.done) AllThisColors.Sage else AllThisColors.OutlineStrong, shape).pressable(onClick = onToggle),
                contentAlignment = Alignment.Center,
            ) { if (t.done) Icon(AllThisIcons.Check, "Completada", tint = AllThisColors.OnAccent, modifier = Modifier.size(18.dp)) }
        } else {
            Box(Modifier.size(26.dp).clip(CircleShape).pressable(onClick = onToggle), contentAlignment = Alignment.Center) {
                Icon(if (t.done) AllThisIcons.Check else AllThisIcons.Bell, if (t.done) "Hecho. Tocar para reabrir" else "Marcar como hecho", tint = if (t.done) AllThisColors.Sage else AllThisColors.Bell)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (t.done) TextDecoration.LineThrough else null), color = if (t.done) AllThisColors.InkMuted else AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val due = t.dueAt?.let { DateText.local(it, zone) }
            val meta = listOfNotNull(
                due?.let { if (it.toLocalDate() == today) "Hoy" else DateText.shortDay(it.toLocalDate()) },
                due?.takeIf { t.hasTime }?.let { DateText.time(it) },
                if (t.notify && !t.done) (if (t.persistent && !t.nagPaused) "insiste" else "con aviso") else null,
                t.placeTrigger?.takeIf { t.placeId != null && !t.done }?.let { "${it.label.lowercase()} de un lugar" },
            ).joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
        if (t.priority > 0) Text(priorities[t.priority].second, style = MaterialTheme.typography.labelSmall, color = if (t.priority == 2) AllThisColors.Danger else AllThisColors.Peach)
    }
}

/** Insistencia de un recordatorio (minutos; null = un solo aviso). */
private val NAG_OPTIONS: List<Pair<Int?, String>> = listOf(null to "No", 5 to "Cada 5 min", 15 to "Cada 15 min", 60 to "Cada hora", 1440 to "Cada día")

@Composable
fun TaskEditorSheet(initial: TaskItem, onDismiss: () -> Unit, onSave: (TaskItem) -> Unit, onDelete: (() -> Unit)?) {
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val initDue = initial.dueAt?.let { DateText.local(it, zone) }
    var title by remember { mutableStateOf(initial.title) }
    var notes by remember { mutableStateOf(initial.notes) }
    var kind by remember { mutableStateOf(initial.kind) }
    var date by remember { mutableStateOf(initDue?.toLocalDate() ?: if (initial.id == 0L) LocalDate.now() else null) }
    var time by remember { mutableStateOf(initDue?.toLocalTime()?.takeIf { initial.hasTime }) }
    var notify by remember { mutableStateOf(initial.notify || initial.id == 0L) }
    var priority by remember { mutableStateOf(initial.priority) }
    var nag by remember { mutableStateOf(initial.nagMinutes) }
    var nagPaused by remember { mutableStateOf(initial.nagPaused) }
    var placeId by remember { mutableStateOf(initial.placeId) }
    var trigger by remember { mutableStateOf(initial.placeTrigger ?: com.allthis.core.data.model.PlaceTrigger.ARRIVE) }
    val places by remember { runCatching { AllThisData.get.places.observePlaces() }.getOrDefault(kotlinx.coroutines.flow.flowOf(emptyList())) }.collectAsStateWithLifecycle(emptyList())
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun build(): TaskItem? {
        if (title.isBlank()) { error = "Escribe un título"; return null }
        val due = date?.let { d -> LocalDateTime.of(d, time ?: LocalTime.of(9, 0)).atZone(zone).toInstant().toEpochMilli() }
        return initial.copy(title = title.trim(), notes = notes.trim(), kind = kind, dueAt = due, hasTime = time != null, notify = notify && date != null, priority = priority,
            nagMinutes = if (notify && date != null) nag else null, nagPaused = nag != null && nagPaused,
            placeId = placeId, placeTrigger = placeId?.let { trigger }, placeFiredAt = if (placeId != initial.placeId || trigger != initial.placeTrigger) null else initial.placeFiredAt)
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = AllThisColors.Background) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (initial.id == 0L) "Nueva tarea o recordatorio" else "Editar", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
            ChoiceChips(TaskKind.entries.toList(), kind, { if (it == TaskKind.TASK) "Tarea" else "Recordatorio" }, { kind = it })
            AllThisTextField(title, { title = it; error = null }, "Título", placeholder = "Ej.: Llamar al taller")
            AllThisTextField(notes, { notes = it }, "Notas (opcional)", singleLine = false, minLines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SubtleButton(date?.let { DateText.shortDay(it) } ?: "Sin fecha", { pickDate = true }, icon = AllThisIcons.CalendarToday)
                SubtleButton(time?.let { "%02d:%02d".format(it.hour, it.minute) } ?: "Sin hora", { pickTime = true }, icon = AllThisIcons.Alarm)
                if (date != null) SubtleButton("Quitar fecha", { date = null; time = null }, color = AllThisColors.InkMuted)
            }
            ChoiceChips(priorities.map { it.first }, priority, { p -> priorities.first { it.first == p }.second }, { priority = it })
            SwitchRow("Avisarme", notify && date != null, { v ->
                notify = v
                if (v && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }, enabled = date != null, subtitle = if (date == null) "Elige una fecha para poder avisarte" else "Notificación a la hora indicada (09:00 si no hay hora)")
            if (notify && date != null) {
                Text("Insistir hasta completar", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                ChoiceChips(NAG_OPTIONS.map { it.first }, nag, { m -> NAG_OPTIONS.first { it.first == m }.second }, { nag = it })
                if (nag != null) {
                    Text("Repite el aviso hasta que pulses «Hecho» (como mucho ${initial.nagMax} veces) y nunca en tus horas de descanso. Cerrar la notificación no la completa.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    if (initial.id != 0L) SwitchRow("Dejar de insistir por ahora", nagPaused, { nagPaused = it }, subtitle = "Sigue avisando a su hora, pero sin repetir")
                }
            }
            if (places.isNotEmpty() || placeId != null) {
                Text("Avisarme por ubicación", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                ChoiceChips(listOf<Long?>(null) + places.map { it.id }, placeId, { id -> places.firstOrNull { it.id == id }?.name ?: "No" }, { placeId = it })
                if (placeId != null) {
                    ChoiceChips(com.allthis.core.data.model.PlaceTrigger.entries.toList(), trigger, { it.label }, { trigger = it })
                    Text("Necesita ubicación «todo el tiempo» (Ajustes › Lugares). Avisa como mucho una vez por hora.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
            error?.let { Text(it, color = AllThisColors.Danger) }
            PrimaryButton("Guardar", {
                build()?.let { t ->
                    // «Avisarme» viene activado en las tareas nuevas: sin esto nunca se pedía el permiso y el aviso no se veía (visto en el Redmi).
                    if (t.notify && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    onSave(t)
                }
            }, Modifier.fillMaxWidth(), icon = AllThisIcons.Check)
            if (onDelete != null) SubtleButton("Eliminar", onDelete, color = AllThisColors.Danger, icon = AllThisIcons.Delete)
            Spacer(Modifier.height(8.dp))
        }
    }
    if (pickDate) {
        val st = rememberDatePickerState(initialSelectedDateMillis = (date ?: LocalDate.now()).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = { TextButton({ st.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }; pickDate = false }) { Text("Aceptar") } },
            dismissButton = { TextButton({ pickDate = false }) { Text("Cancelar") } },
        ) { DatePicker(st) }
    }
    if (pickTime) {
        val t = time ?: LocalTime.of(9, 0)
        val st = rememberTimePickerState(t.hour, t.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { pickTime = false },
            confirmButton = { TextButton({ time = LocalTime.of(st.hour, st.minute); if (date == null) date = LocalDate.now(); pickTime = false }) { Text("Aceptar") } },
            dismissButton = { TextButton({ time = null; pickTime = false }) { Text("Sin hora") } },
            text = { com.allthis.core.designsystem.component.AdaptiveTimePicker(st) },
        )
    }
}
