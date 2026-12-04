package com.allthis.feature.mobility

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.Vehicle
import com.allthis.core.data.model.VehicleLog
import com.allthis.core.data.repository.ChargerData
import com.allthis.core.data.repository.FuelData
import com.allthis.core.location.CurrentLocation
import com.allthis.core.mobility.ChargerQuery
import com.allthis.core.mobility.ChargerResult
import com.allthis.core.mobility.ChargerSearch
import com.allthis.core.mobility.FuelProduct
import com.allthis.core.mobility.FuelSearch
import com.allthis.core.mobility.LatLon
import com.allthis.core.mobility.StationQuery
import com.allthis.core.mobility.StationResult
import com.allthis.core.mobility.StationSort
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.util.Locale

enum class OriginKind(val label: String) { ME("Mi ubicación"), HOME("Casa"), MAP("Punto del mapa") }
data class Origin(val kind: OriginKind, val position: LatLon)

data class StationFilters(
    val product: FuelProduct = FuelProduct.G95E5,
    val radiusKm: Int = 10,
    val sort: StationSort = StationSort.BALANCED,
    val openNow: Boolean = false,
    val brand: String? = null,
    val onlyFavorites: Boolean = false,
)

data class ChargerFilters(val radiusKm: Int = 10, val minKw: Int = 0, val connector: String? = null, val includePrivate: Boolean = false, val sortByPrice: Boolean = false)

fun priceText(milli: Long, unit: String = "L") = String.format(Locale.forLanguageTag("es-ES"), "%.3f €/%s", milli / 1000.0, unit)

class MobilityViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    val origin = MutableStateFlow<Origin?>(null)
    val locating = MutableStateFlow(false)
    val fuel = MutableStateFlow<FuelData?>(null)
    val loadingFuel = MutableStateFlow(false)
    val chargers = MutableStateFlow<ChargerData?>(null)
    val loadingChargers = MutableStateFlow(false)
    val stationFilters = MutableStateFlow(StationFilters())
    val chargerFilters = MutableStateFlow(ChargerFilters())
    val message = MutableStateFlow<String?>(null)

    val favorites = data.mobility.observeFavorites().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val vehicles = data.garage.observeVehicles().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val logs = data.garage.observeLogs().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val home = data.places.observePlaces().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val stations = combine(fuel, origin, stationFilters, favorites) { f, o, flt, favs ->
        if (f == null || o == null) emptyList<StationResult>() else {
            val favIds = favs.filter { it.kind == "FUEL" }.map { it.externalId }.toSet()
            FuelSearch.search(f.snapshot.stations.filter { !flt.onlyFavorites || it.id in favIds },
                StationQuery(o.position, flt.radiusKm.toDouble(), flt.product, sort = flt.sort, brand = flt.brand, openAt = if (flt.openNow) LocalDateTime.now() else null))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val chargerResults = combine(chargers, origin, chargerFilters) { c, o, f ->
        if (c == null || o == null) emptyList<ChargerResult>() else
            ChargerSearch.search(c.points, ChargerQuery(o.position, f.radiusKm.toDouble(), f.minKw.takeIf { it > 0 }?.toDouble(), f.connector, f.includePrivate), f.sortByPrice)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            val s = data.mobilityPrefs.current()
            stationFilters.value = StationFilters(FuelProduct.of(s.fuelProduct) ?: FuelProduct.G95E5, s.radiusKm)
            chargerFilters.value = ChargerFilters(s.radiusKm, s.chargerMinKw)
            // Primer origen: el domicilio si existe (no se pide ubicación sin que el usuario lo toque).
            if (origin.value == null) data.places.home()?.let { origin.value = Origin(OriginKind.HOME, it.position) }
        }
    }

    fun useMyLocation(context: Context) = viewModelScope.launch {
        locating.value = true
        val p = CurrentLocation.get(context.applicationContext)
        locating.value = false
        if (p != null) origin.value = Origin(OriginKind.ME, p) else message.value = "No se pudo obtener tu ubicación. Revisa que esté activada."
    }

    fun useHome() = viewModelScope.launch {
        val h = data.places.home()
        if (h != null) origin.value = Origin(OriginKind.HOME, h.position) else message.value = "Aún no has indicado tu domicilio (Ajustes › Lugares)"
    }

    fun useMapPoint(p: LatLon) { origin.value = Origin(OriginKind.MAP, p) }

    fun loadFuel(force: Boolean = false) = viewModelScope.launch {
        if (loadingFuel.value) return@launch
        loadingFuel.value = true
        fuel.value = data.mobility.fuel(force)
        loadingFuel.value = false
    }

    fun loadChargers(force: Boolean = false) = viewModelScope.launch {
        val o = origin.value ?: return@launch
        if (loadingChargers.value) return@launch
        loadingChargers.value = true
        chargers.value = data.mobility.chargers(o.position, chargerFilters.value.radiusKm.toDouble(), force)
        loadingChargers.value = false
    }

    fun setStationFilters(f: StationFilters) {
        val prev = stationFilters.value
        stationFilters.value = f
        viewModelScope.launch {
            if (prev.product != f.product) data.mobilityPrefs.setFuelProduct(f.product.name)
            if (prev.radiusKm != f.radiusKm) data.mobilityPrefs.setRadiusKm(f.radiusKm)
        }
    }

    fun setChargerFilters(f: ChargerFilters) {
        val radiusChanged = f.radiusKm != chargerFilters.value.radiusKm
        chargerFilters.value = f
        viewModelScope.launch { data.mobilityPrefs.setChargerMinKw(f.minKw) }
        if (radiusChanged) loadChargers()
    }

    fun toggleFavorite(r: StationResult, fav: Boolean) = viewModelScope.launch {
        val s = r.station
        data.mobility.setFavorite("FUEL", s.id, s.displayName, listOf(s.address, s.locality).filter { it.isNotBlank() }.joinToString(", "), s.position, fav)
    }

    fun toggleChargerFavorite(r: ChargerResult, fav: Boolean) = viewModelScope.launch {
        val p = r.point
        data.mobility.setFavorite("EV", p.id, p.displayName, p.operator, p.position, fav)
    }

    // ---- Garaje
    fun saveVehicle(v: Vehicle, done: (Long) -> Unit = {}) = viewModelScope.launch { done(data.garage.saveVehicle(v)) }
    fun deleteVehicle(id: Long) = viewModelScope.launch { data.garage.deleteVehicle(id) }
    fun saveLog(l: VehicleLog, toFinance: Boolean) = viewModelScope.launch {
        runCatching { data.garage.saveLog(l, toFinance) }.onFailure { message.value = "No se pudo guardar" }
            .onSuccess { message.value = if (toFinance && (l.amountCents ?: 0) > 0 && l.transactionId == null) "Guardado y anotado en Finanzas" else "Guardado" }
    }
    fun deleteLog(id: Long) = viewModelScope.launch { data.garage.deleteLog(id) }
    fun economy(vehicle: Vehicle, logs: List<VehicleLog>) = data.garage.economy(logs.filter { it.vehicleId == vehicle.id }, vehicle.energy == com.allthis.core.mobility.Energy.ELECTRIC)
    fun maintenanceLabel(l: VehicleLog) = data.garage.maintenanceLabel(l)

    /** Precio más barato cercano del producto del vehículo (para precargar la calculadora). */
    suspend fun cheapestNear(product: FuelProduct): Long? {
        val f = fuel.value ?: return null
        val o = origin.value ?: return null
        return FuelSearch.search(f.snapshot.stations, StationQuery(o.position, stationFilters.value.radiusKm.toDouble(), product, sort = StationSort.PRICE)).firstOrNull()?.priceMilli
    }

    suspend fun financeEnabled() = runCatching { data.prefs.current() }.isSuccess && com.allthis.core.common.modules.ModuleIds.FINANCES !in data.access.locked.first()
}
