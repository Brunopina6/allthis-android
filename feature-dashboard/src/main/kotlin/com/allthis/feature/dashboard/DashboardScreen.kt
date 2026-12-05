@file:OptIn(ExperimentalMaterial3Api::class)

package com.allthis.feature.dashboard

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.common.modules.HomeTile
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.common.modules.NodeTarget
import com.allthis.core.common.time.CountdownMath
import com.allthis.core.common.time.DateText
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.model.TaskKind
import com.allthis.core.data.prefs.HomeSection
import com.allthis.core.designsystem.capsule.HorizontalCapsule
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisWordmark
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.ModuleTile
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SectionHeader
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.component.rememberNow
import com.allthis.core.designsystem.component.softShadow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.icon.EventIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

data class DashboardActions(
    val openEvent: (Long) -> Unit = {},
    val openCountdowns: () -> Unit = {},
    val createEvent: () -> Unit = {},
    val openTasks: () -> Unit = {},
    val createTask: () -> Unit = {},
    val openModule: (String) -> Unit = {},
    /** Abre un subnodo (módulo y, si hace falta, su pestaña o acción). */
    val openTarget: (NodeTarget) -> Unit = { openModule(it.moduleId) },
    /** Abre la pantalla de un nodo principal con sus subnodos. */
    val openArea: (String) -> Unit = {},
    val openSearch: () -> Unit = {},
    val openCalendar: () -> Unit = {},
    val openSettings: () -> Unit = {},
    val openCustomize: () -> Unit = {},
    val openDiagnostics: () -> Unit = {},
    val createNote: () -> Unit = { openModule(ModuleIds.NOTES) },
    val createExpense: () -> Unit = { openModule(ModuleIds.FINANCES) },
    /** Abre la búsqueda con un texto (dictado). */
    val searchFor: (String) -> Unit = { openSearch() },
    /** Abre el lector de códigos QR con la cámara. */
    val openScan: () -> Unit = { openModule(ModuleIds.QR) },
    /** Todos los módulos (áreas). */
    val openAreas: () -> Unit = {},
    /** Abre la hoja «¿Qué quieres añadir?» (botón «+» de la cabecera en los temas sin «+» central). */
    val quickAdd: () -> Unit = createEvent,
)

/**
 * Oferta de recuperar datos en una app vacía. Con [createdAt]: copia encontrada en el móvil (la devuelve la copia de
 * Google de Android al reinstalar). Sin fecha: se invita a recuperar desde Google Drive. La resuelve la app, no este nodo.
 */
data class RestoreOffer(val createdAt: Long?, val onRestore: () -> Unit, val onDismiss: () -> Unit)

@Composable
fun DashboardScreen(actions: DashboardActions, restoreOffer: RestoreOffer? = null, vm: DashboardViewModel = viewModel { DashboardViewModel() }) {
    val state by vm.state.collectAsStateWithLifecycle()
    val now by rememberNow(60_000)
    DashboardContent(state, now, actions, onToggleTask = vm::toggleTask, onLoadDemo = vm::loadDemo, restoreOffer = restoreOffer)
}

@Composable
internal fun RestoreOfferCard(offer: RestoreOffer) {
    val fmt = java.time.format.DateTimeFormatter.ofPattern("d 'de' MMMM yyyy, HH:mm", java.util.Locale.forLanguageTag("es"))
    val at = offer.createdAt
    AllThisCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(if (at != null) AllThisIcons.Restore else AllThisIcons.Cloud, AllThisColors.SageContainer, AllThisColors.SageDark, size = 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (at != null) "Hemos encontrado una copia de seguridad" else "¿Vienes de otro móvil?", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (at != null) "Del ${fmt.format(java.time.Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))}. Necesitarás tu contraseña de recuperación."
                    else "Conecta tu cuenta de Google y recupera todo desde tu copia de Google Drive con tu contraseña de recuperación.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                )
            }
        }
        Row(Modifier.padding(top = 8.dp)) {
            com.allthis.core.designsystem.component.PrimaryButton(if (at != null) "Restaurar" else "Recuperar", offer.onRestore, icon = if (at != null) AllThisIcons.Restore else AllThisIcons.Cloud)
            com.allthis.core.designsystem.component.SubtleButton("Ahora no", offer.onDismiss)
        }
    }
}

