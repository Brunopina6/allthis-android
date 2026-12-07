package com.allthis.app

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.AllThisData
import com.allthis.core.security.InsecureTestWrapper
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

/**
 * Capturas de la fase 4 (finanzas y trabajo) con los datos de EJEMPLO de la app
 * (comercios y empresa ficticios, marcados como ejemplo y eliminables).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h880dp-xxhdpi")
class Phase4ScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before fun seed() {
        val data = AllThisData.get
        data.keyWrapper = InsecureTestWrapper()
        runBlocking { data.demo4.seed() }
    }

    @After fun tearDown() {
        runBlocking { AllThisData.get.demo4.removeDemo(); AllThisData.get.security.setModuleProtected(ModuleIds.FINANCES, false) }
        UnlockSession.lockAll()
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onRoot().captureRoboImage("screenshots/$name.png")
    }

    private fun openTile(label: String, sub: String? = null) {
        // Hasta el final: así la rejilla queda por encima de la barra inferior y el toque llega al acceso.
        repeat(3) { compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; compose.waitForIdle() }
        compose.onAllNodesWithText(label).onFirst().performClick()
        compose.waitForIdle()
        if (sub != null) { // 0.9.18: el área tiene varios subnodos y abre su pantalla
            compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(sub))
            compose.onAllNodesWithText(sub).onFirst().performClick()
            compose.waitForIdle()
        }
    }

    private fun tab(label: String) {
        compose.onAllNodesWithText(label, substring = true).onFirst().performScrollTo().performClick()
        compose.waitForIdle()
    }

    @Test fun finance() {
        shot("27_inicio_finanzas")
        openTile("Finanzas", "Gastos, ingresos y presupuestos")
        shot("28_finanzas_resumen")
        tab("Movimientos"); shot("29_finanzas_movimientos")
        tab("Presupuestos"); shot("30_finanzas_presupuestos")
        tab("Tickets y precios"); shot("31_finanzas_tickets_precios")
        tab("Suscripciones"); shot("32_finanzas_suscripciones")
        tab("Préstamos"); shot("33_finanzas_prestamos")
        compose.onAllNodesWithText("Hipoteca de ejemplo", substring = true).onFirst().performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Importe a amortizar (€)").performTextInput("10000")
        shot("34_prestamo_simulador")
    }

    @Test fun bankDetection() {
        openTile("Finanzas", "Gastos, ingresos y presupuestos")
        compose.onNodeWithContentDescriptionSafe("Detección automática de gastos")
        shot("35_deteccion_bancaria")
    }

    @Test fun work() {
        openTile("Trabajo", "Turnos, horas y nóminas") // 0.9.20: el área tiene también «Fichaje y horas»
        // La base de datos responde en otro hilo: se espera a que el empleo de ejemplo esté cargado.
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Datos del empleo").fetchSemanticsNodes().isNotEmpty() }
        shot("36_trabajo_calendario")
        tab("Horas extra"); shot("37_trabajo_horas_extra")
        tab("Nóminas"); shot("38_trabajo_nominas")
        tab("Ausencias"); shot("39_trabajo_ausencias")
    }

    @Test fun searchFindsPayslipAndHidesLockedFinance() {
        compose.onNodeWithText("Buscar en AllThis", substring = true).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Buscar en AllThis").performTextInput("nomina")
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Nómina de", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shot("40_buscador_nomina")
    }

    @Test fun protectedFinanceIsHiddenOnHome() {
        runBlocking { AllThisData.get.security.setModuleProtected(ModuleIds.FINANCES, true) }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Contenido protegido oculto").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(compose.onAllNodesWithText("Gastado este mes").fetchSemanticsNodes().isEmpty())
        shot("41_inicio_finanzas_protegidas")
    }

    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onNodeWithContentDescriptionSafe(desc: String) {
        onNode(androidx.compose.ui.test.hasContentDescription(desc)).performClick()
        waitForIdle()
    }
}
