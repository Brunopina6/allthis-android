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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.allthis.core.mobility.FuelProduct
import com.allthis.core.mobility.FuelSearch
import com.allthis.core.mobility.Geo
import com.allthis.core.mobility.PriceLevel
import com.allthis.core.mobility.PriceLevels
import com.allthis.core.mobility.StationResult
import com.allthis.core.mobility.StationSort
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal val RADII = listOf(2, 5, 10, 25, 50)
private val MAIN_PRODUCTS = listOf(FuelProduct.G95E5, FuelProduct.G98E5, FuelProduct.DIESEL, FuelProduct.DIESEL_PREMIUM, FuelProduct.LPG, FuelProduct.G95E10, FuelProduct.RENEWABLE_DIESEL, FuelProduct.ADBLUE)

internal fun whenText(ms: Long) = SimpleDateFormat("d MMM, HH:mm", Locale.forLanguageTag("es-ES")).format(Date(ms))

/** Colores de cada nivel de precio: verde barata, amarillo media, rojo cara (fondo, texto). */
internal fun levelColors(level: PriceLevel?): Pair<Color, Color> = when (level) {
    PriceLevel.EXPENSIVE -> Color(0xFFFBE3E2) to AllThisColors.Danger
    PriceLevel.MEDIUM -> AllThisColors.YellowContainer to AllThisColors.Yellow
    else -> AllThisColors.SageContainer to AllThisColors.SageDeep
}

@Composable
internal fun StationsTab(vm: MobilityViewModel, locate: () -> Unit, openPlaces: () -> Unit) {
    val fuel by vm.fuel.collectAsStateWithLifecycle()
    val loading by vm.loadingFuel.collectAsStateWithLifecycle()
    val origin by vm.origin.collectAsStateWithLifecycle()
    val filters by vm.stationFilters.collectAsStateWithLifecycle()
    val results by vm.stations.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    var showMap by rememberSaveable { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val favIds = favorites.filter { it.kind == "FUEL" }.map { it.externalId }.toSet()
    LaunchedEffect(origin != null) { if (origin != null && vm.fuel.value == null) vm.loadFuel() }
    val stats = FuelSearch.stats(results)
    val levels = remember(results) { PriceLevels.of(results.map { it.priceMilli }) }
    // Al entrar sin punto de partida (sin domicilio), se busca desde tu ubicación (pide permiso si falta).
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(400); if (vm.origin.value == null) locate() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { OriginBar(vm, locate, openPlaces) }
        item {
            ChoiceChips(MAIN_PRODUCTS, filters.product, { it.short }, { vm.setStationFilters(filters.copy(product = it)) })
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChoiceChips(StationSort.entries, filters.sort, { it.label }, { vm.setStationFilters(filters.copy(sort = it)) }, Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SubtleButton(if (showFilters) "Ocultar filtros" else "Más filtros", { showFilters = !showFilters }, icon = AllThisIcons.Tune)
                Spacer(Modifier.weight(1f))
                SubtleButton(if (showMap) "Lista" else "Mapa", { showMap = !showMap }, icon = if (showMap) AllThisIcons.List else AllThisIcons.Map)
                SubtleButton("Actualizar", { vm.loadFuel(force = true) }, icon = AllThisIcons.Refresh)
            }
        }
        if (showFilters) item {
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("Radio", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                ChoiceChips(RADII, filters.radiusKm, { "$it km" }, { vm.setStationFilters(filters.copy(radiusKm = it)) })
                SwitchRow("Solo abiertas ahora", filters.openNow, { vm.setStationFilters(filters.copy(openNow = it)) }, subtitle = "Según el horario publicado; si no se entiende, se muestran igual")
                SwitchRow("Solo mis favoritas", filters.onlyFavorites, { vm.setStationFilters(filters.copy(onlyFavorites = it)) })
                val brands = fuel?.snapshot?.stations?.let { FuelSearch.brands(it) }.orEmpty().take(10)
                if (brands.isNotEmpty()) {
                    Text("Marca", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                    ChoiceChips(listOf<String?>(null) + brands, filters.brand, { it ?: "Todas" }, { vm.setStationFilters(filters.copy(brand = it)) })
                }
            }
        }
        // Estado de los datos: fuente oficial, fecha y si es una copia antigua.
        fuel?.let { f ->
            item {
                val src = if (f.downloadedAt > 0) "Precios oficiales del Ministerio · descargados ${whenText(f.downloadedAt)}" else ""
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (src.isNotBlank()) Text(src, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    if (f.error != null) Pill(if (f.downloadedAt > 0) "${f.error}. Se muestran los últimos precios descargados." else "${f.error}. Inténtalo más tarde.",
                        container = AllThisColors.YellowContainer, content = AllThisColors.Yellow, icon = AllThisIcons.Warning)
                }
            }
        }
        if (loading) item { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(22.dp), color = AllThisColors.Sage, strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)); Text("Descargando precios oficiales…", color = AllThisColors.InkSoft) } }
        if (origin == null && !showMap) item {
            EmptyState(AllThisIcons.Fuel, "¿Dónde buscamos?", "Usa tu ubicación, tu domicilio o el mapa para ver las gasolineras cercanas con su precio oficial.")
        }
        // Sin origen todavía: el mapa sirve para elegir el punto de búsqueda.
        if (origin == null && showMap) item {
            OsmMap(center = SPAIN_CENTER, zoom = 6.0, markers = emptyList(), onTap = { vm.useMapPoint(it) }, modifier = Modifier.fillMaxWidth().height(340.dp).clip(RoundedCornerShape(22.dp)))
            Text("Amplía y toca el mapa para buscar desde ese punto.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
        }
        if (stats != null) item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    levelColors(PriceLevel.CHEAP).let { (bg, fg) -> Pill("Mín ${priceText(stats.first)}", container = bg, content = fg) }
                    levelColors(PriceLevel.MEDIUM).let { (bg, fg) -> Pill("Media ${priceText(stats.second)}", container = bg, content = fg) }
                    levelColors(PriceLevel.EXPENSIVE).let { (bg, fg) -> Pill("Máx ${priceText(stats.third)}", container = bg, content = fg) }
                }
                Text("Verde: las más baratas · Amarillo: precio medio · Rojo: las más caras", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
        }
        if (showMap && origin != null) item {
            val o = origin!!
            OsmMap(
                center = o.position, zoom = when { filters.radiusKm <= 2 -> 14.0; filters.radiusKm <= 5 -> 13.0; filters.radiusKm <= 10 -> 12.0; filters.radiusKm <= 25 -> 11.0; else -> 10.0 },
                markers = results.map { r -> MapMarker(r.station.id, r.station.position, r.station.displayName, levelColors(levels[r.priceMilli]).second) },
                circles = listOf(MapCircle(o.position, filters.radiusKm * 1000, AllThisColors.Blue)),
                me = o.position,
                onMarker = { id -> results.firstOrNull { it.station.id == id }?.let { r -> runCatching { context.startActivity(mapsIntent(r.station.position.lat, r.station.position.lon, r.station.displayName)) } } },
                onTap = { vm.useMapPoint(it) },
                modifier = Modifier.fillMaxWidth().height(340.dp).clip(RoundedCornerShape(22.dp)),
            )
            Text("Toca el mapa para buscar desde ese punto.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
        }
        if (origin != null && fuel != null && !loading && results.isEmpty() && fuel!!.snapshot.stations.isNotEmpty()) item {
            EmptyState(AllThisIcons.Fuel, "Sin resultados", "No hay gasolineras con ${filters.product.label} en ${filters.radiusKm} km con estos filtros.")
        }
        items(results, key = { it.station.id }) { r -> StationRow(r, levels[r.priceMilli], r.station.id in favIds, vm) { runCatching { context.startActivity(mapsIntent(r.station.position.lat, r.station.position.lon, r.station.displayName)) } } }
        if (results.isNotEmpty()) item {
            Text("Fuente: Geoportal de Gasolineras (Ministerio para la Transición Ecológica y el Reto Demográfico). Comprueba el precio en el surtidor.",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        }
    }
}

