package com.allthis.ios.data

/**
 * En el ordenador (pruebas): doble determinista, sin red. Por defecto no encuentra nada; las pruebas fijan [answer] y miran
 * [calls] para comprobar que no se pregunta dos veces.
 */
actual object ReverseGeocoder {
    var answer: (Double, Double) -> GeoPlace? = { _, _ -> null }
    var calls = 0

    actual fun lookup(lat: Double, lon: Double, onResult: (GeoPlace?) -> Unit) {
        calls++
        onResult(answer(lat, lon))
    }
}
