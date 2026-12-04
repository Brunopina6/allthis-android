package com.allthis.feature.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.common.time.DateText
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.EventStatus
import com.allthis.core.data.model.TaskItem
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.component.rememberNow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.icon.EventIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

sealed interface AgendaItem {
    val date: LocalDate
    data class Event(val event: CountdownEvent, override val date: LocalDate, val time: String) : AgendaItem
    data class Task(val task: TaskItem, override val date: LocalDate, val time: String?) : AgendaItem
}

enum class CalendarMode(val label: String) { MONTH("Mes"), WEEK("Semana"), DAY("Día"), AGENDA("Agenda") }

class CalendarViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    val source = combine(data.events.observeEvents(), data.tasks.observeTasks()) { e, t -> e to t }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList<CountdownEvent>() to emptyList())
    private val _message = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    fun consumeMessage() { _message.value = null }

    fun exportIcs(out: java.io.OutputStream?) = viewModelScope.launch {
        if (out == null) return@launch
        runCatching { withContext(Dispatchers.IO) { data.ics.export(out) } }
            .onSuccess { _message.value = if (it == 1) "1 elemento exportado" else "$it elementos exportados" }
            .onFailure { _message.value = "No se pudo exportar el calendario" }
    }

    fun importIcs(input: java.io.InputStream?) = viewModelScope.launch {
        if (input == null) return@launch
        runCatching { withContext(Dispatchers.IO) { input.use { data.ics.import(it) } } }
            .onSuccess { r ->
                _message.value = buildString {
                    append("Importados: ${r.events} eventos y ${r.tasks} tareas")
                    if (r.duplicates > 0) append(" · ${r.duplicates} ya existían")
                    if (r.skipped > 0) append(" · ${r.skipped} no válidos")
                }
            }
            .onFailure { _message.value = "No se pudo leer el archivo .ics" }
    }
}

/** Ocurrencias (incluidas futuras repeticiones) de cada acontecimiento dentro del rango. */
fun buildAgenda(events: List<CountdownEvent>, tasks: List<TaskItem>, from: LocalDate, to: LocalDate, zone: ZoneId): List<AgendaItem> {
    val out = mutableListOf<AgendaItem>()
    events.filter { it.status == EventStatus.ACTIVE }.forEach { e ->
        var idx = e.cycleIndex
        var guard = 0
        while (guard++ < 400) {
            val occ = e.recurrence.occurrenceInstant(e.anchor, idx, e.zone).atZone(zone).toLocalDateTime()
            if (occ.toLocalDate() > to) break
            if (occ.toLocalDate() >= from) out += AgendaItem.Event(e, occ.toLocalDate(), DateText.time(occ))
            if (!e.recurrence.isRecurring) break
            idx++
        }
    }
    tasks.forEach { t ->
        val d = t.dueAt?.let { DateText.local(it, zone) } ?: return@forEach
        if (d.toLocalDate() in from..to) out += AgendaItem.Task(t, d.toLocalDate(), if (t.hasTime) DateText.time(d) else null)
    }
    return out.sortedWith(compareBy({ it.date }, { (it as? AgendaItem.Event)?.time ?: (it as? AgendaItem.Task)?.time ?: "" }))
}