@Composable
fun DashboardContent(
    state: DashboardState,
    now: Long,
    actions: DashboardActions,
    onToggleTask: (Long, Boolean) -> Unit,
    onLoadDemo: () -> Unit,
    restoreOffer: RestoreOffer? = null,
) {
    val zone = ZoneId.systemDefault()
    val theme = com.allthis.core.designsystem.theme.ThemeState.current
    val themed = theme.layout != com.allthis.core.designsystem.theme.HomeLayout.CLASSIC
    val today = DateText.local(now, zone).toLocalDate()
    var showAttention by remember { mutableStateOf(false) }
    val attention = remember(state, now) { attentionItems(state, now, today, zone) }

    Box(Modifier.fillMaxSize().background(AllThisColors.Background)) {
        if (!themed) BackgroundSwoosh(theme.layout)
        LazyColumn(
            // El contenido nunca pasa por debajo de la barra de estado al deslizar.
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = if (themed) 140.dp else 120.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (themed) {
                themedHome(state, now, today, zone, actions, onToggleTask, onLoadDemo, restoreOffer, theme, attention.size) { showAttention = true }
                return@LazyColumn
            }
            item { Header(attention.isNotEmpty(), { showAttention = true }, actions) }
            if (!state.isEmpty && state.loaded) item(key = "greeting") { GreetingCard(state, now, today, zone) }
            item { SearchBar(actions.openSearch) }
            // La invitación a Google Drive (sin copia local) solo con Inicio vacío, no sobre datos de ejemplo.
            restoreOffer?.takeIf { it.createdAt != null || state.isEmpty }?.let { o -> item { RestoreOfferCard(o) } }
            if (state.isEmpty) item { WelcomeCard(actions.createEvent, onLoadDemo) }
            if (state.locked.isNotEmpty()) item(key = "locked") { LockedContentCard(state.locked) }
            state.prefs.homeOrder.filter { it !in state.prefs.hiddenSections }.forEach { section ->
                when (section) {
                    HomeSection.TODAY -> item(key = "today") { TodayCard(state.tasks, today, zone, onToggleTask, actions) }
                    HomeSection.UPCOMING -> if (state.activeEvents.isNotEmpty() || !state.isEmpty) item(key = "upcoming") { UpcomingCard(state.activeEvents, now, today, zone, actions) }
                    HomeSection.COUNTDOWNS -> state.activeEvents.filter { it.pinned }.take(2).forEach { e ->
                        item(key = "hero-${e.id}") { HeroCountdown(e, now) { actions.openEvent(e.id) } }
                    }
                    HomeSection.FINANCE -> state.finance?.let { g -> item(key = "finance") { FinanceGlanceCard(g) { actions.openModule(ModuleIds.FINANCES) } } }
                    HomeSection.MODULES -> item(key = "modules") {
                        ModuleGrid(state.tiles) { t -> t.open?.let(actions.openTarget) ?: actions.openArea(t.id) }
                    }
                }
            }
        }
    }
    if (showAttention) {
        ModalBottomSheet(onDismissRequest = { showAttention = false }, containerColor = AllThisColors.Background) {
            AttentionSheet(attention) { item -> showAttention = false; item.open(actions) }
        }
    }

}

