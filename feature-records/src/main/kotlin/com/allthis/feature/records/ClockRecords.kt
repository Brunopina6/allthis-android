package com.allthis.feature.records

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.data.model.LifeRecord
import com.allthis.core.data.model.RecordKind
import com.allthis.core.data.model.toClockShift
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.TimePill
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.organize.ClockShift
import com.allthis.core.organize.WeekPlan
import com.allthis.core.organize.WorkClock
import kotlinx.coroutines.delay
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

// =====================================================================================================
// 0.9.20 · NODE-FIC · Fichaje manual: entrada y salida con la hora del móvil, pausas, corrección a mano, horas por
// día y semana frente a la jornada contratada, y CSV para compartir. Proponer la entrada por ubicación: pronto.
// =====================================================================================================

/** FileProvider propio de los registros: solo comparte el CSV de fichajes desde una carpeta de la caché. */
class RecordsFileProvider : FileProvider()

private val dayFmt = DateTimeFormatter.ofPattern("EEE d", es)

private fun hm(t: LocalDateTime) = "%02d:%02d".format(t.hour, t.minute)

/** «08:00–16:30», «22:00–06:00 (+1)» o «08:00–…» si sigue abierto. */
private fun span(s: ClockShift) =
    hm(s.start) + "–" + (s.end?.let { e -> hm(e) + if (e.toLocalDate().isAfter(s.day)) " (+1)" else "" } ?: "…")

