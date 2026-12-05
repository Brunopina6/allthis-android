package com.allthis.feature.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.common.time.DateText
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.component.rememberNow
import com.allthis.core.designsystem.component.softShadow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.HomeLayout
import com.allthis.core.designsystem.theme.ThemeState
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

private fun lookFor(layout: HomeLayout) = when (layout) {
    HomeLayout.BLUE, HomeLayout.SAGE, HomeLayout.CLASSIC -> TileLook.COLORFUL
    HomeLayout.AMETHYST, HomeLayout.NEON -> TileLook.GLASS
    else -> TileLook.RAISED
}

/** «Módulos»: todas las áreas con algo que abrir, con el estilo del tema. Pestaña de la barra inferior. */
@Composable
fun AreasScreen(actions: DashboardActions, onManage: () -> Unit, vm: DashboardViewModel = viewModel { DashboardViewModel() }) {
    val state by vm.state.collectAsStateWithLifecycle()
    LazyColumn(
        Modifier.fillMaxSize().background(AllThisColors.Background).statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { ScreenTopBar("Módulos", null, icon = AllThisIcons.Modules) }
        item {
            Text("Todo lo que AllThis puede hacer por ti, por áreas.", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 4.dp))
        }
        item { TileGrid(state.tiles, lookFor(ThemeState.current.layout)) { t -> t.open?.let(actions.openTarget) ?: actions.openArea(t.id) } }
        item {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(AllThisColors.Surface).border(1.dp, AllThisColors.Outline, RoundedCornerShape(18.dp))
                    .pressable(onClick = onManage).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AllThisIcons.Tune, null, tint = AllThisColors.SageDark)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Activar o desactivar módulos", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                    Text("Desactivar no borra nada: solo lo oculta.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
                Icon(AllThisIcons.ChevronRight, null, tint = AllThisColors.InkMuted)
            }
        }
    }
}

/**
 * «Estadísticas»: cómo va la semana con tus datos reales (tareas, cuentas atrás y gastos del mes). Respeta los
 * módulos protegidos: lo bloqueado no se cuenta ni se muestra.
 */
@Composable
fun StatsScreen(actions: DashboardActions, vm: DashboardViewModel = viewModel { DashboardViewModel() }) {
    val state by vm.state.collectAsStateWithLifecycle()
    val now by rememberNow(60_000)
    val zone = ZoneId.systemDefault()
    val today = DateText.local(now, zone).toLocalDate()
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val week = (0..6).map { monday.plusDays(it.toLong()) }
    val tasks = if (state.tasksLocked) emptyList() else state.tasks
    val byDay = week.map { d -> tasks.filter { t -> t.dueAt?.let { DateText.local(it, zone).toLocalDate() == d } == true } }
    val weekTotal = byDay.sumOf { it.size }
    val weekDone = byDay.sumOf { l -> l.count { it.done } }
    val overdue = tasks.count { t -> !t.done && t.dueAt?.let { DateText.local(it, zone).toLocalDate().isBefore(today) } == true }
    val events = if (state.eventsLocked) emptyList() else state.activeEvents.filter { it.targetAt >= now }
    val soon = events.count { DateText.local(it.targetAt, zone).toLocalDate() <= today.plusDays(30) }
    val next = events.minByOrNull { it.targetAt }

    LazyColumn(
        Modifier.fillMaxSize().background(AllThisColors.Background).statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { ScreenTopBar("Estadísticas", null, icon = AllThisIcons.Stats) }
        item {
            StatCard("Tareas de esta semana", AllThisIcons.Tasks, actions.openTasks) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("$weekDone", style = TextStyle(fontSize = 44.sp, fontWeight = FontWeight.ExtraBold), color = AllThisColors.Ink)
                    Text(" de $weekTotal hechas", style = MaterialTheme.typography.titleMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(bottom = 8.dp))
                }
                Spacer(Modifier.height(12.dp))
                WeekBars(byDay.map { l -> l.count { it.done } to l.size }, week.indexOf(today))
                if (overdue > 0) {
                    Spacer(Modifier.height(10.dp))
                    Text(if (overdue == 1) "1 tarea atrasada" else "$overdue tareas atrasadas", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Danger)
                }
            }
        }
        item {
            StatCard("Cuentas atrás", AllThisIcons.Countdown, actions.openCountdowns) {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    BigNumber(events.size, "activas")
                    BigNumber(soon, "en 30 días")
                }
                next?.let { e ->
                    Spacer(Modifier.height(8.dp))
                    val d = java.time.temporal.ChronoUnit.DAYS.between(today, DateText.local(e.targetAt, zone).toLocalDate())
                    Text("Próxima: ${e.title}, " + when (d) { 0L -> "hoy"; 1L -> "mañana"; else -> "en $d días" }, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                }
            }
        }
        if (!state.financeLocked) state.finance?.let { g ->
            item {
                StatCard("Gastos de este mes", AllThisIcons.Finances, { actions.openModule(ModuleIds.FINANCES) }) {
                    Text(com.allthis.core.finance.Money.format(g.monthSpentCents), style = TextStyle(fontSize = 36.sp, fontWeight = FontWeight.ExtraBold), color = AllThisColors.Ink)
                    g.sentence?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft) }
                    if (g.toReview > 0) Text("${g.toReview} movimientos por revisar", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.SageDark)
                }
            }
        }
        if (weekTotal == 0 && events.isEmpty() && state.finance == null) item {
            Text("Aún no hay datos que contar. Cuando añadas tareas, cuentas atrás o gastos, aquí verás cómo va tu semana.", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkSoft)
        }
    }
}

