package com.allthis.ios.ui

import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allthis.core.common.modules.HomeTile
import com.allthis.core.common.modules.HomeTiles
import com.allthis.ios.data.HomeSections
import org.jetbrains.compose.resources.decodeToImageBitmap
import com.allthis.core.designsystem.capsule.LiquidPill
import com.allthis.core.designsystem.capsule.PillLook
import com.allthis.core.designsystem.component.AllThisBrand
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.HomeLayout
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.feature.dashboard.themeDecor
import com.allthis.ios.IosAvailability
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Format
import com.allthis.ios.data.TaskItem
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/** Inicio de iPhone con el estilo de cada tema de Android: adorno, saludo, cápsula de líquido, resumen y espacios. */
@Composable
fun HomeScreen(data: AppData, go: (Screen) -> Unit, onToggleTask: (String) -> Unit) {
    val theme = ThemeState.current
    val today = Format.today()
    val todayIso = today.toString()
    val pending = data.tasks.filter { !it.done }.sortedWith(compareBy<TaskItem> { it.due ?: "9999" }.thenBy { it.createdAt })
    val dueToday = pending.filter { it.due != null && it.due <= todayIso }
    val doneToday = data.tasks.count { it.done && it.doneAt != null && Format.dayOf(it.doneAt) == todayIso }
    val prefix = todayIso.take(7)
    val month = data.movements.filter { it.date.startsWith(prefix) }
    val balance = month.sumOf { if (it.income) it.cents else -it.cents }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(key = "header") {
            Box(Modifier.themeDecor(theme.layout, AllThisColors.Sage, AllThisColors.AccentTop, 18.dp)) {
                Header(data.avatarPath, onAdd = { go(Screen.NoteEdit(null)) }, onSettings = { go(Screen.Settings) }, onSearch = { SearchMemory.clear(); go(Screen.Search) })
            }
        }
        item(key = "greeting") { Greeting(data.userName) }
        val pinned = data.notes.sortedWith(compareByDescending<com.allthis.ios.data.Note> { it.pinned }.thenByDescending { it.updatedAt }).take(2)
        // Tarjetas en el orden y con las ocultas de Ajustes › Personalizar inicio.
        for (section in HomeSections.visible(data)) when (section) {
        HomeSections.HERO -> item(key = "hero") { TodayPill(dueToday.size, doneToday) { go(Screen.Tasks) } }
        HomeSections.EVENTS -> item(key = "events") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("Próximos eventos", "Ver todos") { go(Screen.Countdown) }
                // Primero la destacada; si no hay, la más próxima (las que se repiten cuentan su siguiente fecha).
                val now = Format.nowLocal()
                val upcoming = data.events.filterNot { com.allthis.ios.data.Countdowns.isPast(it, now) }
                val next = upcoming.filter { it.pinned }.minByOrNull { com.allthis.ios.data.Countdowns.next(it, now).toString() + (it.time ?: "") }
                    ?: upcoming.minByOrNull { com.allthis.ios.data.Countdowns.next(it, now).toString() + (it.time ?: "") }
                AllThisCard(Modifier.fillMaxWidth().testTag("inicio-evento"), onClick = { go(Screen.Countdown) }) {
                    Text(next?.title ?: "Añadir cuenta atrás", color = AllThisColors.Ink, style = MaterialTheme.typography.titleMedium)
                    if (next != null) Text("${com.allthis.ios.data.Countdowns.remainingText(next, now)} · ${com.allthis.ios.data.Countdowns.whenText(next, now)}", color = AllThisColors.InkSoft)
                }
            }
        }
        HomeSections.STATS -> item(key = "stats") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat(pending.size.toString(), "Tareas", AllThisIcons.Reminders, AllThisColors.LavenderContainer, AllThisColors.Lavender, Modifier.weight(1f).testTag("ir-tareas")) { go(Screen.Tasks) }
                Stat(data.notes.size.toString(), "Notas", AllThisIcons.Notes, AllThisColors.YellowContainer, AllThisColors.Yellow, Modifier.weight(1f).testTag("ir-notas")) { go(Screen.Notes) }
                Stat(Format.moneyShort(balance), "Este mes", AllThisIcons.Finances, AllThisColors.SageContainer, AllThisColors.Sage, Modifier.weight(1f).testTag("ir-finanzas")) { go(Screen.Finance) }
            }
        }
        HomeSections.TODAY -> item(key = "today") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("Hoy", "Ver todo") { go(Screen.Tasks) }
                AllThisCard(Modifier.fillMaxWidth().animateContentSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
                    val rows = pending.take(4)
                    if (rows.isEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                            Icon(AllThisIcons.Check, null, tint = AllThisColors.Sage, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("Nada pendiente. Añade una tarea cuando quieras.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                        }
                    }
                    rows.forEach { t -> TaskLine(t, todayIso) { onToggleTask(t.id) } }
                }
            }
        }
        HomeSections.NOTES -> if (pinned.isNotEmpty()) item(key = "notes") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("Notas", "Ver todas") { go(Screen.Notes) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pinned.forEach { n ->
                        AllThisCard(Modifier.weight(1f).height(108.dp), onClick = { go(Screen.NoteEdit(n.id)) }, contentPadding = PaddingValues(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (n.pinned) Icon(AllThisIcons.Pin, null, tint = AllThisColors.Sage, modifier = Modifier.size(16.dp).padding(end = 4.dp))
                                Text(n.title.ifBlank { "Sin título" }, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(n.body, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                    if (pinned.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        HomeSections.SPACES -> item(key = "spaces") {
            // Áreas (sin las de módulos apagados) y apartados fijados con la chincheta; en modo sencillo, solo los básicos elegidos.
            val tiles = homeTiles(data)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionTitle(if (data.simpleMode) "Lo básico" else "Mis espacios", null) {}
                tiles.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { t ->
                            val direct = t.pinned || t.simple
                            SpaceTile(t.id, t.node.name, if (direct) t.id in IosAvailability.ready else IosAvailability.areaHasReady(t.id), Modifier.weight(1f).testTag("acceso-${t.id}")) {
                                go(if (direct) IosAvailability.ready[t.id] ?: Screen.Node(t.id) else Screen.Area(t.id))
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        }
    }
}

/** Accesos del Inicio con los ajustes de Android: módulos apagados, apartados fijados, orden y modo sencillo. */
internal fun homeTiles(data: AppData): List<HomeTile> {
    val off = data.disabledModules.toSet()
    return if (data.simpleMode) HomeTiles.simple(off, data.simpleNodes, data.pinnedNodes, data.tileOrder)
    else HomeTiles.build(off, data.pinnedNodes, data.tileOrder)
}

@Composable
private fun Header(avatarPath: String, onAdd: () -> Unit, onSettings: () -> Unit, onSearch: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (ThemeState.current.layout == HomeLayout.SAGE || ThemeState.current.layout == HomeLayout.CLASSIC) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(Brush.verticalGradient(listOf(AllThisColors.AccentTop, AllThisColors.Sage))), contentAlignment = Alignment.Center) {
                    Icon(AllThisIcons.Check, null, tint = AllThisColors.OnAccent, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text("AllThis", style = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp), color = AllThisColors.Heading)
            }
        } else {
            AllThisBrand(AllThisColors.Sage, AllThisColors.AccentTop.copy(alpha = 0.75f), AllThisColors.Heading, Modifier.weight(1f))
        }
        RoundButton(AllThisIcons.Search, "Buscar en todo", filled = false, onClick = onSearch)
        Spacer(Modifier.width(8.dp))
        RoundButton(AllThisIcons.Add, "Nueva nota", filled = true, onClick = onAdd)
        Spacer(Modifier.width(8.dp))
        // Con foto de perfil, la foto abre Ajustes (como el avatar del Inicio de Android).
        val photo = rememberAvatar(avatarPath)
        if (photo != null) Box(Modifier.size(44.dp).clip(CircleShape).pressable(onClick = onSettings).semantics { contentDescription = "Ajustes" }) {
            androidx.compose.foundation.Image(photo, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        } else RoundButton(AllThisIcons.Settings, "Ajustes", filled = false, onClick = onSettings)
    }
}

/** Foto de perfil guardada (null si no hay o no se puede leer). */
@OptIn(org.jetbrains.compose.resources.ExperimentalResourceApi::class)
@Composable
internal fun rememberAvatar(path: String): androidx.compose.ui.graphics.ImageBitmap? = androidx.compose.runtime.remember(path) {
    if (path.isBlank()) null
    else runCatching { com.allthis.ios.data.FileIo.readBytes(path)?.decodeToImageBitmap() }.getOrNull()
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, filled: Boolean, onClick: () -> Unit) {
    val bg = if (filled) Modifier.background(Brush.verticalGradient(listOf(AllThisColors.AccentTop, AllThisColors.Sage)))
        else Modifier.background(AllThisColors.Surface).border(1.dp, AllThisColors.Outline, CircleShape)
    Box(Modifier.size(44.dp).clip(CircleShape).then(bg).pressable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = if (filled) AllThisColors.OnAccent else AllThisColors.Ink, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun Greeting(name: String) {
    val theme = ThemeState.current
    val hello = when (Format.hourNow()) { in 6..12 -> "Buenos días"; in 13..20 -> "Buenas tardes"; else -> "Buenas noches" }
    Column(Modifier.padding(start = 2.dp)) {
        Text(
            // El nombre de Ajustes › Tu perfil, como el «Hola, …» de Android.
            if (name.isBlank()) hello else "$hello, ${name.trim()}",
            modifier = Modifier.testTag("saludo"),
            style = if (theme.layout == HomeLayout.SAGE) TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp)
                else TextStyle(fontSize = 35.sp, lineHeight = 41.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp),
            color = AllThisColors.Heading,
        )
        Text(theme.tagline ?: Format.longDate(Format.today()), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
            color = if (AllThisColors.isDark) AllThisColors.InkSoft else AllThisColors.Ink.copy(alpha = 0.82f))
    }
}

/** Cápsula de líquido de Android: se llena con lo que llevas hecho hoy. */
@Composable
private fun TodayPill(left: Int, done: Int, onClick: () -> Unit) {
    val theme = ThemeState.current
    val look = when (theme.layout) {
        HomeLayout.EMERALD -> PillLook.EMERALD_GOLD
        HomeLayout.AMETHYST -> PillLook.DARK_GLASS
        HomeLayout.NEON -> PillLook.NEON
        else -> PillLook.GLASS
    }
    val darkText = look == PillLook.GLASS || look == PillLook.DARK_GLASS && !theme.isDark
    val textColor = if (look == PillLook.GLASS) AllThisColors.Ink else Color.White
    val total = left + done
    val progress = if (total == 0) 1f else done.toFloat() / total
    LiquidPill(
        progress = progress, liquidTop = theme.liquidTop, liquidBottom = theme.liquidBottom, look = look,
        rim = if (look == PillLook.NEON) AllThisColors.Sage else Color.White,
        glow = if (look == PillLook.GLASS) Color.White else theme.liquidGlow,
        modifier = Modifier.fillMaxWidth().height(150.dp).pressable(onClick = onClick),
        contentAlignment = Alignment.TopCenter,
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 30.dp, end = 30.dp, top = 26.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(AllThisIcons.Today, null, tint = if (look == PillLook.GLASS) AllThisColors.SageDark else if (look == PillLook.NEON) AllThisColors.Sage else Color.White, modifier = Modifier.size(36.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(if (left == 0) "Todo al día" else "Para hoy", style = TextStyle(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold), color = if (look == PillLook.NEON) AllThisColors.SageDeep else textColor)
                Text(if (done > 0) "$done hecha${if (done == 1) "" else "s"} hoy" else "Toca para ver tus tareas", style = TextStyle(fontSize = 14.sp), color = textColor.copy(alpha = if (darkText) 0.7f else 0.8f))
            }
            Text(left.toString(), style = TextStyle(fontSize = 44.sp, lineHeight = 46.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp), color = textColor)
        }
    }
}

@Composable
private fun Stat(value: String, label: String, icon: ImageVector, container: Color, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    AllThisCard(modifier, onClick = onClick, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(container), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Text(value, style = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp), color = AllThisColors.Ink, maxLines = 1, modifier = Modifier.padding(top = 10.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 1)
    }
}

@Composable
private fun SectionTitle(text: String, action: String?, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp), color = AllThisColors.Heading, modifier = Modifier.weight(1f))
        if (action != null) Text(action, style = MaterialTheme.typography.labelLarge, color = AllThisColors.Sage, modifier = Modifier.clip(RoundedCornerShape(8.dp)).pressable(onClick = onAction).padding(6.dp))
    }
}

@Composable
private fun TaskLine(t: TaskItem, todayIso: String, onToggle: () -> Unit) {
    val late = t.due != null && t.due < todayIso
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).border(2.dp, if (late) AllThisColors.Danger else AllThisColors.Sage, CircleShape).pressable(onClick = onToggle)
                .semantics { contentDescription = "Marcar como hecha: ${t.title}" },
        )
        Spacer(Modifier.width(12.dp))
        Text(t.title, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            textDecoration = if (t.done) TextDecoration.LineThrough else null)
        if (t.due != null) Text(if (late) "Vencida" else if (t.due == todayIso) "Hoy" else Format.date(t.due), style = MaterialTheme.typography.labelMedium,
            color = if (late) AllThisColors.Danger else AllThisColors.InkSoft)
    }
}

@Composable
private fun SpaceTile(id: String, name: String, ready: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val st = nodeStyle(id)
    Column(
        modifier.height(104.dp).clip(RoundedCornerShape(22.dp)).background(st.container).pressable(onClick = onClick).padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(st.icon, null, tint = st.accent, modifier = Modifier.size(28.dp))
            Spacer(Modifier.weight(1f))
            if (ready) Box(Modifier.size(8.dp).clip(CircleShape).background(AllThisColors.Sage))
        }
        Text(name, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 17.sp), color = if (AllThisColors.isDark) Color.White else AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