/** Escribe el CSV en la caché (se sobrescribe cada vez) y abre «Compartir». */
private fun shareCsv(context: Context, csv: String): Boolean = runCatching {
    val dir = File(context.cacheDir, "records-share").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    val f = File(dir, "fichajes.csv")
    // BOM para que las hojas de cálculo lean bien las tildes.
    f.writeText("﻿" + csv, Charsets.UTF_8)
    val uri = FileProvider.getUriForFile(context, context.packageName + ".records", f)
    val i = Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, "Fichajes")
        .also { it.clipData = ClipData.newRawUri("Fichajes", uri) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(i, "Compartir fichajes").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.isSuccess

@Composable
internal fun ClockList(vm: RecordsViewModel, openCustom: OpenCustom) {
    val records by vm.records.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val today = remember { vm.today() }
    var now by remember { mutableStateOf(vm.now()) }
    // El tiempo del fichaje abierto se actualiza solo (cada 20 s basta: se muestran minutos).
    LaunchedEffect(Unit) { while (true) { delay(20_000); now = vm.now() } }
    var monday by rememberSaveable { mutableStateOf(WeekPlan.monday(today)) }
    var toDelete by remember { mutableStateOf<LifeRecord?>(null) }
    var editingWeek by remember { mutableStateOf(false) }
    val all = records.orEmpty()
    val shifts = all.filter { it.kind == RecordKind.CLOCK_ENTRY }.mapNotNull { e -> e.toClockShift(all)?.let { e to it } }.sortedBy { it.second.start }
    val open = shifts.firstOrNull { it.second.isOpen }
    val weekMinutes = all.firstOrNull { it.kind == RecordKind.CLOCK_SETTINGS }?.target?.takeIf { it > 0 } ?: WorkClock.DEFAULT_WEEK_MINUTES
    val week = WorkClock.week(shifts.map { it.second }, monday, now, weekMinutes)

    fun edit(entry: LifeRecord?, shift: ClockShift?) {
        openCustom(if (entry == null) "Añadir fichaje" else "Corregir fichaje") { close ->
            ShiftEditor(entry, shift, today, vm.now(), shifts.filter { it.first.id != entry?.id }.map { it.second },
                onCancel = close, onSave = { s, note -> vm.saveShift(entry?.id ?: 0L, s, note, close) })
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // ---- Fichar
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                val o = open?.second
                if (o == null) {
                    Text("Sin fichar", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                    Text("Ahora son las ${hm(now)}. Al fichar se guarda esta hora; luego puedes corregirla.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                } else {
                    Text(if (o.onPause) "En pausa" else "Trabajando", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (o.onPause) AllThisColors.Peach else AllThisColors.SageDeep)
                    Text("Entrada a las ${hm(o.start)}${if (o.day != today) " del ${dateShort(o.day, today)}" else ""} · llevas ${WorkClock.format(WorkClock.workedMinutes(o, now))}" +
                        (WorkClock.pauseMinutes(o, now).takeIf { it > 0 }?.let { " · ${WorkClock.format(it)} de pausa" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
                }
                PrimaryButton(
                    if (o == null) "Fichar entrada · ${hm(now)}" else "Fichar salida · ${hm(now)}",
                    { now = vm.now(); if (o == null) vm.clockIn() else vm.clockOut() },
                    Modifier.fillMaxWidth().padding(top = 12.dp).height(64.dp), icon = AllThisIcons.PunchClock,
                )
                if (o != null) Row(Modifier.padding(top = 6.dp)) {
                    if (o.onPause) SubtleButton("Terminar la pausa", { vm.endPause() }, icon = AllThisIcons.Play)
                    else SubtleButton("Empezar una pausa", { vm.startPause() }, icon = AllThisIcons.Pause)
                }
            }
        }
        // ---- Semana
        item { WeekSwitcher(monday, today) { monday = it } }
        item {
            val diff = week.diffMinutes
            val (bg, fg) = when {
                diff > 0 -> AllThisColors.SageContainer to AllThisColors.SageDeep
                diff < 0 -> AllThisColors.PeachContainer to AllThisColors.Peach
                else -> AllThisColors.SurfaceSubtle to AllThisColors.InkSoft
            }
            AllThisCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text("Total de la semana", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                        Text(WorkClock.format(week.totalMinutes), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                    }
                    Text("de ${WorkClock.format(weekMinutes)}", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                }
                Column(Modifier.padding(top = 8.dp)) { Progress(if (weekMinutes > 0) week.totalMinutes.toFloat() / weekMinutes else 0f, fg) }
                Pills {
                    Pill(WorkClock.formatDiff(diff).replaceFirstChar { it.uppercase() }, container = bg, content = fg, icon = if (diff >= 0) AllThisIcons.Check else AllThisIcons.Expiry)
                    Pill("Jornada: ${WorkClock.format(weekMinutes)}", icon = AllThisIcons.Work)
                }
                Row(Modifier.padding(top = 4.dp)) { SubtleButton("Cambiar la jornada semanal", { editingWeek = true }, icon = AllThisIcons.Tune) }
            }
        }
        items(week.days, key = { "day-${it.date}" }) { d ->
            val dayShifts = shifts.filter { it.second.day == d.date }
            AllThisCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(dayFmt.format(d.date).replace(".", "").replaceFirstChar { it.uppercase() } + if (d.date == today) " · hoy" else "",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = if (d.date == today) AllThisColors.SageDeep else AllThisColors.Ink,
                        modifier = Modifier.weight(1f))
                    Text(if (d.minutes > 0 || dayShifts.isNotEmpty()) WorkClock.format(d.minutes) else "—", style = MaterialTheme.typography.titleSmall,
                        color = if (d.minutes > 0) AllThisColors.Ink else AllThisColors.InkMuted)
                }
                dayShifts.forEach { (e, s) ->
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(span(s), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
                            val detail = listOfNotNull(
                                WorkClock.pauseMinutes(s, now).takeIf { it > 0 }?.let { "pausa ${WorkClock.format(it)}" },
                                e.note.ifBlank { null }, if (e.isDemo) "Ejemplo" else null,
                            ).joinToString(" · ")
                            if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                        IconAction(AllThisIcons.Edit, "Corregir el fichaje de las ${hm(s.start)}") { edit(e, s) }
                        IconAction(AllThisIcons.Delete, "Eliminar el fichaje de las ${hm(s.start)}") { toDelete = e }
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SubtleButton("Añadir a mano", { edit(null, null) }, icon = AllThisIcons.Add)
                if (shifts.isNotEmpty()) SubtleButton("Compartir CSV", {
                    val csv = WorkClock.csv(shifts.map { it.second to it.first.note }, vm.now())
                    if (!shareCsv(context, csv)) vm.message.value = "No se pudo compartir"
                }, icon = AllThisIcons.Share)
            }
        }
        item {
            NoteCard("Un fichaje que pasa de la medianoche cuenta entero en el día de entrada. El CSV lleva todos tus fichajes. Pronto: proponer la entrada y la salida por la ubicación del trabajo.")
        }
    }
    if (editingWeek) WeekHoursDialog(weekMinutes, onSave = { vm.setWeekMinutes(it) }, onDismiss = { editingWeek = false })
    toDelete?.let { r -> ConfirmDelete("¿Eliminar este fichaje?", "Se borran el fichaje y sus pausas.", { vm.delete(r) }, { toDelete = null }) }
}

@Composable
private fun WeekHoursDialog(current: Long, onSave: (Long) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(WorkClock.decimalHours(current).removeSuffix(",00")) }
    val minutes = WorkClock.parseHours(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Jornada semanal") },
        text = {
            AllThisTextField(text, { text = it.filter { c -> c.isDigit() || c == ',' || c == '.' || c == ':' }.take(6) }, "Horas a la semana", number = true,
                placeholder = "40", isError = minutes == null, supporting = if (minutes == null) "Escribe las horas, p. ej. 40 o 37,5" else "Las de tu contrato")
        },
        confirmButton = { TextButton({ minutes?.let(onSave); onDismiss() }, enabled = minutes != null) { Text("Guardar") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
}

/** Una pausa en el formulario: minutos del día de inicio y de fin (null = sigue en pausa). */
private data class PauseRow(val start: Int, val end: Int?)

private fun LocalDateTime.minuteOfDay() = hour * 60 + minute

/** Formulario para añadir o corregir un fichaje y sus pausas. La salida antes de la entrada es del día siguiente. */
@Composable
private fun ShiftEditor(entry: LifeRecord?, shift: ClockShift?, today: LocalDate, now: LocalDateTime, others: List<ClockShift>, onCancel: () -> Unit, onSave: (ClockShift, String) -> Unit) {
    var day by remember { mutableStateOf(shift?.day ?: today) }
    var start by remember { mutableStateOf(shift?.start?.minuteOfDay() ?: 8 * 60) }
    var hasEnd by remember { mutableStateOf(shift == null || shift.end != null) }
    var end by remember { mutableStateOf(shift?.end?.minuteOfDay() ?: 16 * 60) }
    var pauses by remember { mutableStateOf<List<PauseRow>>(shift?.pauses?.map { PauseRow(it.start.minuteOfDay(), it.end?.minuteOfDay()) } ?: emptyList()) }
    var note by remember { mutableStateOf(entry?.note ?: "") }
    val built = WorkClock.resolve(day, start, if (hasEnd) end else null, pauses.map { it.start to it.end })
    val error = WorkClock.check(built, others, now)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            FormSection("Día de entrada") {
                Column {
                    DateTimeRow(day, null, { day = it }, null)
                    Text("Si sales después de medianoche, el fichaje cuenta en este día.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                        modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        item {
            FormSection("Horas") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Entrada", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                        TimePill(start, { start = it }, title = "Hora de entrada")
                    }
                    SwitchRow("Con hora de salida", hasEnd, { hasEnd = it }, subtitle = if (hasEnd) null else "Sigue abierto: cuenta hasta ahora")
                    if (hasEnd) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Salida" + if (built.end?.toLocalDate()?.isAfter(day) == true) " (día siguiente)" else "", style = MaterialTheme.typography.bodyLarge,
                            color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                        TimePill(end, { end = it }, title = "Hora de salida")
                    }
                    Text("Trabajado: ${WorkClock.format(WorkClock.workedMinutes(built, now))}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = AllThisColors.SageDeep)
                }
            }
        }
        item {
            FormSection("Pausas") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (pauses.isEmpty()) Text("Sin pausas.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    pauses.forEachIndexed { i, p ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TimePill(p.start, { v -> pauses = pauses.toMutableList().also { it[i] = p.copy(start = v) } }, title = "Inicio de la pausa")
                            Text("a", color = AllThisColors.InkSoft)
                            if (p.end != null) TimePill(p.end, { v -> pauses = pauses.toMutableList().also { it[i] = p.copy(end = v) } }, title = "Fin de la pausa")
                            else SubtleButton("En curso · terminar", { pauses = pauses.toMutableList().also { it[i] = p.copy(end = now.minuteOfDay()) } })
                            Row(Modifier.weight(1f)) {}
                            IconAction(AllThisIcons.Delete, "Quitar la pausa") { pauses = pauses.toMutableList().also { it.removeAt(i) } }
                        }
                    }
                    SubtleButton("Añadir pausa", {
                        val from = pauses.lastOrNull()?.end ?: start
                        val a = ((from + 120) % (24 * 60))
                        pauses = pauses + PauseRow(a, (a + 30) % (24 * 60))
                    }, icon = AllThisIcons.Add)
                }
            }
        }
        item {
            FormSection("Nota") {
                AllThisTextField(note, { note = it.take(200) }, "Nota", placeholder = "Guardia, formación, reunión…")
            }
        }
        if (error != null) item { NoteCard(error, container = AllThisColors.PinkContainer, tint = AllThisColors.Pink, icon = AllThisIcons.Warning) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SubtleButton("Cancelar", onCancel)
                PrimaryButton("Guardar", { onSave(built, note.trim()) }, Modifier.weight(1f), enabled = error == null)
            }
        }
    }
}
