package com.allthis.core.designsystem.capsule

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import com.allthis.core.designsystem.theme.EventPalettes
import com.allthis.core.designsystem.theme.LocalVisualPrefs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Ráfaga de confeti pastel que se reproduce una vez cuando un acontecimiento llega al 100 %. */
@Composable
fun CelebrationBurst(trigger: Any, modifier: Modifier = Modifier) {
    if (!LocalVisualPrefs.current.animationsEnabled) return
    val progress = remember(trigger) { Animatable(0f) }
    LaunchedEffect(trigger) { progress.animateTo(1f, tween(2200, easing = LinearOutSlowInEasing)) }
    val particles = remember(trigger) {
        val rnd = Random(trigger.hashCode())
        val colors = EventPalettes.all.map { it.liquidBottom } + EventPalettes.all.map { it.liquidTop }
        List(70) {
            Particle(
                angle = rnd.nextFloat() * 6.283f,
                speed = 0.35f + rnd.nextFloat() * 0.65f,
                spin = rnd.nextFloat() * 720f - 360f,
                color = colors[rnd.nextInt(colors.size)],
                w = 4f + rnd.nextFloat() * 5f,
                h = 8f + rnd.nextFloat() * 8f,
            )
        }
    }
    Canvas(modifier.fillMaxSize()) {
        val p = progress.value
        if (p >= 1f) return@Canvas
        val origin = Offset(size.width / 2, size.height * 0.38f)
        val maxR = size.minDimension * 0.75f
        particles.forEach { pt ->
            val d = maxR * pt.speed * p
            val gravity = size.height * 0.35f * p * p
            val c = Offset(origin.x + cos(pt.angle) * d, origin.y + sin(pt.angle) * d + gravity)
            rotate(pt.spin * p, c) {
                drawRoundRect(
                    pt.color.copy(alpha = (1f - p).coerceIn(0f, 1f)),
                    topLeft = Offset(c.x - pt.w * density / 2, c.y - pt.h * density / 2),
                    size = Size(pt.w * density, pt.h * density),
                    cornerRadius = CornerRadius(2f * density),
                )
            }
        }
    }
}

private data class Particle(val angle: Float, val speed: Float, val spin: Float, val color: Color, val w: Float, val h: Float)
