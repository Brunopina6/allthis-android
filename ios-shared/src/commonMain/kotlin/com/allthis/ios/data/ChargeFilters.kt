package com.allthis.ios.data

import kotlinx.serialization.Serializable

/**
 * Filtros de la recarga eléctrica, como en Android: conector, potencia mínima, solo gratis y ocultar acceso restringido.
 * Se guardan en [AppData.chargerFilter] (se recuerdan entre sesiones) y se aplican igual a la lista y al mapa.
 */
@Serializable
data class ChargerFilter(
    /** Familia de conector («Tipo 2», «CCS», «CHAdeMO», «Schuko»…); null = todos. «Tipo 2» incluye «Tipo 2 (cable)». */
    val connector: String? = null,
    /** Potencia mínima en kW (0 = cualquiera). */
    val minKw: Int = 0,
    /** Solo los puntos que OpenStreetMap marca como gratuitos. */
    val freeOnly: Boolean = false,
    /** Ocultar los privados o solo para clientes. */
    val hideRestricted: Boolean = false,
    /** Radio de búsqueda en km (2, 5, 10 o 25), como en Android; se recuerda. */
    val radiusKm: Int = 5,
    /** Ordenar por precio por kWh (primero los que publican tarifa; los demás, detrás por distancia). */
    val sortByPrice: Boolean = false,
) {
    /** Si algún filtro oculta puntos (el radio y el orden no ocultan nada). */
    val active get() = connector != null || minKw > 0 || freeOnly || hideRestricted

    /** Quita los filtros que ocultan puntos; conserva el radio y el orden. */
    fun cleared() = ChargerFilter(radiusKm = radiusKm, sortByPrice = sortByPrice)
}

/** Punto favorito (recarga o gasolinera). Se guarda con nombre y posición para enseñarlo aunque no salga en la búsqueda. */
@Serializable
data class MobilityFav(
    /** [MobilityFavs.ev] o [MobilityFavs.fuel], como en Android. */
    val kind: String,
    val id: String,
    val name: String,
    val detail: String = "",
    val lat: Double,
    val lon: Double,
    val addedAt: Long = 0,
) {
    val position get() = LatLon(lat, lon)
}

/** Lógica pura de los filtros de recarga (sin interfaz, para probarla en el ordenador). */
object ChargeFilters {
    /** Potencias mínimas que se ofrecen (las mismas que en Android). */
    val powers = listOf(0, 7, 22, 50, 100, 150)

    /** Orden de los conectores en los filtros; los demás que aparezcan en los datos van detrás. */
    private val order = listOf("Tipo 2", "CCS", "CHAdeMO", "Schuko", "Tesla", "Tipo 1")
    private const val unknown = "Sin detallar"

    /** «Tipo 2 (cable)» → «Tipo 2». */
    fun family(label: String): String = label.substringBefore(" (").trim()

    /**
     * Conectores para elegir: los que existen en [list] (sin «Sin detallar») y el elegido aunque ya no salga.
     * Sin datos todavía, los habituales.
     */
    fun connectorOptions(list: List<Charger>, selected: String?): List<String> {
        val present = list.flatMap { c -> c.connectors.map { family(it.first) } }.filter { it.isNotBlank() && it != unknown }.toSet()
        val base = if (present.isEmpty()) order.take(4).toSet() else present
        return (base + listOfNotNull(selected)).sortedWith(compareBy({ order.indexOf(it).let { i -> if (i < 0) Int.MAX_VALUE else i } }, { it }))
    }

    /** Gratuito si OpenStreetMap lo dice (fee=no) o la tarifa es «gratis»/«0». */
    fun isFree(c: Charger): Boolean =
        c.fee == false || c.priceText.trim().lowercase() in setOf("0", "free", "gratis", "gratuito", "gratuita", "yes;free")

    fun matches(c: Charger, f: ChargerFilter): Boolean =
        (f.connector == null || c.connectors.any { family(it.first) == f.connector }) &&
            (f.minKw <= 0 || (c.maxKw ?: 0.0) >= f.minKw) &&
            (!f.freeOnly || isFree(c)) &&
            (!f.hideRestricted || !c.isPrivate)

    /** Radios que se ofrecen (los de Android hasta 25 km). */
    val radii = listOf(2, 5, 10, 25)

    private val perKwh = Regex("([0-9]+(?:[.,][0-9]+)?)\\s*(?:eur|€)\\s*/\\s*kwh", RegexOption.IGNORE_CASE)

    /** Precio por kWh en milésimas de euro si la tarifa lo publica como «0,35 €/kWh» o «0.35 EUR/kWh» (como en Android); si no, null. */
    fun pricePerKwhMilli(c: Charger): Long? {
        val m = perKwh.find(c.priceText) ?: return null
        val v = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        return kotlin.math.round(v * 1000).toLong().takeIf { it in 1..5000 }
    }

