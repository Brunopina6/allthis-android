package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.AutoCatalog
import com.allthis.ios.data.AutoCategory
import com.allthis.ios.data.AutoChange
import com.allthis.ios.data.AutoStatus
import com.allthis.ios.data.AutomationCatalogParser
import com.allthis.ios.data.AutomationConfig
import com.allthis.ios.data.AutomationEndpoints
import com.allthis.ios.data.AutomationNet
import com.allthis.ios.data.AutomationOpener
import com.allthis.ios.data.AutomationRanking
import com.allthis.ios.data.AutomationSafety
import com.allthis.ios.data.AutomationSearch
import com.allthis.ios.data.AutomationState
import com.allthis.ios.data.AutomationSync
import com.allthis.ios.data.AutoOwned
import com.allthis.ios.data.ExpenseCapture
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HttpReply
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.LocalNotice
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.OwnActions
import com.allthis.ios.data.OwnAutomations
import com.allthis.ios.data.RhLatest
import com.allthis.ios.data.ServicesKind
import com.allthis.ios.data.ShoppingItem
import com.allthis.ios.data.ShortcutLinks
import com.allthis.ios.data.Store
import com.allthis.ios.data.TextNorm
import com.allthis.ios.data.toggleAutoFavorite
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Huecos que encontraron tres críticos al comparar el encargo del Centro de automatizaciones con el código (10-dic): RoutineHub solo
 * para lo que toca la persona y en rotación, `Retry-After` con fecha, 2 s entre peticiones de vueltas distintas, la lista de bloqueo
 * del catálogo, el orden de la receta de gastos, recetas enlazadas con las acciones, tendencias con fecha, las 18 categorías, el punto
 * de versión nueva, «Ya lo tengo» sin instalar, servicios externos y avisos sin notas internas, autor en las tarjetas, notas con Siri
 * y gestionar la lista de la compra. Cada prueba fallaba con el código de antes.
 */
class CentroAutomatizacionesHuecosTest {
    @get:Rule val rule = createComposeRule()

    private val catalog get() = AutoCatalog.bundled
    private val t0 = 1_800_000_000_000L
    private val day = 24L * 3600 * 1000
    private lateinit var dir: File

    private class FakeNet(var answer: (String) -> HttpReply) : AutomationNet {
        val log = mutableListOf<String>()
        override fun get(url: String, onResult: (HttpReply) -> Unit) { log += url; onResult(answer(url)) }
    }
    private class FakeOpener : AutomationOpener {
        val opened = mutableListOf<String>()
        override fun open(url: String) { opened += url }
    }

    private lateinit var net: FakeNet
    private lateinit var opener: FakeOpener
    private val pauses = mutableListOf<Long>()
    private fun ok(body: String) = HttpReply(200, body.encodeToByteArray())
    private fun rhBody(version: String) = """{"result":"success","id":1,"Version":"$version","Release":"December 1, 2026"}"""
    private fun idOf(url: String) = url.substringAfter("shortcuts/").substringBefore("/")

