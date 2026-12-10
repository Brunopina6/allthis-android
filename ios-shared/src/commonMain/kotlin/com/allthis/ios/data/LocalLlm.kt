package com.allthis.ios.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// IA local del iPhone (nodo system.ai / ai.assistant). Equivale al motor de Android (LiteRT-LM con Qwen3 0,6B), aquí con
// MLX Swift. Reparto: la descarga, la comprobación SHA-256, el borrado, los textos para el modelo y la lectura de sus
// respuestas son Kotlin (se prueban en el ordenador con un motor falso); Swift (iosApp/AllThis/LocalLlmMlx.swift) solo
// carga el modelo ya comprobado y genera texto. Nada sale del teléfono salvo la descarga del modelo, que pide la persona.

/**
 * Motor que implementa Swift con MLX y registra al arrancar (`LocalLlmBridge.shared.engine = …`). Los avisos pueden llegar
 * desde cualquier hilo: [LocalAiModel] los pasa al hilo principal.
 */
interface LocalLlmEngine {
    /** Carga el modelo de la carpeta [directory] (archivos ya comprobados). [done]: null si fue bien o el motivo. */
    fun load(directory: String, done: (String?) -> Unit)

    /** Genera la respuesta: [onToken] recibe cada trozo de texto y [done] null al terminar o el motivo del fallo. */
    fun generate(system: String, prompt: String, maxTokens: Int, onToken: (String) -> Unit, done: (String?) -> Unit)

    /** Detiene la generación en curso (si la hay). */
    fun cancel()

    /** Libera el modelo de la memoria. */
    fun unload()

    fun isLoaded(): Boolean
}

/** Registro del motor. Sin motor (ordenador, iPhone simulado) el Asistente funciona con reglas, como antes, y lo dice. */
object LocalLlmBridge {
    var engine: LocalLlmEngine? = null

    /**
     * Medidor de memoria (plan 3.7, 10-dic): Swift lo registra con `os_proc_available_memory()` y la RAM física. Va aparte de
     * [LocalLlmEngine] para no cambiar el motor. Sin medidor (ordenador), la recomendación dice que no se sabe.
     */
    var memory: MemoryProbe? = null

    /** Swift avisa de que iOS pidió memoria y el modelo se ha liberado. */
    fun memoryWarning() = MainThread.post { LocalAiModel.onMemoryWarning() }
}

/** Memoria del iPhone. 0 = desconocido. Puede llamarse desde cualquier hilo. */
interface MemoryProbe {
    /** Lo que le queda a ESTA app antes de que iOS la cierre (`os_proc_available_memory`, en bytes). */
    fun availableBytes(): Long
    /** RAM física del iPhone (`ProcessInfo.physicalMemory`, en bytes). */
    fun physicalBytes(): Long
}

/** Un archivo del modelo con su tamaño y su SHA-256 fijados en el código (si cambia en Hugging Face, se rechaza). */
data class LlmFile(val name: String, val size: Long, val sha256: String)

data class LlmSpec(
    val id: String,
    val name: String,
    val repo: String,
    /** Revisión fija del repositorio (commit): siempre los mismos archivos. */
    val revision: String,
    val license: String,
    val files: List<LlmFile>,
    /** Memoria libre que pide para cargarlo con holgura (pesos, caché de contexto y MLX). */
    val needBytes: Long = 0,
    /** Para qué sirve, en una línea (selector de modelos). */
    val blurb: String = "",
) {
    val totalBytes: Long get() = files.sumOf { it.size }
    val pageUrl: String get() = "https://huggingface.co/$repo"
    fun url(f: LlmFile): String = "https://huggingface.co/$repo/resolve/$revision/${f.name}"
}

