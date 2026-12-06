package com.allthis.feature.records

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.data.model.EmergencySection
import com.allthis.core.data.model.LifeRecord
import com.allthis.core.data.model.PantryEnd
import com.allthis.core.data.model.PantrySpot
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.finance.Money
import com.allthis.core.organize.Pantry
import com.allthis.core.organize.PantryState
import com.allthis.core.organize.Wishes

// =====================================================================================================
// 0.9.19 · NODE-DES · Despensa con caducidades
// =====================================================================================================

private fun pantryColors(s: PantryState): Pair<Color, Color> = when (s) {
    PantryState.EXPIRED -> AllThisColors.PinkContainer to AllThisColors.Pink
    PantryState.SOON -> AllThisColors.YellowContainer to AllThisColors.Yellow
    PantryState.OK -> AllThisColors.SageContainer to AllThisColors.SageDeep
    PantryState.UNDATED -> AllThisColors.SurfaceSubtle to AllThisColors.InkSoft
}

private fun spotLabelOf(key: String) = PantrySpot.entries.firstOrNull { it.name == key }?.label

private fun quantityText(r: LifeRecord) = r.progress?.let { q -> listOf(q.toString(), r.unit).filter { it.isNotBlank() }.joinToString(" ") }

@Composable
internal fun PantryList(vm: RecordsViewModel, open: OpenEditor) {
    val records by vm.records.collectAsStateWithLifecycle()
    val logs by vm.logs.collectAsStateWithLifecycle()
    val today = remember { vm.today() }
    var spot by rememberSaveable { mutableStateOf("") } // "" = todo
    var showDone by rememberSaveable { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<LifeRecord?>(null) }
    val all = records.orEmpty()
    val active = Pantry.sorted(all.filter { !it.done && (spot.isEmpty() || it.status == spot) }, { it.date }, { it.title })
    val finished = all.filter { it.done }.sortedByDescending { it.doneAt }
    val expired = all.count { !it.done && Pantry.state(it.date, today) == PantryState.EXPIRED }
    val soon = all.count { !it.done && Pantry.state(it.date, today) == PantryState.SOON }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        addButton("Añadir producto") { open(Specs.pantry, null, null) }
        if (records != null && all.none { !it.done }) item {
            EmptyState(AllThisIcons.Cart, "La despensa está vacía", "Apunta lo que tienes en la nevera, el congelador o la despensa con su fecha de caducidad y te avisamos el día antes.")
        }
        if (all.any { !it.done }) item {
            Column {
                if (expired > 0 || soon > 0) Pills {
                    if (expired > 0) Pill(if (expired == 1) "1 caducado" else "$expired caducados", container = AllThisColors.PinkContainer, content = AllThisColors.Pink, icon = AllThisIcons.Warning)
                    if (soon > 0) Pill(if (soon == 1) "1 caduca pronto" else "$soon caducan pronto", container = AllThisColors.YellowContainer, content = AllThisColors.Yellow, icon = AllThisIcons.Expiry)
                }
                Row(Modifier.padding(top = 8.dp)) {
                    ChoiceChips(listOf("") + PantrySpot.entries.map { it.name }, spot, { k -> spotLabelOf(k) ?: "Todo" }, { spot = it })
                }
            }
        }
        if (all.any { !it.done } && active.isEmpty()) item {
            Text("No hay nada en ${spotLabelOf(spot)?.lowercase() ?: "este sitio"}.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
        }
        items(active, key = { it.id }) { r ->
            val s = Pantry.state(r.date, today)
            val (bg, fg) = pantryColors(s)
            AllThisCard(Modifier.fillMaxWidth()) {
                CardHeader(AllThisIcons.Cart, bg, fg, r.title,
                    listOfNotNull(spotLabelOf(r.status), quantityText(r), if (r.isDemo) "Ejemplo" else null).joinToString(" · "))
                Pills {
                    val d = r.date
                    Pill(
                        when {
                            d == null -> s.label
                            s == PantryState.EXPIRED -> "Caducó ${relDays(d, today)}"
                            else -> "Caduca ${relDays(d, today)}"
                        },
                        container = bg, content = fg, icon = AllThisIcons.Expiry,
                    )
                    d?.let { Pill(dateShort(it, today), icon = AllThisIcons.CalendarToday) }
                    if (r.notify && d != null && s != PantryState.EXPIRED) Pill("Con aviso", icon = AllThisIcons.Bell)
                }
                if (r.note.isNotBlank()) Text(r.note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
                CardActions(r.title, { open(Specs.pantry, r, null) }, { toDelete = r }) {
                    SubtleButton("Gastado", { vm.finishPantry(r, PantryEnd.USED) }, icon = AllThisIcons.Check)
                    SubtleButton("Tirado", { vm.finishPantry(r, PantryEnd.WASTED) }, icon = AllThisIcons.Close)
                }
            }
        }
        if (finished.isNotEmpty()) item {
            SubtleButton(if (showDone) "Ocultar gastados y tirados" else "Gastados y tirados · ${finished.size}", { showDone = !showDone }, icon = AllThisIcons.History)
        }
        if (showDone) items(finished, key = { "d-${it.id}" }) { r ->
            val end = logs[r.id].orEmpty().firstOrNull { l -> PantryEnd.entries.any { it.label == l.note } }?.note ?: PantryEnd.USED.label
            AllThisCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.title, style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft)
                        Text(listOfNotNull(end, r.doneAt?.let { "el ${dateShort(it, today)}" }).joinToString(" "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    }
                    SubtleButton("Volver a la despensa", { vm.setDone(r, false) })
                    IconAction(AllThisIcons.Delete, "Eliminar ${r.title}") { toDelete = r }
                }
            }
        }
        if (all.isNotEmpty()) item { NoteCard("Si activas el aviso de un producto, al pulsar «Hecho» en la notificación se marca como gastado.") }
    }
    toDelete?.let { r -> ConfirmDelete("¿Eliminar «${r.title}»?", "Se borran el producto, su historial y su aviso.", { vm.delete(r) }, { toDelete = null }) }
}