@Composable
private fun StationRow(r: StationResult, level: PriceLevel?, fav: Boolean, vm: MobilityViewModel, open: () -> Unit) {
    val s = r.station
    val (bg, fg) = levelColors(level)
    AllThisCard(Modifier.fillMaxWidth().semantics { contentDescription = "Gasolinera ${s.displayName}" }, contentPadding = PaddingValues(14.dp), onClick = open) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clip(RoundedCornerShape(14.dp)).background(bg).padding(horizontal = 10.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                Text(priceText(r.priceMilli).removeSuffix("/L"), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = fg)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(s.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(listOf(s.address, s.locality).filter { it.isNotBlank() }.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 1)
                Text(listOfNotNull(Geo.formatDistance(r.distanceMeters), when (r.open) { true -> "Abierta"; false -> "Cerrada ahora"; null -> null }, s.schedule.takeIf { it.isNotBlank() && r.open == null }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = if (r.open == false) AllThisColors.Pink else AllThisColors.InkMuted, maxLines = 1)
            }
            Box(Modifier.size(40.dp).clip(CircleShape).pressable { vm.toggleFavorite(r, !fav) }, contentAlignment = Alignment.Center) {
                Icon(if (fav) AllThisIcons.StarFilled else AllThisIcons.Star, if (fav) "Quitar de favoritas" else "Añadir a favoritas", tint = if (fav) AllThisColors.Yellow else AllThisColors.InkMuted)
            }
        }
    }
}
