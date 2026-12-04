package com.allthis.core.common.time

import kotlin.math.max

/**
 * Cálculo determinista del medidor (cápsula) de una cuenta atrás.
 *
 * El medidor usa una escala fija de años completos de 365 días:
 * - si faltan 365 días o menos, la escala es 365 días (faltan 150 → 1 − 150/365 ≈ 58 %);
 * - si faltan más, la escala son los años necesarios para cubrirlo (400 días → escala de 730 días ≈ 45 %).
 * progreso = 1 − restante / escala, limitado a [0, 1]. Así la cápsula sube cada día según lo que queda,
 * sin depender de cuándo se creó el acontecimiento.
 * Se calcula siempre a partir de instantes persistidos (epoch millis), nunca de contadores en memoria.
 */
object CountdownMath {
    const val DAY_MS = 86_400_000L
    const val YEAR_DAYS = 365L
    private const val YEAR_MS = YEAR_DAYS * DAY_MS

    /** Años de la escala del medidor (mínimo 1). */
    fun scaleYears(targetEpochMs: Long, nowEpochMs: Long): Long {
        val rem = targetEpochMs - nowEpochMs
        return if (rem <= 0) 1 else ((rem + YEAR_MS - 1) / YEAR_MS).coerceAtLeast(1)
    }

    /** Días de la escala del medidor: 365, 730, 1095… */
    fun scaleDays(targetEpochMs: Long, nowEpochMs: Long): Long = scaleYears(targetEpochMs, nowEpochMs) * YEAR_DAYS

    fun progress(targetEpochMs: Long, nowEpochMs: Long): Float {
        val rem = targetEpochMs - nowEpochMs
        if (rem <= 0) return 1f
        val scale = scaleYears(targetEpochMs, nowEpochMs) * YEAR_MS
        return (1.0 - rem.toDouble() / scale).coerceIn(0.0, 1.0).toFloat()
    }

    fun remaining(targetEpochMs: Long, nowEpochMs: Long): Remaining {
        val diff = targetEpochMs - nowEpochMs
        val ms = max(0L, diff)
        val totalSeconds = ms / 1000
        return Remaining(
            days = totalSeconds / 86_400,
            hours = (totalSeconds % 86_400) / 3_600,
            minutes = (totalSeconds % 3_600) / 60,
            seconds = totalSeconds % 60,
            reached = diff <= 0,
        )
    }

    /** Fase visual de la cápsula, como en la leyenda «Cómo funciona la cápsula». */
    fun stage(progress: Float): CapsuleStage = when {
        progress >= 1f -> CapsuleStage.TODAY
        progress > 0.75f -> CapsuleStage.VERY_CLOSE
        progress > 0.50f -> CapsuleStage.CLOSE
        progress > 0.25f -> CapsuleStage.ON_THE_WAY
        else -> CapsuleStage.FAR
    }

    fun percent(progress: Float): Int = when {
        progress >= 1f -> 100
        // Nunca mostrar 100 % antes de tiempo por redondeo.
        else -> (progress * 100).toInt().coerceIn(0, 99)
    }
}

data class Remaining(
    val days: Long,
    val hours: Long,
    val minutes: Long,
    val seconds: Long,
    val reached: Boolean,
)

enum class CapsuleStage(val label: String, val range: String) {
    FAR("Lejos", "0 – 25 %"),
    ON_THE_WAY("En camino", "26 – 50 %"),
    CLOSE("Cerca", "51 – 75 %"),
    VERY_CLOSE("Muy cerca", "76 – 99 %"),
    TODAY("¡Hoy!", "100 %"),
}
