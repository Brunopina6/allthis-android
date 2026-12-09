package com.allthis.ios.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.Severity
import kotlin.math.pow

/**
 * Contraste de texto (WCAG 2.1). Mejoras de Herramientas, 9-dic: los niveles «medio» y «bajo» de CyberLab salían en melocotón
 * y amarillo pastel, que sobre la tarjeta blanca de los temas claros no llegaban a 3:1 y apenas se leían. Si un color no llega
 * a [MIN_TEXT] con el fondo, se oscurece (tema claro) o se aclara (tema oscuro) lo justo, sin cambiar de familia de color.
 */
internal object Contrast {
    /** Contraste mínimo para texto normal (WCAG AA). */
    const val MIN_TEXT = 4.5

    private fun channel(v: Float): Double = if (v <= 0.03928f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)

    fun luminance(c: Color): Double = 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)

    fun ratio(a: Color, b: Color): Double {
        val la = luminance(a); val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    /** [fg] si ya se lee sobre [bg]; si no, el primer tono de la misma familia (hacia negro o blanco) que llega a [min]. */
    fun readable(fg: Color, bg: Color, min: Double = MIN_TEXT): Color {
        if (ratio(fg, bg) >= min) return fg
        val target = if (luminance(bg) > 0.18) Color.Black else Color.White
        for (step in 1..40) {
            val c = lerp(fg, target, step / 40f)
            if (ratio(c, bg) >= min) return c
        }
        return target
    }
}

/** Color del texto de un nivel de riesgo (CyberLab y Red), legible sobre las tarjetas en los siete temas. */
internal fun severityTextColor(s: Severity): Color {
    val base = when (s) {
        Severity.HIGH -> AllThisColors.Danger
        Severity.MEDIUM -> AllThisColors.Peach
        Severity.LOW -> AllThisColors.Yellow
        Severity.INFO -> AllThisColors.InkSoft
    }
    return Contrast.readable(base, AllThisColors.Surface)
}

/** Estrella de favorito marcada: amarillo con al menos 3:1 sobre la tarjeta (mínimo de WCAG para iconos). */
internal fun favoriteTint(): Color = Contrast.readable(AllThisColors.Yellow, AllThisColors.Surface, 3.0)

/** Texto de aviso (melocotón) legible sobre la tarjeta. */
internal fun warningTextColor(): Color = Contrast.readable(AllThisColors.Peach, AllThisColors.Surface)