object LlmCatalog {
    /**
     * Qwen3 0,6B cuantizado a 4 bits para MLX (mlx-community), el mismo modelo base que usa Android. Licencia Apache 2.0.
     * Huellas: las de los archivos grandes son las que publica Hugging Face (LFS); las de los pequeños se calcularon sobre
     * esta misma revisión.
     */
    val qwen3: LlmSpec = LlmSpec(
        id = "qwen3-0.6b-4bit",
        name = "Qwen3 0,6B (4 bits)",
        repo = "mlx-community/Qwen3-0.6B-4bit",
        revision = "73e3e38d981303bc594367cd910ea6eb48349da8",
        license = "Apache 2.0 · Qwen (Alibaba)",
        files = listOf(
            LlmFile("config.json", 937, "15d3ac26c043ae477273ed5802ee0f0b33bb14f18c9d3dd70910c02d906e3f1f"),
            LlmFile("tokenizer_config.json", 9_706, "253153d0738ceb4c668d2eff957714dd2bea0b56de772a9fdccd96cbf517e6a0"),
            LlmFile("special_tokens_map.json", 613, "76862e765266b85aa9459767e33cbaf13970f327a0e88d1c65846c2ddd3a1ecd"),
            LlmFile("added_tokens.json", 707, "c0284b582e14987fbd3d5a2cb2bd139084371ed9acbae488829a1c900833c680"),
            LlmFile("model.safetensors.index.json", 49_731, "7b294141456f6904936db03c00bca50fb5f6198f652fe8483f9cd2a1018accfb"),
            LlmFile("tokenizer.json", 11_422_654, "aeb13307a71acd8fe81861d94ad54ab689df773318809eed3cbe794b4492dae4"),
            LlmFile("model.safetensors", 335_450_584, "392e8d466d56100ada00eb82031fb854297fc9e389b7d303eba3af114e87bce2"),
        ),
        needBytes = 900_000_000,
        blurb = "Ligero y rápido. Vale para organizar texto y respuestas cortas.",
    )

    /**
     * Qwen3 1,7B a 4 bits para MLX (plan 3.7, 10-dic): mejor en español y al resumir, pero ocupa unos 0,98 GB y pide más memoria.
     * Revisión y huellas leídas del repositorio de Hugging Face el 10-dic-2026
     * (https://huggingface.co/api/models/mlx-community/Qwen3-1.7B-4bit/tree/main, commit 3b1b1768f8f8cf8351c712464f906e86c2b8269e):
     * las de model.safetensors y tokenizer.json son las LFS que publica Hugging Face; las de los JSON pequeños se calcularon sobre
     * los archivos de esa revisión, y su SHA-1 de objeto coincide con el «oid» que da la API.
     */
    val qwen3_17: LlmSpec = LlmSpec(
        id = "qwen3-1.7b-4bit",
        name = "Qwen3 1,7B (4 bits)",
        repo = "mlx-community/Qwen3-1.7B-4bit",
        revision = "3b1b1768f8f8cf8351c712464f906e86c2b8269e",
        license = "Apache 2.0 · Qwen (Alibaba)",
        files = listOf(
            LlmFile("config.json", 937, "507a6701220524eb8b283425bf0856a9ae4f21f4052e563896ddd668994b1dc7"),
            LlmFile("tokenizer_config.json", 9_706, "253153d0738ceb4c668d2eff957714dd2bea0b56de772a9fdccd96cbf517e6a0"),
            LlmFile("special_tokens_map.json", 613, "76862e765266b85aa9459767e33cbaf13970f327a0e88d1c65846c2ddd3a1ecd"),
            LlmFile("added_tokens.json", 707, "c0284b582e14987fbd3d5a2cb2bd139084371ed9acbae488829a1c900833c680"),
            LlmFile("model.safetensors.index.json", 49_731, "1e3058d4ba4b04e4de35b74467725cbef90ff022198404218e48f21adc9cfa15"),
            LlmFile("tokenizer.json", 11_422_654, "aeb13307a71acd8fe81861d94ad54ab689df773318809eed3cbe794b4492dae4"),
            LlmFile("model.safetensors", 968_080_210, "0e86d9677e519323849eac1bc272caae88567a481ff188c431f70be543d9995f"),
        ),
        needBytes = 2_000_000_000,
        blurb = "Más capaz: entiende y resume mejor en español. Más lento y necesita un iPhone con 6 GB de RAM o más.",
    )

    val all: List<LlmSpec> get() = listOf(qwen3, qwen3_17)
    fun byId(id: String?): LlmSpec? = all.firstOrNull { it.id == id }
}

/** Qué modelo conviene en este iPhone, con el porqué (plan 3.7). Lógica pura. */
object LlmAdvisor {
    /** RAM física a partir de la cual se propone el 1,7B (los iPhone de 6 GB dan unos 5,7e9; los de 4 GB, unos 3,7e9). */
    const val BIG_RAM = 5_000_000_000L

