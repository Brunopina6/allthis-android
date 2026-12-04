package com.allthis.core.data

import com.allthis.core.data.model.Vehicle
import com.allthis.core.data.model.VehicleLog
import com.allthis.core.data.model.VehicleLogKind
import com.allthis.core.data.repository.GarageRepository
import com.allthis.core.data.repository.ShoppingRepository
import com.allthis.core.data.repository.TaskRepository
import com.allthis.core.database.dao.GarageDao
import com.allthis.core.database.dao.PlaceDao
import com.allthis.core.database.dao.ShoppingDao
import com.allthis.core.mobility.Energy
import com.allthis.core.mobility.VehicleKind
import java.time.LocalDate
import java.time.ZoneId

/**
 * Datos de EJEMPLO de la fase 5: un vehículo ficticio con su historial y una lista de la compra.
 * No se crean lugares de ejemplo (el domicilio siempre lo indica el usuario). Todo isDemo y eliminable.
 * Los precios de gasolineras y puntos de recarga NUNCA son de ejemplo: o son oficiales o no se muestran.
 */
class Phase5Demo(
    private val garage: GarageRepository,
    private val shopping: ShoppingRepository,
    private val garageDao: GarageDao,
    private val shoppingDao: ShoppingDao,
    private val placeDao: PlaceDao,
    private val tasks: TaskRepository,
) {
    suspend fun seed() {
        val today = LocalDate.now(ZoneId.systemDefault())
        if (garageDao.demoVehicleIds().isEmpty()) {
            val id = garage.saveVehicle(Vehicle(name = "Coche de ejemplo", make = "Marca Ejemplo", model = "Modelo", plate = "0000 XXX", energy = Energy.GASOLINE,
                fuelProduct = "G95E5", consumption = 6.2, tankLiters = 50.0, registeredOn = today.minusYears(5).minusMonths(2), odometerKm = 62_400,
                itvDue = today.plusDays(40), insurer = "Aseguradora Ejemplo", insuranceRenewal = today.plusDays(75), insuranceCents = 38_000, isDemo = true))
            garage.saveLog(VehicleLog(vehicleId = id, kind = VehicleLogKind.FUEL, date = today.minusDays(30), odometerKm = 61_600, quantity = 40.0, unitPriceMilli = 1_559, amountCents = 6_236, fullTank = true, placeName = "Gasolinera Ejemplo", isDemo = true), toFinance = false)
            garage.saveLog(VehicleLog(vehicleId = id, kind = VehicleLogKind.FUEL, date = today.minusDays(14), odometerKm = 62_000, quantity = 25.0, unitPriceMilli = 1_579, amountCents = 3_948, fullTank = true, placeName = "Gasolinera Ejemplo", isDemo = true), toFinance = false)
            garage.saveLog(VehicleLog(vehicleId = id, kind = VehicleLogKind.MAINTENANCE, title = "oil", date = today.minusMonths(10), odometerKm = 52_000, amountCents = 12_000, placeName = "Taller Ejemplo", isDemo = true), toFinance = false)
        }
        if (shoppingDao.all().none { it.isDemo }) shopping.addText("Leche x2, pan, plátanos, aceite de oliva, detergente", demo = true)
    }

    suspend fun removeDemo() {
        garageDao.demoVehicleIds().forEach { garage.deleteVehicle(it) }
        garageDao.deleteDemoLogs()
        shoppingDao.deleteDemo()
        placeDao.deleteDemo()
    }
}