    /** «0,350 €/kWh». */
    fun priceText(milli: Long): String = "${milli / 1000},${(milli % 1000).toString().padStart(3, '0')} €/kWh"

    /**
     * Lo que se enseña en la lista y en el mapa: lo que pasa los filtros, del más cercano a [from] al más lejano;
     * con [ChargerFilter.sortByPrice], primero los que publican precio por kWh, del más barato al más caro.
     */
    fun apply(list: List<Charger>, f: ChargerFilter, from: LatLon?): List<Charger> {
        val shown = list.filter { matches(it, f) }
        val dist = { c: Charger -> if (from != null) Geo.distanceMeters(from, c.position) else 0.0 }
        return if (f.sortByPrice) shown.sortedWith(compareBy<Charger> { pricePerKwhMilli(it) ?: Long.MAX_VALUE }.thenBy(dist)) else shown.sortedBy(dist)
    }

    fun powerLabel(kw: Int): String = if (kw <= 0) "Cualquier potencia" else "≥ $kw kW"

    /** Resumen de una línea: «Tipo 2 · ≥ 22 kW · solo gratis · sin acceso restringido». */
    fun summary(f: ChargerFilter): String =
        if (!f.active) "Sin filtros: todos los conectores y potencias"
        else listOfNotNull(f.connector, f.minKw.takeIf { it > 0 }?.let(::powerLabel), if (f.freeOnly) "solo gratis" else null,
            if (f.hideRestricted) "sin acceso restringido" else null).joinToString(" · ")}

/** Favoritos de recarga y gasolineras: marcar, desmarcar y la sección de arriba de la lista. */
object MobilityFavs {
    const val ev = "EV"
    const val fuel = "FUEL"

    data class Entry(val fav: MobilityFav, val distance: Double?)

    fun of(c: Charger, at: Long = 0): MobilityFav =
        MobilityFav(ev, c.id, c.title, listOfNotNull(c.operator.takeIf { it.isNotBlank() && it != c.title },
            c.maxKw?.let { "${Calc.show(it, 0)} kW" }).joinToString(" · "), c.position.lat, c.position.lon, at)

    fun of(s: FuelStation, at: Long = 0): MobilityFav =
        MobilityFav(fuel, s.id, s.name, listOf(s.address, s.locality).filter { it.isNotBlank() }.joinToString(", "), s.position.lat, s.position.lon, at)

    fun has(list: List<MobilityFav>, kind: String, id: String): Boolean = list.any { it.kind == kind && it.id == id }

    /** Quita el favorito si ya estaba; si no, lo añade. Solo toca ese punto. */
    fun toggle(list: List<MobilityFav>, f: MobilityFav): List<MobilityFav> =
        if (has(list, f.kind, f.id)) list.filterNot { it.kind == f.kind && it.id == f.id } else list + f

    /** Favoritos de un tipo, con distancia a [from] si hay ubicación (los más cercanos primero); si no, por nombre. Sin filtros. */
    fun section(list: List<MobilityFav>, kind: String, from: LatLon?): List<Entry> = list
        .filter { it.kind == kind }
        .map { Entry(it, if (from != null && it.position.valid) Geo.distanceMeters(from, it.position) else null) }
        .sortedWith(compareBy({ it.distance ?: Double.MAX_VALUE }, { it.fav.name.lowercase() }))

    /** Une los favoritos de una copia con los propios sin duplicar. */
    fun merge(mine: List<MobilityFav>, theirs: List<MobilityFav>): List<MobilityFav> =
        mine + theirs.filter { o -> !has(mine, o.kind, o.id) }
}

fun Store.setChargerFilter(f: ChargerFilter) = update { it.copy(chargerFilter = f) }

fun Store.toggleMobilityFav(f: MobilityFav) = update { d ->
    d.copy(mobilityFavs = MobilityFavs.toggle(d.mobilityFavs, if (f.addedAt == 0L) f.copy(addedAt = Store.now()) else f))
}

fun Store.setFuelOnlyFavs(on: Boolean) = update { it.copy(fuelOnlyFavs = on) }

/** Gasolineras favoritas del listado descargado, con su precio, ordenadas igual que la búsqueda (sin radio ni texto). */
fun Fuel.onlyFavs(all: List<FuelStation>, favIds: Set<String>, product: FuelProduct, center: LatLon?, sort: Fuel.Sort, at: kotlinx.datetime.LocalDateTime?) =
    search(all.filter { it.id in favIds }, product, center, Double.MAX_VALUE, "", sort, at)

/** Guarda el carburante y el radio de las gasolineras (lo que no se pasa se queda como está). */
fun Store.setFuelPrefs(product: FuelProduct? = null, radiusKm: Int? = null) = update { d ->
    d.copy(fuelProduct = product?.name ?: d.fuelProduct, fuelRadiusKm = radiusKm ?: d.fuelRadiusKm)
}
