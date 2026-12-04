package com.allthis.core.mobility

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/** Calculadoras de combustible y recarga. Resultados aproximados: dependen de los datos que introduce el usuario. */
object TripMath {
    /** Coste de un trayecto: km × consumo (L o kWh / 100 km) × precio (milésimas €/unidad) → céntimos. */
    fun tripCostCents(distanceKm: Double, consumptionPer100: Double, priceMilli: Long): Long =
        (distanceKm * consumptionPer100 / 100.0 * priceMilli / 10.0).roundToLong()

    fun energyNeeded(distanceKm: Double, consumptionPer100: Double) = distanceKm * consumptionPer100 / 100.0

    /** Cuánto cuesta llenar desde el nivel actual (0..1). */
    fun fillCostCents(tankLiters: Double, currentLevel: Double, priceMilli: Long): Long =
        (tankLiters * (1 - currentLevel.coerceIn(0.0, 1.0)) * priceMilli / 10.0).roundToLong()

    /**
     * ¿Compensa ir a una gasolinera más barata pero más lejos? Ahorro al repostar [liters] menos el combustible
     * gastado en el desvío (ida y vuelta adicional), en céntimos. Positivo = compensa.
     */
    fun detourSavingCents(liters: Double, nearPriceMilli: Long, farPriceMilli: Long, extraKmRoundTrip: Double, consumptionPer100: Double): Long {
        val saving = liters * (nearPriceMilli - farPriceMilli) / 10.0
        val detourCost = extraKmRoundTrip * consumptionPer100 / 100.0 * farPriceMilli / 10.0
        return (saving - detourCost).roundToLong()
    }

    data class Charge(val kwh: Double, val costCents: Long?, val minutes: Int?)

    /**
     * Recarga de [fromPct] a [toPct] de una batería de [batteryKwh]. Se suma un 10 % de pérdidas.
     * Tiempo: con la potencia menor entre cargador y coche; por encima del 80 % la carga rápida se ralentiza (×2).
     */
    fun charge(batteryKwh: Double, fromPct: Int, toPct: Int, pricePerKwhMilli: Long?, chargerKw: Double?, carMaxKw: Double?): Charge {
        val from = fromPct.coerceIn(0, 100); val to = toPct.coerceIn(0, 100)
        if (to <= from || batteryKwh <= 0) return Charge(0.0, pricePerKwhMilli?.let { 0L }, 0)
        val stored = batteryKwh * (to - from) / 100.0
        val drawn = stored * 1.10
        val power = listOfNotNull(chargerKw, carMaxKw).minOrNull()
        val minutes = power?.takeIf { it > 0 }?.let { p ->
            val upTo80 = max(0.0, min(to, 80) - from.toDouble()) * batteryKwh / 100.0 * 1.10
            val above80 = drawn - upTo80
            val slow = if (p >= 22) 2.0 else 1.0
            ceil((upTo80 / p + above80 / p * slow) * 60).toInt()
        }
        return Charge(drawn, pricePerKwhMilli?.let { (drawn * it / 10.0).roundToLong() }, minutes)
    }

    /** Coste por 100 km de un coche eléctrico frente a uno de combustión (para comparar). */
    fun per100Cents(consumptionPer100: Double, priceMilli: Long): Long = (consumptionPer100 * priceMilli / 10.0).roundToLong()
}
