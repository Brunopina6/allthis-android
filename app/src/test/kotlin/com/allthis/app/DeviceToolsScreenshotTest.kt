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
import com.allthis.core.security.UnlockSession
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Device Tools (Herramientas): la pantalla real al abrirla por primera vez, sin equipos guardados.
 * No se conecta a nada (no hay red en la prueba) y no se inventa ningún equipo.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h880dp-xxhdpi")
class DeviceToolsScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @After fun tearDown() = UnlockSession.lockAll()

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onRoot().captureRoboImage(name)
    }

    @Test fun deviceToolsSinEquipos() {
        repeat(3) { compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; compose.waitForIdle() }
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Herramientas"))
        compose.onAllNodesWithText("Herramientas").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Device Tools", substring = true))
        shot("build/outputs/roborazzi/devicetools_area.png")
        compose.onAllNodesWithText("Device Tools", substring = true).onFirst().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Solo tus equipos, con tu permiso").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Sin equipos").fetchSemanticsNodes().isNotEmpty() }
        shot("screenshots/101_device_tools.png")
    }
}
