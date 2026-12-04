package com.allthis.core.mobility

import com.allthis.core.common.text.TextNormalizer
import java.io.Reader
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Productos del listado oficial del Ministerio (Geoportal de Gasolineras). El servicio publica cada precio en un campo
 * «Precio …»; los que no están en esta lista se conservan con su nombre original para no perder información si el
 * Ministerio añade productos nuevos.
 */
enum class FuelProduct(val label: String, val short: String, val field: String, val energy: Set<String>) {
    G95E5("Gasolina 95 E5", "95", "Precio Gasolina 95 E5", setOf("GASOLINE", "HYBRID", "PHEV")),
    G95E10("Gasolina 95 E10", "95 E10", "Precio Gasolina 95 E10", setOf("GASOLINE", "HYBRID", "PHEV")),
    G95PREMIUM("Gasolina 95 Premium", "95+", "Precio Gasolina 95 E5 Premium", setOf("GASOLINE", "HYBRID", "PHEV")),
    G98E5("Gasolina 98 E5", "98", "Precio Gasolina 98 E5", setOf("GASOLINE", "HYBRID", "PHEV")),
    G98E10("Gasolina 98 E10", "98 E10", "Precio Gasolina 98 E10", setOf("GASOLINE", "HYBRID", "PHEV")),
    DIESEL("Gasóleo A", "Diésel", "Precio Gasoleo A", setOf("DIESEL")),
    DIESEL_PREMIUM("Gasóleo Premium", "Diésel+", "Precio Gasoleo Premium", setOf("DIESEL")),
    DIESEL_B("Gasóleo B (agrícola)", "Gasóleo B", "Precio Gasoleo B", emptySet()),
    RENEWABLE_DIESEL("Diésel renovable", "HVO", "Precio Diésel Renovable", setOf("DIESEL")),
    LPG("Autogás (GLP)", "GLP", "Precio Gases licuados del petróleo", setOf("LPG")),
    CNG("Gas natural comprimido", "GNC", "Precio Gas Natural Comprimido", emptySet()),
    LNG("Gas natural licuado", "GNL", "Precio Gas Natural Licuado", emptySet()),
    HYDROGEN("Hidrógeno", "H2", "Precio Hidrogeno", emptySet()),
    ADBLUE("AdBlue", "AdBlue", "Precio Adblue", emptySet()),
    ;

    companion object {
        private val byField = entries.associateBy { TextNormalizer.normalize(it.field) }
        fun ofField(field: String): FuelProduct? = byField[TextNormalizer.normalize(field)]
        fun of(key: String?): FuelProduct? = entries.firstOrNull { it.name == key }
        /** Producto habitual para un tipo de energía del garaje. */
        fun defaultFor(energy: String): FuelProduct? = when (energy) {
            "DIESEL" -> DIESEL
            "LPG" -> LPG
            "ELECTRIC" -> null
            else -> G95E5
        }
    }
}

data class FuelStation(
    val id: String,
    val brand: String,
    val address: String,
    val locality: String,
    val municipality: String,
    val province: String,
    val postalCode: String,
    val position: LatLon,
    val schedule: String,
    /** Precio por litro (o kg) en milésimas de euro, por clave de producto ([FuelProduct.name] o el campo original). */
    val prices: Map<String, Long>,
    /** «P» venta al público; «R» restringida a socios/cooperativistas. */
    val saleType: String = "P",
) {
    val displayName get() = brand.ifBlank { "Gasolinera" }.trim()
    val publicSale get() = saleType != "R"
    fun price(p: FuelProduct): Long? = prices[p.name]
}

data class FuelSnapshot(val dateText: String, val stations: List<FuelStation>, val ok: Boolean)

/**
 * Lector del servicio REST «PreciosCarburantes/EstacionesTerrestres» del Ministerio para la Transición Ecológica.
 * Formato documentado: números con coma decimal («1,549»), coordenadas en «Latitud» y «Longitud (WGS84)».
 * Tolerante: ignora campos desconocidos y estaciones sin coordenadas válidas.
 */
object MineturParser {
    /** Dirección actual del servicio (verificada con una descarga real el 4-12-2026: 11 576 estaciones). */
    const val URL_ALL = "https://energia.serviciosmin.gob.es/ServiciosRestCarburantes/PreciosCarburantes/EstacionesTerrestres/"

    /** Dirección antigua: el 4-12-2026 respondía 503. Se mantiene solo como respaldo. */
    const val URL_ALL_OLD = "https://sedeaplicaciones.minetur.gob.es/ServiciosRESTCarburantes/PreciosCarburantes/EstacionesTerrestres/"

