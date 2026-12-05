package com.allthis.feature.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.common.time.CountdownMath
import com.allthis.core.common.time.DateText
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.prefs.HomeSection
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.component.softShadow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import com.allthis.core.designsystem.theme.HomePalette
import com.allthis.core.designsystem.theme.HomePalettes
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.time.format.TextStyle as DateStyle

/**
 * VISTA PREVIA del nuevo diseño de Inicio, pendiente del visto bueno del propietario. Se activa desde el menú ⋮ y no
 * cambia ningún dato; el diseño actual sigue siendo el normal.
 *
 * Lenguaje «editorial»: fecha en versalitas, saludo grande en serif, un único color de acento usado con mesura,
 * tarjetas blancas sin borde con sombra muy suave, etiquetas de sección pequeñas y espaciadas, y mucho aire.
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
    item(key = "p-controls") { PreviewControls(palette, onPalette, onLeavePreview) }
    item(key = "p-hero") { Hero(state, now, today, zone, palette) }
    item(key = "p-quick") { QuickActions(actions, palette) }
    restoreOffer?.takeIf { it.createdAt != null || state.isEmpty }?.let { o -> item { RestoreOfferCard(o) } }
    if (state.isEmpty) item { WelcomeCard(actions.createEvent, onLoadDemo) }
    if (state.locked.isNotEmpty()) item(key = "locked") { LockedContentCard(state.locked) }
    val events = state.activeEvents.filter { it.targetAt >= now }.sortedWith(compareBy({ !it.pinned }, { it.targetAt })).take(2)
    if (events.isNotEmpty()) item(key = "p-countdowns") {
        Column {
            SectionLabel("Próximamente", "Ver todo", palette, actions.openCountdowns)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                events.forEach { e -> CountdownCard(e, now, Modifier.weight(1f)) { actions.openEvent(e.id) } }
                if (events.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    state.prefs.homeOrder.filter { it !in state.prefs.hiddenSections }.forEach { section ->
        when (section) {
            HomeSection.TODAY -> item(key = "p-today") { TodayList(state.tasks, today, zone, palette, onToggleTask, actions) }
            HomeSection.FINANCE -> state.finance?.let { g ->
                item(key = "finance") {
                    Column { SectionLabel("Tus finanzas", null, palette) {}; FinanceGlanceCard(g) { actions.openModule(ModuleIds.FINANCES) } }
                }
            }
            HomeSection.MODULES -> item(key = "modules") {
                Column { SectionLabel("Tus áreas", null, palette) {}; ModuleGrid(state.tiles) { t -> t.open?.let(actions.openTarget) ?: actions.openArea(t.id) } }
            }
            // «Próximamente» sustituye a «Próximos eventos» y a las cuentas atrás destacadas.
            HomeSection.UPCOMING, HomeSection.COUNTDOWNS -> Unit
        }
    }
}

private val Serif = FontFamily.Serif
private val Es: Locale = Locale.forLanguageTag("es-ES")
private val Caps = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.6.sp)
private val CardShape = RoundedCornerShape(24.dp)
private fun Modifier.quietCard() = this.softShadow(6.dp, CardShape).clip(CardShape).background(AllThisColors.Surface)

/** Controles discretos de la prueba: un punto por paleta para comparar y «Salir». */
@Composable
private fun PreviewControls(palette: HomePalette, onPalette: (String) -> Unit, onLeave: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("DISEÑO EN PRUEBA", style = Caps, color = AllThisColors.InkMuted)
        Spacer(Modifier.width(10.dp))
        HomePalettes.all.forEach { p ->
            val sel = p.key == palette.key
            Box(
                Modifier.size(32.dp).clip(CircleShape).pressable { onPalette(p.key) }
                    .semantics { contentDescription = "Colores ${p.name}"; role = Role.RadioButton; stateDescription = if (sel) "Elegido" else "No elegido" },
                contentAlignment = Alignment.Center,
            ) {
                if (sel) Box(Modifier.size(24.dp).border(1.5.dp, p.accent, CircleShape))
                Box(Modifier.size(14.dp).clip(CircleShape).background(p.accent))
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            "Salir", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).pressable(onClick = onLeave).padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun SectionLabel(title: String, action: String?, palette: HomePalette, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title.uppercase(Es), style = Caps, color = AllThisColors.InkMuted, modifier = Modifier.weight(1f))
        if (action != null) Text(
            action, style = MaterialTheme.typography.labelLarge, color = palette.accent,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).pressable(onClick = onAction).padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/** Fecha en versalitas, saludo grande en serif y un anillo fino con lo hecho hoy. Sin caja: el texto respira. */
@Composable
private fun Hero(state: DashboardState, now: Long, today: LocalDate, zone: ZoneId, palette: HomePalette) {
    val hour = DateText.local(now, zone).hour
    val greeting = when (hour) { in 6..12 -> "Buenos días"; in 13..20 -> "Buenas tardes"; else -> "Buenas noches" }
    val todays = state.tasks.filter { t -> t.dueAt?.let { DateText.local(it, zone).toLocalDate() == today } == true }
    val done = todays.count { it.done }
    val total = todays.size
    val line = when {
        total == 0 -> "Un día tranquilo por delante."
        done == total -> "Todo hecho. Buen trabajo."
        total - done == 1 -> "Te queda una cosa para hoy."
        else -> "Te quedan ${total - done} cosas para hoy."
    }
    val next = state.activeEvents.filter { it.targetAt >= now }.minByOrNull { it.targetAt }
    val nextLine = next?.let { e ->
        val days = ChronoUnit.DAYS.between(today, DateText.local(e.targetAt, zone).toLocalDate())
        "${e.title}, " + when (days) { 0L -> "hoy"; 1L -> "mañana"; else -> "en $days días" } + "."
    }
    val date = "${today.dayOfWeek.getDisplayName(DateStyle.FULL, Es)} · ${today.dayOfMonth} de ${today.month.getDisplayName(DateStyle.FULL, Es)}".uppercase(Es)
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(date, style = Caps, color = palette.accent)
            Spacer(Modifier.height(10.dp))
            Text(greeting, style = TextStyle(fontFamily = Serif, fontSize = 38.sp, lineHeight = 44.sp, letterSpacing = (-0.5).sp), color = AllThisColors.Ink)
            Spacer(Modifier.height(8.dp))
            Text(line, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkSoft)
            nextLine?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (total > 0) {
            Spacer(Modifier.width(16.dp))
            val fraction = done / total.toFloat()
            Box(Modifier.size(68.dp).semantics { contentDescription = "$done de $total hechas hoy" }, contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(68.dp)) {
                    val w = 3.dp.toPx()
                    val arc = Size(size.width - w, size.height - w)
                    drawArc(palette.containerBorder, 0f, 360f, false, Offset(w / 2, w / 2), arc, style = Stroke(w))
                    if (fraction > 0f) drawArc(palette.accent, -90f, 360f * fraction, false, Offset(w / 2, w / 2), arc, style = Stroke(w, cap = StrokeCap.Round))
                }
                Text("$done/$total", style = TextStyle(fontFamily = Serif, fontSize = 19.sp), color = AllThisColors.Ink)
            }
        }
    }
}

