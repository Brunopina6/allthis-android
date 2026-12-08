package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Format
import com.allthis.ios.data.Job
import com.allthis.ios.data.Store
import com.allthis.ios.data.WorkCalc
import com.allthis.ios.data.WorkRate
import com.allthis.ios.data.WorkShift
import com.allthis.ios.data.deleteShift
import com.allthis.ios.data.importClock
import com.allthis.ios.data.saveJob
import com.allthis.ios.data.saveShift
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

@Composable
private fun kindColor(kind: String): Color = when (kind) {
    WorkCalc.WORK -> ThemeState.current.accent
    "Vacaciones" -> AllThisColors.Blue
    "Festivo" -> AllThisColors.Yellow
    "Baja", "Ausencia" -> AllThisColors.Pink
    "Permiso" -> AllThisColors.Lavender
    else -> AllThisColors.InkMuted
}

private fun parseNum(t: String): Double? = t.trim().replace(',', '.').toDoubleOrNull()

/** Trabajo: varios empleos, calendario laboral, turnos (también de noche), tarifas, ausencias, informe del mes y CSV. */
@Composable
fun WorkScreen(data: AppData, store: Store, onBack: () -> Unit, go: (Screen) -> Unit) {
    val today = Format.today()
    var jobId by remember { mutableStateOf(data.jobs.firstOrNull { it.active }?.id ?: data.jobs.firstOrNull()?.id) }
    var editJob by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var year by remember { mutableStateOf(today.year) }
    var month by remember { mutableStateOf(today.month.ordinal + 1) }
    var selected by remember { mutableStateOf(today.toString()) }
    var msg by remember { mutableStateOf<String?>(null) }
    val job = data.jobs.firstOrNull { it.id == jobId } ?: data.jobs.firstOrNull()
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Turnos, horas y nóminas", onBack, icon = AllThisIcons.Work)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (job == null || editJob || creating) item { JobForm(job.takeIf { editJob }, store) { id -> jobId = id; editJob = false; creating = false } }
            if (job != null) {
                item {
                    AllThisCard(Modifier.fillMaxWidth()) {
                        if (data.jobs.size > 1) ChoiceChips(data.jobs, job, { it.name }, { jobId = it.id })
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(job.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                            SubtleButton(if (editJob) "Cerrar" else "Editar", { editJob = !editJob; creating = false })
                            SubtleButton(if (creating) "Cerrar" else "+ Empleo", { creating = !creating; editJob = false })
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SubtleButton("‹", { if (month == 1) { month = 12; year-- } else month-- })
                            Text(Format.month(year, month), style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f).testTag("mes-trabajo"))
                            SubtleButton("›", { if (month == 12) { month = 1; year++ } else month++ })
                        }
                        MonthGrid(year, month, selected, data.workShifts.filter { it.jobId == job.id }) { selected = it }
                    }
                }
                item { DayPanel(job, data.workShifts, selected, store) }
                item { ReportCard(data, job, year, month) }
                item {
                    AllThisCard(Modifier.fillMaxWidth()) {
                        val pendingClock = WorkCalc.fromClock(data.clock, data.workShifts, job.id, year, month) { "" }.size
                        SubtleButton("Exportar CSV del mes", {
                            BackupFiles.share("trabajo-$year-${month.toString().padStart(2, '0')}.csv", WorkCalc.csv(data.jobs, data.workShifts.filter { it.jobId == job.id }, year, month))
                        }, Modifier.testTag("exportar-csv"))
                        if (pendingClock > 0) SubtleButton("Pasar $pendingClock fichaje${if (pendingClock == 1) "" else "s"} del mes al calendario", {
                            val n = store.importClock(job.id, year, month); msg = "Pasados $n fichajes a ${job.name}."
                        }, Modifier.testTag("pasar-fichajes"))
                        SubtleButton("Nóminas oficiales ›", { go(Screen.Records("work.main", 1)) })
                        SubtleButton("Fichar entrada y salida ›", { go(Screen.Clock) })
                        val old = data.records.count { it.kind == "shift" }
                        if (old > 0) SubtleButton("Días apuntados antes ($old) ›", { go(Screen.Records("work.main", 0)) })
                        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
                    }
                }
            }
        }
    }
}

