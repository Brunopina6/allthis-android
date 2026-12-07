package com.allthis.core.designsystem.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Icono propio de CleanDroid: un robot con una escoba. Dibujo original (no procede de ningún paquete de iconos) en una
 * rejilla de 24 × 24 como los de Material; es de un solo color para que el tema lo tiña (verde en su tesela).
 */
val CleanDroidRobot: ImageVector by lazy {
    ImageVector.Builder("CleanDroid", 24.dp, 24.dp, 24f, 24f).apply {
        val ink = SolidColor(Color.Black)
        // Antena.
        path(fill = ink) { circle(8.5f, 2.1f, 1.1f) }
        path(fill = ink) { rect(8.05f, 2.8f, 8.95f, 4.6f) }
        // Cabeza con dos ojos y una sonrisa (huecos).
        path(fill = ink, pathFillType = PathFillType.EvenOdd) {
            roundRect(3.5f, 4.5f, 13.5f, 10.6f, 2.2f)
            circle(6.6f, 7.3f, 1.05f)
            circle(10.4f, 7.3f, 1.05f)
            rect(6.6f, 8.9f, 10.4f, 9.6f)
        }
        // Cuerpo con un panel (hueco).
        path(fill = ink, pathFillType = PathFillType.EvenOdd) {
            roundRect(4.3f, 11.4f, 12.7f, 18.6f, 1.6f)
            roundRect(6.5f, 13.2f, 10.5f, 15.6f, 0.6f)
        }
        // Brazo izquierdo y brazo derecho que sujeta la escoba.
        path(fill = ink) { roundRect(1.6f, 12.0f, 3.6f, 16.4f, 1.0f) }
        path(fill = ink) { roundRect(13.3f, 12.2f, 17.4f, 14.0f, 0.9f) }
        // Piernas.
        path(fill = ink) { roundRect(5.4f, 19.2f, 7.6f, 22.6f, 0.8f) }
        path(fill = ink) { roundRect(9.4f, 19.2f, 11.6f, 22.6f, 0.8f) }
        // Escoba: palo en diagonal y cepillo con cerdas.
        path(fill = ink) {
            moveTo(14.6f, 7.2f); lineTo(15.6f, 6.8f); lineTo(19.9f, 17.0f); lineTo(18.9f, 17.4f); close()
        }
        path(fill = ink, pathFillType = PathFillType.EvenOdd) {
            moveTo(16.9f, 17.4f); lineTo(21.0f, 15.7f); lineTo(23.4f, 21.6f); lineTo(18.2f, 23.4f); close()
            // Separaciones entre cerdas.
            moveTo(19.0f, 19.4f); lineTo(19.5f, 19.2f); lineTo(20.5f, 22.4f); lineTo(20.0f, 22.6f); close()
            moveTo(20.6f, 18.8f); lineTo(21.1f, 18.6f); lineTo(22.1f, 21.8f); lineTo(21.6f, 22.0f); close()
        }
    }.build()
}

private fun PathBuilder.rect(l: Float, t: Float, r: Float, b: Float) {
    moveTo(l, t); lineTo(r, t); lineTo(r, b); lineTo(l, b); close()
}

private fun PathBuilder.circle(cx: Float, cy: Float, radius: Float) {
    moveTo(cx - radius, cy)
    arcTo(radius, radius, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = cx + radius, y1 = cy)
    arcTo(radius, radius, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = cx - radius, y1 = cy)
    close()
}

private fun PathBuilder.roundRect(l: Float, t: Float, r: Float, b: Float, rad: Float) {
    moveTo(l + rad, t)
    lineTo(r - rad, t)
    arcTo(rad, rad, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = r, y1 = t + rad)
    lineTo(r, b - rad)
    arcTo(rad, rad, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = r - rad, y1 = b)
    lineTo(l + rad, b)
    arcTo(rad, rad, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = l, y1 = b - rad)
    lineTo(l, t + rad)
    arcTo(rad, rad, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = l + rad, y1 = t)
    close()
}
