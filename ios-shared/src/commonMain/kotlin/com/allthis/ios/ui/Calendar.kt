package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.Screen
import com.allthis.ios.data.AgendaCalendar
import com.allthis.ios.data.AppleCalendar
import com.allthis.ios.data.AppleEvent
import com.allthis.ios.data.AppleMerge
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.linkApple
import com.allthis.ios.data.setAppleCalendar
import com.allthis.core.designsystem.component.SwitchRow
import androidx.compose.runtime.LaunchedEffect
import com.allthis.ios.data.Alerts
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.CalItem
import com.allthis.ios.data.CalKind
import com.allthis.ios.data.CalendarEntry
import com.allthis.ios.data.Format
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.Store
import com.allthis.ios.data.isoDate
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

internal enum class CalMode(val label: String) { MONTH("Mes"), WEEK("Semana"), DAY("Día"), AGENDA("Agenda") }

private val weekLetters = listOf("L", "M", "X", "J", "V", "S", "D")

// ---------- Calendario: mes, semana, día y agenda; importar y exportar .ics ----------

@Composable
internal fun CalendarScreen(data: AppData, store: Store, go: (Screen) -> Unit, back: () -> Unit) {
    val today = Format.today()
    var mode by remember { mutableStateOf(CalMode.MONTH) }
    var selected by remember { mutableStateOf(today) }
    var message by remember { mutableStateOf<String?>(null) }
    // Calendario de Apple: se lee cada vez (solo lectura; nada se copia a AllThis).
    var apple by remember { mutableStateOf<List<AppleEvent>>(emptyList()) }
    var appleMsg by remember { mutableStateOf<String?>(null) }
    var appleStatus by remember { mutableStateOf(AppleCalendar.status()) }
    val window = AppleMerge.window(selected, today)
    LaunchedEffect(data.appleCalendarOn, appleStatus, window) {
        apple = emptyList()
        if (data.appleCalendarOn && appleStatus == CalAccess.GRANTED) AppleCalendar.events(window.first.toString(), window.second.toString()) { l, err -> apple = l; appleMsg = err }
    }
    val open: (CalItem) -> Unit = { it ->
        when (it.kind) {
            CalKind.TASK -> go(Screen.TaskEdit(it.refId))
            CalKind.EVENT -> go(Screen.CountdownEdit(it.refId))
            CalKind.ENTRY -> go(Screen.EntryEdit(it.refId, null))
            CalKind.RECORD -> go(Screen.RecordEdit(it.kindKey, it.refId))
            CalKind.APPLE -> appleMsg = "«${it.title}» es del Calendario de Apple: se cambia en la app Calendario."
        }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Calendario", back, icon = AllThisIcons.Calendar) {
            IconButton({ go(Screen.EntryEdit(null, selected.toString())) }) { Icon(AllThisIcons.Add, "Nueva cita", tint = AllThisColors.SageDark) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "modo") { ChoiceChips(CalMode.entries, mode, { it.label }, { mode = it }) }
            when (mode) {
                CalMode.MONTH -> {
                    item(key = "mes") { MonthGrid(data, selected, apple) { selected = it } }
                    dayItems(data, selected, open, apple)
                }
                CalMode.WEEK -> {
                    val start = AgendaCalendar.weekStart(selected)
                    val end = start.plus(6, DateTimeUnit.DAY)
                    item(key = "semana") {
                        Nav("${start.day} ${Format.date(start.toString()).split(' ')[1]} – ${Format.date(end.toString())}",
                            { selected = selected.minus(7, DateTimeUnit.DAY) }, { selected = selected.plus(7, DateTimeUnit.DAY) })
                    }
                    val all = AgendaCalendar.items(data, start, end, apple).groupBy { it.date }
                    for (i in 0..6) {
                        val day = start.plus(i, DateTimeUnit.DAY)
                        item(key = "s-$day") { DayHeader(day, today) }
                        val list = all[day].orEmpty()
                        if (list.isEmpty()) item(key = "s-$day-0") { Text("—", color = AllThisColors.InkMuted) }
                        items(list, key = { "s-$day-${it.kind}-${it.refId}" }) { ItemRow(it, open) }
                    }
                }
                CalMode.DAY -> {
                    item(key = "dia") { Nav(Format.longDate(selected), { selected = selected.minus(1, DateTimeUnit.DAY) }, { selected = selected.plus(1, DateTimeUnit.DAY) }) }
                    dayItems(data, selected, open, apple)
                }
                CalMode.AGENDA -> {
                    val end = today.plus(60, DateTimeUnit.DAY)
                    val all = AgendaCalendar.items(data, today, end, apple).groupBy { it.date }
                    item(key = "agenda") { Text("De hoy a ${Format.date(end.toString())}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft) }
                    if (all.isEmpty()) item(key = "agenda-vacia") { EmptyState(AllThisIcons.Agenda, "Nada en los próximos 60 días", "Las tareas con fecha, las cuentas atrás, las citas y los registros con fecha salen aquí.") }
                    all.forEach { (day, list) ->
                        item(key = "a-$day") { DayHeader(day, today) }
                        items(list, key = { "a-$day-${it.kind}-${it.refId}" }) { ItemRow(it, open) }
                    }
                }
            }
            item(key = "apple") {
                AllThisCard(Modifier.fillMaxWidth().testTag("calendario-apple")) {
                    Text("Calendario de Apple", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    SwitchRow("Ver aquí los eventos del iPhone", data.appleCalendarOn, { on ->
                        if (!on) store.setAppleCalendar(false)
                        else if (AppleCalendar.status() == CalAccess.GRANTED) store.setAppleCalendar(true)
                        else AppleCalendar.requestAccess { ok, why ->
                            appleStatus = AppleCalendar.status()
                            if (ok) { store.setAppleCalendar(true); appleMsg = null } else appleMsg = why
                        }
                    }, Modifier.testTag("apple-ver"), subtitle = "Solo se leen: no se copian a AllThis ni se cambian. Lo que añadiste desde AllThis no sale dos veces.")
                    if (data.appleCalendarOn && appleStatus != CalAccess.GRANTED) Text(CalAccess.explain(appleStatus), style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("apple-permiso"))
                    if (data.appleCalendarOn && appleStatus == CalAccess.GRANTED) Hint("${apple.size} evento${if (apple.size == 1) "" else "s"} del iPhone entre ${Format.date(window.first.toString())} y ${Format.date(window.second.toString())}.")
                    appleMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("apple-mensaje")) }
                }
            }
            item(key = "ics") {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Archivos de calendario (.ics)", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    Hint("Importar añade citas (y tareas, si el archivo las trae) sin borrar nada ni repetir lo que ya está. Exportar crea un .ics con tus tareas con fecha, cuentas atrás y citas para Calendario de Apple, Google u otros.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtleButton("Importar .ics", {
                            BackupFiles.pickText { text -> message = if (text == null) "No se eligió ningún archivo." else store.importIcs(text) }
                        }, Modifier.testTag("importar-ics"), icon = AllThisIcons.Download)
                        SubtleButton("Exportar .ics", { BackupFiles.share("allthis-calendario.ics", store.exportIcs()); message = "Calendario listo para compartir." },
                            Modifier.testTag("exportar-ics"), icon = AllThisIcons.Share)
                    }
                    message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("mensaje-ics")) }
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.dayItems(data: AppData, day: LocalDate, open: (CalItem) -> Unit, apple: List<AppleEvent>) {
    val list = AgendaCalendar.items(data, day, day, apple)
    item(key = "titulo-dia") { Text(Format.longDate(day), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp)) }
    if (list.isEmpty()) item(key = "dia-vacio") { Text("Nada este día.", color = AllThisColors.InkSoft) }
    items(list, key = { "d-${it.kind}-${it.refId}" }) { ItemRow(it, open) }
}

