package com.allthis.ios

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.AppleReminders
import com.allthis.ios.data.BackgroundRefresh
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.ExpenseDrop
import com.allthis.ios.data.FolderPick
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.Inboxes
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.InstallModes
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.WidgetFeed
import com.allthis.ios.data.WidgetFolder
import com.allthis.ios.data.setWidgetFolder
import com.allthis.ios.data.setWidgetOn
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.plus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Revisión de Inicio y ajustes (dos revisores, 10-dic): el rato en segundo plano no toca nada si los datos no se pueden leer (iPhone
 * bloqueado), los avisos y el widget se calculan después de los buzones, el widget lleva fechas (no solo «mañana») y apagarlo o
 * cambiar de carpeta deja el archivo anterior neutro.
 */
class PlanInicioRevisionTest {
    @get:Rule val rule = createComposeRule()

    private val direct = HostInfo(InstallMode.DIRECT, iosVersion = "27.0", declared = InstallModes.keysOfInterest.toSet())
    private val ahora = LocalDateTime(2026, 12, 10, 22, 0)
    private lateinit var dir: File

    @Before fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-inicio-rev").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        HostEnv.reset(); WidgetFolder.reset(); ExpenseDrop.reset(); AppleReminders.reset(); Inboxes.reset(); AppTriggers.reset()
        Notifier.schedules = 0
    }

    @After fun recoger() {
        rule.waitForIdle()
        HostEnv.reset(); AppleReminders.reset(); Inboxes.reset(); AppTriggers.reset(); ExpenseDrop.reset()
    }

    // ───────────── 1 y 5. iPhone bloqueado: no se toca nada ─────────────

    @Test fun conElIphoneBloqueadoNiSiquieraSeCreaElAlmacen() {
        var r = ""
        BackgroundRefresh.start(dataReadable = false, store = { fail("no se debe abrir el almacén con el iPhone bloqueado") }, now = ahora) { r = it }
        assertEquals(BackgroundRefresh.SKIP_LOCKED, r)
        assertEquals(0, Notifier.schedules, "no se quitan ni se ponen avisos")
    }

    @Test fun conLosDatosSinAbrirNoSeQuitanAvisosNiSePierdenGastos() {
        // El archivo de datos no se puede leer (como con NSFileProtectionComplete y el iPhone bloqueado): el almacén empieza vacío.
        File(dir, Store.FILE).mkdirs()
        val store = Store()
        assertTrue(store.loadProblem != null)
        // La acción «Registrar gasto en AllThis» dejó un gasto (su archivo sí se puede leer bloqueado).
        val t = Store.now() - 60_000
        ExpenseDrop.put("gasto-1.json", """{"v":1,"tipo":"gasto","fuente":"transaccion","importe":"8,90 €","comercio":"REPSOL","creado":"$t"}""", t)
        var r = ""
        BackgroundRefresh.run(store, ahora) { r = it }
        assertEquals(BackgroundRefresh.SKIP_NO_DATA, r)
        assertEquals(0, Notifier.schedules, "no se recalculan los avisos con los datos vacíos (quitaría los pendientes)")
        assertEquals(listOf("gasto-1.json"), ExpenseDrop.pending().map { it.name }, "el gasto sigue en su archivo")
        assertTrue(ExpenseDrop.scrubbed.isEmpty() && ExpenseDrop.done.isEmpty() && ExpenseDrop.failed.isEmpty())
        assertEquals(0, store.data.value.bgRefresh.runs)
    }

    // ───────────── 3. Avisos y widget después de los buzones ─────────────

    @Test fun losAvisosSeCalculanCuandoTerminanLosBuzones() {
        val store = Store()
        AppleReminders.access = CalAccess.GRANTED
        Inboxes.prepare(store, "bandeja") {}
        val list = store.data.value.reminderListIds.getValue("bandeja")
        AppleReminders.putInbox(list, "Llamar al médico mañana", "", Store.now())
        AppleReminders.holdPending = true
        val antes = Notifier.schedules
        var r: String? = null
        BackgroundRefresh.run(store, ahora) { r = it }
        assertNull(r, "espera a Recordatorios")
        assertEquals(antes, Notifier.schedules, "los avisos no se calculan con los datos de antes de leer los buzones")
        AppleReminders.flushPending()
        val res = r ?: fail("no terminó")
        assertTrue(res.startsWith("buzones avisos"), res)
        assertTrue(store.data.value.records.any { it.kind == "inbox" }, "lo del buzón ya está guardado cuando se calculan los avisos")
        assertTrue(Notifier.schedules > antes)
        assertEquals(1, store.data.value.bgRefresh.runs)
    }

    @Test fun siRecordatoriosNoContestaSeSigueUnaSolaVez() {
        val store = Store()
        AppleReminders.access = CalAccess.GRANTED
        Inboxes.prepare(store, "bandeja") {}
        AppleReminders.holdPending = true
        val results = mutableListOf<String>()
        val seguir = BackgroundRefresh.run(store, ahora) { results += it }
        seguir()
        AppleReminders.flushPending()
        seguir()
        assertEquals(1, results.size, results.toString())
        assertTrue("buzones=sin-respuesta" in results.single())
        assertEquals(1, store.data.value.bgRefresh.runs)
    }

    // ───────────── 2 y 6. El widget lleva fechas ─────────────

    private fun datos(): AppData {
        val hoy = ahora.date
        return AppData(
            tasks = listOf(
                TaskItem("t0", "Atrasada", hoy.plus(-2, DateTimeUnit.DAY).toString(), createdAt = 0),
                TaskItem("t1", "Pagar la luz", hoy.plus(1, DateTimeUnit.DAY).toString(), createdAt = 0),
                TaskItem("t2", "Dentista", hoy.plus(3, DateTimeUnit.DAY).toString(), createdAt = 0),
                TaskItem("t3", "Muy lejos", hoy.plus(30, DateTimeUnit.DAY).toString(), createdAt = 0),
                TaskItem("t4", "Ejemplo", hoy.plus(1, DateTimeUnit.DAY).toString(), createdAt = 0, isDemo = true),
            ),
            events = listOf(CountdownEvent("e1", "Viaje", hoy.toString(), hoy.plus(1, DateTimeUnit.DAY).toString())),
        )
    }

    @Test fun elWidgetLlevaFechasParaContarLosDias() {
        val b = WidgetFeed.build(datos(), ahora, direct)
        val j = Json.parseToJsonElement(b.text).jsonObject
        assertEquals(2, j["v"]!!.jsonPrimitive.int)
        assertEquals("2026-12-10", j["dia"]!!.jsonPrimitive.content)
        assertEquals("2026-12-17", j["hasta"]!!.jsonPrimitive.content)
        val bloques = j["bloques"]!!.jsonArray.associateBy { it.jsonObject["id"]!!.jsonPrimitive.content }
        val hoy = bloques.getValue("hoy").jsonObject
        // Atrasadas como de hoy; mañana y dentro de 3 días; lo de dentro de un mes y lo de ejemplo, no.
        val porDia = hoy["porDia"]!!.jsonObject.mapValues { it.value.jsonPrimitive.int }
        assertEquals(mapOf("2026-12-10" to 1, "2026-12-11" to 1, "2026-12-13" to 1), porDia)
        val tareas = hoy["tareas"]!!.jsonArray.map { it.jsonObject["t"]!!.jsonPrimitive.content to it.jsonObject["fecha"]!!.jsonPrimitive.content }
        assertEquals(listOf("Atrasada" to "2026-12-10", "Pagar la luz" to "2026-12-11"), tareas, "títulos solo de hoy y mañana")
        val fechas = bloques.getValue("cuentas").jsonObject["fechas"]!!.jsonArray.map { it.jsonObject["fecha"]!!.jsonPrimitive.content }
        assertEquals(listOf("2026-12-11"), fechas)
        // Al cambiar de día cambia la huella: el archivo se reescribe aunque no cambie nada más.
        assertFalse(b.hash == WidgetFeed.build(datos(), LocalDateTime(2026, 12, 11, 8, 0), direct).hash)
        // Con el bloqueo de AllThis: fechas sí, títulos no.
        val sin = WidgetFeed.build(datos().copy(lockOn = true), ahora, direct).text
        assertFalse("Pagar la luz" in sin || "Viaje" in sin)
        assertTrue("2026-12-11" in sin)
        // El script cuenta con la fecha de hoy y avisa si el archivo es de otro día.
        val s = WidgetFeed.script
        assertTrue("porDia" in s && "fechas" in s && "Datos del " in s && "datos.apagado" in s)
    }

    // ───────────── 4. Apagar el widget o cambiar de carpeta deja el archivo neutro ─────────────

    @Test fun apagarElWidgetDejaElArchivoNeutro() {
        val store = Store()
        store.addTask("Pagar la luz", ahora.date.toString())
        store.setWidgetOn(true); store.setWidgetFolder(FolderPick("marca", "Scriptable"))
        assertEquals("escrito", WidgetFeed.refresh(store, ahora, direct))
        assertTrue("Pagar la luz" in WidgetFolder.written.getValue("marca/allthis-widget.json"))
        store.setWidgetOn(false)
        assertEquals("vaciado", WidgetFeed.refresh(store, ahora, direct))
        val f = Json.parseToJsonElement(WidgetFolder.written.getValue("marca/allthis-widget.json")).jsonObject
        assertTrue(f["apagado"]!!.jsonPrimitive.boolean)
        assertTrue(f["bloques"]!!.jsonArray.isEmpty())
        assertFalse("Pagar" in f.toString())
        // Una sola vez: después no se vuelve a escribir.
        WidgetFolder.written.clear()
        assertEquals("apagado", WidgetFeed.refresh(store, ahora, direct))
        assertTrue(WidgetFolder.written.isEmpty())
    }

    @Test fun cambiarUOlvidarLaCarpetaVaciaLaAnterior() {
        val store = Store()
        store.addTask("Pagar la luz", ahora.date.toString())
        store.setWidgetOn(true); store.setWidgetFolder(FolderPick("vieja", "Scriptable"))
        WidgetFeed.refresh(store, ahora, direct)
        assertEquals(true, WidgetFeed.changeFolder(store, FolderPick("nueva", "Otra"), direct))
        assertFalse("Pagar" in WidgetFolder.written.getValue("vieja/allthis-widget.json"))
        assertEquals("nueva", store.data.value.widget.folderBookmark)
        WidgetFeed.refresh(store, ahora, direct)
        assertTrue("Pagar" in WidgetFolder.written.getValue("nueva/allthis-widget.json"))
        WidgetFolder.failWith = "sin acceso"
        assertEquals(false, WidgetFeed.changeFolder(store, null, direct))
        assertEquals("", store.data.value.widget.folderBookmark)
        assertNull(WidgetFeed.changeFolder(store, null, direct))
    }

    @Test fun pantallaApagarElWidget() {
        val store = Store()
        store.addTask("Pagar la luz", com.allthis.ios.data.Format.today().toString())
        store.setWidgetFolder(FolderPick("marca", "Scriptable"))
        store.setWidgetOn(true)
        rule.setContent { AllThisIosApp(store, Screen.Widget) }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("widget-apagar-nota").fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(5000) { WidgetFolder.written["marca/allthis-widget.json"]?.contains("Pagar la luz") == true }
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("widget-activar"))
        rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag("widget-activar"))).performClick()
        rule.waitForIdle()
        assertFalse(store.data.value.widget.on)
        assertFalse("Pagar la luz" in WidgetFolder.written.getValue("marca/allthis-widget.json"))
    }
}
