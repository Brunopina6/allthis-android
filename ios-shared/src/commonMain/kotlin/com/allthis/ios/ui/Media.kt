package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.Device
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.Format
import com.allthis.ios.data.GitHub
import com.allthis.ios.data.PageRanges
import com.allthis.ios.data.Store
import com.allthis.ios.data.StoredFile
import com.allthis.ios.data.Time
import kotlinx.coroutines.delay

@Composable
private fun FileRow(f: StoredFile, store: Store, extra: @Composable () -> Unit = {}) {
    var renaming by remember { mutableStateOf(false) }
    var name by remember(f.id) { mutableStateOf(f.name) }
    var confirm by remember { mutableStateOf(false) }
    AllThisCard(Modifier.fillMaxWidth().testTag("archivo")) {
        if (renaming) {
            AllThisTextField(name, { name = it }, "Nombre", Modifier.fillMaxWidth().testTag("renombrar"))
            Row { SubtleButton("Guardar nombre", { store.renameFile(f.id, name); renaming = false }); SubtleButton("Cancelar", { name = f.name; renaming = false }) }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(f.name, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                    Text(listOfNotNull(Format.date(Format.dayOf(f.at)) + " " + Time.hhmm(f.at), f.seconds?.let { Time.clock((it * 1000).toLong()) },
                        f.pages?.let { "$it página${if (it == 1) "" else "s"}" }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                }
                IconButton({ Device.share(f.path) }) { Icon(AllThisIcons.Share, "Compartir", tint = AllThisColors.SageDark) }
                IconButton({ confirm = true }) { Icon(AllThisIcons.Delete, "Borrar", tint = AllThisColors.InkSoft) }
            }
            extra()
            SubtleButton("Renombrar", { renaming = true })
        }
    }
    if (confirm) ConfirmDelete("¿Borrar «${f.name}»? Se borra también el archivo del iPhone.", { confirm = false; store.deleteFile(f.id) }, { confirm = false })
}

// ───────────────────────────── Grabadora ─────────────────────────────

@Composable
fun RecorderScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var path by remember { mutableStateOf<String?>(null) }
    var started by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(0L) }
    var level by remember { mutableFloatStateOf(0f) }
    var playing by remember { mutableStateOf<String?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var copied by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(path) { while (path != null) { now = Store.now(); level = Device.recordingLevel(); delay(100) } }
    fun stop() {
        val p = path ?: return
        path = null
        val secs = Device.stopRecording()
        if (secs == null) { Device.delete(p); msg = "La grabación salió vacía." }
        else store.addFile(StoredFile("", FileKind.VOICE, "Nota de voz ${Format.date(Format.today().toString())} ${Time.hhmm(Store.now())}", p, Store.now(), seconds = secs))
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Grabadora", onBack, icon = nodeStyle("mind.recorder").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    if (path != null) {
                        Text(Time.clock(now - started), fontSize = 40.sp, fontWeight = FontWeight.Bold, color = AllThisColors.Danger, modifier = Modifier.testTag("tiempo-grabando"))
                        LinearProgressIndicator(progress = { level }, modifier = Modifier.fillMaxWidth(), color = ThemeState.current.accent)
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton("Parar y guardar", ::stop, Modifier.fillMaxWidth().testTag("parar"))
                    } else {
                        PrimaryButton("Grabar", {
                            Device.stopPlaying(); playing = null
                            Device.requestMic { ok ->
                                if (!ok) { msg = "Sin permiso de micrófono. Actívalo en Ajustes del iPhone (en LiveContainer, si lo usas)."; return@requestMic }
                                val p = store.newFileName("Grabaciones", "m4a")
                                if (Device.startRecording(p)) { path = p; started = Store.now(); now = started; msg = null } else msg = "No se pudo empezar a grabar."
                            }
                        }, Modifier.fillMaxWidth().testTag("grabar"))
                        Text("La grabación se queda en el iPhone. La transcripción se hace en el propio teléfono cuando iOS lo permite.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                }
            }
            msg?.let { item { Text(it, color = AllThisColors.Danger, modifier = Modifier.testTag("mensaje-grabadora")) } }
            val voices = data.files.filter { it.kind == FileKind.VOICE }
            if (voices.isEmpty() && path == null) item { EmptyState(AllThisIcons.Search, "Sin notas de voz", "Pulsa «Grabar» para guardar una idea, una lista o un recordatorio.") }
            if (voices.isNotEmpty()) item { Text("Tus notas de voz (${voices.size})", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.testTag("num-notas-voz")) }
            items(voices, key = { it.id }) { f ->
                FileRow(f, store) {
                    Row {
                        SubtleButton(if (playing == f.id) "Parar" else "Escuchar", {
                            if (playing == f.id) { Device.stopPlaying(); playing = null }
                            else if (Device.play(f.path) { playing = null }) playing = f.id else msg = "No se pudo reproducir."
                        }, Modifier.testTag("escuchar"))
                        if (f.text.isBlank()) SubtleButton(if (busy == f.id) "Transcribiendo…" else "Transcribir", {
                            busy = f.id
                            Device.transcribe(f.path) { t, err -> busy = null; if (t != null) store.setFileText(f.id, t) else msg = err }
                        }, Modifier.testTag("transcribir"))
                    }
                    if (f.text.isNotBlank()) {
                        Text("«${f.text}»", color = AllThisColors.Ink, modifier = Modifier.testTag("transcripcion"))
                        // Como Android: copiar o compartir el texto y volver a transcribir.
                        Row {
                            SubtleButton("Copiar texto", { Clipboard.copy(f.text); msg = null; copied = f.id }, Modifier.testTag("copiar-transcripcion"), icon = AllThisIcons.Copy)
                            SubtleButton("Compartir texto", { BackupFiles.shareText(f.text) }, Modifier.testTag("compartir-transcripcion"), icon = AllThisIcons.Share)
                        }
                        SubtleButton(if (busy == f.id) "Transcribiendo…" else "Volver a transcribir", {
                            if (busy == null) {
                                busy = f.id
                                Device.transcribe(f.path) { t, err -> busy = null; if (t != null) store.setFileText(f.id, t) else msg = err }
                            }
                        }, Modifier.testTag("retranscribir"))
                        if (copied == f.id) Text("Texto copiado.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                }
            }
        }
    }
}

// ───────────────────────────── Escáner ─────────────────────────────

@Composable
fun ScannerScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var msg by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Escanear a PDF", onBack, icon = nodeStyle("files.scanner").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                PrimaryButton("Escanear documento", {
                    val p = store.newFileName("Escaneos", "pdf")
                    Device.scanDocument(p) { pages, err ->
                        if (pages != null) { store.addFile(StoredFile("", FileKind.SCAN, "Escaneo ${Format.date(Format.today().toString())} ${Time.hhmm(Store.now())}", p, Store.now(), pages = pages)); msg = null }
                        else msg = err
                    }
                }, Modifier.fillMaxWidth().testTag("escanear-documento"))
                Text("Usa el escáner de iOS: recorta y endereza solo. Varias páginas van al mismo PDF.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            msg?.let { item { Text(it, color = AllThisColors.Danger) } }
            val scans = data.files.filter { it.kind == FileKind.SCAN || it.kind == FileKind.PDF || it.kind == FileKind.IMAGE || it.kind == FileKind.OTHER }
            if (scans.isEmpty()) item { EmptyState(AllThisIcons.Search, "Sin escaneos", "Escanea recibos, contratos o apuntes y compártelos como PDF.") }
            items(scans, key = { it.id }) { f -> FileRow(f, store) }
        }
    }
}

