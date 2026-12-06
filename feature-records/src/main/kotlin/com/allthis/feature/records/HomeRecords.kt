package com.allthis.feature.records

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.common.text.TextNormalizer
import com.allthis.core.data.model.LifeRecord
import com.allthis.core.data.model.StorageSpot
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.organize.LendState
import com.allthis.core.organize.Lending
import com.allthis.core.organize.WaterState
import com.allthis.core.organize.Watering
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private fun lendColors(s: LendState): Pair<Color, Color> = when (s) {
    LendState.OVERDUE -> AllThisColors.PinkContainer to AllThisColors.Pink
    LendState.SOON -> AllThisColors.YellowContainer to AllThisColors.Yellow
    LendState.OUT -> AllThisColors.PeachContainer to AllThisColors.Peach
    LendState.RETURNED -> AllThisColors.SageContainer to AllThisColors.SageDeep
}

// =====================================================================================================
// NODE-PRS · Objetos prestados
// =====================================================================================================

@Composable
internal fun LentList(vm: RecordsViewModel, open: OpenEditor) {
    val records by vm.records.collectAsStateWithLifecycle()
    val today = remember { vm.today() }
    val all = records.orEmpty()
    val order = listOf(LendState.OVERDUE, LendState.SOON, LendState.OUT)
    val out = all.filter { !it.done }.sortedWith(compareBy<LifeRecord> { order.indexOf(Lending.state(it.endDate, false, today)) }.thenBy { it.endDate ?: LocalDate.MAX })
    val back = all.filter { it.done }.sortedByDescending { it.doneAt }
    var showBack by rememberSaveable { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<LifeRecord?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        addButton("Prestar algo") { open(Specs.lent, null, null) }
        if (records != null && out.isEmpty()) item {
            EmptyState(AllThisIcons.Undo, "No tienes nada prestado", "Apunta qué prestas y a quién; si pones fecha de devolución, te avisamos ese día.")
        }
        items(out, key = { it.id }) { r ->
            val s = Lending.state(r.endDate, false, today)
            val (bg, fg) = lendColors(s)
            AllThisCard(Modifier.fillMaxWidth()) {
                CardHeader(AllThisIcons.Undo, bg, fg, r.title, listOfNotNull(r.person.ifBlank { null }?.let { "A $it" }, if (r.isDemo) "Ejemplo" else null).joinToString(" · "))
                Pills {
                    Pill(s.label, container = bg, content = fg)
                    r.date?.let { Pill("Desde el ${dateShort(it, today)}", icon = AllThisIcons.CalendarToday) }
                    r.endDate?.let { Pill("Devolver ${relDays(it, today)}", icon = AllThisIcons.Restore) }
                    if (r.notify && r.endDate != null) Pill("Con aviso", icon = AllThisIcons.Bell)
                }
                if (r.note.isNotBlank()) Text(r.note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
                CardActions(r.title, { open(Specs.lent, r, null) }, { toDelete = r }) {
                    SubtleButton("Me lo ha devuelto", { vm.setDone(r, true, "Marcado como devuelto") }, icon = AllThisIcons.Check)
                }
            }
        }
        if (back.isNotEmpty()) item {
            SubtleButton(if (showBack) "Ocultar devueltos" else "Devueltos · ${back.size}", { showBack = !showBack }, icon = AllThisIcons.History)
        }
        if (showBack) items(back, key = { "d-${it.id}" }) { r ->
            AllThisCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.title, style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft)
                        Text(listOfNotNull(r.person.ifBlank { null }, r.doneAt?.let { "devuelto el ${dateShort(it, today)}" }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    }
                    SubtleButton("Volver a prestado", { vm.setDone(r, false) })
                    IconAction(AllThisIcons.Delete, "Eliminar ${r.title}") { toDelete = r }
                }
            }
        }
    }
    toDelete?.let { r -> ConfirmDelete("¿Eliminar «${r.title}»?", "Se borra el préstamo y su aviso.", { vm.delete(r) }, { toDelete = null }) }
}

// =====================================================================================================
// NODE-DON · Dónde guardé las cosas
// =====================================================================================================

@Composable
internal fun WhereIsList(vm: RecordsViewModel, open: OpenEditor) {
    val records by vm.records.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var toDelete by remember { mutableStateOf<LifeRecord?>(null) }
    val all = records.orEmpty().sortedBy { it.title.lowercase() }
    val shown = if (query.isBlank()) all else all.filter {
        TextNormalizer.matches(listOf(it.title, it.place, it.note, it.tags.joinToString(" "), spotLabel(it.status)).joinToString(" "), query)
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        addButton("Apuntar dónde guardo algo") { open(Specs.stored, null, null) }
        if (all.isNotEmpty()) item { AllThisTextField(query, { query = it }, "Buscar", placeholder = "Objeto, sitio o etiqueta", leading = AllThisIcons.Search) }
        if (records != null && all.isEmpty()) item {
            EmptyState(AllThisIcons.Box, "Aún no has guardado nada", "Apunta dónde dejas las cosas que se usan poco (papeles, adornos, cargadores) y las encontrarás a la primera.")
        }
        if (all.isNotEmpty() && shown.isEmpty()) item {
            Text("Nada coincide con «$query».", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
        }
        items(shown, key = { it.id }) { r ->
            AllThisCard(Modifier.fillMaxWidth()) {
                CardHeader(AllThisIcons.Box, AllThisColors.YellowContainer, AllThisColors.Yellow, r.title,
                    listOfNotNull(spotLabel(r.status), r.place.ifBlank { null }, if (r.isDemo) "Ejemplo" else null).joinToString(" · "))
                if (r.note.isNotBlank()) Text(r.note, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp))
                if (r.tags.isNotEmpty()) Pills { r.tags.forEach { Pill(it, icon = AllThisIcons.Label) } }
                CardActions(r.title, { open(Specs.stored, r, null) }, { toDelete = r })
            }
        }
    }
    toDelete?.let { r -> ConfirmDelete("¿Eliminar «${r.title}»?", "Solo se borra la anotación, no el objeto.", { vm.delete(r) }, { toDelete = null }) }
}