    data class Advice(val specId: String, val why: String)

    /** [physical] y [available] en bytes; 0 = desconocido. Se mide con el modelo liberado. */
    fun recommend(physical: Long, available: Long): Advice {
        val big = LlmCatalog.qwen3_17
        val small = LlmCatalog.qwen3
        return when {
            physical <= 0 && available <= 0 -> Advice(small.id, "No se ha podido medir la memoria: se recomienda el ligero.")
            physical in 1 until BIG_RAM -> Advice(small.id, "Este iPhone tiene ${LlmFormat.gb(physical)} de RAM: el 1,7B no cabría con holgura.")
            available in 1 until big.needBytes -> Advice(small.id,
                "Ahora AllThis solo puede usar ${LlmFormat.gb(available)} antes de que iOS la cierre (el 1,7B pide unos ${LlmFormat.gb(big.needBytes)}). " +
                    "Dentro de LiveContainer suele haber menos memoria que instalada directamente.")
            available <= 0 -> Advice(big.id, "Este iPhone tiene ${LlmFormat.gb(physical)} de RAM. No se ha podido medir la memoria libre para AllThis: si se cierra al cargar, usa el ligero.")
            else -> Advice(big.id, "Hay ${LlmFormat.gb(available)} disponibles para AllThis: el 1,7B cabe.")
        }
    }

    /** Aviso si se elige un modelo que no cabe; null si cabe o no se sabe. */
    fun warning(spec: LlmSpec, available: Long): String? =
        if (available in 1 until spec.needBytes) "Con la memoria libre ahora (${LlmFormat.gb(available)}) iOS podría cerrar AllThis al cargar ${spec.name}." else null
}

enum class LlmPhase { IDLE, DOWNLOADING, VERIFYING, LOADING, GENERATING }

/** Estado observable de la IA local (la interfaz lo lee con collectAsState). */
data class LlmStatus(
    /** Hay motor (solo en el iPhone real). */
    val engine: Boolean = false,
    /** Todos los archivos están en su sitio y comprobados. */
    val installed: Boolean = false,
    val loaded: Boolean = false,
    val phase: LlmPhase = LlmPhase.IDLE,
    val received: Long = 0,
    val total: Long = 0,
    val bytesPerSecond: Double = 0.0,
    val file: String = "",
    val message: String? = null,
    /** Modelo elegido ([LlmCatalog]). */
    val specId: String = LlmCatalog.qwen3.id,
    /** «Usar la IA local» (AppData.aiEnabled). Apagada, el Asistente usa reglas aunque el modelo esté descargado. */
    val enabled: Boolean = true,
    /** La descarga va por la sesión en segundo plano (sigue aunque salgas de AllThis). */
    val background: Boolean = false,
) {
    val ready: Boolean get() = engine && installed && enabled
    val busy: Boolean get() = phase != LlmPhase.IDLE
}

/** Velocidad de descarga suavizada (bytes por segundo). */
class SpeedMeter {
    private var lastBytes = -1L
    private var lastAt = 0L
    var bytesPerSecond = 0.0
        private set

    fun add(bytes: Long, nowMs: Long): Double {
        if (lastBytes < 0 || bytes < lastBytes) { lastBytes = bytes; lastAt = nowMs; return bytesPerSecond }
        val dt = nowMs - lastAt
        if (dt < 500) return bytesPerSecond
        val now = (bytes - lastBytes) * 1000.0 / dt
        bytesPerSecond = if (bytesPerSecond == 0.0) now else bytesPerSecond * 0.6 + now * 0.4
        lastBytes = bytes; lastAt = nowMs
        return bytesPerSecond
    }
}

/** Textos de tamaño, progreso y velocidad (en español: «346,9 MB»). */
object LlmFormat {
    private fun oneDecimal(x: Double): String {
        val tenths = kotlin.math.round(x * 10).toLong()
        return "${tenths / 10},${tenths % 10}"
    }

    fun mb(bytes: Long): String = oneDecimal(bytes / 1_000_000.0) + " MB"

    /** «2,0 GB». */
    fun gb(bytes: Long): String = oneDecimal(bytes / 1_000_000_000.0) + " GB"

    fun percent(received: Long, total: Long): Int = if (total <= 0) 0 else ((received * 100) / total).toInt().coerceIn(0, 100)

