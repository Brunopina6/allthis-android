package com.allthis.feature.finance

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.LocalVisualPrefs
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import com.allthis.core.finance.Money

/** Porción de un gráfico: etiqueta, importe y clave de color pastel. */
data class ChartSlice(val label: String, val cents: Long, val colorKey: String)

private val fallbackKeys = listOf("sage", "blue", "peach", "lavender", "pink", "yellow", "teal")

@Composable
private fun rememberGrow(key: Any): Float {
    val anim = LocalVisualPrefs.current.animationsEnabled
    val a = remember(key) { Animatable(if (anim) 0f else 1f) }
    LaunchedEffect(key) { if (anim) a.animateTo(1f, tween(700)) }
    return a.value
}

/** Anillo de distribución por categorías (con leyenda accesible). */
@Composable
fun DonutChart(slices: List<ChartSlice>, centerTitle: String, centerValue: String, modifier: Modifier = Modifier) {
    val total = slices.sumOf { it.cents }.coerceAtLeast(1)
    val grow = rememberGrow(slices)
    val colors = slices.mapIndexed { i, s -> EventPalettes.byKey(s.colorKey.ifBlank { fallbackKeys[i % fallbackKeys.size] }) }
    Row(modifier.semantics { contentDescription = "Distribución: " + slices.joinToString { "${it.label} ${Money.format(it.cents)}" } }, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(150.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(150.dp)) {
                val stroke = size.minDimension * 0.17f
                val inset = stroke / 2
                val arc = Size(size.width - stroke, size.height - stroke)
                drawArc(AllThisColors.SurfaceSubtle, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
                var start = -90f
                slices.forEachIndexed { i, s ->
                    val sweep = 360f * s.cents / total * grow
                    if (sweep > 0.5f) drawArc(
                        Brush.sweepGradient(listOf(colors[i].liquidTop, colors[i].liquidBottom, colors[i].liquidTop)), start, (sweep - 1.5f).coerceAtLeast(0.5f), false,
                        Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Butt),
                    )
                    start += 360f * s.cents / total * grow
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(centerTitle, style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
                Text(centerValue, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            slices.take(6).forEachIndexed { i, s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(colors[i].accent))
                    Spacer(Modifier.width(8.dp))
                    Text(s.label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    Text("${Money.percent(s.cents, total)} %", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
                }
            }
            if (slices.size > 6) Text("y ${slices.size - 6} más", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
        }
    }
}

/** Barras verticales redondeadas (evolución mensual o diaria). [highlight] marca la barra actual. */
@Composable
fun BarChart(values: List<Pair<String, Long>>, modifier: Modifier = Modifier, highlight: Int = values.lastIndex, secondary: List<Long>? = null) {
    val max = (values.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(secondary?.maxOrNull() ?: 0L).coerceAtLeast(1)
    val grow = rememberGrow(values)
    val sage = EventPalettes.Sage
    val peach = EventPalettes.Peach
    Column(modifier.semantics { contentDescription = values.joinToString { "${it.first}: ${Money.format(it.second)}" } }) {
        Canvas(Modifier.fillMaxWidth().height(130.dp)) {
            val n = values.size.coerceAtLeast(1)
            val slot = size.width / n
            val bw = slot * if (secondary != null) 0.32f else 0.55f
            values.forEachIndexed { i, (_, v) ->
                val h = size.height * v / max * grow
                val x = slot * i + (slot - bw * if (secondary != null) 2.1f else 1f) / 2
                val pal = if (i == highlight) sage else EventPalettes.Teal
                drawRoundRect(
                    Brush.verticalGradient(listOf(pal.liquidTop, pal.liquidBottom)), Offset(x, size.height - h), Size(bw, h.coerceAtLeast(2f)), CornerRadius(bw / 2, bw / 2),
                    alpha = if (i == highlight) 1f else 0.6f,
                )
                secondary?.getOrNull(i)?.let { s ->
                    val h2 = size.height * s / max * grow
                    drawRoundRect(Brush.verticalGradient(listOf(peach.liquidTop, peach.liquidBottom)), Offset(x + bw * 1.1f, size.height - h2), Size(bw, h2.coerceAtLeast(2f)), CornerRadius(bw / 2, bw / 2), alpha = 0.85f)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            values.forEach { (label, _) -> Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1) }
        }
    }
}

/** Barra horizontal fina para rankings (comercios). */
@Composable
fun RankBar(label: String, cents: Long, max: Long, colorKey: String = "sage", trailing: String = Money.format(cents)) {
    val pal = EventPalettes.byKey(colorKey)
    val grow = rememberGrow(cents to max)
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row { Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1); Text(trailing, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft) }
        Spacer(Modifier.height(4.dp))
        Canvas(Modifier.fillMaxWidth().height(10.dp)) {
            drawRoundRect(AllThisColors.SurfaceSubtle, cornerRadius = CornerRadius(size.height / 2))
            val w = size.width * (cents.toFloat() / max.coerceAtLeast(1)) * grow
            drawRoundRect(Brush.horizontalGradient(listOf(pal.liquidTop, pal.liquidBottom)), size = Size(w.coerceAtLeast(size.height), size.height), cornerRadius = CornerRadius(size.height / 2))
        }
    }
}