@Composable
fun CalendarScreen(onOpenEvent: (Long) -> Unit, onOpenTasks: () -> Unit, vm: CalendarViewModel = viewModel { CalendarViewModel() }) {
    val src by vm.source.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val now by rememberNow(60_000)
    val zone = ZoneId.systemDefault()
    val today = DateText.local(now, zone).toLocalDate()
    val context = LocalContext.current
    val snack = remember { SnackbarHostState() }
    var monthStr by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    var selectedStr by rememberSaveable { mutableStateOf(today.toString()) }
    var mode by rememberSaveable { mutableStateOf(CalendarMode.MONTH) }
    var menu by remember { mutableStateOf(false) }
    val month = YearMonth.parse(monthStr)
    val selected = LocalDate.parse(selectedStr)
    val weekStart = selected.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val items = remember(src, month, mode, today, selected) {
        when (mode) {
            CalendarMode.AGENDA -> buildAgenda(src.first, src.second, today, today.plusDays(90), zone)
            CalendarMode.MONTH -> buildAgenda(src.first, src.second, month.atDay(1), month.atEndOfMonth(), zone)
            CalendarMode.WEEK -> buildAgenda(src.first, src.second, weekStart, weekStart.plusDays(6), zone)
            CalendarMode.DAY -> buildAgenda(src.first, src.second, selected, selected, zone)
        }
    }
    val byDay = items.groupBy { it.date }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { uri -> uri?.let { vm.exportIcs(context.contentResolver.openOutputStream(it)) } }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.importIcs(context.contentResolver.openInputStream(it)) } }
    LaunchedEffect(message) { message?.let { snack.showSnackbar(it); vm.consumeMessage() } }
    fun select(d: LocalDate) { selectedStr = d.toString(); monthStr = YearMonth.from(d).toString() }

    Box(Modifier.fillMaxSize().background(AllThisColors.Background)) {
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            ScreenTopBar("Calendario", null, icon = AllThisIcons.Calendar) {
                if (selected != today || YearMonth.from(today) != month) Pill("Hoy", Modifier.pressable { select(today) }, AllThisColors.SageContainer, AllThisColors.SageDeep)
                Box {
                    Icon(AllThisIcons.More, "Más opciones", tint = AllThisColors.InkSoft, modifier = Modifier.size(44.dp).clip(CircleShape).pressable { menu = true }.padding(10.dp))
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Exportar calendario (.ics)") }, { menu = false; exporter.launch("allthis-calendario.ics") }, leadingIcon = { Icon(AllThisIcons.Export, null) })
                        DropdownMenuItem({ Text("Importar .ics") }, { menu = false; importer.launch(arrayOf("text/calendar", "text/x-vcalendar", "application/octet-stream", "*/*")) }, leadingIcon = { Icon(AllThisIcons.Upload, null) })
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CalendarMode.entries.forEach { m ->
                    val sel = m == mode
                    val icon = when (m) { CalendarMode.MONTH -> AllThisIcons.Month; CalendarMode.WEEK -> AllThisIcons.Week; CalendarMode.DAY -> AllThisIcons.Day; CalendarMode.AGENDA -> AllThisIcons.Agenda }
                    // Sin icono en los no seleccionados para que los cuatro quepan sin desplazar.
                    Pill(m.label, Modifier.weight(1f, fill = false).pressable { mode = m }, if (sel) AllThisColors.SageContainer else AllThisColors.Surface, if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft, if (sel) icon else null)
                }
            }
        }
        when (mode) {
        CalendarMode.MONTH -> {
            item {
                AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
                    NavHeader(DateText.monthYear(month.year, month.monthValue), "Mes anterior", "Mes siguiente", { monthStr = month.minusMonths(1).toString() }, { monthStr = month.plusMonths(1).toString() })
                    Spacer(Modifier.height(8.dp))
                    Row { DateText.weekdayInitials.forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted, textAlign = androidx.compose.ui.text.style.TextAlign.Center) } }
                    Spacer(Modifier.height(4.dp))
                    val first = month.atDay(1)
                    val lead = first.dayOfWeek.value - 1
                    val cells = lead + month.lengthOfMonth()
                    (0 until (cells + 6) / 7).forEach { w ->
                        Row {
                            (0..6).forEach { c ->
                                val dayNum = w * 7 + c - lead + 1
                                if (dayNum < 1 || dayNum > month.lengthOfMonth()) Spacer(Modifier.weight(1f).aspectRatio(1f))
                                else {
                                    val d = month.atDay(dayNum)
                                    DayCell(d, d == today, d == selected, byDay[d].orEmpty(), Modifier.weight(1f)) { selectedStr = d.toString() }
                                }
                            }
                        }
                    }
                }
            }
            item {
                Text(DateText.weekdayLong(selected), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, modifier = Modifier.padding(start = 4.dp))
            }
            val dayItems = byDay[selected].orEmpty()
            if (dayItems.isEmpty()) item { Text("Nada programado este día.", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkSoft, modifier = Modifier.padding(start = 4.dp)) }
            dayItems.forEach { item { AgendaRow(it, onOpenEvent, onOpenTasks) } }
        }
        CalendarMode.WEEK -> {
            item {
                AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
                    val end = weekStart.plusDays(6)
                    NavHeader("${weekStart.dayOfMonth} – ${DateText.shortDay(end).substringAfter(", ")}", "Semana anterior", "Semana siguiente",
                        { select(selected.minusWeeks(1)) }, { select(selected.plusWeeks(1)) })
                    Spacer(Modifier.height(8.dp))
                    Row {
                        (0..6).forEach { i ->
                            val d = weekStart.plusDays(i.toLong())
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(DateText.weekdayInitials[i], style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
                                DayCell(d, d == today, d == selected, byDay[d].orEmpty(), Modifier.fillMaxWidth()) { selectedStr = d.toString() }
                            }
                        }
                    }
                }
            }
            (0..6).forEach { i ->
                val d = weekStart.plusDays(i.toLong())
                val list = byDay[d].orEmpty()
                item(key = "w$d") {
                    Text("${DateText.weekdayLong(d)}${if (d == today) " · hoy" else ""}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (d == today) AllThisColors.SageDark else AllThisColors.InkMuted, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
                }
                if (list.isEmpty()) item(key = "we$d") { Text("Libre", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkMuted, modifier = Modifier.padding(start = 4.dp)) }
                list.forEach { item { AgendaRow(it, onOpenEvent, onOpenTasks) } }
            }
        }
        CalendarMode.DAY -> {
            item {
                AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
                    NavHeader(DateText.weekdayLong(selected), "Día anterior", "Día siguiente", { select(selected.minusDays(1)) }, { select(selected.plusDays(1)) })
                    Text(DateText.relativeDays(selected, today), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            val dayItems = byDay[selected].orEmpty()
            val untimed = dayItems.filter { it is AgendaItem.Task && it.time == null }
            if (untimed.isNotEmpty()) {
                item { Text("Sin hora", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.InkMuted, modifier = Modifier.padding(start = 4.dp)) }
                untimed.forEach { item { AgendaRow(it, onOpenEvent, onOpenTasks) } }
            }
            val timed = dayItems - untimed.toSet()
            val byHour = timed.groupBy { itemTime(it)?.substringBefore(':')?.toIntOrNull() ?: 0 }
            val currentHour = if (selected == today) DateText.local(now, zone).hour else -1
            val hours = ((listOf(8, 20) + byHour.keys + listOfNotNull(currentHour.takeIf { it >= 0 })).min()..(listOf(8, 20) + byHour.keys + listOfNotNull(currentHour.takeIf { it >= 0 })).max())
            item {
                AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                    hours.forEach { h ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                            Text("%02d:00".format(h), style = MaterialTheme.typography.labelMedium, color = if (h == currentHour) AllThisColors.SageDark else AllThisColors.InkMuted, modifier = Modifier.width(52.dp).padding(top = 4.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (h == currentHour) Box(Modifier.fillMaxWidth().height(2.dp).clip(CircleShape).background(AllThisColors.Sage))
                                val list = byHour[h].orEmpty()
                                if (list.isEmpty()) Box(Modifier.fillMaxWidth().height(1.dp).background(AllThisColors.Outline.copy(alpha = 0.6f)).padding(top = 10.dp))
                                list.forEach { AgendaRow(it, onOpenEvent, onOpenTasks) }
                            }
                        }
                    }
                }
            }
            if (dayItems.isEmpty()) item { Text("Nada programado este día.", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkSoft, modifier = Modifier.padding(start = 4.dp)) }
        }
        CalendarMode.AGENDA -> {
            if (items.isEmpty()) item { Text("Nada en los próximos 90 días.", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkSoft) }
            byDay.forEach { (d, list) ->
                item(key = d.toString()) {
                    Text("${DateText.weekdayLong(d)} · ${DateText.relativeDays(d, today)}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.InkMuted, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                }
                list.forEach { item { AgendaRow(it, onOpenEvent, onOpenTasks) } }
            }
        }
        }
    }
    SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp))
    }
}

