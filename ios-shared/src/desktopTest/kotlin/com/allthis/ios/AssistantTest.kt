package com.allthis.ios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.Capture
import com.allthis.ios.data.CaptureType
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.Store
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Asistente sin modelo: las mismas reglas que Android (`CaptureClassifier`) y la búsqueda en los datos. */
class AssistantTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-ai").toFile().path) }

    // Lunes 7 de diciembre de 2026, 10:00.
    private val now = LocalDateTime(2026, 12, 7, 10, 0)

    @Test fun clasificaComoAndroid() {
        fun c(s: String) = Capture.classify(s, now)
        assertEquals(LocalDate(2026, 12, 8), c("Llamar a Ana mañana").due)
        assertNull(c("Correr por la mañana").due)
        assertEquals(CaptureType.NOTE, c("Correr por la mañana").type)
        assertEquals(LocalDate(2026, 12, 9), c("pasado mañana dentista").due)
        assertEquals(LocalDate(2026, 12, 11), c("cena el viernes").due)
        assertEquals(LocalDate(2026, 12, 14), c("reunión el lunes").due)
        assertEquals(LocalDate(2027, 5, 12), c("revisión 12/05").due)
        assertEquals(LocalTime(18, 0), c("pagar luz a las 6 de la tarde").time)
        assertEquals(LocalDate(2026, 12, 7), c("enviar informe a las 18").due)
        assertEquals(LocalDate(2026, 12, 8), c("dentista a las 9").due)
        assertEquals(CaptureType.TASK, c("Comprar leche").type)
        assertEquals(CaptureType.NOTE, c("Idea: app de recetas").type)
        val l = c("mira esto www.ejemplo.es")
        assertEquals(CaptureType.LINK, l.type); assertEquals("https://www.ejemplo.es", l.url)
        assertEquals(listOf("uno", "dos", "tres"), Capture.split("- uno\n• dos; tres\n\n"))
    }

    @Test fun organizarRevisarYGuardar() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Assistant) }
        rule.onNodeWithTag("texto-organizar").performTextInput("Comprar pilas\nIdea para el viaje\nhttps://ejemplo.es/receta")
        rule.onNodeWithTag("organizar").performClick()
        rule.onNodeWithTag("organizado-2").assertExists()
        rule.onNodeWithTag("guardar-organizado").performClick()
        rule.onNodeWithText("Guardado: 3. El enlace está en Documentos › Enlaces.").assertExists()
        val d = store.data.value
        assertEquals(listOf("Comprar pilas"), d.tasks.map { it.title })
        // 9-dic: como Android, el enlace va a Documentos › Enlaces (antes se guardaba como nota).
        assertEquals(listOf("Idea para el viaje"), d.notes.map { it.title })
        assertEquals(listOf("https://ejemplo.es/receta"), d.docs.map { it.url })
    }

    @Test fun preguntarBuscaEnTodo() {
        val store = Store()
        store.saveNote(null, "Seguro del coche", "Póliza 1234, vence en marzo")
        store.addTask("Renovar seguro", null)
        val hits = DataSearch.search(store.data.value, "¿cuándo vence el seguro?")
        assertEquals("Seguro del coche", hits.first().title)
        assertTrue(hits.any { it.section == "Tareas" })
        assertTrue(DataSearch.search(store.data.value, "de la el").isEmpty())
        rule.setContent { AllThisIosApp(store, Screen.Assistant) }
        rule.onNodeWithText("Preguntar").performClick()
        rule.onNodeWithTag("pregunta").performTextInput("póliza")
        rule.onNodeWithText("Seguro del coche").assertExists()
    }
}
