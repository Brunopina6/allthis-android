package com.allthis.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// ---------------- Fase 5 (esquema v5): lugares, movilidad, garaje y lista de la compra ----------------
// Dinero en céntimos; precios por litro/kWh en milésimas de euro (1,659 €/L = 1659); cantidades en milésimas.

/** Lugar guardado por el usuario (domicilio, trabajo…). Base de los avisos por ubicación. */
@Entity(tableName = "places", indices = [Index("kind")])
data class PlaceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** HOME | WORK | SHOP | OTHER */
    val kind: String = "OTHER",
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Int = 150,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "vehicles")
data class VehicleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** CAR | MOTORBIKE | VAN | OTHER */
    val kind: String = "CAR",
    val make: String = "",
    val model: String = "",
    val plate: String = "",
    /** GASOLINE | DIESEL | LPG | ELECTRIC | PHEV | HYBRID */
    val energy: String = "GASOLINE",
    /** Producto de gasolinera preferido (clave de core-mobility, p. ej. G95E5). */
    val fuelProduct: String? = null,
    /** Consumo medio por 100 km en milésimas (L o kWh). */
    val consumptionMilli: Long? = null,
    val electricConsumptionMilli: Long? = null,
    val tankMilli: Long? = null,
    val batteryMilli: Long? = null,
    val registeredOn: String? = null,
    val odometerKm: Int? = null,
    val itvDue: String? = null,
    val itvTaskId: Long? = null,
    val insurer: String = "",
    val policyNumber: String = "",
    val insuranceRenewal: String? = null,
    val insuranceCents: Long? = null,
    val insuranceTaskId: Long? = null,
    val note: String = "",
    val archived: Boolean = false,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "vehicle_logs",
    foreignKeys = [ForeignKey(entity = VehicleEntity::class, parentColumns = ["id"], childColumns = ["vehicleId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("vehicleId"), Index("date"), Index("kind")],
)
data class VehicleLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    /** FUEL | CHARGE | MAINTENANCE | ITV | INSURANCE | REPAIR | OTHER */
    val kind: String,
    val title: String = "",
    val date: String,
    val odometerKm: Int? = null,
    val quantityMilli: Long? = null,
    val unitPriceMilli: Long? = null,
    val amountCents: Long? = null,
    val fullTank: Boolean = false,
    val placeName: String = "",
    val stationId: String? = null,
    val transactionId: Long? = null,
    val nextDate: String? = null,
    val nextKm: Int? = null,
    val reminderTaskId: Long? = null,
    val note: String = "",
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Gasolineras y puntos de recarga favoritos (datos públicos, no del usuario salvo el nombre que elija). */
@Entity(tableName = "mob_favorites", indices = [Index(value = ["kind", "externalId"], unique = true)])
data class MobFavoriteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** FUEL | CHARGER */
    val kind: String,
    val externalId: String,
    val name: String,
    val address: String = "",
    val latitude: Double,
    val longitude: Double,
    val createdAt: Long,
)

/** Historial de precios observados (oficiales, de OpenStreetMap o los que paga el usuario). */
@Entity(tableName = "mob_prices", indices = [Index(value = ["kind", "externalId", "product", "observedOn", "source"], unique = true), Index("observedOn")])
data class MobPriceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val externalId: String,
    val product: String,
    val priceMilli: Long,
    val observedOn: String,
    /** MINETUR | OSM | USER */
    val source: String,
)

@Entity(tableName = "shopping_items", indices = [Index("purchased"), Index("productKey"), Index("archived")])
data class ShoppingItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val productKey: String,
    val quantity: String = "",
    val category: String = "otros",
    val note: String = "",
    val purchased: Boolean = false,
    val purchasedAt: Long? = null,
    /** Los comprados que el usuario retira de la lista quedan como historial (no se borran). */
    val archived: Boolean = false,
    val sortOrder: Int = 0,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)
