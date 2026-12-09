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

    /** Swift avisa de que iOS pidió memoria y el modelo se ha liberado. */
    fun memoryWarning() = MainThread.post { LocalAiModel.onMemoryWarning() }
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
    )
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
) {
    val ready: Boolean get() = engine && installed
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

    fun dir(): String = AppDisk.caches().trimEnd('/') + "/$FOLDER/" + spec.id
    private fun partDir(): String = AppDisk.temp().trimEnd('/') + "/$FOLDER"
    private fun final(f: LlmFile) = dir() + "/" + f.name
    private fun part(f: LlmFile) = partDir() + "/" + f.name + ".part"

    /** Un archivo está bien si está en su sitio con el tamaño esperado (solo se mueve ahí tras comprobar su SHA-256). */
    private fun ok(f: LlmFile) = AppDisk.size(final(f)) == f.size

    fun installed(): Boolean = spec.files.all(::ok)

    /** Partes que se están descargando (CleanThis no las toca). */
    fun activePaths(): Set<String> = if (state.value.phase == LlmPhase.DOWNLOADING || state.value.phase == LlmPhase.VERIFYING) spec.files.map(::part).toSet() else emptySet()

    /** Vuelve a mirar el motor y los archivos. */
    fun refresh() {
        val e = LocalLlmBridge.engine
        state.update { it.copy(engine = e != null, installed = installed(), loaded = e?.isLoaded() == true) }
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
        state.update { it.copy(phase = LlmPhase.DOWNLOADING, message = null, received = 0, total = spec.totalBytes, bytesPerSecond = 0.0) }
        next()
        return null
    }

    fun cancelDownload() {
        if (state.value.phase != LlmPhase.DOWNLOADING && state.value.phase != LlmPhase.VERIFYING) return
        stopDownload = true
        downloadId?.let { Downloader.cancel(it) }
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
    private fun verify(f: LlmFile) {
        state.update { it.copy(phase = LlmPhase.VERIFYING, file = f.name) }
        work.launch {
            val size = AppDisk.size(part(f))
            val hash = if (size == f.size) Digests.fileSha256(part(f), cancelled = { stopDownload }) else null
            MainThread.post {
                when {
                    stopDownload -> { AppDisk.delete(part(f)); fail(null) }
                    size != f.size -> { AppDisk.delete(part(f)); fail("«${f.name}» no tiene el tamaño esperado. Puedes reintentarlo.") }
                    hash == null || !hash.equals(f.sha256, ignoreCase = true) -> {
                        AppDisk.delete(part(f))
                        fail("«${f.name}» no coincide con la huella SHA-256 fijada (dañado o modificado). No se ha guardado.")
                    }
                    !moveInto(f) -> { AppDisk.delete(part(f)); fail("No se pudo guardar «${f.name}».") }
                    else -> next()
                }
            }
        }
    }

    private fun moveInto(f: LlmFile): Boolean {
        AppDisk.delete(final(f))
        return AppDisk.move(part(f), final(f))
    }

    private fun fail(message: String?) {
        downloadId = null
        state.update { it.copy(phase = LlmPhase.IDLE, installed = installed(), bytesPerSecond = 0.0, message = message ?: "Descarga cancelada. Lo ya comprobado se conserva.") }
    }

    /** Borra el modelo (libera antes la memoria). Devuelve si quedó borrado. */
    fun delete(): Boolean {
        if (state.value.phase == LlmPhase.DOWNLOADING || state.value.phase == LlmPhase.VERIFYING) return false
        release()
        spec.files.forEach { AppDisk.delete(final(it)); AppDisk.delete(part(it)) }
        AppDisk.delete(dir())
        val gone = spec.files.none { AppDisk.exists(final(it)) }
        state.update { it.copy(installed = installed(), message = if (gone) "Modelo borrado del iPhone." else "No se pudo borrar todo el modelo.") }
        return gone
    }

    /**
     * Genera con el modelo (lo carga si hace falta). [onPartial] recibe el texto acumulado (limpio) y [onDone] el texto
     * final o el motivo del fallo. Todo llega en el hilo principal. La salida solo se muestra: nunca se ejecuta nada.
     */
    fun run(system: String, prompt: String, maxTokens: Int, onPartial: (String) -> Unit, onDone: (String?, String?) -> Unit) {
        val e = LocalLlmBridge.engine ?: return onDone(null, "No hay motor de IA en este dispositivo.")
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
        state.value = LlmStatus()
        refresh()
    }
}
