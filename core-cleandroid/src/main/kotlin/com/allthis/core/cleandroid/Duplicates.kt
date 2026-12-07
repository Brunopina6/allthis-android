package com.allthis.core.cleandroid

import java.io.InputStream
import java.security.MessageDigest

/** Archivo que se puede comparar. [id] es opaco (el de MediaStore); [location] solo sirve para el motor de políticas. */
data class FileEntry(
    val id: String,
    val location: String,
    val sizeBytes: Long,
    val modifiedMillis: Long,
    val mime: String? = null,
)

/** Límites para no agotar memoria, batería ni tiempo. Si se alcanzan, el resultado lo dice ([DuplicateScan.truncated]). */
data class DuplicateLimits(
    /** Por debajo de este tamaño no merece la pena (y hay muchísimos iconos y miniaturas). */
    val minSizeBytes: Long = 64 * 1024,
    val maxFiles: Int = 4_000,
    val maxTotalBytes: Long = 8L * 1024 * 1024 * 1024,
)

data class DuplicateGroup(val hash: String, val sizeBytes: Long, val members: List<FileEntry>) {
    /** Espacio que quedaría libre conservando una sola copia. */
    val extraBytes: Long get() = sizeBytes * (members.size - 1)
}

data class DuplicateScan(
    val groups: List<DuplicateGroup>,
    val hashedFiles: Int,
    val hashedBytes: Long,
    val unreadable: Int,
    /** Se alcanzó un límite: hay archivos del mismo tamaño que no se compararon. */
    val truncated: Boolean,
    val cancelled: Boolean,
)

/**
 * Busca duplicados por CONTENIDO, nunca por nombre: primero agrupa por tamaño exacto y solo calcula el SHA-256 de los
 * archivos que comparten tamaño con otro. Lee en bloques de 64 KB (memoria constante), se puede cancelar entre bloques
 * y comprueba que se leyeron exactamente los bytes esperados (si el archivo cambió mientras tanto, no se agrupa).
 */
object DuplicateFinder {
    private const val BUFFER = 64 * 1024

    fun find(
        entries: List<FileEntry>,
        limits: DuplicateLimits = DuplicateLimits(),
        open: (FileEntry) -> InputStream?,
        isCancelled: () -> Boolean = { false },
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): DuplicateScan {
        // Un mismo archivo puede aparecer dos veces (dos colecciones de MediaStore): se cuenta una vez.
        val unique = entries.filter { it.sizeBytes >= limits.minSizeBytes }.distinctBy { it.id }.distinctBy { it.location.lowercase() }
        val bySize = unique.groupBy { it.sizeBytes }.filterValues { it.size > 1 }
        // Primero los tamaños grandes: es donde más espacio se recupera si hay que cortar por los límites.
        val queue = mutableListOf<FileEntry>()
        var queuedBytes = 0L
        var truncated = false
        for ((size, group) in bySize.entries.sortedWith(compareByDescending<Map.Entry<Long, List<FileEntry>>> { it.key }.thenBy { it.value.first().id })) {
            val bytes = size * group.size
            if (queue.size + group.size > limits.maxFiles || queuedBytes + bytes > limits.maxTotalBytes) { truncated = true; continue }
            queue += group.sortedBy { it.id }; queuedBytes += bytes
        }

        val byHash = LinkedHashMap<Pair<Long, String>, MutableList<FileEntry>>()
        var done = 0; var hashedBytes = 0L; var unreadable = 0
        for (e in queue) {
            if (isCancelled()) return DuplicateScan(emptyList(), done, hashedBytes, unreadable, truncated, cancelled = true)
            val hash = runCatching { open(e)?.use { sha256(it, e.sizeBytes, isCancelled) } }.getOrNull()
            if (isCancelled()) return DuplicateScan(emptyList(), done, hashedBytes, unreadable, truncated, cancelled = true)
            if (hash == null) unreadable++ else { byHash.getOrPut(e.sizeBytes to hash) { mutableListOf() } += e; hashedBytes += e.sizeBytes }
            done++
            onProgress(done, queue.size)
        }
        val groups = byHash.filterValues { it.size > 1 }.map { (k, v) ->
            DuplicateGroup(k.second, k.first, v.sortedWith(compareBy<FileEntry> { it.modifiedMillis }.thenBy { it.location }))
        }.sortedByDescending { it.extraBytes }
        return DuplicateScan(groups, done, hashedBytes, unreadable, truncated, cancelled = false)
    }

    /** SHA-256 en hexadecimal; null si se cancela o si no se leen exactamente [expectedSize] bytes (cuando se conoce). */
    fun sha256(input: InputStream, expectedSize: Long = -1, isCancelled: () -> Boolean = { false }): String? {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(BUFFER)
        var total = 0L
        while (true) {
            if (isCancelled()) return null
            val n = input.read(buf)
            if (n < 0) break
            md.update(buf, 0, n); total += n
            if (expectedSize >= 0 && total > expectedSize) return null
        }
        if (expectedSize >= 0 && total != expectedSize) return null
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

data class DuplicatePlanItem(val entry: FileEntry, val verdict: Verdict, val keep: Boolean)

/**
 * Qué hacer con cada copia de un grupo. Siempre se conserva al menos una: la más antigua o la que elija el usuario.
 * Las demás pasan por el motor de políticas: las de carpetas protegidas nunca se proponen y las de carpetas
 * sincronizadas salen como «requiere revisión».
 */
object DuplicatePlanner {
    fun plan(group: DuplicateGroup, keepId: String? = null): List<DuplicatePlanItem> {
        require(group.members.size >= 2) { "Un grupo de duplicados tiene al menos dos copias" }
        val keep = group.members.firstOrNull { it.id == keepId } ?: group.members.minWith(compareBy<FileEntry> { it.modifiedMillis }.thenBy { it.location })
        return group.members.map { e ->
            val isKeep = e.id == keep.id
            val ctx = if (isKeep) CandidateContext.DUPLICATE_KEPT else CandidateContext.DUPLICATE_EXTRA_COPY
            DuplicatePlanItem(e, PolicyEngine.classify(Candidate(e.location, e.mime, e.sizeBytes, context = ctx)), isKeep)
        }
    }

    /** Bytes que se podrían mandar a la papelera del sistema en este grupo (solo las copias con acción). */
    fun reclaimable(plan: List<DuplicatePlanItem>): Long = plan.filter { !it.keep && it.verdict.actionable }.sumOf { it.entry.sizeBytes }
}
