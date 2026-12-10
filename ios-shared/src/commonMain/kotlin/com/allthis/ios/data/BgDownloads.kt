package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

// Descargas en segundo plano (plan 3.7, hueco 13; 10-dic). El modelo de IA (cientos de MB) y las descargas de File Finder siguen
// aunque AllThis pase a segundo plano o iOS la suspenda: van por dos sesiones de URLSession en segundo plano
// (`com.allthis.ios.descargas` y `com.allthis.ios.descargas.wifi`). La cola se guarda en Application Support/descargas.json (no en
// AppData: es de este iPhone y no va en la copia) y cada tarea lleva en `taskDescription` su id y su ruta RELATIVA, porque la ruta
// absoluta del contenedor cambia entre instalaciones (y dentro de LiveContainer). Fuente: Apple, «Downloading files in the
// background» (https://developer.apple.com/documentation/foundation/downloading-files-in-the-background).
//
// Lo nativo está detrás de [BgTransfer] (iPhone: BgDownloadsIos.kt; ordenador: doble que manejan las pruebas). Aquí, la lógica
// pura (cola, nombres, qué reanudar al volver) y el reparto de avisos a quien pidió cada descarga («ia» o «finder»).

/** Una descarga de la cola. [rel]: ruta relativa a la carpeta de descargas en segundo plano ([BgTransfer.folder]). */
@Serializable
data class BgEntry(
    val id: String,
    /** Quién la pidió: «ia» (modelo de IA) o «finder» (File Finder). */
    val owner: String,
    val url: String,
    val rel: String,
    val maxBytes: Long,
    val wifiOnly: Boolean = false,
    /** Datos de quien la pidió (repositorio, versión, huella esperada…). Nunca datos personales. */
    val meta: Map<String, String> = emptyMap(),
    val state: String = BgState.QUEUED,
    val error: String? = null,
    val createdAt: Long = 0,
)

object BgState {
    const val QUEUED = "en-cola"
    /** Terminada: el archivo está en su sitio y espera a que quien la pidió lo compruebe. */
    const val DONE = "descargada"
    const val FAILED = "fallo"
}

/** Lo que avisa la parte nativa. Llega en el hilo principal. */
sealed interface BgEvent {
    val id: String
    data class Progress(override val id: String, val received: Long, val total: Long) : BgEvent
    /** [error] null = el archivo ya está en [BgTransfer.folder]/rel. */
    data class Finished(override val id: String, val error: String?) : BgEvent
}

/** Una tarea para la sesión en segundo plano. */
data class BgTask(val id: String, val url: String, val rel: String, val maxBytes: Long, val wifiOnly: Boolean)

/** Sesiones de URLSession en segundo plano (iPhone) o doble (ordenador). Los avisos van a [listener], en el hilo principal. */
expect object BgTransfer {
    /** ¿Se puede descargar en segundo plano? En el ordenador, solo si la prueba lo activa. */
    fun available(): Boolean
    /** Carpeta absoluta (Application Support/descargas) donde quedan los archivos. */
    fun folder(): String
    /** Empieza la tarea (si hay datos para reanudarla, los usa). */
    fun start(task: BgTask)
    fun cancel(id: String)
    /**
     * La cola en Application Support/descargas.json. iPhone: protección «hasta el primer desbloqueo», porque iOS puede despertar
     * a AllThis para terminar una descarga con el iPhone bloqueado (AppDisk.writeText usa la protección completa y ahí fallaría).
     */
    fun saveQueue(text: String): Boolean
    fun loadQueue(): String?
    /** Ids de las tareas vivas en las dos sesiones (al volver a abrir la app). */
    fun alive(onResult: (List<String>) -> Unit)
    var listener: ((BgEvent) -> Unit)?
}

/** Quien pidió descargas: recibe el progreso y el final de las suyas. */
interface BgHandler {
    fun onProgress(e: BgEntry, received: Long, total: Long)
    /** [path]: archivo descargado (absoluto) o null si falló, con [error]. */
    fun onDone(e: BgEntry, path: String?, error: String?)
}

/** Lógica pura de la cola (sin archivos ni red): se prueba en el ordenador. */
object BgQueueLogic {
    const val SESSION = "com.allthis.ios.descargas"
    const val SESSION_WIFI = "com.allthis.ios.descargas.wifi"
    /** En segundo plano la sesión espera a tener red (o Wi-Fi) en vez de fallar: 24 h como mucho por descarga. */
    const val RESOURCE_TIMEOUT_S = 24.0 * 60 * 60
    const val FILE = "descargas.json"
    /** Como mucho, entradas guardadas (las terminadas más antiguas se quitan antes). */
    const val MAX = 200
    private val idShape = Regex("[A-Za-z0-9._-]{1,120}")

