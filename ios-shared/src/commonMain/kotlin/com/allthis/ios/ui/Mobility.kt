package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.data.Badge
import com.allthis.ios.data.Charger
import com.allthis.ios.data.Chargers
import com.allthis.ios.data.load
import com.allthis.ios.data.Format
import com.allthis.ios.data.Fuel
import com.allthis.ios.data.FuelProduct
import com.allthis.ios.data.Geo
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Links
import com.allthis.ios.data.Location
import com.allthis.ios.data.MapPins
import com.allthis.ios.data.Net
import com.allthis.ios.data.Store
import com.allthis.ios.data.Tone

/** Lo descargado se guarda mientras la app está abierta (30 min), para no bajar 10 MB cada vez. */
internal object MobilityCache {
    var fuel: Fuel.Snapshot? = null
    var fuelAt = 0L
    var here: LatLon? = null
}

@Composable
fun FuelScreen(onBack: () -> Unit) {
    var snap by remember { mutableStateOf(MobilityCache.fuel.takeIf { Store.now() - MobilityCache.fuelAt < 30 * 60_000 }) }
    var status by remember { mutableStateOf(if (snap == null) "Descargando precios oficiales del Ministerio…" else "") }
    var product by remember { mutableStateOf(FuelProduct.G95E5) }
    var center by remember { mutableStateOf(MobilityCache.here) }
    var radius by remember { mutableStateOf(10) }
    var text by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(Fuel.Sort.PRICE) }
    var locMsg by remember { mutableStateOf<String?>(null) }
    var showMap by remember { mutableStateOf(false) }
    fun download() {
        status = "Descargando precios oficiales del Ministerio…"
        Net.get(Fuel.URL) { t1 ->
            val s1 = t1?.let(Fuel::parse)
            if (s1 != null) { snap = s1; MobilityCache.fuel = s1; MobilityCache.fuelAt = Store.now(); status = "" }
            else Net.get(Fuel.URL_OLD) { t2 ->
                val s2 = t2?.let(Fuel::parse)
                if (s2 != null) { snap = s2; MobilityCache.fuel = s2; MobilityCache.fuelAt = Store.now(); status = "" }
                else status = "No se pudieron descargar los precios. Comprueba la conexión y vuelve a intentarlo."
            }
        }
    }
    LaunchedEffect(Unit) { if (snap == null) download() }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Gasolineras", onBack, icon = nodeStyle("garage.fuel").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { ChoiceChips(FuelProduct.entries.toList(), product, { it.label }, { product = it }) }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PrimaryButton(if (center == null) "Cerca de mí" else "Actualizar ubicación", {
                        locMsg = "Buscando dónde estás…"
                        Location.current { p, err -> if (p != null) { center = p; MobilityCache.here = p; locMsg = null; text = "" } else locMsg = err }
                    }, Modifier.weight(1f).testTag("cerca"), icon = AllThisIcons.Refresh)
                }
            }
            locMsg?.let { item { Text(it, color = AllThisColors.InkSoft, style = MaterialTheme.typography.bodySmall) } }
            item { AllThisTextField(text, { text = it }, "O busca municipio, código postal o marca", Modifier.fillMaxWidth().testTag("buscar-gasolinera"), leading = AllThisIcons.Search) }
            if (center != null && text.isBlank()) item { ChoiceChips(listOf(5, 10, 25, 50), radius, { "$it km" }, { radius = it }) }
            item { ChoiceChips(Fuel.Sort.entries.toList(), sort, { it.label }, { sort = it }) }
            val s = snap
            if (s == null) {
                item {
                    AllThisCard(Modifier.fillMaxWidth().testTag("estado-gasolineras")) {
                        Text(status, color = AllThisColors.Ink)
                        if (status.startsWith("No se")) SubtleButton("Reintentar", ::download)
                    }
                }
            } else {
                val results = if (center == null && text.isBlank()) emptyList()
                    else Fuel.search(s.stations, product, center, radius.toDouble(), text, sort, Format.nowLocal())
                item { Text("Precios del ${s.date.ifBlank { "Ministerio" }} · ${s.stations.size} gasolineras en España", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) }
                if (center == null && text.isBlank()) item { EmptyState(AllThisIcons.Car, "¿Dónde buscamos?", "Pulsa «Cerca de mí» o escribe un municipio o código postal.") }
                else if (results.isEmpty()) item { EmptyState(AllThisIcons.Car, "Sin resultados", "Prueba con otro producto, más radio u otra búsqueda.") }
                else {
                    val prices = results.map { it.price }
                    item {
                        AllThisCard(Modifier.fillMaxWidth().testTag("resumen-precios")) {
                            Text("Más barata ${Fuel.price(prices.min())} · media ${Fuel.price(prices.average().toLong())} · más cara ${Fuel.price(prices.max())}", color = AllThisColors.Ink)
                        }
                    }
                    item { ChoiceChips(listOf(false, true), showMap, { if (it) "Mapa" else "Lista" }, { showMap = it }, Modifier.testTag("lista-o-mapa")) }
                    if (showMap) item {
                        MapPanel(MapPins.fuel(results), { p -> Geo.mapsUrl(p.position, p.title) }, Modifier.fillMaxWidth(), me = center,
                            hint = "Verde: las más baratas · amarillo: precio medio · rojo: las más caras. Toca un pin para ver la gasolinera.")
                    }
                    if (!showMap) items(results, key = { it.station.id }) { r ->
                        val lvl = Fuel.level(prices, r.price)
                        AllThisCard(Modifier.fillMaxWidth().testTag("gasolinera"), onClick = { Links.open(Geo.mapsUrl(r.station.position, r.station.name)) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(r.station.name, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                                    Text("${r.station.address}, ${r.station.locality}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                                    Text(listOfNotNull(r.distance?.let(Geo::distanceText), when (r.open) { true -> "Abierta"; false -> "Cerrada ahora"; null -> null }, r.station.schedule.takeIf { it.isNotBlank() }).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall, color = if (r.open == false) AllThisColors.Danger else AllThisColors.InkMuted)
                                }
                                BadgePill(Badge(Fuel.price(r.price), when (lvl) { 0 -> Tone.GOOD; 1 -> Tone.WARN; else -> Tone.BAD }))
                            }
                        }
                    }
                    if (!showMap) item { Text("Toca una gasolinera para ir con Mapas.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) }
                }
            }
        }
    }
}

