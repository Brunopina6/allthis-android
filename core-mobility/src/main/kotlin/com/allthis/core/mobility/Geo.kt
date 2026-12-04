package com.allthis.core.mobility

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class LatLon(val lat: Double, val lon: Double) {
    val valid get() = lat in -90.0..90.0 && lon in -180.0..180.0 && !(lat == 0.0 && lon == 0.0)
}

object Geo {
    private const val EARTH_M = 6_371_000.0

    /** Distancia en metros (fórmula del semiverseno). */
    fun distanceMeters(a: LatLon, b: LatLon): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2).let { it * it } + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).let { it * it }
        return 2 * EARTH_M * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    /** Caja aproximada que contiene el círculo (para filtrar rápido antes de calcular la distancia exacta). */
    fun boundingBox(center: LatLon, radiusMeters: Double): DoubleArray {
        val dLat = Math.toDegrees(radiusMeters / EARTH_M)
        val dLon = Math.toDegrees(radiusMeters / (EARTH_M * cos(Math.toRadians(center.lat)).coerceAtLeast(0.01)))
        return doubleArrayOf(center.lat - dLat, center.lon - dLon, center.lat + dLat, center.lon + dLon)
    }

    fun inBox(p: LatLon, box: DoubleArray) = p.lat in box[0]..box[2] && p.lon in box[1]..box[3]

    fun formatDistance(meters: Double): String = when {
        meters < 1000 -> "${(meters / 10).roundToInt() * 10} m"
        meters < 10_000 -> String.format(java.util.Locale.forLanguageTag("es-ES"), "%.1f km", meters / 1000)
        else -> "${(meters / 1000).roundToInt()} km"
    }
}
