package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.allthis.core.common.modules.NodeIds
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.AutoCatalog
import com.allthis.ios.data.AutoCategory
import com.allthis.ios.data.AutoInstall
import com.allthis.ios.data.AutoOwned
import com.allthis.ios.data.AutoSort
import com.allthis.ios.data.AutoStatus
import com.allthis.ios.data.AutoText
import com.allthis.ios.data.AutomationCatalogJson
import com.allthis.ios.data.AutomationCatalogParser
import com.allthis.ios.data.AutomationConfig
import com.allthis.ios.data.AutomationDedup
import com.allthis.ios.data.AutomationEndpoints
import com.allthis.ios.data.AutomationHooks
import com.allthis.ios.data.AutomationInstall
import com.allthis.ios.data.AutomationNet
import com.allthis.ios.data.AutomationOpener
import com.allthis.ios.data.AutomationParsers
import com.allthis.ios.data.AutomationRanking
import com.allthis.ios.data.AutomationSearch
import com.allthis.ios.data.AutomationState
import com.allthis.ios.data.AutomationSync
import com.allthis.ios.data.GoTo
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.Http
import com.allthis.ios.data.HttpReply
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.InstallState
import com.allthis.ios.data.LocalNotice
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.OwnAutomations
import com.allthis.ios.data.OwnKind
import com.allthis.ios.data.OwnNodes
import com.allthis.ios.data.RhLatest
import com.allthis.ios.data.ShortcutLinks
import com.allthis.ios.data.Store
import com.allthis.ios.data.SystemAutomationNet
import com.allthis.ios.data.setAutoOwned
import com.allthis.ios.data.startAutoInstall
import com.allthis.ios.data.toggleAutoFavorite
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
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
 * Centro de automatizaciones (10-dic): catálogo empaquetado, buscador en español, clasificaciones, caché y límites de RoutineHub y
 * del foro, versiones nuevas, deduplicación, validación de enlaces (también maliciosos), atajos obligatorios y excluidos, el nodo
 * registrado y la navegación en pantalla.
 */
class CentroAutomatizacionesTest {
    @get:Rule val rule = createComposeRule()

    private lateinit var dir: File
    private val catalog get() = AutoCatalog.bundled
    private val t0 = 1_800_000_000_000L
    private val day = 24L * 3600 * 1000

    /** Red de mentira: guarda las URL pedidas y contesta con [answer]. */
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
    /** Reloj de mentira que avanza con cada espera (revisión del 10-dic: la espera entre peticiones mira la hora de la anterior). */
    private var clockNow = 0L

    private fun ok(body: String, headers: Map<String, String> = emptyMap()) = HttpReply(200, body.encodeToByteArray(), headers)
    private fun rhBody(id: String, version: String, release: String = "December 1, 2026") =
        """{"result":"success","id":99$id,"Version":"$version","URL":"https://www.icloud.com/shortcuts/00000000000000000000000000000000","Notes":"Notas del autor que no se enseñan","Release":"$release"}"""

