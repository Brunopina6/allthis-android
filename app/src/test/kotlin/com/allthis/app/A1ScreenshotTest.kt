package com.allthis.app

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.allthis.core.data.AllThisData
import com.allthis.core.data.prefs.DEFAULT_SIMPLE_NODES
import com.allthis.core.security.UnlockSession
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Capturas del bloque A1 (Agenda) con datos de EJEMPLO ficticios: gestiones, última vez, rutinas, resumen y modo sencillo. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h880dp-xxhdpi")
class A1ScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val data get() = AllThisData.get

    @Before fun seed() { runBlocking { data.demo7.seed() } }

    @After fun tearDown() {
        runBlocking {
            data.demo7.removeDemo()
            data.prefs.setSimpleMode(false)
            data.prefs.setSimpleNodes(DEFAULT_SIMPLE_NODES)
        }
        UnlockSession.lockAll()
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onRoot().captureRoboImage("screenshots/$name.png")
    }

    private fun toGrid() {
        repeat(3) { compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; compose.waitForIdle() }
    }

    private fun waitText(text: String) = compose.waitUntil(5_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    /** Inicio → Agenda → subnodo. */
    private fun openAgenda(sub: String) {
        toGrid()
        compose.onAllNodesWithText("Agenda").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(sub))
        compose.onAllNodesWithText(sub).onFirst().performClick()
        compose.waitForIdle()
    }

    @Test fun errands() {
        openAgenda("Gestiones pendientes")
        waitText("Renovar un documento (ejemplo)")
        assertTrue(compose.onAllNodesWithText("Esperando respuesta").fetchSemanticsNodes().isNotEmpty())
        shot("65_gestiones")
    }

    @Test fun lastTime() {
        openAgenda("¿Cuándo fue la última vez?")
        waitText("Cambiar las sábanas (ejemplo)")
        // Hace 16 días con periodo de 2 semanas: ya toca.
        assertTrue(compose.onAllNodesWithText("Ya toca").fetchSemanticsNodes().isNotEmpty())
        shot("66_ultima_vez")
    }

    @Test fun routines() {
        openAgenda("Rutinas")
        waitText("Rutina de mañana (ejemplo)")
        shot("67_rutinas")
    }

    @Test fun summary() {
        openAgenda("Resumen diario")
        waitText("Resumen de la mañana")
        waitText("Vista previa con tus datos de ahora")
        waitText("Cambiar las sábanas (ejemplo) (última")
        shot("68_resumen_diario")
    }

    @Test fun simpleMode() {
        runBlocking { data.prefs.setSimpleMode(true) }
        compose.waitForIdle()
        toGrid()
        waitText("Lector QR")
        // Solo los básicos: las áreas desaparecen de Inicio.
        assertTrue(compose.onAllNodesWithText("Mi garaje").fetchSemanticsNodes().isEmpty())
        shot("69_inicio_modo_sencillo")
    }
}