@Composable
private fun BackgroundSwoosh(layout: com.allthis.core.designsystem.theme.HomeLayout) {
    val accent = AllThisColors.Sage
    val top = AllThisColors.AccentTop
    Canvas(Modifier.fillMaxWidth().height(if (layout == com.allthis.core.designsystem.theme.HomeLayout.TERRACOTTA) 330.dp else 260.dp)) {
        val w = size.width; val h = size.height
        when (layout) {
            com.allthis.core.designsystem.theme.HomeLayout.TERRACOTTA -> {
                // Cinta de tela que cae por la esquina superior derecha.
                val band = Path().apply {
                    moveTo(w * 0.56f, h * 0.30f)
                    cubicTo(w * 0.70f, h * 0.10f, w * 0.86f, h * 0.18f, w, 0f)
                    lineTo(w, h * 0.98f)
                    cubicTo(w * 0.95f, h * 0.80f, w * 0.90f, h * 0.55f, w * 0.80f, h * 0.42f)
                    cubicTo(w * 0.72f, h * 0.33f, w * 0.64f, h * 0.30f, w * 0.56f, h * 0.30f)
                    close()
                }
                drawPath(band, Brush.linearGradient(listOf(top.copy(alpha = 0.85f), accent.copy(alpha = 0.95f), accent.copy(alpha = 0.7f)), start = Offset(w * 0.6f, 0f), end = Offset(w, h)))
                val fold = Path().apply {
                    moveTo(w * 0.62f, h * 0.31f)
                    cubicTo(w * 0.76f, h * 0.28f, w * 0.88f, h * 0.45f, w * 0.97f, h * 0.9f)
                }
                drawPath(fold, Color.White.copy(alpha = 0.28f), style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
            }
            com.allthis.core.designsystem.theme.HomeLayout.BLUE -> {
                val blob = Path().apply {
                    moveTo(w, h * 0.16f)
                    cubicTo(w * 0.86f, h * 0.20f, w * 0.74f, h * 0.42f, w * 0.76f, h * 0.70f)
                    cubicTo(w * 0.78f, h * 0.92f, w * 0.92f, h * 0.98f, w, h * 0.92f)
                    close()
                }
                drawPath(blob, Brush.linearGradient(listOf(top, accent), start = Offset(w * 0.75f, h * 0.2f), end = Offset(w, h)))
            }
            com.allthis.core.designsystem.theme.HomeLayout.AMETHYST, com.allthis.core.designsystem.theme.HomeLayout.NEON -> drawCircle(
                Brush.radialGradient(listOf(accent.copy(alpha = 0.16f), Color.Transparent), center = Offset(w * 0.85f, h * 0.1f), radius = w * 0.7f),
                radius = w * 0.7f, center = Offset(w * 0.85f, h * 0.1f),
            )
            com.allthis.core.designsystem.theme.HomeLayout.EMERALD -> Unit
            else -> {
                val p = Path().apply {
                    moveTo(w * 0.55f, h)
                    cubicTo(w * 0.62f, h * 0.55f, w * 0.72f, h * 0.2f, w * 0.82f, 0f)
                    lineTo(w, 0f); lineTo(w, h * 0.15f)
                    cubicTo(w * 0.86f, h * 0.35f, w * 0.74f, h * 0.6f, w * 0.62f, h)
                    close()
                }
                drawPath(p, Brush.linearGradient(listOf(Color(0x14C9B89A), Color(0x05C9B89A)), start = Offset(w, 0f), end = Offset(w * 0.5f, h)))
            }
        }
    }
}
@Composable
private fun Header(hasAttention: Boolean, onBell: () -> Unit, actions: DashboardActions) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 12.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        AllThisWordmark(Modifier.weight(1f))
        Box(Modifier.size(48.dp).clip(CircleShape).pressable(onClick = onBell), contentAlignment = Alignment.Center) {
            Icon(AllThisIcons.Bell, "Necesita tu atención", tint = AllThisColors.Ink, modifier = Modifier.size(28.dp))
            if (hasAttention) Box(Modifier.align(Alignment.TopEnd).padding(top = 9.dp, end = 10.dp).size(10.dp).clip(CircleShape).background(AllThisColors.BadgeDot).border(1.5.dp, Color.White, CircleShape))
        }
        Box {
            Box(Modifier.size(44.dp).clip(CircleShape).pressable { menu = true }, contentAlignment = Alignment.Center) {
                Icon(AllThisIcons.More, "Más opciones", tint = AllThisColors.Ink)
            }
            DropdownMenu(menu, { menu = false }, containerColor = AllThisColors.Surface) {
                DropdownMenuItem({ Text("Personalizar inicio") }, { menu = false; actions.openCustomize() }, leadingIcon = { Icon(AllThisIcons.Tune, null) })
                DropdownMenuItem({ Text("Elegir tema") }, { menu = false; actions.openSettings() }, leadingIcon = { Icon(AllThisIcons.AI, null) })
                DropdownMenuItem({ Text("Ajustes") }, { menu = false; actions.openSettings() }, leadingIcon = { Icon(AllThisIcons.Settings, null) })
                DropdownMenuItem({ Text("Diagnóstico") }, { menu = false; actions.openDiagnostics() }, leadingIcon = { Icon(AllThisIcons.Diagnostics, null) })
            }
        }
    }
}

