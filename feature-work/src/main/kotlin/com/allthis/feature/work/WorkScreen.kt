package com.allthis.feature.work

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.data.model.WorkAbsence
import com.allthis.core.data.model.WorkDay
import com.allthis.core.data.model.WorkJob
import com.allthis.core.data.model.WorkOvertime
import com.allthis.core.data.model.WorkPayslip
import com.allthis.core.data.model.WorkShiftType
import com.allthis.core.designsystem.capsule.HorizontalCapsule
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SectionHeader
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import com.allthis.core.finance.AbsenceReason
import com.allthis.core.finance.AbsenceSpan
import com.allthis.core.finance.Compensation
import com.allthis.core.finance.DayKind
import com.allthis.core.finance.Justification
import com.allthis.core.finance.Money
import com.allthis.core.finance.OvertimeKind
import com.allthis.core.finance.PayslipParser
import com.allthis.core.finance.WorkMath
import com.allthis.core.scan.OcrEngine
import com.allthis.core.security.AuthResult
import com.allthis.core.security.DeviceAuth
import com.allthis.core.security.UnlockSession
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

data class WorkTarget(val kind: String?, val id: Long)
data class WorkActions(val onBack: () -> Unit, val openDocument: (Long) -> Unit = {})

enum class WorkTab(val label: String) { CALENDAR("Calendario"), OVERTIME("Horas extra"), PAYSLIPS("Nóminas"), ABSENCES("Ausencias") }

private val es = Locale.forLanguageTag("es-ES")
private val dayFmt = DateTimeFormatter.ofPattern("d MMM yyyy", es)
private fun LocalDate.text() = dayFmt.format(this)
private fun YearMonth.text() = DateTimeFormatter.ofPattern("MMMM yyyy", es).format(this).replaceFirstChar { it.uppercase() }
private fun centsText(c: Long?) = if (c == null || c == 0L) "" else Money.format(c).removeSuffix(" €").replace(".", "")

/** Clave de sesión para ver el detalle de ausencias sensibles (motivo médico, notas). */
const val SENSITIVE_KEY = "work-sensitive"

@Composable
fun WorkScreen(actions: WorkActions, target: WorkTarget? = null, vm: WorkViewModel = viewModel { WorkViewModel() }) {
    val state by vm.state.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val draft by vm.draft.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(WorkTab.CALENDAR) }
    var editJob by remember { mutableStateOf(false) }
    var absenceId by rememberSaveable { mutableStateOf<Long?>(null) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(message) { message?.let { snack.showSnackbar(it); vm.message.value = null } }
    var handled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(target, state.loaded) {
        if (handled || target == null || !state.loaded) return@LaunchedEffect
        handled = true
        when (target.kind) {
            "absence" -> { tab = WorkTab.ABSENCES; absenceId = target.id }
            else -> { tab = WorkTab.PAYSLIPS; state.payslips.firstOrNull { it.id == target.id }?.let { p -> p.documentId?.let(actions.openDocument) ?: vm.editPayslip(p) } }
        }
    }
    draft?.let { d ->
        BackHandler { vm.cancelDraft() }
        PayslipEditor(d, vm, actions.openDocument)
        return
    }
    Box(Modifier.fillMaxSize().background(AllThisColors.Background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            ScreenTopBar("Trabajo", actions.onBack, icon = AllThisIcons.Work) {
                if (state.job != null) IconButton({ editJob = true }) { Icon(AllThisIcons.Settings, "Datos del empleo", tint = AllThisColors.SageDark) }
            }
            if (state.loaded && state.job == null) {
                Column(Modifier.padding(16.dp)) {
                    EmptyState(AllThisIcons.Work, "Configura tu empleo", "Empresa, jornada y, si quieres, el precio de la hora extra. Con eso calculamos horas y estimaciones.", Modifier.fillMaxWidth()) {
                        PrimaryButton("Empezar", { editJob = true }, icon = AllThisIcons.Add)
                    }
                }
            } else {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WorkTab.entries.forEach { t ->
                        val sel = t == tab
                        Pill(t.label, Modifier.pressable { tab = t }, if (sel) AllThisColors.PeachContainer else AllThisColors.Surface, if (sel) AllThisColors.Peach else AllThisColors.InkSoft, if (sel) AllThisIcons.Check else null)
                    }
                }
                val job = state.job
                if (job != null) LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    when (tab) {
                        WorkTab.CALENDAR -> item(key = "cal") { CalendarTab(state, job, vm) }
                        WorkTab.OVERTIME -> overtimeTab(state, job, vm)
                        WorkTab.PAYSLIPS -> payslipsTab(state, job, vm, busy, actions.openDocument)
                        WorkTab.ABSENCES -> absencesTab(state, job, vm, onOpen = { absenceId = it })
                    }
                }
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }
    if (editJob) JobEditor(state.job ?: WorkJob(company = ""), vm) { editJob = false }
    absenceId?.let { id -> AbsenceEditor(if (id == 0L) null else state.absences.firstOrNull { it.id == id }, state.job?.id, vm, actions.openDocument) { absenceId = null } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = AllThisColors.Background) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

@Composable
private fun Title(t: String) = Text(t, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))

