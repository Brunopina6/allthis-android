package com.allthis.feature.countdown

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.common.time.CountdownMath
import com.allthis.core.common.time.DateText
import com.allthis.core.data.model.AlertMode
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.EventAlert
import com.allthis.core.data.model.EventStatus
import com.allthis.core.data.repository.EventCycle
import com.allthis.core.designsystem.capsule.CelebrationBurst
import com.allthis.core.designsystem.capsule.HorizontalCapsule
import com.allthis.core.designsystem.capsule.VerticalCapsule
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.component.rememberNow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.icon.EventIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import com.allthis.core.designsystem.theme.LocalVisualPrefs

@Composable
fun CountdownDetailScreen(
    id: Long,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    vm: CountdownDetailViewModel = viewModel(key = "detail-$id") { CountdownDetailViewModel(id) },
) {
    val event by vm.event.collectAsStateWithLifecycle()
    val alerts by vm.alerts.collectAsStateWithLifecycle()
    val cycles by vm.cycles.collectAsStateWithLifecycle()
    val e = event ?: run { Box(Modifier.fillMaxSize().background(AllThisColors.Background)); return }
    val wantSeconds = e.showSeconds || LocalVisualPrefs.current.showSeconds
    val now by rememberNow(if (wantSeconds) 1_000 else 30_000)
    var confirmDelete by remember { mutableStateOf(false) }
    CountdownDetailContent(
        e, alerts, cycles, now, wantSeconds,
        onBack = onBack, onEdit = { onEdit(id) }, onStop = vm::stop, onPin = vm::setPinned, onAlarms = vm::setAlarms,
        onDisableRecurrence = vm::disableRecurrence, onReactivate = vm::reactivate, onDelete = { confirmDelete = true },
    )
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("¿Eliminar acontecimiento?") },
            text = { Text("Se eliminarán «${e.title}», sus avisos y su historial. Esta acción no se puede deshacer.") },
            confirmButton = { TextButton({ confirmDelete = false; vm.delete(onBack) }) { Text("Eliminar", color = AllThisColors.Danger) } },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
