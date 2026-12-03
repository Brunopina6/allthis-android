package com.allthis.core.designsystem.capsule

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.runtime.State
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.EventPalette
import com.allthis.core.designsystem.theme.LocalVisualPrefs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val Track = Color(0xFFECE9E2)
private val TrackShade = Color(0xFFDCD7CC)

/** Llenado animado de 0 → progreso al aparecer; luego sigue al progreso real. */
@Composable
private fun rememberAnimatedLevel(progress: Float, animate: Boolean): State<Float> {
    val target = progress.coerceIn(0f, 1f)
    val anim = remember { Animatable(if (animate) 0f else target) }
    LaunchedEffect(target, animate) {
        if (animate) anim.animateTo(target, tween(1400, easing = FastOutSlowInEasing)) else anim.snapTo(target)
    }
    return anim.asState()
}

/** Reloj de animación (0..1 cíclico). Estático si las animaciones están desactivadas. */
@Composable
private fun rememberClock(animate: Boolean, periodMs: Int): State<Float> {
    if (!animate) return remember { mutableFloatStateOf(0.25f) }
    val transition = rememberInfiniteTransition(label = "capsule-clock")
    return transition.animateFloat(0f, 1f, infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Restart), label = "t")
}

/**
 * Cápsula horizontal compacta: se rellena de izquierda a derecha (menú principal y listados).
 */
@Composable
fun HorizontalCapsule(
    progress: Float,
    palette: EventPalette,
    modifier: Modifier = Modifier,
) {
    val prefs = LocalVisualPrefs.current
    val level = rememberAnimatedLevel(progress, prefs.animationsEnabled)
    val clock = rememberClock(prefs.animationsEnabled && progress in 0.02f..0.999f, 2600)
    Canvas(
        modifier
            .size(width = 160.dp, height = 16.dp)
            .semantics { contentDescription = "Progreso ${(progress * 100).toInt()} %" },
    ) {
        val h = size.height
        val r = CornerRadius(h / 2)
        // Pista hundida
        drawRoundRect(Brush.verticalGradient(listOf(TrackShade, Track, Color.White)), cornerRadius = r)
        drawRoundRect(Color.White.copy(alpha = 0.9f), cornerRadius = r, style = Stroke(1.dp.toPx()))
        val lv = level.value
        if (lv <= 0.001f) return@Canvas
        val inset = 1.5.dp.toPx()
        val fullW = size.width - inset * 2
        val fillW = max(h - inset * 2, fullW * lv)
        val fillH = h - inset * 2
        val tl = Offset(inset, inset)
        val fr = CornerRadius(fillH / 2)
        // Halo de color
        drawRoundRect(
            palette.liquidBottom.copy(alpha = 0.18f),
            topLeft = Offset(tl.x - 1.dp.toPx(), tl.y - 1.dp.toPx() + 2.dp.toPx()),
            size = Size(fillW + 2.dp.toPx(), fillH + 2.dp.toPx()),
            cornerRadius = CornerRadius(fillH),
        )
        // Relleno
        drawRoundRect(
            Brush.horizontalGradient(listOf(palette.liquidTop, palette.liquidBottom), startX = tl.x, endX = tl.x + fillW),
            topLeft = tl, size = Size(fillW, fillH), cornerRadius = fr,
        )
        // Volumen: sombra inferior
        drawRoundRect(
            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.10f)), startY = tl.y + fillH * 0.5f, endY = tl.y + fillH),
            topLeft = tl, size = Size(fillW, fillH), cornerRadius = fr,
        )
        // Brillo superior
        drawRoundRect(
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.65f), Color.White.copy(alpha = 0f)), startY = tl.y, endY = tl.y + fillH * 0.55f),
            topLeft = Offset(tl.x + fillH * 0.35f, tl.y + fillH * 0.12f),
            size = Size(max(0f, fillW - fillH * 0.7f), fillH * 0.38f),
            cornerRadius = CornerRadius(fillH * 0.2f),
        )
        // Destello que recorre el líquido
        val t = clock.value
        val bandW = fillH * 3
        val x = tl.x - bandW + (fillW + bandW) * t
        clipPath(Path().apply { addRoundRect(RoundRect(tl.x, tl.y, tl.x + fillW, tl.y + fillH, fr)) }) {
            drawRect(
                Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.35f), Color.Transparent), startX = x, endX = x + bandW),
                topLeft = Offset(x, tl.y), size = Size(bandW, fillH),
            )
        }
    }
}

/**
 * Cápsula vertical de cristal con líquido que sube conforme se acerca el acontecimiento.
 * Dibujo 100 % Canvas: sin vídeos ni motores 3D. Respeta «reducir animaciones».
 */
