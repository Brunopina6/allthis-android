package com.allthis.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.allthis.core.data.AllThisData
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Capturas reales renderizadas (Robolectric Native Graphics) para verificar la fidelidad visual
 * frente a docs/design/. Se guardan en app/screenshots/. Usan datos de DEMOSTRACIÓN.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h880dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onRoot().captureRoboImage("screenshots/$name.png")
    }

    @Test fun emptyHome() = shot("00_inicio_vacio")

    /** Vista previa del diseño nuevo de Inicio (propuesta, pendiente del visto bueno). */
    @Test fun homePreview() {
        runBlocking { AllThisData.get.demo.seed(); AllThisData.get.prefs.setHomePreview(true) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Diseño nuevo en prueba").fetchSemanticsNodes().isNotEmpty() }
        shot("01b_inicio_disenio_nuevo")
        for ((key, name) in listOf("sea" to "01c_inicio_mar", "lavender" to "01d_inicio_lavanda", "sage" to "01e_inicio_salvia")) {
            runBlocking { AllThisData.get.prefs.setHomePalette(key) }
            shot(name)
        }
        runBlocking { AllThisData.get.prefs.setHomePalette("sand") }
        runBlocking { AllThisData.get.prefs.setHomePreview(false) }
    }

    @Test fun fullTour() {
        runBlocking { AllThisData.get.demo.seed() }
        shot("01_inicio")
        compose.onAllNodesWithText("Cuentas").onLast().performClick()
        shot("02_cuentas_atras")
        compose.onNodeWithText("Cena familiar").performClick()
        shot("03_detalle")
        compose.activity.onBackPressedDispatcher.onBackPressed()
        compose.onNodeWithText("Calendario").performClick()
        shot("04_calendario")
        compose.onNodeWithText("Perfil").performClick()
        shot("05_perfil")
    }

    @Test fun editor() {
        compose.onAllNodesWithText("Cuentas").onLast().performClick()
        // Durante la transición conviven el botón de Inicio y el de Cuentas: esperar a que solo quede uno.
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Crear cuenta atrás").fetchSemanticsNodes().size == 1 }
        compose.onNodeWithText("Crear cuenta atrás").performClick()
        shot("06_editor")
    }

    @Test fun tasksAndNotes() {
        runBlocking { AllThisData.get.demo.seed() }
        compose.waitForIdle()
        compose.onAllNodesWithText("Ver todo").onFirst().performClick()
        shot("07_recordatorios")
        compose.activity.onBackPressedDispatcher.onBackPressed()
        compose.waitForIdle()
        compose.onNodeWithText("Añadir", useUnmergedTree = true).let { }
    }
}
