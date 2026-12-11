package com.allthis.ios.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.CycleInsight
import com.allthis.ios.data.CycleInsights
import com.allthis.ios.data.CyclePhase
import com.allthis.ios.data.CycleRing
import com.allthis.ios.data.Format
import com.allthis.ios.data.Pregnancy
import com.allthis.ios.data.RingArc
import com.allthis.ios.data.RingKind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Ciclo menstrual (11-dic): el anillo del ciclo y el de 40 semanas del modo embarazo, dibujados con Canvas (sin librerías), y las
// gotas del flujo. Las cuentas están en data/CycleInsights.kt (CycleRing), que se prueban sin interfaz.

/** Fondo y texto de la píldora de cada fase. */
@Composable
internal fun phaseColors(phase: CyclePhase, p: CyclePalette): Pair<Color, Color> = when (phase) {
    CyclePhase.Period -> p.period to p.onPeriod
    CyclePhase.Fertile -> p.fertileFill to p.fertileText
    CyclePhase.Ovulation -> p.ovulation.copy(alpha = 0.2f) to AllThisColors.Ink
    CyclePhase.Late -> AllThisColors.Danger.copy(alpha = 0.14f) to AllThisColors.Danger
    else -> AllThisColors.SurfaceSubtle to AllThisColors.InkSoft
}

/** Punto del anillo para un ángulo en grados. */
private fun onRing(c: Offset, radius: Float, deg: Float): Offset {
    val r = deg * PI.toFloat() / 180f
    return Offset(c.x + radius * cos(r), c.y + radius * sin(r))
}

/** Tramo del anillo con los extremos redondeados sin pisar al vecino (se recorta lo que ocupa la punta redonda). */
private fun DrawScope.segment(color: Color, from: Int, to: Int, len: Int, progress: Float, topLeft: Offset, arc: Size, stroke: Float, dashed: Boolean = false) {
    val radius = arc.width / 2
    val start = -90f + 360f * (from - 1) / len
    val sweep = 360f * (to - from + 1) / len
    val cap = (stroke / 2f) / radius * 180f / PI.toFloat()
    val s = start + cap + 0.6f
    val w = ((sweep - 2 * cap - 1.2f).coerceAtLeast(0.01f)) * progress
    drawArc(color, s, w, false, topLeft, arc,
        style = Stroke(stroke, cap = StrokeCap.Round, pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(stroke * 0.2f, stroke * 0.9f)) else null))
}

/**
 * El anillo del ciclo: la pista, la regla, la ventana fértil, la ovulación, el retraso (punteado) y hoy (un botón redondo con el
 * acento del tema). En el centro, el día del ciclo, la fase y cuánto falta. El trazo crece al abrir si [animate].
 */
