package com.allthis.feature.mobility

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.maps.MapCircle
import com.allthis.core.maps.MapMarker
import com.allthis.core.maps.OsmMap
import com.allthis.core.maps.SPAIN_CENTER
import com.allthis.core.mobility.ChargerResult
import com.allthis.core.mobility.Geo
import java.util.Locale

private val POWERS = listOf(0, 7, 22, 50, 100, 150)
private val CONNECTORS = listOf<Pair<String?, String>>(null to "Todos", "type2" to "Tipo 2", "type2_combo" to "CCS", "chademo" to "CHAdeMO", "schuko" to "Schuko", "tesla_supercharger" to "Tesla")

internal fun kw(v: Double) = if (v % 1.0 == 0.0) "${v.toInt()} kW" else String.format(Locale.forLanguageTag("es-ES"), "%.1f kW", v)

@Composable
internal fun ChargersTab(vm: MobilityViewModel, locate: () -> Unit, openPlaces: () -> Unit) {
    val data by vm.chargers.collectAsStateWithLifecycle()
    val loading by vm.loadingChargers.collectAsStateWithLifecycle()
    val origin by vm.origin.collectAsStateWithLifecycle()
    val f by vm.chargerFilters.collectAsStateWithLifecycle()
    val results by vm.chargerResults.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    var showMap by rememberSaveable { mutableStateOf(true) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val favIds = favorites.filter { it.kind == "EV" }.map { it.externalId }.toSet()
    LaunchedEffect(origin) { if (origin != null) vm.loadChargers() }
    // Igual que en Gasolineras: al entrar sin punto de partida (sin domicilio) se busca desde tu ubicación.
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(400); if (vm.origin.value == null) locate() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { OriginBar(vm, locate, openPlaces) }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SubtleButton(if (showFilters) "Ocultar filtros" else "Filtros", { showFilters = !showFilters }, icon = AllThisIcons.Tune)
                Spacer(Modifier.weight(1f))
                SubtleButton(if (showMap) "Solo lista" else "Mapa", { showMap = !showMap }, icon = if (showMap) AllThisIcons.List else AllThisIcons.Map)
                SubtleButton("Actualizar", { vm.loadChargers(force = true) }, icon = AllThisIcons.Refresh)
            }
        }
        if (!showFilters) item {
            Text(listOf(if (f.minKw == 0) "Cualquier potencia" else "≥ ${f.minKw} kW", CONNECTORS.first { it.first == f.connector }.second.let { if (f.connector == null) "todos los conectores" else it },
                "${f.radiusKm.coerceAtMost(25)} km").joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
        if (showFilters) item {
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("Potencia mínima", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                ChoiceChips(POWERS, f.minKw, { if (it == 0) "Cualquiera" else "≥ $it kW" }, { vm.setChargerFilters(f.copy(minKw = it)) })
                Spacer(Modifier.size(8.dp))
                Text("Conector", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                ChoiceChips(CONNECTORS.map { it.first }, f.connector, { k -> CONNECTORS.first { it.first == k }.second }, { vm.setChargerFilters(f.copy(connector = it)) })
                Spacer(Modifier.size(8.dp))
                Text("Radio", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                ChoiceChips(RADII.filter { it <= 25 }, f.radiusKm.coerceAtMost(25), { "$it km" }, { vm.setChargerFilters(f.copy(radiusKm = it)) })
                SwitchRow("Ordenar por precio por kWh", f.sortByPrice, { vm.setChargerFilters(f.copy(sortByPrice = it)) }, subtitle = "Solo cuando el punto publica su tarifa")
                SwitchRow("Incluir puntos privados o de clientes", f.includePrivate, { vm.setChargerFilters(f.copy(includePrivate = it)) })
            }
        }
        data?.error?.let { e -> item { Pill(if (data!!.downloadedAt > 0) "$e. Se muestran los datos anteriores." else "$e. Inténtalo más tarde.", container = AllThisColors.YellowContainer, content = AllThisColors.Yellow, icon = AllThisIcons.Warning) } }
        if (loading) item { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(22.dp), color = AllThisColors.Sage, strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)); Text("Buscando puntos de recarga…", color = AllThisColors.InkSoft) } }
        if (origin == null && !showMap) item { EmptyState(AllThisIcons.Charger, "¿Dónde buscamos?", "Usa tu ubicación, tu domicilio o el mapa para ver los puntos de recarga cercanos.") }
        if (origin == null && showMap) item {
            OsmMap(SPAIN_CENTER, 6.0, emptyList(), Modifier.fillMaxWidth().height(340.dp).clip(RoundedCornerShape(22.dp)), onTap = { vm.useMapPoint(it) })
            Text("Amplía y toca el mapa para buscar desde ese punto.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
        }
        if (showMap && origin != null) item {
            val o = origin!!
            OsmMap(o.position, if (f.radiusKm <= 5) 13.0 else if (f.radiusKm <= 10) 12.0 else 11.0,
                results.map { MapMarker(it.point.id, it.point.position, it.point.displayName, if (it.point.fast) AllThisColors.Lavender else AllThisColors.Teal) },
                Modifier.fillMaxWidth().height(340.dp).clip(RoundedCornerShape(22.dp)),
                circles = listOf(MapCircle(o.position, f.radiusKm * 1000, AllThisColors.Blue)), me = o.position,
                onMarker = { id -> results.firstOrNull { it.point.id == id }?.let { r -> runCatching { context.startActivity(mapsIntent(r.point.position.lat, r.point.position.lon, r.point.displayName)) } } },
                onTap = { vm.useMapPoint(it) })
        }
        if (origin != null && data != null && !loading && results.isEmpty() && data!!.error == null) item {
            EmptyState(AllThisIcons.Charger, "Sin resultados", "No hay puntos de recarga en OpenStreetMap con estos filtros.")
        }
        items(results, key = { it.point.id }) { r -> ChargerRow(r, r.point.id in favIds, vm) { runCatching { context.startActivity(mapsIntent(r.point.position.lat, r.point.position.lon, r.point.displayName)) } } }
        if (results.isNotEmpty()) item {
            Text("Datos de OpenStreetMap (© colaboradores de OSM, ODbL). Potencias y tarifas solo si están publicadas; pueden no estar actualizadas.",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        }
    }
}

@Composable
private fun ChargerRow(r: ChargerResult, fav: Boolean, vm: MobilityViewModel, open: () -> Unit) {
    val p = r.point
    AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp), onClick = open) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clip(RoundedCornerShape(14.dp)).background(if (p.fast) AllThisColors.LavenderContainer else AllThisColors.TealContainer).padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(p.maxPowerKw?.let { kw(it) } ?: "? kW", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = if (p.fast) AllThisColors.Lavender else AllThisColors.Teal)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                if (p.connectors.isNotEmpty()) Text(p.connectors.joinToString(" · ") { c -> c.label + (c.count?.let { " ×$it" } ?: "") }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 1)
                Text(listOfNotNull(Geo.formatDistance(r.distanceMeters),
                    p.pricePerKwhMilli?.let { priceText(it, "kWh") } ?: when (p.fee) { false -> "Gratuito"; else -> if (p.priceText.isNotBlank()) p.priceText.take(40) else "Precio sin publicar" },
                    if (p.isPrivate) "Privado" else null).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, maxLines = 1)
            }
            Box(Modifier.size(40.dp).clip(CircleShape).pressable { vm.toggleChargerFavorite(r, !fav) }, contentAlignment = Alignment.Center) {
                Icon(if (fav) AllThisIcons.StarFilled else AllThisIcons.Star, if (fav) "Quitar de favoritos" else "Añadir a favoritos", tint = if (fav) AllThisColors.Yellow else AllThisColors.InkMuted)
            }
        }
    }
}
