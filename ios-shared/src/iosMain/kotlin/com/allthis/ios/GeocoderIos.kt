package com.allthis.ios.data

import platform.CoreLocation.CLGeocoder
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLPlacemark

/** Geocodificación inversa con `CLGeocoder` de Apple (gratis; necesita red). La respuesta llega en el hilo principal. */
actual object ReverseGeocoder {
    // Se guarda mientras responde: si se libera antes, iOS cancela la petición.
    private val pending = mutableSetOf<CLGeocoder>()

    actual fun lookup(lat: Double, lon: Double, onResult: (GeoPlace?) -> Unit) {
        val g = CLGeocoder()
        pending += g
        g.reverseGeocodeLocation(CLLocation(latitude = lat, longitude = lon)) { marks, error ->
            pending -= g
            val p = if (error != null) null else marks?.firstOrNull() as? CLPlacemark
            onResult(p?.let { GeoPlace(it.thoroughfare, it.subThoroughfare, it.locality, it.name) })
        }
    }
}