    @Before fun preparar() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-atajos").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        HostEnv.reset(); AppTriggers.reset(); AutomationSync.reset(); AutomationConfig.reset()
        net = FakeNet { HttpReply(0, null) }
        opener = FakeOpener()
        pauses.clear()
        AutomationSync.net = net
        AutomationSync.opener = opener
        clockNow = t0
        AutomationSync.clock = { clockNow }
        AutomationSync.pause = { pauses += it; clockNow += it }
        LocalNotice.posted.clear()
        Http.log.clear(); Http.fullHandler = null; Http.handler = null
    }

    @After fun recoger() {
        rule.waitForIdle()
        HostEnv.reset(); AppTriggers.reset(); AutomationSync.reset(); AutomationConfig.reset()
        Http.fullHandler = null; Http.handler = null
    }

    // ───────────── Catálogo ─────────────

    @Test fun elCatalogoEmpaquetadoEsElDeDocs() {
        val docs = listOf(File("../docs/atajos/catalogo-atajos.json"), File("docs/atajos/catalogo-atajos.json")).first { it.exists() }
        assertEquals(docs.readText(Charsets.UTF_8).replace("\r\n", "\n"), AutomationCatalogJson.text.replace("\r\n", "\n"),
            "regenera AutomationCatalogJson.kt con docs/atajos/generar-catalogo.js")
    }

    @Test fun elCatalogoSeLeeEnteroYConLas18Categorias() {
        val c = catalog
        assertTrue(c.problems.isEmpty(), c.problems.joinToString())
        assertEquals(71, c.all.size)
        assertEquals(10, c.recipes.size)
        assertEquals(18, AutoCategory.entries.size)
        assertTrue(c.consulted.startsWith("2026-12-10"), c.consulted)
        // Todos con enlace https y procedencia.
        c.all.forEach { i -> assertTrue(i.url.startsWith("https://") && i.host.isNotBlank(), i.id) }
    }

    @Test fun unCatalogoRotoNoTumbaLaApp() {
        val roto = AutomationCatalogParser.parse("{ esto no es json")
        assertTrue(roto.all.isEmpty())
        assertTrue(roto.problems.isNotEmpty())
        val medio = AutomationCatalogParser.parse("""{"consultado":"2026-12-10","items":[{"id":"a","name":"A","url":"http://inseguro.com"},{"id":"b","name":"B","url":"https://routinehub.co/shortcut/1/","category":"NFC"},42]}""")
        assertEquals(listOf("b"), medio.all.map { it.id })
        assertEquals(2, medio.problems.size, medio.problems.joinToString())
    }

    private val obligatorios = listOf(
        "yas-download", "r-download", "all-media-downloader", "instagram-download", "instagram-media-saver", "water-eject", "battery-checker",
        "battery-report", "battery-status", "pro-ai", "alpha-ai-assistant", "auto-message", "smart-send", "save-mobilegestalt", "signed-installer",
        "shortcut-source-tool", "dictionary-action-builder", "shortcut-source-helper", "join-shortcuts", "compressor", "apple-frames", "quick-menu",
        "grabio", "hires-twitter", "threads-download",
    )

    @Test fun estanLos25Obligatorios() {
        assertEquals(25, obligatorios.size)
        obligatorios.forEach { id ->
            val i = assertNotNull(catalog.byId(id), id)
            assertTrue(i.mandatory, id)
            assertTrue(i in catalog.visible, id)
        }
    }

    @Test fun losExcluidosObligatoriosSalenSinBotonDeInstalar() {
        val r = catalog.byId("r-download")!!
        assertEquals(AutoStatus.OBSOLETE, r.status)
        listOf("save-mobilegestalt", "signed-installer").forEach { assertEquals(AutoStatus.BLOCKED, catalog.byId(it)!!.status, it) }
        listOf("r-download", "save-mobilegestalt", "signed-installer").forEach { id ->
            val i = catalog.byId(id)!!
            assertFalse(i.installable, id)
            assertNull(AutomationInstall.target(i), id)
            assertFalse(i.riskNote.isNullOrBlank(), id)
            assertEquals(i.url, AutomationInstall.originalPost(i), "la publicación original sí se puede ver: $id")
            // Y desde la tienda tampoco: no se apunta ni se abre nada.
            val store = Store()
            assertNull(store.startAutoInstall(i))
            assertTrue(store.data.value.automations.installs.isEmpty())
        }
        assertTrue(opener.opened.isEmpty())
    }

    private val ocultos = listOf("shazam-to-mp3", "spotify-to-mp3", "unq-cinema", "everything-sideloading", "esign-no-revoke")

    @Test fun losDemasExcluidosNoSeEnsenanNuncaYBloqueanSusEnlaces() {
        ocultos.forEach { id ->
            assertNotNull(catalog.all.firstOrNull { it.id == id }, "está en el catálogo para bloquearlo: $id")
            assertNull(catalog.byId(id), id)
            assertTrue(catalog.visible.none { it.id == id }, id)
            assertNull(AutomationInstall.originalPost(catalog.all.first { it.id == id }), id)
        }
        assertTrue(AutomationSearch.search("shazam mp3", catalog.all).none { it.id in ocultos })
        assertTrue(AutomationSearch.search("spotify mp3", catalog.all).none { it.id in ocultos })
        assertTrue(AutomationSearch.search("sideloading", catalog.all).none { it.id in ocultos })
        // Sus fichas de RoutineHub no se abren aunque lleguen del foro.
        assertIs<ShortcutLinks.Check.Rejected>(ShortcutLinks.check("https://routinehub.co/shortcut/15144/"))
        assertIs<ShortcutLinks.Check.Rejected>(ShortcutLinks.check("https://routinehub.co/shortcut/23246/"))
        // Ni la lista de bloqueo extra.
        assertIs<ShortcutLinks.Check.Rejected>(ShortcutLinks.check("https://ioshaven.com/shortcut/sign-unc0ver"))
        assertIs<ShortcutLinks.Check.Rejected>(ShortcutLinks.check("https://shortcutsforios.com/r-download"))
    }

    // ───────────── Buscador ─────────────

    private fun top(q: String, n: Int = 5) = AutomationSearch.search(q, catalog.visible).take(n).map { it.id }
    private fun own(q: String) = AutomationSearch.searchOwn(q).map { it.id }

    @Test fun lasCincoBusquedasDelEncargoDanResultadosSensatos() {
        val bateria = AutomationSearch.search("Quiero mejorar la duración de mi batería", catalog.visible)
        assertTrue(bateria.take(3).all { it.category == AutoCategory.BATTERY }, bateria.take(3).map { it.id }.toString())
        assertTrue("battery-checker" in bateria.take(5).map { it.id }, bateria.take(5).map { it.id }.toString())
        assertTrue("receta-ahorro-bateria" in own("Quiero mejorar la duración de mi batería"))

        val aparque = top("Quiero saber dónde aparqué")
        assertEquals("where-did-i-park", aparque.first(), aparque.toString())
        assertTrue(own("Quiero saber dónde aparqué").let { "receta-aparcamiento" in it && "intent-coche" in it })

        val video = top("Quiero comprimir un vídeo")
        assertEquals("compressor", video.first(), video.toString())

        val ia = top("Utilizar ChatGPT mediante Siri")
        assertEquals(setOf("pro-ai", "alpha-ai-assistant"), ia.take(2).toSet(), ia.toString())
        assertTrue(AutomationSearch.search("Utilizar ChatGPT mediante Siri", catalog.visible).take(2).all { it.category == AutoCategory.AI }, ia.toString())

        val gastos = own("Quiero registrar gastos")
        assertTrue("intent-gasto" in gastos && "receta-gastos-apple-pay" in gastos, gastos.toString())
    }

    @Test fun elBuscadorPerdonaTildesErratasYPlurales() {
        assertEquals("compressor", top("comprimir video").first())
        assertTrue("compressor" in top("compresor de vdeos", 3), top("compresor de vdeos", 3).toString())
        assertTrue(top("baterias").isNotEmpty() && catalog.byId(top("baterias").first())!!.category == AutoCategory.BATTERY)
        assertTrue("water-eject" in top("expulsar agua del altavoz", 3))
        assertTrue(top("zzqqxx").isEmpty())
        // Las palabras vacías solas no devuelven medio catálogo.
        assertTrue(AutomationSearch.search("quiero", catalog.visible).size < catalog.visible.size)
        // Los bloqueados salen detrás de TODOS los instalables (revisión 10-dic: la comprobación de antes era siempre verdadera y, con
        // «descargar», R⤓Download salía por delante de varios instalables).
        listOf("descargar", "download", "r download", "youtube", "mobilegestalt nugget").forEach { q ->
            val r = AutomationSearch.search(q, catalog.visible)
            val firstBlocked = r.indexOfFirst { !it.installable }
            if (firstBlocked >= 0) assertTrue(r.drop(firstBlocked).none { it.installable }, "$q: ${r.map { it.id }}")
        }
        assertTrue(AutomationSearch.search("descargar", catalog.visible).any { !it.installable }, "la prueba tiene que ver algún bloqueado")
    }

    @Test fun laIaSoloReordenaNuncaAnadeNiQuita() {
        val res = AutomationSearch.search("batería", catalog.visible)
        val reordered = AutomationSearch.applyAiOrder(res, "3, 1, 99, 3, hola 2")
        assertEquals(res.toSet(), reordered.toSet())
        assertEquals(res.size, reordered.size)
        assertEquals(listOf(res[2], res[0], res[1]), reordered.take(3))
        val (_, prompt) = AutomationSearch.aiPrompt("batería", res)
        assertTrue(prompt.startsWith("Petición: batería"))
        assertFalse(AutomationState().aiButton, "apagado por defecto")
    }

    // ───────────── Clasificaciones ─────────────

    @Test fun ordenarPorDescargasVotosNombreYFechas() {
        val v = catalog.visible
        // De más a menos dentro de cada periodo (revisión 10-dic: los totales no se comparan con las cifras de un mes o una semana).
        val withDl = AutomationRanking.sort(v, AutoSort.DOWNLOADS)
        withDl.mapNotNull { AutomationRanking.rankStat(it, false) }.groupBy { it.periodKey }.values.forEach { g ->
            val dl = g.map { it.downloads!! }
            assertEquals(dl.sortedDescending(), dl)
        }
        val n = withDl.count { AutomationRanking.rankStat(it, false) != null }
        assertTrue(withDl.takeWhile { AutomationRanking.rankStat(it, false) != null }.size == n, "los que no tienen cifra van al final")
        val names = AutomationRanking.sort(v, AutoSort.NAME).map { com.allthis.ios.data.TextNorm.normalize(it.name) }
        assertEquals(names.sorted(), names)
        val pub = AutomationRanking.sort(v, AutoSort.PUBLISHED).mapNotNull { it.publishedDate }
        assertEquals(pub.sortedDescending(), pub)
        // La fecha de RoutineHub manda si es más reciente que la del catálogo.
        val bc = catalog.byId("battery-checker")!!
        val rh = mapOf(bc.routinehubId!! to RhLatest(bc.routinehubId!!, "9.0", "December 9, 2026", "", t0, t0, 200))
        assertEquals("battery-checker", AutomationRanking.sort(v, AutoSort.UPDATED, rh).first().id)
        assertEquals(kotlinx.datetime.LocalDate(2026, 12, 9), AutomationRanking.effectiveUpdate(bc, rh))
    }

    @Test fun lasClasificacionesNuncaMezclanFuentes() {
        val v = catalog.visible
        listOf(false, true).forEach { votes ->
            val sources = AutomationRanking.sources(v, votes)
            assertTrue(sources.isNotEmpty())
            sources.forEach { s ->
                val top = AutomationRanking.topBySource(v, s, votes)
                top.forEach { (_, stat) -> assertTrue(s.matches(stat)); assertEquals(s.period, stat.periodKey); assertEquals(s.label, stat.label) }
                val nums = top.map { (if (votes) it.second.votes else it.second.downloads) ?: 0 }
                assertEquals(nums.sortedDescending(), nums)
                assertTrue(top.none { it.first.status == AutoStatus.HIDDEN })
            }
        }
        // Cada cifra lleva su fuente y su fecha.
        v.flatMap { it.stats }.filter { it.dataDate.isNotBlank() }.forEach { assertTrue(" · dato del " in it.caption, it.caption) }
        // El conmutador interno de cifras existe y está encendido.
        assertTrue(AutomationConfig.showFigures.values.all { it })
    }

    // ───────────── Caché, límites y reintentos de RoutineHub ─────────────

    @Test fun routineHubComoMucho25PorVueltaUnaVezAlDiaY2SegundosEntrePeticiones() = runBlocking {
        val store = Store()
        net.answer = { url -> ok(rhBody(url.substringAfter("shortcuts/").substringBefore("/"), "1.0")) }
        val ids = (1..30).map { (1000 + it).toString() }
        val r1 = AutomationSync.refreshRoutineHub(store, ids, t0)
        assertEquals(25, r1.asked)
        assertEquals(25, net.log.size)
        assertEquals(List(24) { 2_000L }, pauses)
        net.log.forEach { assertTrue(AutomationEndpoints.allowed(it), it) }
        // La misma vuelta otra vez: solo los 5 que quedaron.
        val r2 = AutomationSync.refreshRoutineHub(store, ids, t0 + 1000)
        assertEquals(5, r2.asked)
        // Y después ya nada hasta pasado un día.
        net.log.clear()
        assertEquals(0, AutomationSync.refreshRoutineHub(store, ids, t0 + 2000).asked)
        assertEquals(0, AutomationSync.refreshRoutineHub(store, ids, t0 + day - 1).asked)
        assertTrue(net.log.isEmpty())
        assertEquals(25, AutomationSync.refreshRoutineHub(store, ids, t0 + day).asked)
        // Las notas del autor no se guardan.
        assertFalse(Json.encodeToString(AutomationState.serializer(), store.data.value.automations).contains("Notas del autor"))
    }

    @Test fun un429ConRetryAfterSeRespetaYPausaRoutineHub() = runBlocking {
        val store = Store()
        net.answer = { HttpReply(429, null, mapOf("retry-after" to "30")) }
        val r = AutomationSync.refreshRoutineHub(store, listOf("7696", "13035"), t0)
        assertEquals(3, net.log.size, "tres intentos del mismo atajo y se para")
        assertEquals(listOf(30_000L, 30_000L), pauses)
        assertNotNull(r.error)
        val st = store.data.value.automations
        assertTrue(st.rhPausedUntil >= t0 + 3600_000L)
        net.log.clear()
        val again = AutomationSync.refreshRoutineHub(store, listOf("13035"), t0 + 60_000)
        assertTrue(again.paused)
        assertTrue(net.log.isEmpty())
    }

    @Test fun unRetryAfterLargoNoSeEsperaYUn503SeReintentaConEsperaExponencial() = runBlocking {
        val store = Store()
        net.answer = { HttpReply(429, null, mapOf("retry-after" to "7200")) }
        AutomationSync.refreshRoutineHub(store, listOf("7696"), t0)
        assertEquals(1, net.log.size)
        assertTrue(pauses.isEmpty())
        assertTrue(store.data.value.automations.rhPausedUntil >= t0 + 7_200_000L)

        val store2 = Store().also { s -> s.update { it.copy(automations = AutomationState()) } }
        net.log.clear(); pauses.clear()
        var n = 0
        net.answer = { if (n++ < 2) HttpReply(503, null) else ok(rhBody("13035", "2.0")) }
        val r = AutomationSync.refreshRoutineHub(store2, listOf("13035"), t0)
        assertEquals(1, r.ok)
        // Los 2 s desde la petición anterior (la de la vuelta de antes) y después la espera exponencial.
        assertEquals(listOf(2_000L, 2_000L, 4_000L), pauses)
    }

    @Test fun sinConexionSeQuedaConLoGuardadoYLoDice() = runBlocking {
        val store = Store()
        net.answer = { ok(rhBody("7696", "7.9")) }
        AutomationSync.refreshRoutineHub(store, listOf("7696"), t0)
        val before = store.data.value.automations.routinehub["7696"]!!
        net.answer = { HttpReply(0, null) }
        val r = AutomationSync.refreshRoutineHub(store, listOf("7696"), t0 + day)
        assertEquals(0, r.asked)
        assertEquals("Sin conexión con RoutineHub.", r.error)
        val st = store.data.value.automations
        assertEquals(before, st.routinehub["7696"], "lo guardado no se toca")
        assertTrue(st.lastError.startsWith("Sin conexión"))
        // Sin conexión no cuenta como petición: al volver la red se pregunta enseguida.
        net.answer = { ok(rhBody("7696", "7.9")) }
        assertEquals(1, AutomationSync.refreshRoutineHub(store, listOf("7696"), t0 + day + 1).asked)
        assertEquals("", store.data.value.automations.lastError)
    }

    @Test fun laRedDeVerdadSoloLlamaALasRutasPermitidasYConAgenteGenerico() {
        var headers: Map<String, String> = emptyMap()
        Http.fullHandler = { _, _, h, _ -> headers = h; HttpReply(200, "{}".encodeToByteArray()) }
        var code = 0
        SystemAutomationNet.get("https://routinehub.co/api/v1/shortcuts/7696/versions/latest") { code = it.status }
        assertEquals(200, code)
        assertEquals("AllThis", headers["User-Agent"])
        listOf(
            "https://routinehub.co/shortcut/7696/", "https://routinehub.co/api/v1/shortcuts/7696/versions/latest?x=1",
            "http://routinehub.co/api/v1/shortcuts/7696/versions/latest", "https://www.icloud.com/shortcuts/api/records/abc",
            "https://talk.automators.fm/c/shortcuts/14.rss", "https://www.reddit.com/r/shortcuts.json", AutomationConfig.RSS_SHARESHORTCUTS,
        ).forEach { u ->
            Http.log.clear()
            var c = 0
            SystemAutomationNet.get(u) { c = it.status }
            assertEquals(-1, c, u)
            assertTrue(Http.log.isEmpty(), u)
        }
    }

    // ───────────── Versiones nuevas ─────────────

    @Test fun unaVersionNuevaSeApuntaEnciendeElPuntoYAvisaUnaVezSiLoPides() = runBlocking {
        val store = Store()
        val bc = catalog.byId("battery-checker")!!
        store.toggleAutoFavorite(bc.id)
        store.setAutoOwned(bc, true, t0)
        assertEquals(InstallState.OWNED, AutomationRanking.installState(bc, store.data.value.automations))
        // Sin consultar RoutineHub no se sabe qué versión tiene (revisión 10-dic): se queda vacía hasta la primera respuesta.
        assertEquals("", store.data.value.automations.knownVersions[bc.id])
        // Misma versión que el catálogo: no hay cambio, y la versión publicada antes de «Ya lo tengo» pasa a ser la suya.
        net.answer = { ok(rhBody("7696", bc.baselineVersion)) }
        assertTrue(AutomationSync.refreshRoutineHub(store, listOf("7696"), t0).changed.isEmpty())
        assertEquals(bc.baselineVersion, store.data.value.automations.knownVersions[bc.id])
        // Versión nueva: cambio, punto y (sin avisos activados) ninguna notificación.
        net.answer = { ok(rhBody("7696", "8.0", "December 9, 2026")) }
        val r = AutomationSync.refreshRoutineHub(store, listOf("7696"), t0 + day)
        assertEquals(1, r.changed.size)
        val ch = store.data.value.automations.changes.single()
        assertEquals(bc.id, ch.id); assertEquals("8.0", ch.version); assertEquals(bc.baselineVersion, ch.previous)
        assertEquals(InstallState.UPDATE, AutomationRanking.installState(bc, store.data.value.automations))
        assertTrue(LocalNotice.posted.isEmpty())
        // Con los avisos encendidos: uno por versión.
        store.update { it.copy(automations = it.automations.copy(notifyFavorites = true)) }
        net.answer = { ok(rhBody("7696", "8.1", "December 10, 2026")) }
        AutomationSync.refreshRoutineHub(store, listOf("7696"), t0 + 2 * day)
        assertEquals(1, LocalNotice.posted.size)
        assertTrue(LocalNotice.posted.single().second.contains("Battery"), LocalNotice.posted.single().second)
        AutomationSync.refreshRoutineHub(store, listOf("7696"), t0 + 3 * day)
        assertEquals(1, LocalNotice.posted.size, "la misma versión no se avisa dos veces")
        // «Ya lo tengo» con la nueva: se apaga el punto.
        store.setAutoOwned(bc, true, t0 + 3 * day)
        assertEquals(InstallState.OWNED, AutomationRanking.installState(bc, store.data.value.automations))
        assertTrue(AutoText.normVersion("v 8.1") == AutoText.normVersion("8.1"))
    }

    @Test fun conElNodoProtegidoElAvisoNoDiceQueAtajo() = runBlocking {
        val store = Store()
        store.update { it.copy(lockedNodes = listOf(OwnNodes.SHORTCUTS), automations = AutomationState(favorites = listOf("battery-checker"), notifyFavorites = true)) }
        net.answer = { ok(rhBody("7696", "99.0")) }
        AutomationSync.refreshRoutineHub(store, listOf("7696"), t0)
        val (_, title, body) = LocalNotice.posted.single()
        assertEquals("AllThis", title)
        assertFalse(body.contains("Battery"))
        assertTrue(OwnNodes.SHORTCUTS in NodeLock.protectable)
    }

    @Test fun losFavoritosSeRevisanComoMuchoUnaVezAlDiaYSoloEllos() = runBlocking {
        val store = Store()
        net.answer = { url -> ok(rhBody(url.substringAfter("shortcuts/").substringBefore("/"), "100")) }
        assertNull(AutomationSync.checkFavorites(store, t0), "sin favoritos no se pide nada")
        store.toggleAutoFavorite("compressor")
        store.toggleAutoFavorite("r-download") // obsoleto: no se consulta
        val r = assertNotNull(AutomationSync.checkFavorites(store, t0))
        assertEquals(1, r.asked)
        assertEquals(listOf(AutomationEndpoints.routinehub("13035")), net.log)
        assertNull(AutomationSync.checkFavorites(store, t0 + day - 1))
        assertNotNull(AutomationSync.checkFavorites(store, t0 + day))
        // El gancho queda enganchado a la app (abrir, volver y segundo plano).
        val stop = AutomationHooks.install()
        assertTrue(AppTriggers.has("atajos"))
        stop()
        assertFalse(AppTriggers.has("atajos"))
    }

    // ───────────── Foro de Automators y RSS ─────────────

    private val forumJson = """{"users":[{"id":7,"username":"autora"},{"id":8,"username":"otro"}],"topic_list":{"topics":[
        {"id":100,"title":"Bienvenida","pinned":true,"views":9999,"like_count":1,"posts_count":1,"posters":[{"user_id":7}]},
        {"id":101,"title":"Mi atajo de batería","created_at":"2026-12-09T10:00:00Z","last_posted_at":"2026-12-10T08:00:00Z","views":321,"like_count":12,"reply_count":4,"posters":[{"user_id":7}]},
        {"id":102,"title":"Shazam to MP3 actualizado","views":50,"like_count":1,"posts_count":2,"posters":[{"user_id":8}]},
        {"id":103,"title":"Sign unc0ver fácil","views":10,"posters":[]},
        {"id":"x","title":"roto"}]}}"""

    @Test fun elForoGuardaSoloEstadisticasDelForoYOcultaLosExcluidos() = runBlocking {
        val topics = AutomationParsers.forumTopics(forumJson)!!
        assertEquals(listOf(101L), topics.map { it.id })
        val t = topics.single()
        assertEquals("autora", t.author); assertEquals(321, t.views); assertEquals(12, t.likes); assertEquals(4, t.replies)

        val store = Store()
        net.answer = { ok(forumJson) }
        assertNull(AutomationSync.refreshForum(store, t0))
        assertEquals(AutomationEndpoints.forum, net.log)
        assertEquals(3, net.log.size)
        assertEquals(listOf(2_000L, 2_000L), pauses)
        assertTrue(net.log.none { it.endsWith(".rss") })
        assertEquals(t0, store.data.value.automations.forum.fetchedAt)
        // Antes de 12 h no se vuelve a pedir.
        net.log.clear()
        AutomationSync.refreshForum(store, t0 + 12 * 3600_000L - 1)
        assertTrue(net.log.isEmpty())
        // Sin conexión: se queda lo guardado.
        net.answer = { HttpReply(0, null) }
        assertNotNull(AutomationSync.refreshForum(store, t0 + 12 * 3600_000L))
        assertEquals(listOf(101L), store.data.value.automations.forum.latest.map { it.id })
    }

    @Test fun losEnlacesDeUnTemaSeValidanYLosBloqueadosNoSalen() = runBlocking {
        val hex = "0123456789abcdef0123456789abcdef"
        val topic = """{"details":{"links":[{"url":"https://routinehub.co/shortcut/13035/"},{"url":"https://routinehub.co/shortcut/15144/"},{"url":"https://bit.ly/abc"}]},
            "post_stream":{"posts":[{"cooked":"<p>Prueba <a href=\"https://www.icloud.com/shortcuts/$hex\">aquí</a>, <a href=\"http://www.icloud.com/shortcuts/$hex\">inseguro</a>, <a href=\"https://evil.example/x\">otro</a> y <a href=\"https://routinehub.co/shortcut/23246/\">bloqueado</a></p>"}]}}"""
        net.answer = { ok(topic) }
        val links = assertNotNull(AutomationSync.topicLinks(555))
        assertEquals(listOf(AutomationEndpoints.topic(555)), net.log)
        assertEquals(setOf("https://routinehub.co/shortcut/13035/", "https://www.icloud.com/shortcuts/$hex"), links.map { it.url }.toSet())
        assertEquals("compressor", links.first { !it.icloud }.catalogId)
    }

    @Test fun elRssEstaApagadoPeroSuLectorFunciona() = runBlocking {
        assertTrue(AutomationSync.rssNews().isEmpty())
        assertTrue(net.log.isEmpty(), "con el interruptor apagado no se pide nada")
        assertFalse(AutomationEndpoints.allowed(AutomationConfig.RSS_SHARESHORTCUTS))
        val xml = """<rss><channel><item><title><![CDATA[Atajo A &amp; B]]></title><link>https://shareshortcuts.com/shortcuts/1-a.html</link><pubDate>Wed, 09 Dec 2026 10:00:00 +0000</pubDate></item>
            <item><title>Inseguro</title><link>http://x.com</link></item><item><link>https://a.com</link></item></channel></rss>"""
        val items = AutomationParsers.rss(xml)
        assertEquals(1, items.size)
        assertEquals("Atajo A & B", items[0].title)
        AutomationConfig.rssShareShortcuts = true
        net.answer = { ok(xml) }
        assertEquals(1, AutomationSync.rssNews().size)
        assertEquals(listOf(AutomationConfig.RSS_SHARESHORTCUTS), net.log)
    }

    @Test fun laRespuestaDeRoutineHubSeLeeConTolerancia() {
        assertEquals("7.9", AutomationParsers.routinehub(rhBody("1", "7.9"))!!.version)
        assertNull(AutomationParsers.routinehub("""{"result":"error","message":"not found"}"""))
        assertNull(AutomationParsers.routinehub("<html>"))
        assertNull(AutomationParsers.routinehub(null))
        assertEquals(kotlinx.datetime.LocalDate(2026, 11, 26), AutoText.parseRelease("November 26, 2026"))
        assertEquals(kotlinx.datetime.LocalDate(2026, 11, 26), AutoText.parseRelease("Nov 26th, 2026"))
        assertEquals(kotlinx.datetime.LocalDate(2026, 11, 26), AutoText.parseRelease("2026-11-26T10:00:00Z"))
        assertNull(AutoText.parseRelease("pronto"))
    }

    // ───────────── Enlaces ─────────────

    @Test fun validacionDeEnlacesTambienMaliciosos() {
        val hex = "7c2ff2dd358547ae872e0617e0fef3e1"
        assertEquals("https://www.icloud.com/shortcuts/$hex", assertIs<ShortcutLinks.Check.Icloud>(ShortcutLinks.check("https://icloud.com/shortcuts/$hex")).url)
        assertIs<ShortcutLinks.Check.Icloud>(ShortcutLinks.check("https://www.icloud.com/shortcuts/$hex)."))
        listOf(
            "http://www.icloud.com/shortcuts/$hex",            // sin https
            "https://www.icloud.com/shortcuts/${hex.dropLast(1)}", // 31 caracteres
            "https://www.icloud.com/shortcuts/${hex}zz",       // basura detrás
            "https://www.icloud.com/shortcuts/api/records/$hex",
            "https://bit.ly/3abc", "https://tinyurl.com/x", "https://t.co/x",
            "https://user:pass@routinehub.co/shortcut/1/", "https://routinehub.co:8443/shortcut/1/", "https://192.168.1.10/a",
            "javascript:alert(1)", "shortcuts://import-shortcut?url=https://x.com/a.shortcut", "ftp://routinehub.co/", "",
            "https://routine hub.co/", "https://routinehub.co/shortcut/23246/",
        ).forEach { assertIs<ShortcutLinks.Check.Rejected>(ShortcutLinks.check(it), it) }
        assertIs<ShortcutLinks.Check.Trusted>(ShortcutLinks.check("https://routinehub.co/shortcut/13035/"))
        assertIs<ShortcutLinks.Check.Trusted>(ShortcutLinks.check("https://talk.automators.fm/t/123"))
        assertIs<ShortcutLinks.Check.Trusted>(ShortcutLinks.check("https://grabio.adityaarsharma.com/"), "host de autor del catálogo")
        // Hosts parecidos o desconocidos: solo con confirmación enseñando el host.
        assertEquals("www.icloud.com.evil.example", assertIs<ShortcutLinks.Check.Ask>(ShortcutLinks.check("https://www.icloud.com.evil.example/shortcuts/$hex")).host)
        assertIs<ShortcutLinks.Check.Ask>(ShortcutLinks.check("https://routinehub.co.evil.example/shortcut/1/"))
    }

    @Test fun instalarAbreElIcloudDelAutorOLaPublicacionYNuncaElSecundario() {
        val store = Store()
        val park = catalog.byId("where-did-i-park")!!
        val t = assertNotNull(store.startAutoInstall(park, t0))
        assertTrue(t.viaIcloud)
        assertEquals(park.icloudUrl, opener.opened.single())
        val inst = store.data.value.automations.installs.single()
        assertEquals(park.id, inst.id); assertEquals(t0, inst.at); assertEquals("icloud", inst.via)
        assertEquals(InstallState.STARTED, AutomationRanking.installState(park, store.data.value.automations), "iniciada no es instalada")
        catalog.visible.filter { it.icloudSecondary != null && it.installable }.forEach { i ->
            val target = assertNotNull(AutomationInstall.target(i), i.id)
            assertTrue(target.url != i.icloudSecondary, i.id)
        }
        val comp = catalog.byId("compressor")!!
        store.startAutoInstall(comp, t0)
        assertEquals(comp.url, opener.opened.last())
        assertTrue(opener.opened.none { it.startsWith("shortcuts://") })
    }

    @Test fun deduplicaPorRoutineHubIcloudYNombreConAutor() {
        val base = catalog.byId("compressor")!!
        val copia = base.copy(id = "copia", url = "https://shareshortcuts.com/shortcuts/99-compressor.html", stats = base.stats.take(1))
        val otro = catalog.byId("water-eject")!!
        val m = AutomationDedup.merge(listOf(copia, base, otro))
        assertEquals(2, m.size)
        val kept = m.first { it.routinehubId == base.routinehubId }
        assertEquals(base.url, kept.url, "se queda la publicación original")
        val park = catalog.byId("where-did-i-park")!!
        assertEquals(1, AutomationDedup.merge(listOf(park, park.copy(id = "p2", routinehubId = null, url = "https://shareshortcuts.com/x"))).size)
        val byName = AutomationDedup.merge(listOf(otro, otro.copy(id = "w2", routinehubId = null, icloudUrl = null, url = "https://shortcutsgallery.com/shortcuts/water-eject/")))
        assertEquals(1, byName.size)
        // El catálogo empaquetado ya no tiene duplicados.
        assertEquals(catalog.all.size, AutomationDedup.merge(catalog.all).size)
    }

    // ───────────── Atajos propios y nodo ─────────────

    @Test fun losAtajosPropiosUsanEnlacesYListasReales() {
        val all = OwnAutomations.all
        assertEquals(10, OwnAutomations.recipes.size)
        assertEquals(catalog.recipes.map { it.id }.toSet(), OwnAutomations.recipes.map { it.id }.toSet())
        assertTrue(all.any { it.kind == OwnKind.INTENT && it.intentName == "Registrar gasto en AllThis" })
        assertTrue(all.any { it.kind == OwnKind.INTENT && it.intentName == "Evento del coche en AllThis" })
        val hosts = setOf("capturar", "gasto", "aparcar", "trayecto", "recoger", "fichar", "hecho", "buscar", "capturas", "versiones", "traducir", "nuevo", "hoy", "reprogramar", "copia", "abrir", "accion")
        all.flatMap { it.links }.forEach { l ->
            assertTrue(l.url.startsWith("allthis://"), l.url)
            assertTrue(l.url.removePrefix("allthis://").substringBefore('?').substringBefore('/') in hosts, l.url)
        }
        assertEquals("AllThis · Gastos", OwnAutomations.byId("receta-gastos-apple-pay")!!.inbox)
        assertEquals("AllThis · Coche", OwnAutomations.byId("receta-aparcamiento")!!.inbox)
        // En LiveContainer las App Intents no existen; las recetas sí.
        val lc = HostInfo(InstallMode.LIVECONTAINER)
        assertFalse(OwnAutomations.available(OwnAutomations.byId("intent-gasto")!!, lc))
        assertTrue(OwnAutomations.available(OwnAutomations.byId("receta-nfc")!!, lc))
        assertTrue(OwnAutomations.available(OwnAutomations.byId("intent-gasto")!!, HostInfo(InstallMode.DIRECT)))
    }

    @Test fun elNodoEstaRegistradoComoLosDemas() {
        assertEquals(Screen.Automations, IosAvailability.ready[OwnNodes.SHORTCUTS])
        assertTrue(OwnNodes.children(NodeIds.AREA_AUTOMATIONS).any { it.id == OwnNodes.SHORTCUTS })
        assertTrue(IosAvailability.areaHasReady(NodeIds.AREA_AUTOMATIONS))
        assertEquals("nodo:${OwnNodes.SHORTCUTS}", GoTo.search("atajos", IosAvailability.ready.keys, emptyList()).first().key)
        assertEquals("nodo:${OwnNodes.SHORTCUTS}", GoTo.search("automatizaciones", IosAvailability.ready.keys, emptyList()).first().key)
        assertEquals(Screen.Automations, com.allthis.ios.ui.goToScreen("nodo:${OwnNodes.SHORTCUTS}"))
        assertEquals(OwnNodes.SHORTCUTS, screenNode(Screen.Automations))
        assertEquals(Screen.Automations, IosAvailability.screenFor(com.allthis.ios.data.IncomingLinks.parse("allthis://abrir?seccion=auto.shortcuts")!!))
        assertEquals("Centro de automatizaciones", com.allthis.ios.ui.nodeName(OwnNodes.SHORTCUTS))
        assertTrue(NodeLock.hiddenBody(OwnNodes.SHORTCUTS).contains("Centro de automatizaciones"))
    }

    @Test fun elEstadoVaEnAppDataConValoresPorDefecto() {
        val d = AppData()
        assertEquals(AutomationState(), d.automations)
        assertFalse(d.automations.notifyFavorites)
        val st = AutomationState(favorites = listOf("a"), installs = listOf(AutoInstall("a", 1, "1.0", "icloud")), owned = listOf(AutoOwned("a", 2, "1.0")),
            routinehub = mapOf("1" to RhLatest("1", "2.0")))
        val json = Json { ignoreUnknownKeys = true }
        assertEquals(st, json.decodeFromString(AutomationState.serializer(), json.encodeToString(AutomationState.serializer(), st)))
        // Una copia antigua (sin el campo) se lee con los valores por defecto.
        assertEquals(AutomationState(), json.decodeFromString(AppData.serializer(), "{}").automations)
    }

    // ───────────── Pantalla ─────────────

    private fun textOf(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun bajarHasta(tag: String) = rule.onNodeWithTag("auto_lista").performScrollToNode(hasTestTag(tag))

    @Test fun abrirBuscarVerFichaFavoritoYVolver() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Area(NodeIds.AREA_AUTOMATIONS)) }
        rule.onNodeWithText("Centro de automatizaciones").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("auto_lista").assertExists()
        // Al entrar con la caché vacía se intenta actualizar; sin red, lo dice con la fecha de los datos.
        rule.onNodeWithTag("auto_sin_conexion").assertExists()
        assertTrue(textOf("auto_sin_conexion").startsWith("Sin conexión · datos del "), textOf("auto_sin_conexion"))
        rule.onNodeWithTag("auto_que_consulta").assertExists()
        rule.onNodeWithTag("auto_buscar").performTextInput("quiero comprimir un vídeo")
        rule.waitForIdle()
        bajarHasta("auto_tarjeta_compressor")
        rule.onNodeWithTag("auto_tarjeta_compressor").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("auto_ficha").assertExists()
        rule.onNodeWithTag("auto_cifras").assertExists()
        rule.onNodeWithTag("auto_favorito").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf("compressor"), store.data.value.automations.favorites)
        rule.onNodeWithTag("auto_instalar").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("https://routinehub.co/shortcut/13035/", opener.opened.last())
        rule.onNodeWithTag("auto_ya_lo_tengo").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.automations.owned.any { it.id == "compressor" })
        rule.onNodeWithTag("auto_volver").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("auto_ficha").assertDoesNotExist()
        rule.onNodeWithTag("auto_lista").assertExists()
    }

    @Test fun laFichaDeUnBloqueadoNoTieneBotonDeInstalar() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Automations) }
        rule.onNodeWithTag("auto_buscar").performTextInput("mobilegestalt")
        rule.waitForIdle()
        bajarHasta("auto_tarjeta_save-mobilegestalt")
        rule.onNodeWithTag("auto_tarjeta_save-mobilegestalt").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("auto_motivo").assertExists()
        rule.onNodeWithTag("auto_instalar").assertDoesNotExist()
        rule.onNodeWithTag("auto_original").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(catalog.byId("save-mobilegestalt")!!.url, opener.opened.last())
    }

    @Test fun lasSeccionesYLosAtajosPropiosSeVen() {
        val store = Store()
        HostEnv.current = HostInfo(InstallMode.LIVECONTAINER)
        rule.setContent { AllThisIosApp(store, Screen.Automations) }
        listOf("auto_mas_descargados", "auto_tendencias", "auto_actualizados", "auto_nuevos", "auto_recomendados", "auto_favoritos", "auto_historial", "auto_propios")
            .forEach { bajarHasta(it); rule.onNodeWithTag(it).assertExists() }
        bajarHasta("auto_propio_receta-aparcamiento")
        rule.onNodeWithTag("auto_propio_receta-aparcamiento").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("auto_ficha_propia").assertExists()
        assertTrue(textOf("auto_modo").startsWith("Dentro de LiveContainer"), textOf("auto_modo"))
        rule.onNodeWithTag("auto_copiar_0").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNode(hasText("Copiado", substring = true)).assertExists()
        rule.onNodeWithTag("auto_volver").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("auto_lista").assertExists()
    }
}
