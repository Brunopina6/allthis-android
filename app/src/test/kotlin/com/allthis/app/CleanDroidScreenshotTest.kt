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
 * CleanDroid (Herramientas): la pantalla real al abrirla por primera vez, sin permiso de fotos y archivos.
 * No hay datos de ejemplo: el almacenamiento de Robolectric está vacío y no se inventa nada.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h880dp-xxhdpi")
class CleanDroidScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @After fun tearDown() = UnlockSession.lockAll()

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onRoot().captureRoboImage(name)
    }

    @Test fun cleanDroid() {
        repeat(3) { compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; compose.waitForIdle() }
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Herramientas"))
        compose.onAllNodesWithText("Herramientas").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("CleanDroid"))
        // Tesela del área con el icono propio (solo para revisarla; no se guarda en screenshots/).
        shot("build/outputs/roborazzi/cleandroid_area.png")
        compose.onAllNodesWithText("CleanDroid").onFirst().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Solo análisis", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Permiso necesario").fetchSemanticsNodes().isNotEmpty() }
        shot("screenshots/99_cleandroid.png")
    }
}
