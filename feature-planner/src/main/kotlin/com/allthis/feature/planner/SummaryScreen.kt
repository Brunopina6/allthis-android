package com.allthis.feature.planner

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.data.repository.SummaryBlock
import com.allthis.core.data.repository.SummaryKind
import com.allthis.core.data.repository.SummarySection
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.TimePill
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors

/** NODE-RES · Resumen diario: vista previa de hoy y cuándo avisar. Se hace con reglas en el propio móvil, sin IA ni red. */
@Composable
fun SummaryScreen(onBack: () -> Unit, vm: PlannerViewModel = viewModel { PlannerViewModel() }) {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val summary by vm.summary.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val ask = rememberNotificationAsk()
    LaunchedEffect(Unit) { vm.refreshSummary() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        ScreenTopBar("Resumen diario", onBack, icon = AllThisIcons.Today)
        MessagePill(vm.message, message)
        val p = prefs ?: return@Column
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                FormSection("Cuándo") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                SwitchRow("Resumen de la mañana", p.summaryMorning, { v ->
                                    if (v) ask()
                                    vm.setSummary(v, p.summaryMorningMinute, p.summaryEvening, p.summaryEveningMinute)
                                }, subtitle = "Lo de hoy: tareas, rutinas, gestiones, lo que ya toca y la compra")
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Hora", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted, modifier = Modifier.weight(1f))
                            TimePill(p.summaryMorningMinute, { m -> vm.setSummary(p.summaryMorning, m, p.summaryEvening, p.summaryEveningMinute) }, title = "Hora del resumen de la mañana")
                        }
                        SwitchRow("Resumen de la noche", p.summaryEvening, { v ->
                            if (v) ask()
                            vm.setSummary(p.summaryMorning, p.summaryMorningMinute, v, p.summaryEveningMinute)
                        }, subtitle = "Lo hecho hoy, los gastos del día y lo de mañana")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Hora", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted, modifier = Modifier.weight(1f))
                            TimePill(p.summaryEveningMinute, { m -> vm.setSummary(p.summaryMorning, p.summaryMorningMinute, p.summaryEvening, m) }, title = "Hora del resumen de la noche")
                        }
                    }
                }
            }
            SummaryKind.entries.forEach { kind ->
                item(key = kind.name) { PreviewCard(kind, summary?.get(kind)) }
            }
            item {
                FormSection("Apartados") {
                    Column {
                        SummarySection.entries.forEach { s ->
                            SwitchRow(s.label, s.name !in p.summaryOff, { on -> vm.setSummarySection(s.name, on) },
                                subtitle = s.kinds.joinToString(" y ") { if (it == SummaryKind.MORNING) "mañana" else "noche" })
                        }
                    }
                }
            }
            item {
                NoteCard("Solo usa lo que ya tienes en AllThis. Los módulos desactivados o protegidos con huella no aparecen. " +
                    "El tiempo, el correo y el precio de la luz llegarán cuando existan sus nodos.")
            }
        }
    }
}

@Composable
private fun PreviewCard(kind: SummaryKind, blocks: List<SummaryBlock>?) {
    AllThisCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(AllThisIcons.Today, AllThisColors.YellowContainer, AllThisColors.Yellow, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(kind.label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                Text("Vista previa con tus datos de ahora", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
        }
        Spacer(Modifier.size(8.dp))
        when {
            blocks == null -> Text("Preparando…", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            blocks.isEmpty() -> Text("Nada destacado. ¡Buen día!", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
            else -> blocks.forEach { b ->
                Text(b.section.label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.SageDeep, modifier = Modifier.padding(top = 6.dp))
                b.lines.forEach { l -> Text("• $l", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink) }
            }
        }
    }
}

