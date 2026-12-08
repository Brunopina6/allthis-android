package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.data.AppData
import com.allthis.ios.data.DailySummary
import com.allthis.ios.data.Format
import com.allthis.ios.data.HourMin
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.Store
import com.allthis.ios.data.SummaryKind
import com.allthis.ios.data.SummarySection

// ───────────────────────────── Resumen diario ─────────────────────────────

/**
 * Resumen de la mañana y de la noche (como Android, SummaryScreen): vista previa con los datos de ahora, cuándo avisar
 * y qué apartados incluir. Se hace con reglas en el propio iPhone, sin IA ni red; nunca incluye datos de salud.
 */
@Composable
fun DailyScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var warn by remember { mutableStateOf<String?>(null) }
    val today = Format.today()
    // Activar pide permiso de avisos; si iOS no lo da, se queda apagado y se explica.
    fun turnOn(set: (Boolean) -> Unit) = Notifier.requestPermission { ok ->
        if (ok) { set(true); warn = null } else warn = "El iPhone no deja avisar. Actívalo en Ajustes › Notificaciones."
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Resumen diario", onBack, icon = nodeStyle("agenda.daily").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                FormSection("Cuándo") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SummarySwitch("Resumen de la mañana", "Lo de hoy: tareas, acontecimientos, rutinas, gestiones, compra y documentos que caducan.",
                            data.dailyOn, "resumen-diario") { on -> if (on) turnOn(store::setDaily) else store.setDaily(false) }
                        if (data.dailyOn) TimeField("Hora", HourMin.ofMinutes(data.dailyHour * 60 + data.dailyMinute),
                            { t -> HourMin.parse(t)?.let { store.setMorningTime(it.hour, it.minute) } }, Modifier.testTag("hora-manana"), allowClear = false)
                        SummarySwitch("Resumen de la noche", "Lo hecho hoy, los gastos del día y lo de mañana.",
                            data.eveningOn, "resumen-noche") { on -> if (on) turnOn(store::setEvening) else store.setEvening(false) }
                        if (data.eveningOn) TimeField("Hora", HourMin.ofMinutes(data.eveningHour * 60 + data.eveningMinute),
                            { t -> HourMin.parse(t)?.let { store.setEveningTime(it.hour, it.minute) } }, Modifier.testTag("hora-noche"), allowClear = false)
                        warn?.let { Text(it, color = AllThisColors.Danger) }
                        Hint("Solo avisa los días en que hay algo. " + iosNotice.substringBefore(" Para que lleguen"))
                    }
                }
            }
            SummaryKind.entries.forEach { kind ->
                item(key = kind.name) { PreviewCard(kind, DailySummary.build(data, kind, today)) }
            }
            item {
                FormSection("Apartados") {
                    Column {
                        SummarySection.entries.forEach { s ->
                            SummarySwitch(s.label, s.kinds.joinToString(" y ") { if (it == SummaryKind.MORNING) "Mañana" else "Noche" },
                                s.name !in data.summaryOff, "apartado-${s.name}") { on -> store.setSummarySection(s.name, on) }
                        }
                    }
                }
            }
            item {
                Hint("Solo usa lo que ya tienes en AllThis, calculado en el iPhone. Nunca incluye medicación, citas médicas, el ciclo ni tu ficha de emergencia.")
            }
        }
    }
}

@Composable
private fun SummarySwitch(title: String, subtitle: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = ThemeState.current.accent), modifier = Modifier.testTag(tag))
    }
}

@Composable
private fun PreviewCard(kind: SummaryKind, blocks: List<com.allthis.ios.data.SummaryBlock>) {
    AllThisCard(Modifier.fillMaxWidth().testTag("vista-${kind.name}")) {
        Text(kind.label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Text("Vista previa con tus datos de ahora", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        Spacer(Modifier.height(6.dp))
        if (blocks.isEmpty()) Text("Nada destacado. ¡Buen día!", color = AllThisColors.InkSoft)
        else blocks.forEach { b ->
            Text(b.section.label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = ThemeState.current.accent, modifier = Modifier.padding(top = 6.dp))
            b.lines.forEach { l -> Text("• $l", color = AllThisColors.Ink) }
        }
    }
}