    /** Direcciones por orden de preferencia: si una falla se prueba la siguiente. */
    val URLS = listOf(URL_ALL, URL_ALL_OLD)

    fun parse(reader: Reader): FuelSnapshot {
        val j = JsonCursor(reader)
        var date = ""
        var ok = true
        val out = ArrayList<FuelStation>(12_000)
        j.beginObject()
        while (j.hasNext()) {
            when (j.nextName()) {
                "Fecha" -> date = j.nextString()
                "ResultadoConsulta" -> ok = j.nextString().trim().equals("OK", ignoreCase = true)
                "ListaEESSPrecio" -> {
                    j.beginArray()
                    while (j.hasNext()) station(j.nextFlatObject())?.let(out::add)
                    j.endArray()
                }
                else -> j.skipValue()
            }
        }
        j.endObject()
        return FuelSnapshot(date, out, ok)
    }

    fun station(m: Map<String, String>): FuelStation? {
        fun f(vararg keys: String) = keys.firstNotNullOfOrNull { k -> m[k]?.takeIf { it.isNotBlank() } }?.trim().orEmpty()
        val lat = number(f("Latitud")) ?: return null
        val lon = number(f("Longitud (WGS84)", "Longitud")) ?: return null
        val pos = LatLon(lat, lon).takeIf { it.valid } ?: return null
        val prices = LinkedHashMap<String, Long>()
        for ((k, v) in m) {
            if (!k.startsWith("Precio ")) continue
            val milli = priceMilli(v) ?: continue
            prices[FuelProduct.ofField(k)?.name ?: k.removePrefix("Precio ").trim()] = milli
        }
        return FuelStation(
            id = f("IDEESS").ifBlank { return null },
            brand = f("Rótulo", "Rotulo"),
            address = f("Dirección", "Direccion"),
            locality = f("Localidad"),
            municipality = f("Municipio"),
            province = f("Provincia"),
            postalCode = f("C.P."),
            position = pos,
            schedule = f("Horario"),
            prices = prices,
            saleType = f("Tipo Venta").ifBlank { "P" },
        )
    }

    fun number(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()

    /** «1,549» → 1549 milésimas de euro. Precios absurdos (0 o > 10 €) se descartan. */
    fun priceMilli(s: String): Long? {
        val d = number(s) ?: return null
        if (d <= 0.0 || d > 10.0) return null
        return Math.round(d * 1000)
    }
}

enum class StationSort(val label: String) { PRICE("Más barata"), DISTANCE("Más cerca"), BALANCED("Equilibrado") }

/** Nivel de precio de una gasolinera frente a las demás del resultado: verde barata, amarillo media, rojo cara. */
enum class PriceLevel { CHEAP, MEDIUM, EXPENSIVE }

object PriceLevels {
    /**
     * Reparte los precios en tercios por posición (no por rango, para que un precio extremo no deje a casi todas en
     * el mismo color). Precios iguales reciben siempre el mismo nivel; si todos cuestan lo mismo, todas son baratas.
     */
    fun of(prices: List<Long>): Map<Long, PriceLevel> {
        val distinct = prices.toSortedSet().toList()
        if (distinct.size <= 1) return distinct.associateWith { PriceLevel.CHEAP }
        val sorted = prices.sorted()
        val n = sorted.size
        return distinct.associateWith { p ->
            // Posición media de ese precio en la lista ordenada (0 = más barata, 1 = más cara).
            val first = sorted.indexOf(p); val last = sorted.lastIndexOf(p)
            val pos = (first + last) / 2.0 / (n - 1)
            when { pos < 1.0 / 3 -> PriceLevel.CHEAP; pos < 2.0 / 3 -> PriceLevel.MEDIUM; else -> PriceLevel.EXPENSIVE }
        }
    }
}

data class StationQuery(
    val center: LatLon,
    val radiusKm: Double = 10.0,
    val product: FuelProduct = FuelProduct.G95E5,
    val maxPriceMilli: Long? = null,
    val sort: StationSort = StationSort.BALANCED,
    val includeRestricted: Boolean = false,
    val brand: String? = null,
    val openAt: LocalDateTime? = null,
    val limit: Int = 60,
)

data class StationResult(val station: FuelStation, val distanceMeters: Double, val priceMilli: Long, val open: Boolean?)

object FuelSearch {
    /** Filtra por distancia, producto, precio máximo, marca y horario; ordena según [StationQuery.sort]. */
    fun search(stations: List<FuelStation>, q: StationQuery): List<StationResult> {
        val radiusM = q.radiusKm * 1000
        val box = Geo.boundingBox(q.center, radiusM)
        val brand = q.brand?.let(TextNormalizer::normalize)?.takeIf { it.isNotBlank() }
        val found = stations.asSequence()
            .filter { Geo.inBox(it.position, box) }
            .filter { q.includeRestricted || it.publicSale }
            .filter { brand == null || TextNormalizer.normalize(it.brand).contains(brand) }
            .mapNotNull { s ->
                val price = s.price(q.product) ?: return@mapNotNull null
                if (q.maxPriceMilli != null && price > q.maxPriceMilli) return@mapNotNull null
                val d = Geo.distanceMeters(q.center, s.position)
                if (d > radiusM) return@mapNotNull null
                StationResult(s, d, price, q.openAt?.let { Schedule.isOpen(s.schedule, it) })
            }
            .filter { q.openAt == null || it.open != false }
            .toList()
        val sorted = when (q.sort) {
            StationSort.DISTANCE -> found.sortedBy { it.distanceMeters }
            StationSort.PRICE -> found.sortedWith(compareBy({ it.priceMilli }, { it.distanceMeters }))
            StationSort.BALANCED -> {
                // Precio más el coste aproximado de ir y volver (7 L/100 km al precio de la propia estación).
                found.sortedBy { it.priceMilli * 40 + it.distanceMeters / 1000 * 2 * 0.07 * it.priceMilli }
            }
        }
        return sorted.take(q.limit)
    }

