package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.AutoCatalog
import com.allthis.ios.data.AutoInstall
import com.allthis.ios.data.AutoOwned
import com.allthis.ios.data.AutoSort
import com.allthis.ios.data.AutoStatus
import com.allthis.ios.data.AutomationCatalogParser
import com.allthis.ios.data.AutomationConfig
import com.allthis.ios.data.AutomationNet
import com.allthis.ios.data.AutomationOpener
import com.allthis.ios.data.AutomationRanking
import com.allthis.ios.data.AutomationSafety
import com.allthis.ios.data.AutomationState
import com.allthis.ios.data.AutomationSync
import com.allthis.ios.data.BackupMerge
import com.allthis.ios.data.ExpenseCapture
import com.allthis.ios.data.ForumCache
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HttpReply
import com.allthis.ios.data.InstallState
import com.allthis.ios.data.LocalNotice
import com.allthis.ios.data.OwnAutomations
import com.allthis.ios.data.RhLatest
import com.allthis.ios.data.ShortcutLinks
import com.allthis.ios.data.Store
import com.allthis.ios.data.setAutoOwned
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Revisión del Centro de automatizaciones (dos revisores, 10-dic): periodos en las clasificaciones, copia de seguridad, límites del
 * foro, temas equivalentes de los excluidos, enlaces iCloud secundarios, cifras con fecha, versión al pulsar «Ya lo tengo», aviso de
 * error que se borra, ID de RoutineHub con ceros, recetas sin notas internas, iOS 27 confirmado y deduplicación en la app. Cada prueba
 * fallaba con el código de antes de la revisión.
 */
class CentroAutomatizacionesRevisionTest {
    @get:Rule val rule = createComposeRule()

    private val catalog get() = AutoCatalog.bundled
    private val t0 = 1_800_000_000_000L
    private val hour = 3600_000L
    private val day = 24 * hour

    private class FakeNet(var answer: (String) -> HttpReply) : AutomationNet {
        val log = mutableListOf<String>()
        override fun get(url: String, onResult: (HttpReply) -> Unit) { log += url; onResult(answer(url)) }
    }
    private class FakeOpener : AutomationOpener {
        val opened = mutableListOf<String>()
        override fun open(url: String) { opened += url }
    }

    private lateinit var net: FakeNet
    private val pauses = mutableListOf<Long>()
    private fun ok(body: String) = HttpReply(200, body.encodeToByteArray())
    private fun rhBody(version: String, release: String) =
        """{"result":"success","id":1,"Version":"$version","URL":"https://www.icloud.com/shortcuts/00000000000000000000000000000000","Notes":"x","Release":"$release"}"""
    private val forumOk = """{"users":[{"id":7,"username":"autora"}],"topic_list":{"topics":[{"id":101,"title":"Mi atajo de batería","views":3,"posters":[{"user_id":7}]}]}}"""

