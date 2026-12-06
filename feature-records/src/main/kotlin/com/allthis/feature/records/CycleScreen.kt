package com.allthis.feature.records

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.data.model.CycleDay
import com.allthis.core.data.model.CycleMood
import com.allthis.core.data.model.CycleSymptom
import com.allthis.core.data.model.Protection
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.organize.CycleFlow
import com.allthis.core.organize.CycleForecast
import com.allthis.core.organize.CycleMath
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

private val monthTitle = DateTimeFormatter.ofPattern("LLLL yyyy", es)

/**
 * NODE-CIC · Ciclo menstrual (0.9.18). Días de periodo con su intensidad, síntomas, estado de ánimo y relaciones
 * sexuales; calendario con el próximo periodo y la ventana fértil ESTIMADOS a partir del propio historial.
 * Datos muy sensibles: solo en el móvil (y en las copias cifradas); se puede proteger con huella.
 */
@Composable
fun CycleScreen(onBack: () -> Unit, vm: CycleViewModel = viewModel { CycleViewModel() }) {
    var editing by remember { mutableStateOf<LocalDate?>(null) }
    val days by vm.days.collectAsStateWithLifecycle()
    val forecast by vm.forecast.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(days) { vm.refresh() }
    BackHandler(enabled = editing != null) { editing = null }
    val byDate = days.orEmpty().associateBy { it.date }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        val e = editing
        if (e != null) {
            ScreenTopBar(dateLong(e), { editing = null }, icon = AllThisIcons.Cycle)
            DayEditor(byDate[e] ?: CycleDay(e), onCancel = { editing = null }, onSave = { vm.save(it) { editing = null } })
        } else {
            ScreenTopBar("Ciclo menstrual", onBack, icon = AllThisIcons.Cycle)
            MessagePill(vm.message, message)
            CycleOverview(vm, byDate, forecast, open = { editing = it })
        }
    }
}

@Composable
private fun CycleOverview(vm: CycleViewModel, byDate: Map<LocalDate, CycleDay>, f: CycleForecast?, open: (LocalDate) -> Unit) {
    val today = remember { vm.today() }
    var month by rememberSaveable { mutableStateOf(YearMonth.from(today)) }
    val reminder by vm.prefs.collectAsStateWithLifecycle()
    val ask = rememberNotificationAsk()
    val periods = remember(byDate) { CycleMath.periods(byDate.mapValues { it.value.flow }) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Anotar hoy", { open(today) }, Modifier.weight(1f), icon = AllThisIcons.Add)
            }
        }
        item { StatusCard(f, today, byDate.isEmpty()) }
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconAction(AllThisIcons.ChevronLeft, "Mes anterior") { month = month.minusMonths(1) }
                    Text(monthTitle.format(month).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = AllThisColors.Ink, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    IconAction(AllThisIcons.ChevronRight, "Mes siguiente") { month = month.plusMonths(1) }
                }
                MonthGrid(month, today, byDate, periods, f, open)
                Legend()
            }
        }
        item {
            NoteCard(
                "Las fechas previstas y los días fértiles son una ESTIMACIÓN a partir de tus ciclos anteriores. Pueden fallar y NO sirven como método anticonceptivo.",
                container = AllThisColors.YellowContainer, tint = AllThisColors.Yellow, icon = AllThisIcons.Warning,
            )
        }
        item {
            FormSection("Aviso") {
                Column {
                    SwitchRow("Avisarme del próximo periodo", reminder.first, { v -> vm.setReminder(v, reminder.second); if (v) ask() },
                        subtitle = "El día antes de la fecha estimada, a las 10:00")
                    if (reminder.first) SwitchRow("Decir de qué es el aviso", reminder.second, { v -> vm.setReminder(true, v) },
                        subtitle = if (reminder.second) "La notificación dirá «Tu periodo podría empezar mañana»" else "La notificación solo dirá «Recordatorio de AllThis»")
                }
            }
        }
        item {
            NoteCard("Todo se guarda solo en este móvil y en tus copias cifradas. No sale en el buscador ni en el widget. Puedes protegerlo con huella en Ajustes → Seguridad.",
                icon = AllThisIcons.Lock)
        }
    }
}

