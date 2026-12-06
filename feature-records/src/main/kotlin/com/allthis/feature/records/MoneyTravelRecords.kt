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
    val all = records.orEmpty()
    val pending = all.filter { !it.done }.sortedByDescending { it.date }
    val settled = all.filter { it.done }.sortedByDescending { it.doneAt }
    val balances = Balances.perPerson(all.map { it.entry() })
    val (owed, owe) = Balances.totals(all.map { it.entry() })
    var showSettled by rememberSaveable { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<LifeRecord?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        addButton("Nuevo apunte") { open(Specs.debt, null, null) }
        if (records != null && all.isEmpty()) item {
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
        if (all.isNotEmpty()) item { NoteCard("Estos apuntes son solo tuyos: no se envían a nadie ni se mezclan con los movimientos de Finanzas.") }
    }
    toDelete?.let { r -> ConfirmDelete("¿Eliminar «${r.title}»?", "Se borra el apunte y deja de contar en el saldo.", { vm.delete(r) }, { toDelete = null }) }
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
                CardActions(t.title, { open(Specs.trip, t, null) }, { toDelete = t })
            }
        }
    }
    toDelete?.let { r ->
        if (r.kind == RecordKind.PACK_ITEM) ConfirmDelete("¿Quitar «${r.title}» del equipaje?", "Se quita de la lista de este viaje.", { vm.delete(r) }, { toDelete = null })
        else ConfirmDelete("¿Eliminar el viaje a «${r.title}»?", "Se borran el viaje, su equipaje y sus notas.", { vm.delete(r) }, { toDelete = null })
    }
}
