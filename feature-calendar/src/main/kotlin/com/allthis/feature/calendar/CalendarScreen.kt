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
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

sealed interface AgendaItem {
    val date: LocalDate
    data class Event(val event: CountdownEvent, override val date: LocalDate, val time: String) : AgendaItem
    data class Task(val task: TaskItem, override val date: LocalDate, val time: String?) : AgendaItem
}

class CalendarViewModel(data: AllThisData = AllThisData.get) : ViewModel() {
    val source = combine(data.events.observeEvents(), data.tasks.observeTasks()) { e, t -> e to t }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList<CountdownEvent>() to emptyList())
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
    val now by rememberNow(60_000)
    val zone = ZoneId.systemDefault()
    val today = DateText.local(now, zone).toLocalDate()
    var monthStr by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    var selectedStr by rememberSaveable { mutableStateOf(today.toString()) }
    var agendaMode by rememberSaveable { mutableStateOf(false) }
    val month = YearMonth.parse(monthStr)
    val selected = LocalDate.parse(selectedStr)
    val items = remember(src, month, agendaMode, today) {
        if (agendaMode) buildAgenda(src.first, src.second, today, today.plusDays(90), zone)
        else buildAgenda(src.first, src.second, month.atDay(1), month.atEndOfMonth(), zone)
    }
    val byDay = items.groupBy { it.date }
    LazyColumn(Modifier.fillMaxSize().background(AllThisColors.Background).statusBarsPadding(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            ScreenTopBar("Calendario", null, icon = AllThisIcons.Calendar) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("Mes", Modifier.pressable { agendaMode = false }, container = if (!agendaMode) AllThisColors.SageContainer else AllThisColors.Surface, content = if (!agendaMode) AllThisColors.SageDeep else AllThisColors.InkSoft)
                    Pill("Agenda", Modifier.pressable { agendaMode = true }, container = if (agendaMode) AllThisColors.SageContainer else AllThisColors.Surface, content = if (agendaMode) AllThisColors.SageDeep else AllThisColors.InkSoft)
                }
            }
        }
        if (!agendaMode) {
            item {
                AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(CircleShape).pressable { monthStr = month.minusMonths(1).toString() }, contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Mes anterior") }
                        Text(DateText.monthYear(month.year, month.monthValue), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Box(Modifier.size(40.dp).clip(CircleShape).pressable { monthStr = month.plusMonths(1).toString() }, contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Mes siguiente") }
                    }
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
        } else {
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
