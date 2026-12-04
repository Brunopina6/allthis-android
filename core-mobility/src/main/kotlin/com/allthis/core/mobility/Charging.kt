package com.allthis.core.mobility

import java.io.Reader
import java.util.Locale

/** Conector de un punto de recarga con su potencia (si OpenStreetMap la indica). */
data class Connector(val type: String, val label: String, val count: Int?, val powerKw: Double?)

data class ChargingPoint(
    val id: String,
    val name: String,
    val operator: String,
    val position: LatLon,
    val connectors: List<Connector>,
    /** Texto de tarifa tal como aparece en OpenStreetMap («0,39 EUR/kWh»…); vacío si no se sabe. */
    val priceText: String,
    /** Precio por kWh en milésimas de euro, solo si la etiqueta lo dice claramente. */
    val pricePerKwhMilli: Long?,
    val fee: Boolean?,
    val openingHours: String,
    val access: String,
    val capacity: Int?,
) {
    val maxPowerKw: Double? get() = connectors.mapNotNull { it.powerKw }.maxOrNull()
    val displayName get() = name.ifBlank { operator.ifBlank { "Punto de recarga" } }
    val isPrivate get() = access in setOf("private", "customers", "no")
    val fast get() = (maxPowerKw ?: 0.0) >= 50.0
}

/**
 * Puntos de recarga de OpenStreetMap mediante la API Overpass (gratuita, sin clave, uso moderado).
 * La potencia y el precio solo se muestran cuando las etiquetas de OSM los incluyen; si no, «sin dato».
 */
object Overpass {
    const val URL = "https://overpass-api.de/api/interpreter"

    /** Servidores públicos equivalentes, por orden de preferencia. */
    val SERVERS = listOf(URL, "https://overpass.private.coffee/api/interpreter", "https://overpass.kumi.systems/api/interpreter")

    fun chargersQuery(center: LatLon, radiusMeters: Int): String =
        "[out:json][timeout:25];nwr[\"amenity\"=\"charging_station\"](around:${radiusMeters.coerceIn(500, 50_000)},${fmt(center.lat)},${fmt(center.lon)});out center tags 400;"

    private fun fmt(d: Double) = String.format(Locale.US, "%.5f", d)

    private val connectorNames = linkedMapOf(
        "type2_combo" to "CCS (Combo 2)", "chademo" to "CHAdeMO", "type2" to "Tipo 2", "type2_cable" to "Tipo 2 (cable)",
        "tesla_supercharger" to "Tesla Supercharger", "tesla_supercharger_ccs" to "Tesla (CCS)", "type1" to "Tipo 1", "type1_combo" to "CCS (Combo 1)",
        "schuko" to "Schuko", "cee_blue" to "CEE azul", "cee_red_16a" to "CEE rojo 16 A", "cee_red_32a" to "CEE rojo 32 A", "type3c" to "Tipo 3C",
    )

    fun parse(reader: Reader): List<ChargingPoint> {
        val j = JsonCursor(reader)
        val out = ArrayList<ChargingPoint>()
        var remark = ""
        j.beginObject()
        while (j.hasNext()) {
            when (j.nextName()) {
                "elements" -> {
                    j.beginArray()
                    while (j.hasNext()) element(j)?.let(out::add)
                    j.endArray()
                }
                "remark" -> remark = j.nextString()
                else -> j.skipValue()
            }
        }
        j.endObject()
        // Un servidor saturado responde 200 con la lista vacía y el error en «remark»: no es «no hay puntos».
        if (out.isEmpty() && remark.contains("error", ignoreCase = true)) throw java.io.IOException("Overpass: ${remark.take(80)}")
        return out
    }

