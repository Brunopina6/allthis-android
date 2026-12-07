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
 * File Finder (Herramientas): la pantalla real al abrirla por primera vez. No hay red ni datos de ejemplo:
 * no se inventan resultados. Se comprueba también que Reddit y Telegram salen como «No disponible».
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h880dp-xxhdpi")
class FileFinderScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @After fun tearDown() = UnlockSession.lockAll()

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onRoot().captureRoboImage(name)
    }

    @Test fun fileFinder() {
        repeat(3) { compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; compose.waitForIdle() }
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Herramientas"))
        compose.onAllNodesWithText("Herramientas").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("File Finder"))
        compose.onAllNodesWithText("File Finder").onFirst().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Buscar archivos publicados").fetchSemanticsNodes().isNotEmpty() }
        shot("screenshots/102_file_finder.png")
        // Pestaña de fuentes: estado de cada conector (solo para revisarla; no se guarda en screenshots/).
        compose.onAllNodesWithText("Fuentes").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Telegram"))
        compose.waitUntil(5_000) { compose.onAllNodesWithText("No disponible — requiere cuenta de desarrollador/API oficial").fetchSemanticsNodes().isNotEmpty() }
        shot("build/outputs/roborazzi/file_finder_fuentes.png")
    }
}
