package com.allthis.ios.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

// File Finder · descargas de GitHub: cola con progreso y cancelación, nombre saneado, límite de tamaño y
// comprobación SHA-256 contra lo publicado. Se guardan en la carpeta de la app y se comparten con la hoja de iOS.
// AllThis NUNCA ejecuta ni instala lo que descarga.

/** Descarga terminada y guardada en Documentos/Descargas. [verified]: true = SHA-256 coincide; null = no había huella publicada. */
@Serializable
data class FinderDownload(
    val id: String,
    val repo: String,
    val tag: String,
    val name: String,
    /** Ruta relativa a Documentos. */
    val path: String,
    val size: Long,
    val sha256: String,
    val verified: Boolean? = null,
    val at: Long,
)

/** Nombre de archivo seguro (como SafeFileName de Android): sin rutas, controles, invisibles ni «..». */
object SafeName {
    internal const val MAX_LENGTH = 120
    private val reserved = Regex("[<>:\"|?*\\u0000-\\u001F\\u007F]")
    private val invisible = Regex("[\\u00AD\\u061C\\u180E\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u206F\\uFEFF\\uFFF9-\\uFFFB]")

    fun sanitize(raw: String?, fallback: String = "descarga"): String {
        var s = raw.orEmpty().replace('\\', '/').substringAfterLast('/')
        s = invisible.replace(s, "")
        s = s.replace(Regex("\\s+"), " ").trim()
        s = reserved.replace(s, "_")
        s = s.replace("..", "_")
        s = s.trim('.', ' ')
        s = s.replace(Regex("_+"), "_")
        if (s.isEmpty() || s.all { it == '_' || it == '.' }) s = fallback
        if (s.length > MAX_LENGTH) {
            val ext = s.substringAfterLast('.', "")
            val keep = if (ext.isNotEmpty() && ext.length < 16) ".$ext" else ""
            s = s.take(MAX_LENGTH - keep.length).trimEnd('.', ' ') + keep
        }
        return s
    }

    /** Doble extensión engañosa («foto.jpg.exe»): solo se avisa. */
    fun misleading(name: String): Boolean {
        val parts = name.lowercase().split('.')
        if (parts.size < 3) return false
        return parts[parts.size - 2] in setOf("jpg", "jpeg", "png", "gif", "pdf", "doc", "docx", "txt", "mp3", "mp4", "zip") &&
            parts.last() in setOf("apk", "exe", "msi", "bat", "cmd", "scr", "js", "vbs", "sh", "appimage", "xapk", "ipa", "dmg", "pkg")
    }
}

/** Huellas publicadas: campo «digest» de GitHub o archivos de sumas (sha256sum, BSD, «.sha256»). */
object Sums {
    private val HEX64 = Regex("(?i)^[0-9a-f]{64}$")

    fun isSumsFile(name: String): Boolean {
        val n = name.lowercase()
        return n.endsWith(".sha256") || n.endsWith(".sha256sum") || n.endsWith(".sha256.txt") || n == "sha256sums" || n == "sha256sums.txt" ||
            (n.contains("checksum") && (n.endsWith(".txt") || !n.contains('.'))) || n.startsWith("sha256sums")
    }

    fun parse(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
            Regex("(?i)^SHA-?256\\s*\\((.+)\\)\\s*=\\s*([0-9a-f]{64})$").find(line)?.let { out[base(it.groupValues[1])] = it.groupValues[2].lowercase(); return@forEach }
            Regex("(?i)^([0-9a-f]{64})\\s+[* ]?(.+)$").find(line)?.let { out[base(it.groupValues[2])] = it.groupValues[1].lowercase(); return@forEach }
            if (HEX64.matches(line)) out.getOrPut("") { line.lowercase() }
        }
        return out
    }

    private fun base(s: String) = s.trim().removePrefix("*").replace('\\', '/').substringAfterLast('/')

    fun publishedFor(fileName: String, sums: Map<String, String>, sumsFileName: String): String? {
        sums[fileName]?.let { return it }
        sums.entries.firstOrNull { it.key.equals(fileName, ignoreCase = true) }?.let { return it.value }
        val single = sums[""] ?: return null
        val target = Regex("(?i)\\.(?:sha256|sha256sum|sha256\\.txt)$").replace(sumsFileName, "")
        return single.takeIf { target != sumsFileName && target.equals(fileName, ignoreCase = true) }
    }

    /** Huella del campo «digest» de la API («sha256:abc…»). */
    fun fromDigest(digest: String): String? = digest.trim().takeIf { it.startsWith("sha256:", true) }?.substring(7)?.lowercase()?.takeIf { HEX64.matches(it) }
}