@Composable
private fun StatusCard(f: CycleForecast?, today: LocalDate, empty: Boolean) {
    AllThisCard(Modifier.fillMaxWidth()) {
        if (f == null || f.lastStart == null) {
            CardHeader(AllThisIcons.Cycle, AllThisColors.LavenderContainer, AllThisColors.Lavender, if (empty) "Empieza anotando tu periodo" else "Aún no hay ningún periodo anotado",
                "Toca un día del calendario y marca la intensidad del sangrado. Con dos ciclos completos la estimación usa tu propia media.")
            return@AllThisCard
        }
        val next = f.next.firstOrNull()
        CardHeader(AllThisIcons.Cycle, AllThisColors.PinkContainer, AllThisColors.Pink, "Día ${f.cycleDay} del ciclo",
            "Ciclo medio: ${f.cycleLength} días" + if (f.fromHistory) " (según tu historial)" else " (valor habitual; aún faltan ciclos anotados)")
        Pills {
            next?.let {
                com.allthis.core.designsystem.component.Pill(
                    if (f.lateDays > 0) "Retraso de ${f.lateDays} ${if (f.lateDays == 1) "día" else "días"}" else "Próximo periodo (estimado): ${dateShort(it.period.start, today)} · ${relDays(it.period.start, today)}",
                    container = AllThisColors.PinkContainer, content = AllThisColors.Pink, icon = AllThisIcons.CalendarToday,
                )
                if (f.lateDays == 0) com.allthis.core.designsystem.component.Pill(
                    "Días fértiles (estimado): ${dateShort(it.fertile.start, today)} – ${dateShort(it.fertile.end, today)}",
                    container = AllThisColors.TealContainer, content = AllThisColors.Teal,
                )
            }
        }
    }
}

@Composable
private fun MonthGrid(month: YearMonth, today: LocalDate, byDate: Map<LocalDate, CycleDay>, periods: List<com.allthis.core.organize.Period>, f: CycleForecast?, open: (LocalDate) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        DayOfWeek.entries.forEach {
            Text(it.getDisplayName(TextStyle.NARROW, es).uppercase(), style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkSoft,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        }
    }
    val first = month.atDay(1)
    val offset = first.dayOfWeek.value - 1
    val cells = offset + month.lengthOfMonth()
    val rows = (cells + 6) / 7
    for (r in 0 until rows) {
        Row(Modifier.fillMaxWidth()) {
            for (c in 0 until 7) {
                val idx = r * 7 + c - offset
                Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                    if (idx in 0 until month.lengthOfMonth()) DayCell(first.plusDays(idx.toLong()), today, byDate, periods, f, open)
                }
            }
        }
    }
}

