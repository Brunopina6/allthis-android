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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.capsule.LiquidPill
import com.allthis.core.designsystem.capsule.PillLook
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ColorDot
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.icon.EventIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import com.allthis.ios.data.Alerts
import com.allthis.ios.data.AppData
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Countdowns
import com.allthis.ios.data.Format
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.Store

// ---------- Cuentas atrás: lista con cápsula, pasadas y editor completo ----------

@Composable
internal fun CountdownsScreen(data: AppData, store: Store, onEdit: (String?) -> Unit, back: () -> Unit) {
    // Se refresca cada minuto mientras la pantalla está abierta.
    var now by remember { mutableStateOf(Format.nowLocal()) }
    // Con «Mostrar segundos» (Ajustes), cada segundo.
    androidx.compose.runtime.LaunchedEffect(data.showSeconds) { now = Format.nowLocal(); while (true) { kotlinx.coroutines.delay(if (data.showSeconds) 1_000 else 60_000); now = Format.nowLocal() } }
    val upcoming = data.events.filterNot { Countdowns.isPast(it, now) }
        .sortedWith(compareByDescending<CountdownEvent> { it.pinned }.thenBy { Countdowns.next(it, now)?.toString() ?: "" }.thenBy { it.time ?: "" })
    val past = data.events.filter { Countdowns.isPast(it, now) }.sortedByDescending { it.date }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Cuentas atrás", back, icon = AllThisIcons.Countdown) {
            IconButton({ onEdit(null) }) { Icon(AllThisIcons.Add, "Nueva cuenta atrás", tint = AllThisColors.SageDark) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (data.events.isEmpty()) item(key = "vacio") {
                EmptyState(AllThisIcons.Countdown, "Sin cuentas atrás", "Añade un viaje, un cumpleaños o lo que estés esperando.") {
                    PrimaryButton("Añadir cuenta atrás", { onEdit(null) }, Modifier.testTag("anadir-evento"))
                }
            }
            items(upcoming, key = { it.id }) { e -> CountdownCard(e, now, data.showSeconds, { onEdit(e.id) }) { store.togglePinEvent(e.id) } }
            if (past.isNotEmpty()) {
                item(key = "pasados") { Text("Pasados (${past.size})", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp)) }
                items(past, key = { it.id }) { e ->
                    AllThisCard(Modifier.fillMaxWidth(), onClick = { onEdit(e.id) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val pal = EventPalettes.byKey(e.color)
                            Icon(EventIcons.byKey(e.icon), null, tint = pal.accent, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                                Text("${Countdowns.remainingText(e, now)} · ${Countdowns.whenText(e, now)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountdownCard(e: CountdownEvent, now: kotlinx.datetime.LocalDateTime, seconds: Boolean, onOpen: () -> Unit, onPin: () -> Unit) {
    val pal = EventPalettes.byKey(e.color)
    AllThisCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        LiquidPill(
            progress = Countdowns.progress(e, now), liquidTop = pal.liquidTop, liquidBottom = pal.liquidBottom,
            look = PillLook.GLASS, rim = pal.accent, glow = pal.liquidTop,
            modifier = Modifier.fillMaxWidth().height(118.dp), contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(EventIcons.byKey(e.icon), null, tint = AllThisColors.Ink, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(e.title, color = AllThisColors.Ink, style = MaterialTheme.typography.titleMedium)
                }
                Text(Countdowns.remainingText(e, now), color = AllThisColors.Ink, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
                if (seconds) Countdowns.clockText(e, now)?.let {
                    Text(it, color = AllThisColors.Ink, style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("segundos-${e.id}"))
                }
                Text(Countdowns.whenText(e, now), color = AllThisColors.Ink, style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val n = (e.alerts ?: Alerts.legacy).size
            Text(if (n == 0) "Sin avisos" else "$n aviso${if (n == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
            IconButton(onPin) {
                Icon(if (e.pinned) AllThisIcons.StarFilled else AllThisIcons.Star, if (e.pinned) "Quitar del Inicio: ${e.title}" else "Destacar en Inicio: ${e.title}",
                    tint = if (e.pinned) pal.accent else AllThisColors.InkMuted)
            }
        }
    }
}

@Composable
internal fun CountdownEditScreen(event: CountdownEvent?, data: AppData, store: Store, onBack: () -> Unit) {
    var title by remember { mutableStateOf(event?.title.orEmpty()) }
    var date by remember { mutableStateOf(event?.date) }
    var time by remember { mutableStateOf(event?.time) }
    var icon by remember { mutableStateOf(event?.icon ?: "event") }
    var color by remember { mutableStateOf(event?.color ?: "sage") }
    var pinned by remember { mutableStateOf(event?.pinned ?: false) }
    var repeat by remember { mutableStateOf(event?.repeat ?: Repeat.NONE) }
    var every by remember { mutableStateOf(event?.every ?: 1) }
    var note by remember { mutableStateOf(event?.note.orEmpty()) }
    var alerts by remember { mutableStateOf((if (event == null) listOf("0", "1d") else event.alerts ?: Alerts.legacy).toSet()) }
    var custom by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (event == null) "Nueva cuenta atrás" else "Editar cuenta atrás", onBack) {
            if (event != null) IconButton({ confirmDelete = true }) { Icon(AllThisIcons.Delete, "Borrar cuenta atrás", tint = AllThisColors.Danger) }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AllThisTextField(title, { title = it }, "Nombre del acontecimiento", Modifier.fillMaxWidth().testTag("evento-titulo"))
            AllThisCard(Modifier.fillMaxWidth()) {
                DateField("Fecha", date, { date = it })
                Spacer(Modifier.height(8.dp))
                TimeField("Hora (opcional)", time, { time = it })
                Hint(if (time == null) "Sin hora cuenta por días; los avisos llegan a las ${data.reminderHour}:00." else "Hora local del iPhone; si cambia la hora (verano/invierno) se mantiene a las $time.")
                Spacer(Modifier.height(8.dp))
                Text("Repetir", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Spacer(Modifier.height(6.dp))
                RepeatPicker(repeat, every) { r, n -> repeat = r; every = n }
                if (repeat == Repeat.MONTHLY || repeat == Repeat.YEARLY) Hint("Si el día no existe (31, 29 de febrero) se usa el último día del mes, sin perder el día original.")
            }
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("Icono", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Spacer(Modifier.height(6.dp))
                val pal = EventPalettes.byKey(color)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EventIcons.all.forEach { entry ->
                        val sel = entry.key == icon
                        Box(
                            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(if (sel) pal.container else AllThisColors.Surface)
                                .border(if (sel) 2.dp else 1.dp, if (sel) pal.accent else AllThisColors.Outline, RoundedCornerShape(14.dp))
                                .pressable { icon = entry.key }.semantics { contentDescription = "Icono ${entry.label}" },
                            contentAlignment = Alignment.Center,
                        ) { Icon(entry.icon, null, tint = if (sel) pal.accent else AllThisColors.InkSoft, modifier = Modifier.size(22.dp)) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Color", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EventPalettes.all.forEach { p -> ColorDot(p.accent, p.key == color, { color = p.key }, Modifier.semantics { contentDescription = "Color ${p.label}" }) }
                }
            }
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("Avisos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Spacer(Modifier.height(6.dp))
                val options = (Alerts.presets + alerts.filter { it !in Alerts.presets }.sortedBy { Alerts.parse(it)?.first ?: 0 })
                ToggleChips(options, alerts, { Alerts.label(it) }, { c -> alerts = if (c in alerts) alerts - c else alerts + c })
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AllThisTextField(custom, { custom = it.filter { ch -> ch.isDigit() }.take(3) }, "Otro: días antes", Modifier.weight(1f).testTag("aviso-dias"), number = true)
                    Spacer(Modifier.width(8.dp))
                    SubtleButton("Añadir", { custom.toIntOrNull()?.let { n -> alerts = alerts + Alerts.days(n) }; custom = "" })
                }
                if (!data.remindersOn) Text("Los avisos están apagados: actívalos en Ajustes › Avisos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger)
                Hint(iosNotice)
            }
            AllThisCard(Modifier.fillMaxWidth()) {
                SwitchRow("Destacar en Inicio", pinned, { pinned = it }, subtitle = "Sale primero en «Próximos eventos».")
                AllThisTextField(note, { note = it }, "Nota (opcional)", Modifier.fillMaxWidth(), singleLine = false, minLines = 2)
            }
            if (event != null) Hint("La cápsula se llena desde ${Format.date(event.start)} (o desde la vez anterior, si se repite). Editar no la vacía.")
            PrimaryButton("Guardar", {
                val d = date ?: return@PrimaryButton
                store.saveCountdown(
                    (event ?: CountdownEvent("", "", "", d)).copy(
                        title = title, date = d, time = time, icon = icon, color = color, pinned = pinned, repeat = repeat, every = every, note = note,
                        alerts = alerts.sortedBy { c -> Alerts.parse(c)?.let { (n, u) -> n * when (u) { "min" -> 1; "h" -> 60; "w" -> 7 * 1440; "m" -> 30 * 1440; else -> 1440 } } ?: 0 },
                    ),
                )
                onBack()
            }, Modifier.fillMaxWidth().testTag("guardar-evento"), enabled = title.isNotBlank() && date != null)
        }
    }
    if (confirmDelete && event != null) ConfirmDelete("¿Borrar la cuenta atrás «${event.title}»?", { store.deleteEvent(event.id); confirmDelete = false; onBack() }, { confirmDelete = false })
}