/** Cuatro accesos rápidos: círculos blancos con sombra mínima y el nombre debajo. */
@Composable
private fun QuickActions(actions: DashboardActions, palette: HomePalette) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp)) {
        QuickAction("Tarea", AllThisIcons.Check, palette, Modifier.weight(1f), actions.createTask)
        QuickAction("Gasto", AllThisIcons.Wallet, palette, Modifier.weight(1f), actions.createExpense)
        QuickAction("Nota", AllThisIcons.Notes, palette, Modifier.weight(1f), actions.createNote)
        QuickAction("Cuenta atrás", AllThisIcons.Countdown, palette, Modifier.weight(1f), actions.createEvent)
    }
}

@Composable
private fun QuickAction(label: String, icon: ImageVector, palette: HomePalette, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).pressable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "Añadir ${label.lowercase(Es)}"; role = Role.Button }
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(58.dp).softShadow(5.dp, CircleShape).clip(CircleShape).background(AllThisColors.Surface), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = palette.accent, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft, maxLines = 1)
    }
}

/** Cuenta atrás: punto del color del evento, número grande en serif y una línea fina de progreso. */
@Composable
private fun CountdownCard(e: CountdownEvent, now: Long, modifier: Modifier, onClick: () -> Unit) {
    val ev = EventPalettes.byKey(e.colorKey)
    val r = CountdownMath.remaining(e.targetAt, now)
    val progress = e.progress(now).coerceIn(0f, 1f)
    val (big, unit) = when {
        r.reached -> "Hoy" to ""
        r.days >= 1 -> "${r.days}" to DateText.plural(r.days, "día", "días")
        r.hours >= 1 -> "${r.hours}" to "horas"
        else -> "${r.minutes}" to "min"
    }
    Column(modifier.quietCard().pressable(onClick = onClick).padding(horizontal = 18.dp, vertical = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(ev.accent))
            Spacer(Modifier.width(8.dp))
            Text(e.title, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(big, style = TextStyle(fontFamily = Serif, fontSize = 46.sp, lineHeight = 48.sp, letterSpacing = (-1).sp), color = AllThisColors.Ink)
            if (unit.isNotBlank()) Text(" $unit", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkMuted, modifier = Modifier.padding(bottom = 8.dp))
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)).background(AllThisColors.Outline)) {
            Box(Modifier.fillMaxWidth(progress).height(3.dp).clip(RoundedCornerShape(50)).background(ev.accent))
        }
    }
}