@Composable
internal fun CycleRingCanvas(insight: CycleInsight, arcs: List<RingArc>, palette: CyclePalette, animate: Boolean, modifier: Modifier = Modifier, ringSize: Dp = 240.dp) {
    val len = CycleRing.length(insight)
    val progress = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(insight.forecast.lastStart, len, animate) {
        if (animate) progress.animateTo(1f, tween(600, easing = FastOutSlowInEasing)) else progress.snapTo(1f)
    }
    val track = AllThisColors.Outline
    val surface = AllThisColors.Surface
    val accent = AllThisColors.SageDark
    val danger = AllThisColors.Danger
    val muted = AllThisColors.InkMuted
    val measurer = rememberTextMeasurer()
    val desc = CycleRing.describe(insight)
    Box(modifier.size(ringSize).semantics(mergeDescendants = true) { contentDescription = desc }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 18.dp.toPx()
            val inset = stroke / 2 + 12.dp.toPx()
            val d = size.minDimension - 2 * inset
            val arc = Size(d, d)
            val topLeft = Offset((size.width - d) / 2, (size.height - d) / 2)
            val radius = d / 2
            val c = center
            val p = progress.value
            drawArc(track.copy(alpha = 0.55f), 0f, 360f, false, topLeft, arc, style = Stroke(stroke))
            // Marcas cada 7 días por dentro y el «1» arriba.
            for (day in 8..len step 7) drawCircle(muted.copy(alpha = 0.6f), 1.6.dp.toPx(), onRing(c, radius - stroke / 2 - 7.dp.toPx(), -90f + 360f * (day - 1) / len))
            val one = measurer.measure("1", TextStyle(fontSize = 10.sp, color = muted, fontWeight = FontWeight.SemiBold))
            drawText(one, topLeft = Offset(c.x - one.size.width / 2f, topLeft.y + stroke / 2 + 4.dp.toPx()))
            arcs.forEach { a ->
                when (a.kind) {
                    RingKind.Period -> {
                        // Un halo suave debajo y el tramo encima.
                        segment(palette.period.copy(alpha = 0.18f), a.from, a.to, len, p, topLeft, arc, stroke * 1.7f)
                        segment(palette.period, a.from, a.to, len, p, topLeft, arc, stroke)
                    }
                    RingKind.Fertile -> segment(palette.fertile, a.from, a.to, len, p, topLeft, arc, stroke)
                    RingKind.Late -> segment(danger, a.from, a.to, len, p, topLeft, arc, stroke * 0.7f, dashed = true)
                    RingKind.Ovulation -> {}
                }
            }
            if (p > 0.95f) arcs.filter { it.kind == RingKind.Ovulation }.forEach { a ->
                val o = onRing(c, radius, CycleRing.angle(a.from, len))
                drawCircle(surface, 10.dp.toPx(), o)
                drawCircle(palette.ovulation, 7.dp.toPx(), o)
                drawCircle(surface, 2.5.dp.toPx(), o)
            }
            // Hoy: botón redondo con sombra suave y borde del acento.
            val today = onRing(c, radius, -90f + 360f * (insight.forecast.cycleDay.coerceIn(1, len) - 0.5f) / len * p)
            drawCircle(Color.Black.copy(alpha = 0.14f), 13.dp.toPx(), today + Offset(0f, 1.5.dp.toPx()))
            drawCircle(surface, 12.dp.toPx(), today)
            drawCircle(accent, 12.dp.toPx() - 2.dp.toPx(), today, style = Stroke(4.dp.toPx()))
        }
        val (pillBg, pillFg) = phaseColors(insight.phase, palette)
        // Dentro del hueco del anillo (revisión del 11-dic): la píldora con la etiqueta corta y el estado en 2 líneas como mucho.
        Column(Modifier.widthIn(max = ringSize * 0.62f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Día", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
            Text(insight.forecast.cycleDay.toString(), style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
            Text("de $len", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
            Pill(insight.phase.short, container = pillBg, content = pillFg)
            Text(CycleInsights.status(insight), style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Anillo de 40 semanas del modo embarazo: los tres trimestres y hoy. */
@Composable
internal fun PregnancyRing(p: Pregnancy, palette: CyclePalette, animate: Boolean, modifier: Modifier = Modifier, ringSize: Dp = 240.dp) {
    val total = 280
    val progress = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(p.lmp, animate) { if (animate) progress.animateTo(1f, tween(600, easing = FastOutSlowInEasing)) else progress.snapTo(1f) }
    val colors = mapOf(RingKind.Fertile to AllThisColors.Lavender, RingKind.Ovulation to AllThisColors.Sage, RingKind.Period to palette.period)
    val track = AllThisColors.Outline
    val surface = AllThisColors.Surface
    val accent = AllThisColors.SageDark
    val days = (p.week * 7 + p.day + 1).coerceIn(1, total)
    val desc = "Semana ${p.week} y ${p.day} día${CycleInsights.plural(p.day)}. Trimestre ${p.trimester}. Fecha probable ${Format.date(p.due.toString())}. Faltan ${p.daysLeft} días."
    Box(modifier.size(ringSize).semantics(mergeDescendants = true) { contentDescription = desc }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 16.dp.toPx()
            val inset = stroke / 2 + 12.dp.toPx()
            val d = size.minDimension - 2 * inset
            val arc = Size(d, d)
            val topLeft = Offset((size.width - d) / 2, (size.height - d) / 2)
            drawArc(track.copy(alpha = 0.55f), 0f, 360f, false, topLeft, arc, style = Stroke(stroke))
            CycleRing.pregnancyArcs().forEach { a ->
                val c = colors[a.kind] ?: accent
                // Lo que ya pasó, entero; lo que falta, más suave.
                segment(c.copy(alpha = 0.35f), a.from, a.to, total, progress.value, topLeft, arc, stroke)
                if (days >= a.from) segment(c, a.from, minOf(a.to, days), total, progress.value, topLeft, arc, stroke)
            }
            val today = onRing(center, d / 2, -90f + 360f * (days - 0.5f) / total * progress.value)
            drawCircle(Color.Black.copy(alpha = 0.14f), 13.dp.toPx(), today + Offset(0f, 1.5.dp.toPx()))
            drawCircle(surface, 12.dp.toPx(), today)
            drawCircle(accent, 10.dp.toPx(), today, style = Stroke(4.dp.toPx()))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Semana", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
            Text("${p.week} + ${p.day}", style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
            Pill("Trimestre ${p.trimester}", container = AllThisColors.LavenderContainer, content = AllThisColors.Ink)
            Text("Fecha probable: ${Format.date(p.due.toString())}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink)
            Text(if (p.daysLeft == 0) "Ya ha llegado la fecha probable" else "Faltan ${p.daysLeft} días", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
    }
}

/** Gota (círculo abajo y punta arriba). */
private fun DrawScope.drop(cx: Float, cy: Float, r: Float, color: Color, filled: Boolean) {
    val path = Path().apply {
        moveTo(cx, cy - 2 * r)
        lineTo(cx + 0.866f * r, cy - 0.5f * r)
        arcTo(Rect(cx - r, cy - r, cx + r, cy + r), -30f, 240f, false)
        close()
    }
    if (filled) drawPath(path, color) else drawPath(path, color, style = Stroke(r * 0.32f))
}

/**
 * Icono del flujo [index] de [com.allthis.ios.data.CycleDays.flows]: un círculo vacío (sin sangrado), una gota hueca (manchado)
 * y de 1 a 3 gotas llenas (ligero, medio, abundante).
 */
@Composable
internal fun FlowDrops(index: Int, color: Color, modifier: Modifier = Modifier, iconSize: Dp = 28.dp) {
    Canvas(modifier.size(iconSize)) {
        val w = size.width
        val h = size.height
        when (index) {
            0 -> drawCircle(color.copy(alpha = 0.7f), w * 0.22f, Offset(w / 2, h / 2), style = Stroke(w * 0.07f))
            1 -> drop(w / 2, h * 0.64f, w * 0.2f, color, filled = false)
            2 -> drop(w / 2, h * 0.64f, w * 0.2f, color, filled = true)
            3 -> { drop(w * 0.32f, h * 0.66f, w * 0.17f, color, true); drop(w * 0.68f, h * 0.66f, w * 0.17f, color, true) }
            else -> { drop(w * 0.5f, h * 0.42f, w * 0.14f, color, true); drop(w * 0.24f, h * 0.78f, w * 0.14f, color, true); drop(w * 0.76f, h * 0.78f, w * 0.14f, color, true) }
        }
    }
}

/** Fila pequeña de leyenda: muestra + texto. */
@Composable
internal fun LegendRow(text: String, swatch: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        swatch()
        Text(text, style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
    }
}
