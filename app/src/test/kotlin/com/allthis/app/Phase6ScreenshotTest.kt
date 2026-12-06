package com.allthis.app

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.allthis.core.data.AllThisData
import com.allthis.core.security.InsecureTestWrapper
import com.allthis.core.security.UnlockSession
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Capturas de la fase 6 (familia, salud, hogar y pedidos) con datos de EJEMPLO ficticios. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h880dp-xxhdpi")
class Phase6ScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before fun seed() {
        val data = AllThisData.get
        data.keyWrapper = InsecureTestWrapper()
        runBlocking { data.demo6.seed() }
    }

    @After fun tearDown() {
        runBlocking { AllThisData.get.demo6.removeDemo() }
        UnlockSession.lockAll()
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onRoot().captureRoboImage("screenshots/$name.png")
    }

    private fun openTile(label: String, sub: String? = null) {
        repeat(3) { compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; compose.waitForIdle() }
        compose.onAllNodesWithText(label).onFirst().performClick()
        compose.waitForIdle()
        if (sub != null) { // 0.9.18: el área tiene varios subnodos y abre su pantalla
            compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(sub))
            compose.onAllNodesWithText(sub).onFirst().performClick()
            compose.waitForIdle()
        }
    }

    private fun waitText(text: String) = compose.waitUntil(5_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun tab(label: String) {
        val node = compose.onAllNodesWithText(label).onFirst()
        runCatching { node.performScrollTo() } // las pestañas pueden no estar en una fila desplazable
        node.performClick()
        compose.waitForIdle()
    }

    @Test fun family() {
        openTile("Familia", "Personas y acontecimientos")
        waitText("Persona de ejemplo")
        shot("49_familia_personas")
        tab("Acontecimientos")
        waitText("Función del cole")
        shot("50_familia_acontecimientos")
    }

    @Test fun health() {
        openTile("Salud", "Medicación, citas e historial")
        waitText("Medicamento de ejemplo")
        shot("51_salud_medicacion")
        tab("Citas")
        waitText("Revisión de ejemplo")
        shot("52_salud_citas")
    }

    @Test fun home() {
        openTile("Hogar", "Inventario y mantenimiento")
        waitText("Lavadora de ejemplo")
        shot("53_hogar_inventario")
        tab("Mantenimiento")
        waitText("detectores")
        shot("54_hogar_mantenimiento")
    }

    @Test fun orders() {
        openTile("Compras")
        compose.onAllNodesWithText("Pedidos, devoluciones y garantías").onFirst().performClick(); compose.waitForIdle() // subnodo dentro del área
        waitText("Auriculares de ejemplo")
        shot("55_pedidos")
        tab("Garantías")
        waitText("Auriculares de ejemplo")
        shot("56_garantias")
    }
}
