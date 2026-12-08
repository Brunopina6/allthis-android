package com.allthis.ios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.CaptureType
import com.allthis.ios.data.CleanThis
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.DaySummary
import com.allthis.ios.data.DiskArea
import com.allthis.ios.data.DiskSpace
import com.allthis.ios.data.Downloader
import com.allthis.ios.data.LlmCatalog
import com.allthis.ios.data.LlmFile
import com.allthis.ios.data.LlmFormat
import com.allthis.ios.data.LlmPhase
import com.allthis.ios.data.LlmPrompts
import com.allthis.ios.data.LlmSpec
import com.allthis.ios.data.LocalAiModel
import com.allthis.ios.data.LocalLlmBridge
import com.allthis.ios.data.LocalLlmEngine
import com.allthis.ios.data.SpeedMeter
import com.allthis.ios.data.Store
import com.allthis.ios.data.setNodeLocked
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import javax.swing.SwingUtilities
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Motor falso y determinista (en el iPhone es MLX en Swift). Responde con [reply] según las instrucciones recibidas y
 * entrega la respuesta palabra a palabra, como el motor real.
 */
class FakeLlm(var reply: (system: String, prompt: String) -> String = { _, _ -> "" }) : LocalLlmEngine {
    var loaded = false
    var loads = 0
    var unloads = 0
    var cancels = 0
    var failLoad: String? = null
    val prompts = mutableListOf<Pair<String, String>>()

    override fun load(directory: String, done: (String?) -> Unit) {
        loads++
        if (failLoad != null) return done(failLoad)
        if (!File(directory, "config.json").exists()) return done("Falta config.json")
        loaded = true
        done(null)
    }

    override fun generate(system: String, prompt: String, maxTokens: Int, onToken: (String) -> Unit, done: (String?) -> Unit) {
        if (!loaded) return done("El modelo no está cargado.")
        prompts += system to prompt
        Regex("\\S+\\s*").findAll(reply(system, prompt)).forEach { onToken(it.value) }
        done(null)
    }

    override fun cancel() { cancels++ }
    override fun unload() { loaded = false; unloads++ }
    override fun isLoaded(): Boolean = loaded
}

class LocalAiTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private val now = LocalDateTime(2026, 12, 7, 10, 0)
    private val roomy = DiskSpace(64_000_000_000, 20_000_000_000, null)

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private val config = """{"model_type":"qwen3"}""".encodeToByteArray()
    private val weights = ByteArray(300_000) { (it * 31 % 251).toByte() }
    private val small = LlmSpec("prueba", "Modelo de prueba", "prueba/modelo", "abc123", "Apache 2.0",
        listOf(LlmFile("config.json", config.size.toLong(), sha(config)), LlmFile("model.safetensors", weights.size.toLong(), sha(weights))))
    private val served = mutableMapOf<String, ByteArray>()

    @Before fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-ia").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        served.clear()
        served[small.url(small.files[0])] = config
        served[small.url(small.files[1])] = weights
        Downloader.fake = { served[it] }
        Downloader.hold = false
        AppDisk.fakeSpace = null
        LocalLlmBridge.engine = null
        LocalAiModel.reset(small)
    }

    @After fun fin() {
        LocalLlmBridge.engine = null
        Downloader.fake = null
        LocalAiModel.reset()
    }

    /** Deja correr lo que se mandó al hilo principal (en el ordenador, el de Swing) hasta que se cumpla [cond]. */
    private fun until(ms: Long = 10_000, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!cond()) {
            check(System.currentTimeMillis() < end) { "No se cumplió a tiempo" }
            SwingUtilities.invokeAndWait {}
            Thread.sleep(10)
        }
    }

    private fun install(engine: FakeLlm = FakeLlm()): FakeLlm {
        LocalLlmBridge.engine = engine
        LocalAiModel.refresh()
        assertNull(LocalAiModel.download(roomy))
        until { LocalAiModel.status.value.installed && !LocalAiModel.status.value.busy }
        return engine
    }

    // ---- Lógica pura ----

    @Test fun catalogoFijadoYVerificable() {
        val q = LlmCatalog.qwen3
        assertEquals("mlx-community/Qwen3-0.6B-4bit", q.repo)
        assertEquals(346_934_932L, q.totalBytes)
        assertTrue(q.files.all { Regex("^[0-9a-f]{64}$").matches(it.sha256) })
        assertTrue(q.files.all { q.url(it).startsWith("https://huggingface.co/mlx-community/Qwen3-0.6B-4bit/resolve/${q.revision}/") })
        assertEquals(40, q.revision.length, "revisión fija (commit), no «main»")
        assertTrue(listOf("config.json", "tokenizer.json", "tokenizer_config.json", "model.safetensors").all { n -> q.files.any { it.name == n } })
        assertEquals("346,9 MB", LlmFormat.mb(q.totalBytes))
    }

    @Test fun progresoYVelocidad() {
        assertEquals("123,4 de 346,9 MB · 35 % · 4,2 MB/s · quedan menos de 1 min", LlmFormat.progress(123_400_000, 346_900_000, 4_200_000.0))
        assertEquals("0,0 de 1,0 MB · 0 %", LlmFormat.progress(0, 1_000_000, 0.0))
        assertEquals("512 kB/s", LlmFormat.speed(512_000.0))
        val m = SpeedMeter()
        m.add(0, 0)
        assertEquals(0.0, m.add(100, 200), "menos de medio segundo: aún sin medir")
        assertEquals(1_000_000.0, m.add(1_000_000, 1000))
        assertEquals(1_000_000.0, m.add(2_000_000, 2000))
    }

    @Test fun organizarLeeLaRespuestaConReglas() {
        val original = "Mañana llamar al dentista a las 10 y comprar pan. Idea: pintar el salón. www.ejemplo.es/receta"
        val raw = """
            <think>
            </think>
            1. TAREA | Llamar al dentista | Mañana llamar al dentista a las 10
            - TAREA | Comprar pan | comprar pan
            NOTA | Pintar el salón | Idea: pintar el salón
            TAREA | Pagar la hipoteca | pagar la hipoteca del banco
            NOTA | Receta | www.ejemplo.es/receta
            Esto es una explicación que sobra
        """.trimIndent()
        val items = LlmPrompts.parseOrganize(raw, original, now)
        assertEquals(listOf("Llamar al dentista", "Comprar pan", "Pintar el salón", "Receta"), items.map { it.title }, "lo inventado (hipoteca) se descarta")
        assertTrue(items.all { it.fromAi })
        assertEquals(LocalDate(2026, 12, 8), items[0].due, "la fecha la calcula la app")
        assertEquals(LocalTime(10, 0), items[0].time)
        assertEquals(CaptureType.NOTE, items[2].type)
        assertNull(items[2].due)
        assertEquals(CaptureType.LINK, items[3].type)
        assertEquals("https://www.ejemplo.es/receta", items[3].url)
        // Respuesta inútil: se usan las reglas de siempre.
        val rules = LlmPrompts.parseOrganize("No sé qué decir.", "Comprar pilas\nIdea para el viaje", now)
        assertEquals(listOf("Comprar pilas", "Idea para el viaje"), rules.map { it.title })
        assertFalse(rules.any { it.fromAi })
    }

    @Test fun limpiezaYRecorte() {
        assertEquals("Hola", LlmPrompts.clean("<think>razono</think>\nHola<|im_end|>"))
        assertEquals("", LlmPrompts.clean("<think>a medias"))
        assertEquals("Hola", LlmPrompts.clean("sobra</think> Hola"))
        val long = "palabra ".repeat(1000)
        val cut = LlmPrompts.cut(long, 100)
        assertTrue(cut.length <= 101 && cut.endsWith("palabra…"))
        val hits = (1..40).map { DataSearch.Hit("Notas", "Nota $it", "x".repeat(200)) }
        val facts = LlmPrompts.facts(hits)
        assertTrue(facts.size <= LlmPrompts.MAX_FACTS && facts.sumOf { it.length } <= LlmPrompts.MAX_INPUT)
        val p = LlmPrompts.askPrompt("¿Cuándo vence el seguro?", listOf("[Notas] Seguro — vence en marzo"))
        assertTrue(p.startsWith("DATOS:\n- [Notas] Seguro — vence en marzo") && p.endsWith("PREGUNTA: ¿Cuándo vence el seguro?"))
        val s = DaySummary(LocalDate(2026, 12, 7), listOf("Tarea: A"), listOf("Cita: B"), 12_345, 0, 3)
        assertEquals(listOf("Hoy: Tarea: A", "Mañana: Cita: B", "Gastos del mes: ${com.allthis.ios.data.Format.money(12_345)} en 3 movimientos"), LlmPrompts.dayLines(s))
    }

    // ---- Descarga, integridad y borrado ----

    @Test fun sinMotorNoSeDescarga() {
        assertNotNull(LocalAiModel.download(roomy))
        assertFalse(LocalAiModel.status.value.engine)
        assertFalse(LocalAiModel.installed())
    }

    @Test fun descargaComprobadaReanudableYBorrable() {
        LocalLlmBridge.engine = FakeLlm()
        LocalAiModel.refresh()
        // Sin espacio no empieza.
        assertNotNull(LocalAiModel.download(DiskSpace(1_000_000_000, 1_000, 1_000)))
        assertEquals(LlmPhase.IDLE, LocalAiModel.status.value.phase)
        // El archivo grande llega dañado: se rechaza y no se guarda, pero lo bueno se conserva.
        served[small.url(small.files[1])] = weights.copyOf().also { it[0] = 99 }
        assertNull(LocalAiModel.download(roomy))
        until { !LocalAiModel.status.value.busy }
        val st = LocalAiModel.status.value
        assertFalse(st.installed)
        assertTrue(st.message!!.contains("SHA-256"), st.message)
        assertTrue(File(LocalAiModel.dir(), "config.json").exists())
        assertFalse(File(LocalAiModel.dir(), "model.safetensors").exists())
        // Reintento: solo falta el grande.
        served[small.url(small.files[1])] = weights
        val asked = mutableListOf<String>()
        Downloader.fake = { asked += it; served[it] }
        assertNull(LocalAiModel.download(roomy))
        until { !LocalAiModel.status.value.busy }
        assertTrue(LocalAiModel.status.value.installed, LocalAiModel.status.value.message)
        assertEquals(listOf(small.url(small.files[1])), asked)
        assertEquals(small.totalBytes, LocalAiModel.status.value.received)
        assertNotNull(LocalAiModel.download(roomy), "ya descargado")
        // CleanThis no lo ofrece: se borra desde el Asistente.
        val items = CleanThis.scan()
        assertTrue(items.filter { it.area == DiskArea.CACHES && it.rel.startsWith("ia-local/") }.all { !it.selectable })
        assertTrue(LocalAiModel.delete())
        assertFalse(LocalAiModel.installed())
        assertFalse(File(LocalAiModel.dir(), "config.json").exists())
    }

    @Test fun cancelarLaDescarga() {
        LocalLlmBridge.engine = FakeLlm()
        LocalAiModel.refresh()
        Downloader.hold = true
        assertNull(LocalAiModel.download(roomy))
        assertEquals(LlmPhase.DOWNLOADING, LocalAiModel.status.value.phase)
        LocalAiModel.cancelDownload()
        until { !LocalAiModel.status.value.busy }
        assertFalse(LocalAiModel.installed())
        assertTrue(LocalAiModel.status.value.message!!.contains("cancelada"))
        Downloader.hold = false
    }

    // ---- Generación y memoria ----

    @Test fun generaCargaYLibera() {
        val e = install(FakeLlm { _, _ -> "<think>x</think>Hola qué tal" })
        var partial = ""; var out: String? = null; var err: String? = null
        LocalAiModel.run("sis", "pregunta", 50, { partial = it }) { o, er -> out = o; err = er }
        until { out != null || err != null }
        assertEquals("Hola qué tal", out); assertNull(err)
        assertEquals("Hola qué tal", partial)
        assertEquals(1, e.loads)
        assertTrue(LocalAiModel.status.value.loaded)
        // Segunda vez: ya estaba cargado.
        out = null
        LocalAiModel.run("sis", "otra", 50, {}) { o, _ -> out = o }
        until { out != null }
        assertEquals(1, e.loads)
        LocalAiModel.release()
        assertFalse(e.loaded); assertEquals(1, e.unloads)
        assertFalse(LocalAiModel.status.value.loaded)
        // Aviso de memoria de iOS.
        e.loaded = true
        LocalLlmBridge.memoryWarning()
        until { LocalAiModel.status.value.message?.contains("memoria") == true }
        assertFalse(LocalAiModel.status.value.loaded)
        // Fallo al cargar.
        e.loaded = false; e.failLoad = "sin memoria"
        err = null
        LocalAiModel.run("s", "p", 10, {}) { _, er -> err = er }
        until { err != null }
        assertEquals("sin memoria", err)
        assertEquals(LlmPhase.IDLE, LocalAiModel.status.value.phase)
    }

    @Test fun sinModeloNoGenera() {
        LocalLlmBridge.engine = FakeLlm()
        var err: String? = null
        LocalAiModel.run("s", "p", 10, {}) { _, e -> err = e }
        assertEquals("Descarga primero el modelo.", err)
    }

    // ---- Pantalla ----

    @Test fun sinMotorElAsistenteLoDice() {
        rule.setContent { AllThisIosApp(Store(), Screen.Assistant) }
        rule.onNodeWithText("no tiene el motor de IA local", substring = true).assertExists()
        rule.onAllNodesWithTag("organizar-ia").assertCountEqualsZero()
        rule.onAllNodesWithTag("descargar-ia").assertCountEqualsZero()
    }

    @Test fun descargarDesdeElAsistente() {
        LocalLlmBridge.engine = FakeLlm()
        AppDisk.fakeSpace = roomy
        rule.setContent { AllThisIosApp(Store(), Screen.Assistant) }
        rule.onNodeWithText("Descargar el modelo (0,3 MB)").assertExists()
        rule.onNodeWithTag("descargar-ia").performClick()
        // Hay que confirmarlo: hasta entonces no se descarga nada.
        assertFalse(LocalAiModel.status.value.busy)
        rule.onNodeWithTag("confirmar-descarga-ia").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("borrar-ia").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Modelo descargado y comprobado", substring = true).assertExists()
        rule.onNodeWithTag("organizar-ia").assertExists()
        rule.onNodeWithTag("borrar-ia").performClick()
        rule.onNodeWithTag("confirmar-borrar-ia").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("descargar-ia").fetchSemanticsNodes().isNotEmpty() }
        assertFalse(LocalAiModel.installed())
    }

    @Test fun organizarConIaYConfirmar() {
        val e = install(FakeLlm { s, _ -> if (s == LlmPrompts.organizeSystem) "TAREA | Comprar pilas | Comprar pilas\nNOTA | Viaje a Roma | Idea para el viaje a Roma" else "" })
        val store = Store()
        val show = androidx.compose.runtime.mutableStateOf(true)
        rule.setContent { if (show.value) AllThisIosApp(store, Screen.Assistant) }
        rule.onNodeWithTag("texto-organizar").performTextInput("Comprar pilas\nIdea para el viaje a Roma")
        rule.onNodeWithTag("organizar-ia").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("organizado-1").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Viaje a Roma").assertExists()
        rule.onNodeWithText("Nota · IA").assertExists()
        assertTrue(e.prompts.single().second.contains("Idea para el viaje a Roma"))
        // Nada se guarda sin confirmar.
        assertTrue(store.data.value.tasks.isEmpty() && store.data.value.notes.isEmpty())
        rule.onNodeWithTag("guardar-organizado").performClick()
        rule.onNodeWithText("Guardado: 2 en Tareas y Notas.").assertExists()
        assertEquals(listOf("Comprar pilas"), store.data.value.tasks.map { it.title })
        assertEquals(listOf("Viaje a Roma"), store.data.value.notes.map { it.title })
        assertTrue(e.loaded)
        // Al salir de la pantalla se libera la memoria.
        show.value = false
        rule.waitForIdle()
        assertFalse(e.loaded)
    }

    @Test fun preguntarYMiDiaConIa() {
        val e = install(FakeLlm { s, p -> if (s == LlmPrompts.askSystem) "La póliza vence en marzo." else if (s == LlmPrompts.daySystem) "Hoy toca renovar el seguro." else "" })
        val store = Store()
        store.saveNote(null, "Seguro del coche", "Póliza 1234, vence en marzo")
        store.addTask("Renovar seguro", LocalDate(2026, 12, 7).toString())
        rule.setContent { AllThisIosApp(store, Screen.Assistant) }
        rule.onNodeWithText("Preguntar").performClick()
        rule.onNodeWithTag("pregunta").performTextInput("póliza")
        rule.onNodeWithTag("preguntar-ia").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("La póliza vence en marzo.").fetchSemanticsNodes().isNotEmpty() }
        val asked = e.prompts.last().second
        assertTrue(asked.contains("[Notas] Seguro del coche") && asked.endsWith("PREGUNTA: póliza"), asked)
        rule.onNodeWithText("Mi día").performClick()
        rule.onNodeWithTag("resumir-ia").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Hoy toca renovar el seguro.").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(e.prompts.last().second.startsWith("Elementos del día:"))
        // La IA solo responde: no ha creado ni cambiado nada.
        assertEquals(1, store.data.value.tasks.size); assertEquals(1, store.data.value.notes.size)
    }

    // ---- Lo que nunca llega al modelo ----

    @Test fun sinDatosNoSeLlamaAlModelo() {
        assertNull(LlmPrompts.askOrNull("póliza", emptyList()))
        assertNull(LlmPrompts.askOrNull("  ", listOf(DataSearch.Hit("Notas", "A", "b"))))
        assertFalse(LlmPrompts.hasDayData(DaySummary(LocalDate(2026, 12, 7), emptyList(), emptyList(), 0, 0, 0)))
        assertTrue(LlmPrompts.hasDayData(DaySummary(LocalDate(2026, 12, 7), emptyList(), emptyList(), 100, 0, 1)))
        val e = install(FakeLlm { _, _ -> "Inventado" })
        rule.setContent { AllThisIosApp(Store(), Screen.Assistant) }
        rule.onNodeWithText("Preguntar").performClick()
        rule.onNodeWithTag("pregunta").performTextInput("póliza")
        rule.onNodeWithTag("preguntar-ia").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText(LlmPrompts.NOTHING).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Mi día").performClick()
        rule.onNodeWithTag("resumir-ia").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText(LlmPrompts.NOTHING_TODAY).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(e.prompts.isEmpty(), "sin datos no se pregunta nada al modelo")
        rule.onAllNodesWithText("Inventado").assertCountEqualsZero()
    }

    @Test fun lasSeccionesProtegidasNoLleganAlModelo() {
        com.allthis.ios.data.NodeLock.lockAll()
        Biometrics.available = "Face ID"
        val e = install(FakeLlm { _, _ -> "Respuesta." })
        val store = Store()
        store.saveNote(null, "Póliza secreta", "Número 999-SECRETO")
        store.addTask("Renovar la póliza", LocalDate(2026, 12, 7).toString())
        store.setNodeLocked("mind.notes", true)
        rule.setContent { AllThisIosApp(store, Screen.Assistant) }
        rule.onNodeWithText("Preguntar").performClick()
        rule.onNodeWithTag("pregunta").performTextInput("póliza")
        rule.onNodeWithTag("preguntar-ia").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Respuesta.").fetchSemanticsNodes().isNotEmpty() }
        val asked = e.prompts.single().second
        assertTrue(asked.contains("Renovar la póliza"), asked)
        assertFalse(asked.contains("SECRETO") || asked.contains("Póliza secreta"), "una sección protegida y sin desbloquear no llega al modelo")
        // Solo con lo protegido no hay nada que preguntar: no se llama al modelo.
        store.update { d -> d.copy(tasks = emptyList()) }
        rule.waitForIdle()
        rule.onNodeWithTag("preguntar-ia").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText(LlmPrompts.NOTHING).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, e.prompts.size)
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.assertCountEqualsZero() =
        assertEquals(0, fetchSemanticsNodes().size)
}