    fun speed(bps: Double): String = if (bps <= 0) "" else if (bps >= 1_000_000) oneDecimal(bps / 1_000_000) + " MB/s" else "${(bps / 1000).toInt()} kB/s"

    fun eta(received: Long, total: Long, bps: Double): String {
        if (bps <= 0 || total <= received) return ""
        val s = ((total - received) / bps).toLong()
        return when { s < 60 -> "menos de 1 min"; s < 3600 -> "unos ${(s + 59) / 60} min"; else -> "más de 1 h" }
    }

    /** «123,4 de 346,9 MB · 35 % · 4,2 MB/s · quedan unos 2 min». */
    fun progress(received: Long, total: Long, bps: Double): String = listOf(
        "${mb(received).removeSuffix(" MB")} de ${mb(total)}",
        "${percent(received, total)} %",
        speed(bps),
        eta(received, total, bps).let { if (it.isEmpty()) "" else "quedan $it" },
    ).filter { it.isNotEmpty() }.joinToString(" · ")
}

/**
 * Modelo de IA local: descarga (solo cuando la persona la pide), comprobación SHA-256, borrado, carga y generación.
 * Los archivos van a Library/Caches/ia-local (no entran en la copia de iCloud; si iOS los borra por falta de espacio,
 * el estado vuelve a «sin descargar»). Cada archivo se mueve a su sitio solo después de comprobar su huella, así que un
 * reintento continúa por el primer archivo que falte.
 */
object LocalAiModel {
    internal const val FOLDER = "ia-local"
    internal const val CANCELLED = "cancelada"

    /** Modelo en uso (las pruebas ponen uno pequeño). */
    internal var spec: LlmSpec = LlmCatalog.qwen3

    private val state = MutableStateFlow(LlmStatus())
    val status: StateFlow<LlmStatus> = state.asStateFlow()

    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var downloadId: String? = null
    private var stopDownload = false
    /** La descarga en curso es «solo con Wi-Fi». */
    private var unmetered = false
    private var attempt = 0
    private var ticket = 0
    private val meter = SpeedMeter()

    fun dir(): String = dirOf(spec)
    private fun dirOf(s: LlmSpec): String = AppDisk.caches().trimEnd('/') + "/$FOLDER/" + s.id
    /** Cada modelo tiene su carpeta de partes (plan 3.7): cambiar de modelo no pisa una descarga a medias del otro. */
    private fun partDir(): String = AppDisk.temp().trimEnd('/') + "/$FOLDER/" + spec.id
    private fun final(f: LlmFile) = dir() + "/" + f.name
    private fun part(f: LlmFile) = partDir() + "/" + f.name + ".part"

    /** Un archivo está bien si está en su sitio con el tamaño esperado (solo se mueve ahí tras comprobar su SHA-256). */
    private fun ok(f: LlmFile) = AppDisk.size(final(f)) == f.size

    fun installed(): Boolean = spec.files.all(::ok)

    /** Modelos ya descargados y comprobados en este iPhone. */
    fun installedSpecs(): List<LlmSpec> = LlmCatalog.all.filter { s -> s.files.all { AppDisk.size(dirOf(s) + "/" + it.name) == it.size } }

    /** Partes que se están descargando (CleanThis no las toca). */
    fun activePaths(): Set<String> = if (state.value.phase == LlmPhase.DOWNLOADING || state.value.phase == LlmPhase.VERIFYING)
        spec.files.map(::part).toSet() + BgQueue.entries(BG_OWNER).filter { it.state == BgState.QUEUED || it.id in bgChecking }.map(BgQueue::path) else emptySet()

    /** «Usar la IA local» (AppData.aiEnabled). */
    private var enabled = true

    /** Vuelve a mirar el motor y los archivos. */
    fun refresh() {
        val e = LocalLlmBridge.engine
        state.update { it.copy(engine = e != null, installed = installed(), loaded = e?.isLoaded() == true, specId = spec.id, enabled = enabled) }
    }

    /**
     * Aplica lo guardado en AppData (modelo elegido y «Usar la IA local»). Un id desconocido o vacío deja el ligero. No cambia de
     * modelo con una descarga o una respuesta en curso.
     */
    fun configure(modelId: String, on: Boolean) {
        enabled = on
        // Vacío o desconocido: se queda el que hay (de fábrica, el ligero).
        val want = LlmCatalog.byId(modelId)
        if (want != null && want.id != spec.id && !state.value.busy) { release(); spec = want; adoptBackground() }
        if (!on) release()
        refresh()
    }