// =====================================================================================================
// 0.9.19 · NODE-PRC · Lista de deseos con precio objetivo (el precio lo escribe el usuario; no se consulta ninguna web)
// =====================================================================================================

private fun looksLikeLink(text: String) = text.startsWith("http://") || text.startsWith("https://")

@Composable
internal fun WishList(vm: RecordsViewModel, open: OpenEditor) {
    val records by vm.records.collectAsStateWithLifecycle()
    val logs by vm.logs.collectAsStateWithLifecycle()
    val today = remember { vm.today() }
    val context = LocalContext.current
    var showBought by rememberSaveable { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<LifeRecord?>(null) }
    var pricing by remember { mutableStateOf<LifeRecord?>(null) }
    val all = records.orEmpty()
    val wanted = all.filter { !it.done }
        .sortedWith(compareBy<LifeRecord> { !Wishes.reached(it.amountCents, it.target) }.thenBy { Wishes.gap(it.amountCents, it.target) ?: Long.MAX_VALUE }.thenBy { it.title.lowercase() })
    val bought = all.filter { it.done }.sortedByDescending { it.doneAt }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        addButton("Añadir deseo") { open(Specs.wish, null, null) }
        if (records != null && wanted.isEmpty()) item {
            EmptyState(AllThisIcons.Trend, "Tu lista de deseos está vacía", "Apunta lo que quieres comprar y a qué precio te lo comprarías; cuando actualices el precio verás si ya ha llegado.")
        }
        items(wanted, key = { it.id }) { r ->
            val reached = Wishes.reached(r.amountCents, r.target)
            val (bg, fg) = if (reached) AllThisColors.SageContainer to AllThisColors.SageDeep else AllThisColors.BlueContainer to AllThisColors.Blue
            val prices = logs[r.id].orEmpty().mapNotNull { it.value }
            AllThisCard(Modifier.fillMaxWidth()) {
                CardHeader(AllThisIcons.Trend, bg, fg, r.title,
                    listOfNotNull(r.note.ifBlank { null }?.takeUnless { looksLikeLink(it) }, if (r.isDemo) "Ejemplo" else null).joinToString(" · ")) {
                    r.amountCents?.let { Text(money(it), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = fg) }
                }
                Pills {
                    if (reached) Pill("Precio objetivo alcanzado", container = bg, content = fg, icon = AllThisIcons.Check)
                    else Wishes.gap(r.amountCents, r.target)?.let { Pill("Faltan ${money(it)}", container = bg, content = fg) }
                    r.target?.let { Pill("Objetivo ${money(it)}", icon = AllThisIcons.Flag) }
                    if (prices.size > 1 && r.amountCents != null && prices.min() < r.amountCents!!) Pill("Mínimo anotado ${money(prices.min())}", icon = AllThisIcons.History)
                    logs[r.id]?.firstOrNull { it.value != null }?.let { Pill("Precio del ${dateShort(it.date, today)}", icon = AllThisIcons.CalendarToday) }
                }
                CardActions(r.title, { open(Specs.wish, r, null) }, { toDelete = r }) {
                    SubtleButton("Actualizar precio", { pricing = r }, icon = AllThisIcons.Refresh)
                    SubtleButton("Comprado", { vm.setDone(r, true, "Marcado como comprado") }, icon = AllThisIcons.Check)
                    if (looksLikeLink(r.note)) SubtleButton("Abrir enlace", {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.note)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }, icon = AllThisIcons.OpenExternal)
                }
            }
        }
        if (bought.isNotEmpty()) item {
            SubtleButton(if (showBought) "Ocultar comprados" else "Comprados · ${bought.size}", { showBought = !showBought }, icon = AllThisIcons.History)
        }
        if (showBought) items(bought, key = { "b-${it.id}" }) { r ->
            AllThisCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.title, style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft, textDecoration = TextDecoration.LineThrough)
                        Text(listOfNotNull(r.amountCents?.let { money(it) }, r.doneAt?.let { "comprado el ${dateShort(it, today)}" }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    }
                    SubtleButton("Volver a la lista", { vm.setDone(r, false) })
                    IconAction(AllThisIcons.Delete, "Eliminar ${r.title}") { toDelete = r }
                }
            }
        }
        if (all.isNotEmpty()) item { NoteCard("Los precios los escribes tú: AllThis no consulta ninguna tienda. Cada precio nuevo queda guardado para ver el mínimo.") }
    }
    pricing?.let { r -> PriceDialog(r, onSave = { vm.updatePrice(r, it) }, onDismiss = { pricing = null }) }
    toDelete?.let { r -> ConfirmDelete("¿Eliminar «${r.title}»?", "Se borran el deseo y su historial de precios.", { vm.delete(r) }, { toDelete = null }) }
}

