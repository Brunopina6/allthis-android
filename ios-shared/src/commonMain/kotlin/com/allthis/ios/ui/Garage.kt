package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Badge
import com.allthis.ios.data.Days
import com.allthis.ios.data.Format
import com.allthis.ios.data.GarageCalc
import com.allthis.ios.data.Maintenance
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.Tone
import com.allthis.ios.data.deleteMaintenance
import com.allthis.ios.data.maintenanceDone
import com.allthis.ios.data.movementFor
import com.allthis.ios.data.saveMaintenance
import com.allthis.ios.data.saveRefuel
import com.allthis.ios.data.setGarageStages

private fun num(t: String): Double? = t.trim().replace(".", "").replace(',', '.').toDoubleOrNull()
private fun numText(d: Double?): String = d?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString().replace('.', ',') }.orEmpty()
private fun x10(v: Long): String = "${v / 10},${v % 10}"

/** Lo más urgente de un vehículo: ITV, seguro, impuesto o un mantenimiento. */
internal fun vehicleBadge(v: Rec, ms: List<Maintenance>, today: kotlinx.datetime.LocalDate): Badge? {
    val b = listOfNotNull(Days.dueBadge(v.date, today, "ITV", 30), Days.dueBadge(v.endDate, today, "Seguro", 30), Days.dueBadge(v.extra["tax"], today, "Impuesto", 30)) +
        ms.filter { it.vehicleId == v.id }.mapNotNull { m -> GarageCalc.badge(m, v.number, today)?.let { Badge("${m.type}: ${it.text}", it.tone) } }
    return b.minByOrNull { when (it.tone) { Tone.BAD -> 0; Tone.WARN -> 1; Tone.GOOD -> 2; Tone.INFO -> 3 } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GarageScreen(data: AppData, store: Store, onBack: () -> Unit, go: (Screen) -> Unit) {
    val today = Format.today()
    var adding by remember { mutableStateOf(false) }
    val vehicles = data.records.filter { it.kind == "vehicle" }.sortedBy { it.title.lowercase() }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Mi garaje", onBack, icon = AllThisIcons.Garage) {
            IconButton({ adding = !adding }) { Icon(AllThisIcons.Add, "Añadir vehículo", tint = AllThisColors.SageDark) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (adding || vehicles.isEmpty()) item { VehicleForm(null, store) { id -> adding = false; go(Screen.Vehicle(id)) } }
            items(vehicles, key = { it.id }) { v ->
                AllThisCard(Modifier.fillMaxWidth().testTag("vehiculo-${v.title}"), onClick = { go(Screen.Vehicle(v.id)) }) {
                    Text(v.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                    Text(listOf(v.place, v.extra["fuel"].orEmpty(), v.number?.let { "${GarageCalc.fmtKm(it)} km" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    vehicleBadge(v, data.maintenance, today)?.let { Spacer(Modifier.height(6.dp)); BadgePill(it) }
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("etapas")) {
                    Text("Avisos de ITV, seguro, impuesto y mantenimiento", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(180 to "6 meses antes", 30 to "1 mes antes", 7 to "1 semana antes", 1 to "El día antes", 0 to "El mismo día").forEach { (d, t) ->
                            val on = d in data.garageStages
                            SubtleButton((if (on) "✓ " else "") + t, { store.setGarageStages(if (on) data.garageStages - d else data.garageStages + d) },
                                color = if (on) ThemeState.current.accent else AllThisColors.InkMuted)
                        }
                    }
                    if (!data.remindersOn) Text("Activa los avisos en Ajustes para recibirlos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SubtleButton("Aparcamiento ›", { go(Screen.Records("garage.parking")) })
                    SubtleButton("Trayectos ›", { go(Screen.Records("garage.trips")) })
                    SubtleButton("Resumen de trayectos ›", { go(Screen.GarageTrips) }, Modifier.testTag("resumen-trayectos-ir"))
                    SubtleButton("Gasolineras ›", { go(Screen.Fuel) })
                }
            }
        }
    }
}

@Composable
private fun VehicleForm(v: Rec?, store: Store, onSaved: (String) -> Unit) {
    var name by remember(v?.id) { mutableStateOf(v?.title.orEmpty()) }
    var plate by remember(v?.id) { mutableStateOf(v?.place.orEmpty()) }
    var fuel by remember(v?.id) { mutableStateOf(v?.extra?.get("fuel") ?: GarageCalc.fuels.first()) }
    var km by remember(v?.id) { mutableStateOf(numText(v?.number)) }
    var itv by remember(v?.id) { mutableStateOf(v?.date) }
    var insurance by remember(v?.id) { mutableStateOf(v?.endDate) }
    var insurer by remember(v?.id) { mutableStateOf(v?.extra?.get("insurer").orEmpty()) }
    var policy by remember(v?.id) { mutableStateOf(v?.extra?.get("policy").orEmpty()) }
    var insCost by remember(v?.id) { mutableStateOf(v?.extra?.get("insuranceCents")?.toLongOrNull()?.let { Format.money(it).removeSuffix(" €") }.orEmpty()) }
    var tax by remember(v?.id) { mutableStateOf(v?.extra?.get("tax")) }
    var taxCost by remember(v?.id) { mutableStateOf(v?.extra?.get("taxCents")?.toLongOrNull()?.let { Format.money(it).removeSuffix(" €") }.orEmpty()) }
    var model by remember(v?.id) { mutableStateOf(v?.extra?.get("model").orEmpty()) }
    var note by remember(v?.id) { mutableStateOf(v?.note.orEmpty()) }
    AllThisCard(Modifier.fillMaxWidth().testTag("ficha")) {
        Text(if (v == null) "Nuevo vehículo" else "Ficha", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        AllThisTextField(name, { name = it }, "Nombre (p. ej. «Coche»)", Modifier.fillMaxWidth().testTag("vehiculo-nombre"))
        AllThisTextField(plate, { plate = it.uppercase() }, "Matrícula", Modifier.fillMaxWidth().testTag("vehiculo-matricula"))
        AllThisTextField(model, { model = it }, "Marca y modelo", Modifier.fillMaxWidth())
        Text("Combustible", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        ChoiceChips(GarageCalc.fuels, fuel, { it }, { fuel = it })
        AllThisTextField(km, { km = it }, "Kilómetros", Modifier.fillMaxWidth().testTag("vehiculo-km"), number = true, isError = km.isNotBlank() && num(km) == null)
        DateField("Próxima ITV", itv, { itv = it }, allowClear = true)
        DateField("Vence el seguro", insurance, { insurance = it }, allowClear = true)
        AllThisTextField(insurer, { insurer = it }, "Aseguradora", Modifier.fillMaxWidth())
        AllThisTextField(policy, { policy = it }, "N.º de póliza", Modifier.fillMaxWidth())
        AllThisTextField(insCost, { insCost = it }, "Seguro al año (€)", Modifier.fillMaxWidth(), number = true)
        DateField("Impuesto de circulación (fecha de pago)", tax, { tax = it }, allowClear = true)
        AllThisTextField(taxCost, { taxCost = it }, "Impuesto al año (€)", Modifier.fillMaxWidth(), number = true)
        AllThisTextField(note, { note = it }, "Nota", Modifier.fillMaxWidth(), singleLine = false, minLines = 2)
        PrimaryButton("Guardar", {
            val extra = (v?.extra ?: emptyMap()) + mapOf("fuel" to fuel, "insurer" to insurer.trim(), "policy" to policy.trim(), "model" to model.trim()) +
                listOfNotNull(Format.parseMoney(insCost)?.let { "insuranceCents" to it.toString() }, Format.parseMoney(taxCost)?.let { "taxCents" to it.toString() }, tax?.let { "tax" to it })
            val cleaned = extra.filterValues { it.isNotBlank() }.let { m -> if (tax == null) m - "tax" else m }.let { m -> if (Format.parseMoney(insCost) == null) m - "insuranceCents" else m }
                .let { m -> if (Format.parseMoney(taxCost) == null) m - "taxCents" else m }
            val id = store.saveRec((v ?: Rec("", "vehicle", "")).copy(title = name.trim(), place = plate.trim(), number = num(km), date = itv, endDate = insurance, note = note, extra = cleaned))
            onSaved(id)
        }, Modifier.fillMaxWidth().testTag("vehiculo-guardar"), enabled = name.isNotBlank())
    }
}

@Composable
fun VehicleScreen(id: String, data: AppData, store: Store, onBack: () -> Unit) {
    val v = data.records.firstOrNull { it.id == id && it.kind == "vehicle" }
    var tab by remember { mutableStateOf(0) }
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(v?.title ?: "Vehículo", onBack, icon = AllThisIcons.Car) {
            if (v != null) IconButton({ confirm = true }) { Icon(AllThisIcons.Delete, "Borrar vehículo", tint = AllThisColors.Danger) }
        }
        if (v == null) { EmptyState(AllThisIcons.Car, "Este vehículo ya no existe", "Vuelve a Mi garaje."); return@Column }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { ChoiceChips(listOf(0, 1, 2, 3), tab, { listOf("Ficha", "Mantenimiento", "Repostajes", "Costes")[it] }, { tab = it }) }
            when (tab) {
                0 -> item { VehicleForm(v, store) {} }
                1 -> maintenanceItems(this, v, data, store)
                2 -> item { RefuelPanel(v, data, store) }
                else -> item { CostsPanel(v, data) }
            }
        }
    }
    if (confirm && v != null) ConfirmDelete("¿Borrar «${v.title}»? Sus repostajes y mantenimientos se quedan guardados.", { confirm = false; store.deleteRec(v.id); onBack() }, { confirm = false })
}

private fun maintenanceItems(scope: androidx.compose.foundation.lazy.LazyListScope, v: Rec, data: AppData, store: Store) = with(scope) {
    val mine = data.maintenance.filter { it.vehicleId == v.id }
    item { MaintenanceForm(v, store) }
    items(mine, key = { it.id }) { m -> MaintenanceCard(m, v, store) }
}

@Composable
private fun MaintenanceForm(v: Rec, store: Store) {
    var type by remember { mutableStateOf(GarageCalc.maintenanceTypes.first()) }
    var last by remember { mutableStateOf<String?>(Format.today().toString()) }
    var lastKm by remember { mutableStateOf(numText(v.number)) }
    var months by remember { mutableStateOf("12") }
    var everyKm by remember { mutableStateOf("15000") }
    AllThisCard(Modifier.fillMaxWidth()) {
        Text("Añadir mantenimiento", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        ChoiceChips(GarageCalc.maintenanceTypes, type, { it }, { t ->
            type = t
            GarageCalc.suggested[t]?.let { (m, k) -> months = m.toString(); everyKm = k?.toLong()?.toString().orEmpty() }
        })
        DateField("Última vez", last, { last = it }, allowClear = true)
        AllThisTextField(lastKm, { lastKm = it }, "Km la última vez", Modifier.fillMaxWidth(), number = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AllThisTextField(months, { months = it }, "Cada (meses)", Modifier.weight(1f).testTag("mant-meses"), number = true)
            AllThisTextField(everyKm, { everyKm = it }, "Cada (km)", Modifier.weight(1f).testTag("mant-km"), number = true)
        }
        Text("Intervalos orientativos: mira el libro de mantenimiento de tu vehículo.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        PrimaryButton("Añadir", {
            store.saveMaintenance(Maintenance("", v.id, type, last, num(lastKm), months.trim().toIntOrNull()?.takeIf { it > 0 }, num(everyKm)?.takeIf { it > 0 }))
        }, Modifier.fillMaxWidth().testTag("mant-anadir"), enabled = months.trim().toIntOrNull() != null || num(everyKm) != null)
    }
}

@Composable
private fun MaintenanceCard(m: Maintenance, v: Rec, store: Store) {
    val today = Format.today()
    var doing by remember(m.id) { mutableStateOf(false) }
    var km by remember(m.id) { mutableStateOf(numText(v.number)) }
    var cost by remember(m.id) { mutableStateOf("") }
    var toFin by remember(m.id) { mutableStateOf(true) }
    var confirm by remember(m.id) { mutableStateOf(false) }
    AllThisCard(Modifier.fillMaxWidth().testTag("mant-${m.type}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(m.type, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                Text(listOfNotNull(m.everyMonths?.let { "cada $it meses" }, m.everyKm?.let { "cada ${GarageCalc.fmtKm(it)} km" },
                    GarageCalc.nextDate(m)?.let { "próximo ${Format.date(it)}" }, GarageCalc.nextKm(m)?.let { "a los ${GarageCalc.fmtKm(it)} km" }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                GarageCalc.badge(m, v.number, today)?.let { BadgePill(it) }
            }
            IconButton({ confirm = true }) { Icon(AllThisIcons.Delete, "Borrar ${m.type}", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp)) }
        }
        if (m.history.isNotEmpty()) Text("Hecho: " + m.history.sortedByDescending { it.date }.take(5).joinToString(" · ") { e ->
            listOfNotNull(Format.date(e.date), e.number?.let { "${GarageCalc.fmtKm(it)} km" }, e.cents?.let(Format::money)).joinToString(" ")
        }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        if (!doing) SubtleButton("Hecho hoy", { doing = true }, Modifier.testTag("mant-hecho"))
        else {
            AllThisTextField(km, { km = it }, "Km del coche", Modifier.fillMaxWidth(), number = true)
            AllThisTextField(cost, { cost = it }, "Coste (€, opcional)", Modifier.fillMaxWidth().testTag("mant-coste"), number = true)
            SwitchRow("Apuntar el coste en Finanzas", toFin, { toFin = it })
            PrimaryButton("Guardar", { store.maintenanceDone(m.id, today.toString(), num(km), Format.parseMoney(cost), toFin); doing = false; cost = "" }, Modifier.fillMaxWidth().testTag("mant-guardar"))
        }
    }
    if (confirm) ConfirmDelete("¿Borrar el mantenimiento «${m.type}» y su historial?", { store.deleteMaintenance(m.id); confirm = false }, { confirm = false })
}

@Composable
private fun RefuelPanel(v: Rec, data: AppData, store: Store) {
    val list = GarageCalc.refuels(data.records, v).sortedWith(compareByDescending<Rec> { it.date ?: "" }.thenByDescending { it.target ?: 0.0 })
    val stats = GarageCalc.fuel(list)
    var editing by remember { mutableStateOf<Rec?>(null) }
    var day by remember { mutableStateOf<String?>(Format.today().toString()) }
    var litres by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var km by remember { mutableStateOf("") }
    var full by remember { mutableStateOf(true) }
    var station by remember { mutableStateOf("") }
    var toFin by remember { mutableStateOf(true) }
    var confirm by remember { mutableStateOf<Rec?>(null) }
    fun clear() { editing = null; litres = ""; amount = ""; km = ""; full = true; station = ""; day = Format.today().toString() }
    val l = num(litres); val c = Format.parseMoney(amount); val k = num(km)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AllThisCard(Modifier.fillMaxWidth().testTag("consumo")) {
            Text("Consumo", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
            Text(stats.per100x10?.let { "Media: ${x10(it)} L/100 km" } ?: "Con dos llenados completos (con los km) verás el consumo real.", color = AllThisColors.Ink, modifier = Modifier.testTag("consumo-medio"))
            stats.centsPerKmX100?.let { Text("Combustible por km: ${it / 100},${(it % 100).toString().padStart(2, '0')} céntimos", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
            Text("Total: ${Format.money(stats.totalCents)} en ${numText(kotlin.math.round(stats.totalLitres * 10) / 10)} L", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            stats.spans.takeLast(3).reversed().forEach { s -> Text("${GarageCalc.fmtKm(s.km)} km · ${x10(s.per100x10)} L/100 km", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
        }
        FuelCharts(v, data)
        AllThisCard(Modifier.fillMaxWidth()) {
            Text(if (editing != null) "Editar repostaje" else "Añadir repostaje", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
            DateField("Día", day, { day = it })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(litres, { litres = it }, if (v.extra["fuel"] == "Eléctrico") "kWh" else "Litros", Modifier.weight(1f).testTag("repostaje-litros"), number = true)
                AllThisTextField(amount, { amount = it }, "Importe (€)", Modifier.weight(1f).testTag("repostaje-importe"), number = true)
            }
            AllThisTextField(km, { km = it }, "Km del cuentakilómetros", Modifier.fillMaxWidth().testTag("repostaje-km"), number = true)
            AllThisTextField(station, { station = it }, "Gasolinera", Modifier.fillMaxWidth())
            SwitchRow("Depósito lleno", full, { full = it }, subtitle = "Para calcular el consumo real entre llenos")
            SwitchRow("Apuntar el gasto en Finanzas", toFin, { toFin = it }, subtitle = "Siempre el mismo movimiento: editarlo no lo duplica")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(if (editing != null) "Guardar cambios" else "Añadir", {
                    val base = editing ?: Rec("", "refuel", v.title)
                    store.saveRefuel(base.copy(title = v.title, date = day, number = l, amountCents = c, target = k, place = station.trim(),
                        extra = base.extra + mapOf("vehicle" to v.id, "full" to if (full) "1" else "0")), toFin, v.title)
                    clear()
                }, Modifier.weight(1f).testTag("repostaje-guardar"), enabled = day != null && (l != null || c != null))
                if (editing != null) SubtleButton("Cancelar", { clear() })
            }
        }
        list.forEach { r ->
            val linked = store.movementFor("rec:${r.id}", r.extra["movement"]) != null
            AllThisCard(Modifier.fillMaxWidth(), onClick = {
                editing = r; day = r.date; litres = numText(r.number); amount = r.amountCents?.let { Format.money(it).removeSuffix(" €") }.orEmpty()
                km = numText(r.target); full = r.extra["full"] != "0"; station = r.place; toFin = linked || r.extra["movement"] == null
            }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(listOfNotNull(r.date?.let(Format::date), r.number?.let { "${numText(it)} L" }, r.amountCents?.let(Format::money)).joinToString(" · "), color = AllThisColors.Ink)
                        Text(listOfNotNull(r.target?.let { "${GarageCalc.fmtKm(it)} km" }, if (r.extra["full"] == "0") "no lleno" else "lleno", r.place.takeIf { it.isNotBlank() },
                            if (linked) "en Finanzas" else null,
                            if (r.number != null && r.amountCents != null && r.number > 0) "${Format.money((r.amountCents / r.number).toLong())}/L" else null).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    IconButton({ confirm = r }) { Icon(AllThisIcons.Delete, "Borrar repostaje", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp)) }
                }
            }
        }
    }
    confirm?.let { r -> ConfirmDelete("¿Borrar este repostaje? Si estaba en Finanzas, el gasto se queda allí (bórralo allí si quieres).", { store.deleteRec(r.id); confirm = null }, { confirm = null }) }
}

@Composable
private fun CostsPanel(v: Rec, data: AppData) {
    var year by remember { mutableStateOf(Format.today().year) }
    val refuels = GarageCalc.refuels(data.records, v)
    val rows = GarageCalc.yearCosts(v, refuels, data.maintenance, year)
    val total = rows.sumOf { it.second }
    val kms = refuels.filter { it.date?.startsWith("$year-") == true }.mapNotNull { it.target }
    val km = if (kms.size >= 2) kms.max() - kms.min() else null
    AllThisCard(Modifier.fillMaxWidth().testTag("costes")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SubtleButton("‹", { year-- })
            Text("Costes de $year", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
            SubtleButton("›", { year++ })
        }
        if (rows.isEmpty()) Text("Sin gastos apuntados este año.", color = AllThisColors.InkSoft)
        rows.forEach { (n, c) -> Row { Text(n, color = AllThisColors.Ink, modifier = Modifier.weight(1f)); Text(Format.money(c), color = AllThisColors.Ink) } }
        if (rows.isNotEmpty()) Text("Total: ${Format.money(total)} · al mes ${Format.money(total / 12)}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp).testTag("costes-total"))
        if (km != null && km > 0) Text("${GarageCalc.fmtKm(km)} km según los repostajes · ${Format.money(kotlin.math.round(total / km).toLong())} por km",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        Text("Seguro e impuesto cuentan con su importe anual de la ficha.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
    }
}
