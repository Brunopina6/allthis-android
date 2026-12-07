package com.allthis.ios.data

import kotlin.math.max
import kotlin.math.min

/** Dónde se coloca la firma en la página (tal como se ve en pantalla). Igual que en Android. */
enum class SignSpot(val label: String) {
    BOTTOM_RIGHT("Abajo derecha"), BOTTOM_CENTER("Abajo centro"), BOTTOM_LEFT("Abajo izquierda"), TOP_RIGHT("Arriba derecha"),
}

/** Tamaño de la firma: fracción del ancho de la página. */
enum class SignSize(val label: String, val fraction: Double) { SMALL("Pequeña", 0.22), MEDIUM("Mediana", 0.32), LARGE("Grande", 0.45) }

/** Rectángulo en puntos con el origen ARRIBA a la izquierda de la página tal como se ve (como UIKit). */
data class SignRect(val x: Double, val y: Double, val w: Double, val h: Double)

/** Un trazo: puntos (x, y) en las coordenadas que se quiera. */
typealias Stroke = List<Pair<Double, Double>>

/**
 * Firma visual: los trazos dibujados con el dedo se pintan encima de una página del PDF.
 * Es una firma «de imagen», no una firma electrónica con certificado.
 */
object PdfSign {
    const val FONT_SIZE = 9.0

    /** Misma colocación que Android (margen del 6 %, alto máximo del 25 %), pero con y hacia abajo. */
    fun box(pageW: Double, pageH: Double, inkW: Double, inkH: Double, spot: SignSpot, size: SignSize, withText: Boolean): SignRect {
        require(inkW > 0 && inkH > 0)
        val margin = min(pageW, pageH) * 0.06
        var w = pageW * size.fraction
        var h = w * inkH / inkW
        val maxH = pageH * 0.25
        if (h > maxH) { h = maxH; w = h * inkW / inkH }
        val textSpace = if (withText) FONT_SIZE + 4 else 0.0
        val x = when (spot) {
            SignSpot.BOTTOM_LEFT -> margin
            SignSpot.BOTTOM_CENTER -> (pageW - w) / 2
            SignSpot.BOTTOM_RIGHT, SignSpot.TOP_RIGHT -> pageW - margin - w
        }
        val y = when (spot) {
            SignSpot.TOP_RIGHT -> margin
            else -> pageH - margin - textSpace - h
        }
        return SignRect(x, y, w, h)
    }

    /** Caja que ocupa lo dibujado, con medio grosor de margen. Null si no hay nada. */
    fun bounds(strokes: List<Stroke>, strokeWidth: Double): SignRect? {
        val pts = strokes.flatten()
        if (pts.isEmpty()) return null
        val pad = strokeWidth / 2
        val minX = pts.minOf { it.first } - pad; val maxX = pts.maxOf { it.first } + pad
        val minY = pts.minOf { it.second } - pad; val maxY = pts.maxOf { it.second } + pad
        return SignRect(minX, minY, max(maxX - minX, 1.0), max(maxY - minY, 1.0))
    }

    /** Lleva los trazos (en píxeles de pantalla) a su sitio en la página. Devuelve los trazos, el grosor y la caja. */
    fun place(strokes: List<Stroke>, strokeWidth: Double, pageW: Double, pageH: Double, spot: SignSpot, size: SignSize, withText: Boolean): Placed? {
        val b = bounds(strokes, strokeWidth) ?: return null
        val r = box(pageW, pageH, b.w, b.h, spot, size, withText)
        val k = r.w / b.w
        val moved = strokes.filter { it.isNotEmpty() }.map { s -> s.map { (x, y) -> r.x + (x - b.x) * k to r.y + (y - b.y) * k } }
        return Placed(moved, strokeWidth * k, r)
    }

    data class Placed(val strokes: List<Stroke>, val width: Double, val rect: SignRect)
}
