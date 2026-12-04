package com.allthis.core.data.model

import com.allthis.core.database.entity.MobFavoriteEntity
import com.allthis.core.database.entity.PlaceEntity
import com.allthis.core.database.entity.ShoppingItemEntity
import com.allthis.core.database.entity.VehicleEntity
import com.allthis.core.database.entity.VehicleLogEntity
import com.allthis.core.mobility.Energy
import com.allthis.core.mobility.LatLon
import com.allthis.core.mobility.PlaceKind
import com.allthis.core.mobility.VehicleKind
import com.allthis.core.shopping.Aisle
import java.time.LocalDate

data class Place(
    val id: Long = 0,
    val name: String,
    val kind: PlaceKind = PlaceKind.OTHER,
    val position: LatLon,
    val radiusMeters: Int = 150,
    val isDemo: Boolean = false,
)

fun PlaceEntity.toModel() = Place(id, name, runCatching { PlaceKind.valueOf(kind) }.getOrDefault(PlaceKind.OTHER), LatLon(latitude, longitude), radiusMeters, isDemo)

data class Vehicle(
    val id: Long = 0,
    val name: String,
    val kind: VehicleKind = VehicleKind.CAR,
    val make: String = "",
    val model: String = "",
    val plate: String = "",
    val energy: Energy = Energy.GASOLINE,
    val fuelProduct: String? = null,
    /** L/100 km (o kWh/100 km si es eléctrico). */
    val consumption: Double? = null,
    val electricConsumption: Double? = null,
    val tankLiters: Double? = null,
    val batteryKwh: Double? = null,
    val registeredOn: LocalDate? = null,
    val odometerKm: Int? = null,
    val itvDue: LocalDate? = null,
    val itvTaskId: Long? = null,
    val insurer: String = "",
    val policyNumber: String = "",
    val insuranceRenewal: LocalDate? = null,
    val insuranceCents: Long? = null,
    val insuranceTaskId: Long? = null,
    val note: String = "",
    val archived: Boolean = false,
    val isDemo: Boolean = false,
) {
    val title get() = name.ifBlank { listOf(make, model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Vehículo" } }
}

private fun milli(d: Double?) = d?.let { Math.round(it * 1000) }
private fun unMilli(l: Long?) = l?.let { it / 1000.0 }
private fun date(s: String?) = s?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

fun VehicleEntity.toModel() = Vehicle(
    id, name, runCatching { VehicleKind.valueOf(kind) }.getOrDefault(VehicleKind.OTHER), make, model, plate, Energy.of(energy), fuelProduct,
    unMilli(consumptionMilli), unMilli(electricConsumptionMilli), unMilli(tankMilli), unMilli(batteryMilli), date(registeredOn), odometerKm,
    date(itvDue), itvTaskId, insurer, policyNumber, date(insuranceRenewal), insuranceCents, insuranceTaskId, note, archived, isDemo,
)

fun Vehicle.toEntity(createdAt: Long, now: Long) = VehicleEntity(
    id, name.trim(), kind.name, make.trim(), model.trim(), plate.trim().uppercase(), energy.name, fuelProduct, milli(consumption), milli(electricConsumption),
    milli(tankLiters), milli(batteryKwh), registeredOn?.toString(), odometerKm, itvDue?.toString(), itvTaskId, insurer.trim(), policyNumber.trim(),
    insuranceRenewal?.toString(), insuranceCents, insuranceTaskId, note, archived, isDemo, createdAt, now,
)

enum class VehicleLogKind(val label: String) {
    FUEL("Repostaje"), CHARGE("Recarga"), MAINTENANCE("Mantenimiento"), ITV("ITV"), INSURANCE("Seguro"), REPAIR("Reparación"), OTHER("Otro gasto");
    companion object { fun of(s: String?) = entries.firstOrNull { it.name == s } ?: OTHER }
}

data class VehicleLog(
    val id: Long = 0,
    val vehicleId: Long,
    val kind: VehicleLogKind,
    /** Para mantenimiento: clave de [com.allthis.core.mobility.Maintenance] o texto libre. */
    val title: String = "",
    val date: LocalDate,
    val odometerKm: Int? = null,
    /** Litros o kWh. */
    val quantity: Double? = null,
    /** €/L o €/kWh en milésimas. */
    val unitPriceMilli: Long? = null,
    val amountCents: Long? = null,
    val fullTank: Boolean = false,
    val placeName: String = "",
    val stationId: String? = null,
    val transactionId: Long? = null,
    val nextDate: LocalDate? = null,
    val nextKm: Int? = null,
    val reminderTaskId: Long? = null,
    val note: String = "",
    val isDemo: Boolean = false,
)

fun VehicleLogEntity.toModel() = VehicleLog(
    id, vehicleId, VehicleLogKind.of(kind), title, LocalDate.parse(date), odometerKm, unMilli(quantityMilli), unitPriceMilli, amountCents, fullTank,
    placeName, stationId, transactionId, date(nextDate), nextKm, reminderTaskId, note, isDemo,
)

fun VehicleLog.toEntity(createdAt: Long, now: Long) = VehicleLogEntity(
    id, vehicleId, kind.name, title.trim(), date.toString(), odometerKm, milli(quantity), unitPriceMilli, amountCents, fullTank, placeName.trim(), stationId,
    transactionId, nextDate?.toString(), nextKm, reminderTaskId, note, isDemo, createdAt, now,
)

data class MobFavorite(val kind: String, val externalId: String, val name: String, val address: String, val position: LatLon)
fun MobFavoriteEntity.toModel() = MobFavorite(kind, externalId, name, address, LatLon(latitude, longitude))

data class ShoppingItem(
    val id: Long = 0,
    val name: String,
    val productKey: String = "",
    val quantity: String = "",
    val aisle: Aisle = Aisle.OTHER,
    val note: String = "",
    val purchased: Boolean = false,
    val purchasedAt: Long? = null,
    val archived: Boolean = false,
    val sortOrder: Int = 0,
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
)

fun ShoppingItemEntity.toModel() = ShoppingItem(id, name, productKey, quantity, Aisle.of(category), note, purchased, purchasedAt, archived, sortOrder, isDemo, createdAt)