    /** Cambia de modelo (libera antes el que esté cargado). Devuelve el motivo si no se puede. */
    fun select(id: String): String? {
        val want = LlmCatalog.byId(id) ?: return "Ese modelo no existe."
        if (state.value.busy) return "Espera a que termine lo que está haciendo la IA."
        if (want.id == spec.id) return null
        release()
        spec = want
        state.update { it.copy(message = null) }
        refresh()
        return null
    }

    /** Memoria medida con el modelo liberado (plan 3.7: «release() antes de medir»). (física, disponible); 0 = desconocido. */
    fun measureMemory(): Pair<Long, Long> {
        if (!state.value.busy) release()
        val m = LocalLlmBridge.memory ?: return 0L to 0L
        return runCatching { m.physicalBytes().coerceAtLeast(0) to m.availableBytes().coerceAtLeast(0) }.getOrDefault(0L to 0L)
    }

    fun clearMessage() = state.update { it.copy(message = null) }

    /** Motivo para no descargar ahora, o null. [space]: espacio del teléfono (null = desconocido). */
    fun refusal(space: DiskSpace? = AppDisk.space()): String? {
        val s = state.value
        val missing = spec.files.filterNot(::ok).sumOf { it.size }
        return when {
            LocalLlmBridge.engine == null -> "La IA local solo funciona en el iPhone (aquí no hay motor)."
            s.phase == LlmPhase.DOWNLOADING || s.phase == LlmPhase.VERIFYING -> "Ya se está descargando."
            missing == 0L -> "El modelo ya está descargado."
            space != null && maxOf(space.free, space.important ?: 0) < missing + missing / 5 + 100_000_000 ->
                "No hay espacio suficiente: hacen falta unos ${LlmFormat.mb(missing + missing / 5 + 100_000_000)} libres."
            else -> null
        }
    }

    /**
     * Empieza (o continúa) la descarga. Devuelve el motivo si no se puede. Con [wifiOnly] (Android: «Descargar solo con Wi-Fi»,
     * activado por defecto) no empieza con datos móviles y la descarga nunca los usa: si se pierde la Wi-Fi, se para con un aviso.
     */
    fun download(space: DiskSpace? = AppDisk.space(), wifiOnly: Boolean = false, link: NetLink = NetPath.current()): String? {
        (refusal(space) ?: WifiRule.refusal(wifiOnly, link))?.let { state.update { s -> s.copy(message = it) }; return it }
        unmetered = wifiOnly
        stopDownload = false
        attempt++
        val bg = BgQueue.available()
        state.update { it.copy(phase = LlmPhase.DOWNLOADING, message = null, received = doneBytes(), total = spec.totalBytes, bytesPerSecond = 0.0, background = bg) }
        if (bg) downloadInBackground() else next()
        return null
    }

    fun cancelDownload() {
        if (state.value.phase != LlmPhase.DOWNLOADING && state.value.phase != LlmPhase.VERIFYING) return
        stopDownload = true
        downloadId?.let { Downloader.cancel(it) }
        val mine = bgMine()
        mine.forEach { BgQueue.cancel(it.id) }
        if (state.value.background && mine.isEmpty() && state.value.phase == LlmPhase.DOWNLOADING) fail(null)
    }

    // ── Descarga en segundo plano (plan 3.7): todos los archivos que faltan a la vez, con ids estables ──

    internal const val BG_OWNER = "ia"
    private val bgReceived = HashMap<String, Long>()
    internal fun bgId(s: LlmSpec, f: LlmFile) = "ia-${s.id}-${f.name}"
    private fun bgRel(s: LlmSpec, f: LlmFile) = "ia/${s.id}/${f.name}.part"
    private fun fileOf(e: BgEntry): Pair<LlmSpec, LlmFile>? =
        LlmCatalog.all.firstNotNullOfOrNull { s -> s.files.firstOrNull { bgId(s, it) == e.id }?.let { s to it } } ?: spec.files.firstOrNull { bgId(spec, it) == e.id }?.let { spec to it }
    /** Descargas en segundo plano del modelo elegido que siguen en la cola. */
    private fun bgMine(): List<BgEntry> = BgQueue.entries(BG_OWNER).filter { it.state == BgState.QUEUED && fileOf(it)?.first?.id == spec.id }
    /**
     * Revisión (10-dic): archivos ya bajados que se están comprobando ahora (SHA-256 en segundo plano). Mientras quede alguno, la
     * descarga no ha terminado ni fallado aunque no quede nada en la cola (p. ej. al abrir, con varios terminados a la vez).
     */
    private val bgChecking = HashSet<String>()

