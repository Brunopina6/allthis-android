package com.allthis.core.cleandroid

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Tamaños en español («1,5 MB»), en unidades de 1024 como el resto de AllThis.
 * Un tamaño REAL lo da el sistema (StatFs, StorageStatsManager); uno ESTIMADO es la suma de lo que AllThis puede ver
 * y se escribe con «≈» delante.
 */
object SizeFormat {
    private val units = listOf("B", "KB", "MB", "GB", "TB")

    fun bytes(value: Long): String {
        if (value < 0) return "—"
        if (value < 1024) return "$value B"
        var unit = 0
        var v = BigDecimal(value)
        val k = BigDecimal(1024)
        while (v >= k && unit < units.lastIndex) { v = v.divide(k, 6, RoundingMode.HALF_UP); unit++ }
        val decimals = when { unit >= 3 -> 2; v < BigDecimal.TEN -> 1; else -> 0 }
        var rounded = v.setScale(decimals, RoundingMode.HALF_UP)
        // 1023,6 KB redondea a «1024 KB»: mejor «1,0 MB».
        if (rounded >= k && unit < units.lastIndex) { unit++; rounded = rounded.divide(k, 1, RoundingMode.HALF_UP) }
        return rounded.toPlainString().replace('.', ',') + " " + units[unit]
    }

    fun estimated(value: Long): String = if (value < 0) "—" else "≈ " + bytes(value)

    /** Etiqueta según el origen del dato. */
    fun of(value: Long?, real: Boolean): String = when {
        value == null -> "No disponible"
        real -> bytes(value)
        else -> estimated(value)
    }

    /** Porcentaje entero 0..100 (sin división por cero ni valores fuera de rango). */
    fun percent(part: Long, total: Long): Int = if (total <= 0 || part <= 0) 0 else ((part.coerceAtMost(total) * 100.0) / total).toInt().coerceIn(0, 100)

    /** Diferencia de espacio libre medida: «+1,2 MB», «−300 KB» o «sin cambios». */
    fun delta(before: Long, after: Long): String {
        val d = after - before
        return when {
            d == 0L -> "sin cambios"
            d > 0 -> "+" + bytes(d)
            else -> "−" + bytes(-d)
        }
    }
}
