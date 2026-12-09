package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.QrCode
import com.allthis.ios.data.ScreenShow
import com.allthis.ios.data.ShowMode
import org.jetbrains.compose.resources.decodeToImageBitmap

/** Lo que se enseña: páginas (PNG de un PDF o una imagen) o un código, que se dibuja como QR grande. */
sealed interface ShowContent {
    class Pages(val pages: List<ByteArray>) : ShowContent
    class Code(val text: String) : ShowContent
}

/**
 * Modo «Enseñar» (9-dic): el documento a pantalla completa, sobre blanco, con el brillo al máximo y sin que la pantalla se apague.
 * No hay barra ni flecha: deslizar para volver (o la flecha de Esc en el ordenador) pide Face ID o el código, igual que «Salir».
 * Al salir, el brillo vuelve a como estaba. iOS no deja impedir ir al inicio: la pantalla recuerda el Acceso Guiado del iPhone.
 */
@Composable
fun ShowScreen(title: String, content: ShowContent, onExit: () -> Unit) {
    DisposableEffect(Unit) { ScreenShow.start(); onDispose { ScreenShow.stop() } }
    var msg by remember { mutableStateOf<String?>(null) }
    fun requestExit() {
        // Sin código en el iPhone no hay con qué comprobarlo: se sale (y se dice en la pantalla).
        if (Biometrics.kind() == null) { onExit(); return }
        Biometrics.authenticate("Salir del modo Enseñar") { ok -> if (ok) onExit() else msg = "Para salir hace falta Face ID o el código del iPhone." }
    }
    com.allthis.ios.OverrideBack(onBack = ::requestExit)
    val ink = Color(0xFF1A1F33)
    Column(Modifier.fillMaxSize().background(Color.White).padding(12.dp).testTag("ensenar")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = ink, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            TextButton(::requestExit, Modifier.testTag("salir-ensenar")) {
                Text(if (Biometrics.kind() != null) "Salir (${Biometrics.kind()})" else "Salir", color = ink)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when (content) {
                is ShowContent.Pages -> PagesView(title, content.pages, ink)
                is ShowContent.Code -> QrCode.encode(content.text)?.let { m -> BigQr(m) }
                    ?: Text(content.text, color = ink, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            }
        }
        msg?.let { Text(it, color = Color(0xFFB3261E), style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("ensenar-mensaje")) }
        Text(ShowMode.GUIDED_ACCESS, color = Color(0xFF6B7080), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp).testTag("ensenar-acceso-guiado"))
    }
}

@Composable
private fun PagesView(title: String, pages: List<ByteArray>, ink: Color) {
    var page by remember { mutableIntStateOf(0) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    // Solo se descodifica la página que se ve (antes, todas a la vez: con 20 páginas la memoria se disparaba).
    val current = remember(pages, page) { pages.getOrNull(page)?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() } }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth()
            // Zoom con dos dedos y doble toque para volver al tamaño normal.
            .pointerInput(page) { detectTransformGestures { _, pan, zoom, _ -> scale = (scale * zoom).coerceIn(1f, 6f); offset = if (scale == 1f) Offset.Zero else offset + pan } }
            .pointerInput(page) { detectTapGestures(onDoubleTap = { scale = if (scale > 1f) 1f else 2.5f; offset = Offset.Zero }) },
            contentAlignment = Alignment.Center) {
            val b = current
            if (b != null) Image(b, if (pages.size > 1) "$title, ${ShowMode.pageLabel(page, pages.size)}" else title, Modifier.fillMaxSize().testTag("ensenar-pagina")
                .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y), contentScale = ContentScale.Fit)
            else Text("No se puede dibujar esta página.", color = ink)
        }
        if (pages.size > 1) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton({ if (page > 0) { page--; scale = 1f; offset = Offset.Zero } }, Modifier.testTag("ensenar-anterior"), enabled = page > 0) { Text("‹ Anterior", color = ink) }
            Text(ShowMode.pageLabel(page, pages.size), color = ink, modifier = Modifier.testTag("ensenar-numero"))
            TextButton({ if (page < pages.size - 1) { page++; scale = 1f; offset = Offset.Zero } }, Modifier.testTag("ensenar-siguiente"), enabled = page < pages.size - 1) { Text("Siguiente ›", color = ink) }
        }
    }
}

/** QR tan grande como quepa, negro sobre blanco y con margen (como pide el estándar para leerlo bien). */
@Composable
private fun BigQr(m: Array<BooleanArray>) {
    Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Color.White).padding(16.dp).semantics { contentDescription = "Código QR" }.testTag("ensenar-qr")) {
        Canvas(Modifier.fillMaxSize()) {
            val cell = size.width / m.size
            for (y in m.indices) for (x in m.indices) if (m[y][x]) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
        }
    }
}
