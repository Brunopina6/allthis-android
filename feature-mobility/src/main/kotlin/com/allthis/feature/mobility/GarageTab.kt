package com.allthis.feature.mobility

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.data.model.Vehicle
import com.allthis.core.data.model.VehicleLog
import com.allthis.core.data.model.VehicleLogKind
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.finance.Money
import com.allthis.core.mobility.DueStatus
import com.allthis.core.mobility.Energy
import com.allthis.core.mobility.FuelProduct
import com.allthis.core.mobility.ItvRules
import com.allthis.core.mobility.Maintenance
import com.allthis.core.mobility.VehicleKind
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private sealed interface GarageView {
    data object List : GarageView
    data class Detail(val id: Long) : GarageView
    data class EditVehicle(val v: Vehicle?) : GarageView
    data class EditLog(val l: VehicleLog) : GarageView
}

internal fun dateText(d: LocalDate) = "${d.dayOfMonth}/${d.monthValue}/${d.year}"

private fun dueText(d: LocalDate?, today: LocalDate): Pair<String, DueStatus> {
    d ?: return "Sin fecha" to DueStatus.UNKNOWN
    val days = ChronoUnit.DAYS.between(today, d)
    return when {
        days < 0 -> "Venció hace ${-days} d" to DueStatus.OVERDUE
        days == 0L -> "Vence hoy" to DueStatus.OVERDUE
        days <= 30 -> "En $days días" to DueStatus.SOON
        else -> dateText(d) to DueStatus.OK
    }
}

@Composable
private fun DuePill(label: String, d: LocalDate?, today: LocalDate) {
    val (text, st) = dueText(d, today)
    val (bg, fg) = when (st) {
        DueStatus.OVERDUE -> AllThisColors.PinkContainer to AllThisColors.Pink
        DueStatus.SOON -> AllThisColors.YellowContainer to AllThisColors.Yellow
        DueStatus.OK -> AllThisColors.SageContainer to AllThisColors.SageDeep
        DueStatus.UNKNOWN -> AllThisColors.SurfaceSubtle to AllThisColors.InkSoft
    }
    Pill("$label · $text", container = bg, content = fg)
}

@Composable
internal fun GarageTab(vm: MobilityViewModel, openVehicleId: Long?) {
    var view by remember { mutableStateOf<GarageView>(if (openVehicleId != null) GarageView.Detail(openVehicleId) else GarageView.List) }
    val vehicles by vm.vehicles.collectAsStateWithLifecycle()
    val logs by vm.logs.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    when (val v = view) {
        GarageView.List -> VehicleList(vehicles, vm, today, { view = GarageView.Detail(it) }, { view = GarageView.EditVehicle(null) })
        is GarageView.Detail -> {
            val vehicle = vehicles?.firstOrNull { it.id == v.id }
            if (vehicle == null) { if (vehicles != null) LaunchedEffect(Unit) { view = GarageView.List } }
            else VehicleDetail(vehicle, logs.filter { it.vehicleId == vehicle.id }, vm, today,
                back = { view = GarageView.List }, edit = { view = GarageView.EditVehicle(vehicle) }, addLog = { view = GarageView.EditLog(it) }, openLog = { view = GarageView.EditLog(it) })
        }
        is GarageView.EditVehicle -> VehicleEditor(v.v, vm, onDone = { id -> view = if (id != null) GarageView.Detail(id) else GarageView.List })
        is GarageView.EditLog -> LogEditor(v.l, vehicles?.firstOrNull { it.id == v.l.vehicleId }, vm) { view = GarageView.Detail(v.l.vehicleId) }
    }
}