// ───────────────────────────── PDF e imágenes ─────────────────────────────

@Composable
fun PdfToolsScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var msg by remember { mutableStateOf<String?>(null) }
    var source by remember { mutableStateOf<String?>(null) }
    var sourcePages by remember { mutableStateOf(0) }
    var range by remember { mutableStateOf("") }
    fun saved(name: String, path: String, pages: Int?) {
        store.addFile(StoredFile("", FileKind.PDF, name, path, Store.now(), pages = pages))
        msg = "Hecho: «$name». Está abajo, listo para compartir."
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("PDF e imágenes", onBack, icon = nodeStyle("tools.pdf").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Unir varios PDF", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    Text("Elige los PDF en el orden en que quieres unirlos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    SubtleButton("Elegir PDF para unir", {
                        Device.pickPdfs(true) { list ->
                            when {
                                list.isEmpty() -> {}
                                list.size < 2 -> msg = "Elige al menos dos PDF."
                                else -> { val p = store.newFileName("PDF", "pdf"); val n = Device.mergePdfs(list, p); if (n != null) saved("Unido ${Format.today()}", p, n) else msg = "No se pudieron unir (¿alguno está protegido?)." }
                            }
                        }
                    }, Modifier.testTag("unir-pdf"))
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Sacar páginas o comprimir", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    SubtleButton(if (source == null) "Elegir un PDF" else "Elegir otro PDF", {
                        Device.pickPdfs(false) { l -> l.firstOrNull()?.let { source = it; sourcePages = Device.pdfPageCount(it); range = "" } }
                    }, Modifier.testTag("elegir-pdf"))
                    source?.let { src ->
                        Text("${src.substringAfterLast('/')} · $sourcePages páginas", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        AllThisTextField(range, { range = it }, "Páginas (p. ej. 1-3, 5)", Modifier.fillMaxWidth().testTag("paginas"),
                            isError = range.isNotBlank() && PageRanges.parse(range, sourcePages) == null)
                        Row {
                            SubtleButton("Sacar páginas", {
                                val pages = PageRanges.parse(range, sourcePages)
                                if (pages == null) msg = "Escribe páginas entre 1 y $sourcePages."
                                else { val p = store.newFileName("PDF", "pdf"); val n = Device.extractPages(src, pages, p); if (n != null) saved("Páginas $range", p, n) else msg = "No se pudo crear el PDF." }
                            }, Modifier.testTag("sacar-paginas"))
                            SubtleButton("Comprimir", {
                                val p = store.newFileName("PDF", "pdf")
                                val size = Device.compressPdf(src, p)
                                if (size != null) saved("Comprimido (${GitHub.size(size)})", p, sourcePages) else msg = "No se pudo comprimir."
                            }, Modifier.testTag("comprimir"))
                        }
                        Text("Comprimir convierte cada página en imagen: ideal para escaneos y fotos; el texto deja de poder seleccionarse.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    }
                }
            }
            item { SignPdfCard(store) { msg = it } }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Quitar la ubicación de una foto", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    Text("Crea una copia sin GPS ni datos de la cámara para compartirla. La original no se toca.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    SubtleButton("Elegir foto", { Device.photoWithoutLocation { p, err -> if (p != null) Device.share(p) else if (err != null) msg = err } }, Modifier.testTag("foto-sin-ubicacion"))
                }
            }
            msg?.let { item { Text(it, color = AllThisColors.Ink, modifier = Modifier.testTag("mensaje-pdf")) } }
            items(data.files.filter { it.kind == FileKind.PDF }, key = { it.id }) { f -> FileRow(f, store) }
        }
    }
}
