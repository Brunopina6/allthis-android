package com.allthis.feature.records

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.data.model.LifeRecord
import com.allthis.core.data.model.RecordKind
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.organize.Goals
import com.allthis.core.organize.Memories
import com.allthis.core.organize.Streaks
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

private val monthFmt = DateTimeFormatter.ofPattern("LLLL 'de' yyyy", es)

// =====================================================================================================
// NODE-DIA · Diario y recuerdos: entradas por día, línea temporal y «Hace 1, 2 y 5 años»
// =====================================================================================================

@Composable
internal fun JournalList(vm: RecordsViewModel, open: OpenEditor) {
    val records by vm.records.collectAsStateWithLifecycle()
    val today = remember { vm.today() }
    val entries = records.orEmpty().filter { it.date != null }
    val memories = Memories.onThisDay(entries, { it.date!! }, today)
    val timeline = Memories.timeline(entries, { it.date!! })
    var toDelete by remember { mutableStateOf<LifeRecord?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        addButton("Escribir hoy") { open(Specs.journal, null, null) }
        if (memories.isNotEmpty()) item {
            AllThisCard(Modifier.fillMaxWidth()) {
                CardHeader(AllThisIcons.History, AllThisColors.LavenderContainer, AllThisColors.Lavender, "Tal día como hoy", null)
                memories.forEach { (years, list) ->
                    list.forEach { e ->
                        Column(Modifier.fillMaxWidth().padding(top = 10.dp).pressable { open(Specs.journal, e, null) }) {
                            Text(if (years == 1) "Hace 1 año" else "Hace $years años", style = MaterialTheme.typography.labelLarge, color = AllThisColors.Lavender)
                            Text(e.title, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                            if (e.note.isNotBlank()) Text(e.note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 3)
                        }
                    }
                }
            }
        }
        if (records != null && entries.isEmpty()) item {
            EmptyState(AllThisIcons.Journal, "Tu diario está vacío", "Escribe unas líneas sobre tu día. Dentro de un año verás aquí lo que hacías tal día como hoy.")
        }
        timeline.forEach { (month, list) ->
            item(key = "m-$month") { SectionTitle(monthFmt.format(month).replaceFirstChar { it.uppercase() }) }
            items(list, key = { it.id }) { e ->
                AllThisCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.Top) {
                        Column(Modifier.width(52.dp).padding(end = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(e.date!!.dayOfMonth.toString(), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Pink)
                            Text(e.date!!.dayOfWeek.getDisplayName(TextStyle.SHORT, es).replace(".", ""), style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(e.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                            if (e.note.isNotBlank()) Text(e.note, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, maxLines = 6)
                            if (e.tags.isNotEmpty() || e.isDemo) Pills {
                                e.tags.forEach { Pill(it, icon = AllThisIcons.Label) }
                                if (e.isDemo) Pill("Ejemplo")
                            }
                        }
                    }
                    CardActions(e.title, { open(Specs.journal, e, null) }, { toDelete = e })
                }
            }
        }
    }
    toDelete?.let { r -> ConfirmDelete("¿Eliminar «${r.title}»?", "Se borra esta entrada del diario.", { vm.delete(r) }, { toDelete = null }) }
}

// =====================================================================================================
// NODE-OBJ · Objetivos y hábitos: hábitos con marca diaria y racha; objetivos con progreso
// =====================================================================================================

@Composable
internal fun GoalsList(vm: RecordsViewModel, open: OpenEditor) {
    val records by vm.records.collectAsStateWithLifecycle()
    val logs by vm.logs.collectAsStateWithLifecycle()
    val today = remember { vm.today() }
    val all = records.orEmpty()
    val habits = all.filter { it.kind == RecordKind.HABIT }
    val goals = all.filter { it.kind == RecordKind.GOAL }.sortedBy { Goals.reached(it.progress ?: 0, it.target ?: 0) }
    var toDelete by remember { mutableStateOf<LifeRecord?>(null) }
    var adding by remember { mutableStateOf<LifeRecord?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.allthis.core.designsystem.component.PrimaryButton("Hábito", { open(Specs.habit, null, null) }, Modifier.weight(1f), icon = AllThisIcons.Add)
                com.allthis.core.designsystem.component.PrimaryButton("Objetivo", { open(Specs.goal, null, null) }, Modifier.weight(1f), icon = AllThisIcons.Add)
            }
        }
        if (records != null && all.isEmpty()) item {
            EmptyState(AllThisIcons.Flag, "Sin hábitos ni objetivos", "Un hábito se marca cada día y suma racha; un objetivo tiene una meta (600 €, 12 libros) y vas anotando lo que avanzas.")
        }
        if (habits.isNotEmpty()) item { SectionTitle("Hábitos") }
        items(habits, key = { it.id }) { h ->
            val days = logs[h.id].orEmpty().map { it.date }
            val streak = Streaks.current(days, today)
            val best = Streaks.best(days)
            val doneToday = today in days
            AllThisCard(Modifier.fillMaxWidth()) {
                CardHeader(AllThisIcons.Repeat, AllThisColors.SageContainer, AllThisColors.SageDeep, h.title,
                    listOfNotNull(if (streak == 1) "Racha: 1 día" else "Racha: $streak días", if (best > 0) "mejor: $best" else null, if (h.isDemo) "Ejemplo" else null).joinToString(" · "))
                // Última semana: toca un día para marcarlo o desmarcarlo.
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    (6 downTo 0).forEach { back ->
                        val d = today.minusDays(back.toLong())
                        val on = d in days
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(d.dayOfWeek.getDisplayName(TextStyle.NARROW, es).uppercase(), style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkSoft)
                            Box(
                                Modifier.padding(top = 4.dp).size(36.dp).clip(CircleShape)
                                    .background(if (on) AllThisColors.Sage else AllThisColors.SurfaceSubtle)
                                    .then(if (d == today) Modifier.border(2.dp, AllThisColors.SageDark, CircleShape) else Modifier)
                                    .semantics { contentDescription = "${dateLong(d)}: ${if (on) "hecho" else "sin marcar"}" }
                                    .pressable { vm.toggleDay(h, d) },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (on) Icon(AllThisIcons.Check, null, tint = AllThisColors.OnAccent, modifier = Modifier.size(18.dp))
                                else Text(d.dayOfMonth.toString(), style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
                            }
                        }
                    }
                }
                CardActions(h.title, { open(Specs.habit, h, null) }, { toDelete = h }) {
                    SubtleButton(if (doneToday) "Desmarcar hoy" else "Hecho hoy", { vm.toggleDay(h) }, icon = if (doneToday) AllThisIcons.Undo else AllThisIcons.Check)
                }
            }
        }
        if (goals.isNotEmpty()) item { SectionTitle("Objetivos") }
        items(goals, key = { it.id }) { g ->
            val progress = g.progress ?: 0
            val target = g.target ?: 0
            val pct = Goals.percent(progress, target)
            val reached = Goals.reached(progress, target)
            AllThisCard(Modifier.fillMaxWidth()) {
                CardHeader(AllThisIcons.Flag, if (reached) AllThisColors.SageContainer else AllThisColors.YellowContainer, if (reached) AllThisColors.SageDeep else AllThisColors.Yellow,
                    g.title, listOfNotNull("$progress de $target ${g.unit}".trim(), g.endDate?.let { "hasta el ${dateShort(it, today)}" }, if (g.isDemo) "Ejemplo" else null).joinToString(" · ")) {
                    Text("$pct %", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                }
                Column(Modifier.padding(top = 10.dp)) { Progress(pct / 100f, if (reached) AllThisColors.SageDeep else AllThisColors.Sage) }
                if (reached) Text("¡Conseguido!", style = MaterialTheme.typography.labelLarge, color = AllThisColors.SageDeep, modifier = Modifier.padding(top = 6.dp))
                if (adding?.id == g.id) {
                    var amount by rememberSaveable(g.id) { mutableStateOf("") }
                    val n = amount.toLongOrNull()
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        AllThisTextField(amount, { amount = it.filter { c -> c.isDigit() || c == '-' }.take(9) }, "Cuánto has avanzado", Modifier.weight(1f), number = true,
                            supporting = "Usa un número negativo para corregir")
                        IconAction(AllThisIcons.Check, "Anotar avance", tint = AllThisColors.SageDark) { if (n != null && n != 0L) { vm.addProgress(g, n); adding = null } }
                    }
                }
                CardActions(g.title, { open(Specs.goal, g, null) }, { toDelete = g }) {
                    SubtleButton(if (adding?.id == g.id) "Cancelar" else "Anotar avance", { adding = if (adding?.id == g.id) null else g }, icon = AllThisIcons.Add)
                }
            }
        }
    }
    toDelete?.let { r -> ConfirmDelete("¿Eliminar «${r.title}»?", "Se borran también sus marcas y su historial.", { vm.delete(r) }, { toDelete = null }) }
}