@Composable
fun VerticalCapsule(
    progress: Float,
    palette: EventPalette,
    modifier: Modifier = Modifier,
    showBubbles: Boolean = true,
) {
    val prefs = LocalVisualPrefs.current
    val animate = prefs.animationsEnabled
    val level = rememberAnimatedLevel(progress, animate)
    val clock = rememberClock(animate, 3600)
    val bubbles = showBubbles && prefs.bubblesEnabled && animate
    Canvas(
        modifier
            .size(width = 56.dp, height = 132.dp)
            .semantics { contentDescription = "Cápsula al ${(progress * 100).toInt()} %" },
    ) { drawGlassCapsule(level.value, clock.value, palette, bubbles, full = progress >= 1f) }
}

private fun DrawScope.drawGlassCapsule(level: Float, t: Float, palette: EventPalette, bubbles: Boolean, full: Boolean) {
    val w = size.width
    val h = size.height
    val pad = w * 0.10f
    val left = pad
    val right = w - pad
    val top = pad * 0.6f
    val bottom = h - pad * 1.1f
    val tubeW = right - left
    val radius = tubeW / 2f
    val outer = RoundRect(left, top, right, bottom, CornerRadius(radius))
    val glassStroke = max(1.2f, w * 0.035f)
    val innerInset = glassStroke * 1.6f
    val inner = RoundRect(left + innerInset, top + innerInset, right - innerInset, bottom - innerInset, CornerRadius(radius - innerInset))
    val innerPath = Path().apply { addRoundRect(inner) }

    // 1. Halo al 100 %
    if (full) {
        val pulse = 0.55f + 0.45f * sin(t * 2 * PI.toFloat())
        drawRoundRect(
            Brush.radialGradient(
                listOf(palette.liquidBottom.copy(alpha = 0.35f * pulse), Color.Transparent),
                center = Offset(w / 2, (top + bottom) / 2), radius = h * 0.6f,
            ),
            topLeft = Offset.Zero, size = size,
        )
    }
    // 2. Sombra de contacto
    drawOval(
        Brush.radialGradient(listOf(Color(0x33584F3E), Color.Transparent), center = Offset(w / 2, bottom + pad * 0.55f), radius = tubeW * 0.7f),
        topLeft = Offset(left - pad * 0.2f, bottom - pad * 0.1f), size = Size(tubeW + pad * 0.4f, pad * 1.2f),
    )
    // 3. Cuerpo de cristal
    val glassPath = Path().apply { addRoundRect(outer) }
    drawPath(
        glassPath,
        Brush.horizontalGradient(
            listOf(Color.White.copy(alpha = 0.85f), palette.container.copy(alpha = 0.55f), Color.White.copy(alpha = 0.35f), Color.White.copy(alpha = 0.75f)),
            startX = left, endX = right,
        ),
    )

    // 4. Líquido
    val innerH = inner.bottom - inner.top
    val lv = level.coerceIn(0f, 1f)
    if (lv > 0.003f) {
        clipPath(innerPath) {
            val amp = if (lv >= 0.999f) 0f else min(innerH * 0.03f, 4.5f * density) * (0.6f + 0.4f * sin(t * 2 * PI.toFloat()))
            val surfaceY = inner.bottom - innerH * lv - (if (lv >= 0.999f) amp + innerH else 0f)
            val phase = t * 2 * PI.toFloat()
            fun wave(phaseShift: Float, ampScale: Float): Path = Path().apply {
                moveTo(inner.left - 2, inner.bottom + 2)
                lineTo(inner.left - 2, surfaceY)
                val steps = 24
                val ww = inner.right - inner.left + 4
                for (i in 0..steps) {
                    val fx = i / steps.toFloat()
                    val x = inner.left - 2 + ww * fx
                    val y = surfaceY + amp * ampScale * sin(fx * 2f * PI.toFloat() * 1.1f + phase + phaseShift)
                    lineTo(x, y)
                }
                lineTo(inner.right + 2, inner.bottom + 2)
                close()
            }
            // Ola trasera, más clara
            drawPath(wave(PI.toFloat() * 0.8f, 0.8f), palette.liquidTop.copy(alpha = 0.55f))
            // Ola frontal con degradado
            val front = wave(0f, 1f)
            drawPath(front, Brush.verticalGradient(listOf(palette.liquidTop, palette.liquidBottom), startY = surfaceY - amp, endY = inner.bottom))
            // Sombreado cilíndrico
            drawRect(
                Brush.horizontalGradient(
                    listOf(Color.Black.copy(alpha = 0.10f), Color.Transparent, Color.White.copy(alpha = 0.10f), Color.Black.copy(alpha = 0.14f)),
                    startX = inner.left, endX = inner.right,
                ),
                topLeft = Offset(inner.left, surfaceY - amp), size = Size(inner.right - inner.left, inner.bottom - surfaceY + amp),
            )
            // Línea de menisco luminosa
            if (lv < 0.999f) {
                val meniscus = Path().apply {
                    val steps = 24
                    val ww = inner.right - inner.left
                    for (i in 0..steps) {
                        val fx = i / steps.toFloat()
                        val x = inner.left + ww * fx
                        val y = surfaceY + amp * sin(fx * 2f * PI.toFloat() * 1.1f + phase) + 1.2f * density
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                }
                drawPath(meniscus, Color.White.copy(alpha = 0.55f), style = Stroke(1.4f * density))
            }
            // Burbujas sutiles
            if (bubbles && lv > 0.06f) {
                val liquidH = inner.bottom - surfaceY
                val bubbleSeeds = floatArrayOf(0.22f, 0.68f, 0.45f, 0.80f, 0.33f, 0.58f)
                bubbleSeeds.forEachIndexed { i, fx ->
                    val speed = 0.6f + (i % 3) * 0.25f
                    val p = ((t * speed) + i * 0.173f) % 1f
                    val y = inner.bottom - liquidH * p
                    if (y > surfaceY + 3 * density) {
                        val wobble = sin((p * 6 + i) * PI.toFloat()) * 1.5f * density
                        val x = inner.left + (inner.right - inner.left) * fx + wobble
                        val rr = (1.1f + (i % 3) * 0.7f) * density * (0.6f + 0.4f * p)
                        drawCircle(Color.White.copy(alpha = 0.30f), rr, Offset(x, y))
                        drawCircle(Color.White.copy(alpha = 0.75f), rr, Offset(x, y), style = Stroke(0.7f * density))
                    }
                }
            }
        }
    }

    // 5. Reflejos de cristal
    val hlW = tubeW * 0.16f
    drawRoundRect(
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.95f), Color.White.copy(alpha = 0.35f), Color.White.copy(alpha = 0.0f)), startY = top + radius * 0.5f, endY = bottom - radius * 0.3f),
        topLeft = Offset(left + tubeW * 0.17f, top + radius * 0.45f),
        size = Size(hlW, (bottom - top) - radius * 1.2f),
        cornerRadius = CornerRadius(hlW / 2),
    )
    drawRoundRect(
        Color.White.copy(alpha = 0.35f),
        topLeft = Offset(right - tubeW * 0.24f, top + radius * 0.9f),
        size = Size(hlW * 0.45f, (bottom - top) * 0.35f),
        cornerRadius = CornerRadius(hlW),
    )
    drawOval(
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.8f), Color.Transparent), startY = top, endY = top + radius * 0.8f),
        topLeft = Offset(left + tubeW * 0.22f, top + radius * 0.12f), size = Size(tubeW * 0.56f, radius * 0.55f),
    )
    // 6. Contorno del cristal
    drawPath(glassPath, Color.White, style = Stroke(glassStroke))
    drawPath(glassPath, palette.accent.copy(alpha = 0.22f), style = Stroke(1f * density))

    // 7. Destellos al alcanzar el 100 %
    if (full) {
        val cx = w / 2
        repeat(5) { i ->
            val a = (i / 5f + t * 0.15f) * 2 * PI.toFloat()
            val rr = tubeW * 0.85f
            val center = Offset(cx + cos(a) * rr * 0.7f, (top + bottom) / 2 + sin(a) * (bottom - top) * 0.45f)
            val s = (2.2f + 1.6f * sin((t * 2 + i * 0.37f) * 2 * PI.toFloat())).coerceAtLeast(0.4f) * density
            sparkle(center, s, palette.liquidBottom)
        }
    }
}

private fun DrawScope.sparkle(center: Offset, s: Float, color: Color) {
    rotate(45f, center) {
        drawRoundRect(color.copy(alpha = 0.85f), topLeft = Offset(center.x - s * 0.35f, center.y - s * 1.6f), size = Size(s * 0.7f, s * 3.2f), cornerRadius = CornerRadius(s))
    }
    drawRoundRect(Color.White.copy(alpha = 0.95f), topLeft = Offset(center.x - s * 0.3f, center.y - s * 2f), size = Size(s * 0.6f, s * 4f), cornerRadius = CornerRadius(s))
    drawRoundRect(Color.White.copy(alpha = 0.95f), topLeft = Offset(center.x - s * 2f, center.y - s * 0.3f), size = Size(s * 4f, s * 0.6f), cornerRadius = CornerRadius(s))
}
