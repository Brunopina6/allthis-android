package com.allthis.ios

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.FileIo
import com.allthis.ios.res.Res
import com.allthis.ios.res.allDrawableResources
import com.allthis.ios.ui.AtajoGuia
import com.allthis.ios.ui.AtajoGuiaDesplegable
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.getDrawableResourceBytes
import org.jetbrains.compose.resources.getSystemResourceEnvironment
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Guía del atajo de gastos dentro de Captura automática de gastos (11-dic). */
@OptIn(ExperimentalResourceApi::class)
class AtajoGuiaTest {
    @get:Rule val rule = createComposeRule()

    private val nombres = (0..17).map { "guia_atajo_" + it.toString().padStart(2, '0') }

    @Before fun limpiar() {
        FileIo.previewedBytes = null
        Clipboard.text = null
    }

    private fun mostrar() = rule.setContent { Column(Modifier.verticalScroll(rememberScrollState())) { AtajoGuiaDesplegable() } }

    @Test fun plegadaNoEnsenaLosPasos() {
        mostrar()
        rule.onNodeWithText("Guía paso a paso (con capturas)").assertIsDisplayed()
        rule.onNodeWithTag("guia-atajo-contenido").assertDoesNotExist()
        for (n in 0..16) rule.onNodeWithTag("guia-paso-$n").assertDoesNotExist()
        rule.onNodeWithTag("guia-atajo-pdf").assertDoesNotExist()
    }

    @Test fun alPulsarSeVenLos17Pasos() {
        mostrar()
        rule.onNodeWithTag("guia-atajo-abrir").performClick()
        // Una parte abierta cada vez (al principio, el paso 0): se recorren todas.
        AtajoGuia.partes.forEachIndexed { i, parte ->
            if (i > 0) rule.onNodeWithTag("guia-parte-${parte.clave}-abrir").performScrollTo().performClick()
            for (p in parte.pasos) {
                rule.onNodeWithTag("guia-paso-${p.num}").performScrollTo().assertIsDisplayed()
                if (p.ojo != null) rule.onNodeWithTag("guia-ojo-${p.num}").assertExists()
                p.capturas.indices.forEach { k -> rule.onNodeWithTag("guia-paso-${p.num}-captura-$k").assertExists() }
            }
            if (parte.formato != null) rule.onNodeWithTag("guia-formato").assertExists()
            AtajoGuia.partes.filter { it !== parte }.flatMap { it.pasos }.forEach { rule.onNodeWithTag("guia-paso-${it.num}").assertDoesNotExist() }
        }
        assertEquals(listOf(2, 7, 9, 11), AtajoGuia.pasos.filter { it.ojo != null }.map { it.num })
        rule.onNodeWithTag("guia-paso-17").assertDoesNotExist()
        rule.onNodeWithTag("guia-cierre-parte5").assertExists()
        // «Si algo no va», con el aviso de «Detectado».
        rule.onNodeWithTag("guia-problemas-lista").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("He pagado y no aparece").assertExists()
        rule.onNodeWithText("El gasto sale como «Detectado»").assertExists()
        // Se vuelve a plegar.
        rule.onNodeWithTag("guia-atajo-plegar").performScrollTo().performClick()
        rule.onNodeWithTag("guia-paso-0").assertDoesNotExist()
    }

