package com.allthis.feature.countdown

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.allthis.core.common.time.CapsuleStage
import com.allthis.core.common.time.CountdownMath
import com.allthis.core.common.time.DateText
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.EventStatus
import com.allthis.core.designsystem.capsule.HorizontalCapsule
import com.allthis.core.designsystem.capsule.VerticalCapsule
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.icon.EventIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import java.io.File

/** Miniatura: fotografía del acontecimiento o icono sobre degradado pastel. */
@Composable
fun EventThumb(event: CountdownEvent, size: Dp, modifier: Modifier = Modifier, corner: Dp = 18.dp) {
    val palette = EventPalettes.byKey(event.colorKey)
    val shape = RoundedCornerShape(corner)
    Box(
        modifier.size(size).clip(shape).background(Brush.linearGradient(listOf(palette.container, palette.liquidTop.copy(alpha = 0.55f)))),
        contentAlignment = Alignment.Center,
    ) {
        val photo = event.photoPath?.let(::File)?.takeIf { it.exists() }
        if (photo != null) {
            AsyncImage(model = photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(EventIcons.byKey(event.iconKey), null, tint = palette.accent, modifier = Modifier.size(size * 0.45f))
        }
    }
}

/** Texto grande de tiempo restante: «57 días restantes», «5 h 20 min», «¡Hoy!». */
@Composable
fun RemainingText(event: CountdownEvent, now: Long, big: Boolean = false, showSeconds: Boolean = false) {
    val r = CountdownMath.remaining(event.targetAt, now)
    val numberStyle = if (big) MaterialTheme.typography.displayLarge else MaterialTheme.typography.headlineLarge.copy(fontSize = 30.sp)
    val labelStyle = if (big) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium
    Row(verticalAlignment = Alignment.Bottom) {
        when {
            event.status == EventStatus.COMPLETED || r.reached ->
                Text(if (event.status == EventStatus.COMPLETED) "Completado" else "¡Ha llegado!", style = numberStyle.copy(fontSize = if (big) 40.sp else 24.sp), color = AllThisColors.SageDeep)
            r.days >= 1 -> {
                Text("${r.days}", style = numberStyle, color = AllThisColors.Ink)
                Spacer(Modifier.width(8.dp))
                Text("${DateText.plural(r.days, "día", "días")} ${DateText.plural(r.days, "restante", "restantes")}", style = labelStyle, color = AllThisColors.InkSoft, modifier = Modifier.padding(bottom = if (big) 10.dp else 4.dp))
            }
            else -> {
                val txt = buildString {
                    if (r.hours > 0) append("${r.hours} h ")
                    append("${r.minutes} min")
                    if (showSeconds) append(" ${r.seconds} s")
                }
                Text(txt, style = numberStyle.copy(fontSize = if (big) 44.sp else 26.sp), color = AllThisColors.Ink)
            }
        }
    }
}

/** Tarjeta de la lista de cuentas atrás (versión clara del boceto 03). */
@Composable
fun EventListCard(event: CountdownEvent, now: Long, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = EventPalettes.byKey(event.colorKey)
    val progress = event.progress(now)
    val occ = event.occurrenceLocal()
    AllThisCard(modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EventThumb(event, 96.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(EventIcons.byKey(event.iconKey), null, tint = palette.accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(event.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, color = AllThisColors.Ink)
                    if (event.pinned) { Spacer(Modifier.width(4.dp)); Icon(AllThisIcons.Pin, "Fijado", tint = AllThisColors.InkMuted, modifier = Modifier.size(14.dp)) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(AllThisIcons.CalendarToday, null, tint = AllThisColors.InkMuted, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(DateText.longDate(occ.toLocalDate()), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    if (event.isRecurring) { Spacer(Modifier.width(6.dp)); Icon(AllThisIcons.Repeat, "Se repite", tint = AllThisColors.InkMuted, modifier = Modifier.size(13.dp)) }
                }
                Spacer(Modifier.height(4.dp))
                RemainingText(event, now)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HorizontalCapsule(progress, palette, Modifier.weight(1f).height(12.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("${CountdownMath.percent(progress)}%", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                }
            }
            Spacer(Modifier.width(10.dp))
            VerticalCapsule(progress, palette, Modifier.size(width = 46.dp, height = 112.dp))
        }
    }
}

/** Leyenda «Cómo funciona la cápsula». */
@Composable
fun CapsuleLegend(modifier: Modifier = Modifier) {
    val samples = listOf(
        CapsuleStage.FAR to (0.10f to EventPalettes.Blue),
        CapsuleStage.ON_THE_WAY to (0.38f to EventPalettes.Teal),
        CapsuleStage.CLOSE to (0.64f to EventPalettes.Lavender),
        CapsuleStage.VERY_CLOSE to (0.88f to EventPalettes.Peach),
        CapsuleStage.TODAY to (1f to EventPalettes.Pink),
    )
    AllThisCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(AllThisIcons.Info, null, tint = AllThisColors.Lavender, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Cómo funciona la cápsula", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                Text("La cápsula se llena según los días que faltan, sobre una escala de 365 días (si faltan 150, va por el 58 %). Si falta más de un año, la escala pasa a 2 años (730 días), 3 años…", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            samples.forEach { (stage, v) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    VerticalCapsule(v.first, v.second, Modifier.size(width = 38.dp, height = 84.dp), showBubbles = false)
                    Spacer(Modifier.height(6.dp))
                    Text(stage.label, style = MaterialTheme.typography.labelMedium, color = AllThisColors.Ink)
                    Text("(${stage.range})", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
                }
            }
        }
    }
}

internal val Transparent = Color.Transparent
