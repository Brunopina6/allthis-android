package com.allthis.feature.cleandroid

import android.graphics.Bitmap
import android.os.Build
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.allthis.core.cleandroid.ReviewItem
import com.allthis.core.cleandroid.ReviewSession
import com.allthis.core.cleandroid.SizeFormat
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Revisión a mano, una tarjeta cada vez: deslizar a la izquierda (o «Conservar») la deja, a la derecha
 * (o «A la papelera») la marca. Nada se mueve hasta pulsar el botón final y aceptar el diálogo de Android.
 */
@Composable
internal fun ReviewSwiper(
    items: List<ReviewItem>,
    files: Map<String, Checked>,
    trashSupported: Boolean,
    onConfirm: (List<String>) -> Unit,
    onClose: () -> Unit,
) {
    val session = remember(items) { ReviewSession(items) }
    var version by remember { mutableIntStateOf(0) } // la sesión es mutable: se fuerza el redibujado
    fun act(block: () -> Unit) { block(); version++ }
    BackHandler(onBack = onClose)

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        ScreenTopBar("Revisar uno a uno", onClose, icon = AllThisIcons.CleanDroid)
        @Suppress("UNUSED_EXPRESSION") version
        val total = session.items.size
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
            LinearProgressIndicator(
                progress = { if (total == 0) 1f else session.reviewed.toFloat() / total }, modifier = Modifier.fillMaxWidth(),
                color = AllThisColors.Sage, trackColor = AllThisColors.SageContainer, drawStopIndicator = {},
            )
            Text("${session.reviewed} de $total revisados · ${session.toTrash.size} para la papelera (${SizeFormat.bytes(session.toTrashBytes)})",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val current = session.current
            if (current != null) {
                SwipeCard(current, files[current.id], onKeep = { act { session.keep() } }, onTrash = { act { session.trash() } })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SubtleButton("Conservar", { act { session.keep() } }, Modifier.weight(1f), icon = AllThisIcons.Check)
                    SubtleButton("A la papelera", { act { session.trash() } }, Modifier.weight(1f), color = AllThisColors.Danger, icon = AllThisIcons.Delete)
                }
            } else {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Revisión terminada", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                    Text(
                        "Has elegido ${session.toTrash.size} (${SizeFormat.bytes(session.toTrashBytes)}). Todavía no se ha movido nada: " +
                            "Android te pedirá confirmación y lo guardará unos 30 días en su papelera.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                    )
                }
            }
            if (session.canUndo) SubtleButton("Deshacer la última decisión", { act { session.undo() } }, icon = AllThisIcons.Undo)
        }
        Column(Modifier.fillMaxWidth().background(AllThisColors.Surface).padding(horizontal = 18.dp, vertical = 10.dp)) {
            val chosen = session.toTrash
            if (trashSupported) PrimaryButton(
                if (chosen.isEmpty()) "Nada elegido para la papelera" else "Mandar ${chosen.size} a la papelera del sistema",
                { onConfirm(chosen.map { it.id }) }, Modifier.fillMaxWidth(), enabled = chosen.isNotEmpty(), icon = AllThisIcons.Delete,
            )
            SubtleButton("Salir sin mover nada", onClose, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun SwipeCard(item: ReviewItem, checked: Checked?, onKeep: () -> Unit, onTrash: () -> Unit) {
    val context = LocalContext.current
    val limit = with(LocalDensity.current) { 110.dp.toPx() }
    var dx by remember(item.id) { mutableFloatStateOf(0f) }
    var thumb by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.id) {
        val uri = checked?.file?.uri ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= 29) thumb = withContext(Dispatchers.IO) { runCatching { context.contentResolver.loadThumbnail(uri, Size(640, 640), null) }.getOrNull() }
    }
    Box(
        Modifier.fillMaxWidth().offset { IntOffset(dx.roundToInt(), 0) }.pointerInput(item.id) {
            detectHorizontalDragGestures(
                onDragEnd = { when { dx > limit -> onTrash(); dx < -limit -> onKeep() }; dx = 0f },
                onDragCancel = { dx = 0f },
            ) { change, amount -> change.consume(); dx += amount }
        },
    ) {
        AllThisCard(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().aspectRatio(1.2f).clip(RoundedCornerShape(16.dp)).background(AllThisColors.SurfaceSubtle), contentAlignment = Alignment.Center) {
                val b = thumb
                if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(AllThisIcons.Image, null, tint = AllThisColors.InkMuted, modifier = Modifier.size(48.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text(checked?.file?.name ?: "Archivo", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${SizeFormat.bytes(item.sizeBytes)} · ${checked?.file?.folder.orEmpty()}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SafetyPill(item.verdict.safety); Spacer(Modifier.size(6.dp))
                Text(item.verdict.reason, style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text("← Conservar · A la papelera →", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 8.dp).align(Alignment.CenterHorizontally))
        }
    }
}
