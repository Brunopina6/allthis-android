package com.allthis.feature.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.common.time.CountdownMath
import com.allthis.core.common.time.DateText
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.prefs.HomeSection
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.SectionHeader
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import com.allthis.core.designsystem.theme.HomePalette
import com.allthis.core.designsystem.theme.HomePalettes
import java.time.LocalDate
import java.time.ZoneId

/**
 * VISTA PREVIA del nuevo diseño de Inicio (docs/design/propuesta-logotipo-inicio.png), pendiente del visto bueno del
 * propietario. Se activa desde el menú ⋮ de Inicio y no cambia ningún dato; el diseño actual sigue siendo el normal.
 * Saludo con anillo de progreso del día, botones rápidos, cuentas atrás en fichas de color y después lo de siempre.
 */
internal fun LazyListScope.previewHome(
    state: DashboardState,
    now: Long,
    today: LocalDate,
    zone: ZoneId,
    actions: DashboardActions,
    onToggleTask: (Long, Boolean) -> Unit,
    onLoadDemo: () -> Unit,
    restoreOffer: RestoreOffer?,
    palette: HomePalette,
    onPalette: (String) -> Unit,
    onLeavePreview: () -> Unit,
) {
    item(key = "preview-note") { PreviewNote(palette, onPalette, onLeavePreview) }
    if (!state.isEmpty && state.loaded) item(key = "p-greeting") { RingGreeting(state, now, today, zone, palette) }
    item(key = "p-quick") { QuickChips(actions, palette) }
    restoreOffer?.takeIf { it.createdAt != null || state.isEmpty }?.let { o -> item { RestoreOfferCard(o) } }
    if (state.isEmpty) item { WelcomeCard(actions.createEvent, onLoadDemo) }
    if (state.locked.isNotEmpty()) item(key = "locked") { LockedContentCard(state.locked) }
    val events = state.activeEvents.filter { it.targetAt >= now }.sortedWith(compareBy({ !it.pinned }, { it.targetAt })).take(2)
    if (events.isNotEmpty()) item(key = "p-countdowns") { CountdownTiles(events, now, actions, palette) }
    state.prefs.homeOrder.filter { it !in state.prefs.hiddenSections }.forEach { section ->
        when (section) {
            HomeSection.TODAY -> item(key = "today") { TodayCard(state.tasks, today, zone, onToggleTask, actions) }
            HomeSection.FINANCE -> state.finance?.let { g -> item(key = "finance") { FinanceGlanceCard(g) { actions.openModule(ModuleIds.FINANCES) } } }
            HomeSection.MODULES -> item(key = "modules") { ModuleGrid(state.tiles) { t -> t.open?.let(actions.openTarget) ?: actions.openArea(t.id) } }
            // Las fichas de cuentas atrás sustituyen a «Próximos eventos» y a las destacadas.
            HomeSection.UPCOMING, HomeSection.COUNTDOWNS -> Unit
        }
    }
}

@Composable
private fun PreviewNote(palette: HomePalette, onPalette: (String) -> Unit, onLeave: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AllThisColors.Surface).border(1.dp, AllThisColors.Outline, RoundedCornerShape(16.dp)).padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(AllThisIcons.AI, null, tint = palette.accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Diseño nuevo en prueba", style = MaterialTheme.typography.labelLarge, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
            SubtleButton("Volver al actual", onLeave, color = palette.deep)
        }
        // Colores para comparar: todos claros y pastel.
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HomePalettes.all.forEach { p -> PaletteChip(p, p.key == palette.key) { onPalette(p.key) } }
        }
    }
}

@Composable
private fun PaletteChip(p: HomePalette, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.clip(shape).background(if (selected) p.container else AllThisColors.Surface).border(if (selected) 1.5.dp else 1.dp, if (selected) p.accent else AllThisColors.Outline, shape)
            .pressable(onClick = onClick).semantics { contentDescription = "Colores " + p.name + if (selected) ", elegidos" else "" }.padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(20.dp).clip(androidx.compose.foundation.shape.CircleShape).background(p.accent))
        Spacer(Modifier.width(6.dp))
        Text(p.name, style = MaterialTheme.typography.labelLarge, color = if (selected) p.deep else AllThisColors.InkSoft)
    }
}