@Composable
private fun JobForm(job: Job?, store: Store, onSaved: (String) -> Unit) {
    var name by remember(job?.id) { mutableStateOf(job?.name.orEmpty()) }
    var weekly by remember(job?.id) { mutableStateOf(job?.weeklyHours?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString().replace('.', ',') } ?: "40") }
    var base by remember(job?.id) { mutableStateOf(job?.baseMonthlyCents?.let { Format.money(it).removeSuffix(" €") }.orEmpty()) }
    var vac by remember(job?.id) { mutableStateOf(job?.vacationDays?.toString().orEmpty()) }
    var rates by remember(job?.id) { mutableStateOf((job?.rates ?: WorkCalc.defaultRates).map { it.name to (it.cents?.let { c -> Format.money(c).removeSuffix(" €") } ?: "") }) }
    var newRate by remember(job?.id) { mutableStateOf("") }
    AllThisCard(Modifier.fillMaxWidth().testTag("empleo")) {
        Text(if (job == null) "Tu empleo" else "Editar empleo", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        AllThisTextField(name, { name = it }, "Empresa o puesto", Modifier.fillMaxWidth().testTag("empleo-nombre"))
        AllThisTextField(weekly, { weekly = it }, "Horas a la semana", Modifier.fillMaxWidth(), number = true)
        AllThisTextField(base, { base = it }, "Sueldo bruto fijo al mes (€, opcional)", Modifier.fillMaxWidth(), number = true)
        AllThisTextField(vac, { vac = it }, "Días de vacaciones al año (opcional)", Modifier.fillMaxWidth(), number = true)
        Text("Tarifas por hora (€). Pon solo las que conozcas: sin tarifa no se estima nada.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
        rates.forEachIndexed { i, (n, v) ->
            AllThisTextField(v, { t -> rates = rates.toMutableList().also { it[i] = n to t } }, "Tarifa $n (€/h)", Modifier.fillMaxWidth().testTag("tarifa-$n"), number = true,
                isError = v.isNotBlank() && Format.parseMoney(v) == null)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            AllThisTextField(newRate, { newRate = it }, "Otro tipo de hora", Modifier.weight(1f))
            SubtleButton("Añadir", { if (newRate.isNotBlank() && rates.none { it.first == newRate.trim() }) { rates = rates + (newRate.trim() to ""); newRate = "" } })
        }
        PrimaryButton("Guardar empleo", {
            val id = store.saveJob((job ?: Job("", "")).copy(
                name = name.trim(), weeklyHours = parseNum(weekly) ?: 40.0, baseMonthlyCents = Format.parseMoney(base), vacationDays = vac.trim().toIntOrNull(),
                rates = rates.map { (n, v) -> WorkRate(n, Format.parseMoney(v)) },
            ))
            onSaved(id)
        }, Modifier.fillMaxWidth().testTag("empleo-guardar"), enabled = name.isNotBlank())
    }
}

@Composable
private fun MonthGrid(year: Int, month: Int, selected: String, shifts: List<WorkShift>, onPick: (String) -> Unit) {
    val first = LocalDate(year, month, 1)
    val days = (0 until 31).map { first.plus(it, DateTimeUnit.DAY) }.filter { it.month == first.month }
    val lead = first.dayOfWeek.ordinal // lunes = 0
    val kindsByDay = mutableMapOf<String, MutableList<String>>()
    shifts.forEach { s -> WorkCalc.daysIn(s, year, month).forEach { d -> kindsByDay.getOrPut(d.toString()) { mutableListOf() } += s.kind } }
    val today = Format.today().toString()
    Column(Modifier.padding(top = 6.dp)) {
        Row { listOf("L", "M", "X", "J", "V", "S", "D").forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted, modifier = Modifier.weight(1f).padding(start = 12.dp)) } }
        val cells = List(lead) { null } + days
        cells.chunked(7).forEach { week ->
            Row {
                (0 until 7).forEach { i ->
                    val d = week.getOrNull(i)
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp)) {
                        if (d != null) {
                            val iso = d.toString()
                            val kinds = kindsByDay[iso].orEmpty()
                            val sel = iso == selected
                            Box(
                                Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) AllThisColors.SageContainer else Color.Transparent)
                                    .then(if (iso == today) Modifier.border(1.dp, ThemeState.current.accent, RoundedCornerShape(10.dp)) else Modifier)
                                    .pressable { onPick(iso) }
                                    .semantics { contentDescription = "Día ${d.day}" + if (kinds.isNotEmpty()) ": ${kinds.distinct().joinToString(", ")}" else "" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("${d.day}", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
                                if (kinds.isNotEmpty()) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    kinds.distinct().take(3).forEach { k -> Box(Modifier.size(6.dp).clip(CircleShape).background(kindColor(k))) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun shiftText(s: WorkShift): String = when {
    s.kind != WorkCalc.WORK -> s.kind + (s.endDate?.takeIf { it != s.date }?.let { " hasta el ${Format.date(it)}" } ?: "")
    s.start != null && s.end != null -> "${WorkCalc.clock(s.start)}–${WorkCalc.clock(s.end)}" + (if (s.end < s.start) " (+1 día)" else "") +
        (if (s.breakMin > 0) " · pausa ${s.breakMin} min" else "") + " · ${WorkCalc.hours(WorkCalc.minutes(s))} · ${s.rate}"
    else -> "${WorkCalc.hours(WorkCalc.minutes(s))} · ${s.rate}"
}

@Composable
private fun DayPanel(job: Job, all: List<WorkShift>, day: String, store: Store) {
    val d = LocalDate.parse(day)
    val here = all.filter { it.jobId == job.id && WorkCalc.daysIn(it, d.year, d.month.ordinal + 1).contains(d) }
    var editing by remember(day, job.id) { mutableStateOf<WorkShift?>(null) }
    var kind by remember(day, job.id) { mutableStateOf(WorkCalc.WORK) }
    var start by remember(day, job.id) { mutableStateOf("") }
    var end by remember(day, job.id) { mutableStateOf("") }
    var brk by remember(day, job.id) { mutableStateOf("") }
    var hours by remember(day, job.id) { mutableStateOf("") }
    var rate by remember(day, job.id) { mutableStateOf(job.rates.firstOrNull()?.name ?: "Normal") }
    var until by remember(day, job.id) { mutableStateOf<String?>(null) }
    var note by remember(day, job.id) { mutableStateOf("") }
    val a = WorkCalc.parseTime(start); val b = WorkCalc.parseTime(end)
    val loose = parseNum(hours)
    val valid = kind != WorkCalc.WORK || (a != null && b != null && a != b) || (start.isBlank() && end.isBlank() && loose != null && loose > 0)
    fun clear() { editing = null; start = ""; end = ""; brk = ""; hours = ""; note = ""; until = null; kind = WorkCalc.WORK }
    AllThisCard(Modifier.fillMaxWidth().testTag("dia-trabajo")) {
        Text(Format.longDate(d), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        here.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(kindColor(s.kind)))
                Text(shiftText(s) + if (s.note.isNotBlank()) " · ${s.note}" else "", color = AllThisColors.Ink, modifier = Modifier.weight(1f).padding(start = 8.dp).pressable {
                    editing = s; kind = s.kind; start = s.start?.let(WorkCalc::clock).orEmpty(); end = s.end?.let(WorkCalc::clock).orEmpty()
                    brk = if (s.breakMin > 0) s.breakMin.toString() else ""; hours = s.minutes?.let { (it / 60.0).toString().replace('.', ',') }.orEmpty()
                    rate = s.rate; until = s.endDate; note = s.note
                })
                IconButton({ store.deleteShift(s.id) }) { Icon(AllThisIcons.Delete, "Borrar ${s.kind}", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp)) }
            }
        }
        if (here.isEmpty()) Text("Nada apuntado este día.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        Text(if (editing != null) "Editar" else "Apuntar", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
        ChoiceChips(WorkCalc.kinds, kind, { it }, { kind = it })
        if (kind == WorkCalc.WORK) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(start, { start = it }, "Entrada (hh:mm)", Modifier.weight(1f).testTag("turno-entrada"), isError = start.isNotBlank() && a == null)
                AllThisTextField(end, { end = it }, "Salida (hh:mm)", Modifier.weight(1f).testTag("turno-salida"), isError = end.isNotBlank() && b == null)
            }
            if (a != null && b != null && b < a) Text("Acaba al día siguiente: cuenta en este día.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(brk, { brk = it }, "Pausa (min)", Modifier.weight(1f), number = true)
                AllThisTextField(hours, { hours = it }, "…o solo horas", Modifier.weight(1f).testTag("turno-horas"), number = true)
            }
            Text("Tipo de hora", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            ChoiceChips(job.rates.map { it.name }.ifEmpty { listOf("Normal") }, rate, { it }, { rate = it })
        } else DateField("Hasta (si son varios días)", until, { until = it }, allowClear = true)
        AllThisTextField(note, { note = it }, "Nota", Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(if (editing != null) "Guardar cambios" else "Apuntar", {
                val work = kind == WorkCalc.WORK
                val useTimes = work && a != null && b != null
                store.saveShift(WorkShift(editing?.id ?: "", job.id, editing?.date ?: day, kind,
                    start = if (useTimes) a else null, end = if (useTimes) b else null, breakMin = if (useTimes) brk.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0 else 0,
                    minutes = if (work && !useTimes) loose?.let { (it * 60).toInt() } else null, rate = if (work) rate else "",
                    endDate = if (!work) until?.takeIf { it > (editing?.date ?: day) } else null, note = note.trim(), source = editing?.source.orEmpty()))
                clear()
            }, Modifier.weight(1f).testTag("turno-guardar"), enabled = valid)
            if (editing != null) SubtleButton("Cancelar", { clear() })
        }
    }
}

@Composable
private fun ReportCard(data: AppData, job: Job, year: Int, month: Int) {
    val r = WorkCalc.report(job, data.workShifts, year, month)
    val pay = WorkCalc.payslip(data.records, year, month)
    AllThisCard(Modifier.fillMaxWidth().testTag("informe")) {
        Text("Informe de ${Format.month(year, month).lowercase()}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Text("${r.workedDays} días trabajados · ${WorkCalc.hours(r.totalMinutes)}", color = AllThisColors.Ink, modifier = Modifier.testTag("informe-horas"))
        val weeks = (WorkCalc.daysIn(WorkShift("", "", "$year-${month.toString().padStart(2, '0')}-01", endDate = LocalDate(year, month, 1).plus(1, DateTimeUnit.MONTH).plus(-1, DateTimeUnit.DAY).toString()), year, month).size) / 7.0
        val expected = (job.weeklyHours * weeks * 60).toInt()
        Text("Jornada prevista: unas ${WorkCalc.hours(expected)} (${job.weeklyHours.toString().removeSuffix(".0").replace('.', ',')} h/semana)", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        val rates = job.rates.associate { it.name to it.cents }
        r.minutesByRate.forEach { (n, m) ->
            Text("$n: ${WorkCalc.hours(m)}" + (rates[n]?.let { " × ${Format.money(it)}/h = ${Format.money(WorkCalc.amount(m, it))}" } ?: " · sin tarifa"), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
        }
        if (r.daysByKind.isNotEmpty()) Text(r.daysByKind.entries.joinToString(" · ") { "${it.key}: ${it.value} d" }, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
        job.vacationDays?.let { total ->
            val used = WorkCalc.vacationUsed(data.workShifts, job.id, year)
            Text("Vacaciones de $year: $used de $total días (quedan ${total - used})", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
        when {
            r.estimateCents != null -> Text("Estimación: ${Format.money(r.estimateCents)} brutos" + (if (job.baseMonthlyCents != null) " (con el fijo)" else ""),
                style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp).testTag("estimacion"))
            r.missingRates.isNotEmpty() -> Text("Sin estimación: falta la tarifa de ${r.missingRates.joinToString(", ")}.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
        }
        Text("Es una estimación con tus tarifas, no tu nómina oficial (no descuenta IRPF ni Seguridad Social).", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        if (pay != null) {
            val gross = pay.target?.let { (it * 100).toLong() }
            Text("Nómina oficial (${pay.title}): neto ${pay.amountCents?.let(Format::money) ?: "—"}" + (gross?.let { " · bruto ${Format.money(it)}" } ?: ""),
                style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp))
            if (gross != null && r.estimateCents != null) Text("Diferencia con la estimación (bruto): ${Format.money(gross - r.estimateCents)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
    }
}