private fun itemTime(i: AgendaItem): String? = when (i) { is AgendaItem.Event -> i.time; is AgendaItem.Task -> i.time }

@Composable
private fun NavHeader(title: String, prevLabel: String, nextLabel: String, onPrev: () -> Unit, onNext: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).pressable(onClick = onPrev), contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, prevLabel) }
        Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1)
        Box(Modifier.size(40.dp).clip(CircleShape).pressable(onClick = onNext), contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, nextLabel) }
    }
}

@Composable
private fun DayCell(d: LocalDate, isToday: Boolean, isSelected: Boolean, items: List<AgendaItem>, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.aspectRatio(1f).padding(2.dp).clip(RoundedCornerShape(12.dp))
            .background(when { isSelected -> AllThisColors.SageContainer; else -> Color.Transparent })
            .then(if (isToday) Modifier.border(1.5.dp, AllThisColors.Sage, RoundedCornerShape(12.dp)) else Modifier)
            .pressable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text("${d.dayOfMonth}", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal), color = if (isSelected) AllThisColors.SageDeep else AllThisColors.Ink)
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.height(6.dp)) {
            items.take(3).forEach { i ->
                val c = when (i) { is AgendaItem.Event -> EventPalettes.byKey(i.event.colorKey).accent; is AgendaItem.Task -> AllThisColors.Lavender }
                Box(Modifier.size(5.dp).clip(CircleShape).background(c))
            }
        }
    }
}

@Composable
private fun AgendaRow(item: AgendaItem, onOpenEvent: (Long) -> Unit, onOpenTasks: () -> Unit) {
    when (item) {
        is AgendaItem.Event -> {
            val pal = EventPalettes.byKey(item.event.colorKey)
            AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp), onClick = { onOpenEvent(item.event.id) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(EventIcons.byKey(item.event.iconKey), pal.container, pal.accent, size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.event.title, style = MaterialTheme.typography.titleMedium)
                        Text(if (item.event.isRecurring) "Cuenta atrás · ${item.event.recurrence.type.label.lowercase()}" else "Cuenta atrás", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    Text(item.time, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
                }
            }
        }
        is AgendaItem.Task -> AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp), onClick = onOpenTasks) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(if (item.task.done) AllThisIcons.Check else AllThisIcons.Reminders, AllThisColors.LavenderContainer, AllThisColors.Lavender, size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Text(item.task.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), color = if (item.task.done) AllThisColors.InkMuted else AllThisColors.Ink)
                item.time?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft) }
            }
        }
    }
}