@Composable
private fun DayCell(d: LocalDate, today: LocalDate, byDate: Map<LocalDate, CycleDay>, periods: List<com.allthis.core.organize.Period>, f: CycleForecast?, open: (LocalDate) -> Unit) {
    val day = byDate[d]
    val bleeding = periods.any { d in it } && day?.flow != CycleFlow.NONE && day != null
    val predicted = f != null && !bleeding && d >= today && CycleMath.predictedPeriod(f, d)
    val fertile = f != null && !bleeding && !predicted && f.lateDays == 0 && CycleMath.predictedFertile(f, d)
    val bg: Color = when {
        bleeding -> AllThisColors.Pink
        predicted -> AllThisColors.PinkContainer
        fertile -> AllThisColors.TealContainer
        else -> Color.Transparent
    }
    val fg = when { bleeding -> AllThisColors.OnAccent; predicted -> AllThisColors.Pink; fertile -> AllThisColors.Teal; else -> AllThisColors.Ink }
    val desc = buildList {
        add(dateLong(d))
        if (bleeding) add("periodo: ${day!!.flow.label.lowercase()}")
        if (predicted) add("periodo estimado")
        if (fertile) add("día fértil estimado")
        if (day?.sex == true) add("relaciones sexuales")
    }.joinToString(", ")
    Box(
        Modifier.fillMaxSize().clip(CircleShape).background(bg)
            .then(if (d == today) Modifier.border(2.dp, AllThisColors.SageDark, CircleShape) else if (predicted) Modifier.border(1.dp, AllThisColors.Pink, CircleShape) else Modifier)
            .semantics { contentDescription = desc }
            .pressable { open(d) },
        contentAlignment = Alignment.Center,
    ) {
        Text(d.dayOfMonth.toString(), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (d == today) FontWeight.Bold else FontWeight.Normal), color = fg)
        // Marcas pequeñas: corazón = relaciones; punto = síntomas o notas.
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (day?.sex == true) Box(Modifier.size(6.dp).clip(CircleShape).background(if (bleeding) AllThisColors.OnAccent else AllThisColors.Lavender))
            if (day != null && (day.symptoms.isNotEmpty() || day.mood != null || day.note.isNotBlank())) Box(Modifier.size(6.dp).clip(CircleShape).background(if (bleeding) AllThisColors.OnAccent else AllThisColors.InkSoft))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend() {
    @Composable fun item(color: Color, border: Color?, text: String) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(color).then(if (border != null) Modifier.border(1.dp, border, CircleShape) else Modifier))
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
        }
    }
    FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item(AllThisColors.Pink, null, "Periodo")
        item(AllThisColors.PinkContainer, AllThisColors.Pink, "Periodo estimado")
        item(AllThisColors.TealContainer, null, "Días fértiles (estimado)")
        item(AllThisColors.Lavender, null, "Relaciones")
        item(AllThisColors.InkSoft, null, "Síntomas o notas")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayEditor(initial: CycleDay, onCancel: () -> Unit, onSave: (CycleDay) -> Unit) {
    var flow by rememberSaveable { mutableStateOf(initial.flow) }
    var symptoms by rememberSaveable { mutableStateOf(initial.symptoms.map { it.name }.toSet()) }
    var mood by rememberSaveable { mutableStateOf(initial.mood?.name ?: "") }
    var sex by rememberSaveable { mutableStateOf(initial.sex) }
    var protection by rememberSaveable { mutableStateOf(initial.protection?.name ?: "") }
    var note by rememberSaveable { mutableStateOf(initial.note) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            FormSection("Sangrado") { ChoiceChips(CycleFlow.entries, flow, { it.label }, { flow = it }) }
        }
        item {
            FormSection("Síntomas") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CycleSymptom.entries.forEach { s ->
                        val on = s.name in symptoms
                        Toggle(s.label, on) { symptoms = if (on) symptoms - s.name else symptoms + s.name }
                    }
                }
            }
        }
        item {
            FormSection("Estado de ánimo") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CycleMood.entries.forEach { m -> Toggle(m.label, mood == m.name) { mood = if (mood == m.name) "" else m.name } }
                }
            }
        }
        item {
            FormSection("Relaciones sexuales") {
                Column {
                    SwitchRow("Hubo relaciones este día", sex, { sex = it })
                    if (sex) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Protection.entries.forEach { p -> Toggle(p.label, protection == p.name) { protection = if (protection == p.name) "" else p.name } }
                    }
                }
            }
        }
        item { FormSection("Nota") { AllThisTextField(note, { note = it }, "Nota", singleLine = false, minLines = 2) } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SubtleButton("Cancelar", onCancel)
                PrimaryButton("Guardar", {
                    onSave(initial.copy(
                        flow = flow,
                        symptoms = symptoms.mapNotNull { runCatching { CycleSymptom.valueOf(it) }.getOrNull() }.toSet(),
                        mood = mood.takeIf { it.isNotBlank() }?.let { CycleMood.valueOf(it) },
                        sex = sex, protection = if (sex) protection.takeIf { it.isNotBlank() }?.let { Protection.valueOf(it) } else null,
                        note = note.trim(),
                    ))
                }, Modifier.weight(1f))
            }
        }
        item { Text("Si dejas el día sin nada anotado, se borra.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
    }
}

@Composable
private fun Toggle(label: String, on: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = on, onClick = onClick, label = { Text(label) },
        shape = RoundedCornerShape(50),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = AllThisColors.SageContainer, selectedLabelColor = AllThisColors.SageDeep,
            containerColor = AllThisColors.Surface, labelColor = AllThisColors.Ink,
        ),
    )
}
