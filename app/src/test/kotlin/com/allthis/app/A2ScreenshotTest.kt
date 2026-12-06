package com.allthis.app

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.allthis.core.data.AllThisData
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

/** Capturas del bloque A2 (Herramientas) con datos de EJEMPLO ficticios: lector y generador de QR, calculadoras y temporizadores. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h880dp-xxhdpi")
class A2ScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val data get() = AllThisData.get

    @Before fun seed() { runBlocking { data.demoA2.seed() } }

    @After fun tearDown() {
        runBlocking { data.demoA2.removeDemo() }
        UnlockSession.lockAll()
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onRoot().captureRoboImage("screenshots/$name.png")
    }

    private fun waitText(text: String) = compose.waitUntil(5_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    /** Inicio → Herramientas → subnodo. */
    private fun openTools(sub: String) {
        repeat(3) { compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; compose.waitForIdle() }
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Herramientas"))
        compose.onAllNodesWithText("Herramientas").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(sub))
        compose.onAllNodesWithText(sub).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun key(description: String) { compose.onAllNodesWithContentDescription(description).onFirst().performClick(); compose.waitForIdle() }

    @Test fun lectorConHistorial() {
        openTools("Leer códigos QR")
        waitText("Carta del restaurante (ejemplo)")
        // La contraseña Wi-Fi del ejemplo nunca se muestra en la lista.
        assertTrue(compose.onAllNodesWithText("clave-ficticia", substring = true).fetchSemanticsNodes().isEmpty())
        shot("70_lector_qr_historial")
    }

    @Test fun generadorWifi() {
        openTools("Generar códigos QR")
        compose.onAllNodesWithText("Wi-Fi").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Invitados (ejemplo)")
        compose.onAllNodes(hasSetTextAction())[1].performTextInput("clave-ficticia")
        compose.waitForIdle()
        waitText("Compartir imagen")
        shot("71_generar_qr_wifi")
    }

    @Test fun calculadora() {
        openTools("Calculadoras y conversores")
        listOf("1", "2", "multiplicar", "(", "3", "más", "4", ")").forEach { key(it) }
        waitText("= 84")
        shot("72_calculadora")
    }

    @Test fun iva() {
        openTools("Calculadoras y conversores")
        compose.onAllNodesWithText("IVA").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("100")
        waitText("121,00")
        shot("73_iva")
    }

    @Test fun unidades() {
        openTools("Calculadoras y conversores")
        compose.onAllNodesWithText("Unidades").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Consumo").onFirst().performClick()
        compose.waitForIdle()
        waitText("km por litro")
        shot("74_unidades_consumo")
    }

    @Test fun temporizadores() {
        openTools("Temporizadores")
        waitText("Pasta (ejemplo)")
        waitText("Estudio (ejemplo)")
        shot("75_temporizadores")
    }

    @Test fun monedas() {
        val previous = data.dataFetcher
        data.dataFetcher = object : com.allthis.core.data.repository.DataFetcher {
            override fun get(url: String) = javaClass.classLoader!!.getResourceAsStream("bce_ficticio.xml")
            override fun postForm(url: String, field: String, value: String) = throw java.io.IOException("sin red en pruebas")
        }
        try {
            openTools("Calculadoras y conversores")
            compose.onAllNodesWithText("Monedas").onFirst().performClick()
            compose.waitForIdle()
            waitText("110,00 USD")
            waitText("Tipos del BCE del 4 de diciembre de 2026")
            shot("76_monedas")
        } finally { data.dataFetcher = previous }
    }

    @Test fun pdfEImagenes() {
        openTools("PDF e imágenes")
        waitText("Unir varios PDF")
        waitText("Quitar la ubicación de las fotos")
        shot("77_pdf_e_imagenes")
    }

    @Test fun traductor() {
        openTools("Traductor")
        waitText("Detectar idioma")
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Where is the train station?")
        compose.waitForIdle()
        shot("78_traductor")
    }
}