// ------------------------------------------------------------------ empleo

@Composable
private fun JobEditor(j: WorkJob, vm: WorkViewModel, onDismiss: () -> Unit) {
    var company by remember { mutableStateOf(j.company) }
    var position by remember { mutableStateOf(j.position) }
    var hours by remember { mutableStateOf((j.weeklyMinutes / 60.0).toString().removeSuffix(".0").replace('.', ',')) }
    var hourly by remember { mutableStateOf(centsText(j.hourlyRateCents)) }
    var ot by remember { mutableStateOf(centsText(j.overtimeRateCents)) }
    var night by remember { mutableStateOf(centsText(j.nightRateCents)) }
    var holiday by remember { mutableStateOf(centsText(j.holidayRateCents)) }
    var extras by remember { mutableStateOf(j.extraPayMonths.joinToString(", ")) }
    Sheet(onDismiss) {
        Title(if (j.id == 0L) "Tu empleo" else "Datos del empleo")
        AllThisTextField(company, { company = it }, "Empresa")
        AllThisTextField(position, { position = it }, "Puesto (opcional)")
        AllThisTextField(hours, { hours = it }, "Horas semanales de contrato", number = true)
        FormSection("Precio por hora (opcional, para estimaciones)") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(hourly, { hourly = it }, "Hora ordinaria (€)", number = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(ot, { ot = it }, "Extra (€)", Modifier.weight(1f), number = true)
                    AllThisTextField(night, { night = it }, "Nocturna (€)", Modifier.weight(1f), number = true)
                    AllThisTextField(holiday, { holiday = it }, "Festiva (€)", Modifier.weight(1f), number = true)
                }
            }
        }
        AllThisTextField(extras, { extras = it }, "Meses de las pagas extra", supporting = "Números de mes separados por comas, p. ej. 6, 12")
        PrimaryButton("Guardar", {
            vm.saveJob(j.copy(company = company.trim(), position = position.trim(),
                weeklyMinutes = ((hours.replace(',', '.').toDoubleOrNull() ?: 40.0) * 60).toInt().coerceIn(0, 100 * 60),
                hourlyRateCents = Money.parse(hourly), overtimeRateCents = Money.parse(ot), nightRateCents = Money.parse(night), holidayRateCents = Money.parse(holiday),
                extraPayMonths = extras.split(',', ' ').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..12 }.distinct()))
            onDismiss()
        }, Modifier.fillMaxWidth(), enabled = company.isNotBlank())
    }
}

// ------------------------------------------------------------------ calendario y turnos

private fun kindPalette(k: DayKind) = when (k) {
    DayKind.WORK -> EventPalettes.Sage; DayKind.OFF -> EventPalettes.Blue; DayKind.VACATION -> EventPalettes.Yellow
    DayKind.HOLIDAY -> EventPalettes.Pink; DayKind.HOLIDAY_WORKED -> EventPalettes.Peach; DayKind.ABSENCE -> EventPalettes.Lavender
}

