package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.floor

// =====================================================================================================
// Revisión de Herramientas (8-dic): CleanThis como core-cleandroid de Android (`SizeFormat`, historial de limpiezas,
// duplicados con lo que se puede liberar y la copia que se conserva). Probado en `HerramientasRevisionTest`.
// =====================================================================================================

/**
 * Tamaños en español («1,5 MB»), en unidades de 1024, como `SizeFormat` de Android: una cifra decimal por debajo de 10,
 * ninguna por encima y dos desde GB. «1023,6 KB» se escribe «1,0 MB», nunca «1024 KB».
 */
object SizeFormat {
    private val units = listOf("B", "KB", "MB", "GB", "TB")

    private fun pow10(d: Int): Long = when (d) { 0 -> 1; 1 -> 10; else -> 100 }

    /** [v] redondeado a [d] decimales (mitad hacia arriba) y escrito con coma. */
    private fun fixed(v: Double, d: Int): Pair<Double, String> {
        val p = pow10(d)
        val n = floor(v * p + 0.5 + 1e-9).toLong()
        val text = if (d == 0) "$n" else "${n / p}," + (n % p).toString().padStart(d, '0')
        return n.toDouble() / p to text
    }

    fun bytes(value: Long): String {
        if (value < 0) return "—"
        if (value < 1024) return "$value B"
        var unit = 0
        var v = value.toDouble()
        while (v >= 1024 && unit < units.lastIndex) { v /= 1024; unit++ }
        val decimals = when { unit >= 3 -> 2; v < 10 -> 1; else -> 0 }
        var (rounded, text) = fixed(v, decimals)
        if (rounded >= 1024 && unit < units.lastIndex) { unit++; text = fixed(rounded / 1024, 1).second }
        return text + " " + units[unit]
    }

    fun estimated(value: Long): String = if (value < 0) "—" else "≈ " + bytes(value)

    fun of(value: Long?, real: Boolean): String = when {
        value == null -> "No disponible"
        real -> bytes(value)
        else -> estimated(value)
    }

    fun percent(part: Long, total: Long): Int = if (total <= 0 || part <= 0) 0 else ((part.coerceAtMost(total) * 100.0) / total).toInt().coerceIn(0, 100)

    /** Diferencia de espacio libre MEDIDA: «+1,2 MB», «−300 KB» o «sin cambios». */
    fun delta(before: Long, after: Long): String {
        val d = after - before
        return when {
            d == 0L -> "sin cambios"
            d > 0 -> "+" + bytes(d)
            else -> "−" + bytes(-d)
        }
    }
}

/**
 * Una limpieza del historial local, como `AnalysisRecord` de Android. Solo cifras: nunca rutas ni nombres de archivo.
 * [freeBefore] y [freeAfter] son el espacio libre que da iOS antes y después (-1 si no se pudo medir).
 */
@Serializable
data class CleanRecord(
    val at: Long,
    val kind: String = TRASHED,
    val count: Int = 0,
    val bytes: Long = 0,
    val freeBefore: Long = -1,
    val freeAfter: Long = -1,
) {
    companion object {
        const val TRASHED = "papelera"
        const val PURGED = "borrado"
        const val RESTORED = "restaurado"
    }
}

object CleanHistory {
    const val MAX_ENTRIES = 60

    /** Añade una limpieza (la más reciente primero) y guarda como mucho [MAX_ENTRIES]. Nada que no haya hecho la persona. */
    fun add(list: List<CleanRecord>, r: CleanRecord): List<CleanRecord> =
        if (r.count <= 0) list else (listOf(r) + list).sortedByDescending { it.at }.take(MAX_ENTRIES)

    fun line(r: CleanRecord): String {
        val what = when (r.kind) {
            CleanRecord.PURGED -> "Borrados definitivamente"
            CleanRecord.RESTORED -> "Restaurados"
            else -> "A la papelera"
        }
        val freed = if (r.freeBefore >= 0 && r.freeAfter >= 0) " · espacio libre medido: ${SizeFormat.delta(r.freeBefore, r.freeAfter)}" else ""
        return "$what: ${r.count} (${SizeFormat.bytes(r.bytes)})$freed"
    }

    /** Total enviado a la papelera según el historial (lo que se movió, no lo que iOS dice que se liberó). */
    fun totalTrashed(list: List<CleanRecord>): Long = list.filter { it.kind == CleanRecord.TRASHED }.sumOf { it.bytes }
}

/** Duplicados como `Duplicates` de Android: cuánto se puede liberar y qué copia se conserva. */
object CleanDupes {
    enum class Keep(val label: String) { OLDEST("La más antigua"), NEWEST("La más reciente") }

    /** Lo que se libera conservando una copia por grupo. */
    fun reclaimable(groups: List<List<CleanItem>>): Long = groups.sumOf { g -> g.drop(1).sumOf { it.size } }

    /** Selección para un grupo conservando [keep] (o la protegida, que nunca se toca). */
    fun propose(group: List<CleanItem>, keep: Keep): Set<String> {
        val ordered = group.sortedBy { it.modified }
        val kept = group.firstOrNull { !it.selectable } ?: if (keep == Keep.OLDEST) ordered.first() else ordered.last()
        return group.filter { it !== kept && it.selectable }.map { it.path }.toSet()
    }

    /** Conserva justo [path] dentro de su grupo. */
    fun keepOnly(group: List<CleanItem>, path: String): Set<String> = group.filter { it.path != path && it.selectable }.map { it.path }.toSet()
}
