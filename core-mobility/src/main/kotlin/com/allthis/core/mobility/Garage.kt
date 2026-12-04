package com.allthis.core.mobility

import java.time.LocalDate
import java.time.Period
import kotlin.math.roundToLong

enum class VehicleKind(val label: String) { CAR("Turismo"), MOTORBIKE("Moto"), VAN("Furgoneta (< 3,5 t)"), OTHER("Otro") }

enum class Energy(val label: String, val electric: Boolean, val combustion: Boolean) {
    GASOLINE("Gasolina", false, true), DIESEL("Diésel", false, true), LPG("GLP", false, true),
    HYBRID("Híbrido", false, true), PHEV("Híbrido enchufable", true, true), ELECTRIC("Eléctrico", true, false);
    companion object { fun of(s: String?) = entries.firstOrNull { it.name == s } ?: GASOLINE }
}

/**
 * Periodicidad de la ITV en España para vehículos particulares (RD 920/2017, anexo I). Es una ESTIMACIÓN:
 * la fecha que manda es la de la tarjeta ITV / pegatina. Furgonetas: uso privado; servicios públicos no cubiertos.
 */
object ItvRules {
    fun next(kind: VehicleKind, registeredOn: LocalDate, lastInspection: LocalDate?, today: LocalDate): LocalDate? {
        if (kind == VehicleKind.OTHER) return null
        var due = when (kind) {
            VehicleKind.CAR, VehicleKind.MOTORBIKE -> registeredOn.plusYears(4)
            VehicleKind.VAN -> registeredOn.plusYears(2)
            VehicleKind.OTHER -> return null
        }
        if (lastInspection != null && !lastInspection.isBefore(due.minusMonths(1))) {
            due = lastInspection.plus(interval(kind, Period.between(registeredOn, lastInspection).years))
        }
        // Si la fecha calculada ya pasó sin registrar inspección, se muestra igualmente (vencida): no se adelanta sola.
        return due
    }

    fun interval(kind: VehicleKind, ageYears: Int): Period = when (kind) {
        VehicleKind.CAR -> if (ageYears < 10) Period.ofYears(2) else Period.ofYears(1)
        VehicleKind.MOTORBIKE -> Period.ofYears(2)
        VehicleKind.VAN -> when { ageYears < 6 -> Period.ofYears(2); ageYears < 10 -> Period.ofYears(1); else -> Period.ofMonths(6) }
        VehicleKind.OTHER -> Period.ofYears(1)
    }
}

/** Mantenimientos habituales con intervalos ORIENTATIVOS (el manual del fabricante manda). */
data class MaintenanceType(val key: String, val label: String, val everyKm: Int?, val everyMonths: Int?, val forEnergy: Set<Energy>)

object Maintenance {
    private val combustion = Energy.entries.filter { it.combustion }.toSet()
    private val all = Energy.entries.toSet()
    val types = listOf(
        MaintenanceType("oil", "Aceite y filtro", 15_000, 12, combustion),
        MaintenanceType("air_filter", "Filtro de aire", 30_000, 24, combustion),
        MaintenanceType("cabin_filter", "Filtro de habitáculo", 15_000, 12, all),
        MaintenanceType("brakes", "Frenos (revisión)", 20_000, 12, all),
        MaintenanceType("brake_fluid", "Líquido de frenos", null, 24, all),
        MaintenanceType("tyres", "Neumáticos", 40_000, null, all),
        MaintenanceType("timing_belt", "Correa de distribución", 120_000, 72, combustion),
        MaintenanceType("coolant", "Anticongelante", null, 48, all),
        MaintenanceType("battery_12v", "Batería 12 V", null, 48, all),
        MaintenanceType("wipers", "Escobillas", null, 12, all),
        MaintenanceType("custom", "Otro", null, null, all),
    )

    fun of(key: String?) = types.firstOrNull { it.key == key }

    data class Due(val date: LocalDate?, val km: Int?)

    /** Próximo vencimiento: lo primero que ocurra (km o tiempo). */
    fun nextDue(type: MaintenanceType, doneOn: LocalDate, doneKm: Int?): Due =
        Due(type.everyMonths?.let { doneOn.plusMonths(it.toLong()) }, if (doneKm != null && type.everyKm != null) doneKm + type.everyKm else null)

    /** Estado: vencido, pronto (30 días o 1000 km) o al día. */
    fun status(due: Due, today: LocalDate, odometerKm: Int?): DueStatus {
        val byDate = due.date?.let { if (it.isBefore(today)) DueStatus.OVERDUE else if (!it.isAfter(today.plusDays(30))) DueStatus.SOON else DueStatus.OK }
        val byKm = if (due.km != null && odometerKm != null) { if (odometerKm >= due.km) DueStatus.OVERDUE else if (odometerKm >= due.km - 1000) DueStatus.SOON else DueStatus.OK } else null
        return listOfNotNull(byDate, byKm).minByOrNull { it.ordinal } ?: DueStatus.UNKNOWN
    }
}

enum class DueStatus(val label: String) { OVERDUE("Vencido"), SOON("Pronto"), OK("Al día"), UNKNOWN("Sin datos") }

/** Repostaje o recarga registrado (entrada para los cálculos de consumo). */
data class FillUp(val date: LocalDate, val odometerKm: Int?, val quantity: Double, val amountCents: Long?, val full: Boolean)

data class Economy(val per100: Double?, val costPerKmCents: Double?, val distanceKm: Int?, val totalCents: Long, val count: Int)

object FuelEconomy {
    /**
     * Consumo real por el método «lleno a lleno»: entre dos repostajes completos, litros (o kWh) puestos / km recorridos.
     * Sin dos llenados con kilómetros no se calcula (null), no se estima.
     */
    fun compute(fills: List<FillUp>): Economy {
        val sorted = fills.filter { it.quantity > 0 }.sortedWith(compareBy({ it.date }, { it.odometerKm ?: 0 }))
        val total = sorted.sumOf { it.amountCents ?: 0 }
        val fulls = sorted.withIndex().filter { it.value.full && it.value.odometerKm != null }
        if (fulls.size < 2) return Economy(null, null, null, total, sorted.size)
        val first = fulls.first(); val last = fulls.last()
        val km = last.value.odometerKm!! - first.value.odometerKm!!
        if (km <= 0) return Economy(null, null, null, total, sorted.size)
        val between = sorted.subList(first.index + 1, last.index + 1)
        val qty = between.sumOf { it.quantity }
        val cost = between.sumOf { it.amountCents ?: 0 }
        return Economy(qty / km * 100, if (cost > 0) cost.toDouble() / km else null, km, total, sorted.size)
    }

    /** Gasto medio mensual de los últimos 12 meses. */
    fun monthlyAverageCents(fills: List<FillUp>, today: LocalDate): Long {
        val from = today.minusMonths(12)
        val list = fills.filter { it.date.isAfter(from) }
        if (list.isEmpty()) return 0
        val months = (Period.between(list.minOf { it.date }, today).toTotalMonths() + 1).coerceIn(1, 12)
        return (list.sumOf { it.amountCents ?: 0 }.toDouble() / months).roundToLong()
    }
}