/** Hoy: lista limpia con casillas redondas, hora a la derecha y separadores finos. */
@Composable
private fun TodayList(
    tasks: List<TaskItem>,
    today: LocalDate,
    zone: ZoneId,
    palette: HomePalette,
    onToggle: (Long, Boolean) -> Unit,
    actions: DashboardActions,
) {
    val todays = tasks.filter { t -> t.dueAt?.let { DateText.local(it, zone).toLocalDate() == today } == true }
    val overdue = tasks.filter { t -> !t.done && t.dueAt?.let { DateText.local(it, zone).toLocalDate().isBefore(today) } == true }
    val rows = (overdue + todays).distinctBy { it.id }.sortedWith(compareBy({ it.done }, { it.dueAt }))
    val overdueIds = overdue.map { it.id }.toSet()
    Column {
        SectionLabel("Hoy", "Ver todo", palette, actions.openTasks)
        Column(Modifier.fillMaxWidth().quietCard().padding(vertical = 4.dp)) {
            if (rows.isEmpty()) Text(
                "Nada pendiente. Disfruta del día.", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkSoft,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            )
            rows.forEachIndexed { i, t ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 58.dp, end = 20.dp), thickness = 0.5.dp, color = AllThisColors.Outline)
                TaskLine(t, t.id in overdueIds, zone, palette) { onToggle(t.id, !t.done) }
            }
            if (rows.isNotEmpty()) HorizontalDivider(Modifier.padding(horizontal = 20.dp), thickness = 0.5.dp, color = AllThisColors.Outline)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).pressable(onClick = actions.createTask).padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AllThisIcons.Add, null, tint = palette.accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(16.dp))
                Text("Añadir algo para hoy", style = MaterialTheme.typography.bodyLarge, color = palette.accent)
            }
        }
    }
}

@Composable
private fun TaskLine(t: TaskItem, overdue: Boolean, zone: ZoneId, palette: HomePalette, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(onClick = onToggle)
            .semantics(mergeDescendants = true) { role = Role.Checkbox; stateDescription = if (t.done) "Hecha" else "Pendiente" }
            .padding(horizontal = 20.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(if (t.done) palette.accent else Color.Transparent)
                .border(1.5.dp, if (t.done) palette.accent else AllThisColors.OutlineStrong, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (t.done) Icon(AllThisIcons.Check, null, tint = Color.White, modifier = Modifier.size(14.dp)) }
        Spacer(Modifier.width(16.dp))
        Text(
            t.title, style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (t.done) TextDecoration.LineThrough else null),
            color = if (t.done) AllThisColors.InkMuted else AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        val due = t.dueAt
        val right = when {
            overdue -> "Atrasada"
            t.hasTime && due != null -> DateText.time(DateText.local(due, zone))
            else -> null
        }
        right?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = if (overdue) AllThisColors.Danger else AllThisColors.InkMuted) }
    }
}
