package com.allthis.ios

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.Device
import com.allthis.ios.data.Note
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.Rec
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Screenshots
import com.allthis.ios.data.ShotTarget
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.saveShot
import com.allthis.ios.data.setNodeLocked
import com.allthis.ios.data.shotProblem
import com.allthis.ios.ui.SearchMemory
import kotlinx.datetime.LocalDateTime
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Capturas inteligentes (mind.screenshots) y bloqueo por nodo: reglas, datos y pulsando como una persona. */
class CapturasBloqueoTest {
    @get:Rule val rule = createComposeRule()
    private val now = LocalDateTime(2026, 12, 8, 12, 0)

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-capturas").toFile().path)
        Ocr.answer = null; Ocr.calls.clear()
        Device.photos = emptyList(); Device.written.clear(); Device.deleted.clear()
        Biometrics.available = "Face ID"; Biometrics.succeed = true; Biometrics.asked = 0
        Notifier.granted = true; Notifier.scheduled = emptyList()
        NodeLock.lockAll()
        SearchMemory.clear()
    }

    // ── Reglas de las capturas ──

    @Test fun gastoPorImporteYPalabrasDePago() {
        val d = Screenshots.propose("9:41\n87 %\nBizum enviado\nA Juan Pérez\nImporte 25,00 €\nConcepto: cena", now)
        assertEquals(ShotTarget.EXPENSE, d.target)
        assertEquals(2500L, d.cents)
        assertEquals("2026-12-08", d.date)
    }

    @Test fun documentoDeIdentidadYFactura() {
        val dni = Screenshots.propose("ESPAÑA\nDOCUMENTO NACIONAL DE IDENTIDAD\nAPELLIDOS\nGARCÍA", now)
        assertEquals(ShotTarget.DOCUMENT, dni.target)
        assertEquals("Identidad", dni.docCategory)
        val factura = Screenshots.propose("Iberdrola\nFactura de la luz\nTotal 54,20 €", now)
        assertEquals(ShotTarget.DOCUMENT, factura.target)
        assertEquals("Facturas", factura.docCategory)
    }

    @Test fun enlaceSinConfundirCorreos() {
        val d = Screenshots.propose("Receta de lentejas\nwww.recetas.es/lentejas", now)
        assertEquals(ShotTarget.LINK, d.target)
        assertEquals("https://www.recetas.es/lentejas", d.url)
        assertEquals("Receta de lentejas", d.title)
        assertEquals(ShotTarget.NOTE, Screenshots.propose("Escríbeme cuando puedas\nana@correo.com", now).target)
    }

    @Test fun tareaConFechaEscritaYBarraDeEstadoIgnorada() {
        val d = Screenshots.propose("9:41\nCita con el dentista el 15 de diciembre a las 10:00", now)
        assertEquals(ShotTarget.TASK, d.target)
        assertEquals("2026-12-15", d.date)
        assertEquals("10:00", d.time)
        // La hora de la barra de estado sola no convierte una captura en tarea.
        assertEquals(ShotTarget.NOTE, Screenshots.propose("12:30\nIdeas para el salón\nPintar de verde", now).target)
        assertEquals(ShotTarget.TASK, Screenshots.propose("Llamar al fontanero\npor la fuga", now).target)
    }

    @Test fun sinTextoSeProponeGuardarLaImagen() {
        val d = Screenshots.propose("9:41\n87 %", now)
        assertEquals(ShotTarget.DOCUMENT, d.target)
        assertTrue(d.text.isNotEmpty() || d.reason.contains("No se ha leído"))
        assertNotNull(shotProblem(d, withImage = false))
        assertNull(shotProblem(d, withImage = true))
    }

    @Test fun guardarCadaTipo() {
        val store = Store()
        store.saveShot(Screenshots.propose("Llamar al fontanero el martes", now), null)
        assertEquals("Llamar al fontanero el martes", store.data.value.tasks.single().title)
        store.saveShot(Screenshots.propose("Receta\nhttps://ejemplo.com/a", now), null)
        assertTrue(store.data.value.notes.single().body.startsWith("https://ejemplo.com/a"))
        val gasto = Screenshots.propose("Pago con tarjeta\nMercadona\nTotal 12,40 €", now)
        store.saveShot(gasto, null)
        val m = store.data.value.movements.single()
        assertEquals(1240L, m.cents); assertFalse(m.income); assertTrue(m.source.startsWith("captura:"))
        assertEquals("Escribe el importe del gasto.", shotProblem(gasto.copy(cents = null), false))
    }

    // ── Bloqueo por nodo: datos ──

    @Test fun mascaraQuitaLoProtegido() {
        val d = AppData(
            notes = listOf(Note("n", "Clave del wifi", "1234", createdAt = 1, updatedAt = 1)),
            tasks = listOf(TaskItem("t", "Comprar pan", createdAt = 1)),
            records = listOf(Rec(id = "m", kind = "med", title = "Ibuprofeno"), Rec(id = "p", kind = "plant", title = "Potos")),
            lockedNodes = listOf("mind.notes", "health.main"),
        )
        assertEquals(setOf("mind.notes", "health.main"), NodeLock.locked(d, emptySet()))
        assertEquals(setOf("health.main"), NodeLock.locked(d, setOf("mind.notes")))
        assertTrue(NodeLock.locked(d, emptySet(), canAuth = false).isEmpty())
        val v = NodeLock.mask(d, NodeLock.locked(d, emptySet()))
        assertTrue(v.notes.isEmpty())
        assertEquals(listOf("Potos"), v.records.map { it.title })
        assertEquals(1, v.tasks.size)
        assertTrue(DataSearch.search(v, "wifi", requireAll = true).isEmpty())
        assertTrue(DataSearch.search(v, "ibuprofeno", requireAll = true).isEmpty())
        assertEquals(1, DataSearch.search(d, "wifi", requireAll = true).size)
        assertEquals("health.main", NodeLock.nodeOfKind("med"))
    }

    @Test fun losAvisosNoEnsenanLoProtegido() {
        val d = AppData(remindersOn = true, tasks = listOf(TaskItem("t", "Análisis de sangre", due = "2026-12-09", createdAt = 1)))
        assertEquals("Análisis de sangre", ReminderPlan.plan(d, now).single().body)
        val oculto = ReminderPlan.plan(d.copy(lockedNodes = listOf("agenda.reminders")), now).single()
        assertFalse(oculto.body.contains("sangre"))
        assertTrue(oculto.body.contains("protegida") || oculto.body.contains("Ábrelo"))
    }

    // ── Pulsando como una persona ──

    private fun captura(nombre: String): String = File.createTempFile(nombre, ".jpg").apply { writeBytes(byteArrayOf(1, 2, 3, nombre.length.toByte())) }.path

    @Test fun capturaAGastoConLaImagenEnDocumentos() {
        Device.photos = listOf(captura("bizum"))
        Ocr.answer = { "Bizum enviado\nA Juan Pérez\nImporte 25,00 €" }
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Screenshots) }
        rule.onNodeWithTag("capturas-aviso-ios").assertExists()
        rule.onNodeWithTag("capturas-elegir").performClick()
        rule.waitUntil(3000) { rule.onAllNodesWithTag("captura-0").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("captura-motivo-0").assertExists()
        assertTrue(store.data.value.movements.isEmpty()) // nada se guarda sin confirmar
        rule.onNode(hasAnyAncestor(hasTestTag("captura-imagen-0")) and isToggleable()).performScrollTo().performClick()
        rule.onNodeWithTag("captura-guardar-0").performScrollTo().performClick()
        rule.waitUntil(3000) { rule.onAllNodesWithTag("captura-hecha-0").fetchSemanticsNodes().isNotEmpty() }
        val m = store.data.value.movements.single()
        assertEquals(2500L, m.cents)
        val doc = store.data.value.docs.single()
        assertTrue(doc.ocr.contains("Bizum"))
        assertEquals("captura:${doc.id}", m.source)
        assertTrue(Device.deleted.contains(Device.photos.single())) // la copia temporal se borra
    }

    @Test fun variasCapturasCambiarPropuestaYDescartar() {
        Device.photos = listOf(captura("uno"), captura("dos"))
        Ocr.answer = { p -> if ("uno" in p) "Ideas para el salón\nPintar de verde" else "Llamar al fontanero" }
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Screenshots) }
        rule.onNodeWithTag("capturas-elegir").performClick()
        rule.waitUntil(3000) { rule.onAllNodesWithTag("captura-1").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(2, Ocr.calls.size)
        // La primera se propone como nota; la persona la convierte en tarea.
        rule.onNode(hasAnyAncestor(hasTestTag("captura-tipo-0")) and androidx.compose.ui.test.hasText("Tarea")).performClick()
        rule.onNodeWithTag("captura-guardar-0").performScrollTo().performClick()
        rule.waitUntil(3000) { rule.onAllNodesWithTag("captura-hecha-0").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("Ideas para el salón", store.data.value.tasks.single().title)
        rule.onNodeWithTag("captura-descartar-1").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, store.data.value.tasks.size)
        assertTrue(store.data.value.notes.isEmpty() && store.data.value.docs.isEmpty())
    }

    @Test fun nodoProtegidoPideFaceIdYNoSaleEnElBuscador() {
        val store = Store().apply { saveNote(null, "Clave del wifi", "1234"); setNodeLocked("mind.notes", true) }
        Biometrics.succeed = false
        rule.setContent { AllThisIosApp(store, Screen.Search) }
        rule.onNodeWithTag("buscar-todo").performTextInput("wifi")
        rule.waitForIdle()
        rule.onNodeWithTag("sin-resultados").assertExists()
        rule.onNodeWithText("Clave del wifi").assertDoesNotExist()
    }

    @Test fun abrirNodoProtegidoYVolverABloquearAlSalir() {
        Store().apply { saveNote(null, "Clave del wifi", "1234"); setNodeLocked("mind.notes", true) }
        Biometrics.succeed = false
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Notes) }
        rule.waitForIdle()
        rule.onNodeWithTag("nodo-bloqueado").assertExists()
        rule.onNodeWithText("Clave del wifi").assertDoesNotExist()
        assertEquals(1, Biometrics.asked) // se pide al aparecer
        Biometrics.succeed = true
        rule.onNodeWithTag("desbloquear-nodo").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("nodo-bloqueado").assertDoesNotExist()
        rule.onNodeWithText("Clave del wifi").assertExists()
        Biometrics.succeed = false
        rule.runOnIdle { Biometrics.background!!.invoke() }
        rule.waitForIdle()
        rule.onNodeWithTag("nodo-bloqueado").assertExists()
    }

    @Test fun protegerYQuitarDesdeAjustes() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("proteger-secciones"))
        rule.onNodeWithTag("elegir-secciones").performClick()
        rule.waitForIdle()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("proteger-health.main"))
        rule.onNode(hasAnyAncestor(hasTestTag("proteger-health.main")) and isToggleable()).performClick()
        rule.waitForIdle()
        assertEquals(listOf("health.main"), Store().data.value.lockedNodes)
        assertEquals(0, Biometrics.asked) // proteger no pide nada
        Biometrics.succeed = false
        rule.onNode(hasAnyAncestor(hasTestTag("proteger-health.main")) and isToggleable()).performClick()
        rule.waitForIdle()
        assertEquals(1, Biometrics.asked)
        assertEquals(listOf("health.main"), store.data.value.lockedNodes) // sin Face ID no se quita
        Biometrics.succeed = true
        rule.onNode(hasAnyAncestor(hasTestTag("proteger-health.main")) and isToggleable()).performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.lockedNodes.isEmpty())
    }
}
