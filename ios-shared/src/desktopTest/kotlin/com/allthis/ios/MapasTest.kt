package com.allthis.ios

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.data.Fuel
import com.allthis.ios.data.FuelProduct
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Links
import com.allthis.ios.data.Location
import com.allthis.ios.data.MapPin
import com.allthis.ios.data.MapPins
import com.allthis.ios.data.Net
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.PinTone
import com.allthis.ios.data.Place
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.ui.MapDesktop
import com.allthis.ios.ui.MobilityCache
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Mapa propio (MapKit en el iPhone; aquí, el doble con la lista de pines): pines, encuadre, colores y tarjeta con «Cómo llegar». */
class MapasTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-mapas").toFile().path)
        Net.fake = null; Location.fake = null; Links.opened = null; Notifier.granted = true
        MobilityCache.fuel = null; MobilityCache.here = null; MapDesktop.lastFrame = null
    }

    private fun station(id: String, brand: String, lat: String, lon: String, g95: String) =
        """{"C.P.":"01001","Dirección":"CALLE MAYOR, 1","Horario":"L-D: 24H","Latitud":"$lat","Localidad":"VITORIA-GASTEIZ","Longitud (WGS84)":"$lon","Municipio":"Vitoria-Gasteiz","Precio Gasolina 95 E5":"$g95","Rótulo":"$brand","Tipo Venta":"P","IDEESS":"$id"}"""
    private val fuelJson = """{"Fecha":"07\/12\/2026 21:03:27","ListaEESSPrecio":[""" +
        listOf(
            station("1", "CARA", "42,842917", "-2,519194", "1,569"),
            station("2", "BARATA", "42,850000", "-2,670000", "1,449"),
            station("3", "MEDIA", "42,860000", "-2,680000", "1,500"),
        ).joinToString(",") + """],"ResultadoConsulta":"OK"}"""
    private val vitoria = LatLon(42.8467, -2.6716)

    /** Un texto dentro de la tarjeta del pin elegido. */
    private fun enTarjeta(text: String) =
        rule.onNode(hasText(text, substring = true) and hasAnyAncestor(hasTestTag("tarjeta-pin")), useUnmergedTree = true).assertExists()

    // ───────────── Lógica pura ─────────────

    @Test fun pinesDeGasolinerasConPrecioYColor() {
        val all = Fuel.parse(fuelJson)!!.stations
        val r = Fuel.search(all, FuelProduct.G95E5, vitoria, 25.0, "", Fuel.Sort.PRICE, null)
        val pins = MapPins.fuel(r)
        assertEquals(listOf("2", "3", "1"), pins.map { it.id })
        assertEquals(listOf(PinTone.CHEAP, PinTone.MID, PinTone.EXPENSIVE), pins.map { it.tone })
        assertEquals("1,449 €", pins[0].label)
        assertEquals("BARATA", pins[0].title)
        assertTrue(pins[0].subtitle.startsWith("CALLE MAYOR, 1, VITORIA-GASTEIZ · "))
        assertTrue(pins[0].subtitle.endsWith(" m") || pins[0].subtitle.endsWith(" km")) // sin hora no se dice si está abierta
        // El color sigue los mismos tercios que la lista.
        assertEquals(PinTone.CHEAP, MapPins.tone(Fuel.level(listOf(1449, 1500, 1569), 1449)))
        assertEquals(PinTone.EXPENSIVE, MapPins.tone(2))
        // Todos al mismo precio: verdes.
        assertTrue(MapPins.fuel(r.map { it.copy(price = 1500) }).all { it.tone == PinTone.CHEAP })
    }

    @Test fun encuadreIncluyeTodosLosPines() {
        assertNull(MapPins.frame(emptyList()))
        val a = MapPin("a", LatLon(42.0, -3.0), "A"); val b = MapPin("b", LatLon(43.0, -2.0), "B")
        val f = MapPins.frame(listOf(a, b))!!
        assertEquals(42.5, f.center.lat, 1e-9); assertEquals(-2.5, f.center.lon, 1e-9)
        assertEquals(1.3, f.latSpan, 1e-9); assertEquals(1.3, f.lonSpan, 1e-9)
        for (p in listOf(a, b)) {
            assertTrue(p.position.lat in f.center.lat - f.latSpan / 2..f.center.lat + f.latSpan / 2)
            assertTrue(p.position.lon in f.center.lon - f.lonSpan / 2..f.center.lon + f.lonSpan / 2)
        }
        // Un pin suelto: un mínimo para no acercar hasta el portal.
        val solo = MapPins.frame(listOf(a))!!
        assertEquals(a.position, solo.center); assertEquals(MapPins.MIN_SPAN, solo.latSpan)
        // «Tú» también cuenta.
        val conMigo = MapPins.frame(listOf(a), me = LatLon(41.0, -3.0))!!
        assertEquals(41.5, conMigo.center.lat, 1e-9); assertEquals(1.3, conMigo.latSpan, 1e-9)
        // El radio de un lugar (1 km) entra entero: 2 km de alto ≈ 0,018° y algo más de ancho por la latitud.
        val conRadio = MapPins.frame(listOf(a.copy(radiusMeters = 1000)))!!
        assertEquals(2000 / 111_320.0 * 1.3, conRadio.latSpan, 1e-6)
        assertTrue(conRadio.lonSpan > conRadio.latSpan)
    }

    @Test fun pinesDeAparcamientoYLugares() {
        val recs = listOf(
            Rec("p1", "parking", "Aparcado a las 9:00", place = "Planta -2", lat = 42.85, lon = -2.67, createdAt = 1),
            Rec("p2", "parking", "Recogido", lat = 42.0, lon = -2.0, done = true),
            Rec("p3", "parking", "Sin posición"),
            Rec("x", "refuel", "Otra cosa", lat = 1.0, lon = 1.0),
        )
        val park = MapPins.parking(recs)
        assertEquals(listOf("p1"), park.map { it.id })
        assertEquals(PinTone.PARKING, park[0].tone)
        assertTrue(park[0].subtitle.startsWith("Planta -2"))
        val places = MapPins.places(listOf(
            Place("c", "Casa", 42.85, -2.67, radius = 300, onArrive = true, onLeave = false),
            Place("n", "Nulo", 0.0, 0.0),
        ))
        assertEquals(1, places.size)
        assertEquals(300, places[0].radiusMeters)
        assertEquals("al llegar · radio 300 m", places[0].subtitle)
    }

    // ───────────── Pantallas ─────────────

    @Test fun gasolinerasEnElMapaConTarjetaYComoLlegar() {
        Net.fake = { if (it == Fuel.URL) fuelJson else null }
        Location.fake = vitoria
        rule.setContent { AllThisIosApp(Store(), Screen.Fuel) }
        rule.waitForIdle()
        rule.onNodeWithTag("cerca").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("gasolinera").fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("lista-o-mapa"))
        rule.onNodeWithText("Mapa").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("gasolinera").assertCountEquals(0) // el mapa sustituye a la lista
        val frame = assertNotNull(MapDesktop.lastFrame)
        assertTrue(vitoria.lat in frame.center.lat - frame.latSpan / 2..frame.center.lat + frame.latSpan / 2)
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("pin-2"))
        rule.onNodeWithTag("pin-2").assertTextContains("BARATA · 1,449 €").performClick()
        rule.waitForIdle()
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("como-llegar"))
        enTarjeta("BARATA"); enTarjeta("1,449 €")
        rule.onNodeWithTag("como-llegar").performClick()
        assertEquals("https://maps.apple.com/?daddr=42.85,-2.67&q=BARATA", Links.opened)
        rule.onNodeWithTag("cerrar-pin").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("tarjeta-pin").assertCountEquals(0)
    }

    @Test fun aparcamientoActualEnElMapa() {
        val store = Store()
        store.saveRec(Rec("", "parking", "Aparcado a las 9:00", place = "Planta -2", lat = 42.85, lon = -2.67))
        store.saveRec(Rec("", "parking", "Ayer", lat = 40.0, lon = -3.0, done = true))
        rule.setContent { AllThisIosApp(store, Screen.Records("garage.parking")) }
        rule.waitForIdle()
        rule.onNodeWithTag("mapa-aparcamiento").assertExists()
        rule.onNodeWithText("Mapa (1 puntos)").assertExists() // el recogido no sale
        val id = store.data.value.records.first { !it.done }.id
        rule.onNodeWithTag("pin-$id").performClick()
        rule.waitForIdle()
        enTarjeta("Planta -2")
        rule.onNodeWithTag("como-llegar").assertTextContains("Cómo volver").performClick()
        assertEquals("https://maps.apple.com/?daddr=42.85,-2.67&dirflg=w", Links.opened)
    }

    @Test fun sinAparcamientoActivoNoHayMapa() {
        val store = Store()
        store.saveRec(Rec("", "parking", "Ayer", lat = 40.0, lon = -3.0, done = true))
        rule.setContent { AllThisIosApp(store, Screen.Records("garage.parking")) }
        rule.waitForIdle()
        rule.onAllNodesWithTag("mapa-aparcamiento").assertCountEquals(0)
    }

    @Test fun lugaresEnElMapaConSuRadio() {
        val store = Store()
        val id = store.savePlace(Place("", "Gimnasio", 42.85, -2.67, radius = 300))
        rule.setContent { AllThisIosApp(store, Screen.Places) }
        rule.waitForIdle()
        rule.onNodeWithTag("mapa-lugares").assertExists()
        assertEquals(2 * 300 / 111_320.0 * 1.3, MapDesktop.lastFrame!!.latSpan, 1e-6)
        rule.onNodeWithTag("pin-$id").performClick()
        rule.waitForIdle()
        enTarjeta("radio 300 m")
        rule.onNodeWithTag("como-llegar").assertTextContains("Cómo llegar").performClick()
        assertEquals("https://maps.apple.com/?daddr=42.85,-2.67&q=Gimnasio", Links.opened)
    }
}