    private val bgHandler = object : BgHandler {
        override fun onProgress(e: BgEntry, received: Long, total: Long) {
            if (fileOf(e)?.first?.id != spec.id) return
            bgReceived[e.id] = received
            val sum = doneBytes() + bgReceived.values.sum()
            state.update { it.copy(received = sum.coerceAtMost(spec.totalBytes), bytesPerSecond = meter.add(sum, Store.now())) }
        }

        override fun onDone(e: BgEntry, path: String?, error: String?) {
            bgReceived.remove(e.id)
            val (s, f) = fileOf(e) ?: run { BgQueue.forget(e.id); return }
            // De otro modelo: se queda en la cola hasta que se vuelva a él (no se borra nada).
            if (s.id != spec.id) return
            // Ya se está comprobando (entregada dos veces): no se lanza otra comprobación sobre el mismo archivo.
            if (e.id in bgChecking) return
            if (error != null || path == null) {
                BgQueue.forget(e.id)
                path?.let { AppDisk.delete(it) }
                return bgSettle(if (error == DownloadQueue.CANCELLED || stopDownload) null
                    else "«${f.name}»: ${error ?: "no se pudo descargar"} Puedes reintentarlo: lo ya comprobado no se vuelve a descargar.")
            }
            bgChecking += e.id
            verify(f, path) { problem ->
                bgChecking -= e.id
                BgQueue.forget(e.id)
                bgSettle(problem?.ifEmpty { null })
            }
        }
    }

    private fun downloadInBackground() {
        BgQueue.register(BG_OWNER, bgHandler)
        bgReceived.clear()
        val missing = spec.files.filterNot(::ok)
        val queued = bgMine().map { it.id }.toSet()
        BgQueue.enqueue(missing.filter { bgId(spec, it) !in queued }.map { f ->
            BgEntry(bgId(spec, f), BG_OWNER, spec.url(f), bgRel(spec, f), f.size + 1_000_000, unmetered, mapOf("modelo" to spec.id, "archivo" to f.name))
        })
        state.update { it.copy(file = missing.firstOrNull()?.name.orEmpty()) }
    }

    /**
     * Tras cada archivo en segundo plano: listo si están todos; si no, sigue mientras quede alguno en la cola o comprobándose
     * ([bgChecking]).
     */
    private fun bgSettle(problem: String?) {
        when {
            installed() -> state.update { it.copy(phase = LlmPhase.IDLE, installed = true, received = spec.totalBytes, background = false, bytesPerSecond = 0.0,
                message = "Modelo descargado y comprobado (SHA-256). Ya puedes usarlo sin conexión.") }
            bgMine().isNotEmpty() -> state.update { it.copy(phase = LlmPhase.DOWNLOADING, message = problem ?: it.message) }
            bgChecking.isNotEmpty() -> state.update { it.copy(phase = LlmPhase.VERIFYING, message = problem ?: it.message) }
            else -> { state.update { it.copy(background = false) }; fail(problem) }
        }
    }

    /**
     * Al abrir AllThis (plan 3.7): vuelve a escuchar las descargas del modelo que siguen en iOS, vuelve a pedir las perdidas y comprueba
     * las que terminaron con la app cerrada. No borra ninguna parte ya bajada.
     */
    fun restore() {
        if (!BgQueue.available()) return
        BgQueue.register(BG_OWNER, bgHandler)
        adoptBackground()
        // [BgQueue.restore] lo llama después quien restaura (ToolsHooks), cuando ya están registrados todos los que descargan.
    }

