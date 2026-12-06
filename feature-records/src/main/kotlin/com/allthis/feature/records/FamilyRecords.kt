package com.allthis.feature.records

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.data.model.GiftStatus
import com.allthis.core.data.model.LifeRecord
import com.allthis.core.data.model.PetEventKind
import com.allthis.core.data.model.RecordKind
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.organize.Relations

// =====================================================================================================
// NODE-MAS · Mascotas: vacunas y veterinario con fecha y aviso; historial
// =====================================================================================================

@Composable
internal fun PetsList(vm: RecordsViewModel, open: OpenEditor) {
    val records by vm.records.collectAsStateWithLifecycle()
    val today = remember { vm.today() }
    val all = records.orEmpty()
    val pets = all.filter { it.kind == RecordKind.PET }.sortedBy { it.title.lowercase() }
    val events = all.filter { it.kind == RecordKind.PET_EVENT }.groupBy { it.parentId }
    var toDelete by remember { mutableStateOf<LifeRecord?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        addButton("Añadir mascota") { open(Specs.pet, null, null) }
        if (records != null && pets.isEmpty()) item {
            EmptyState(AllThisIcons.Pet, "Sin mascotas", "Añade a tu mascota y apunta sus vacunas y visitas al veterinario; te avisamos el día que toca.")
        }
        items(pets, key = { it.id }) { pet ->
            val ev = events[pet.id].orEmpty()
            val upcoming = ev.filter { !it.done }.sortedBy { it.date }
            val past = ev.filter { it.done }.sortedByDescending { it.doneAt ?: it.date }
            var history by remember { mutableStateOf(false) }
            AllThisCard(Modifier.fillMaxWidth()) {
                CardHeader(AllThisIcons.Pet, AllThisColors.PeachContainer, AllThisColors.Peach, pet.title,
                    listOfNotNull(pet.note.ifBlank { null }, if (pet.isDemo) "Ejemplo" else null).joinToString(" · "))
                if (upcoming.isEmpty()) Text("Nada pendiente.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
                upcoming.forEach { e ->
                    val late = e.date?.isBefore(today) == true
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(e.title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = AllThisColors.Ink)
                            Text(listOfNotNull(petKind(e.status), e.date?.let { "${dateShort(it, today)} (${relDays(it, today)})" }, if (e.notify) "con aviso" else null).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = if (late) AllThisColors.Danger else AllThisColors.InkSoft)
                        }
                        SubtleButton("Hecho", { vm.setDone(e, true, "Anotado en el historial") }, icon = AllThisIcons.Check)
                        IconAction(AllThisIcons.Edit, "Editar ${e.title}") { open(Specs.petEvent, e, pet.id) }
                        IconAction(AllThisIcons.Delete, "Eliminar ${e.title}") { toDelete = e }
                    }
                }
                if (history) {
                    SectionTitle("Historial", Modifier.padding(top = 8.dp))
                    if (past.isEmpty()) Text("Aún no hay nada hecho.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    past.forEach { e ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${(e.doneAt ?: e.date)?.let { dateShort(it, today) } ?: ""} · ${petKind(e.status) ?: ""}: ${e.title}",
                                style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
                            IconAction(AllThisIcons.Undo, "Volver a pendiente ${e.title}") { vm.setDone(e, false) }
                            IconAction(AllThisIcons.Delete, "Eliminar ${e.title}") { toDelete = e }
                        }
                    }
                }
                CardActions(pet.title, { open(Specs.pet, pet, null) }, { toDelete = pet }) {
                    SubtleButton("Vacuna o cita", { open(Specs.petEvent, null, pet.id) }, icon = AllThisIcons.Add)
                    SubtleButton(if (history) "Ocultar" else "Historial · ${past.size}", { history = !history }, icon = AllThisIcons.History)
                }
            }
        }
    }
    toDelete?.let { r ->
        val text = if (r.kind == RecordKind.PET) "Se borran la mascota, sus vacunas, citas e historial y sus avisos." else "Se borra la cita y su aviso."
        ConfirmDelete("¿Eliminar «${r.title}»?", text, { vm.delete(r) }, { toDelete = null })
    }
}

private fun petKind(key: String) = PetEventKind.entries.firstOrNull { it.name == key }?.label

// =====================================================================================================
// NODE-REG · Regalos y relaciones: ideas por persona, comprado/dado, último contacto
// =====================================================================================================

