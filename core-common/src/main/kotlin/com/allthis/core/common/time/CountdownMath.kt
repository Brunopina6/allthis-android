package com.allthis.core.common.time

import kotlin.math.max

/**
 * Cálculo determinista del progreso de una cuenta atrás.
 *
 * progreso = (ahora - inicio) / (objetivo - inicio), limitado a [0, 1].
 * Se calcula siempre a partir de instantes persistidos (epoch millis), nunca de
 * contadores en memoria, para que sobreviva a cierres de la app y reinicios.
 */
object CountdownMath {

    fun progress(startEpochMs: Long, targetEpochMs: Long, nowEpochMs: Long): Float {
        if (targetEpochMs <= startEpochMs) {
            // Ciclo inválido o de duración nula: lleno si ya se alcanzó, vacío en caso contrario.
            return if (nowEpochMs >= targetEpochMs) 1f else 0f
        }
        val elapsed = (nowEpochMs - startEpochMs).toDouble()
        val total = (targetEpochMs - startEpochMs).toDouble()
        return (elapsed / total).coerceIn(0.0, 1.0).toFloat()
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