    fun session(wifiOnly: Boolean) = if (wifiOnly) SESSION_WIFI else SESSION

    /** Ruta relativa segura: sin «..», sin barra inicial, sin «\», sin vacíos; null si no vale. */
    fun safeRel(rel: String): String? {
        val r = rel.trim()
        if (r.isEmpty() || r.startsWith("/") || r.contains('\\') || r.contains('\u0000')) return null
        val parts = r.split('/')
        if (parts.any { it.isEmpty() || it == "." || it == ".." }) return null
        return r
    }

    /** `taskDescription` de la tarea: «id|ruta relativa|máximo». La ruta nunca es absoluta. */
    fun describe(t: BgTask): String = "${t.id}|${t.rel}|${t.maxBytes}"

    /** Lee un `taskDescription`; null si no es nuestro o la ruta no es segura. */
    fun parse(desc: String?): BgTask? {
        val p = desc?.split('|') ?: return null
        if (p.size != 3 || !idShape.matches(p[0])) return null
        val rel = safeRel(p[1]) ?: return null
        val max = p[2].toLongOrNull()?.takeIf { it > 0 } ?: return null
        return BgTask(p[0], "", rel, max, false)
    }

    fun encode(list: List<BgEntry>): String = json.encodeToString(ListSerializer(BgEntry.serializer()), list)
    fun decode(text: String?): List<BgEntry> = text?.let { runCatching { json.decodeFromString(ListSerializer(BgEntry.serializer()), it) }.getOrNull() }.orEmpty()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /**
     * Junta [new] con la cola: un id que ya está (descarga estable, p. ej. el mismo archivo del modelo) no se repite, salvo que
     * hubiera fallado (entonces vuelve a la cola). Recorta a [MAX] quitando primero las terminadas o fallidas más antiguas.
     */
    fun merge(queue: List<BgEntry>, new: List<BgEntry>): List<BgEntry> {
        val out = queue.toMutableList()
        for (e in new) {
            val i = out.indexOfFirst { it.id == e.id }
            if (i < 0) out += e else if (out[i].state != BgState.QUEUED) out[i] = e.copy(createdAt = out[i].createdAt.takeIf { it > 0 } ?: e.createdAt)
        }
        while (out.size > MAX) {
            val old = out.indexOfFirst { it.state != BgState.QUEUED }.takeIf { it >= 0 } ?: 0
            out.removeAt(old)
        }
        return out
    }

    /** Qué hacer al volver a abrir AllThis con la cola guardada y las tareas vivas en iOS. */
    data class Plan(
        /** Siguen vivas en iOS: solo hay que volver a escuchar. */
        val attach: List<BgEntry>,
        /** En cola pero sin tarea viva (iOS la perdió, o se cerró a la fuerza): se vuelven a pedir (con lo ya bajado, si se puede). */
        val restart: List<BgEntry>,
        /** Terminaron mientras AllThis no estaba: se entregan a quien las pidió para que las compruebe. */
        val deliver: List<BgEntry>,
    )

    fun restorePlan(queue: List<BgEntry>, alive: Collection<String>): Plan {
        val live = alive.toSet()
        val pending = queue.filter { it.state == BgState.QUEUED }
        return Plan(
            attach = pending.filter { it.id in live },
            restart = pending.filter { it.id !in live },
            deliver = queue.filter { it.state == BgState.DONE },
        )
    }

    /** Aplica el final de una descarga a la cola. */
    fun finish(queue: List<BgEntry>, id: String, error: String?): List<BgEntry> =
        queue.map { if (it.id == id) it.copy(state = if (error == null) BgState.DONE else BgState.FAILED, error = error) else it }
}

/**
 * Cola persistente de descargas en segundo plano. Quien descarga se registra con [register] (por su nombre) y recibe los avisos
 * de las suyas, también de las que terminaron con AllThis cerrada ([restore]). Todo en el hilo principal.
 */
object BgQueue {
    private val handlers = HashMap<String, BgHandler>()
    private var queue: List<BgEntry>? = null
    private var restored = false