    /**
     * Si el modelo elegido tiene descargas en segundo plano vivas, la tarjeta lo dice (fase «descargando», con «Cancelar»). Se llama al
     * restaurar y también al cambiar de modelo con [configure]: en un arranque en frío lo restaurado puede llegar antes que el modelo
     * guardado en AppData (revisión 10-dic).
     */
    private fun adoptBackground() {
        if (!BgQueue.available() || state.value.busy || bgMine().isEmpty()) return
        unmetered = bgMine().any { it.wifiOnly }
        state.update { it.copy(phase = LlmPhase.DOWNLOADING, background = true, total = spec.totalBytes, received = doneBytes(), message = null) }
    }

    private fun doneBytes() = spec.files.filter(::ok).sumOf { it.size }

    private fun next() {
        val f = spec.files.firstOrNull { !ok(it) }
        if (f == null) {
            downloadId = null
            state.update { it.copy(phase = LlmPhase.IDLE, installed = true, received = spec.totalBytes, message = "Modelo descargado y comprobado (SHA-256). Ya puedes usarlo sin conexión.") }
            return
        }
        if (stopDownload) return fail(null)
        val id = "ia-$attempt-${f.name}"
        downloadId = id
        val before = doneBytes()
        AppDisk.delete(part(f))
        state.update { it.copy(phase = LlmPhase.DOWNLOADING, file = f.name, received = before) }
        val begin: (String, String, String, Long, (Long, Long) -> Unit, (String?) -> Unit) -> Unit = if (unmetered) Downloader::startUnmetered else Downloader::start
        begin(id, spec.url(f), part(f), f.size, { r, _ ->
            val total = before + r
            state.update { it.copy(received = total, bytesPerSecond = meter.add(total, Store.now())) }
        }) { err ->
            when {
                err == DownloadQueue.CANCELLED || stopDownload -> { AppDisk.delete(part(f)); fail(null) }
                err != null -> { AppDisk.delete(part(f)); fail("$err Puedes reintentarlo: lo ya comprobado no se vuelve a descargar.") }
                else -> verify(f)
            }
        }
    }

    /** La huella se calcula fuera del hilo principal (335 MB) y el resultado vuelve a él. */
    private fun verify(f: LlmFile) = verify(f, part(f)) { problem -> if (problem == null) next() else fail(problem.ifEmpty { null }) }

    /**
     * Comprueba [source] (tamaño y SHA-256 fijado) y, si está bien, lo mueve a su sitio. [after] recibe null si quedó guardado, «» si
     * se canceló o el motivo del fallo. Lo que no coincide se borra (nunca se usa un archivo sin comprobar).
     */
    private fun verify(f: LlmFile, source: String, after: (String?) -> Unit) {
        state.update { it.copy(phase = LlmPhase.VERIFYING, file = f.name) }
        work.launch {
            val size = AppDisk.size(source)
            val hash = if (size == f.size) Digests.fileSha256(source, cancelled = { stopDownload }) else null
            MainThread.post {
                when {
                    stopDownload -> { AppDisk.delete(source); after("") }
                    size != f.size -> { AppDisk.delete(source); after("«${f.name}» no tiene el tamaño esperado. Puedes reintentarlo.") }
                    hash == null || !hash.equals(f.sha256, ignoreCase = true) -> {
                        AppDisk.delete(source)
                        after("«${f.name}» no coincide con la huella SHA-256 fijada (dañado o modificado). No se ha guardado.")
                    }
                    !moveInto(f, source) -> { AppDisk.delete(source); after("No se pudo guardar «${f.name}».") }
                    else -> after(null)
                }
            }
        }
    }

    private fun moveInto(f: LlmFile, source: String = part(f)): Boolean {
        AppDisk.delete(final(f))
        return AppDisk.move(source, final(f))
    }

    private fun fail(message: String?) {
        downloadId = null
        state.update { it.copy(phase = LlmPhase.IDLE, installed = installed(), bytesPerSecond = 0.0, message = message ?: "Descarga cancelada. Lo ya comprobado se conserva.") }
    }

    /** Borra el modelo (libera antes la memoria). Devuelve si quedó borrado. */
    fun delete(): Boolean = delete(spec.id)

