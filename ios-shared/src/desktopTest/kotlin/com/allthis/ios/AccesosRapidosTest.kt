package com.allthis.ios

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Store
import com.allthis.ios.data.setNodeLocked
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Accesos rápidos del icono de Android en el iPhone: icono (Swift) y enlaces allthis:// para Atajos. */
class AccesosRapidosTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-accesos").toFile().path)
        Biometrics.available = "Face ID"; Biometrics.succeed = true; Biometrics.asked = 0
        NodeLock.lockAll()
        IncomingLinks.consume()
    }

    @After fun recoger() {
        rule.waitForIdle()
        IncomingLinks.consume()
    }

    @Test fun enlacesDeLosAccesos() {
        assertEquals(Incoming.Open(IncomingLinks.OPEN_SEARCH), IncomingLinks.parse("allthis://buscar"))
        assertEquals(Incoming.Open("tools.qr"), IncomingLinks.parse("allthis://qr/"))
        assertEquals(Incoming.Open("tools.translate"), IncomingLinks.parse("ALLTHIS://Traducir"))
        // 10-dic (plan 3.6): «Añadir» abre «¿Qué quieres añadir?», como en Android; «hoy», el Inicio.
        assertEquals(Incoming.Open(IncomingLinks.OPEN_QUICK_ADD), IncomingLinks.parse("allthis://nuevo"))
        assertEquals(Incoming.Open(IncomingLinks.OPEN_HOME), IncomingLinks.parse("allthis://hoy"))
        assertEquals(Incoming.Open("mind.inbox"), IncomingLinks.parse("allthis://abrir?seccion=mind.inbox"))
        assertEquals(Incoming.Open("garage.fuel"), IncomingLinks.parse("allthis://abrir?seccion=garage.fuel"))
        assertEquals(Incoming.Open("garage.fuel"), IncomingLinks.parse("allthis://abrir/garage.fuel"))
        assertEquals(Incoming.Open("mind.notes"), IncomingLinks.parse("allthis://abrir?secci%C3%B3n=MIND.NOTES"))
        // Sin sección o con algo que no es un id: se explica y no se abre nada.
        assertIs<Incoming.Invalid>(IncomingLinks.parse("allthis://abrir"))
        assertIs<Incoming.Invalid>(IncomingLinks.parse("allthis://abrir?seccion=../../etc"))
        assertIs<Incoming.Invalid>(IncomingLinks.parse("allthis://abrir?seccion=" + "a".repeat(200)))
        // Los de antes siguen igual.
        assertIs<Incoming.Park>(IncomingLinks.parse("allthis://aparcar"))
        assertNull(IncomingLinks.parse("https://buscar"))
    }

    @Test fun cadaAccesoVaASuPantalla() {
        assertEquals(Screen.Search, IosAvailability.screenFor(Incoming.Open(IncomingLinks.OPEN_SEARCH)))
        assertEquals(Screen.QrRead, IosAvailability.screenFor(Incoming.Open("tools.qr")))
        assertEquals(Screen.Translate, IosAvailability.screenFor(Incoming.Open("tools.translate")))
        assertEquals(Screen.Records("mind.inbox"), IosAvailability.screenFor(Incoming.Open("mind.inbox")))
        assertEquals(Screen.Fuel, IosAvailability.screenFor(Incoming.Open("garage.fuel")))
        // Sección que no existe: vista de enlace no válido con el motivo.
        val nada = IosAvailability.screenFor(Incoming.Open("tools.inventada"))
        assertIs<Screen.Incoming>(nada); assertIs<Incoming.Invalid>(nada.item)
        // 0.14: «Gastos desde avisos del banco» lleva a la captura automática (antes, «no disponible en iPhone»).
        assertEquals(Screen.BankCapture, IosAvailability.screenFor(Incoming.Open("finance.bank")))
        // El resto de enlaces siguen con su vista previa.
        assertEquals(Screen.Incoming(Incoming.Capture("hola")), IosAvailability.screenFor(Incoming.Capture("hola")))
    }

    @Test fun abrirDesdeEnlaceEnLaApp() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Home) }
        rule.waitForIdle()
        rule.runOnIdle { assertTrue(IncomingLinks.handle("allthis://buscar")) }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("buscar-todo").fetchSemanticsNodes().isNotEmpty() }
        rule.runOnIdle { IncomingLinks.handle("allthis://nuevo") }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("rapido-note").fetchSemanticsNodes().isNotEmpty() }
        rule.runOnIdle { IncomingLinks.handle("allthis://abrir?seccion=mind.inbox") }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("bandeja-dictar").fetchSemanticsNodes().isNotEmpty() }
        rule.runOnIdle { IncomingLinks.handle("allthis://abrir?seccion=tools.inventada") }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("enlace-no-valido").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(store.data.value.records.isEmpty())
    }

    @Test fun seccionProtegidaSiguePidiendoFaceId() {
        Store().apply { saveNote(null, "Clave del wifi", "1234"); setNodeLocked("mind.notes", true) }
        Biometrics.succeed = false
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Home) }
        rule.waitForIdle()
        rule.runOnIdle { IncomingLinks.handle("allthis://abrir?seccion=mind.notes") }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("nodo-bloqueado").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Clave del wifi").assertDoesNotExist()
    }

    @Test fun laPantallaDeAtajosLosExplica() {
        rule.setContent { AllThisIosApp(Store(), Screen.Shortcuts) }
        rule.waitForIdle()
        rule.onNodeWithTag("atajo-accesos").performScrollTo()
        // 10-dic (plan 3.6): la tarjeta de accesos de la pantalla de inicio también enseña allthis://buscar; se mira la de siempre.
        rule.onNode(hasText("allthis://buscar") and hasAnyAncestor(hasTestTag("atajo-accesos"))).assertExists()
        rule.onNodeWithText("allthis://abrir?seccion=garage.fuel").assertExists()
    }
}
