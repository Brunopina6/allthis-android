package com.allthis.ios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.data.Store
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals

/** Flujos de Finanzas, Compras y Garaje pulsando como una persona. */
class FinanzasFlowTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        val dir: File = kotlin.io.path.createTempDirectory("allthis-ios-finanzas").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
    }

    private fun abrir(store: Store, start: Screen): Store {
        rule.setContent { AllThisIosApp(store, start) }
        rule.waitForIdle()
        return store
    }

    @Test fun editarUnMovimiento() {
        val store = Store()
        store.addMovement(1_250, false, "Comida", "Pan", com.allthis.ios.data.Format.today().toString())
        abrir(store, Screen.Finance)
        val id = store.data.value.movements.single().id
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0].performScrollToNode(androidx.compose.ui.test.hasTestTag("movimiento-$id"))
        rule.onNodeWithTag("movimiento-$id").performClick()
        rule.onNodeWithText("Guardar cambios").assertExists()
        rule.onNodeWithTag("importe").performTextClearance()
        rule.onNodeWithTag("importe").performTextInput("20")
        rule.onNodeWithTag("guardar-movimiento").performClick()
        rule.waitForIdle()
        val m = store.data.value.movements.single()
        assertEquals(id, m.id)
        assertEquals(2_000L, m.cents)
        assertEquals("Pan", m.note)
    }

    @Test fun importarExtractoPegado() {
        val store = abrir(Store(), Screen.CsvImport)
        rule.onNodeWithTag("csv-texto").performTextInput("Fecha;Concepto;Importe\n01/12/2026;MERCADONA 123;-23,45\n02/12/2026;NOMINA;1.500,00\n")
        rule.onNodeWithTag("csv-leer").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("csv-importar").performClick()
        rule.waitForIdle()
        val ms = store.data.value.movements
        assertEquals(2, ms.size)
        assertEquals(2_345L, ms.first { !it.income }.cents)
        assertEquals(150_000L, ms.first { it.income }.cents)
    }

    @Test fun listaDeLaCompra() {
        val store = abrir(Store(), Screen.Shopping)
        rule.onNodeWithTag("compra-producto").performTextInput("Leche")
        rule.onNodeWithTag("compra-anadir").performClick()
        rule.waitForIdle()
        assertEquals("Leche", store.data.value.shopping.single().title)
    }
}