    /** Estadística del entorno: precio mínimo, medio y máximo del producto. */
    fun stats(results: List<StationResult>): Triple<Long, Long, Long>? {
        if (results.isEmpty()) return null
        val p = results.map { it.priceMilli }
        return Triple(p.min(), p.average().toLong(), p.max())
    }

    fun brands(stations: List<FuelStation>): List<String> = stations.map { it.displayName }.groupingBy { it }.eachCount()
        .entries.sortedByDescending { it.value }.map { it.key }
}

/**
 * Horarios del listado oficial: «L-D: 24H», «L-V: 06:00-22:00; S: 07:00-15:00», «L-S: 07:00-14:00 y 16:00-21:00».
 * Si el texto no se entiende se devuelve null (desconocido), nunca se inventa.
 */
object Schedule {
    private val days = mapOf('L' to DayOfWeek.MONDAY, 'M' to DayOfWeek.TUESDAY, 'X' to DayOfWeek.WEDNESDAY, 'J' to DayOfWeek.THURSDAY, 'V' to DayOfWeek.FRIDAY, 'S' to DayOfWeek.SATURDAY, 'D' to DayOfWeek.SUNDAY)
    private val order = listOf('L', 'M', 'X', 'J', 'V', 'S', 'D')
    private val range = Regex("(\\d{1,2}):(\\d{2})\\s*-\\s*(\\d{1,2}):(\\d{2})")

    fun isOpen(text: String, at: LocalDateTime): Boolean? {
        val t = text.uppercase().trim()
        if (t.isBlank()) return null
        var understood = false
        for (part in t.split(';')) {
            val idx = part.indexOf(':')
            if (idx <= 0) continue
            val dayPart = part.substring(0, idx).trim()
            val hours = part.substring(idx + 1).trim()
            val ds = daysOf(dayPart) ?: continue
            understood = true
            if (at.dayOfWeek !in ds) continue
            if (hours.contains("24H")) return true
            val now = at.toLocalTime()
            for (m in range.findAll(hours)) {
                val (h1, m1, h2, m2) = m.destructured
                val from = LocalTime.of(h1.toInt().coerceIn(0, 23), m1.toInt().coerceIn(0, 59))
                val to = if (h2.toInt() >= 24) LocalTime.MAX else LocalTime.of(h2.toInt(), m2.toInt().coerceIn(0, 59))
                if (from <= to) { if (now >= from && now < to) return true }
                else if (now >= from || now < to) return true // cruza la medianoche
            }
        }
        return if (understood) false else null
    }

    private fun daysOf(s: String): Set<DayOfWeek>? {
        val clean = s.replace(" ", "")
        val out = mutableSetOf<DayOfWeek>()
        for (seg in clean.split(',')) {
            if (seg.length == 3 && seg[1] == '-') {
                val a = order.indexOf(seg[0]); val b = order.indexOf(seg[2])
                if (a < 0 || b < 0) return null
                var i = a
                while (true) { out += days.getValue(order[i]); if (i == b) break; i = (i + 1) % 7 }
            } else if (seg.length == 1 && seg[0] in days) out += days.getValue(seg[0])
            else return null
        }
        return out.ifEmpty { null }
    }
}