@Composable
private fun StatCard(title: String, icon: ImageVector, onClick: () -> Unit, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier.fillMaxWidth().then(if (AllThisColors.isDark) Modifier else Modifier.softShadow(5.dp, shape)).clip(shape).background(AllThisColors.Surface)
            .border(1.dp, AllThisColors.Outline, shape).pressable(onClick = onClick).semantics(mergeDescendants = true) { role = Role.Button }.padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(AllThisColors.SageContainer), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = AllThisColors.SageDark, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.weight(1f))
            Icon(AllThisIcons.ChevronRight, null, tint = AllThisColors.InkMuted)
        }
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun BigNumber(n: Int, label: String) {
    Column {
        Text("$n", style = TextStyle(fontSize = 36.sp, fontWeight = FontWeight.ExtraBold), color = AllThisColors.Ink)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
    }
}

/** Siete barras (lunes a domingo): alto = tareas del día, relleno = hechas. */
@Composable
private fun WeekBars(days: List<Pair<Int, Int>>, todayIndex: Int) {
    val max = (days.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
    val names = listOf("L", "M", "X", "J", "V", "S", "D")
    Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
        days.forEachIndexed { i, (done, total) ->
            Column(
                Modifier.weight(1f).fillMaxHeight().semantics(mergeDescendants = true) { contentDescription = "${names[i]}: $done de $total" },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom,
            ) {
                val h = if (total == 0) 0.04f else total / max.toFloat()
                Box(Modifier.fillMaxWidth().fillMaxHeight(h * 0.78f).clip(RoundedCornerShape(8.dp)).background(AllThisColors.SageLight), contentAlignment = Alignment.BottomCenter) {
                    if (done > 0) Box(Modifier.fillMaxWidth().fillMaxHeight(done / total.toFloat()).clip(RoundedCornerShape(8.dp)).background(AllThisColors.Sage))
                }
                Spacer(Modifier.height(6.dp))
                Text(names[i], style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (i == todayIndex) FontWeight.Bold else FontWeight.Normal),
                    color = if (i == todayIndex) AllThisColors.Sage else AllThisColors.InkMuted)
            }
        }
    }
}

