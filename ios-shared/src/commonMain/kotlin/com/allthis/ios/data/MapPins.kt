package com.allthis.ios.data

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/** Qué representa un pin; de ello sale su color en el mapa (ver `pinColor` en la interfaz). */
enum class PinTone { CHEAP, MID, EXPENSIVE, PARKING, PLACE, ME }

/**
 * Un punto del mapa propio de AllThis.
 * [label] es lo que se lee junto al pin (el precio en las gasolineras); [radiusMeters] dibuja un círculo (radio de un lugar).
 */
data class MapPin(
    val id: String,
    val position: LatLon,
    val title: String,
    val label: String = "",
    val subtitle: String = "",
    val tone: PinTone = PinTone.PLACE,
    val radiusMeters: Int? = null,
)

/** Encuadre del mapa: centro y alto/ancho en grados (como MKCoordinateRegion). */
data class MapFrame(val center: LatLon, val latSpan: Double, val lonSpan: Double)

/** Lógica pura del mapa: convertir datos en pines y encuadrar. Sin MapKit, para poder probarla en el ordenador. */
object MapPins {
    private const val METERS_PER_DEGREE = 111_320.0
    /** Lo mínimo que se enseña alrededor de un pin suelto: unos 600 m. */
    internal const val MIN_SPAN = 0.0055

    fun tone(level: Int): PinTone = when (level) { 0 -> PinTone.CHEAP; 1 -> PinTone.MID; else -> PinTone.EXPENSIVE }

    /** Gasolineras de la búsqueda: el precio junto al pin y el color por tercios, igual que la lista. */
    fun fuel(results: List<Fuel.Result>): List<MapPin> {
        val prices = results.map { it.price }
        return results.map { r ->
            val s = r.station
            MapPin(
                id = s.id, position = s.position, title = s.name, label = Fuel.price(r.price),
                subtitle = listOfNotNull(
                    listOf(s.address, s.locality).filter { it.isNotBlank() }.joinToString(", ").ifBlank { null },
                    r.distance?.let(Geo::distanceText),
                    when (r.open) { true -> "Abierta"; false -> "Cerrada ahora"; null -> null },
                ).joinToString(" · "),
                tone = tone(Fuel.level(prices, r.price)),
            )
        }
    }

    /** Aparcamientos sin recoger que tienen posición. */
    fun parking(records: List<Rec>): List<MapPin> = records
        .filter { it.kind == "parking" && !it.done && it.lat != null && it.lon != null }
        .sortedByDescending { it.createdAt }
        .mapNotNull { r ->
            val p = LatLon(r.lat!!, r.lon!!).takeIf { it.valid } ?: return@mapNotNull null
            MapPin(r.id, p, r.title.ifBlank { "Aparcamiento" },
                subtitle = listOf(r.place, r.date?.let(Format::date).orEmpty(), r.note).filter { it.isNotBlank() }.joinToString(" · "),
                tone = PinTone.PARKING)
        }

    /** Lugares guardados con su radio de aviso. */
    fun places(places: List<Place>): List<MapPin> = places.mapNotNull { p ->
        val pos = LatLon(p.lat, p.lon).takeIf { it.valid } ?: return@mapNotNull null
        MapPin(p.id, pos, p.name,
            subtitle = listOfNotNull(if (p.onArrive) "al llegar" else null, if (p.onLeave) "al salir" else null, "radio ${p.radius} m",
                if (!p.enabled) "pausado" else null, p.note.ifBlank { null }).joinToString(" · "),
            tone = PinTone.PLACE, radiusMeters = p.radius.takeIf { it > 0 })
    }

    /**
     * Encuadre que incluye todos los pines (con sus círculos) y [me], con un margen de [padding] veces el tamaño.
     * Null si no hay nada que enseñar.
     */
    fun frame(pins: List<MapPin>, me: LatLon? = null, padding: Double = 1.3): MapFrame? {
        var minLat = Double.MAX_VALUE; var maxLat = -Double.MAX_VALUE
        var minLon = Double.MAX_VALUE; var maxLon = -Double.MAX_VALUE
        fun add(p: LatLon, radius: Int?) {
            val dLat = (radius ?: 0) / METERS_PER_DEGREE
            val dLon = (radius ?: 0) / (METERS_PER_DEGREE * max(cos(p.lat * PI / 180), 0.01))
            minLat = min(minLat, p.lat - dLat); maxLat = max(maxLat, p.lat + dLat)
            minLon = min(minLon, p.lon - dLon); maxLon = max(maxLon, p.lon + dLon)
        }
        pins.forEach { add(it.position, it.radiusMeters) }
        me?.let { add(it, null) }
        if (minLat > maxLat) return null
        val center = LatLon((minLat + maxLat) / 2, (minLon + maxLon) / 2)
        val latSpan = ((maxLat - minLat) * padding).coerceIn(MIN_SPAN, 170.0)
        val lonSpan = ((maxLon - minLon) * padding).coerceIn(MIN_SPAN, 350.0)
        return MapFrame(center, latSpan, lonSpan)
    }
}