@Composable
private fun VehicleList(vehicles: List<Vehicle>?, vm: MobilityViewModel, today: LocalDate, open: (Long) -> Unit, add: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (vehicles != null && vehicles.isEmpty()) item {
            EmptyState(AllThisIcons.Car, "Tu garaje está vacío", "Añade tu coche o moto para llevar repostajes, consumo real, ITV, seguro y mantenimiento.")
        }
        items(vehicles.orEmpty(), key = { it.id }) { v ->
            AllThisCard(Modifier.fillMaxWidth().semantics { contentDescription = "Vehículo ${v.title}" }, onClick = { open(v.id) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(AllThisIcons.Car, AllThisColors.BlueContainer, AllThisColors.Blue)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(v.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                        Text(listOfNotNull(v.plate.ifBlank { null }, v.energy.label, v.odometerKm?.let { "%,d km".format(it).replace(',', '.') }, if (v.isDemo) "Ejemplo" else null).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                }
                Spacer(Modifier.size(10.dp))
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DuePill("ITV", v.itvDue, today)
                    if (v.insuranceRenewal != null) DuePill("Seguro", v.insuranceRenewal, today)
                }
            }
        }
        item { PrimaryButton("Añadir vehículo", add, Modifier.fillMaxWidth(), icon = AllThisIcons.Add) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VehicleDetail(v: Vehicle, logs: List<VehicleLog>, vm: MobilityViewModel, today: LocalDate, back: () -> Unit, edit: () -> Unit, addLog: (VehicleLog) -> Unit, openLog: (VehicleLog) -> Unit) {
    var confirmDelete by remember { mutableStateOf(false) }
    val electric = v.energy == Energy.ELECTRIC
    val eco = vm.economy(v, logs)
    val maint = logs.filter { it.kind == VehicleLogKind.MAINTENANCE && (it.nextDate != null || it.nextKm != null) }
        .groupBy { it.title }.mapNotNull { (_, l) -> l.maxByOrNull { it.date } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SubtleButton("Garaje", back, icon = AllThisIcons.Back)
                Spacer(Modifier.weight(1f))
                SubtleButton("Editar", edit, icon = AllThisIcons.Edit)
            }
        }
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                Text(v.title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
                Text(listOfNotNull(v.kind.label, v.plate.ifBlank { null }, v.energy.label, if (v.isDemo) "Ejemplo" else null).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                Spacer(Modifier.size(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DuePill("ITV", v.itvDue, today)
                    DuePill("Seguro", v.insuranceRenewal, today)
                    v.odometerKm?.let { Pill("%,d km".format(it).replace(',', '.'), icon = AllThisIcons.Route) }
                }
                if (v.itvDue == null && v.registeredOn != null) {
                    ItvRules.next(v.kind, v.registeredOn!!, null, today)?.let { Text("Estimación por antigüedad: ${dateText(it)}. La fecha válida es la de tu tarjeta ITV.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp)) }
                }
            }
        }
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                Text(if (electric) "Consumo real (recarga a recarga)" else "Consumo real (lleno a lleno)", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkMuted)
                if (eco.per100 != null) {
                    Text("${fmt(eco.per100!!)} ${if (electric) "kWh" else "L"}/100 km", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.SageDeep)
                    Text(listOfNotNull(eco.costPerKmCents?.let { "${fmt(it / 100.0, 3)} €/km" }, eco.distanceKm?.let { "en $it km" }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                } else Text("Registra al menos dos ${if (electric) "recargas" else "repostajes a depósito lleno"} con los kilómetros para calcularlo.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                if (eco.count > 0) Text("Total registrado: ${Money.format(eco.totalCents)} en ${eco.count} ${if (electric) "recargas" else "repostajes"}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val base = VehicleLog(vehicleId = v.id, kind = VehicleLogKind.FUEL, date = today, odometerKm = v.odometerKm)
                if (v.energy.combustion) Pill("Repostaje", Modifier.pressable { addLog(base.copy(fullTank = true)) }, AllThisColors.SageContainer, AllThisColors.SageDeep, AllThisIcons.Fuel)
                if (v.energy.electric) Pill("Recarga", Modifier.pressable { addLog(base.copy(kind = VehicleLogKind.CHARGE)) }, AllThisColors.TealContainer, AllThisColors.Teal, AllThisIcons.Charger)
                Pill("Mantenimiento", Modifier.pressable { addLog(base.copy(kind = VehicleLogKind.MAINTENANCE, title = "oil")) }, AllThisColors.PeachContainer, AllThisColors.Peach, AllThisIcons.Build)
                Pill("ITV pasada", Modifier.pressable { addLog(base.copy(kind = VehicleLogKind.ITV, title = "ITV", nextDate = v.registeredOn?.let { ItvRules.next(v.kind, it, today, today) })) }, AllThisColors.BlueContainer, AllThisColors.Blue, AllThisIcons.Check)
                Pill("Otro gasto", Modifier.pressable { addLog(base.copy(kind = VehicleLogKind.OTHER)) }, AllThisColors.LavenderContainer, AllThisColors.Lavender, AllThisIcons.Wallet)
            }
        }
        if (maint.isNotEmpty()) item {
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("Próximos mantenimientos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkMuted)
                maint.forEach { l ->
                    val st = Maintenance.status(Maintenance.Due(l.nextDate, l.nextKm), today, v.odometerKm)
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(vm.maintenanceLabel(l), Modifier.weight(1f))
                        Text(listOfNotNull(l.nextDate?.let { dateText(it) }, l.nextKm?.let { "$it km" }).joinToString(" o "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        Spacer(Modifier.width(8.dp))
                        Pill(st.label, container = when (st) { DueStatus.OVERDUE -> AllThisColors.PinkContainer; DueStatus.SOON -> AllThisColors.YellowContainer; else -> AllThisColors.SageContainer },
                            content = when (st) { DueStatus.OVERDUE -> AllThisColors.Pink; DueStatus.SOON -> AllThisColors.Yellow; else -> AllThisColors.SageDeep })
                    }
                }
                Text("Intervalos orientativos: sigue el libro de mantenimiento de tu vehículo.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
        }
        item { Text("Historial", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)) }
        if (logs.isEmpty()) item { Text("Aún no hay registros.", color = AllThisColors.InkSoft) }
        items(logs.sortedByDescending { it.date }, key = { "log-${it.id}" }) { l ->
            AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp), onClick = { openLog(l) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(when (l.kind) { VehicleLogKind.FUEL -> AllThisIcons.Fuel; VehicleLogKind.CHARGE -> AllThisIcons.Charger; VehicleLogKind.ITV -> AllThisIcons.Check; else -> AllThisIcons.Build },
                        AllThisColors.SurfaceSubtle, AllThisColors.InkSoft, size = 38.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(vm.maintenanceLabel(l), style = MaterialTheme.typography.titleSmall)
                        Text(listOfNotNull(dateText(l.date), l.odometerKm?.let { "$it km" }, l.quantity?.let { "${fmt(it, 2)} ${if (l.kind == VehicleLogKind.CHARGE) "kWh" else "L"}" }, l.placeName.ifBlank { null }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    l.amountCents?.let { Text(Money.format(it), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)) }
                }
                if (l.transactionId != null) Text("En Finanzas", style = MaterialTheme.typography.labelSmall, color = AllThisColors.SageDeep, modifier = Modifier.padding(start = 48.dp))
            }
        }
        item { SubtleButton("Eliminar vehículo", { confirmDelete = true }, color = AllThisColors.Danger, icon = AllThisIcons.Delete) }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("¿Eliminar ${v.title}?") },
        text = { Text("Se borran el vehículo, su historial y sus recordatorios. Los gastos ya anotados en Finanzas se conservan.") },
        confirmButton = { TextButton({ confirmDelete = false; vm.deleteVehicle(v.id); back() }) { Text("Eliminar", color = AllThisColors.Danger) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun OptionalDate(label: String, value: LocalDate?, onChange: (LocalDate?) -> Unit) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
        Spacer(Modifier.size(4.dp))
        if (value == null) SubtleButton("Añadir fecha", { onChange(LocalDate.now()) }, icon = AllThisIcons.CalendarToday)
        else Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { DateTimeRow(value, null, { onChange(it) }, null) }
            SubtleButton("Quitar", { onChange(null) }, color = AllThisColors.InkSoft)
        }
    }
}

@Composable
private fun VehicleEditor(initial: Vehicle?, vm: MobilityViewModel, onDone: (Long?) -> Unit) {
    var v by remember { mutableStateOf(initial ?: Vehicle(name = "")) }
    var cons by rememberSaveable { mutableStateOf(fmtInput(initial?.consumption)) }
    var econs by rememberSaveable { mutableStateOf(fmtInput(initial?.electricConsumption)) }
    var tank by rememberSaveable { mutableStateOf(fmtInput(initial?.tankLiters)) }
    var battery by rememberSaveable { mutableStateOf(fmtInput(initial?.batteryKwh)) }
    var odo by rememberSaveable { mutableStateOf(initial?.odometerKm?.toString() ?: "") }
    var insurance by rememberSaveable { mutableStateOf(initial?.insuranceCents?.let { fmt(it / 100.0, 2) } ?: "") }
    val today = LocalDate.now()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text(if (initial == null) "Nuevo vehículo" else "Editar vehículo", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)) }
        item {
            FormSection("Datos") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(v.name, { v = v.copy(name = it) }, "Nombre", placeholder = "Mi coche")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) { AllThisTextField(v.make, { v = v.copy(make = it) }, "Marca") }
                        Column(Modifier.weight(1f)) { AllThisTextField(v.model, { v = v.copy(model = it) }, "Modelo") }
                    }
                    AllThisTextField(v.plate, { v = v.copy(plate = it) }, "Matrícula")
                    ChoiceChips(VehicleKind.entries, v.kind, { it.label }, { v = v.copy(kind = it) })
                    ChoiceChips(Energy.entries, v.energy, { it.label }, { e -> v = v.copy(energy = e, fuelProduct = FuelProduct.defaultFor(e.name)?.name) })
                    if (v.energy.combustion) {
                        val products = FuelProduct.entries.filter { v.energy.name in it.energy || (v.energy in setOf(Energy.HYBRID, Energy.PHEV) && "GASOLINE" in it.energy) }
                        if (products.isNotEmpty()) ChoiceChips(products, FuelProduct.of(v.fuelProduct) ?: products.first(), { it.short }, { v = v.copy(fuelProduct = it.name) })
                    }
                    AllThisTextField(odo, { odo = it }, "Kilómetros actuales", number = true)
                    OptionalDate("Primera matriculación", v.registeredOn) { v = v.copy(registeredOn = it) }
                }
            }
        }
        item {
            FormSection("Consumo y capacidad") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (v.energy.combustion) {
                        AllThisTextField(cons, { cons = it }, "Consumo medio (L/100 km)", number = true)
                        AllThisTextField(tank, { tank = it }, "Depósito (L)", number = true)
                    }
                    if (v.energy.electric) {
                        AllThisTextField(econs, { econs = it }, "Consumo eléctrico (kWh/100 km)", number = true)
                        AllThisTextField(battery, { battery = it }, "Batería útil (kWh)", number = true)
                    }
                }
            }
        }
        item {
            FormSection("ITV y seguro") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OptionalDate("Próxima ITV (aviso 6, 3, 2 y 1 mes antes, 15 y 7 días, 2 días, el día antes y el mismo día)", v.itvDue) { v = v.copy(itvDue = it) }
                    if (v.itvDue == null && v.registeredOn != null) ItvRules.next(v.kind, v.registeredOn!!, null, today)?.let { est ->
                        SubtleButton("Usar estimación: ${dateText(est)}", { v = v.copy(itvDue = est) })
                    }
                    AllThisTextField(v.insurer, { v = v.copy(insurer = it) }, "Aseguradora")
                    AllThisTextField(v.policyNumber, { v = v.copy(policyNumber = it) }, "Nº de póliza")
                    AllThisTextField(insurance, { insurance = it }, "Prima anual (€)", number = true)
                    OptionalDate("Renovación del seguro (aviso 1 mes, 15 y 7 días, 2 días, el día antes y el mismo día)", v.insuranceRenewal) { v = v.copy(insuranceRenewal = it) }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubtleButton("Cancelar", { onDone(initial?.id) })
                PrimaryButton("Guardar", {
                    vm.saveVehicle(v.copy(consumption = num(cons), electricConsumption = num(econs), tankLiters = num(tank), batteryKwh = num(battery),
                        odometerKm = odo.filter { it.isDigit() }.toIntOrNull(), insuranceCents = num(insurance)?.let { Math.round(it * 100) })) { onDone(it) }
                }, Modifier.weight(1f), enabled = v.title.isNotBlank())
            }
        }
    }
}

