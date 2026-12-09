package com.allthis.ios.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile

/**
 * Duplicados con los límites de Android (`DuplicateLimits` de core-cleandroid, 9-dic): mínimo de 64 KB, como mucho
 * 4000 archivos y 8 GB comparados (primero los tamaños grandes, que es donde más se recupera), contador de ilegibles y
 * cancelación entre archivos y entre bloques. Si un archivo cambia de tamaño mientras se lee, cuenta como ilegible.
 */
data class DupeLimits(
    val minSize: Long = 64L * 1024,
    val maxFiles: Int = 4_000,
    val maxTotalBytes: Long = 8L * 1024 * 1024 * 1024,
)

data class DupeScanResult(
    val groups: List<List<CleanItem>>,
    val hashedFiles: Int,
    val hashedBytes: Long,
    val unreadable: Int,
    /** Se alcanzó un límite: hay archivos del mismo tamaño que no se compararon. */
    val truncated: Boolean,
    val cancelled: Boolean,
    /** Archivos de menos de [DupeLimits.minSize] que no se miran. */
    val tooSmall: Int = 0,
) {
    /** Resumen como `dupNote` de Android: comparados, ilegibles y límite. */
    val note: String get() = buildList {
        add("$hashedFiles archivos comparados por contenido")
        if (unreadable > 0) add("$unreadable no se pudieron leer")
        if (truncated) add("se alcanzó el límite: puede haber más duplicados sin comparar")
    }.joinToString(" · ")
}

/** Progreso de la comparación: [done] de [total] archivos. */
data class DupeProgress(val done: Int, val total: Int)

object DupeScanner {
    fun find(
        items: List<CleanItem>,
        limits: DupeLimits = DupeLimits(),
        cancelled: () -> Boolean = { false },
        hash: (CleanItem, () -> Boolean) -> String? = { i, c -> if (AppDisk.size(i.path) != i.size) null else Digests.fileSha256(i.path, c) },
        onProgress: (DupeProgress) -> Unit = {},
    ): DupeScanResult {
        val big = items.filter { it.size >= limits.minSize }.distinctBy { it.path }
        val tooSmall = items.count { it.size in 1 until limits.minSize }
        val bySize = big.groupBy { it.size }.filterValues { it.size > 1 }
        val queue = mutableListOf<CleanItem>()
        var queuedBytes = 0L
        var truncated = false
        for ((size, group) in bySize.entries.sortedWith(compareByDescending<Map.Entry<Long, List<CleanItem>>> { it.key }.thenBy { it.value.first().path })) {
            val bytes = size * group.size
            if (queue.size + group.size > limits.maxFiles || queuedBytes + bytes > limits.maxTotalBytes) { truncated = true; continue }
            queue += group.sortedBy { it.path }; queuedBytes += bytes
        }
        onProgress(DupeProgress(0, queue.size))
        val byHash = LinkedHashMap<Pair<Long, String>, MutableList<CleanItem>>()
        var done = 0; var hashedBytes = 0L; var unreadable = 0
        for (i in queue) {
            if (cancelled()) return DupeScanResult(emptyList(), done, hashedBytes, unreadable, truncated, cancelled = true, tooSmall = tooSmall)
            val h = runCatching { hash(i, cancelled) }.getOrNull()
            if (cancelled()) return DupeScanResult(emptyList(), done, hashedBytes, unreadable, truncated, cancelled = true, tooSmall = tooSmall)
            if (h == null) unreadable++ else { byHash.getOrPut(i.size to h) { mutableListOf() } += i; hashedBytes += i.size }
            done++
            onProgress(DupeProgress(done, queue.size))
        }
        val groups = byHash.values.filter { it.size > 1 }.map { g -> g.sortedWith(compareBy<CleanItem> { it.modified }.thenBy { it.path }) }
            .sortedByDescending { it.first().size * (it.size - 1) }
        return DupeScanResult(groups, done, hashedBytes, unreadable, truncated, cancelled = false, tooSmall = tooSmall)
    }
}

/**
 * Búsqueda de duplicados en segundo plano: el trabajo va en [dispatcher] (Dispatchers.Default) y solo publica en
 * [progress] y [result] (MutableStateFlow); la pantalla los recoge con collectAsState. Nada de estado de Compose fuera
 * del hilo principal. [cancel] para entre archivos o entre bloques de 64 KB y deja [result] con cancelled = true.
 */
class DupeSearch(private val scope: CoroutineScope, private val dispatcher: CoroutineDispatcher = Dispatchers.Default) {
    private val _progress = MutableStateFlow<DupeProgress?>(null)
    private val _result = MutableStateFlow<DupeScanResult?>(null)
    private val _running = MutableStateFlow(false)
    val progress: StateFlow<DupeProgress?> = _progress.asStateFlow()
    val result: StateFlow<DupeScanResult?> = _result.asStateFlow()
    val running: StateFlow<Boolean> = _running.asStateFlow()
    @Volatile private var stop = false
    private var job: Job? = null

    fun start(items: List<CleanItem>, limits: DupeLimits = DupeLimits(), hash: ((CleanItem, () -> Boolean) -> String?)? = null) {
        if (_running.value) return
        stop = false
        _running.value = true; _result.value = null; _progress.value = DupeProgress(0, 0)
        job = scope.launch(dispatcher) {
            val r = if (hash != null) DupeScanner.find(items, limits, { stop }, hash) { _progress.value = it }
            else DupeScanner.find(items, limits, { stop }) { _progress.value = it }
            _result.value = r
            _progress.value = null
            _running.value = false
        }
    }

    fun cancel() { stop = true }

    /** Olvida el resultado (al volver a analizar o tras mover a la papelera). */
    fun clear() { if (!_running.value) { _result.value = null; _progress.value = null } }
}
