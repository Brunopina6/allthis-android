package com.allthis.app

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.Place
import com.allthis.core.data.repository.DataFetcher
import com.allthis.core.mobility.LatLon
import com.allthis.core.mobility.PlaceKind
import com.allthis.core.security.InsecureTestWrapper
import com.allthis.core.security.UnlockSession
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Capturas de la fase 5 con datos de EJEMPLO (vehículo y compra ficticios) y gasolineras de un fichero
 * FICTICIO con el formato oficial (sin Internet: en las pruebas nunca se descargan datos reales).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h880dp-xxhdpi")
class Phase5ScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before fun seed() {
        val data = AllThisData.get
        data.keyWrapper = InsecureTestWrapper()
        data.dataFetcher = object : DataFetcher {
            override fun get(url: String) = javaClass.classLoader!!.getResourceAsStream("minetur_ficticio.json")
            override fun postForm(url: String, field: String, value: String) = javaClass.classLoader!!.getResourceAsStream("overpass_ficticio.json")
        }
        runBlocking { data.demo5.seed() }
    }

    @After fun tearDown() {
        runBlocking {
            val d = AllThisData.get
            d.demo5.removeDemo()
            d.places.places().forEach { d.places.delete(it.id) }
        }
        UnlockSession.lockAll()
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onRoot().captureRoboImage("screenshots/$name.png")
    }

    private fun openTile(label: String) {
        repeat(3) { compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; compose.waitForIdle() }
        compose.onAllNodesWithText(label).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun tab(label: String) {
        compose.onAllNodesWithText(label).onFirst().performScrollTo().performClick()
        compose.waitForIdle()
    }

    @Test fun shopping() {
        openTile("Compras")
        compose.onAllNodesWithText("Lista de la compra").onFirst().performClick(); compose.waitForIdle() // subnodo dentro del área
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("Producto Detergente").fetchSemanticsNodes().isNotEmpty() }
        shot("42_lista_compra")
        val before = runBlocking { AllThisData.get.shopping.pendingCount() }
        compose.onAllNodesWithContentDescription("Producto Pan").onFirst().performScrollTo()
        compose.onAllNodesWithText("Pan").onFirst().performClick() // tocar el texto no marca nada
        compose.waitForIdle()
        assertEquals(before, runBlocking { AllThisData.get.shopping.pendingCount() })
    }

    @Test fun stations() {
        runBlocking { AllThisData.get.places.save(Place(name = "Casa", kind = PlaceKind.HOME, position = LatLon(43.2630, -2.9350))) }
        openTile("Mi garaje")
        compose.onAllNodesWithText("Gasolineras").onFirst().performClick(); compose.waitForIdle() // subnodo dentro del área
        compose.waitUntil(8_000) { compose.onAllNodesWithContentDescription("Gasolinera", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shot("43_gasolineras")
        tab("Recarga")
        compose.onNodeWithText("Solo lista").performClick(); compose.waitForIdle() // el mapa (vacío en Robolectric) va primero
        compose.waitUntil(8_000) { compose.onAllNodesWithText("kW", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shot("44_recarga")
        tab("Calculadora")
        shot("45_calculadora")
    }

    @Test fun garage() {
        openTile("Mi garaje")
        compose.onAllNodesWithText("Vehículos").onFirst().performClick(); compose.waitForIdle() // subnodo dentro del área
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("Vehículo Coche de ejemplo").fetchSemanticsNodes().isNotEmpty() }
        shot("46_garaje")
        compose.onAllNodesWithContentDescription("Vehículo Coche de ejemplo").onFirst().performClick()
        compose.waitForIdle()
        shot("47_vehiculo")
        assertTrue(compose.onAllNodesWithText("L/100 km", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun places() {
        compose.onAllNodesWithText("Perfil").onFirst().performClick()
        compose.waitForIdle()
        // Perfil es una lista perezosa: se desplaza hasta la fila antes de tocarla (con el selector de tema queda más abajo).
        compose.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst().performScrollToNode(androidx.compose.ui.test.hasText("Lugares y domicilio"))
        compose.onAllNodesWithText("Lugares y domicilio").onFirst().performClick()
        compose.waitForIdle()
        shot("48_lugares")
    }
}
