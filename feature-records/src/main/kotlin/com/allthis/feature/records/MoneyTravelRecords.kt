package com.allthis.feature.records

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.data.model.DebtDirection
import com.allthis.core.data.model.LifeRecord
import com.allthis.core.data.model.RecordKind
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.organize.Balances
import com.allthis.core.organize.DebtEntry
import com.allthis.core.organize.Itinerary
import com.allthis.core.organize.SplitExpense
import com.allthis.core.organize.Splits
import com.allthis.core.organize.TripState
import com.allthis.core.organize.Trips

// =====================================================================================================
// NODE-PRE · Dinero prestado y gastos compartidos
// =====================================================================================================

private fun LifeRecord.entry() = DebtEntry(person, amountCents ?: 0, direction != DebtDirection.I_OWE, done)

@Composable
internal fun DebtsList(vm: RecordsViewModel, open: OpenEditor) {
    val records by vm.records.collectAsStateWithLifecycle()
    val today = remember { vm.today() }
    // Desde 0.9.19 este nodo también guarda los repartos entre varios (grupos y sus gastos).
    val all = records.orEmpty().filter { it.kind == RecordKind.DEBT }
    val groups = records.orEmpty().filter { it.kind == RecordKind.SPLIT_GROUP }.sortedWith(compareByDescending<LifeRecord> { it.date }.thenByDescending { it.id })
    val expenses = records.orEmpty().filter { it.kind == RecordKind.SPLIT_EXPENSE }.groupBy { it.parentId }
    val pending = all.filter { !it.done }.sortedByDescending { it.date }
    val settled = all.filter { it.done }.sortedByDescending { it.doneAt }
    val balances = Balances.perPerson(all.map { it.entry() })
    val (owed, owe) = Balances.totals(all.map { it.entry() })
    var showSettled by rememberSaveable { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<LifeRecord?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        addButton("Nuevo apunte") { open(Specs.debt, null, null) }
        if (records != null && all.isEmpty() && groups.isEmpty()) item {
            EmptyState(AllThisIcons.Handshake, "Sin cuentas pendientes", "Apunta lo que te deben y lo que debes (una cena, unas entradas) y verás el saldo con cada persona.")
        }
        if (pending.isNotEmpty()) item {
            AllThisCard(Modifier.fillMaxWidth()) {
                Row {
                    Column(Modifier.weight(1f)) {
                        Text("Me deben", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
                        Text(money(owed), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.SageDeep)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Debo", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
                        Text(money(owe), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Pink)
                    }
                }
                SectionTitle("Saldo por persona", Modifier.padding(top = 10.dp))
                balances.forEach { b ->
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(b.person, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                        Text(
                            when { b.cents > 0 -> "te debe ${money(b.cents)}"; b.cents < 0 -> "le debes ${money(-b.cents)}"; else -> "en paz" },
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = when { b.cents > 0 -> AllThisColors.SageDeep; b.cents < 0 -> AllThisColors.Pink; else -> AllThisColors.InkSoft },
                        )
                    }
                }
            }
        }
        if (pending.isNotEmpty()) item { SectionTitle("Pendientes") }
        items(pending, key = { it.id }) { r -> DebtCard(r, today, vm, edit = { open(Specs.debt, r, null) }, delete = { toDelete = r }) }
        if (settled.isNotEmpty()) item {
            SubtleButton(if (showSettled) "Ocultar saldados" else "Saldados · ${settled.size}", { showSettled = !showSettled }, icon = AllThisIcons.History)
        }
        if (showSettled) items(settled, key = { "s-${it.id}" }) { r -> DebtCard(r, today, vm, edit = null, delete = { toDelete = r }) }

        // ---- 0.9.19 · Repartos entre varios
        item {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Repartos entre varios", Modifier.weight(1f))
                SubtleButton("Nuevo reparto", { open(Specs.splitGroup, LifeRecord(kind = RecordKind.SPLIT_GROUP, title = "", tags = listOf("Yo"), date = today), null) }, icon = AllThisIcons.Add)
            }
        }
        if (records != null && groups.isEmpty()) item {
            Text("Para un viaje o un piso compartido: apunta quién paga cada gasto y te decimos quién tiene que pagar a quién, con el mínimo de pagos.",
                style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
        }
        items(groups, key = { "g-${it.id}" }) { g ->
            SplitGroupCard(g, expenses[g.id].orEmpty(), today, open, onDelete = { toDelete = it })
        }
        if (all.isNotEmpty() || groups.isNotEmpty()) item { NoteCard("Estos apuntes son solo tuyos: no se envían a nadie ni se mezclan con los movimientos de Finanzas.") }
    }
    toDelete?.let { r ->
        when (r.kind) {
            RecordKind.SPLIT_GROUP -> ConfirmDelete("¿Eliminar el reparto «${r.title}»?", "Se borran el reparto y todos sus gastos.", { vm.delete(r) }, { toDelete = null })
            RecordKind.SPLIT_EXPENSE -> ConfirmDelete("¿Eliminar «${r.title}»?", "Se quita el gasto y se recalculan los saldos.", { vm.delete(r) }, { toDelete = null })
            else -> ConfirmDelete("¿Eliminar «${r.title}»?", "Se borra el apunte y deja de contar en el saldo.", { vm.delete(r) }, { toDelete = null })
        }
    }
}

private fun LifeRecord.split() = SplitExpense(person, amountCents ?: 0, tags)

@Composable
private fun SplitGroupCard(g: LifeRecord, expenses: List<LifeRecord>, today: java.time.LocalDate, open: OpenEditor, onDelete: (LifeRecord) -> Unit) {
    val sorted = expenses.sortedWith(compareByDescending<LifeRecord> { it.date }.thenByDescending { it.id })
    val balances = Splits.balances(g.tags, sorted.map { it.split() })
    val transfers = Splits.settle(balances)
    val total = Splits.total(sorted.map { it.split() })
    val people = balances.map { it.person }
    var showExpenses by rememberSaveable(g.id) { mutableStateOf(false) }
    AllThisCard(Modifier.fillMaxWidth()) {
        CardHeader(AllThisIcons.Family, AllThisColors.LavenderContainer, AllThisColors.Lavender, g.title,
            listOfNotNull(if (people.size == 1) "1 persona" else "${people.size} personas", if (sorted.size == 1) "1 gasto" else "${sorted.size} gastos",
                if (g.isDemo) "Ejemplo" else null).joinToString(" · ")) {
            Text(money(total), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Lavender)
        }
        if (sorted.isNotEmpty()) {
            SectionTitle("Saldos", Modifier.padding(top = 10.dp))
            balances.forEach { b ->
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(b.person, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
                        Text("Pagó ${money(b.paid)} · le toca ${money(b.share)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    Text(
                        when { b.cents > 0 -> "recibe ${money(b.cents)}"; b.cents < 0 -> "pone ${money(-b.cents)}"; else -> "en paz" },
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = when { b.cents > 0 -> AllThisColors.SageDeep; b.cents < 0 -> AllThisColors.Pink; else -> AllThisColors.InkSoft },
                    )
                }
            }
            SectionTitle("Para quedar en paz", Modifier.padding(top = 10.dp))
            if (transfers.isEmpty()) Text("Todo cuadrado: nadie debe nada.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.SageDeep)
            transfers.forEach { t ->
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${t.from} → ${t.to}", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                    Text(money(t.cents), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                }
            }
        } else Text("Aún no hay gastos. Añade el primero.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
        if (showExpenses) {
            SectionTitle("Gastos", Modifier.padding(top = 10.dp))
            sorted.forEach { e ->
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.title, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
                        Text(listOfNotNull("Pagó ${e.person}", if (e.tags.isEmpty()) "entre todos" else "entre ${e.tags.joinToString(", ")}", e.date?.let { dateShort(it, today) })
                            .joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    Text(money(e.amountCents ?: 0), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                    IconAction(AllThisIcons.Edit, "Editar ${e.title}") { open(Specs.splitExpense(people), e, g.id) }
                    IconAction(AllThisIcons.Close, "Quitar ${e.title}") { onDelete(e) }
                }
            }
        }
        CardActions(g.title, { open(Specs.splitGroup, g, null) }, { onDelete(g) }) {
            SubtleButton("Añadir gasto", { open(Specs.splitExpense(people), null, g.id) }, icon = AllThisIcons.Add)
            if (sorted.isNotEmpty()) SubtleButton(if (showExpenses) "Ocultar gastos" else "Ver gastos", { showExpenses = !showExpenses }, icon = AllThisIcons.List)
        }
    }
}

@Composable
private fun DebtCard(r: LifeRecord, today: java.time.LocalDate, vm: RecordsViewModel, edit: (() -> Unit)?, delete: () -> Unit) {
    val owedToMe = r.direction != DebtDirection.I_OWE
    AllThisCard(Modifier.fillMaxWidth()) {
        CardHeader(
            if (owedToMe) AllThisIcons.Wallet else AllThisIcons.Card,
            if (owedToMe) AllThisColors.SageContainer else AllThisColors.PinkContainer, if (owedToMe) AllThisColors.SageDeep else AllThisColors.Pink,
            r.title, listOfNotNull(if (owedToMe) "${r.person} te debe" else "Debes a ${r.person}", r.date?.let { dateShort(it, today) }, if (r.isDemo) "Ejemplo" else null).joinToString(" · "),
        ) {
            Text(money(r.amountCents ?: 0), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = if (r.done) AllThisColors.InkMuted else if (owedToMe) AllThisColors.SageDeep else AllThisColors.Pink,
                textDecoration = if (r.done) TextDecoration.LineThrough else null)
        }
        if (r.note.isNotBlank()) Text(r.note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
        CardActions(r.title, edit, delete) {
            if (r.done) SubtleButton("Volver a pendiente", { vm.setDone(r, false) }, icon = AllThisIcons.Undo)
            else SubtleButton(if (owedToMe) "Me lo ha devuelto" else "Ya lo he devuelto", { vm.setDone(r, true, "Saldado") }, icon = AllThisIcons.Check)
        }
    }
}

// =====================================================================================================
// NODE-VIA · Viajes: destino, fechas, presupuesto, equipaje y notas de reservas
// =====================================================================================================

@Composable
internal fun TripsList(vm: RecordsViewModel, open: OpenEditor) {
    val records by vm.records.collectAsStateWithLifecycle()
    val today = remember { vm.today() }
    val all = records.orEmpty()
    val order = listOf(TripState.ONGOING, TripState.UPCOMING, TripState.UNDATED, TripState.PAST)
    val trips = all.filter { it.kind == RecordKind.TRIP }
        .sortedWith(compareBy<LifeRecord> { order.indexOf(Trips.state(it.date, it.endDate, today)) }.thenBy { it.date ?: java.time.LocalDate.MAX })
    val packing = all.filter { it.kind == RecordKind.PACK_ITEM }.groupBy { it.parentId }
    val itinerary = all.filter { it.kind == RecordKind.ITINERARY }.groupBy { it.parentId }
    var toDelete by remember { mutableStateOf<LifeRecord?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        addButton("Nuevo viaje") { open(Specs.trip, null, null) }
        if (records != null && trips.isEmpty()) item {
            EmptyState(AllThisIcons.Flight, "Ningún viaje apuntado", "Apunta destino y fechas, el presupuesto, lo que tienes que llevar y los datos de tus reservas, todo en un sitio.")
        }
        items(trips, key = { it.id }) { t ->
            val state = Trips.state(t.date, t.endDate, today)
            val (bg, fg) = when (state) {
                TripState.ONGOING -> AllThisColors.TealContainer to AllThisColors.Teal
                TripState.UPCOMING -> AllThisColors.BlueContainer to AllThisColors.Blue
                TripState.UNDATED -> AllThisColors.SurfaceSubtle to AllThisColors.InkSoft
                TripState.PAST -> AllThisColors.SurfaceSubtle to AllThisColors.InkMuted
            }
            val items = packing[t.id].orEmpty()
            var newItem by rememberSaveable(t.id) { mutableStateOf("") }
            var showPack by rememberSaveable(t.id) { mutableStateOf(state != TripState.PAST) }
            AllThisCard(Modifier.fillMaxWidth()) {
                val dates = when {
                    t.date == null -> null
                    t.endDate == null || t.endDate == t.date -> dateShort(t.date!!, today)
                    else -> "${dateShort(t.date!!, today)} – ${dateShort(t.endDate!!, today)}"
                }
                CardHeader(AllThisIcons.Flight, bg, fg, t.title, listOfNotNull(dates, if (t.isDemo) "Ejemplo" else null).joinToString(" · "))
                Pills {
                    val until = Trips.daysUntil(t.date, today)
                    Pill(if (state == TripState.UPCOMING && until != null) (if (until == 1L) "Mañana" else "Faltan $until días") else state.label, container = bg, content = fg)
                    Trips.days(t.date, t.endDate)?.let { Pill(if (it == 1) "1 día" else "$it días", icon = AllThisIcons.CalendarToday) }
                    t.amountCents?.let { b ->
                        Pill("Presupuesto ${money(b)}", icon = AllThisIcons.Wallet)
                        Trips.perDay(b, t.date, t.endDate)?.let { Pill("${money(it)} al día") }
                    }
                }
                if (t.note.isNotBlank()) {
                    SectionTitle("Reservas y notas", Modifier.padding(top = 8.dp))
                    Text(t.note, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
                }
                val packed = items.count { it.done }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(AllThisIcons.Luggage, null, tint = AllThisColors.InkSoft, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Equipaje: $packed de ${items.size}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                    SubtleButton(if (showPack) "Ocultar" else "Ver", { showPack = !showPack })
                }
                if (items.isNotEmpty()) Progress(packed.toFloat() / items.size, AllThisColors.Teal)
                if (showPack) {
                    items.sortedBy { it.done }.forEach { p ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(p.done, { vm.setDone(p, it) }, colors = CheckboxDefaults.colors(checkedColor = AllThisColors.Sage, uncheckedColor = AllThisColors.OutlineStrong))
                            Text(p.title, style = MaterialTheme.typography.bodyLarge, color = if (p.done) AllThisColors.InkMuted else AllThisColors.Ink,
                                textDecoration = if (p.done) TextDecoration.LineThrough else null, modifier = Modifier.weight(1f))
                            IconAction(AllThisIcons.Close, "Quitar ${p.title} del equipaje") { toDelete = p }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AllThisTextField(newItem, { newItem = it }, "Añadir al equipaje", Modifier.weight(1f), placeholder = "Cargador, crema solar…")
                        IconAction(AllThisIcons.Add, "Añadir al equipaje", tint = AllThisColors.SageDark) {
                            if (newItem.isNotBlank()) { vm.save(LifeRecord(kind = RecordKind.PACK_ITEM, parentId = t.id, title = newItem.trim(), isDemo = t.isDemo)); newItem = "" }
                        }
                    }
                }
                // 0.9.19 · Itinerario por días (y por hora dentro de cada día).
                val stops = itinerary[t.id].orEmpty()
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(AllThisIcons.Route, null, tint = AllThisColors.InkSoft, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (stops.isEmpty()) "Itinerario" else "Itinerario: ${stops.size}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                    SubtleButton("Añadir", {
                        open(Specs.itinerary, LifeRecord(kind = RecordKind.ITINERARY, parentId = t.id, title = "", date = t.date ?: today, isDemo = t.isDemo), t.id)
                    }, icon = AllThisIcons.Add)
                }
                Itinerary.byDay(stops, { it.date }, { it.unit }).forEach { (day, list) ->
                    val n = Itinerary.dayNumber(t.date, day)
                    Text(listOfNotNull(n?.let { "Día $it" }, day?.let { dateShort(it, today) } ?: "Sin día").joinToString(" · "),
                        style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
                    list.forEach { s ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(s.unit.ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Teal,
                                modifier = Modifier.width(52.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.title, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
                                val sub = listOfNotNull(s.place.ifBlank { null }, s.note.ifBlank { null }).joinToString(" · ")
                                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            }
                            IconAction(AllThisIcons.Edit, "Editar ${s.title}") { open(Specs.itinerary, s, t.id) }
                            IconAction(AllThisIcons.Close, "Quitar ${s.title} del itinerario") { toDelete = s }
                        }
                    }
                }
                CardActions(t.title, { open(Specs.trip, t, null) }, { toDelete = t })
            }
        }
    }
    toDelete?.let { r ->
        when (r.kind) {
            RecordKind.PACK_ITEM -> ConfirmDelete("¿Quitar «${r.title}» del equipaje?", "Se quita de la lista de este viaje.", { vm.delete(r) }, { toDelete = null })
            RecordKind.ITINERARY -> ConfirmDelete("¿Quitar «${r.title}» del itinerario?", "Se quita del itinerario de este viaje.", { vm.delete(r) }, { toDelete = null })
            else -> ConfirmDelete("¿Eliminar el viaje a «${r.title}»?", "Se borran el viaje, su equipaje, su itinerario y sus notas.", { vm.delete(r) }, { toDelete = null })
        }
    }
}
