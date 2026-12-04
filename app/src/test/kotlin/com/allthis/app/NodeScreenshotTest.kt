package com.allthis.app

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.allthis.core.data.AllThisData
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Capturas de la arquitectura de nodos: Inicio por áreas, pantalla de área, fijar un subnodo, Módulos y Diagnóstico. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h880dp-xxhdpi")
class NodeScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val prefs get() = AllThisData.get.prefs

    @After fun tearDown() { runBlocking { prefs.setNodePinned("garage.fuel", false) } }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onRoot().captureRoboImage("screenshots/$name.png")
    }

    private fun toGrid() {
        repeat(3) { compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; compose.waitForIdle() }
    }

    @Test fun areaHubAndPin() {
        toGrid()
        shot("60_inicio_areas")
        compose.onAllNodesWithText("Mi garaje").onFirst().performClick()
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("Aparcamiento por Bluetooth").fetchSemanticsNodes().isNotEmpty())
        shot("61_area_mi_garaje")
        // Fijar «Gasolineras» en Inicio (el primer «Fijar» de la lista es Vehículos; Gasolineras es el segundo).
        compose.onAllNodesWithContentDescription("Fijar en Inicio")[1].performClick()
        compose.waitForIdle()
        compose.waitUntil(5_000) { runBlocking { prefs.prefs.first().pinnedNodes }.isNotEmpty() }
        assertEquals(listOf("garage.fuel"), runBlocking { prefs.prefs.first().pinnedNodes })
        compose.activity.onBackPressedDispatcher.onBackPressed()
        compose.waitForIdle()
        toGrid()
        assertTrue(compose.onAllNodesWithText("Fijado").fetchSemanticsNodes().isNotEmpty())
        shot("62_inicio_fijado")
        // El fijado abre directamente la pestaña de gasolineras.
        compose.onAllNodesWithText("Gasolineras").onFirst().performClick()
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("Gasolineras").fetchSemanticsNodes().isNotEmpty())
    }

    /** Agenda → Cuentas atrás → «Inicio» debe volver a Inicio (antes reaparecía Cuentas atrás). */
    @Test fun homeTabReturnsHomeAfterOpeningFromArea() {
        toGrid()
        compose.onAllNodesWithText("Agenda").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Cuentas atrás").onFirst().performClick()
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("Mis eventos").fetchSemanticsNodes().isNotEmpty())
        compose.onAllNodesWithText("Inicio").onFirst().performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue(compose.onAllNodesWithText("Mi garaje").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("Mis eventos").fetchSemanticsNodes().isEmpty())
        // Y de Calendario a Inicio tampoco reaparece.
        compose.onAllNodesWithText("Calendario").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Inicio").onFirst().performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue(compose.onAllNodesWithText("Mis eventos").fetchSemanticsNodes().isEmpty())
    }

    private fun openProfileRow(label: String) {
        compose.onAllNodesWithText("Perfil").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(label))
        compose.onAllNodesWithText(label).onFirst().performClick()
        compose.waitForIdle()
    }

    @Test fun modulesAndDiagnostics() {
        openProfileRow("Módulos")
        shot("63_modulos_por_area")
        compose.activity.onBackPressedDispatcher.onBackPressed()
        compose.waitForIdle()
        openProfileRow("Diagnóstico")
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("AREA-GAR", substring = true))
        shot("64_diagnostico_nodos")
    }
}
