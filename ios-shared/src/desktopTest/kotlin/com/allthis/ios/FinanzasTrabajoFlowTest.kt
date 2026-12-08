package com.allthis.ios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollToNodeAction
import com.allthis.ios.data.Format
import com.allthis.ios.data.Job
import com.allthis.ios.data.MoveKind
import com.allthis.ios.data.Movement
import com.allthis.ios.data.Store
import com.allthis.ios.data.WorkRate
import com.allthis.ios.data.saveJob
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Finanzas y Trabajo revisados frente a Android, pulsando como una persona (datos ficticios). */
class FinanzasTrabajoFlowTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-fin-flow").toFile().path)
    }

    private fun abrir(store: Store, start: Screen): Store {
        rule.setContent { AllThisIosApp(store, start) }
        rule.waitForIdle()
        return store
    }

    @Test fun devolucionRestaDelGastoYDuplicadoAparte() {
        val store = Store()
        val today = Format.today().toString()
        store.addMovement(5_000, false, "Ropa", "Camisa", today)
        store.mergeIn(store.data.value.copy(heldMovements = listOf(Movement("dup", 5_000, false, "Ropa", "Camisa", today, 0, status = MoveKind.DUPLICATE))))
        abrir(store, Screen.Finance)
        rule.onNodeWithText("Devolución").performClick()
        rule.onNodeWithTag("importe").performTextInput("20")
        rule.onNodeWithTag("guardar-movimiento").performClick()
        rule.waitForIdle()
        val refund = store.data.value.movements.single { it.kind == MoveKind.REFUND }
        assertEquals(2_000L, refund.cents)
        assertTrue(refund.income)
        // Gasto neto 30 €, sin ingresos: el balance no cuenta la devolución como ingreso ni el duplicado.
        rule.onNodeWithText("Balance: −30,00 €").assertExists()
        // «No cuentan»: el duplicado se puede recuperar.
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("no-cuentan"))
        rule.onNodeWithText("Ver").performClick()
        rule.onNodeWithText("Es distinto: que cuente").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.heldMovements.isEmpty())
        assertEquals(3, store.data.value.movements.size)
    }

    @Test fun horasExtraQueSeCompensanConDescanso() {
        val store = Store()
        store.saveJob(Job("", "Hospital", rates = listOf(WorkRate("Normal", 1200), WorkRate("Extra", 1800), WorkRate("Nocturna"), WorkRate("Festiva"))))
        abrir(store, Screen.Work)
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("turno-horas"))
        rule.onNodeWithTag("turno-horas").performTextInput("2")
        rule.onNodeWithText("Son horas extra").performScrollTo().performClick()
        rule.onNodeWithText("Se compensan con descanso").performScrollTo().performClick()
        rule.onNodeWithTag("turno-guardar").performScrollTo().performClick()
        rule.waitForIdle()
        val s = store.data.value.workShifts.single()
        assertTrue(s.overtime)
        assertEquals("time", s.comp)
        assertEquals(120, com.allthis.ios.data.WorkCalc.minutes(s))
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("horas-extra-resumen"))
        rule.onNodeWithText("A compensar con descanso: 2 h · por disfrutar 2 h").assertExists()
    }
}
