package com.allthis.core.cleandroid

/**
 * Un análisis del historial local. Solo cifras: nunca rutas ni nombres de archivo.
 * [freeAfterBytes] se MIDE de verdad después de mandar algo a la papelera del sistema (null si no se mandó nada).
 */
data class AnalysisRecord(
    val atMillis: Long,
    val totalBytes: Long,
    val freeBeforeBytes: Long,
    val freeAfterBytes: Long? = null,
    val trashedCount: Int = 0,
    val trashedBytes: Long = 0,
    val largeFiles: Int = 0,
    val duplicateGroups: Int = 0,
)

/** Formato de una línea por análisis, separado por `;`, fácil de leer y sin datos personales. */
object HistoryCodec {
    const val MAX_ENTRIES = 60
    private const val VERSION = "1"

    fun encode(r: AnalysisRecord): String = listOf(
        VERSION, r.atMillis, r.totalBytes, r.freeBeforeBytes, r.freeAfterBytes ?: "", r.trashedCount, r.trashedBytes, r.largeFiles, r.duplicateGroups,
    ).joinToString(";")

    fun decode(line: String): AnalysisRecord? {
        val p = line.trim().split(';')
        if (p.size < 9 || p[0] != VERSION) return null
        return runCatching {
            AnalysisRecord(
                atMillis = p[1].toLong(), totalBytes = p[2].toLong(), freeBeforeBytes = p[3].toLong(),
                freeAfterBytes = p[4].takeIf { it.isNotEmpty() }?.toLong(), trashedCount = p[5].toInt(), trashedBytes = p[6].toLong(),
                largeFiles = p[7].toInt(), duplicateGroups = p[8].toInt(),
            )
        }.getOrNull()?.takeIf { it.atMillis > 0 && it.totalBytes >= 0 && it.freeBeforeBytes >= 0 && it.trashedCount >= 0 }
    }

    /** Lee el historial ignorando líneas dañadas; el más reciente primero. */
    fun decodeAll(text: String): List<AnalysisRecord> = text.lineSequence().mapNotNull(::decode).sortedByDescending { it.atMillis }.toList()

    fun encodeAll(records: List<AnalysisRecord>): String =
        records.sortedByDescending { it.atMillis }.take(MAX_ENTRIES).joinToString("\n", transform = ::encode)

    /** Añade lo enviado a la papelera al análisis más reciente y guarda el espacio libre medido después. */
    fun withTrash(records: List<AnalysisRecord>, count: Int, bytes: Long, freeAfter: Long): List<AnalysisRecord> {
        val latest = records.maxByOrNull { it.atMillis } ?: return records
        val updated = latest.copy(trashedCount = latest.trashedCount + count, trashedBytes = latest.trashedBytes + bytes, freeAfterBytes = freeAfter)
        return records.map { if (it === latest) updated else it }
    }
}
