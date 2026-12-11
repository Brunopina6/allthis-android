package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.allthis.core.common.modules.NodeIds
import com.allthis.core.common.modules.NodeTree
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.AppleReminders
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.CaptureSource
import com.allthis.ios.data.CarLog
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.ExpenseCapture
import com.allthis.ios.data.ExpenseDrop
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.Inboxes
import com.allthis.ios.data.Links
import com.allthis.ios.data.OwnNodes
import com.allthis.ios.data.ShortcutChoice
import com.allthis.ios.data.Store
import com.allthis.ios.ui.CaptureGuide
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Correcciones de la revisión de la 0.14: los avisos de Wallet y Kutxabank van en un atajo aparte (no dentro del compartido de
 * Apple Pay), el atajo de respaldo se anuncia con su nombre real y sin prometer la automatización, el historial de notificaciones
 * no promete leer los avisos de otras apps, sin comparaciones con Android y recetas con la ruta de iOS 27. Datos ficticios.
 */
class Revision014Test {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-revision-014").toFile().path)
        Biometrics.available = "Face ID"; Biometrics.succeed = true; Biometrics.asked = 0; Biometrics.appInForeground = true
        AppleReminders.reset(); Inboxes.reset(); AppTriggers.reset(); HostEnv.reset(); ExpenseDrop.reset()
        Clipboard.text = null; Links.opened = null
    }

    @After fun despues() {
        AppleReminders.reset(); Inboxes.reset(); AppTriggers.reset(); HostEnv.reset(); ExpenseDrop.reset()
    }

    private fun textOf(tag: String): String {
        fun all(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            (if (n.config.contains(SemanticsProperties.Text)) n.config[SemanticsProperties.Text].map { it.text } else emptyList()) + n.children.flatMap { all(it) }
        return all(rule.onNodeWithTag(tag).fetchSemanticsNode()).joinToString(" ")
    }

    // ───────────── 1. Avisos en un atajo aparte ─────────────

    @Test fun losAvisosNoVanDentroDelAtajoDeApplePay() {
        for (src in listOf(CaptureSource.WALLET, CaptureSource.KUTXABANK)) {
            for (lc in listOf(true, false)) {
                val all = CaptureGuide.steps(src, lc).joinToString("\n")
                assertFalse(all.contains(ExpenseCapture.sharedShortcutName), "$src: $all")
                assertFalse(all.contains("abre el que añadiste"), src)
                assertTrue(all.contains("crea otro atajo"), src)
                assertTrue(all.contains("› Automatización"), src)
            }
        }
        assertTrue(CaptureGuide.steps(CaptureSource.WALLET, lc = true).any { it.contains(CaptureGuide.walletShortcutName) })
        assertTrue(CaptureGuide.steps(CaptureSource.KUTXABANK, lc = true).any { it.contains(CaptureGuide.kutxabankShortcutName) })
        assertNotEquals(CaptureGuide.walletShortcutName, ExpenseCapture.sharedShortcutName)
        assertNotEquals(CaptureGuide.kutxabankShortcutName, ExpenseCapture.sharedShortcutName)
    }

    @Test fun conElAtajoCompartidoNoSeVuelvenAAnadirAcciones() {
        val steps = CaptureGuide.steps(CaptureSource.TRANSACTION, lc = true)
        // Lo primero: si ya está el compartido, abrirlo y corregir su automatización, sin añadir acciones.
        assertTrue(steps.first().contains("Si ya añadiste el atajo «${ExpenseCapture.sharedShortcutName}»"), steps.first())
        assertTrue(steps.first().contains("ni le añadas acciones"), steps.first())
        assertFalse(steps.joinToString("\n").contains("abre el que añadiste"))
    }

    // ───────────── 2. Atajo de respaldo ─────────────

    @Test fun elAtajoDeRespaldoSeAnunciaConSuNombreYSinPasosDeIos27() {
        AppleReminders.access = CalAccess.GRANTED
        ExpenseDrop.bundled = "/ficticio/${ExpenseCapture.bundledShortcutName}.shortcut"
        assertEquals(ShortcutChoice.Bundled, ExpenseCapture.shortcutChoice("", hasBundled = true, shared = ""))
        assertNotEquals(ExpenseCapture.sharedShortcutName, ExpenseCapture.bundledShortcutName)
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.BankCapture) }
        rule.waitForIdle()
        val origin = textOf("captura-atajo-origen")
        assertTrue(origin.contains(ExpenseCapture.bundledShortcutName), origin)
        assertFalse(origin.contains(ExpenseCapture.sharedShortcutName), origin)
        assertTrue(textOf("captura-atajo-respaldo").contains("Hacerlo a mano"))
        // Sin los pasos de iOS 27 (activar la automatización que quizá no trae) y con la receta a mano abierta.
        rule.onNodeWithTag("captura-atajo-pasos").assertDoesNotExist()
        rule.onNodeWithTag("captura-pasos").assertExists()
    }

    // ───────────── 3. Historial de notificaciones ─────────────

    @Test fun elHistorialDeNotificacionesNoPrometeLeerLasDeOtrasApps() {
        val n = NodeTree.byId("auto.notifications")!!
        val planned = OwnNodes.plannedOf(n).joinToString("\n")
        assertFalse(planned.contains("Guardar avisos con permiso explícito"), planned)
        assertTrue(planned.contains("AllThis"), planned)
        assertTrue(OwnNodes.iosLimits.getValue("auto.notifications").contains("otras apps"))
        assertEquals("Previsto", IosAvailability.statusLabel("auto.notifications"))
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Area(NodeIds.AREA_AUTOMATIONS)) }
        rule.waitForIdle()
        rule.onNodeWithText(n.name).performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(textOf("nodo-limite").contains("otras apps"))
        rule.onNodeWithText("• Guardar avisos con permiso explícito").assertDoesNotExist()
    }

    // ───────────── 4. Sin funciones de Android en apartados del iPhone ─────────────

    @Test fun escanerYLimpiezaEnsenanLoDelIphone() {
        val scanner = OwnNodes.functionsOf(NodeTree.byId("files.scanner")!!).joinToString("\n")
        assertFalse(scanner.contains("Google"), scanner)
        assertTrue(scanner.contains("iOS"), scanner)
        val clean = OwnNodes.functionsOf(NodeTree.byId("tools.cleandroid")!!).joinToString("\n")
        assertFalse(clean.contains("APK") || clean.contains("Acceso de uso"), clean)
    }

    // ───────────── 7. Recetas con la ruta de iOS 27 ─────────────

    @Test fun lasRecetasDelCocheTienenLaRutaDeIos27() {
        for (g in listOf(CarLog.GUIDE_CARPLAY, CarLog.GUIDE_BLUETOOTH, CarLog.GUIDE_FOCUS)) {
            val all = CarLog.steps(g, action = false).joinToString("\n")
            assertTrue(all.contains("crea un atajo › Automatización"), g)
            assertTrue(all.contains("iOS 26 o anterior"), g)
            // «Nueva automatización en blanco» solo como paso de iOS 26 o anterior.
            all.lines().filter { it.contains("Nueva automatización en blanco") }.forEach { assertTrue(it.contains("iOS 26 o anterior"), it) }
        }
    }
}