/** Descarga nativa (iOS: URLSession). Las respuestas llegan en el hilo principal. */
expect object Downloader {
    /**
     * Descarga [url] (solo https) a [dest] (ruta absoluta). [progress] recibe (bytes recibidos, total o -1). Se cancela si el
     * total anunciado o lo recibido supera [maxBytes]. [done] recibe null si fue bien o el motivo del fallo.
     */
    fun start(id: String, url: String, dest: String, maxBytes: Long, progress: (Long, Long) -> Unit, done: (String?) -> Unit)
    /**
     * Como [start], pero sin usar nunca datos móviles ni redes «caras» (compartir internet): si se pierde la Wi-Fi, la descarga
     * falla en vez de seguir por datos («Descargar solo con Wi-Fi»; Android `setAllowedOverMetered(false)`).
     */
    fun startUnmetered(id: String, url: String, dest: String, maxBytes: Long, progress: (Long, Long) -> Unit, done: (String?) -> Unit)
    fun cancel(id: String)
}

/** Aviso local inmediato (no lo sustituye la reprogramación de los avisos de tareas). */
expect object LocalNotice {
    fun post(id: String, title: String, body: String)
}

/** Una descarga de la cola. Su estado es observable por la interfaz. */
class DownloadJob(
    val id: String,
    val repo: String,
    val tag: String,
    val name: String,
    val url: String,
    val size: Long,
    val expected: String?,
) {
    enum class State(val label: String) {
        QUEUED("En cola"), RUNNING("Descargando"), VERIFYING("Comprobando huella"), DONE("Guardado"),
        MISMATCH("La huella NO coincide"), FAILED("Error"), CANCELLED("Cancelada")
    }
    var state by mutableStateOf(State.QUEUED)
    var received by mutableLongStateOf(0L)
    var total by mutableLongStateOf(size)
    var message by mutableStateOf<String?>(null)
    var sha256 by mutableStateOf<String?>(null)
    val finished get() = state in setOf(State.DONE, State.MISMATCH, State.FAILED, State.CANCELLED)
}

/** Cola de descargas (de una en una). Vive fuera de las pantallas para que no se corte al salir de ellas. */
object DownloadQueue {
    internal const val FOLDER = "Descargas"
    val jobs = mutableStateListOf<DownloadJob>()
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var store: Store? = null
    private var running: DownloadJob? = null

    private fun newId() = Store.now().toString(36) + kotlin.random.Random.nextInt(0, 1 shl 24).toString(36)
    fun partial(id: String) = AppDisk.temp() + "/descargas/$id.part"
    /** Partes que se están descargando ahora (CleanThis no las toca). */
    fun activePaths(): Set<String> = jobs.filter { !it.finished }.map { partial(it.id) }.toSet() +
        BgQueue.entries(BG_OWNER).filter { it.state == BgState.QUEUED }.map(BgQueue::path)

    /** Motivo por el que no se puede descargar, o null. */
    fun refusal(asset: GitHub.Asset, maxMb: Int): String? = when {
        !asset.url.startsWith("https://") -> "Solo se descargan enlaces https."
        asset.size > maxMb.toLong() * 1024 * 1024 -> "Supera el límite de ${maxMb} MB (${GitHub.size(asset.size)}). Puedes cambiarlo en File Finder."
        else -> null
    }

    /** Añade a la cola. [expected]: SHA-256 publicado (o null si no hay). */
    fun enqueue(store: Store, repo: String, tag: String, asset: GitHub.Asset, expected: String?): String? {
        refusal(asset, store.data.value.finderMaxMb)?.let { return it }
        this.store = store
        jobs += DownloadJob(newId(), repo, tag, SafeName.sanitize(asset.name), asset.url, asset.size, expected)
        next()
        return null
    }

    fun cancel(job: DownloadJob) {
        when (job.state) {
            DownloadJob.State.QUEUED -> { job.state = DownloadJob.State.CANCELLED; next() }
            DownloadJob.State.RUNNING -> if (BgQueue.entries(BG_OWNER).any { it.id == job.id }) BgQueue.cancel(job.id) else Downloader.cancel(job.id)
            else -> Unit
        }
    }

    // ── En segundo plano (plan 3.7, 10-dic): con la sesión de iOS, todas a la vez y aunque se salga de AllThis ──

    internal const val BG_OWNER = "finder"