@Composable
internal fun GiftsList(vm: RecordsViewModel, open: OpenEditor) {
    val records by vm.records.collectAsStateWithLifecycle()
    val today = remember { vm.today() }
    val all = records.orEmpty()
    val people = all.filter { it.kind == RecordKind.GIFT_PERSON }.sortedWith(compareBy<LifeRecord> { it.endDate ?: java.time.LocalDate.MAX }.thenBy { it.title.lowercase() })
    val ideas = all.filter { it.kind == RecordKind.GIFT_IDEA }.groupBy { it.parentId }
    var toDelete by remember { mutableStateOf<LifeRecord?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        addButton("Añadir persona") { open(Specs.giftPerson, null, null) }
        if (records != null && people.isEmpty()) item {
            EmptyState(AllThisIcons.Gift, "Nadie apuntado", "Añade a las personas a las que sueles regalar: guarda ideas cuando se te ocurran y cuándo hablasteis por última vez.")
        }
        items(people, key = { it.id }) { p ->
            val list = ideas[p.id].orEmpty().sortedBy { GiftStatus.entries.indexOfFirst { s -> s.name == it.status } }
            val since = Relations.daysSinceContact(p.date, today)
            val due = Relations.contactDue(p.date, today)
            AllThisCard(Modifier.fillMaxWidth()) {
                CardHeader(AllThisIcons.Gift, AllThisColors.PinkContainer, AllThisColors.Pink, p.title,
                    listOfNotNull(p.note.ifBlank { null }, if (p.isDemo) "Ejemplo" else null).joinToString(" · "))
                Pills {
                    Pill(when (since) { null -> "Sin contacto anotado"; 0L -> "Hablasteis hoy"; 1L -> "Hablasteis ayer"; else -> "Último contacto: hace $since días" },
                        container = if (due) AllThisColors.YellowContainer else AllThisColors.SageContainer, content = if (due) AllThisColors.Yellow else AllThisColors.SageDeep,
                        icon = AllThisIcons.Phone)
                    p.endDate?.let { Pill("Ocasión: ${dateShort(it, today)} (${relDays(it, today)})", icon = AllThisIcons.CalendarToday) }
                }
                if (list.isEmpty()) Text("Sin ideas de regalo todavía.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
                list.forEach { idea ->
                    val st = GiftStatus.entries.firstOrNull { it.name == idea.status } ?: GiftStatus.IDEA
                    val (bg, fg) = when (st) {
                        GiftStatus.IDEA -> AllThisColors.LavenderContainer to AllThisColors.Lavender
                        GiftStatus.BOUGHT -> AllThisColors.YellowContainer to AllThisColors.Yellow
                        GiftStatus.GIVEN -> AllThisColors.SageContainer to AllThisColors.SageDeep
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(idea.title, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink,
                                textDecoration = if (st == GiftStatus.GIVEN) TextDecoration.LineThrough else null)
                            idea.amountCents?.let { Text(money(it), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
                        }
                        // Tocar el estado lo pasa al siguiente: idea → comprado → dado → idea.
                        Pill(st.label, Modifier.pressable { vm.setStatus(idea, GiftStatus.entries[(st.ordinal + 1) % GiftStatus.entries.size].name) }, container = bg, content = fg)
                        Spacer(Modifier.width(4.dp))
                        IconAction(AllThisIcons.Edit, "Editar ${idea.title}") { open(Specs.giftIdea, idea, p.id) }
                        IconAction(AllThisIcons.Delete, "Eliminar ${idea.title}") { toDelete = idea }
                    }
                }
                CardActions(p.title, { open(Specs.giftPerson, p, null) }, { toDelete = p }) {
                    SubtleButton("Idea", { open(Specs.giftIdea, null, p.id) }, icon = AllThisIcons.Add)
                    SubtleButton("Hemos hablado hoy", { vm.touchContact(p) }, icon = AllThisIcons.Phone)
                }
            }
        }
        if (people.isNotEmpty()) item { NoteCard("Toca el estado de una idea para pasarla de «Idea» a «Comprado» y a «Dado».") }
    }
    toDelete?.let { r ->
        val text = if (r.kind == RecordKind.GIFT_PERSON) "Se borran la persona y sus ideas de regalo. No toca tus contactos ni Familia." else "Se borra esta idea."
        ConfirmDelete("¿Eliminar «${r.title}»?", text, { vm.delete(r) }, { toDelete = null })
    }
}
