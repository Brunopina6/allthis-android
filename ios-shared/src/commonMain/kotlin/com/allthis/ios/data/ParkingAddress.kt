package com.allthis.ios.data

/**
 * Dirección aproximada de un punto (geocodificación inversa). En el iPhone, `CLGeocoder` de Apple (gratis, necesita red; Apple
 * limita las peticiones, por eso se pide una sola vez por aparcamiento y sesión). En el ordenador, un doble para las pruebas.
 */
expect object ReverseGeocoder {
    /** [onResult] llega en el hilo principal con calle y número, localidad (o null si no hay o falla). */
    fun lookup(lat: Double, lon: Double, onResult: (GeoPlace?) -> Unit)
}

/** Partes de la dirección, como las lee `Addresses.lookup` de Android. */
data class GeoPlace(val street: String? = null, val number: String? = null, val locality: String? = null, val line: String? = null)

/**
 * Dirección del aparcamiento, como `CarLogViewModel.fillAddress` de Android: se busca una vez al ver el aparcamiento actual si
 * tiene posición y aún no tiene dirección, y se guarda en `Rec.extra["address"]` (la que llega de Android también va ahí).
 */
object ParkingAddress {
    internal const val KEY = "address"
    private val tried = mutableSetOf<String>()

    fun of(r: Rec): String = r.extra[KEY].orEmpty()

    /** «Calle Mayor 3, Vitoria-Gasteiz», como Android; si no hay calle ni localidad, la línea completa. */
    fun format(p: GeoPlace): String {
        val street = listOfNotNull(p.street?.trim()?.ifBlank { null }, p.number?.trim()?.ifBlank { null }).joinToString(" ")
        return listOf(street, p.locality?.trim().orEmpty()).filter { it.isNotBlank() }.joinToString(", ")
            .ifBlank { p.line?.trim().orEmpty() }.take(200)
    }

    /** Si hay que buscar la dirección de [r] (y apunta que ya se ha intentado en esta sesión). */
    internal fun shouldLookup(r: Rec): Boolean =
        r.kind == "parking" && r.lat != null && r.lon != null && of(r).isBlank() && tried.add(r.id)

    /** Pruebas: olvida lo intentado. */
    internal fun resetTried() = tried.clear()
}

/** Guarda la dirección encontrada (sin tocar el título ni la nota que haya escrito la persona). */
fun Store.setParkingAddress(id: String, address: String) {
    val clean = address.trim().take(200).ifBlank { return }
    val r = data.value.records.firstOrNull { it.id == id && it.kind == "parking" } ?: return
    if (ParkingAddress.of(r) == clean) return
    saveRec(r.copy(extra = r.extra + (ParkingAddress.KEY to clean)))
}

/** Busca y guarda la dirección del aparcamiento [r] si hace falta. */
fun Store.fillParkingAddress(r: Rec) {
    if (!ParkingAddress.shouldLookup(r)) return
    ReverseGeocoder.lookup(r.lat ?: return, r.lon ?: return) { place ->
        place?.let { ParkingAddress.format(it) }?.takeIf { it.isNotBlank() }?.let { setParkingAddress(r.id, it) }
    }
}