@Composable
private fun CalendarTab(state: WorkState, job: WorkJob, vm: WorkViewModel) {
    var month by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    val ym = YearMonth.parse(month)
    var selected by remember { mutableStateOf<LocalDate?>(null) }
    var shiftsOpen by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val monthDays = state.days.filter { it.jobId == job.id && YearMonth.from(it.date) == ym }
    val worked = monthDays.sumOf { it.workedMinutes }
    val contracted = (job.weeklyMinutes / 7.0 * ym.lengthOfMonth()).toInt()
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AllThisCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({ month = ym.minusMonths(1).toString() }) { Icon(AllThisIcons.ChevronLeft, "Mes anterior") }
                Text(ym.text(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                IconButton({ month = ym.plusMonths(1).toString() }) { Icon(AllThisIcons.ChevronRight, "Mes siguiente") }
            }
            Row(Modifier.fillMaxWidth()) { listOf("L", "M", "X", "J", "V", "S", "D").forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted) } }
            val first = ym.atDay(1)
            val offset = first.dayOfWeek.value - 1
            val cells = (0 until offset).map { null } + (1..ym.lengthOfMonth()).map { ym.atDay(it) }
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    week.forEach { d ->
                        if (d == null) Spacer(Modifier.weight(1f)) else {
                            val wd = state.day(d)
                            val shift = state.shift(wd?.shiftTypeId)
                            val pal = if (shift != null && wd?.kind?.worked == true) EventPalettes.byKey(shift.colorKey) else wd?.let { kindPalette(it.kind) }
                            Column(
                                Modifier.weight(1f).aspectRatio(0.8f).clip(RoundedCornerShape(12.dp)).background(pal?.container ?: AllThisColors.Surface)
                                    .border(if (d == today) 2.dp else 0.dp, if (d == today) AllThisColors.Sage else AllThisColors.Surface, RoundedCornerShape(12.dp))
                                    .pressable { selected = d }.padding(2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                            ) {
                                Text("${d.dayOfMonth}", style = MaterialTheme.typography.labelLarge, color = pal?.accent ?: AllThisColors.Ink)
                                val label = shift?.name?.take(3) ?: wd?.kind?.takeIf { it != DayKind.WORK }?.label?.take(3) ?: wd?.startMinute?.let { WorkMath.clock(it) }
                                label?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = pal?.accent ?: AllThisColors.InkSoft, maxLines = 1) }
                            }
                        }
                    }
                    repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        AllThisCard(Modifier.fillMaxWidth()) {
            SectionHeader(AllThisIcons.Shift, "Horas del mes")
            Text("${WorkMath.hhmm(worked)} registradas de ≈ ${WorkMath.hhmm(contracted)} de jornada", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            HorizontalCapsule((worked.toFloat() / contracted.coerceAtLeast(1)).coerceIn(0f, 1f), EventPalettes.Peach, Modifier.fillMaxWidth().height(34.dp))
            val counts = monthDays.groupingBy { it.kind }.eachCount()
            if (counts.isNotEmpty()) Text(counts.entries.joinToString(" · ") { "${it.key.label}: ${it.value}" }, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            Text("La jornada del mes es una estimación proporcional a tus horas semanales.", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
        }
        AllThisCard(Modifier.fillMaxWidth(), onClick = { shiftsOpen = true }) {
            SectionHeader(AllThisIcons.Shift, "Turnos tipo", subtitle = if (state.shifts.none { it.jobId == job.id }) "Crea Mañana, Tarde, Noche… para rellenar el calendario con un toque" else state.shifts.filter { it.jobId == job.id }.joinToString(" · ") { "${it.name} ${WorkMath.clock(it.startMinute)}–${WorkMath.clock(it.endMinute)}" })
        }
    }
    selected?.let { d -> DaySheet(d, state, job, vm) { selected = null } }
    if (shiftsOpen) ShiftTypesSheet(state, job, vm) { shiftsOpen = false }
}

@Composable
private fun DaySheet(date: LocalDate, state: WorkState, job: WorkJob, vm: WorkViewModel, onDismiss: () -> Unit) {
    val existing = state.day(date)
    var kind by remember { mutableStateOf(existing?.kind ?: DayKind.WORK) }
    var shiftId by remember { mutableStateOf(existing?.shiftTypeId) }
    var start by remember { mutableStateOf(existing?.startMinute?.let { WorkMath.clock(it) } ?: "") }
    var end by remember { mutableStateOf(existing?.endMinute?.let { WorkMath.clock(it) } ?: "") }
    var pause by remember { mutableStateOf(existing?.breakMinutes?.takeIf { it > 0 }?.toString() ?: "") }
    var wholeWeek by remember { mutableStateOf(false) }
    val shifts = state.shifts.filter { it.jobId == job.id }
    fun minutes(s: String) = runCatching { LocalTime.parse(s.trim().padStart(5, '0')).let { it.hour * 60 + it.minute } }.getOrNull()
    Sheet(onDismiss) {
        Title(dayFmt.format(date).replaceFirstChar { it.uppercase() })
        ChoiceChips(DayKind.entries, kind, { it.label }, { kind = it })
        if (kind.worked) {
            if (shifts.isNotEmpty()) FormSection("Turno") {
                ChoiceChips(listOf<WorkShiftType?>(null) + shifts, shifts.firstOrNull { it.id == shiftId }, { it?.name ?: "Horario propio" }, { s -> shiftId = s?.id; if (s != null) { start = WorkMath.clock(s.startMinute); end = WorkMath.clock(s.endMinute); pause = s.breakMinutes.toString() } })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(start, { start = it; shiftId = null }, "Entrada (hh:mm)", Modifier.weight(1f))
                AllThisTextField(end, { end = it; shiftId = null }, "Salida (hh:mm)", Modifier.weight(1f))
                AllThisTextField(pause, { pause = it }, "Pausa (min)", Modifier.weight(1f), number = true)
            }
        }
        SwitchRow("Aplicar de lunes a viernes de esta semana", wholeWeek, { wholeWeek = it })
        PrimaryButton("Guardar", {
            val s = minutes(start); val e = minutes(end); val p = pause.toIntOrNull() ?: 0
            val days = if (wholeWeek) (0L..4L).map { date.with(DayOfWeek.MONDAY).plusDays(it) } else listOf(date)
            val shift = shifts.firstOrNull { it.id == shiftId }
            if (shift != null && kind.worked) vm.applyShift(job.id, days, shift, kind)
            else days.forEach { d -> vm.setDay(WorkDay(jobId = job.id, date = d, kind = kind, startMinute = if (kind.worked) s else null, endMinute = if (kind.worked) e else null, breakMinutes = if (kind.worked) p else 0)) }
            onDismiss()
        }, Modifier.fillMaxWidth(), enabled = !kind.worked || shiftId != null || (minutes(start) != null && minutes(end) != null))
        if (existing != null) SubtleButton("Vaciar este día", { vm.clearDay(job.id, date); onDismiss() }, color = AllThisColors.InkSoft, icon = AllThisIcons.Delete)
    }
}

@Composable
private fun ShiftTypesSheet(state: WorkState, job: WorkJob, vm: WorkViewModel, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var start by remember { mutableStateOf("") }
    var end by remember { mutableStateOf("") }
    var pause by remember { mutableStateOf("") }
    var color by remember { mutableStateOf("sage") }
    fun minutes(s: String) = runCatching { LocalTime.parse(s.trim().padStart(5, '0')).let { it.hour * 60 + it.minute } }.getOrNull()
    Sheet(onDismiss) {
        Title("Turnos tipo")
        state.shifts.filter { it.jobId == job.id }.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(AllThisIcons.Shift, EventPalettes.byKey(s.colorKey).container, EventPalettes.byKey(s.colorKey).accent, size = 34.dp)
                Spacer(Modifier.width(10.dp))
                Text("${s.name} · ${WorkMath.clock(s.startMinute)}–${WorkMath.clock(s.endMinute)}" + if (s.breakMinutes > 0) " · pausa ${s.breakMinutes} min" else "", Modifier.weight(1f))
                IconButton({ vm.deleteShift(s.id) }) { Icon(AllThisIcons.Delete, "Eliminar", tint = AllThisColors.InkMuted) }
            }
        }
        FormSection("Nuevo turno") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(name, { name = it }, "Nombre", placeholder = "Mañana, Tarde, Noche…")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(start, { start = it }, "Entrada", Modifier.weight(1f), placeholder = "07:00")
                    AllThisTextField(end, { end = it }, "Salida", Modifier.weight(1f), placeholder = "15:00")
                    AllThisTextField(pause, { pause = it }, "Pausa min", Modifier.weight(1f), number = true)
                }
                ChoiceChips(listOf("sage", "yellow", "lavender", "blue", "peach", "pink", "teal"), color, { EventPalettes.byKey(it).label }, { color = it })
                PrimaryButton("Añadir turno", {
                    val s = minutes(start) ?: return@PrimaryButton; val e = minutes(end) ?: return@PrimaryButton
                    vm.saveShift(WorkShiftType(jobId = job.id, name = name.trim(), startMinute = s, endMinute = e, breakMinutes = pause.toIntOrNull() ?: 0, colorKey = color))
                    name = ""; start = ""; end = ""; pause = ""
                }, enabled = name.isNotBlank() && minutes(start) != null && minutes(end) != null)
            }
        }
    }
}