fun CountdownDetailContent(
    e: CountdownEvent,
    alerts: List<EventAlert>,
    cycles: List<EventCycle>,
    now: Long,
    showSeconds: Boolean,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onStop: () -> Unit,
    onPin: (Boolean) -> Unit,
    onAlarms: (Boolean) -> Unit,
    onDisableRecurrence: () -> Unit,
    onReactivate: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = EventPalettes.byKey(e.colorKey)
    val progress = e.progress(now)
    val reached = now >= e.targetAt && e.status == EventStatus.ACTIVE
    val occ = e.occurrenceLocal()
    val r = CountdownMath.remaining(e.targetAt, now)
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to palette.container, 0.45f to AllThisColors.Background))) {
        if (reached) CelebrationBurst(trigger = "${e.id}-${e.cycleIndex}")
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
            ScreenTopBar("", onBack) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(999.dp)).pressable { onPin(!e.pinned) }, contentAlignment = Alignment.Center) {
                    Icon(AllThisIcons.Pin, if (e.pinned) "Desfijar" else "Fijar", tint = if (e.pinned) AllThisColors.SageDark else AllThisColors.InkMuted)
                }
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(999.dp)).pressable(onClick = onEdit), contentAlignment = Alignment.Center) {
                    Icon(AllThisIcons.Edit, "Editar", tint = AllThisColors.Ink)
                }
            }
            // Cabecera con cápsula ampliada
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    EventThumb(e, 72.dp)
                    Spacer(Modifier.height(14.dp))
                    Text(e.title, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                    Spacer(Modifier.height(4.dp))
                    Text("${DateText.weekdayLong(occ.toLocalDate())} · ${DateText.time(occ)}", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkSoft)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (e.isRecurring) Pill(e.recurrence.type.label, container = AllThisColors.Surface.copy(alpha = 0.7f), icon = AllThisIcons.Repeat)
                        if (e.category.isNotBlank()) Pill(e.category, container = AllThisColors.Surface.copy(alpha = 0.7f))
                    }
                }
                VerticalCapsule(progress, palette, Modifier.size(width = 104.dp, height = 236.dp))
            }
            Spacer(Modifier.height(18.dp))
            // Tiempo restante
            AllThisCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                if (e.status == EventStatus.COMPLETED || reached) {
                    RemainingText(e, now, big = true)
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        TimeUnitBox(r.days, "días"); TimeUnitBox(r.hours, "horas"); TimeUnitBox(r.minutes, "min")
                        if (showSeconds) TimeUnitBox(r.seconds, "seg")
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HorizontalCapsule(progress, palette, Modifier.weight(1f).height(16.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("${CountdownMath.percent(progress)}%", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                }
                if (!reached && e.status != EventStatus.COMPLETED) {
                    val scale = CountdownMath.scaleDays(e.targetAt, now)
                    Text(
                        "Medidor sobre $scale días" + if (scale > CountdownMath.YEAR_DAYS) " (${scale / CountdownMath.YEAR_DAYS} años)" else " (1 año)",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Ciclo desde ${DateText.shortDay(DateText.local(e.startAt, e.zone).toLocalDate())} · Fase: ${CountdownMath.stage(progress).label}",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted,
                )
                if (reached) {
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton(
                        if (e.isRecurring) "Detener y empezar el siguiente ciclo" else "Detener y marcar como completado",
                        onStop, Modifier.fillMaxWidth(), icon = AllThisIcons.Check,
                    )
                    Text(
                        if (e.isRecurring) "Si no lo detienes, el siguiente ciclo empezará automáticamente en 24 h." else "Si no lo detienes, se marcará como completado automáticamente en 24 h.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp),
                    )
                }
                if (e.status == EventStatus.COMPLETED) {
                    Spacer(Modifier.height(10.dp))
                    Text("Para reactivarlo, edita la fecha y elige una futura.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    SubtleButton("Editar fecha", onEdit, icon = AllThisIcons.Edit)
                }
            }
            if (e.description.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                AllThisCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                    Text("Descripción", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkMuted)
                    Spacer(Modifier.height(4.dp))
                    Text(e.description, style = MaterialTheme.typography.bodyLarge)
                }
            }
            // Avisos
            Spacer(Modifier.height(12.dp))
            AllThisCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(AllThisIcons.Alarm, palette.container, palette.accent, size = 38.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Avisos", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
                }
                if (alerts.isEmpty()) Text("Sin avisos configurados.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
                alerts.forEach { a ->
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (a.mode == AlertMode.ALARM) AllThisIcons.Alarm else AllThisIcons.Bell, null, tint = if (e.alarmsEnabled) AllThisColors.Bell else AllThisColors.InkMuted, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(a.offset.describe(), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), color = if (e.alarmsEnabled) AllThisColors.Ink else AllThisColors.InkMuted)
                        Text(if (a.mode == AlertMode.ALARM) "Alarma" else "Notificación", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = AllThisColors.Outline)
                SwitchRow("Avisos activos", e.alarmsEnabled, onAlarms, subtitle = "Desactivarlos no elimina el acontecimiento ni detiene su repetición")
                if (e.isRecurring) SubtleButton("Desactivar repetición (mantener solo esta fecha)", onDisableRecurrence, icon = AllThisIcons.Repeat)
            }
            if (cycles.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                AllThisCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                    Text("Historial de ciclos", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                    cycles.take(10).forEach { c ->
                        Row(Modifier.padding(top = 8.dp)) {
                            Text(DateText.longDate(DateText.local(c.targetAt, e.zone).toLocalDate()), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Text(when (c.reason) { "STOPPED" -> "Detenido"; "AUTO" -> "Automático"; else -> "Completado" }, style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            SubtleButton("Eliminar acontecimiento", onDelete, Modifier.padding(horizontal = 16.dp), color = AllThisColors.Danger, icon = AllThisIcons.Delete)
        }
    }
}

@Composable
private fun TimeUnitBox(value: Long, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$value", style = MaterialTheme.typography.displayMedium, color = AllThisColors.Ink)
        Text(label, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
    }
}

internal val unusedPadding = PaddingValues(0.dp)