    @Before fun preparar() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-huecos").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        HostEnv.reset(); AppTriggers.reset(); AutomationSync.reset(); AutomationConfig.reset()
        net = FakeNet { HttpReply(0, null) }
        opener = FakeOpener()
        pauses.clear()
        AutomationSync.net = net
        AutomationSync.opener = opener
        AutomationSync.pause = { pauses += it }
        LocalNotice.posted.clear()
        Notifier.granted = true
    }

    @After fun recoger() {
        rule.waitForIdle()
        HostEnv.reset(); AppTriggers.reset(); AutomationSync.reset(); AutomationConfig.reset()
        Notifier.granted = true
    }

    // ───────────── RoutineHub: solo lo de la persona, en rotación, con Retry-After y 2 s entre vueltas ─────────────

    @Test fun routineHubSoloPreguntaPorLoQueTocaLaPersonaNuncaPorElCatalogo() = runBlocking {
        val store = Store()
        net.answer = { url -> if ("routinehub" in url) ok(rhBody("1.0")) else HttpReply(0, null) }
        // Sin favoritos, sin «Ya lo tengo» y sin instalaciones: entrar y deslizar no pide ninguna versión.
        assertTrue(AutomationSync.candidates(store.data.value.automations).isEmpty())
        AutomationSync.refreshAll(store, t0)
        AutomationSync.refreshAll(store, t0 + 1000)
        assertTrue(net.log.none { "routinehub" in it }, net.log.toString())
        // Con un favorito y un «Ya lo tengo», solo esos dos (y la ficha abierta); los obsoletos o bloqueados, nunca.
        store.toggleAutoFavorite("compressor")
        store.toggleAutoFavorite("r-download")
        store.update { it.copy(automations = it.automations.copy(owned = listOf(AutoOwned("battery-checker", t0)))) }
        val ids = AutomationSync.candidates(store.data.value.automations, opened = "quick-menu")
        assertEquals(listOf("13035", "7696", "24915"), ids)
        net.log.clear()
        AutomationSync.refreshAll(store, t0 + 2000, opened = "quick-menu")
        assertEquals(ids.map(AutomationEndpoints::routinehub).toSet(), net.log.filter { "routinehub" in it }.toSet())
    }

    @Test fun conMasDe25PendientesCadaVueltaSigueConLosQueMasTiempoLlevanSinPedirse() = runBlocking {
        val store = Store()
        net.answer = { ok(rhBody("1.0")) }
        val ids = (1..30).map { (2000 + it).toString() }
        assertEquals(25, AutomationSync.refreshRoutineHub(store, ids, t0).asked)
        assertEquals(5, AutomationSync.refreshRoutineHub(store, ids, t0 + 1000).asked)
        // Al día siguiente: los 25 del primer día se pidieron antes que los 5 del segundo, así que van primero; antes salían los
        // mismos 25 todos los días y los 5 últimos solo con un segundo deslizamiento.
        net.log.clear()
        assertEquals(25, AutomationSync.refreshRoutineHub(store, ids, t0 + day).asked)
        assertEquals(ids.take(25).map(AutomationEndpoints::routinehub), net.log)
        net.log.clear()
        assertEquals(5, AutomationSync.refreshRoutineHub(store, ids, t0 + day + 1000).asked)
        assertEquals(ids.drop(25).map(AutomationEndpoints::routinehub), net.log)
        // Los nunca pedidos van antes que cualquiera ya pedido.
        val st = AutomationState(routinehub = mapOf("1" to RhLatest("1", requestedAt = t0 - 2 * day), "2" to RhLatest("2", requestedAt = t0 - 3 * day)))
        assertEquals(listOf("3", "2", "1"), AutomationSync.dueIds(listOf("1", "2", "3"), st, t0))
    }

    @OptIn(kotlin.time.ExperimentalTime::class)
    private fun gmt(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int) = LocalDateTime(y, mo, d, h, mi, s).toInstant(TimeZone.UTC).toEpochMilliseconds()

    @Test fun retryAfterTambienConFechaHttp() = runBlocking {
        val now = gmt(2026, 12, 10, 7, 28, 0)
        assertEquals(30_000L, AutomationSync.retryAfterMs("Thu, 10 Dec 2026 07:28:30 GMT", now))
        assertEquals(90_000L, AutomationSync.retryAfterMs("Thursday, 10-Dec-26 07:29:30 GMT", now))
        assertEquals(60_000L, AutomationSync.retryAfterMs("Thu Dec 10 07:29:00 2026", now))
        assertEquals(0L, AutomationSync.retryAfterMs("Wed, 09 Dec 2026 07:28:30 GMT", now))
        assertEquals(120_000L, AutomationSync.retryAfterMs("120", now))
        assertNull(AutomationSync.retryAfterMs("pronto", now))
        // fetchPolite espera lo que pide la fecha (antes, 2 s y 4 s).
        AutomationSync.clock = { now }
        var n = 0
        net.answer = { if (n++ == 0) HttpReply(429, null, mapOf("retry-after" to "Thu, 10 Dec 2026 07:28:45 GMT")) else ok(rhBody("2.0")) }
        assertEquals(1, AutomationSync.refreshRoutineHub(Store(), listOf("13035"), t0).ok)
        assertEquals(listOf(45_000L), pauses)
        // Una fecha lejana no se espera: se pausa RoutineHub hasta entonces (como mínimo una hora).
        pauses.clear(); net.log.clear()
        net.answer = { HttpReply(429, null, mapOf("retry-after" to "Thu, 10 Dec 2026 10:28:00 GMT")) }
        val s = Store()
        AutomationSync.refreshRoutineHub(s, listOf("7696"), t0)
        assertEquals(1, net.log.size)
        assertTrue(s.data.value.automations.rhPausedUntil >= t0 + 3 * 3600_000L)
    }

    @Test fun dosSegundosEntrePeticionesARoutineHubAunqueSeanDeVueltasDistintas() = runBlocking {
        var clockNow = t0
        AutomationSync.clock = { clockNow }
        AutomationSync.pause = { pauses += it; clockNow += it }
        val store = Store()
        net.answer = { ok(rhBody("1.0")) }
        AutomationSync.refreshRoutineHub(store, listOf("13035"), t0)
        assertTrue(pauses.isEmpty(), "la primera petición no espera")
        // Abrir una ficha justo después (otra vuelta): espera los 2 s.
        AutomationSync.refreshOne(store, catalog.byId("battery-checker")!!, t0)
        assertEquals(listOf(2_000L), pauses)
        // Si ya pasó más de 2 s, no se espera nada.
        clockNow += 5_000
        store.toggleAutoFavorite("quick-menu")
        AutomationSync.checkFavorites(store, t0)
        assertEquals(listOf(2_000L), pauses)
        assertEquals(3, net.log.size)
    }

    // ───────────── Lista de bloqueo del catálogo ─────────────

    @Test fun laListaDeBloqueoDelCatalogoBloqueaSinTocarElCodigo() {
        // La del catálogo empaquetado: sus hosts salen del JSON (antes estaban copiados a mano en el código).
        assertTrue("zbrushcentral.com" in catalog.blockedHosts && "shortcutsforios.com" in catalog.blockedHosts, catalog.blockedHosts.toString())
        assertIs<ShortcutLinks.Check.Rejected>(ShortcutLinks.check("https://www.zbrushcentral.com/t/yas-download/1", catalog))
        assertIs<ShortcutLinks.Check.Rejected>(ShortcutLinks.check("https://ioshaven.com/shortcut/sign-unc0ver", catalog))
        assertTrue(AutomationSafety.hiddenTopic("Yas Download APK gratis", catalog))
        assertFalse(AutomationSafety.hiddenTopic("Yas Download actualizado", catalog))
        // Una entrada nueva en el JSON bloquea su host y sus temas sin tocar el código.
        val json = """{"consultado":"2026-12-10","items":[{"id":"a","name":"Atajo A","url":"https://routinehub.co/shortcut/1/","category":"Productividad"}],
            "listaBloqueoExtra":[{"patron":"Mega Hack Tool","motivo":"prueba"},{"patron":"malware-atajos.net «Cosa»","motivo":"prueba"},
            {"patron":"Otra cosa","motivo":"prueba","hostsBloqueados":["descargas-raras.example.org"]}]}"""
        val c = AutomationCatalogParser.parse(json)
        assertIs<ShortcutLinks.Check.Rejected>(ShortcutLinks.check("https://malware-atajos.net/x", c))
        assertIs<ShortcutLinks.Check.Rejected>(ShortcutLinks.check("https://sub.descargas-raras.example.org/x", c))
        assertTrue(AutomationSafety.hiddenTopic("New MEGA hack-tool for iOS 27", c))
        assertFalse(AutomationSafety.hiddenTopic("Hack de batería", c))
        assertIs<ShortcutLinks.Check.Ask>(ShortcutLinks.check("https://zbrushcentral.com/x", c), "sin esa entrada no se bloquea")
    }

    // ───────────── Recetas ─────────────

    @Test fun laRecetaDeGastosVaEnElOrdenDeLaAutomatizacion() {
        val steps = OwnAutomations.byId("receta-gastos-apple-pay")!!.steps
        val list = steps.indexOfFirst { ExpenseCapture.LIST_NAME in it && "Antes de nada" in it }
        // 0.14: con «Transacción», el recordatorio lleva el gasto en el título (AT|gasto|…), sin «Diccionario».
        val reminder = steps.indexOfFirst { it.contains("«Añadir recordatorio nuevo»") && "AT|gasto|" in it }
        val title = steps.indexOfFirst { it.startsWith("Para el título escribe AT|gasto|") }
        val optional = steps.indexOfFirst { TextNorm.normalize(it).startsWith("opcional") }
        val alternative = steps.indexOfFirst { it.startsWith("Alternativa") }
        assertTrue(list in 0 until reminder && reminder < title && title < optional && optional < alternative, steps.joinToString("\n"))
        assertEquals(0, list)
        assertTrue(steps.none { it.contains("«Diccionario»") }, steps.joinToString("\n"))
    }

    @Test fun lasRecetasEnlazanConLasAccionesPropias() {
        fun check(recipe: String, action: String, name: String) {
            val r = OwnAutomations.byId(recipe)!!
            assertTrue(action in OwnAutomations.relatedActions(r).map { it.id }, "$recipe → $action")
            assertTrue(r.steps.any { name in it }, "$recipe debería nombrar «$name»")
        }
        check("receta-horario-laboral", "accion-horas-extra", "Apuntar horas extra en AllThis")
        check("receta-alarma-calendario", "accion-alarmas", "Próximas alarmas de AllThis")
        check("receta-nfc", "accion-aparcar", "Guardar aparcamiento en AllThis")
        check("receta-aparcamiento", "accion-aparcar", "Guardar aparcamiento en AllThis")
        check("receta-gastos-apple-pay", "accion-movimiento", "Registrar gasto en AllThis")
        // Todas las relacionadas existen y son acciones.
        OwnAutomations.all.forEach { a -> assertEquals(a.related.size, OwnAutomations.relatedActions(a).size, a.id) }
    }

    @Test fun notasConSiriEnLosDosModos() {
        val r = OwnAutomations.byId("receta-nota-siri")!!
        assertTrue(r.steps.any { "Crear nota en AllThis" in it } && r.steps.any { "LiveContainer" in it } && r.steps.any { "Oye Siri" in it })
        assertEquals(OwnActions.NOTE, assertIs<Incoming.Action>(IncomingLinks.parse(r.links.single().url)).code)
        assertEquals("receta-nota-siri", OwnAutomations.recipeFor(OwnAutomations.byId("accion-nota")!!)?.id)
        assertTrue("receta-nota-siri" in AutomationSearch.searchOwn("crear notas mediante siri").take(3).map { it.id })
        // La nota de Siri ya no da por imposible a Siri: dice el camino que funciona y lo que falta por probar.
        assertFalse(OwnAutomations.SIRI_NOTE.startsWith("Sin Siri"))
        assertTrue("sin probar" in OwnAutomations.SIRI_NOTE)
    }

    // ───────────── Clasificaciones, categorías y tarjetas ─────────────

    @Test fun tendenciasDelCatalogoConFechaYSinMezclarMeses() {
        val t = assertNotNull(AutomationRanking.trending(catalog.visible))
        assertEquals("2026-09-01", t.dataDate)
        assertTrue(t.items.size >= 3)
        t.items.forEach { (i, s) -> assertTrue(i.installable, i.id); assertEquals("mes", s.periodKey); assertEquals(t.dataDate, s.dataDate); assertEquals(t.source, s.label) }
        assertEquals(t.items.map { it.second.downloads }, t.items.map { it.second.downloads }.sortedByDescending { it })
        assertTrue(t.items.none { it.first.id == "signed-installer" }, "un bloqueado no sale en tendencias")
    }

    @Test fun lasCategoriasIncluyenRecetasYAccionesPropias() {
        assertTrue(catalog.visible.none { it.category == AutoCategory.NFC })
        assertTrue("receta-nfc" in AutomationSearch.ownFor("", AutoCategory.NFC).map { it.id })
        assertTrue("receta-domotica" in AutomationSearch.ownFor("", AutoCategory.HOME).map { it.id })
        assertTrue(AutomationSearch.ownFor("", AutoCategory.HOME).any { it.action == OwnActions.SHOP_DONE })
        assertTrue(AutomationSearch.ownFor("", null).isEmpty())
        assertTrue(AutomationSearch.ownFor("aparque", AutoCategory.CAR).all { it.category == AutoCategory.CAR })
    }

    @Test fun elPuntoDeVersionNuevaTambienSinYaLoTengo() {
        val qm = catalog.byId("quick-menu")!!
        val st = AutomationState(routinehub = mapOf("24915" to RhLatest("24915", "v5.3.0", okAt = t0, requestedAt = t0)),
            changes = listOf(AutoChange("quick-menu", "v5.3.0", "", "v5.2.0", t0)))
        assertEquals("v5.3.0", AutomationRanking.newVersion(qm, st, t0 + day))
        assertNull(AutomationRanking.newVersion(qm, st, t0 + 31 * day), "pasado un mes ya no es nuevo")
        // Si dice que lo tiene con esa versión, no hay punto; con la anterior, sí.
        val owned = st.copy(owned = listOf(AutoOwned("quick-menu", t0, "v5.3.0")), knownVersions = mapOf("quick-menu" to "v5.3.0"))
        assertNull(AutomationRanking.newVersion(qm, owned, t0 + day))
        val older = owned.copy(knownVersions = mapOf("quick-menu" to "v5.2.0"))
        assertEquals("v5.3.0", AutomationRanking.newVersion(qm, older, t0 + 60 * day))
        assertNull(AutomationRanking.newVersion(qm, AutomationState(), t0))
    }

    // ───────────── Ficha: servicios externos y avisos ─────────────

    @Test fun losServiciosExternosDicenLaVerdad() {
        val (k1, t1) = AutomationRanking.services(catalog.byId("quick-menu")!!)
        assertEquals(ServicesKind.UNKNOWN, k1)
        assertTrue(t1.startsWith("No se sabe"), t1)
        assertFalse("envía datos a servicios de terceros: sin confirmar" in t1)
        assertEquals(ServicesKind.INFO, AutomationRanking.services(catalog.byId("save-mobilegestalt")!!).first)
        assertEquals(ServicesKind.SENDS, AutomationRanking.services(catalog.byId("pro-ai")!!).first)
        // Ninguno de los visibles dice que envía algo «sin confirmar».
        catalog.visible.forEach { i ->
            val (k, t) = AutomationRanking.services(i)
            if (k == ServicesKind.SENDS) assertFalse(TextNorm.normalize(i.externalServices).startsWith("sin confirmar"), i.id)
            assertFalse(t.endsWith(": sin confirmar"), i.id)
        }
    }

    @Test fun losAvisosDeLaFichaNoLlevanNotasInternas() {
        val internal = Regex("recomendar|recomendados|antes de recomendar|si allthis decide|pasar a «|comprobar si|no destacar|o ocultar|lista de bloqueo", RegexOption.IGNORE_CASE)
        catalog.visible.filter { it.status != AutoStatus.NORMAL }.forEach { i ->
            assertFalse(internal.containsMatchIn(i.riskNote.orEmpty()), "${i.id}: ${i.riskNote}")
        }
    }

    @Test fun elAutorSaleEnLasTarjetas() {
        assertEquals("yas8p", catalog.byId("yas-download")!!.shortAuthor)
        assertEquals("veredictum", catalog.byId("compressor")!!.shortAuthor)
        assertTrue(catalog.visible.none { it.shortAuthor.isBlank() })
    }

    // ───────────── Lista de la compra desde Atajos ─────────────

    @Test fun laListaDeLaCompraSeGestionaDesdeAtajos() {
        val s = Store("huecos-${System.nanoTime()}.json").apply {
            update { AppData(shopping = listOf(ShoppingItem("1", "Leche"), ShoppingItem("2", "Pan"), ShoppingItem("3", "Leche", isDemo = true), ShoppingItem("4", "Huevos", done = true))) }
        }
        val now = LocalDateTime(2026, 12, 10, 12, 0)
        val r = OwnActions.run(s, "comprado", mapOf("texto" to "leche y kiwis"), now)
        assertTrue(r.ok, r.message)
        assertTrue("Leche" in r.message && "kiwis" in r.message.lowercase(), r.message)
        val shop = s.data.value.shopping.associateBy { it.id }
        assertTrue(shop.getValue("1").done)
        assertFalse(shop.getValue("2").done)
        assertFalse(shop.getValue("3").done, "los de ejemplo no se tocan")
        assertEquals("Deshecho: vuelven a estar por comprar.", OwnActions.undo(s, r.undo!!))
        assertFalse(s.data.value.shopping.first { it.id == "1" }.done)
        // Quitar lo comprado: va a «Eliminados recientemente» y se puede deshacer.
        val c = OwnActions.run(s, "quitar-comprado", emptyMap(), now)
        assertTrue("1 producto" in c.message, c.message)
        assertTrue(s.data.value.shopping.none { it.id == "4" })
        assertTrue(s.data.value.trash.any { it.label == "Huevos" })
        OwnActions.undo(s, c.undo!!)
        assertTrue(s.data.value.shopping.any { it.id == "4" })
        // Enlaces y alias.
        assertEquals(OwnActions.SHOP_DONE, assertIs<Incoming.Action>(IncomingLinks.parse("allthis://accion/comprado?texto=pan")).code)
        assertEquals(OwnActions.SHOP_CLEAR, OwnActions.codeOf("vaciar-comprado"))
        assertFalse(OwnActions.run(s, "comprado", emptyMap(), now).ok)
    }

    // ───────────── Pantalla ─────────────

    private fun textOf(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun bajarHasta(tag: String) = rule.onNodeWithTag("auto_lista").performScrollToNode(hasTestTag(tag))

    @Test fun pantallaTendenciasCategoriaNfcYQueNoCrece() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Automations) }
        rule.waitForIdle()
        rule.onNodeWithTag("auto_no_crece").assertExists()
        assertTrue(textOf("auto_que_consulta").contains("nunca el catálogo entero"))
        // Tendencias con datos aunque el foro no haya respondido (sin conexión).
        bajarHasta("auto_tendencias")
        rule.onNode(hasText("dato del 01-09-2026", substring = true) and hasAnyAncestor(hasTestTag("auto_tendencias"))).assertExists()
        val first = AutomationRanking.trending(catalog.visible)!!.items.first().first.id
        bajarHasta("auto_tarjeta_$first")
        rule.onNodeWithTag("auto_tarjeta_$first").assertExists()
        bajarHasta("auto_foro")
        // Categoría NFC: sale el chip aunque no haya atajos del catálogo y enseña su receta.
        rule.onNodeWithTag("auto_lista").performScrollToNode(hasTestTag("auto_categorias"))
        rule.onNodeWithTag("auto_categorias").performScrollToNode(hasTestTag("auto_categoria_nfc"))
        rule.onNodeWithTag("auto_categoria_nfc").performClick()
        rule.waitForIdle()
        bajarHasta("auto_propio_receta-nfc")
        rule.onNodeWithTag("auto_propio_receta-nfc").assertExists()
        bajarHasta("auto_categoria_vacia")
        rule.onNodeWithTag("auto_categoria_vacia").assertExists()
    }

    @Test fun autorYaLoTengoSinInstalarYServiciosDesconocidos() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Automations) }
        rule.onNodeWithTag("auto_buscar").performTextInput("quick menu")
        rule.waitForIdle()
        bajarHasta("auto_tarjeta_quick-menu")
        // Autor y procedencia en la tarjeta.
        assertTrue(textOf("auto_procedencia_quick-menu").contains("LewisRB26"), textOf("auto_procedencia_quick-menu"))
        rule.onNodeWithTag("auto_tarjeta_quick-menu").performClick()
        rule.waitForIdle()
        assertTrue(textOf("auto_servicios_texto").startsWith("No se sabe"), textOf("auto_servicios_texto"))
        rule.onNodeWithTag("auto_ya_lo_tengo").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.automations.owned.any { it.id == "quick-menu" })
        assertTrue(store.data.value.automations.installs.isEmpty(), "no se apunta una instalación que no se hizo")
        assertTrue(opener.opened.isEmpty())
    }

    @Test fun losAvisosDeFavoritosPidenPermiso() {
        val store = Store()
        Notifier.granted = false
        rule.setContent { AllThisIosApp(store, Screen.Automations) }
        bajarHasta("auto_avisos")
        rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag("auto_avisos"))).performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.automations.notifyFavorites)
        bajarHasta("auto_avisos_permiso")
        assertTrue(textOf("auto_avisos_permiso").contains("Notificaciones"))
    }

    @Test fun laRecetaEnlazaConSuAccionEnLaFicha() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Automations) }
        bajarHasta("auto_propio_receta-horario-laboral")
        rule.onNodeWithTag("auto_propio_receta-horario-laboral").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("auto_accion_relacionada_0").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(rule.onNodeWithTag("auto_ficha_propia").fetchSemanticsNode().let { true })
        rule.onNodeWithTag("auto_como_usarla").performScrollTo()
    }
}