    private fun element(j: JsonCursor): ChargingPoint? {
        var type = ""; var id = ""; var lat: Double? = null; var lon: Double? = null
        var tags: Map<String, String> = emptyMap()
        j.beginObject()
        while (j.hasNext()) {
            when (j.nextName()) {
                "type" -> type = j.nextString()
                "id" -> id = j.nextString()
                "lat" -> lat = j.nextDoubleOrNull()
                "lon" -> lon = j.nextDoubleOrNull()
                "center" -> { val c = j.nextFlatObject(); lat = c["lat"]?.toDoubleOrNull(); lon = c["lon"]?.toDoubleOrNull() }
                "tags" -> tags = j.nextFlatObject()
                else -> j.skipValue()
            }
        }
        j.endObject()
        val p = LatLon(lat ?: return null, lon ?: return null).takeIf { it.valid } ?: return null
        return fromTags("$type/$id", p, tags)
    }

    fun fromTags(id: String, position: LatLon, tags: Map<String, String>): ChargingPoint {
        val connectors = connectorNames.mapNotNull { (key, label) ->
            val count = tags["socket:$key"] ?: return@mapNotNull null
            if (count == "no" || count == "0") return@mapNotNull null
            Connector(key, label, count.toIntOrNull(), powerKw(tags["socket:$key:output"]))
        }.ifEmpty {
            // Sin detalle por conector: potencia general si existe.
            listOfNotNull(powerKw(tags["charging_station:output"] ?: tags["maxpower"])?.let { Connector("unknown", "Conector sin detallar", null, it) })
        }
        val charge = tags["charge"] ?: tags["charge:conditional"] ?: ""
        return ChargingPoint(
            id = id,
            name = tags["name"].orEmpty(),
            operator = tags["operator"] ?: tags["network"] ?: tags["brand"] ?: "",
            position = position,
            connectors = connectors,
            priceText = charge,
            pricePerKwhMilli = pricePerKwh(charge),
            fee = when (tags["fee"]) { "yes" -> true; "no" -> false; else -> null },
            openingHours = tags["opening_hours"].orEmpty(),
            access = tags["access"].orEmpty(),
            capacity = tags["capacity"]?.toIntOrNull(),
        )
    }

    /** «150 kW», «22 kw», «7,4 kW», «11000 W», «50» → kW. */
    fun powerKw(s: String?): Double? {
        if (s.isNullOrBlank()) return null
        val first = s.split(';').first().trim().lowercase()
        val m = Regex("([0-9]+(?:[.,][0-9]+)?)\\s*(kw|w|kva)?").find(first) ?: return null
        val v = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val kw = if (m.groupValues[2] == "w") v / 1000 else v
        return kw.takeIf { it > 0 && it <= 1000 }
    }

    /** Solo el componente por kWh: «0.39 EUR/kWh», «0,49 €/kWh; 0,10 €/min» → 390 / 490. Si no aparece «kWh», null. */
    fun pricePerKwh(s: String): Long? {
        val m = Regex("([0-9]+(?:[.,][0-9]+)?)\\s*(?:eur|€)\\s*/\\s*kwh", RegexOption.IGNORE_CASE).find(s) ?: return null
        val v = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        return Math.round(v * 1000).takeIf { it in 1..5000 }
    }
}

data class ChargerQuery(val center: LatLon, val radiusKm: Double = 10.0, val minPowerKw: Double? = null, val connector: String? = null, val includePrivate: Boolean = false, val maxPriceMilli: Long? = null)
data class ChargerResult(val point: ChargingPoint, val distanceMeters: Double)

object ChargerSearch {
    fun search(points: List<ChargingPoint>, q: ChargerQuery, sortByPrice: Boolean = false): List<ChargerResult> {
        val r = points.asSequence()
            .filter { q.includePrivate || !it.isPrivate }
            .filter { q.minPowerKw == null || (it.maxPowerKw ?: 0.0) >= q.minPowerKw }
            .filter { q.connector == null || it.connectors.any { c -> c.type == q.connector } }
            .filter { q.maxPriceMilli == null || (it.pricePerKwhMilli != null && it.pricePerKwhMilli <= q.maxPriceMilli) }
            .map { ChargerResult(it, Geo.distanceMeters(q.center, it.position)) }
            .filter { it.distanceMeters <= q.radiusKm * 1000 }
            .toList()
        return if (sortByPrice) r.sortedWith(compareBy({ it.point.pricePerKwhMilli ?: Long.MAX_VALUE }, { it.distanceMeters })) else r.sortedBy { it.distanceMeters }
    }
}
