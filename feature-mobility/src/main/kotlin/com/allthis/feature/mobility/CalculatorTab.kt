package com.allthis.feature.mobility

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.finance.Money
import com.allthis.core.mobility.FuelProduct
import com.allthis.core.mobility.TripMath
import java.util.Locale

internal fun num(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }
internal fun fmt(d: Double, decimals: Int = 1) = String.format(Locale.forLanguageTag("es-ES"), "%.${decimals}f", d)
internal fun fmtInput(d: Double?) = d?.let { if (it % 1.0 == 0.0) it.toInt().toString() else fmt(it, 3).trimEnd('0').trimEnd(',') } ?: ""

@Composable
private fun Result(label: String, value: String) {
    Row(Modifier, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.SageDeep)
    }
}

@Composable
internal fun CalculatorTab(vm: MobilityViewModel) {
    val vehicles by vm.vehicles.collectAsStateWithLifecycle()
    var vehicleId by rememberSaveable { mutableStateOf<Long?>(null) }
    var km by rememberSaveable { mutableStateOf("100") }
    var cons by rememberSaveable { mutableStateOf("6,5") }
    var price by rememberSaveable { mutableStateOf("") }
    var tank by rememberSaveable { mutableStateOf("50") }
    var level by rememberSaveable { mutableStateOf("25") }
    var liters by rememberSaveable { mutableStateOf("40") }
    var nearPrice by rememberSaveable { mutableStateOf("") }
    var farPrice by rememberSaveable { mutableStateOf("") }
    var extraKm by rememberSaveable { mutableStateOf("6") }
    var battery by rememberSaveable { mutableStateOf("60") }
    var from by rememberSaveable { mutableStateOf("20") }
    var to by rememberSaveable { mutableStateOf("80") }
    var kwhPrice by rememberSaveable { mutableStateOf("") }
    var chargerKw by rememberSaveable { mutableStateOf("50") }
    var carKw by rememberSaveable { mutableStateOf("") }
    var priceHint by rememberSaveable { mutableStateOf<String?>(null) }

    // Precarga con el vehículo elegido y, si ya se descargaron, el precio más barato cercano.
    LaunchedEffect(vehicleId, vehicles) {
        val v = vehicles?.firstOrNull { it.id == vehicleId } ?: return@LaunchedEffect
        (if (v.energy == com.allthis.core.mobility.Energy.ELECTRIC) v.electricConsumption else v.consumption)?.let { cons = fmtInput(it) }
        v.tankLiters?.let { tank = fmtInput(it) }
        v.batteryKwh?.let { battery = fmtInput(it) }
        v.electricConsumption?.let { if (v.energy == com.allthis.core.mobility.Energy.ELECTRIC) cons = fmtInput(it) }
        val product = FuelProduct.of(v.fuelProduct) ?: FuelProduct.defaultFor(v.energy.name)
        if (product != null) vm.cheapestNear(product)?.let { p -> price = fmt(p / 1000.0, 3); nearPrice = price; priceHint = "Precio más barato cerca (${product.short})" }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val vs = vehicles.orEmpty()
        if (vs.isNotEmpty()) item {
            ChoiceChips(listOf<Long?>(null) + vs.map { it.id }, vehicleId, { id -> vs.firstOrNull { it.id == id }?.title ?: "Sin vehículo" }, { vehicleId = it })
        }
        item {
            FormSection("Coste de un viaje") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(km, { km = it }, "Distancia (km)", number = true)
                    AllThisTextField(cons, { cons = it }, "Consumo (L o kWh / 100 km)", number = true)
                    AllThisTextField(price, { price = it }, "Precio (€/L o €/kWh)", number = true, supporting = priceHint)
                    val d = num(km); val c = num(cons); val p = num(price)
                    if (d != null && c != null && p != null) {
                        val milli = Math.round(p * 1000)
                        Result("Coste", Money.format(TripMath.tripCostCents(d, c, milli)))
                        Result("Combustible o energía", fmt(TripMath.energyNeeded(d, c)))
                        Result("Por cada 100 km", Money.format(TripMath.per100Cents(c, milli)))
                    }
                }
            }
        }
        item {
            FormSection("Llenar el depósito") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(tank, { tank = it }, "Capacidad (L)", number = true)
                    AllThisTextField(level, { level = it }, "Nivel actual (%)", number = true)
                    val t = num(tank); val l = num(level); val p = num(price)
                    if (t != null && l != null && p != null) Result("Llenarlo cuesta", Money.format(TripMath.fillCostCents(t, (l / 100.0).coerceIn(0.0, 1.0), Math.round(p * 1000))))
                    else Text("Indica el precio arriba.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                }
            }
        }
        item {
            FormSection("¿Compensa ir a una más barata?") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(liters, { liters = it }, "Litros que vas a echar", number = true)
                    AllThisTextField(nearPrice, { nearPrice = it }, "Precio de la cercana (€/L)", number = true)
                    AllThisTextField(farPrice, { farPrice = it }, "Precio de la barata (€/L)", number = true)
                    AllThisTextField(extraKm, { extraKm = it }, "Kilómetros extra (ida y vuelta)", number = true)
                    val li = num(liters); val n = num(nearPrice); val f = num(farPrice); val e = num(extraKm); val c = num(cons)
                    if (li != null && n != null && f != null && e != null && c != null) {
                        val s = TripMath.detourSavingCents(li, Math.round(n * 1000), Math.round(f * 1000), e, c)
                        Result(if (s > 0) "Ahorras" else "No compensa: pierdes", Money.format(kotlin.math.abs(s)))
                        Text("Incluye lo que gastas en el desvío con tu consumo.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    }
                }
            }
        }
        item {
            FormSection("Recarga eléctrica") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(battery, { battery = it }, "Batería útil (kWh)", number = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) { AllThisTextField(from, { from = it }, "Desde (%)", number = true) }
                        Column(Modifier.weight(1f)) { AllThisTextField(to, { to = it }, "Hasta (%)", number = true) }
                    }
                    AllThisTextField(kwhPrice, { kwhPrice = it }, "Precio (€/kWh)", number = true, placeholder = "Opcional")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) { AllThisTextField(chargerKw, { chargerKw = it }, "Cargador (kW)", number = true) }
                        Column(Modifier.weight(1f)) { AllThisTextField(carKw, { carKw = it }, "Máx. del coche (kW)", number = true, placeholder = "Opcional") }
                    }
                    val b = num(battery); val fr = num(from)?.toInt(); val tt = num(to)?.toInt()
                    if (b != null && fr != null && tt != null) {
                        val r = TripMath.charge(b, fr, tt, num(kwhPrice)?.let { Math.round(it * 1000) }, num(chargerKw), num(carKw))
                        Result("Energía (con pérdidas)", "${fmt(r.kwh)} kWh")
                        r.costCents?.let { Result("Coste", Money.format(it)) }
                        r.minutes?.let { Result("Tiempo estimado", if (it >= 60) "${it / 60} h ${it % 60} min" else "$it min") }
                        Spacer(Modifier.size(2.dp))
                        Text("Estimación: incluye un 10 % de pérdidas y carga más lenta por encima del 80 % en carga rápida.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    }
                }
            }
        }
    }
}