/** Saludo con un anillo que se llena con lo hecho hoy (tareas y recordatorios de hoy). */
@Composable
private fun RingGreeting(state: DashboardState, now: Long, today: LocalDate, zone: ZoneId, palette: HomePalette) {
    val hour = DateText.local(now, zone).hour
    val greeting = when (hour) { in 6..12 -> "Buenos días"; in 13..20 -> "Buenas tardes"; else -> "Buenas noches" }
    val todays = state.tasks.filter { t -> t.dueAt?.let { DateText.local(it, zone).toLocalDate() == today } == true }
    val done = todays.count { it.done }
    val total = todays.size
    val next = state.activeEvents.filter { it.targetAt >= now }.minByOrNull { it.targetAt }
    val summary = buildList {
        add(when {
            total == 0 -> "Nada pendiente para hoy"
            done == total -> "Todo hecho hoy"
            done == 0 -> if (total == 1) "1 cosa para hoy" else "$total cosas para hoy"
            else -> "$done de $total hechas hoy"
        })
        next?.let { e ->
            val days = java.time.temporal.ChronoUnit.DAYS.between(today, DateText.local(e.targetAt, zone).toLocalDate())
            add("${e.title} " + when (days) { 0L -> "es hoy"; 1L -> "mañana"; else -> "en $days días" })
        }
    }.joinToString(" · ")
    val shape = RoundedCornerShape(26.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(palette.container).border(1.dp, palette.containerBorder, shape).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fraction = if (total == 0) 1f else done / total.toFloat()
        Box(Modifier.size(76.dp).semantics { contentDescription = if (total == 0) "Sin tareas hoy" else "$done de $total hechas hoy" }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(76.dp)) {
                val w = 9.dp.toPx()
                val inset = w / 2
                val arc = Size(size.width - w, size.height - w)
                drawArc(androidx.compose.ui.graphics.Color.White, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(w))
                drawArc(palette.accent, -90f, 360f * fraction, false, Offset(inset, inset), arc, style = Stroke(w, cap = StrokeCap.Round))
            }
            if (total == 0) Icon(AllThisIcons.Check, null, tint = palette.deep, modifier = Modifier.size(28.dp))
            else Text("$done/$total", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = palette.deep)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(greeting, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = palette.deep)
            Spacer(Modifier.height(2.dp))
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun QuickChips(actions: DashboardActions, palette: HomePalette) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuickChip("Tarea", AllThisIcons.Reminders, palette, actions.createTask)
        QuickChip("Gasto", AllThisIcons.Wallet, palette, actions.createExpense)
        QuickChip("Nota", AllThisIcons.Notes, palette, actions.createNote)
        QuickChip("Cuenta atrás", AllThisIcons.Countdown, palette, actions.createEvent)
    }
}

@Composable
private fun QuickChip(label: String, icon: ImageVector, palette: HomePalette, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.clip(shape).background(AllThisColors.Surface).border(1.dp, AllThisColors.Outline, shape).pressable(onClick = onClick)
            .semantics { contentDescription = "Añadir ${label.lowercase()}" }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = palette.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = palette.deep)
    }
}

/** Las dos cuentas atrás más cercanas (primero las fijadas) en fichas del color de cada una. */
@Composable
private fun CountdownTiles(events: List<CountdownEvent>, now: Long, actions: DashboardActions, palette: HomePalette) {
    AllThisCard(Modifier.fillMaxWidth()) {
        SectionHeader(AllThisIcons.Countdown, "Cuentas atrás", iconTint = palette.accent) {
            SubtleButton("Ver todo", actions.openCountdowns, color = palette.deep)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            events.forEach { e -> CountdownTile(e, now, Modifier.weight(1f)) { actions.openEvent(e.id) } }
            if (events.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun CountdownTile(e: CountdownEvent, now: Long, modifier: Modifier, onClick: () -> Unit) {
    val palette = EventPalettes.byKey(e.colorKey)
    val r = CountdownMath.remaining(e.targetAt, now)
    val progress = e.progress(now).coerceIn(0f, 1f)
    val (big, unit) = when {
        r.reached -> "¡Hoy!" to ""
        r.days >= 1 -> "${r.days}" to DateText.plural(r.days, "día", "días")
        r.hours >= 1 -> "${r.hours}" to "h"
        else -> "${r.minutes}" to "min"
    }
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(palette.container).pressable(onClick = onClick).padding(16.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(big, style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold), color = palette.accent)
            if (unit.isNotBlank()) Text(" $unit", style = MaterialTheme.typography.titleMedium, color = palette.accent, modifier = Modifier.padding(bottom = 5.dp))
        }
        Text(e.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(50)).background(androidx.compose.ui.graphics.Color.White)) {
            Box(Modifier.fillMaxWidth(progress).height(7.dp).clip(RoundedCornerShape(50)).background(palette.accent.copy(alpha = 0.75f)))
        }
    }
}