/** Saludo según la hora y resumen del día en una frase, sobre un degradado pastel de la paleta salvia. */
@Composable
private fun GreetingCard(state: DashboardState, now: Long, today: LocalDate, zone: ZoneId) {
    val hour = DateText.local(now, zone).hour
    val greeting = when (hour) { in 6..12 -> "Buenos días"; in 13..20 -> "Buenas tardes"; else -> "Buenas noches" }
    val pending = state.tasks.count { t -> !t.done && t.dueAt?.let { DateText.local(it, zone).toLocalDate() <= today } == true }
    val next = state.activeEvents.filter { it.targetAt >= now }.minByOrNull { it.targetAt }
    val summary = buildList {
        add(when (pending) { 0 -> "Nada pendiente para hoy"; 1 -> "1 cosa pendiente hoy"; else -> "$pending cosas pendientes hoy" })
        next?.let { e ->
            val days = java.time.temporal.ChronoUnit.DAYS.between(today, DateText.local(e.targetAt, zone).toLocalDate())
            add("«${e.title}» " + when (days) { 0L -> "es hoy"; 1L -> "es mañana"; else -> "en $days días" })
        }
    }.joinToString(" · ")
    val shape = RoundedCornerShape(24.dp)
    Box(
        Modifier.fillMaxWidth().clip(shape)
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(AllThisColors.SageContainer, AllThisColors.TealContainer, AllThisColors.BlueContainer)))
            .border(1.dp, AllThisColors.SageLight, shape)
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Column {
            Text(greeting, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.SageDeep)
            Spacer(Modifier.height(2.dp))
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun SearchBar(onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().softShadow(4.dp, shape).clip(shape).background(AllThisColors.Surface)
            .border(1.dp, AllThisColors.Outline, shape).pressable(onClick = onClick).padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AllThisIcons.Search, null, tint = AllThisColors.InkSoft, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Text("Buscar en AllThis…", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkMuted)
    }
}

@Composable
internal fun WelcomeCard(onCreate: () -> Unit, onDemo: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth()) {
        Text("Bienvenido a AllThis", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.SageDeep)
        Spacer(Modifier.height(4.dp))
        Text("Menos en tu mente, más en tu vida. Empieza creando una cuenta atrás o una tarea.", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkSoft)
        Spacer(Modifier.height(14.dp))
        PrimaryButton("Crear mi primera cuenta atrás", onCreate, Modifier.fillMaxWidth(), icon = AllThisIcons.Add)
        SubtleButton("Ver la app con datos de ejemplo (eliminables)", onDemo, Modifier.align(Alignment.CenterHorizontally))
    }
}

// ---------------- Hoy ----------------

@Composable
internal fun TodayCard(tasks: List<TaskItem>, today: LocalDate, zone: ZoneId, onToggle: (Long, Boolean) -> Unit, actions: DashboardActions) {
    val todays = tasks.filter { t -> t.dueAt?.let { DateText.local(it, zone).toLocalDate() == today } == true }
    val overdue = tasks.filter { t -> !t.done && t.dueAt?.let { DateText.local(it, zone).toLocalDate().isBefore(today) } == true }
    val taskRows = (overdue + todays.filter { it.kind == TaskKind.TASK }).sortedWith(compareBy({ it.done }, { it.dueAt }))
    val reminders = todays.filter { it.kind == TaskKind.REMINDER }.sortedBy { it.dueAt }
    AllThisCard(Modifier.fillMaxWidth()) {
        SectionHeader(AllThisIcons.Today, "Hoy", subtitle = "Tareas y recordatorios") {
            Pill(DateText.shortDay(today), icon = AllThisIcons.CalendarToday)
        }
        Spacer(Modifier.height(12.dp))
        if (taskRows.isEmpty() && reminders.isEmpty()) {
            Text("Nada pendiente para hoy. ¡Disfruta!", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkSoft, modifier = Modifier.padding(vertical = 6.dp))
        }
        taskRows.forEach { t -> TaskRow(t, today, zone, onToggle) }
        if (taskRows.isNotEmpty() && reminders.isNotEmpty()) HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 8.dp), color = AllThisColors.Outline)
        reminders.forEach { r ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable(onClick = actions.openTasks).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(AllThisIcons.Bell, null, tint = AllThisColors.Bell, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(14.dp))
                Text(r.title, style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (r.done) TextDecoration.LineThrough else null), color = if (r.done) AllThisColors.InkMuted else AllThisColors.Ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                r.dueAt?.takeIf { r.hasTime }?.let { Text(DateText.time(DateText.local(it, zone)), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
            SubtleButton("Añadir", actions.createTask, icon = AllThisIcons.Add)
            SubtleButton("Ver todo", actions.openTasks, icon = AllThisIcons.Arrow)
        }
    }
}