    private val bgHandler = object : BgHandler {
        override fun onProgress(e: BgEntry, received: Long, total: Long) {
            val job = jobs.firstOrNull { it.id == e.id } ?: return
            job.received = received
            if (total > 0) job.total = total
        }

        override fun onDone(e: BgEntry, path: String?, error: String?) {
            val st = store ?: return
            val job = jobs.firstOrNull { it.id == e.id } ?: jobOf(e).also { jobs += it }
            if (error != null || path == null) {
                path?.let { AppDisk.delete(it) }
                BgQueue.forget(e.id)
                job.state = if (error == CANCELLED) DownloadJob.State.CANCELLED else DownloadJob.State.FAILED
                job.message = if (error == CANCELLED) null else error
                return
            }
            finish(st, job, path) { BgQueue.forget(e.id) }
        }
    }

    /** La tarjeta de la cola a partir de lo guardado (si AllThis se cerró mientras se descargaba). */
    private fun jobOf(e: BgEntry) = DownloadJob(e.id, e.meta["repo"].orEmpty(), e.meta["tag"].orEmpty(), SafeName.sanitize(e.meta["name"]), e.url,
        e.meta["size"]?.toLongOrNull() ?: 0L, e.meta["sha256"]?.takeIf { it.isNotBlank() }).apply { state = DownloadJob.State.RUNNING }

    private fun startInBackground(st: Store) {
        BgQueue.register(BG_OWNER, bgHandler)
        val max = st.data.value.finderMaxMb.toLong() * 1024 * 1024
        val todo = jobs.filter { it.state == DownloadJob.State.QUEUED }
        if (todo.isEmpty()) return
        todo.forEach { it.state = DownloadJob.State.RUNNING }
        BgQueue.enqueue(todo.map { j ->
            BgEntry(j.id, BG_OWNER, j.url, "finder/${j.id}.part", max, wifiOnly = false,
                meta = mapOf("repo" to j.repo, "tag" to j.tag, "name" to j.name, "size" to j.size.toString(), "sha256" to j.expected.orEmpty()))
        })
    }

    /** Al abrir AllThis: vuelve a enseñar las descargas que siguen (o terminaron) en segundo plano. */
    fun restore(store: Store) {
        if (!BgQueue.available()) return
        this.store = store
        BgQueue.register(BG_OWNER, bgHandler)
        BgQueue.entries(BG_OWNER).filter { e -> e.state == BgState.QUEUED && jobs.none { it.id == e.id } }.forEach { jobs += jobOf(it) }
    }

    fun clearFinished() { jobs.removeAll { it.finished } }

    /** Solo para las pruebas: cola vacía. */
    internal fun reset() { jobs.clear(); running = null; store = null }

    private fun next() {
        val bgStore = store
        if (bgStore != null && BgQueue.available()) return startInBackground(bgStore)
        if (running != null) return
        val job = jobs.firstOrNull { it.state == DownloadJob.State.QUEUED } ?: return
        val st = store ?: return
        running = job
        job.state = DownloadJob.State.RUNNING
        val max = st.data.value.finderMaxMb.toLong() * 1024 * 1024
        Downloader.start(job.id, job.url, partial(job.id), max, { r, t -> job.received = r; if (t > 0) job.total = t }) { err ->
            if (err != null) {
                AppDisk.delete(partial(job.id))
                job.state = if (err == CANCELLED) DownloadJob.State.CANCELLED else DownloadJob.State.FAILED
                job.message = if (err == CANCELLED) null else err
                running = null; next()
            } else finish(st, job)
        }
    }

    internal const val CANCELLED = "cancelada"

    /** La huella se calcula fuera del hilo principal (puede ser un archivo de 2 GB) y el resultado vuelve a él. */
    private fun finish(st: Store, job: DownloadJob, part: String = partial(job.id), after: () -> Unit = {}) {
        job.state = DownloadJob.State.VERIFYING
        val max = st.data.value.finderMaxMb.toLong() * 1024 * 1024
        work.launch {
            val size = AppDisk.size(part) ?: -1
            val hash = if (size in 0..max) Digests.fileSha256(part) else null
            MainThread.post { complete(st, job, part, size, max, hash); after() }
        }
    }

    private fun complete(st: Store, job: DownloadJob, part: String, size: Long, max: Long, hash: String?) {
        job.sha256 = hash
        when {
            size > max -> { AppDisk.delete(part); job.state = DownloadJob.State.FAILED; job.message = "Supera el límite de tamaño." }
            hash == null -> { AppDisk.delete(part); job.state = DownloadJob.State.FAILED; job.message = "No se pudo leer el archivo descargado." }
            job.expected != null && !hash.equals(job.expected, ignoreCase = true) -> {
                // Archivo dañado o modificado: no se guarda ni se ofrece abrir.
                AppDisk.delete(part)
                job.state = DownloadJob.State.MISMATCH
                job.message = "El archivo no es el publicado (dañado o modificado). No se ha guardado."
            }
            else -> {
                val rel = uniqueName(job.name)
                if (AppDisk.move(part, AppDisk.documents() + "/" + rel)) {
                    st.update { d -> d.copy(finderDownloads = listOf(FinderDownload(job.id, job.repo, job.tag, job.name, rel, size, hash, job.expected?.let { true }, Store.now())) + d.finderDownloads) }
                    job.state = DownloadJob.State.DONE
                    job.message = if (job.expected != null) "SHA-256 verificado: coincide con el publicado." else "No hay SHA-256 publicado: calculado, sin verificar."
                } else { AppDisk.delete(part); job.state = DownloadJob.State.FAILED; job.message = "No se pudo guardar." }
            }
        }
        running = null
        next()
    }

