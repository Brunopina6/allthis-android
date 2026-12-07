package com.allthis.app

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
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
 * CyberLab (Herramientas): la pantalla real al abrirla. No se hace ninguna petición de red: la inspección de URL
 * solo analiza el texto (dominio .example con una «а» cirílica).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h880dp-xxhdpi")
class CyberLabScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @After fun tearDown() = UnlockSession.lockAll()

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onRoot().captureRoboImage(name)
    }

    private fun waitText(text: String) = compose.waitUntil(8_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    @Test fun cyberLab() {
        repeat(3) { compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; compose.waitForIdle() }
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Herramientas"))
        compose.onAllNodesWithText("Herramientas").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("CyberLab"))
        compose.onAllNodesWithText("CyberLab").onFirst().performClick()
        waitText("no prueba contraseñas")
        shot("screenshots/103_cyberlab.png")

        // Inspección de URL (solo para revisarla; no se guarda en screenshots/).
        compose.onAllNodesWithText("URL y QR").onFirst().performClick()
        waitText("sin abrir nada")
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("http://www.mibanco.example@pаypal.example:8080/login")
        compose.onAllNodesWithText("Analizar").onFirst().performClick()
        waitText("Posible homógrafo")
        shot("build/outputs/roborazzi/cyberlab_url.png")
    }
}