@Composable
private fun TaskRow(t: TaskItem, today: LocalDate, zone: ZoneId, onToggle: (Long, Boolean) -> Unit) {
    val bg by animateColorAsState(if (t.done) AllThisColors.SageContainer else Color.Transparent, label = "taskbg")
    val due = t.dueAt?.let { DateText.local(it, zone) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg).pressable { onToggle(t.id, !t.done) }.padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CheckBox(t.done)
        Spacer(Modifier.width(14.dp))
        Text(
            t.title,
            style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (t.done) TextDecoration.LineThrough else null),
            color = if (t.done) AllThisColors.InkMuted else AllThisColors.Ink,
            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        when {
            due != null && due.toLocalDate().isBefore(today) -> Text("Vencida", style = MaterialTheme.typography.labelMedium, color = AllThisColors.Danger)
            due != null && t.hasTime -> Text(DateText.time(due), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
        }
    }
}

@Composable
fun CheckBox(checked: Boolean) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier.size(24.dp).clip(shape).background(if (checked) AllThisColors.Sage else Color.White)
            .border(1.6.dp, if (checked) AllThisColors.Sage else AllThisColors.OutlineStrong, shape),
        contentAlignment = Alignment.Center,
    ) { if (checked) Icon(AllThisIcons.Check, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
}

// ---------------- Próximos eventos ----------------

@Composable
private fun UpcomingCard(events: List<CountdownEvent>, now: Long, today: LocalDate, zone: ZoneId, actions: DashboardActions) {
    AllThisCard(Modifier.fillMaxWidth()) {
        SectionHeader(AllThisIcons.Events, "Próximos eventos") {
            Row(Modifier.clip(RoundedCornerShape(10.dp)).pressable(onClick = actions.openCalendar).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Ver todo", style = MaterialTheme.typography.labelLarge, color = AllThisColors.SageDark)
                Spacer(Modifier.width(4.dp))
                Icon(AllThisIcons.Arrow, null, tint = AllThisColors.SageDark, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        val list = events.sortedBy { it.targetAt }.take(4)
        if (list.isEmpty()) {
            Text("Sin acontecimientos próximos.", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkSoft, modifier = Modifier.padding(vertical = 6.dp))
            SubtleButton("Crear cuenta atrás", actions.createEvent, icon = AllThisIcons.Add)
        }
        list.forEachIndexed { i, e ->
            if (i > 0) HorizontalDivider(Modifier.padding(start = 70.dp), color = AllThisColors.Outline)
            UpcomingRow(e, now, today, zone) { actions.openEvent(e.id) }
        }
    }
}

@Composable
private fun UpcomingRow(e: CountdownEvent, now: Long, today: LocalDate, zone: ZoneId, onClick: () -> Unit) {
    val palette = EventPalettes.byKey(e.colorKey)
    val occ = DateText.local(e.targetAt, zone)
    val progress = e.progress(now)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(44.dp).clip(RoundedCornerShape(2.dp)).background(palette.accent))
        Spacer(Modifier.width(10.dp))
        IconBadge(EventIcons.byKey(e.iconKey), palette.container, palette.accent)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis, color = AllThisColors.Ink)
            Text(DateText.shortDay(occ.toLocalDate()), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.width(104.dp)) {
            // Mismo criterio que la lista de Cuentas: tiempo restante real (días completos de 24 h).
            val r = CountdownMath.remaining(e.targetAt, now)
            val rel = when {
                r.reached -> "¡Hoy!"
                r.days >= 1 -> "${r.days} ${DateText.plural(r.days, "día", "días")}"
                r.hours >= 1 -> "${r.hours} h ${r.minutes} min"
                else -> "${r.minutes} min"
            }
            Text(rel, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                HorizontalCapsule(progress, palette, Modifier.weight(1f).height(13.dp))
                Spacer(Modifier.width(6.dp))
                Text("${CountdownMath.percent(progress)}%", style = MaterialTheme.typography.labelMedium, color = AllThisColors.Ink)
            }
        }
    }
}

// ---------------- Cuenta atrás destacada ----------------

@Composable
private fun HeroCountdown(e: CountdownEvent, now: Long, onClick: () -> Unit) {
    val palette = EventPalettes.byKey(e.colorKey)
    val progress = e.progress(now)
    val r = CountdownMath.remaining(e.targetAt, now)
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier.fillMaxWidth().softShadow(10.dp, shape).clip(shape)
            .background(Brush.linearGradient(listOf(palette.container, Color.White, palette.liquidTop.copy(alpha = 0.35f))))
            .border(1.dp, Color.White, shape).pressable(onClick = onClick).padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(EventIcons.byKey(e.iconKey), null, tint = palette.accent, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Text(e.title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Icon(AllThisIcons.Pin, "Fijado", tint = AllThisColors.InkMuted, modifier = Modifier.size(16.dp))
        }
        Text(DateText.longDate(DateText.local(e.targetAt, e.zone).toLocalDate()), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(start = 36.dp))
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            if (r.reached) Text("¡Hoy es el día!", style = MaterialTheme.typography.headlineLarge, color = AllThisColors.SageDeep)
            else {
                Text(if (r.days > 0) "${r.days}" else "${r.hours}", style = MaterialTheme.typography.displayLarge, color = AllThisColors.Ink)
                Spacer(Modifier.width(10.dp))
                Text(if (r.days > 0) "${DateText.plural(r.days, "día", "días")} restantes" else "horas restantes", style = MaterialTheme.typography.titleLarge, color = AllThisColors.InkSoft, modifier = Modifier.padding(bottom = 10.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            HorizontalCapsule(progress, palette, Modifier.weight(1f).height(18.dp))
            Spacer(Modifier.width(10.dp))
            Text("${CountdownMath.percent(progress)}%", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        }
    }
}

// ---------------- Protección y finanzas ----------------

/**
 * Aviso de contenido protegido. No dice qué hay ni cuánto: solo que hay módulos bloqueados.
 * Al desbloquear con huella/PIN se muestran durante la sesión.
 */
@Composable
internal fun LockedContentCard(locked: Set<String>) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    AllThisCard(Modifier.fillMaxWidth(), onClick = {
        val a = com.allthis.core.security.DeviceAuth.findActivity(context) ?: return@AllThisCard
        scope.launch {
            val r = com.allthis.core.security.DeviceAuth.unlockAll(a, locked, "Mostrar contenido protegido", "Confirma que eres tú")
            error = (r as? com.allthis.core.security.AuthResult.Error)?.message
        }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(AllThisIcons.Lock, AllThisColors.SageContainer, AllThisColors.SageDeep, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Contenido protegido oculto", style = MaterialTheme.typography.titleMedium)
                Text(error ?: "Algunos módulos están protegidos. Toca para desbloquearlos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            Icon(AllThisIcons.LockOpen, null, tint = AllThisColors.SageDark)
        }
    }
}

@Composable
internal fun FinanceGlanceCard(g: FinanceGlance, onOpen: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(AllThisIcons.Finances, AllThisColors.SageContainer, AllThisColors.SageDeep, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Gastado este mes", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                Text(com.allthis.core.finance.Money.format(g.monthSpentCents), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
            }
            if (g.toReview > 0) com.allthis.core.designsystem.component.Pill("${g.toReview} por revisar", container = AllThisColors.PeachContainer, content = AllThisColors.Peach)
        }
        g.sentence?.let { Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft) }
        g.budget?.let { b ->
            Spacer(Modifier.height(12.dp))
            Text("Presupuesto · ${g.budgetName} · ${b.percent} %", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
            Spacer(Modifier.height(6.dp))
            com.allthis.core.designsystem.capsule.HorizontalCapsule(b.fraction.coerceAtMost(1f), budgetPalette(b.fraction), Modifier.fillMaxWidth().height(34.dp))
        }
    }
}

/** Verde hasta el 75 %, amarillo hasta el 100 % y melocotón al superarlo (pasteles, sin rojos agresivos). */
internal fun budgetPalette(f: Float) = when {
    f < 0.75f -> com.allthis.core.designsystem.theme.EventPalettes.Sage
    f <= 1f -> com.allthis.core.designsystem.theme.EventPalettes.Yellow
    else -> com.allthis.core.designsystem.theme.EventPalettes.Peach
}

// ---------------- Módulos ----------------

internal fun tileLabel(t: HomeTile) = when (t.id) {
    "area.ai" -> "IA"
    "area.automations" -> "Automatizar"
    "area.tools" -> "Herramientas"
    // Subnodos sueltos (fijados o en modo sencillo): nombre corto para que quepa en la baldosa.
    "agenda.reminders" -> "Recordatorios"
    "shopping.list" -> "Compra"
    "tools.qr" -> "Lector QR"
    "tools.qrgen" -> "Crear QR"
    "tools.calc" -> "Calculadora"
    "tools.timers" -> "Temporizador"
    "agenda.lasttime" -> "Última vez"
    "agenda.errands" -> "Gestiones"
    "agenda.daily" -> "Resumen"
    else -> t.node.name
}

@Composable
internal fun ModuleGrid(tiles: List<HomeTile>, onClick: (HomeTile) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tiles.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { t ->
                    val s = nodeStyle(t.id)
                    ModuleTile(tileLabel(t), s.icon, s.container, s.accent, Modifier.weight(1f), badge = if (t.pinned) "Fijado" else null) { onClick(t) }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ---------------- Necesita tu atención ----------------

data class AttentionItem(val title: String, val subtitle: String, val eventId: Long? = null, val isTask: Boolean = false) {
    fun open(a: DashboardActions) = if (eventId != null) a.openEvent(eventId) else a.openTasks()
}

internal fun attentionItems(s: DashboardState, now: Long, today: LocalDate, zone: ZoneId): List<AttentionItem> {
    val out = mutableListOf<AttentionItem>()
    s.activeEvents.filter { now >= it.targetAt }.forEach { out += AttentionItem(it.title, "Ha llegado el momento", eventId = it.id) }
    s.activeEvents.filter { it.targetAt > now && DateText.local(it.targetAt, zone).toLocalDate() <= today.plusDays(1) }
        .forEach { out += AttentionItem(it.title, DateText.relativeDays(DateText.local(it.targetAt, zone).toLocalDate(), today), eventId = it.id) }
    s.tasks.filter { !it.done && it.dueAt != null && DateText.local(it.dueAt!!, zone).toLocalDate().isBefore(today) }
        .forEach { out += AttentionItem(it.title, "Tarea vencida", isTask = true) }
    return out
}

@Composable
private fun AttentionSheet(items: List<AttentionItem>, onOpen: (AttentionItem) -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
        Text("Necesita tu atención", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
        Spacer(Modifier.height(12.dp))
        if (items.isEmpty()) Text("Todo en orden. No hay nada urgente.", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkSoft)
        items.forEach { it ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).pressable { onOpen(it) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBadge(if (it.isTask) AllThisIcons.Reminders else AllThisIcons.Countdown, if (it.isTask) AllThisColors.PinkContainer else AllThisColors.SageContainer, if (it.isTask) AllThisColors.Pink else AllThisColors.SageDark, size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(it.title, style = MaterialTheme.typography.titleMedium)
                    Text(it.subtitle, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                }
                Icon(AllThisIcons.Arrow, null, tint = AllThisColors.InkMuted)
            }
        }
    }
}