    /** «Descargas/nombre.ext», o «nombre (2).ext» si ya existe. */
    private fun uniqueName(name: String): String {
        val dir = AppDisk.documents() + "/" + FOLDER
        val stem = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "").let { if (it.isEmpty() || it == name) "" else ".$it" }
        var n = 1
        var candidate = name
        while (AppDisk.exists("$dir/$candidate")) { n++; candidate = "$stem ($n)$ext" }
        return "$FOLDER/$candidate"
    }

    /** Quita una descarga de la lista y mueve su archivo a la papelera de AllThis (se puede restaurar). */
    fun toTrash(store: Store, d: FinderDownload): Boolean {
        val abs = AppDisk.documents() + "/" + d.path
        val ok = !AppDisk.exists(abs) || Trash.move(listOf(abs)).moved == 1
        if (ok) store.update { s -> s.copy(finderDownloads = s.finderDownloads.filterNot { it.id == d.id }) }
        return ok
    }
}

/** Avisos de versión nueva de los favoritos de File Finder (consulta la API pública de GitHub, sin cuenta). */
object FinderUpdates {
    internal const val MIN_INTERVAL = 6 * 60 * 60 * 1000L
    internal const val PREFIX = "finder.version."

    /** Favoritos con una versión publicada distinta de la última vista. */
    fun pending(d: AppData): List<Pair<String, String>> = d.finderFavs.mapNotNull { r ->
        val latest = d.finderLatest[r] ?: return@mapNotNull null
        if (d.finderSeen[r] != null && d.finderSeen[r] != latest) r to latest else null
    }

    /** Línea para el resumen diario (vacía si no hay novedades). */
    fun dailyLine(d: AppData): String? = pending(d).takeIf { it.isNotEmpty() }?.let { p ->
        "Versiones nuevas: " + p.take(3).joinToString(", ") { "${it.first.substringAfter('/')} ${it.second}" }
    }

    /**
     * La versión estable más reciente, como `FollowLogic` de Android: por fecha de publicación y, a igual fecha, por versión
     * («v2.10» gana a «v2.9»). Si solo hay prereleases, la más reciente de ellas.
     */
    fun latestTag(releases: List<GitHub.Release>): String? =
        (FinderFollow.newest(releases) ?: FinderFollow.newest(releases, includePrerelease = true))?.tag

    /** Marca como vista la versión publicada de [repo]. */
    fun markSeen(store: Store, repo: String, tag: String) = store.update { d -> d.copy(finderSeen = d.finderSeen + (repo to tag), finderLatest = d.finderLatest + (repo to tag)) }

    /**
     * Al abrir la app: si está activado y han pasado [MIN_INTERVAL], pide la última versión de cada favorito y avisa de las
     * nuevas. La primera vez solo apunta la versión actual (no avisa de lo ya publicado).
     */
    suspend fun check(store: Store, force: Boolean = false): Int {
        val d0 = store.data.value
        if (!d0.finderNotify || d0.finderFavs.isEmpty()) return 0
        if (!force && Store.now() - d0.finderCheckedAt < MIN_INTERVAL) return 0
        store.update { it.copy(finderCheckedAt = Store.now()) }
        var news = 0
        for (repo in d0.finderFavs.take(20)) {
            val tag = Net.fetch(GitHub.releasesUrl(repo))?.let(GitHub::releases)?.let(::latestTag) ?: continue
            val d = store.data.value
            val seen = d.finderSeen[repo]
            val knewBefore = d.finderLatest[repo]
            store.update { it.copy(finderLatest = it.finderLatest + (repo to tag), finderSeen = if (seen == null) it.finderSeen + (repo to tag) else it.finderSeen) }
            if (seen != null && seen != tag && knewBefore != tag) {
                news++
                LocalNotice.post(PREFIX + repo, "Versión nueva: ${repo.substringAfter('/')}", "$repo publicó $tag.")
            }
        }
        return news
    }
}

/** Ejecuta en el hilo principal (iOS: cola principal; ordenador: hilo de Swing). */
internal expect object MainThread {
    fun post(f: () -> Unit)
}