@Composable
private fun PriceDialog(r: LifeRecord, onSave: (Long) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val cents = text.takeIf { it.isNotBlank() }?.let { Money.parse(it) }?.takeIf { it > 0 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Precio de «${r.title}»") },
        text = {
            AllThisTextField(text, { text = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(12) }, "Precio actual (€)", number = true,
                placeholder = r.amountCents?.let { money(it) } ?: "0,00", isError = text.isNotBlank() && cents == null)
        },
        confirmButton = { TextButton({ cents?.let(onSave); onDismiss() }, enabled = cents != null) { Text("Guardar") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
}

// =====================================================================================================
// 0.9.19 · NODE-EME · Ficha de emergencia. Datos de salud: solo en el móvil; nunca en el buscador ni en el widget.
// =====================================================================================================

internal fun sectionOf(r: LifeRecord) = EmergencySection.entries.firstOrNull { it.name == r.status } ?: EmergencySection.OTHER

/** Solo cifras y «+»: lo que entiende el marcador. */
internal fun dialable(phone: String) = phone.filter { it.isDigit() || it == '+' }.takeIf { it.count(Char::isDigit) >= 3 }

@Composable
internal fun EmergencyCard(vm: RecordsViewModel, open: OpenEditor) {
    val records by vm.records.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var toDelete by remember { mutableStateOf<LifeRecord?>(null) }
    val bySection = records.orEmpty().groupBy { sectionOf(it) }

    // Abre el marcador con el número puesto; la llamada la hace el usuario (no hace falta el permiso CALL_PHONE).
    fun dial(number: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { vm.message.value = "No hay ninguna app para llamar" }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            NoteCard("Lo esencial para quien te atienda en una urgencia. Se guarda solo en este móvil (y en tus copias cifradas): no sale en el buscador ni en el widget.",
                container = AllThisColors.PinkContainer, tint = AllThisColors.Pink, icon = AllThisIcons.Heart)
        }
        if (records != null && records.orEmpty().isEmpty()) item {
            EmptyState(AllThisIcons.Heart, "Tu ficha está vacía", "Empieza por tu grupo sanguíneo, tus alergias y a quién hay que llamar.")
        }
        EmergencySection.entries.forEach { section ->
            val list = bySection[section].orEmpty()
            item(key = "s-${section.name}") {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle(section.label, Modifier.weight(1f))
                        if (section != EmergencySection.BLOOD || list.isEmpty()) SubtleButton("Añadir", { open(Specs.emergency(section), null, null) }, icon = AllThisIcons.Add)
                    }
                    if (list.isEmpty()) Text("Nada anotado.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    list.forEach { r ->
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(r.title, style = (if (section == EmergencySection.BLOOD) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium)
                                    .copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                                val detail = listOfNotNull(r.person.ifBlank { null }, r.place.ifBlank { null }, r.note.ifBlank { null }).joinToString(" · ")
                                if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                            }
                            val number = if (section.callable) dialable(r.place) else null
                            if (number != null) IconAction(AllThisIcons.Phone, "Llamar a ${r.person.ifBlank { r.title }}", tint = AllThisColors.SageDeep) { dial(number) }
                            IconAction(AllThisIcons.Edit, "Editar ${r.title}") { open(Specs.emergency(section), r, null) }
                            IconAction(AllThisIcons.Delete, "Eliminar ${r.title}") { toDelete = r }
                        }
                    }
                }
            }
        }
    }
    toDelete?.let { r -> ConfirmDelete("¿Eliminar «${r.title}»?", "Se quita de tu ficha de emergencia.", { vm.delete(r) }, { toDelete = null }) }
}