    @Test fun cadaParteSePliega() {
        mostrar()
        rule.onNodeWithTag("guia-atajo-abrir").performClick()
        rule.onNodeWithTag("guia-paso-0").assertExists()
        // «Siguiente» abre la parte siguiente y cierra la actual.
        rule.onNodeWithTag("guia-parte-preparar-siguiente").performScrollTo().performClick()
        rule.onNodeWithTag("guia-paso-0").assertDoesNotExist()
        for (n in 1..5) rule.onNodeWithTag("guia-paso-$n").assertExists()
        // Abrir otra parte cierra la que estaba abierta; pulsarla otra vez la pliega.
        rule.onNodeWithTag("guia-parte-parte3-abrir").performScrollTo().performClick()
        for (n in 8..12) rule.onNodeWithTag("guia-paso-$n").assertExists()
        for (n in listOf(1, 5, 7, 13)) rule.onNodeWithTag("guia-paso-$n").assertDoesNotExist()
        rule.onNodeWithTag("guia-parte-parte3-abrir").performScrollTo().performClick()
        for (n in 0..16) rule.onNodeWithTag("guia-paso-$n").assertDoesNotExist()
        rule.onNodeWithTag("guia-parte-parte5-siguiente").assertDoesNotExist()
        rule.onNodeWithTag("guia-problemas-abrir").performScrollTo().performClick()
        rule.onNodeWithTag("guia-problemas-lista").assertDoesNotExist()
    }

    @Test fun capturaEnGrandeYCopiar() {
        mostrar()
        rule.onNodeWithTag("guia-atajo-abrir").performClick()
        rule.onNodeWithTag("guia-parte-parte3-abrir").performScrollTo().performClick()
        rule.onNodeWithTag("guia-paso-8-copiar").performScrollTo().assertTextContains("Copiar").performClick()
        assertEquals("AT|gasto|", Clipboard.text)
        rule.onNodeWithTag("guia-paso-8-copiar").assertTextContains("Copiado")
        rule.onNodeWithTag("guia-parte-parte1-abrir").performScrollTo().performClick()
        rule.onNodeWithTag("guia-paso-1-captura-0").performScrollTo().performClick()
        rule.onNodeWithTag("guia-captura-grande").assertExists()
        rule.onNodeWithTag("guia-captura-cerrar").performClick()
        rule.onNodeWithTag("guia-captura-grande").assertDoesNotExist()
    }

    @Test fun abreElPdfEnLaVistaPrevia() {
        mostrar()
        rule.onNodeWithTag("guia-atajo-abrir").performClick()
        rule.onNodeWithTag("guia-atajo-pdf").performScrollTo().performClick()
        rule.waitUntil(10_000) { FileIo.previewedBytes != null }
        val (nombre, bytes) = FileIo.previewedBytes!!
        assertEquals(AtajoGuia.pdfNombre, nombre)
        assertEquals("%PDF-", bytes.copyOfRange(0, 5).decodeToString())
        rule.onNodeWithTag("guia-atajo-pdf-error").assertDoesNotExist()
    }

    @Test fun losRecursosExisten() = runBlocking {
        val todos = Res.allDrawableResources
        for (n in nombres) {
            assertTrue(n in todos, "falta el recurso $n")
            val b = Res.readBytes("drawable/$n.jpg")
            assertTrue(b.size > 10_000 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte(), "$n no es una imagen JPEG")
        }
        val pdf = Res.readBytes(AtajoGuia.pdfRuta)
        assertEquals("%PDF-", pdf.copyOfRange(0, 5).decodeToString())
        // Los 17 pasos (0…16), cada captura usada una sola vez y todas las de la guía en algún paso.
        assertEquals((0..16).toList(), AtajoGuia.pasos.map { it.num })
        val usadas = AtajoGuia.pasos.flatMap { it.capturas }
        assertEquals(usadas.size, usadas.toSet().size)
        assertEquals(nombres.map { todos.getValue(it) }.toSet(), usadas.toSet())
        assertEquals(6, AtajoGuia.partes.size)
        assertTrue(AtajoGuia.problemas.size >= 7)
        assertTrue(AtajoGuia.problemas.any { "Detectado" in it.first })
        // Las capturas se cargan como en la app (bytes del recurso → imagen), sin la caché global de painterResource.
        val img = getDrawableResourceBytes(getSystemResourceEnvironment(), todos.getValue(nombres.first())).decodeToImageBitmap()
        assertEquals(600, img.width)
        assertEquals(1233, img.height)
    }
}