    /**
     * Borra los archivos de un modelo ([id]; el elegido u otro ya descargado) y sus partes a medias. Es el propio modelo descargado
     * (se puede volver a bajar), no datos de la persona. Si es el elegido, libera antes la memoria.
     */
    fun delete(id: String): Boolean {
        val target = (if (id == spec.id) spec else LlmCatalog.byId(id)) ?: return false
        if (target.id == spec.id && (state.value.phase == LlmPhase.DOWNLOADING || state.value.phase == LlmPhase.VERIFYING)) return false
        if (target.id == spec.id) release()
        val folder = dirOf(target)
        val parts = AppDisk.temp().trimEnd('/') + "/$FOLDER/" + target.id
        target.files.forEach { AppDisk.delete("$folder/${it.name}"); AppDisk.delete("$parts/${it.name}.part") }
        BgQueue.entries(BG_OWNER).filter { e -> target.files.any { bgId(target, it) == e.id } }.forEach { e ->
            if (e.state == BgState.QUEUED) BgQueue.cancel(e.id)
            AppDisk.delete(BgQueue.path(e)); BgQueue.forget(e.id)
        }
        AppDisk.delete(folder)
        val gone = target.files.none { AppDisk.exists("$folder/${it.name}") }
        state.update { it.copy(installed = installed(), message = if (gone) "${target.name}: borrado del iPhone." else "No se pudo borrar todo el modelo.") }
        return gone
    }

    /**
     * Genera con el modelo (lo carga si hace falta). [onPartial] recibe el texto acumulado (limpio) y [onDone] el texto
     * final o el motivo del fallo. Todo llega en el hilo principal. La salida solo se muestra: nunca se ejecuta nada.
     */
    fun run(system: String, prompt: String, maxTokens: Int, onPartial: (String) -> Unit, onDone: (String?, String?) -> Unit) {
        val e = LocalLlmBridge.engine ?: return onDone(null, "No hay motor de IA en este dispositivo.")
        if (!enabled) return onDone(null, "La IA local está desactivada (Asistente › IA en el iPhone).")
        if (!installed()) return onDone(null, "Descarga primero el modelo.")
        if (state.value.busy) return onDone(null, "La IA está ocupada. Espera a que termine.")
        val my = ++ticket
        fun generate() {
            state.update { it.copy(phase = LlmPhase.GENERATING, loaded = true, message = null) }
            val sb = StringBuilder()
            e.generate(system, prompt, maxTokens, { t ->
                MainThread.post { if (my == ticket) { sb.append(t); onPartial(LlmPrompts.clean(sb.toString())) } }
            }) { err ->
                MainThread.post {
                    if (my != ticket) return@post
                    state.update { it.copy(phase = LlmPhase.IDLE, loaded = e.isLoaded()) }
                    if (err == null) onDone(LlmPrompts.clean(sb.toString()), null) else onDone(null, err)
                }
            }
        }
        if (e.isLoaded()) return generate()
        state.update { it.copy(phase = LlmPhase.LOADING, message = null) }
        e.load(dir()) { err ->
            MainThread.post {
                if (my != ticket) return@post
                if (err != null) { state.update { it.copy(phase = LlmPhase.IDLE, loaded = false) }; onDone(null, err) } else generate()
            }
        }
    }

    /** Detiene lo que esté generando o cargando (lo que llegue después se descarta). */
    fun cancel() {
        val p = state.value.phase
        if (p != LlmPhase.GENERATING && p != LlmPhase.LOADING) return
        ticket++
        LocalLlmBridge.engine?.cancel()
        state.update { it.copy(phase = LlmPhase.IDLE, loaded = LocalLlmBridge.engine?.isLoaded() == true) }
    }

    /** Libera la memoria (al salir del Asistente). No toca una descarga en curso. */
    fun release() {
        cancel()
        val e = LocalLlmBridge.engine ?: return
        if (e.isLoaded()) e.unload()
        state.update { it.copy(loaded = false) }
    }

    internal fun onMemoryWarning() {
        ticket++
        val p = state.value.phase
        state.update { it.copy(phase = if (p == LlmPhase.GENERATING || p == LlmPhase.LOADING) LlmPhase.IDLE else p, loaded = false, message = "iOS pidió memoria: se ha liberado el modelo. Se volverá a cargar al usarlo.") }
    }

    /** Solo para las pruebas. */
    internal fun reset(newSpec: LlmSpec = LlmCatalog.qwen3) {
        ticket++
        stopDownload = false
        downloadId = null
        spec = newSpec
        enabled = true
        bgReceived.clear()
        bgChecking.clear()
        state.value = LlmStatus()
        refresh()
    }
}