@Composable
private fun Nav(title: String, prev: () -> Unit, next: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(prev) { Icon(AllThisIcons.ChevronLeft, "Anterior", tint = AllThisColors.Ink) }
        Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.weight(1f))
        IconButton(next) { Icon(AllThisIcons.ChevronRight, "Siguiente", tint = AllThisColors.Ink) }
    }
}

@Composable
private fun DayHeader(day: LocalDate, today: LocalDate) {
    Text(Format.longDate(day) + if (day == today) " · hoy" else "", style = MaterialTheme.typography.titleSmall,
        color = if (day == today) AllThisColors.SageDeep else AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun MonthGrid(data: AppData, selected: LocalDate, apple: List<AppleEvent>, onSelect: (LocalDate) -> Unit) {
    val first = LocalDate(selected.year, selected.month, 1)
    val last = first.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)
    val counts = AgendaCalendar.items(data, first, last, apple).groupingBy { it.date }.eachCount()
    val today = Format.today()
    val accent = ThemeState.current.accent
    AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(10.dp)) {
        Nav(Format.month(selected.year, selected.month.ordinal + 1), { onSelect(first.minus(1, DateTimeUnit.MONTH)) }, { onSelect(first.plus(1, DateTimeUnit.MONTH)) })
        Row(Modifier.fillMaxWidth()) { weekLetters.forEach { Text(it, Modifier.weight(1f), color = AllThisColors.InkMuted, style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center) } }
        var day = AgendaCalendar.weekStart(first)
        while (day <= last) {
            Row(Modifier.fillMaxWidth()) {
                for (i in 0..6) {
                    val d = day
                    val inMonth = d.month == selected.month
                    val n = counts[d] ?: 0
                    Column(
                        Modifier.weight(1f).aspectRatio(1f).padding(2.dp).clip(CircleShape)
                            .then(if (d == selected) Modifier.background(AllThisColors.SageContainer) else Modifier)
                            .then(if (d == today) Modifier.border(1.5.dp, accent, CircleShape) else Modifier)
                            .pressable { onSelect(d) }
                            .semantics { contentDescription = "${Format.longDate(d)}${if (n > 0) ", $n" else ""}" },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Text(d.day.toString(), color = if (inMonth) AllThisColors.Ink else AllThisColors.InkMuted, style = MaterialTheme.typography.bodyMedium)
                        Box(Modifier.size(5.dp).clip(CircleShape).background(if (n > 0 && inMonth) accent else androidx.compose.ui.graphics.Color.Transparent))
                    }
                    day = day.plus(1, DateTimeUnit.DAY)
                }
            }
        }
    }
}