@Composable
fun ChargersScreen(onBack: () -> Unit) {
    var center by remember { mutableStateOf(MobilityCache.here) }
    var radius by remember { mutableStateOf(5) }
    var list by remember { mutableStateOf<List<Charger>?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var fastOnly by remember { mutableStateOf(false) }
    LaunchedEffect(center, radius) {
        val c = center ?: return@LaunchedEffect
        status = "Buscando puntos de recarga en OpenStreetMap…"
        val l = Chargers.load(c, radius * 1000)
        if (l != null) { list = l; status = null } else status = "Los servidores de OpenStreetMap están saturados ahora. Prueba en un rato."
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Recarga eléctrica", onBack, icon = nodeStyle("garage.charge").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                PrimaryButton(if (center == null) "Buscar cerca de mí" else "Actualizar ubicación", {
                    status = "Buscando dónde estás…"
                    Location.current { p, err -> if (p != null) { center = p; MobilityCache.here = p } else status = err }
                }, Modifier.fillMaxWidth().testTag("cerca"), icon = AllThisIcons.Refresh)
            }
            item { ChoiceChips(listOf(2, 5, 10, 25), radius, { "$it km" }, { radius = it }) }
            item { ChoiceChips(listOf(false, true), fastOnly, { if (it) "Solo rápidos (50 kW o más)" else "Todos" }, { fastOnly = it }) }
            status?.let { item { AllThisCard(Modifier.fillMaxWidth().testTag("estado-recarga")) { Text(it, color = AllThisColors.Ink) } } }
            val c = center
            val shown = list.orEmpty().filter { !fastOnly || (it.maxKw ?: 0.0) >= 50 }
                .sortedBy { if (c != null) Geo.distanceMeters(c, it.position) else 0.0 }
            if (c == null && status == null) item { EmptyState(AllThisIcons.Car, "Puntos de recarga", "Datos abiertos de OpenStreetMap: potencia, conectores y precio cuando se conocen.") }
            if (list != null && shown.isEmpty() && status == null) item { EmptyState(AllThisIcons.Car, "No hay puntos", "Amplía el radio o quita el filtro de rápidos.") }
            items(shown, key = { it.id }) { p ->
                AllThisCard(Modifier.fillMaxWidth().testTag("punto-recarga"), onClick = { Links.open(Geo.mapsUrl(p.position, p.title)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                            if (p.operator.isNotBlank() && p.operator != p.title) Text(p.operator, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            Text(p.connectors.joinToString(" · ") { (n, kw) -> n + (kw?.let { " ${com.allthis.ios.data.Calc.show(it, 1)} kW" } ?: "") }.ifBlank { "Conectores sin dato" },
                                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            Text(listOfNotNull(c?.let { Geo.distanceText(Geo.distanceMeters(it, p.position)) }, p.priceText.ifBlank { null } ?: when (p.fee) { false -> "Gratis"; true -> "De pago"; null -> "Precio sin dato" },
                                if (p.isPrivate) "Acceso restringido" else null, p.hours.ifBlank { null }).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                        }
                        p.maxKw?.let { BadgePill(Badge("${com.allthis.ios.data.Calc.show(it, 0)} kW", if (it >= 50) Tone.GOOD else Tone.INFO)) }
                    }
                }
            }
        }
    }
}