private fun spotLabel(key: String) = StorageSpot.entries.firstOrNull { it.name == key }?.label

// =====================================================================================================
// NODE-PLA · Plantas y jardín
// =====================================================================================================

private fun waterColors(s: WaterState): Pair<Color, Color> = when (s) {
    WaterState.DUE -> AllThisColors.PinkContainer to AllThisColors.Pink
    WaterState.TODAY -> AllThisColors.YellowContainer to AllThisColors.Yellow
    WaterState.SOON -> AllThisColors.BlueContainer to AllThisColors.Blue
    WaterState.OK -> AllThisColors.SageContainer to AllThisColors.SageDeep
}

internal fun LifeRecord.createdDay(): LocalDate = Instant.ofEpochMilli(createdAt).atZone(ZoneId.systemDefault()).toLocalDate()

@Composable
internal fun PlantsList(vm: RecordsViewModel, open: OpenEditor) {
    val records by vm.records.collectAsStateWithLifecycle()
    val logs by vm.logs.collectAsStateWithLifecycle()
    val today = remember { vm.today() }
    var toDelete by remember { mutableStateOf<LifeRecord?>(null) }
    var otherDay by remember { mutableStateOf<LifeRecord?>(null) }
    fun next(r: LifeRecord) = Watering.next(logs[r.id]?.maxOfOrNull { it.date }, r.everyDays, r.createdDay())
    val all = records.orEmpty().sortedWith(compareBy<LifeRecord> { next(it) ?: LocalDate.MAX }.thenBy { it.title.lowercase() })

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        addButton("Añadir planta") { open(Specs.plant, null, null) }
        if (records != null && all.isEmpty()) item {
            EmptyState(AllThisIcons.Plant, "Sin plantas apuntadas", "Añade tus plantas con cada cuántos días se riegan; al marcar «Regada hoy» calculamos el próximo riego.")
        }
        items(all, key = { it.id }) { r ->
            val n = next(r)
            val s = Watering.state(n, today)
            val (bg, fg) = waterColors(s)
            var history by remember { mutableStateOf(false) }
            val l = logs[r.id].orEmpty()
            AllThisCard(Modifier.fillMaxWidth()) {
                CardHeader(AllThisIcons.Plant, bg, fg, r.title, listOfNotNull(r.place.ifBlank { null }, if (r.isDemo) "Ejemplo" else null).joinToString(" · "))
                Pills {
                    Pill(s.label, container = bg, content = fg, icon = AllThisIcons.Water)
                    r.everyDays?.let { Pill(if (it == 1) "Cada día" else "Cada $it días", icon = AllThisIcons.Repeat) }
                    n?.let { Pill("Próximo: ${relDays(it, today)}", icon = AllThisIcons.CalendarToday) }
                    l.firstOrNull()?.let { Pill("Último: ${dateShort(it.date, today)}") }
                    if (r.notify) Pill("Con aviso", icon = AllThisIcons.Bell)
                }
                if (r.note.isNotBlank()) Text(r.note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
                CardActions(r.title, { open(Specs.plant, r, null) }, { toDelete = r }) {
                    SubtleButton("Regada hoy", { vm.water(r) }, icon = AllThisIcons.Water)
                    SubtleButton("Otro día", { otherDay = r }, icon = AllThisIcons.CalendarToday)
                    SubtleButton(if (history) "Ocultar" else "Historial", { history = !history }, icon = AllThisIcons.History)
                }
                if (history) {
                    if (l.isEmpty()) Text("Aún no hay riegos anotados.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    l.take(10).forEach { log ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(dateLong(log.date), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                            IconAction(AllThisIcons.Close, "Borrar el riego del ${dateShort(log.date, today)}") { vm.deleteLog(log) }
                        }
                    }
                }
            }
        }
        if (all.isNotEmpty()) item { NoteCard("Si activas el aviso de una planta, al pulsar «Hecho» en la notificación se anota como regada hoy.") }
    }
    otherDay?.let { r -> PickDateDialog(today, "¿Qué día la regaste?", onPick = { vm.water(r, it) }, onDismiss = { otherDay = null }, notAfter = today) }
    toDelete?.let { r -> ConfirmDelete("¿Eliminar «${r.title}»?", "Se borran la planta, sus riegos y su aviso.", { vm.delete(r) }, { toDelete = null }) }
}