    private fun load(): List<BgEntry> = queue ?: BgQueueLogic.decode(runCatching { BgTransfer.loadQueue() }.getOrNull()).also { queue = it }
    private fun save(list: List<BgEntry>) { queue = list; runCatching { BgTransfer.saveQueue(BgQueueLogic.encode(list)) } }

    fun available(): Boolean = runCatching { BgTransfer.available() }.getOrDefault(false)
    fun path(e: BgEntry): String = BgTransfer.folder().trimEnd('/') + "/" + e.rel
    fun entries(): List<BgEntry> = load()
    fun entries(owner: String): List<BgEntry> = load().filter { it.owner == owner }

    fun register(owner: String, h: BgHandler) {
        handlers[owner] = h
        BgTransfer.listener = ::onEvent
    }

    /** Pide todas a la vez (la sesión las reparte; en segundo plano, iOS no deja empezar otra cuando termina una). */
    fun enqueue(list: List<BgEntry>) {
        val ok = list.filter { BgQueueLogic.safeRel(it.rel) != null && it.url.startsWith("https://") }
        BgTransfer.listener = ::onEvent
        // Si vuelve a la cola, su próxima terminación se entrega otra vez.
        ok.forEach { delivered -= it.id }
        save(BgQueueLogic.merge(load(), ok.map { it.copy(state = BgState.QUEUED, error = null, createdAt = it.createdAt.takeIf { c -> c > 0 } ?: Store.now()) }))
        ok.forEach { BgTransfer.start(BgTask(it.id, it.url, it.rel, it.maxBytes, it.wifiOnly)) }
        TechLog.event("descargas", "encoladas", ok.size.toString())
    }

    fun cancel(id: String) {
        BgTransfer.cancel(id)
    }

    /** Quien la pidió ya la ha comprobado (o descartado): sale de la cola. No borra su archivo: eso lo decide quien la pidió. */
    fun forget(id: String) { delivered -= id; save(load().filterNot { it.id == id }) }

    /**
     * Al abrir AllThis: vuelve a escuchar las vivas, vuelve a pedir las perdidas y entrega las que terminaron con la app cerrada
     * (a quien esté registrado; si aún no lo está, se le entregan al registrarse y volver a llamar aquí).
     */
    fun restore() {
        if (!available()) return
        BgTransfer.listener = ::onEvent
        BgTransfer.alive { live ->
            val plan = BgQueueLogic.restorePlan(load(), live)
            // Las perdidas se vuelven a pedir una sola vez por proceso (al volver a primer plano siguen vivas en la sesión).
            if (!restored) plan.restart.forEach { BgTransfer.start(BgTask(it.id, it.url, it.rel, it.maxBytes, it.wifiOnly)) }
            // Cada terminada se entrega una vez (hasta que quien la pidió la quita con [forget]).
            plan.deliver.filter { it.id !in delivered && handlers[it.owner] != null }.forEach { e ->
                delivered += e.id
                val ok = AppDisk.exists(path(e))
                handlers[e.owner]?.onDone(e, path(e).takeIf { ok }, if (ok) null else "El archivo descargado ya no está.")
            }
            if (!restored) TechLog.event("descargas", "restaurar", "vivas=${plan.attach.size} reanudar=${plan.restart.size} terminadas=${plan.deliver.size}")
            restored = true
        }
    }

    private val delivered = HashSet<String>()

    internal fun onEvent(ev: BgEvent) {
        val e = load().firstOrNull { it.id == ev.id } ?: return
        when (ev) {
            is BgEvent.Progress -> handlers[e.owner]?.onProgress(e, ev.received, ev.total)
            is BgEvent.Finished -> {
                save(BgQueueLogic.finish(load(), ev.id, ev.error))
                val done = load().first { it.id == ev.id }
                if (ev.error == null) TechLog.event("descargas", "terminada", e.owner) else TechLog.event("descargas", "fallo", e.owner)
                val h = handlers[e.owner]
                // Revisión (10-dic): entregada aquí, [restore] (al volver a primer plano mientras se comprueba la huella) no la vuelve a
                // entregar. Sin nadie registrado (iOS despertó a AllThis en segundo plano), se entrega en el próximo [restore].
                if (h != null) delivered += ev.id
                h?.onDone(done, if (ev.error == null) path(e) else null, ev.error)
            }
        }
    }

    /** Solo para las pruebas. */
    internal fun reset() { handlers.clear(); queue = null; restored = false; delivered.clear() }
}
