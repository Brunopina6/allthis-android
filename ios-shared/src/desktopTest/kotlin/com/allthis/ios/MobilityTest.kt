package com.allthis.ios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.data.Chargers
import com.allthis.ios.data.Fuel
import com.allthis.ios.data.FuelProduct
import com.allthis.ios.data.FuelSchedule
import com.allthis.ios.data.Geo
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Links
import com.allthis.ios.data.Location
import com.allthis.ios.data.Net
import com.allthis.ios.data.Store
import com.allthis.ios.ui.MobilityCache
import kotlinx.datetime.LocalDateTime
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Gasolineras (listado oficial del Ministerio) y recarga (OpenStreetMap), con respuestas reales de ejemplo. */
class MobilityTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-movilidad").toFile().path)
        Net.fake = null; Location.fake = null; Links.opened = null
        MobilityCache.fuel = null; MobilityCache.here = null
    }

    // Recortado de una respuesta real del Ministerio (7-12-2026, Álava).
    private fun station(id: String, brand: String, lat: String, lon: String, g95: String, diesel: String, cp: String = "01240", horario: String = "L-D: 07:00-22:00", venta: String = "P") =
        """{"C.P.":"$cp","Dirección":"CALLE GASTEIZBIDEA, 59","Horario":"$horario","Latitud":"$lat","Localidad":"ALEGRIA-DULANTZI","Longitud (WGS84)":"$lon","Municipio":"Alegría-Dulantzi","Precio Adblue":"","Precio Gasoleo A":"$diesel","Precio Gasolina 95 E5":"$g95","Provincia":"ARABA\/ÁLAVA","Rótulo":"$brand","Tipo Venta":"$venta","IDEESS":"$id"}"""
    private val fuelJson = """{"Fecha":"07\/12\/2026 21:03:27","ListaEESSPrecio":[""" +
        listOf(
            station("1", "ES DULANTZI REPSOL", "42,842917", "-2,519194", "1,569", "1,809"),
            station("2", "BARATA", "42,850000", "-2,670000", "1,449", "1,399", cp = "01001", horario = "L-D: 24H"),
            station("3", "SOCIOS", "42,850100", "-2,670100", "1,199", "1,199", venta = "R"),
            station("4", "LEJANA", "43,262700", "-2,935000", "1,300", "", cp = "48001"),
        ).joinToString(",") + """],"ResultadoConsulta":"OK"}"""

    private val vitoria = LatLon(42.8467, -2.6716)

    @Test fun leeElListadoOficial() {
        val s = Fuel.parse(fuelJson)!!
        assertEquals(4, s.stations.size)
        val st = s.stations.first()
        assertEquals(1569L, st.prices[FuelProduct.G95E5])
        assertEquals(1809L, st.prices[FuelProduct.DIESEL])
        assertNull(st.prices[FuelProduct.ADBLUE])
        assertEquals("ARABA/ÁLAVA", st.province)
        assertTrue(!s.stations[2].publicSale)
    }

    @Test fun buscaCercaYOrdenaPorPrecio() {
        val all = Fuel.parse(fuelJson)!!.stations
        val r = Fuel.search(all, FuelProduct.G95E5, vitoria, 25.0, "", Fuel.Sort.PRICE, null)
        assertEquals(listOf("2", "1"), r.map { it.station.id }) // sin la de socios ni la de Bilbao (fuera del radio)
        val porCp = Fuel.search(all, FuelProduct.DIESEL, null, 10.0, "01001", Fuel.Sort.PRICE, null)
        assertEquals(listOf("2"), porCp.map { it.station.id })
        assertEquals(0, Fuel.level(listOf(1449, 1569, 1600), 1449))
        assertEquals(2, Fuel.level(listOf(1449, 1569, 1600), 1600))
    }

    @Test fun horarios() {
        val lunes22 = LocalDateTime(2026, 12, 7, 22, 30)
        assertEquals(false, FuelSchedule.isOpen("L-D: 07:00-22:00", lunes22))
        assertEquals(true, FuelSchedule.isOpen("L-D: 24H", lunes22))
        assertEquals(true, FuelSchedule.isOpen("L-V: 06:00-23:00; S: 07:00-15:00", lunes22))
        assertEquals(false, FuelSchedule.isOpen("S-D: 08:00-14:00", lunes22))
        assertEquals(true, FuelSchedule.isOpen("L-D: 20:00-02:00", lunes22))
        assertNull(FuelSchedule.isOpen("Consultar", lunes22))
    }

    @Test fun distancias() {
        assertEquals(67_700.0, Geo.distanceMeters(LatLon(40.4168, -3.7038), LatLon(40.9429, -4.1088)), 1_500.0) // Madrid–Segovia en línea recta
        assertEquals("850 m", Geo.distanceText(850.0))
        assertEquals("12,3 km", Geo.distanceText(12_340.0))
    }

    @Test fun puntosDeRecarga() {
        val json = """{"version":0.6,"elements":[
            {"type":"node","id":101,"lat":42.85,"lon":-2.67,"tags":{"amenity":"charging_station","name":"Iberdrola Centro","operator":"Iberdrola","socket:type2_combo":"2","socket:type2_combo:output":"150 kW","socket:type2":"1","socket:type2:output":"22 kW","charge":"0,49 EUR/kWh"}},
            {"type":"way","id":202,"center":{"lat":42.84,"lon":-2.68},"tags":{"amenity":"charging_station","maxpower":"7400 W","fee":"no","access":"customers"}}]}"""
        val l = Chargers.parse(json)!!
        assertEquals(2, l.size)
        assertEquals(150.0, l[0].maxKw)
        assertEquals("Iberdrola Centro", l[0].title)
        assertEquals(7.4, l[1].maxKw!!, 1e-9)
        assertTrue(l[1].isPrivate)
        assertNull(Chargers.parse("""{"elements":[],"remark":"runtime error: timeout"}"""))
        assertNull(Chargers.parse("<html>502</html>"))
        assertEquals(emptyList(), Chargers.parse("""{"elements":[]}"""))
    }

    @Test fun pantallaDeGasolinerasCercaDeMi() {
        Net.fake = { if (it == Fuel.URL) fuelJson else null }
        Location.fake = vitoria
        rule.setContent { AllThisIosApp(Store(), Screen.Fuel) }
        rule.waitForIdle()
        rule.onNodeWithTag("cerca").performClick()
        // El listado se lee en segundo plano: con el PC cargado puede tardar más que un waitForIdle.
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("gasolinera").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithTag("gasolinera").assertCountEquals(1) // 10 km
        // La lista es perezosa: si quedó desplazada, se busca la fila de los radios antes de pulsar.
        rule.waitForIdle()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("25 km"))
        rule.onNodeWithText("25 km").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("gasolinera").assertCountEquals(2)
        rule.onNodeWithText("BARATA").performClick()
        assertTrue(Links.opened!!.startsWith("https://maps.apple.com/?daddr=42.85,-2.67"))
    }

    @Test fun gasolinerasSinUbicacionBuscandoMunicipio() {
        Net.fake = { if (it == Fuel.URL) null else if (it == Fuel.URL_OLD) fuelJson else null } // la dirección nueva falla: usa la antigua
        rule.setContent { AllThisIosApp(Store(), Screen.Fuel) }
        rule.waitForIdle()
        rule.onNodeWithTag("buscar-gasolinera").performTextInput("48001")
        rule.waitForIdle()
        rule.onAllNodesWithTag("gasolinera").assertCountEquals(1)
        rule.onNodeWithText("LEJANA").assertExists()
    }

    @Test fun gasolinerasSinConexionAvisa() {
        Net.fake = { null }
        rule.setContent { AllThisIosApp(Store(), Screen.Fuel) }
        rule.waitForIdle()
        rule.onNodeWithText("No se pudieron descargar los precios. Comprueba la conexión y vuelve a intentarlo.").assertExists()
    }
}