@Composable
private fun LogEditor(initial: VehicleLog, vehicle: Vehicle?, vm: MobilityViewModel, onDone: () -> Unit) {
    var l by remember { mutableStateOf(initial) }
    var qty by rememberSaveable { mutableStateOf(fmtInput(initial.quantity)) }
    var unit by rememberSaveable { mutableStateOf(initial.unitPriceMilli?.let { fmt(it / 1000.0, 3) } ?: "") }
    var amount by rememberSaveable { mutableStateOf(initial.amountCents?.let { fmt(it / 100.0, 2) } ?: "") }
    var odo by rememberSaveable { mutableStateOf(initial.odometerKm?.toString() ?: "") }
    var nextKm by rememberSaveable { mutableStateOf(initial.nextKm?.toString() ?: "") }
    var toFinance by rememberSaveable { mutableStateOf(initial.transactionId == null && !initial.isDemo) }
    var confirmDelete by remember { mutableStateOf(false) }
    val energyLog = l.kind == VehicleLogKind.FUEL || l.kind == VehicleLogKind.CHARGE
    // Importe = cantidad × precio, salvo que el usuario lo escriba.
    val autoAmount = num(qty)?.let { q -> num(unit)?.let { p -> Math.round(q * p * 100) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text("${l.kind.label}${vehicle?.let { " · ${it.title}" } ?: ""}", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)) }
        item {
            FormSection("Detalle") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DateTimeRow(l.date, null, { l = l.copy(date = it) }, null)
                    if (l.kind == VehicleLogKind.MAINTENANCE) {
                        val types = Maintenance.types.filter { vehicle == null || vehicle.energy in it.forEnergy }
                        ChoiceChips(types.map { it.key }, Maintenance.of(l.title)?.key ?: "custom", { k -> types.first { it.key == k }.label }, { l = l.copy(title = it, nextDate = null, nextKm = null); nextKm = "" })
                        if (Maintenance.of(l.title) == null || l.title == "custom") AllThisTextField(if (l.title == "custom") "" else l.title, { l = l.copy(title = it.ifBlank { "custom" }) }, "Qué se hizo")
                    } else if (l.kind == VehicleLogKind.OTHER || l.kind == VehicleLogKind.REPAIR) AllThisTextField(l.title, { l = l.copy(title = it) }, "Concepto", placeholder = "Parking, peaje, lavado…")
                    AllThisTextField(odo, { odo = it }, "Kilómetros", number = true)
                    if (energyLog) {
                        AllThisTextField(qty, { qty = it }, if (l.kind == VehicleLogKind.CHARGE) "Energía (kWh)" else "Litros", number = true)
                        AllThisTextField(unit, { unit = it }, if (l.kind == VehicleLogKind.CHARGE) "Precio (€/kWh)" else "Precio (€/L)", number = true)
                        if (l.kind == VehicleLogKind.FUEL) SwitchRow("Depósito lleno", l.fullTank, { l = l.copy(fullTank = it) }, subtitle = "Necesario para calcular el consumo real")
                    }
                    AllThisTextField(amount, { amount = it }, "Importe (€)", number = true, placeholder = autoAmount?.let { Money.format(it) })
                    AllThisTextField(l.placeName, { l = l.copy(placeName = it) }, if (energyLog) "Gasolinera o punto de recarga" else "Taller o lugar")
                }
            }
        }
        if (l.kind == VehicleLogKind.MAINTENANCE || l.kind == VehicleLogKind.ITV || l.kind == VehicleLogKind.REPAIR) item {
            FormSection("Próxima vez") {
                Column {
                    OptionalDate(if (l.kind == VehicleLogKind.ITV) "Próxima ITV" else "Fecha (te aviso 7 días antes)", l.nextDate) { l = l.copy(nextDate = it) }
                    if (l.kind == VehicleLogKind.MAINTENANCE) AllThisTextField(nextKm, { nextKm = it }, "O a los kilómetros", number = true, placeholder = "Se calcula por el tipo si lo dejas vacío")
                }
            }
        }
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                SwitchRow("Anotar el gasto en Finanzas", toFinance && l.transactionId == null, { toFinance = it }, enabled = l.transactionId == null,
                    subtitle = if (l.transactionId != null) "Ya está en Finanzas" else "Si ya lo detectó el aviso del banco, se enlaza sin duplicar")
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubtleButton("Cancelar", onDone)
                PrimaryButton("Guardar", {
                    vm.saveLog(l.copy(quantity = num(qty), unitPriceMilli = num(unit)?.let { Math.round(it * 1000) }, amountCents = num(amount)?.let { Math.round(it * 100) } ?: autoAmount,
                        odometerKm = odo.filter { it.isDigit() }.toIntOrNull(), nextKm = nextKm.filter { it.isDigit() }.toIntOrNull()), toFinance)
                    onDone()
                }, Modifier.weight(1f))
            }
        }
        if (initial.id != 0L) item { SubtleButton("Eliminar registro", { confirmDelete = true }, color = AllThisColors.Danger, icon = AllThisIcons.Delete) }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("¿Eliminar este registro?") },
        text = { Text("Si estaba anotado en Finanzas, el movimiento se conserva allí.") },
        confirmButton = { TextButton({ confirmDelete = false; vm.deleteLog(initial.id); onDone() }) { Text("Eliminar", color = AllThisColors.Danger) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancelar") } },
    )
}
