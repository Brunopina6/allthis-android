package com.allthis.ios.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.allthis.core.designsystem.theme.ThemeState

/**
 * Colores de DATOS del ciclo (11-dic), como `EventPalettes`: no es un tema nuevo. Las superficies, el texto y el acento salen
 * siempre del tema activo; aquí solo los colores que significan algo (regla, prevista, fértil, ovulación), con una versión para
 * los temas claros y otra para Amatista y Neón. Comprobados con contraste WCAG (CicloNuevoTest). Además del color, cada cosa
 * tiene su forma (círculo lleno, contorno punteado, relleno suave, anillo con punto), para quien no distingue bien los colores.
 */
@Immutable
data class CyclePalette(
    /** Regla: relleno de los días y arco del anillo. */
    val period: Color,
    /** Texto sobre [period]. */
    val onPeriod: Color,
    /** Regla prevista: relleno suave (con contorno punteado de [period]). */
    val predictedFill: Color,
    val predictedText: Color,
    /** Ventana fértil: arco del anillo. */
    val fertile: Color,
    val fertileFill: Color,
    val fertileText: Color,
    /** Ovulación estimada. */
    val ovulation: Color,
)

internal object CycleColors {
    private val light = CyclePalette(
        period = Color(0xFFC93C57),
        onPeriod = Color(0xFFFFFFFF),
        predictedFill = Color(0xFFFBE3E8),
        predictedText = Color(0xFFA82D47),
        fertile = Color(0xFF2E9C8F),
        fertileFill = Color(0xFFDDF3EF),
        fertileText = Color(0xFF1F6F66),
        ovulation = Color(0xFFB7791F),
    )
    private val dark = CyclePalette(
        period = Color(0xFFF2839A),
        onPeriod = Color(0xFF2A0F18),
        predictedFill = Color(0xFFF2839A).copy(alpha = 0.22f),
        predictedText = Color(0xFFF9B3C1),
        fertile = Color(0xFF6FD3C6),
        fertileFill = Color(0xFF6FD3C6).copy(alpha = 0.22f),
        fertileText = Color(0xFF9FE9DE),
        ovulation = Color(0xFFF5C76B),
    )

    fun of(dark: Boolean): CyclePalette = if (dark) this.dark else light

    val current: CyclePalette @Composable get() = of(ThemeState.current.isDark)
}