// ------------------------------------------------------------------ horas extra

private fun LazyListScope.overtimeTab(state: WorkState, job: WorkJob, vm: WorkViewModel) {
    val ym = YearMonth.now()
    val month = state.overtime.filter { it.jobId == job.id && YearMonth.from(it.date) == ym }
    val year = state.overtime.filter { it.jobId == job.id && it.date.year == ym.year }
    item(key = "ot-sum") {
        val sm = WorkMath.overtime(month.map { it.entry() }, job.rates())
        val sy = WorkMath.overtime(year.map { it.entry() }, job.rates())
        var editing by remember { mutableStateOf(false) }
        AllThisCard(Modifier.fillMaxWidth()) {
            Text("Este mes", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
            Text(WorkMath.hhmm(sm.totalMinutes), style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
            Text(sm.byKind.entries.filter { it.value > 0 }.joinToString(" · ") { "${it.key.label} ${WorkMath.hhmm(it.value)}" }.ifEmpty { "Sin horas extra" }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            sm.estimatedCents?.let { Text("Importe estimado ≈ ${Money.format(it)} (según tus tarifas; la nómina manda)", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium) }
                ?: if (sm.totalMinutes > 0) Text("Añade el precio de la hora en los datos del empleo para estimar el importe.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) else Unit
            Spacer(Modifier.height(8.dp))
            Text("En ${ym.year}: ${WorkMath.hhmm(sy.totalMinutes)} · pendientes de cobro ${WorkMath.hhmm(sy.pendingPayMinutes)}" + (sy.pendingPayCents?.let { " (≈ ${Money.format(it)})" } ?: "") +
                " · descanso pendiente ${WorkMath.hhmm(sy.pendingTimeOffMinutes)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            Row(Modifier.padding(top = 8.dp)) { PrimaryButton("Añadir horas extra", { editing = true }, icon = AllThisIcons.Add) }
        }
        if (editing) OvertimeEditor(WorkOvertime(jobId = job.id, date = LocalDate.now(), minutes = 0), vm) { editing = false }
    }
    if (year.isEmpty()) item { EmptyState(AllThisIcons.Overtime, "Sin horas extra", "Registra las horas que hagas de más: verás el total, si se cobran o se compensan con descanso y lo pendiente.", Modifier.fillMaxWidth()) }
    items(state.overtime.filter { it.jobId == job.id }, key = { "o${it.id}" }) { o ->
        var editing by remember { mutableStateOf(false) }
        AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp), onClick = { editing = true }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(AllThisIcons.Overtime, AllThisColors.PeachContainer, AllThisColors.Peach, size = 38.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("${WorkMath.hhmm(o.minutes)} · ${o.kind.label}", style = MaterialTheme.typography.titleSmall)
                    Text("${o.date.text()} · ${o.compensation.label} · ${if (o.settled) (if (o.compensation == Compensation.PAY) "cobradas" else "disfrutadas") else "pendiente"}" + if (o.isDemo) " · ejemplo" else "",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
        }
        if (editing) OvertimeEditor(o, vm) { editing = false }
    }
}

@Composable
private fun OvertimeEditor(o: WorkOvertime, vm: WorkViewModel, onDismiss: () -> Unit) {
    var date by remember { mutableStateOf(o.date) }
    var hours by remember { mutableStateOf(if (o.minutes == 0) "" else WorkMath.hhmm(o.minutes).replace(" h", "")) }
    var kind by remember { mutableStateOf(o.kind) }
    var comp by remember { mutableStateOf(o.compensation) }
    var settled by remember { mutableStateOf(o.settled) }
    var rate by remember { mutableStateOf(centsText(o.rateCentsOverride)) }
    fun parseMinutes(s: String): Int? {
        val t = s.trim()
        Regex("^(\\d{1,2})[:h]\\s*(\\d{1,2})?\\s*(min)?$").find(t)?.let { m -> return m.groupValues[1].toInt() * 60 + (m.groupValues[2].toIntOrNull() ?: 0) }
        return t.replace(',', '.').toDoubleOrNull()?.let { (it * 60).toInt() }
    }
    val minutes = parseMinutes(hours)
    Sheet(onDismiss) {
        Title(if (o.id == 0L) "Horas extra" else "Editar horas extra")
        DateTimeRow(date, null, { date = it }, null)
        AllThisTextField(hours, { hours = it }, "Horas", supporting = "Ej.: 2, 1,5 o 1:30")
        ChoiceChips(OvertimeKind.entries, kind, { it.label }, { kind = it })
        ChoiceChips(Compensation.entries, comp, { it.label }, { comp = it })
        SwitchRow(if (comp == Compensation.PAY) "Ya cobradas" else "Descanso ya disfrutado", settled, { settled = it })
        AllThisTextField(rate, { rate = it }, "Precio por hora para este registro (opcional)", number = true)
        PrimaryButton("Guardar", {
            vm.saveOvertime(o.copy(date = date, minutes = minutes ?: return@PrimaryButton, kind = kind, compensation = comp, settled = settled, rateCentsOverride = Money.parse(rate)))
            onDismiss()
        }, Modifier.fillMaxWidth(), enabled = minutes != null && minutes in 1..(24 * 60))
        if (o.id != 0L) SubtleButton("Eliminar", { vm.deleteOvertime(o.id); onDismiss() }, color = AllThisColors.Peach, icon = AllThisIcons.Delete)
    }
}

// ------------------------------------------------------------------ nóminas

private fun LazyListScope.payslipsTab(state: WorkState, job: WorkJob, vm: WorkViewModel, busy: Boolean, openDocument: (Long) -> Unit) {
    item(key = "ps-actions") { PayslipActions(job, vm, busy) }
    val next = WorkMath.nextExtraPays(LocalDate.now(), job.extraPayMonths)
    if (next.isNotEmpty()) item { Text("Próximas pagas extra: " + next.joinToString(" y ") { it.text() }, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft) }
    if (state.payslips.isEmpty()) item { EmptyState(AllThisIcons.Payslip, "Sin nóminas", "Importa el PDF o una foto de tu nómina: se leen los importes en el teléfono y los revisas antes de guardar.", Modifier.fillMaxWidth()) }
    state.payslips.groupBy { it.year }.forEach { (year, list) ->
        item(key = "y$year") {
            val net = list.mapNotNull { it.netCents }.sum()
            val gross = list.mapNotNull { it.grossCents }.sum()
            Text("$year · neto ${Money.format(net)}" + if (gross > 0) " · bruto ${Money.format(gross)}" else "", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
        }
        items(list, key = { "p${it.id}" }) { p ->
            AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp), onClick = { vm.editPayslip(p) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(AllThisIcons.Payslip, AllThisColors.PeachContainer, AllThisColors.Peach, size = 38.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text((if (p.extra) "Paga extra · " else "") + "${PayslipParser.monthName(p.month)} ${p.year}", style = MaterialTheme.typography.titleSmall)
                        Text(listOfNotNull(p.company.ifBlank { null }, p.grossCents?.let { "bruto ${Money.format(it)}" }).joinToString(" · ") + if (p.isDemo) " · ejemplo" else "", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    Text(p.netCents?.let { Money.format(it) } ?: "—", style = MaterialTheme.typography.titleSmall)
                    p.documentId?.let { d -> IconButton({ openDocument(d) }) { Icon(AllThisIcons.Pdf, "Ver documento", tint = AllThisColors.SageDark) } }
                }
            }
        }
    }
}

@Composable
private fun PayslipActions(job: WorkJob, vm: WorkViewModel, busy: Boolean) {
    val context = LocalContext.current
    val ocr = remember { OcrEngine(context.applicationContext) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> uri?.let { vm.importPayslip(ocr, it, job.id) } }
    val scanner = com.allthis.core.scan.rememberDocumentScanner(onResult = { r -> (r.pdf ?: r.pages.firstOrNull())?.let { vm.importPayslip(ocr, it, job.id) } }, onError = { vm.message.value = it })
    AllThisCard(Modifier.fillMaxWidth()) {
        SectionHeader(AllThisIcons.Payslip, "Añadir nómina", subtitle = "Lectura en el teléfono, sin Internet. Siempre revisas los importes.")
        if (busy) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.height(22.dp).width(22.dp), color = AllThisColors.Sage, strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)); Text("Leyendo la nómina…", color = AllThisColors.InkSoft)
        } else Column(Modifier.padding(top = 8.dp)) {
            PrimaryButton("Importar PDF o foto", { picker.launch(arrayOf("application/pdf", "image/*")) }, icon = AllThisIcons.Upload)
            Row {
                SubtleButton("Escanear", { scanner.launch() }, icon = AllThisIcons.Scan)
                SubtleButton("A mano", { vm.newPayslip(job.id, job.company) }, icon = AllThisIcons.Edit)
            }
        }
    }
}

@Composable
private fun PayslipEditor(d: PayslipDraft, vm: WorkViewModel, openDocument: (Long) -> Unit) {
    val p0 = d.slip
    var year by remember { mutableStateOf(p0.year.toString()) }
    var month by remember { mutableStateOf(p0.month) }
    var extra by remember { mutableStateOf(p0.extra) }
    var company by remember { mutableStateOf(p0.company) }
    val fields = remember {
        linkedMapOf(
            "Salario base" to p0.baseCents, "Complementos" to p0.complementsCents, "Horas extra" to p0.overtimeCents, "Total devengado (bruto)" to p0.grossCents,
            "IRPF" to p0.irpfCents, "Seguridad Social" to p0.socialSecurityCents, "Total deducciones" to p0.deductionsCents, "Líquido a percibir (neto)" to p0.netCents,
        ).mapValues { mutableStateOf(centsText(it.value)) }
    }
    var note by remember { mutableStateOf(p0.note) }
    var toVault by remember { mutableStateOf(false) }
    fun v(k: String) = Money.parse(fields.getValue(k).value)
    Column(Modifier.fillMaxSize().background(AllThisColors.Background).statusBarsPadding().imePadding()) {
        ScreenTopBar(if (p0.id == 0L) "Revisar nómina" else "Nómina", vm::cancelDraft, icon = AllThisIcons.Payslip)
        LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 120.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (p0.id == 0L) item {
                Text(if (d.ocrEmpty) "No se han podido leer importes. Escríbelos a mano: nada se rellena por suposición." else "Comprueba lo leído y corrige lo necesario.",
                    style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(year, { year = it }, "Año", Modifier.weight(1f), number = true)
                    AllThisTextField(company, { company = it }, "Empresa", Modifier.weight(2f))
                }
            }
            item { ChoiceChips((1..12).toList(), month, { PayslipParser.monthName(it).take(3) }, { month = it }) }
            item { SwitchRow("Es una paga extra", extra, { extra = it }) }
            fields.forEach { (label, st) -> item(key = label) { AllThisTextField(st.value, { st.value = it }, "$label (€)", number = true) } }
            item {
                val g = v("Total devengado (bruto)"); val n = v("Líquido a percibir (neto)"); val de = v("Total deducciones")
                if (g != null && n != null && de != null && g - de != n) Text("Bruto − deducciones (${Money.format(g - de)}) no coincide con el neto. Revisa los importes.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Peach)
            }
            item { AllThisTextField(note, { note = it }, "Nota privada (se guarda cifrada)", singleLine = false) }
            p0.documentId?.let { docId -> item {
                SwitchRow("Guardar el documento en la bóveda", toVault, { toVault = it }, subtitle = "Cifrado y con huella para abrirlo. Su título y contenido dejan de aparecer en el buscador.")
                SubtleButton("Ver el documento", { openDocument(docId) }, icon = AllThisIcons.Pdf)
            } }
            item {
                val y = year.toIntOrNull()
                PrimaryButton("Guardar", {
                    vm.savePayslip(p0.copy(year = y ?: return@PrimaryButton, month = month, extra = extra, company = company.trim(),
                        baseCents = v("Salario base"), complementsCents = v("Complementos"), overtimeCents = v("Horas extra"), grossCents = v("Total devengado (bruto)"),
                        irpfCents = v("IRPF"), socialSecurityCents = v("Seguridad Social"), deductionsCents = v("Total deducciones"), netCents = v("Líquido a percibir (neto)"), note = note.trim()), toVault)
                }, Modifier.fillMaxWidth(), enabled = year.toIntOrNull() in 1990..2100)
                if (p0.id != 0L) SubtleButton("Eliminar nómina", { vm.deletePayslip(p0.id); vm.cancelDraft() }, color = AllThisColors.Peach, icon = AllThisIcons.Delete)
            }
        }
    }
}

// ------------------------------------------------------------------ ausencias

private fun LazyListScope.absencesTab(state: WorkState, job: WorkJob, vm: WorkViewModel, onOpen: (Long) -> Unit) {
    val year = LocalDate.now().year
    item(key = "ab-head") {
        AllThisCard(Modifier.fillMaxWidth()) {
            val days = WorkMath.absenceDays(state.absences.map { AbsenceSpan(it.start, it.end, it.reason) }, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))
            Text("Ausencias en $year", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
            Text("${days.values.sum()} días", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
            if (days.isNotEmpty()) Text(days.entries.joinToString(" · ") { (r, n) -> "${if (r.sensitive) "Protegidas" else r.label}: $n" }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            val pending = state.absences.count { it.justification == Justification.PENDING }
            if (pending > 0) Text("$pending con justificante pendiente", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = AllThisColors.Peach)
            Text("AllThis no calcula descuentos en la nómina por ausencias: solo las registra.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
            Row(Modifier.padding(top = 8.dp)) { PrimaryButton("Añadir ausencia", { onOpen(0L) }, icon = AllThisIcons.Add) }
        }
    }
    if (state.absences.isEmpty()) item { EmptyState(AllThisIcons.Absence, "Sin ausencias", "Registra bajas, citas médicas o permisos con sus fechas y justificante.", Modifier.fillMaxWidth()) }
    items(state.absences, key = { "a${it.id}" }) { a ->
        AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp), onClick = { onOpen(a.id) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(if (a.sensitive) AllThisIcons.Lock else AllThisIcons.Absence, AllThisColors.LavenderContainer, AllThisColors.Lavender, size = 38.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    // El motivo de una ausencia sensible no se muestra en la lista.
                    Text(if (a.sensitive) "Ausencia protegida" else a.reasonLabel, style = MaterialTheme.typography.titleSmall)
                    Text("${a.start.text()}${if (a.end != a.start) " → ${a.end.text()}" else ""} · ${a.days} d · ${a.justification.label}" + if (a.isDemo) " · ejemplo" else "",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
        }
    }
}

@Composable
private fun AbsenceEditor(a0: WorkAbsence?, jobId: Long?, vm: WorkViewModel, openDocument: (Long) -> Unit, onDismiss: () -> Unit) {
    val unlocked by UnlockSession.unlocked.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var authError by remember { mutableStateOf<String?>(null) }
    // Una ausencia sensible ya guardada solo se abre tras confirmar la identidad.
    if (a0 != null && a0.sensitive && SENSITIVE_KEY !in unlocked) {
        Sheet(onDismiss) {
            Title("Ausencia protegida")
            Text("Contiene información médica o sensible. Confirma que eres tú para ver el detalle.", color = AllThisColors.InkSoft)
            authError?.let { Text(it, color = AllThisColors.Peach) }
            PrimaryButton("Desbloquear", {
                val act = DeviceAuth.findActivity(context) ?: return@PrimaryButton
                scope.launch { (DeviceAuth.unlock(act, SENSITIVE_KEY, "Ver ausencia protegida", "Confirma que eres tú") as? AuthResult.Error)?.let { authError = it.message } }
            }, icon = AllThisIcons.Fingerprint)
        }
        return
    }
    val base = a0 ?: WorkAbsence(jobId = jobId, start = LocalDate.now(), end = LocalDate.now(), reason = AbsenceReason.PERSONAL)
    var reason by remember { mutableStateOf(base.reason) }
    var custom by remember { mutableStateOf(base.customReason) }
    var start by remember { mutableStateOf(base.start) }
    var end by remember { mutableStateOf(base.end) }
    var just by remember { mutableStateOf(base.justification) }
    var notes by remember { mutableStateOf(base.notes) }
    var doc by remember { mutableStateOf(base.documentId) }
    var sensitive by remember { mutableStateOf(base.sensitive) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> uri?.let { u -> scope.launch { vm.importProof(u)?.let { doc = it } } } }
    Sheet(onDismiss) {
        Title(if (a0 == null) "Nueva ausencia" else "Ausencia")
        FormSection("Motivo") { ChoiceChips(AbsenceReason.entries, reason, { it.label }, { reason = it; if (it.sensitive) sensitive = true }) }
        if (reason == AbsenceReason.CUSTOM) AllThisTextField(custom, { custom = it }, "Describe el motivo")
        FormSection("Desde") { DateTimeRow(start, null, { start = it; if (end.isBefore(it)) end = it }, null) }
        FormSection("Hasta") { DateTimeRow(end, null, { end = it }, null) }
        FormSection("Justificante") { ChoiceChips(Justification.entries, just, { it.label }, { just = it }) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            SubtleButton(if (doc == null) "Adjuntar justificante" else "Cambiar justificante", { picker.launch(arrayOf("application/pdf", "image/*")) }, icon = AllThisIcons.Attach)
            doc?.let { d -> SubtleButton("Ver", { openDocument(d) }, icon = AllThisIcons.Visibility) }
        }
        AllThisTextField(notes, { notes = it }, "Notas privadas (se guardan cifradas)", singleLine = false)
        SwitchRow("Protección reforzada", sensitive, { sensitive = it || reason.sensitive }, enabled = !reason.sensitive,
            subtitle = "Oculta el motivo en listas, buscador y avisos; pide huella para ver el detalle y guarda el justificante en la bóveda.")
        PrimaryButton("Guardar", {
            vm.saveAbsence(base.copy(reason = reason, customReason = custom.trim(), start = start, end = end, justification = just, notes = notes.trim(), documentId = doc, sensitive = sensitive || reason.sensitive))
            onDismiss()
        }, Modifier.fillMaxWidth(), enabled = reason != AbsenceReason.CUSTOM || custom.isNotBlank())
        if (a0 != null) SubtleButton("Eliminar ausencia", { vm.deleteAbsence(a0.id); onDismiss() }, color = AllThisColors.Peach, icon = AllThisIcons.Delete)
    }
}