@Composable
private fun ItemRow(it: CalItem, open: (CalItem) -> Unit) {
    AllThisCard(Modifier.fillMaxWidth(), onClick = { open(it) }, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                when (it.kind) { CalKind.TASK -> AllThisIcons.Reminders; CalKind.EVENT -> AllThisIcons.Countdown; CalKind.ENTRY -> AllThisIcons.Calendar; CalKind.RECORD -> AllThisIcons.Notes; CalKind.APPLE -> AllThisIcons.CalendarToday },
                null, tint = AllThisColors.SageDark, modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(it.title, style = MaterialTheme.typography.bodyLarge, color = if (it.done) AllThisColors.InkMuted else AllThisColors.Ink,
                    textDecoration = if (it.done) TextDecoration.LineThrough else null)
                Text(listOf(it.time ?: "Todo el día", it.kind.label, it.detail).filter { s -> s.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
        }
    }
}

// ---------- Cita del calendario ----------

@Composable
internal fun EntryEditScreen(entry: CalendarEntry?, initialDate: String?, data: AppData, store: Store, onBack: () -> Unit) {
    var title by remember { mutableStateOf(entry?.title.orEmpty()) }
    var date by remember { mutableStateOf(entry?.date ?: initialDate ?: Format.today().toString()) }
    var time by remember { mutableStateOf(entry?.time) }
    var endDate by remember { mutableStateOf(entry?.endDate) }
    var endTime by remember { mutableStateOf(entry?.endTime) }
    var place by remember { mutableStateOf(entry?.place.orEmpty()) }
    var note by remember { mutableStateOf(entry?.note.orEmpty()) }
    var repeat by remember { mutableStateOf(entry?.repeat ?: Repeat.NONE) }
    var every by remember { mutableStateOf(entry?.every ?: 1) }
    var alerts by remember { mutableStateOf(entry?.alerts.orEmpty().toSet()) }
    var confirmDelete by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (entry == null) "Nueva cita" else "Cita", onBack) {
            if (entry != null) IconButton({ confirmDelete = true }) { Icon(AllThisIcons.Delete, "Borrar cita", tint = AllThisColors.Danger) }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (entry != null && !entry.uid.startsWith("allthis-ios-")) Hint("Importada de un archivo de calendario. Los cambios se quedan en el iPhone.")
            AllThisTextField(title, { title = it }, "Título", Modifier.fillMaxWidth().testTag("cita-titulo"))
            AllThisCard(Modifier.fillMaxWidth()) {
                DateField("Día", date, { if (it != null) date = it })
                Spacer(Modifier.height(8.dp))
                TimeField("Empieza", time, { time = it })
                Spacer(Modifier.height(8.dp))
                DateField("Termina (día)", endDate, { endDate = it }, allowClear = true)
                Spacer(Modifier.height(8.dp))
                TimeField("Termina (hora)", endTime, { endTime = it })
                Spacer(Modifier.height(8.dp))
                Text("Repetir", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Spacer(Modifier.height(6.dp))
                RepeatPicker(repeat, every) { r, n -> repeat = r; every = n }
                entry?.until?.let { Hint("La serie termina el ${Format.date(it)}.") }
            }
            AllThisTextField(place, { place = it }, "Lugar (opcional)", Modifier.fillMaxWidth())
            AllThisTextField(note, { note = it }, "Nota (opcional)", Modifier.fillMaxWidth(), singleLine = false, minLines = 2)
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("Avisos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Spacer(Modifier.height(6.dp))
                ToggleChips(listOf("0", "30min", "1h", "1d", "2d", "1w"), alerts, { Alerts.label(it) }, { c -> alerts = if (c in alerts) alerts - c else alerts + c })
                if (!data.remindersOn) Text("Los avisos están apagados: actívalos en Ajustes › Avisos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger)
                Hint(iosNotice)
            }
            PrimaryButton("Guardar", {
                store.saveEntry(
                    (entry ?: CalendarEntry("", "", "", date)).copy(
                        title = title, date = date, time = time, endDate = endDate?.takeIf { isoDate(it) != null && it >= date }, endTime = endTime,
                        place = place, note = note, repeat = repeat, every = every, alerts = alerts.toList(),
                    ),
                )
                onBack()
            }, Modifier.fillMaxWidth().testTag("guardar-cita"), enabled = title.isNotBlank())
            if (entry != null) {
                var appleMsg by remember { mutableStateOf<String?>(null) }
                if (data.appleLinks[entry.id] != null) Hint("Ya está en el Calendario de Apple (los cambios de aquí no se copian allí).")
                else SubtleButton("Añadir al Calendario de Apple", {
                    AppleCalendar.add(AppleMerge.draft(entry)) { id, why ->
                        if (id != null) { store.linkApple(entry.id, id); appleMsg = "Añadida al Calendario de Apple." } else appleMsg = why
                    }
                }, Modifier.testTag("cita-a-apple"), icon = AllThisIcons.CalendarToday)
                appleMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("cita-apple-mensaje")) }
            }
        }
    }
    if (confirmDelete && entry != null) ConfirmDelete("¿Borrar la cita «${entry.title}»?", { store.deleteEntry(entry.id); confirmDelete = false; onBack() }, { confirmDelete = false })
}
