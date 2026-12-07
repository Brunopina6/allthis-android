package com.allthis.ios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.Languages
import com.allthis.ios.data.Store
import com.allthis.ios.data.Translator
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Traductor (en el ordenador, la traducción de Apple se simula). */
class TranslateTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-translate").toFile().path)
        Translator.calls.clear(); Translator.detected = "es"; Translator.answer = { t, _, to -> "[$to] $t" }
    }

    @Test fun codigosDeIdioma() {
        assertEquals("en", Languages.normalize("en-US"))
        assertEquals("zh-Hans", Languages.normalize("zh-Hans"))
        assertEquals("zh-Hant", Languages.normalize("zh_TW"))
        assertEquals("pt", Languages.normalize("pt-BR"))
        assertNull(Languages.normalize("xx"))
        assertNull(Languages.normalize(null))
    }

    @Test fun traducirDetectandoYCambiarIdioma() {
        rule.setContent { AllThisIosApp(Store(), Screen.Translate) }
        rule.onNodeWithTag("texto-traducir").performTextInput("Hola, ¿qué tal?")
        rule.onNodeWithText("Detectado: Español").assertExists()
        rule.onNodeWithTag("traducir").performClick()
        rule.onNodeWithTag("traduccion").assertExists()
        rule.onNodeWithText("[en] Hola, ¿qué tal?").assertExists()
        // Sin idioma de origen elegido, se deja que lo detecte la traducción de Apple.
        assertEquals(Triple("Hola, ¿qué tal?", null, "en"), Translator.calls.single())

        rule.onNodeWithTag("hacia").performClick()
        rule.onNodeWithTag("idioma-fr").performClick()
        rule.onNodeWithTag("traducir").performClick()
        assertEquals("fr", Translator.calls.last().third)

        // Intercambiar: la traducción pasa a ser el texto y se invierten los idiomas.
        rule.onNodeWithContentDescription("Intercambiar idiomas").performClick()
        rule.onNodeWithText("[fr] Hola, ¿qué tal?").assertExists()
        rule.onNodeWithTag("traducir").performClick()
        assertEquals(Triple("[fr] Hola, ¿qué tal?", "fr", "es"), Translator.calls.last())
    }

    @Test fun avisaSiFallaOYaEstaEnEseIdioma() {
        Translator.answer = { _, _, _ -> null }
        Translator.error = "No se pudo traducir. Si iOS pidió descargar el idioma, acepta la descarga y vuelve a intentarlo."
        rule.setContent { AllThisIosApp(Store(), Screen.Translate) }
        rule.onNodeWithTag("texto-traducir").performTextInput("Good morning")
        Translator.detected = "en"
        rule.onNodeWithTag("hacia").performClick()
        rule.onNodeWithTag("idioma-es").performClick()
        rule.onNodeWithTag("traducir").performClick()
        rule.onNodeWithTag("mensaje-traductor").assertExists()
        rule.onNodeWithText(Translator.error).assertExists()

        rule.onNodeWithTag("desde").performClick()
        rule.onNodeWithTag("idioma-es").performClick()
        rule.onNodeWithTag("traducir").performClick()
        rule.onNodeWithText("El texto ya está en Español.").assertExists()
    }
}
