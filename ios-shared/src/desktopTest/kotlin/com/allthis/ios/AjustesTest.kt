package com.allthis.ios

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.allthis.core.designsystem.theme.AppThemes
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.core.designsystem.theme.ThemeTints
import com.allthis.ios.data.AndroidPrefs
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Countdowns
import com.allthis.ios.data.Demo
import com.allthis.ios.data.Device
import com.allthis.ios.data.HomeSections
import com.allthis.ios.data.Links
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.NotificationActions
import com.allthis.ios.data.Prefs
import com.allthis.ios.data.PrivacyCover
import com.allthis.ios.data.QrDevice
import com.allthis.ios.data.Snooze
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.Tasks
import com.allthis.ios.data.addDemo
import com.allthis.ios.data.removeDemo
import com.allthis.ios.data.setModuleOn
import com.allthis.ios.data.setPinnedNode
import com.allthis.ios.data.setSimpleMode
import com.allthis.ios.ui.homeTiles
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ajustes de Android en el iPhone: perfil, apariencia, avisos, Inicio, módulos, seguridad, ejemplos y copia de Android. */
class AjustesTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-ajustes").toFile().path)
        Biometrics.available = "Face ID"; Biometrics.succeed = true; Biometrics.asked = 0
        NodeLock.lockAll()
        Device.written.clear(); Device.photo = null
        PrivacyCover.on = false
        Links.opened = null
        QrDevice.toScan = null
    }

    private fun scrollTo(tag: String) = rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))
    private fun toggle(tag: String) { scrollTo(tag); rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag(tag))).performClick(); rule.waitForIdle() }
    private fun chip(tag: String, text: String) { scrollTo(tag); rule.onNode(hasText(text) and hasAnyAncestor(hasTestTag(tag))).performClick(); rule.waitForIdle() }
    private fun click(tag: String) { scrollTo(tag); rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }

    // ---------- Lógica ----------

    @Test fun tarjetasDelInicioOrdenYOcultas() {
        val all = HomeSections.all.map { it.first }
        assertEquals(all, HomeSections.ordered(emptyList()))
        // Las que faltan vuelven a su sitio detrás de la anterior; las desconocidas se ignoran.
        assertEquals(listOf("spaces", "hero", "events", "stats", "today", "notes"), HomeSections.ordered(listOf("spaces", "hero", "inventada")))
        assertEquals(listOf("events", "hero", "stats", "today", "notes", "spaces"), HomeSections.move(emptyList(), "events", -1))
        assertEquals(all, HomeSections.move(emptyList(), "hero", -1))
        assertEquals(listOf("hero", "events", "today", "notes", "spaces"), HomeSections.visible(AppData(homeHidden = listOf("stats"))))
    }

    @Test fun ejemplosSeAnadenYSeQuitanSinTocarLoTuyo() {
        val store = Store()
        store.saveNote(null, "Mía", "no es de ejemplo")
        store.addTask("Mi tarea", null)
        store.addDemo()
        val n = Demo.count(store.data.value)
        assertTrue(n >= 10, "$n")
        store.addDemo()
        assertEquals(n, Demo.count(store.data.value), "Añadir dos veces no duplica")
        assertTrue(store.data.value.events.single { it.title == "Mudanza a la casa nueva" }.pinned)
        store.removeDemo()
        val d = store.data.value
        assertFalse(Demo.has(d))
        assertEquals(listOf("Mía"), d.notes.map { it.title })
        assertEquals(listOf("Mi tarea"), d.tasks.map { it.title })
        assertTrue(d.events.isEmpty() && d.movements.isEmpty() && d.shopping.isEmpty())
    }

    @Test fun datosAntiguosSinLosAjustesNuevos() {
        // Un JSON de una versión anterior (sin los campos nuevos) se sigue leyendo con los valores de siempre.
        val old = """{"version":1,"themeKey":"blue","notes":[{"id":"n1","title":"A","body":"b","createdAt":1,"updatedAt":2}],"remindersOn":true}"""
        val d = Json { ignoreUnknownKeys = true }.decodeFromString(AppData.serializer(), old)
        assertEquals("blue", d.themeKey)
        assertFalse(d.notes.single().isDemo)
        assertEquals(10, d.snoozeMinutes)
        assertTrue(d.animationsOn && d.hapticsOn && d.bubblesOn && d.qrHistory)
        assertEquals(0, d.lockAfterSeconds)
        assertEquals(Prefs.defaultSimpleNodes, d.simpleNodes)
        assertEquals("", d.userName)
    }

    @Test fun posponerConLaDuracionElegida() {
        val now = LocalDateTime(2026, 12, 8, 10, 0)
        val t = TaskItem("t1", "Llamar", "2026-12-08", createdAt = 1, time = "09:00")
        assertEquals("2026-12-08T10:15", Tasks.snooze(t, Snooze.MIN10, now, 9, 15).snoozeUntil)
        assertEquals("2026-12-08T10:10", Tasks.snooze(t, Snooze.MIN10, now, 9).snoozeUntil)
        assertEquals("30 min", Snooze.MIN10.label(30))
        assertEquals("1 h", Snooze.HOUR.label(30))
        // El botón del aviso usa la misma duración.
        val d = AppData(tasks = listOf(t), snoozeMinutes = 5)
        val after = NotificationActions.apply(d, "allthis.task.t1", NotificationActions.snooze10, now, 0)!!
        assertEquals("2026-12-08T10:05", after.tasks.single().snoozeUntil)
        assertEquals(listOf("Posponer 5 min", "Posponer 1 h", "Hecho"), NotificationActions.taskButtons(5).map { it.second })
        assertEquals(NotificationActions.snooze10, NotificationActions.taskButtons(60).first().first)
    }

    @Test fun cuentaAtrasConSegundos() {
        val e = CountdownEvent("e", "Viaje", "2026-12-01", "2026-12-10", "08:30")
        val tz = TimeZone.UTC
        assertEquals("1 d 22:29:55", Countdowns.clockText(e, LocalDateTime(2026, 12, 8, 10, 0, 5), tz))
        assertEquals("00:00:01", Countdowns.clockText(e, LocalDateTime(2026, 12, 10, 8, 29, 59), tz))
        assertNull(Countdowns.clockText(e, LocalDateTime(2026, 12, 11, 0, 0), tz))
        // Sin hora: hasta las 00:00 del día.
        assertEquals("01:00:00", Countdowns.clockText(e.copy(time = null), LocalDateTime(2026, 12, 9, 23, 0), tz))
    }

    @Test fun volverABloquearTras() {
        val on = AppData(lockOn = true)
        assertTrue(Prefs.lockOnLeave(on))
        assertFalse(Prefs.relockOnReturn(on, 10_000_000))
        val cinco = on.copy(lockAfterSeconds = 300)
        assertFalse(Prefs.lockOnLeave(cinco))
        assertFalse(Prefs.relockOnReturn(cinco, 299_000))
        assertTrue(Prefs.relockOnReturn(cinco, 300_000))
        assertFalse(Prefs.relockOnReturn(cinco.copy(lockOn = false), 900_000))
        assertEquals(listOf("Al salir", "1 min", "5 min", "15 min"), Prefs.lockAfterChoices.map(Prefs::lockAfterText))
    }

    @Test fun ajustesDeLaCopiaDeAndroid() {
        val prefs = Json.parseToJsonElement(
            """{"user_name":"Ana","app_theme":"emerald","theme_tints":"emerald=jade","animations":false,"bubbles":false,"haptics":false,"seconds":true,
               "snooze_minutes":15,"home_order":"MODULES,TODAY,FINANCE,UPCOMING,COUNTDOWNS","hidden_sections":{"set":["FINANCE","UPCOMING"]},
               "disabled_modules":{"set":["iptv","finance"]},"pinned_nodes":"garage.fuel,tools.qr","tile_order":"area.garage,area.agenda",
               "simple_mode":true,"simple_nodes":"agenda.reminders,mind.notes","qr_history":false,
               "quiet_enabled":true,"quiet_start":1380,"quiet_end":420,"summary_morning":true,"cycle_reminder":true,"hide_sensitive":true}""",
        ) as JsonObject
        val (d, n) = AndroidPrefs.apply(AppData(), prefs)
        assertEquals("Ana", d.userName)
        assertEquals("emerald", d.themeKey)
        assertEquals("emerald=jade", d.themeTints)
        assertFalse(d.animationsOn || d.bubblesOn || d.hapticsOn)
        assertTrue(d.showSeconds)
        assertEquals(15, d.snoozeMinutes)
        assertEquals(listOf("spaces", "hero", "today", "notes", "stats", "events"), d.homeOrder)
        // «Próximos eventos» solo se oculta si en Android estaban ocultas las dos tarjetas de las que sale.
        assertEquals(listOf("stats"), d.homeHidden)
        assertEquals(listOf("finance", "iptv"), d.disabledModules)
        assertEquals(listOf("garage.fuel", "tools.qr"), d.pinnedNodes)
        assertEquals(listOf("area.garage", "area.agenda"), d.tileOrder)
        assertTrue(d.simpleMode)
        assertEquals(listOf("agenda.reminders", "mind.notes"), d.simpleNodes)
        assertFalse(d.qrHistory)
        assertEquals(Triple(true, 1380, 420), Triple(d.quietOn, d.quietFrom, d.quietTo))
        // Lo que necesita permiso de avisos del iPhone no se activa solo.
        assertFalse(d.dailyOn || d.cycleReminder)
        assertEquals(17, n)
        // Lo que ya se cambió en el iPhone no se toca.
        val mine = AppData(userName = "Yo", themeKey = "blue", snoozeMinutes = 30, quietOn = true)
        val (kept, m) = AndroidPrefs.apply(mine, prefs)
        assertEquals(Triple("Yo", "blue", 30), Triple(kept.userName, kept.themeKey, kept.snoozeMinutes))
        assertEquals(Triple(true, 22 * 60, 8 * 60), Triple(kept.quietOn, kept.quietFrom, kept.quietTo))
        assertEquals(n - 4, m)
        // Aplicarlo otra vez no cambia nada; un tema desconocido no se aplica.
        assertEquals(0, AndroidPrefs.apply(d, prefs).second)
        assertEquals("sage", AndroidPrefs.apply(AppData(), Json.parseToJsonElement("""{"app_theme":"inventado"}""") as JsonObject).first.themeKey)
    }

    @Test fun accesosDelInicioConModulosChinchetasYModoSencillo() {
        val base = homeTiles(AppData()).map { it.id }
        assertTrue("area.garage" in base, "$base")
        // Fijar un apartado lo añade al final; ordenar mueve.
        val pinned = homeTiles(AppData(pinnedNodes = listOf("garage.fuel"))).map { it.id }
        assertEquals("garage.fuel", pinned.last())
        val ordered = homeTiles(AppData(tileOrder = listOf("area.garage"))).map { it.id }
        assertEquals("area.garage", ordered.first())
        // Modo sencillo: solo los básicos.
        assertEquals(listOf("agenda.reminders", "mind.notes"), homeTiles(AppData(simpleMode = true, simpleNodes = listOf("agenda.reminders", "mind.notes"))).map { it.id })
        // Apagar todos los módulos de un área la quita del Inicio.
        val garageModules = com.allthis.core.common.modules.ModuleCatalog.all.filter { com.allthis.core.common.modules.NodeTree.areaOfModule(it.id) == "area.garage" }.map { it.id }
        assertTrue(garageModules.isNotEmpty())
        assertFalse("area.garage" in homeTiles(AppData(disabledModules = garageModules)).map { it.id })
    }

    @Test fun tonoDelTema() {
        val store = Store()
        store.setTheme("blue")
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        rule.waitForIdle()
        val before = ThemeState.current.accent
        chip("tonos", "Índigo")
        assertEquals("blue=indigo", store.data.value.themeTints)
        assertNotEquals(before, ThemeState.current.accent)
        assertEquals(ThemeTints.apply(AppThemes.Blue, "blue=indigo").accent, ThemeState.current.accent)
        chip("tonos", "Azul")
        assertEquals("", store.data.value.themeTints)
    }

    // ---------- Pantallas ----------

    @Test fun nombreYFotoEnElInicio() {
        val store = Store()
        val img = kotlin.io.path.createTempFile("foto", ".png").toFile()
        ImageIO.write(BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", img)
        Device.photo = img.absolutePath
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        scrollTo("nombre")
        rule.onNodeWithTag("nombre").performTextInput("Ana")
        rule.waitForIdle()
        assertEquals("Ana", store.data.value.userName)
        click("elegir-foto")
        val path = store.data.value.avatarPath
        assertTrue(path.startsWith("profile/avatar-") && Device.written.containsKey(path), path)
        click("quitar-foto")
        assertEquals("", store.data.value.avatarPath)
        assertTrue(path in Device.deleted)
    }

    @Test fun saludoDelInicio() {
        val store = Store()
        store.update { it.copy(userName = "Ana") }
        rule.setContent { AllThisIosApp(store, Screen.Home) }
        rule.waitForIdle()
        assertTrue(rule.onNodeWithTag("saludo").fetchSemanticsNode().config.toString().contains(", Ana"))
    }

    @Test fun aparienciaAvisosYDatosDesdeAjustes() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        rule.waitForIdle()
        toggle("animaciones"); assertFalse(store.data.value.animationsOn)
        toggle("haptica"); assertFalse(store.data.value.hapticsOn)
        toggle("segundos"); assertTrue(store.data.value.showSeconds)
        chip("posponer", "30 min"); assertEquals(30, store.data.value.snoozeMinutes)
        toggle("historial-qr"); assertFalse(store.data.value.qrHistory)
        scrollTo("previsualizaciones")
        click("anadir-ejemplos")
        assertTrue(Demo.has(store.data.value))
        click("eliminar-ejemplos")
        assertFalse(Demo.has(store.data.value))
        click("abrir-ajustes-iphone")
        assertEquals("app-settings:", Links.opened)
    }

    @Test fun seguridadVolverABloquearYSelector() {
        val store = Store()
        store.setLock(true)
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        rule.waitForIdle()
        // La app arranca bloqueada: se desbloquea con Face ID.
        assertTrue(rule.onAllNodesWithTag("bloqueo").fetchSemanticsNodes().isEmpty())
        rule.waitForIdle()
        // Alargar el tiempo pide Face ID.
        val asked = Biometrics.asked
        chip("rebloquear", "5 min")
        assertEquals(300, store.data.value.lockAfterSeconds)
        assertEquals(asked + 1, Biometrics.asked)
        // Al salir no se bloquea; al volver antes de 5 min, tampoco.
        rule.runOnIdle { Biometrics.background!!.invoke(); Biometrics.foreground!!.invoke() }
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag("rebloquear").fetchSemanticsNodes().isNotEmpty())
        // «Al salir»: se bloquea en cuanto pasa a segundo plano (acortar no pide Face ID).
        chip("rebloquear", "Al salir")
        assertEquals(0, store.data.value.lockAfterSeconds)
        assertEquals(asked + 1, Biometrics.asked)
        toggle("ocultar-selector")
        assertTrue(store.data.value.hideInSwitcher)
        rule.waitForIdle()
        assertTrue(PrivacyCover.on)
        Biometrics.succeed = false
        rule.runOnIdle { Biometrics.background!!.invoke() }
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag("bloqueo").fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun personalizarInicioYModulos() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.CustomizeHome) }
        rule.waitForIdle()
        toggle("tarjeta-stats")
        assertEquals(listOf("stats"), store.data.value.homeHidden)
        click("subir-tarjeta-spaces")
        assertEquals("spaces", HomeSections.ordered(store.data.value.homeOrder)[4])
        toggle("modo-sencillo")
        assertTrue(store.data.value.simpleMode)
        toggle("sencillo-tools.qr")
        assertFalse("tools.qr" in store.data.value.simpleNodes)
        rule.runOnIdle { store.setSimpleMode(false); store.setPinnedNode("garage.fuel", true) }
        rule.waitForIdle()
        click("desfijar-garage.fuel")
        assertTrue(store.data.value.pinnedNodes.isEmpty())
    }

    @Test fun inicioSinTarjetaOcultaYConChincheta() {
        val store = Store()
        store.update { it.copy(homeHidden = listOf("stats")) }
        rule.setContent { AllThisIosApp(store, Screen.Home) }
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag("ir-tareas").fetchSemanticsNodes().isEmpty())
        // Fijar Gasolineras desde su área: sale en el Inicio y abre la pantalla directamente.
        rule.runOnIdle { store.update { it.copy(homeHidden = emptyList()) } }
        click("acceso-area.garage")
        click("fijar-garage.fuel")
        assertEquals(listOf("garage.fuel"), store.data.value.pinnedNodes)
    }

    @Test fun modulosApagadosSeOcultanDelArea() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Modules) }
        rule.waitForIdle()
        toggle("modulo-iptv")
        assertEquals(listOf("iptv"), store.data.value.disabledModules)
        rule.runOnIdle { store.setModuleOn("iptv", true) }
        rule.waitForIdle()
        assertTrue(store.data.value.disabledModules.isEmpty())
    }

    @Test fun qrLeidoSinHistorial() {
        val store = Store()
        store.update { it.copy(qrHistory = false) }
        QrDevice.toScan = "https://example.org"
        rule.setContent { AllThisIosApp(store, Screen.QrRead) }
        rule.onNodeWithTag("escanear").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.qr.isEmpty())
        rule.runOnIdle { store.update { it.copy(qrHistory = true) } }
        rule.onNodeWithTag("escanear").performClick()
        rule.waitForIdle()
        assertEquals(1, store.data.value.qr.size)
    }

    @Test fun diagnosticoSinTextos() {
        val store = Store()
        store.update { it.copy(remindersOn = true) }
        store.saveTask(TaskItem("", "Secreto del médico", LocalDate(2099, 1, 1).toString(), createdAt = 1, time = "10:00"))
        rule.setContent { AllThisIosApp(store, Screen.Diagnostics) }
        rule.waitForIdle()
        rule.onNodeWithText("2099-01-01 10:00  tarea", substring = true).fetchSemanticsNode()
        assertTrue(rule.onAllNodesWithText("Secreto", substring = true).fetchSemanticsNodes().isEmpty())
    }
}