    @Before fun preparar() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-atajos-rev").toFile().path)
        HostEnv.reset(); AppTriggers.reset(); AutomationSync.reset(); AutomationConfig.reset()
        net = FakeNet { HttpReply(0, null) }
        pauses.clear()
        AutomationSync.net = net
        AutomationSync.opener = FakeOpener()
        AutomationSync.pause = { pauses += it }
        LocalNotice.posted.clear()
    }

    @After fun recoger() {
        rule.waitForIdle()
        HostEnv.reset(); AppTriggers.reset(); AutomationSync.reset(); AutomationConfig.reset()
    }

    private fun rank(p: String?) = when (p) { "total" -> 0; "mes" -> 1; "semana" -> 2; null -> 4; else -> 3 }

    // ── 1, 7 y 14: las clasificaciones nunca mezclan periodos y cada ficha dice qué lista es ──

    @Test fun ordenarPorDescargasOVotosNoMezclaPeriodos() {
        listOf(AutoSort.DOWNLOADS to false, AutoSort.VOTES to true).forEach { (sort, votes) ->
            val sorted = AutomationRanking.sort(catalog.visible, sort)
            val stats = sorted.map { AutomationRanking.rankStat(it, votes) }
            val periods = stats.map { it?.periodKey }
            assertEquals(periods.sortedBy(::rank), periods, "$sort: los totales primero, luego el mes y la semana")
            // Dentro de cada periodo, de más a menos.
            stats.filterNotNull().groupBy { it.periodKey }.values.forEach { g ->
                val n = g.map { (if (votes) it.votes else it.downloads)!! }
                assertEquals(n.sortedDescending(), n)
            }
            // Los grupos de la pantalla: uno por periodo y con su rótulo.
            val groups = AutomationRanking.periodGroups(catalog.visible, sort)
            assertEquals(groups.map { it.period }.distinct(), groups.map { it.period })
            assertEquals(sorted, groups.flatMap { it.items })
            groups.filter { it.period == "mes" }.forEach { assertTrue("último mes" in it.title, it.title) }
        }
        // battery-status (cifra del último mes) nunca queda en el bloque de los totales.
        val status = catalog.byId("battery-status")!!
        assertEquals("mes", AutomationRanking.rankStat(status, false)!!.periodKey)
        assertTrue(AutomationRanking.periodGroups(catalog.visible, AutoSort.DOWNLOADS).first { it.period == "total" }.items.none { it.id == "battery-status" })
    }

    @Test fun cadaClasificacionEsDeUnaFuenteYUnPeriodoConRotuloDistinto() {
        listOf(false, true).forEach { votes ->
            val sources = AutomationRanking.sources(catalog.visible, votes)
            assertEquals(sources.size, sources.map { it.title }.toSet().size, "rótulos repetidos: ${sources.map { it.title }}")
            sources.forEach { s ->
                AutomationRanking.topBySource(catalog.visible, s, votes).forEach { (_, st) -> assertEquals(s.period, st.periodKey); assertEquals(s.label, st.label) }
            }
            // El resumen de gluebyte da tres clasificaciones distintas (total, último mes y última semana si llegan a dos atajos).
            val glue = sources.filter { it.label == "RoutineHub (resumen de gluebyte)" }.map { it.period }
            if (!votes) assertTrue("total" in glue && "mes" in glue, glue.toString())
        }
        val titles = AutomationRanking.sources(catalog.visible, false).map { it.title }
        assertTrue(titles.any { it == "RoutineHub (listado por popularidad)" }, titles.toString())
        assertTrue(titles.any { it == "RoutineHub (resumen de gluebyte) · último mes" }, titles.toString())
    }

    // ── 6: la cifra de una tarjeta siempre con su fuente, periodo y fecha ──

    @Test fun laCifraDeLaTarjetaLlevaFuentePeriodoYFecha() {
        val line = assertNotNull(catalog.byId("battery-status")!!.primaryStat!!.figuresLine)
        assertTrue("último mes" in line && " · dato del " in line && "RoutineHub (resumen de gluebyte)" in line, line)
        catalog.visible.mapNotNull { it.primaryStat?.figuresLine }.forEach { assertTrue(" · dato del " in it, it) }
    }

    // ── 2: restaurar una copia no pierde los favoritos aunque aquí ya se hubiera entrado en el nodo ──

    @Test fun restaurarUneLosFavoritosYLasInstalacionesDeLaCopia() {
        val local = AppData(automations = AutomationState(favorites = listOf("water-eject"), lastError = "Sin conexión con el foro de Automators.",
            lastErrorAt = t0, rhPausedUntil = t0 + hour, owned = listOf(AutoOwned("water-eject", t0, "27.0")), knownVersions = mapOf("water-eject" to "27.0")))
        val backup = AppData(automations = AutomationState(favorites = listOf("compressor", "water-eject"),
            installs = listOf(AutoInstall("compressor", t0 - day, "1.0", "ficha")), owned = listOf(AutoOwned("compressor", t0 - day, "1.0"), AutoOwned("water-eject", 1, "1")),
            knownVersions = mapOf("compressor" to "1.0", "water-eject" to "1"), notifyFavorites = true, rhPausedUntil = 0, lastError = ""))
        val r = BackupMerge.fill(local, backup)
        val a = r.data.automations
        assertEquals(listOf("water-eject", "compressor"), a.favorites)
        assertEquals(listOf("compressor"), a.installs.map { it.id })
        assertEquals(setOf("water-eject", "compressor"), a.owned.map { it.id }.toSet())
        assertEquals("27.0", a.knownVersions["water-eject"], "lo de aquí gana")
        assertEquals("1.0", a.knownVersions["compressor"])
        assertTrue(a.notifyFavorites)
        // Lo que es de este iPhone no se toca.
        assertEquals(t0 + hour, a.rhPausedUntil)
        assertEquals("Sin conexión con el foro de Automators.", a.lastError)
        assertTrue(r.items >= 2)
        // Restaurar otra vez no cambia nada.
        assertEquals(a, BackupMerge.fill(r.data, backup).data.automations)
    }

    // ── 3: el foro, como mucho 3 peticiones por actualización y con pausas ──

    @Test fun elForoHaceComoMuchoTresPeticionesYNoRepiteEnSeguida() = runBlocking {
        val store = Store()
        net.answer = { HttpReply(503, null) }
        assertNotNull(AutomationSync.refreshForum(store, t0))
        assertEquals(3, net.log.size, "una por lista, sin reintentos")
        // Volver a entrar enseguida no repite la tanda.
        net.log.clear()
        assertFalse(AutomationSync.forumDue(store.data.value.automations, t0 + 60_000))
        assertNull(AutomationSync.refreshForum(store, t0 + 60_000))
        assertTrue(net.log.isEmpty())
        // Pasada una hora, sí.
        net.answer = { ok(forumOk) }
        assertNull(AutomationSync.refreshForum(store, t0 + hour))
        assertEquals(3, net.log.size)
    }

    @Test fun unRetryAfterDelForoParaLaTandaYSeRespeta() = runBlocking {
        val store = Store()
        net.answer = { HttpReply(429, null, mapOf("retry-after" to "600")) }
        assertNotNull(AutomationSync.refreshForum(store, t0))
        assertEquals(1, net.log.size, "ante un 429 no se piden las otras listas")
        val st = store.data.value.automations
        assertTrue(st.forumPausedUntil >= t0 + hour)
        net.log.clear()
        assertNull(AutomationSync.refreshForum(store, t0 + 30 * 60_000))
        assertNull(AutomationSync.topicLinks(5, store = store, now = t0 + 30 * 60_000))
        assertTrue(net.log.isEmpty())
        // Sin conexión no cuenta como intento: al volver la red se pide enseguida.
        val s2 = Store().also { s -> s.update { it.copy(automations = AutomationState()) } }
        net.answer = { HttpReply(0, null) }
        AutomationSync.refreshForum(s2, t0)
        assertEquals(1, net.log.size)
        assertTrue(AutomationSync.forumDue(s2.data.value.automations, t0 + 1000))
    }

    // ── 4 y 17: los temas equivalentes de los excluidos no se enseñan ──

    @Test fun losTemasConNombresEquivalentesDeLosExcluidosSeOcultan() {
        listOf("Spotify to MP3 downloader", "Shazam → MP3", "shazam to mp3 v3", "E-Sign No Revoke for iOS 27", "E-Sign No Revoke shortcut",
            "e sign certificados", "UNQ Cinema 2026", "Everything sideloading", "MP3 desde Spotify").forEach { assertTrue(AutomationSafety.hiddenTopic(it, catalog), it) }
        listOf("Mi atajo de batería", "Spotify playlist to Apple Music", "Shazam a una nota", "Design signs for my shop", "Compressor 2.0").forEach {
            assertFalse(AutomationSafety.hiddenTopic(it, catalog), it)
        }
    }

    // ── 5: un enlace iCloud secundario del foro lleva a la ficha del catálogo, nunca a instalarlo ──

    @Test fun unEnlaceSecundarioDelForoLlevaALaFichaDelCatalogo() = runBlocking {
        val body = """{"post_stream":{"posts":[{"cooked":"<a href=\"https://www.icloud.com/shortcuts/97d0347d1e4c4fbd9c1cb82d6bf0b76f\">x</a> <a href=\"https://icloud.com/shortcuts/0123456789abcdef0123456789abcdef\">y</a>"}]}}"""
        net.answer = { ok(body) }
        val links = assertNotNull(AutomationSync.topicLinks(1))
        assertEquals("charge-time", links.first { it.url.endsWith("97d0347d1e4c4fbd9c1cb82d6bf0b76f") }.catalogId)
        assertNull(links.first { it.url.endsWith("0123456789abcdef0123456789abcdef") }.catalogId, "uno desconocido sigue siendo de un usuario, sin verificar")
    }

    // ── 8: «Ya lo tengo» sin versión comprobada y la ficha que no se descarta si hay otra actualización ──

    @Test fun yaLoTengoSinConsultarNoApuntaLaVersionDelCatalogo() = runBlocking {
        val bc = catalog.byId("battery-checker")!!
        // Caso del revisor: RoutineHub ya publica la 8.0 (después del catálogo) y la persona la instaló.
        val s = Store()
        s.setAutoOwned(bc, true, t0)
        assertEquals("", s.data.value.automations.knownVersions[bc.id])
        net.answer = { ok(rhBody("8.0", "December 20, 2026")) }
        AutomationSync.refreshRoutineHub(s, listOf(bc.routinehubId!!), t0 + hour)
        assertEquals("8.0", s.data.value.automations.knownVersions[bc.id])
        assertEquals(InstallState.OWNED, AutomationRanking.installState(bc, s.data.value.automations), "sin «Actualización disponible» falsa")
        // Si la versión salió DESPUÉS de «Ya lo tengo», tenía la anterior: sí hay actualización.
        val s2 = Store().also { x -> x.update { it.copy(automations = AutomationState()) } }
        s2.setAutoOwned(bc, true, t0)
        net.answer = { ok(rhBody("8.1", "February 1, 2027")) }
        AutomationSync.refreshRoutineHub(s2, listOf(bc.routinehubId!!), t0 + 20 * day)
        assertEquals(bc.baselineVersion, s2.data.value.automations.knownVersions[bc.id])
        assertEquals(InstallState.UPDATE, AutomationRanking.installState(bc, s2.data.value.automations))
        // Con RoutineHub consultado hoy, se apunta la versión publicada.
        val s3 = Store().also { x -> x.update { it.copy(automations = AutomationState(routinehub = mapOf(bc.routinehubId!! to RhLatest(bc.routinehubId!!, "8.0", "", "", t0, t0, 200)))) } }
        s3.setAutoOwned(bc, true, t0 + hour)
        assertEquals("8.0", s3.data.value.automations.knownVersions[bc.id])
    }

    @Test fun laFichaEsperaALaActualizacionEnCursoEnVezDeDescartarse() = runBlocking {
        val store = Store()
        val gate = CompletableDeferred<Unit>()
        net.answer = { url -> if (url.contains("routinehub")) ok(rhBody("1.0", "December 1, 2026")) else ok(forumOk) }
        AutomationSync.pause = { gate.await() }
        val all = launch { AutomationSync.refreshAll(store, t0) }
        yield()
        assertTrue(AutomationSync.busy.value, "la actualización completa está en curso")
        val item = catalog.visible.first { it.installable && it.routinehubId != null && it.routinehubId !in AutomationSync.candidates(AutomationState()).take(25) }
        var report: AutomationSync.RhReport? = null
        var done = false
        val one = launch { report = AutomationSync.refreshOne(store, item, t0); done = true }
        yield()
        assertFalse(done)
        gate.complete(Unit)
        all.join(); one.join()
        assertNotNull(report, "antes se descartaba (null) sin consultar nada")
        assertEquals(1, report!!.asked)
        assertTrue(store.data.value.automations.routinehub.containsKey(item.routinehubId))
    }

    // ── 9 y 16: el aviso «Sin conexión» se borra cuando la actualización va bien ──

    @Test fun elAvisoDeSinConexionSeBorraSiLaActualizacionVaBien() = runBlocking {
        val store = Store()
        val ids = AutomationSync.candidates(AutomationState())
        store.update { d -> d.copy(automations = AutomationState(lastError = "Sin conexión con el foro de Automators.", lastErrorAt = t0 - hour,
            rhCheckedAt = t0 - hour, routinehub = ids.associateWith { RhLatest(it, "1", "", "", t0 - 2 * hour, t0 - 2 * hour, 200) },
            forum = ForumCache(fetchedAt = t0 - 13 * hour))) }
        net.answer = { ok(forumOk) }
        val msg = AutomationSync.refreshAll(store, t0)
        assertTrue(net.log.none { it.contains("routinehub") }, "RoutineHub no tenía nada pendiente")
        assertEquals("", store.data.value.automations.lastError, msg)
    }

    // ── 10: ceros delante y mayúsculas en las fichas de RoutineHub de los excluidos ──

    @Test fun lasFichasDeExcluidosConCerosOMayusculasSeRechazan() {
        listOf("https://routinehub.co/shortcut/015144/", "https://routinehub.co/Shortcut/15144/", "https://routinehub.co/shortcut/0015144",
            "https://routinehub.co/shortcut/15144/changelog", "https://www.routinehub.co/SHORTCUT/017349/").forEach {
            assertIs<ShortcutLinks.Check.Rejected>(ShortcutLinks.check(it), it)
        }
        assertEquals("13035", ShortcutLinks.routinehubIdOf("https://routinehub.co/Shortcut/013035/"))
        assertIs<ShortcutLinks.Check.Trusted>(ShortcutLinks.check("https://routinehub.co/shortcut/13035/"))
        assertNull(ShortcutLinks.normRoutinehubId("000"))
    }

    // ── 13: las recetas no enseñan notas internas de la investigación ──

    @Test fun lasRecetasNoTienenNotasInternasYUsanLaListaReal() {
        OwnAutomations.all.flatMap { it.steps }.forEach {
            assertFalse(Regex("sin verificar|sin confirmar aqu|esta investigaci|diseño actual", RegexOption.IGNORE_CASE).containsMatchIn(it), it)
        }
        val gastos = OwnAutomations.byId("receta-gastos-apple-pay")!!.steps
        assertTrue(gastos.any { ExpenseCapture.LIST_NAME in it && "AT|gasto" in it }, gastos.toString())
        assertTrue(OwnAutomations.byId("receta-nfc")!!.steps.any { "allthis://gasto" in it })
    }

    // ── 15: iOS 27 confirmado solo con una afirmación positiva ──

    @Test fun ios27SoloSeDaPorConfirmadoConUnaAfirmacionPositiva() {
        assertEquals(setOf("water-eject", "battery-checker"), catalog.all.filter { it.ios27Confirmed }.map { it.id }.toSet())
        listOf("battery-report", "instagram-media-saver", "save-mobilegestalt").forEach { assertFalse(catalog.byId(it)!!.ios27Confirmed, it) }
    }

    // ── 20: la deduplicación se aplica al catálogo de la app ──

    @Test fun elCatalogoDeLaAppSaleDeduplicado() {
        val json = """{"consultado":"2026-12-10","items":[
            {"id":"a","name":"Yas Download","url":"https://shareshortcuts.com/shortcuts/1-y.html","routinehubId":"5","author":"yas8p"},
            {"id":"b","name":"Yas Download","url":"https://routinehub.co/shortcut/5/","routinehubId":"0005","author":"yas8p"},
            {"id":"c","name":"Spotify MP3 limpio","url":"https://shareshortcuts.com/shortcuts/2-s.html","routinehubId":"17349","author":"otro"},
            {"id":"d","name":"Spotify ➤ MP3","url":"https://routinehub.co/shortcut/17349/","routinehubId":"17349","author":"Pola219","risk":"excluir"}]}"""
        val c = AutomationCatalogParser.parse(json)
        assertEquals(listOf("b"), c.visible.map { it.id }, "se queda la publicación original y la copia de un excluido no sale")
        assertEquals(AutoStatus.HIDDEN, c.all.first { it.id == "c" }.status)
        assertIs<ShortcutLinks.Check.Rejected>(ShortcutLinks.check("https://routinehub.co/shortcut/17349/", c))
    }

    // ── 6, 7, 19 y 21 en pantalla ──

    private fun textOf(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

    @Test fun enPantallaLasCifrasLlevanFechaYLosTextosNoPrometenDeMas() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Automations) }
        rule.waitForIdle()
        assertTrue("RoutineHub ve qué atajos se consultan" in textOf("auto_que_consulta"), textOf("auto_que_consulta"))
        rule.onNodeWithTag("auto_lista").performScrollToNode(hasTestTag("auto_mas_descargados_fuente"))
        assertTrue(textOf("auto_mas_descargados_fuente").startsWith("Clasificación: RoutineHub ("), textOf("auto_mas_descargados_fuente"))
        rule.onNodeWithTag("auto_buscar").performTextInput("batería")
        rule.waitForIdle()
        rule.onNodeWithTag("auto_lista").performScrollToNode(hasTestTag("auto_tarjeta_battery-status"))
        val line = textOf("auto_cifra_tarjeta_battery-status")
        assertTrue("último mes" in line && "dato del" in line, line)
        rule.onNodeWithTag("auto_lista").performScrollToNode(hasTestTag("auto_tarjeta_battery-checker"))
        rule.onNodeWithTag("auto_tarjeta_battery-checker").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("auto_aviso_duplicados", useUnmergedTree = true).performScrollTo()
        assertTrue("no está comprobado en iOS 27" in textOf("auto_aviso_duplicados"), textOf("auto_aviso_duplicados"))
    }
}
