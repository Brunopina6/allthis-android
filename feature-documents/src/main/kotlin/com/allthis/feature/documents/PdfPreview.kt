package com.allthis.feature.documents

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.AllThisColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Lector PDF integrado (PdfRenderer del sistema). Renderiza página a página bajo demanda; máximo [maxPages] en la vista previa. */
@Composable
fun PdfPreview(file: File, modifier: Modifier = Modifier, maxPages: Int = 20) {
    val holder = remember(file) { runCatching { PdfHolder(file) }.getOrNull() }
    DisposableEffect(holder) { onDispose { holder?.close() } }
    if (holder == null) {
        Text("No se puede mostrar este PDF (puede estar protegido con contraseña). Ábrelo con otra app.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = modifier)
        return
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (i in 0 until minOf(holder.pageCount, maxPages)) PdfPage(holder, i)
        if (holder.pageCount > maxPages) Text("+ ${holder.pageCount - maxPages} páginas más (ábrelo con otra app para verlas todas)", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
    }
}

@Composable
private fun PdfPage(holder: PdfHolder, index: Int) {
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    val ratio = remember { holder.ratio(index) }
    LaunchedEffect(index) { bmp = holder.render(index, 1080) }
    DisposableEffect(Unit) { onDispose { bmp?.recycle() } }
    Box(
        Modifier.fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(12.dp)).background(androidx.compose.ui.graphics.Color.White)
            .border(1.dp, AllThisColors.Outline, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        bmp?.let { Image(it.asImageBitmap(), "Página ${index + 1}", Modifier.fillMaxWidth()) }
            ?: Text("Página ${index + 1}", color = AllThisColors.InkMuted)
    }
}

private class PdfHolder(file: File) {
    private val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = PdfRenderer(pfd)
    private val lock = Mutex()
    private var closed = false
    val pageCount = renderer.pageCount

    fun ratio(i: Int): Float = synchronized(this) { renderer.openPage(i).use { it.width.toFloat() / it.height.coerceAtLeast(1) } }.coerceIn(0.3f, 3f)

    suspend fun render(i: Int, width: Int): Bitmap? = withContext(Dispatchers.IO) {
        lock.withLock {
            if (closed) return@withLock null
            synchronized(this@PdfHolder) {
                renderer.openPage(i).use { p ->
                    val h = (width.toFloat() * p.height / p.width.coerceAtLeast(1)).toInt().coerceIn(1, 4000)
                    Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(Color.WHITE); p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
                }
            }
        }
    }

    fun close() = synchronized(this) { if (!closed) { closed = true; renderer.close(); pfd.close() } }
}
