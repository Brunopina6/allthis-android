package com.allthis.feature.tools

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.organize.PageRanges
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private data class PickedPdf(val uri: Uri, val name: String, val bytes: Long?)

private enum class Quality(val label: String, val dpi: Int, val jpeg: Float) { GOOD("Buena calidad", 150, 0.75f), LIGHT("Más ligero", 100, 0.6f) }

internal fun sizeText(bytes: Long): String = when {
    bytes >= 1024L * 1024 -> String.format(Locale.forLanguageTag("es-ES"), "%.1f MB", bytes / 1024.0 / 1024.0)
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

/** A2 · PDF e imágenes: unir, sacar páginas, comprimir, firmar y quitar la ubicación de las fotos. Todo en el móvil. */
@Composable
fun PdfToolsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val message = remember { MutableStateFlow<String?>(null) }
    val msg by message.collectAsStateWithLifecycleCompat()
    var busy by remember { mutableStateOf<String?>(null) }
    // Resultado preparado en la caché, a la espera de que el usuario elija dónde guardarlo.
    var pending by remember { mutableStateOf<File?>(null) }
    val outDir = remember { File(context.cacheDir, "pdf-out") }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        val f = pending ?: return@rememberLauncherForActivityResult
        if (dest == null) { message.value = "No se ha guardado"; return@rememberLauncherForActivityResult }
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(dest)?.use { out -> f.inputStream().use { it.copyTo(out) } } != null }.getOrDefault(false)
            }
            f.delete(); pending = null
            message.value = if (ok) "PDF guardado" else "No se pudo guardar el PDF"
        }
    }

    /** Ejecuta una operación que escribe un PDF en la caché y, si va bien, pide dónde guardarlo. */
    fun produce(label: String, suggested: String, work: (File) -> String?) {
        busy = label
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                PdfOps.init(context)
                outDir.mkdirs(); outDir.listFiles()?.forEach { it.delete() }
                val f = File(outDir, "resultado.pdf")
                runCatching { work(f)?.let { f to it } }
            }
            busy = null
            result.onSuccess { r ->
                if (r == null) return@onSuccess
                pending = r.first; message.value = r.second
                save.launch(suggested)
            }.onFailure { e -> message.value = (e as? PdfToolError)?.message ?: "Algo ha fallado con ese PDF" }
        }
    }

    // ---------------- unir
    val mergeList = remember { mutableStateListOf<PickedPdf>() }
    val pickMany = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { u -> if (mergeList.none { it.uri == u }) mergeList += PickedPdf(u, PdfOps.displayName(context, u) ?: "documento.pdf", PdfOps.size(context, u)) }
    }
    // ---------------- sacar páginas y comprimir
    var one by remember { mutableStateOf<PickedPdf?>(null) }
    var onePages by remember { mutableStateOf<Int?>(null) }
    var ranges by rememberSaveable { mutableStateOf("") }
    val pickOne = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u == null) return@rememberLauncherForActivityResult
        one = PickedPdf(u, PdfOps.displayName(context, u) ?: "documento.pdf", PdfOps.size(context, u)); onePages = null; ranges = ""
        scope.launch {
            onePages = withContext(Dispatchers.IO) {
                PdfOps.init(context)
                runCatching { context.contentResolver.openInputStream(u)!!.use { PdfOps.pageCount(it) } }
                    .onFailure { e -> message.value = (e as? PdfToolError)?.message ?: "No se pudo abrir ese PDF" }.getOrNull()
            }
        }
    }
    var toCompress by remember { mutableStateOf<PickedPdf?>(null) }
    var quality by rememberSaveable { mutableStateOf(Quality.GOOD) }
    val pickCompress = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) toCompress = PickedPdf(u, PdfOps.displayName(context, u) ?: "documento.pdf", PdfOps.size(context, u))
    }
    // ---------------- firmar
    var toSign by remember { mutableStateOf<PickedPdf?>(null) }
    var signPages by remember { mutableStateOf<Int?>(null) }
    var signPage by rememberSaveable { mutableStateOf("") }
    var spot by rememberSaveable { mutableStateOf(SignSpot.BOTTOM_RIGHT) }
    var signSize by rememberSaveable { mutableStateOf(SignSize.MEDIUM) }
    var addDate by rememberSaveable { mutableStateOf(true) }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    val strokeDp = 3.dp
    val strokePx = with(LocalDensity.current) { strokeDp.toPx() }
    val pickSign = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u == null) return@rememberLauncherForActivityResult
        toSign = PickedPdf(u, PdfOps.displayName(context, u) ?: "documento.pdf", PdfOps.size(context, u)); signPages = null; signPage = ""
        scope.launch {
            signPages = withContext(Dispatchers.IO) {
                PdfOps.init(context)
                runCatching { context.contentResolver.openInputStream(u)!!.use { PdfOps.pageCount(it) } }
                    .onFailure { e -> message.value = (e as? PdfToolError)?.message ?: "No se pudo abrir ese PDF" }.getOrNull()
            }
            signPages?.let { signPage = it.toString() } // por defecto, la última página
        }
    }
    // ---------------- fotos
    val pickPhotos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        busy = "Quitando la ubicación…"
        scope.launch {
            val r = withContext(Dispatchers.IO) { PdfOps.cleanPhotos(context, uris) }
            busy = null
            message.value = buildString {
                append(if (r.saved == 1) "1 foto guardada" else "${r.saved} fotos guardadas")
                append(" en Imágenes/AllThis")
                append(if (r.hadLocation == 0) " (ninguna tenía ubicación)" else " · ubicación quitada de ${r.hadLocation}")
                if (r.unsupported.isNotEmpty()) append(" · ${r.unsupported.size} en formato no compatible (HEIC u otro)")
                if (r.failed > 0) append(" · ${r.failed} no se pudieron copiar")
            }
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        ScreenTopBar("PDF e imágenes", onBack, icon = AllThisIcons.Pdf)
        MessagePill(message, msg)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            busy?.let { b ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = AllThisColors.Sage)
                    Spacer(Modifier.width(10.dp)); Text(b, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                }
            }
            ToolCard(AllThisIcons.Pdf, "Unir varios PDF", "Elige los PDF y ordénalos. Se mantiene el texto y la calidad.") {
                mergeList.forEachIndexed { i, p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}. ${p.name}", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (i > 0) IconAction(AllThisIcons.ArrowUp, "Subir ${p.name}") { mergeList.add(i - 1, mergeList.removeAt(i)) }
                        IconAction(AllThisIcons.Close, "Quitar ${p.name}") { mergeList.removeAt(i) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SubtleButton(if (mergeList.isEmpty()) "Elegir PDF" else "Añadir más", { pickMany.launch(arrayOf("application/pdf")) }, icon = AllThisIcons.Add)
                    Spacer(Modifier.weight(1f))
                    PrimaryButton("Unir", {
                        val list = mergeList.toList()
                        produce("Uniendo ${list.size} PDF…", "unido.pdf") { f ->
                            val n = f.outputStream().use { out -> PdfOps.merge(list.map { p -> { context.contentResolver.openInputStream(p.uri) ?: throw PdfToolError("No se pudo abrir ${p.name}") } }, out) }
                            "PDF unido: $n páginas, ${sizeText(f.length())}. Elige dónde guardarlo."
                        }
                    }, enabled = mergeList.size >= 2 && busy == null)
                }
            }
            ToolCard(AllThisIcons.Text, "Sacar páginas", "Crea un PDF nuevo solo con las páginas que quieras. El original no cambia.") {
                val p = one
                if (p != null) Text(p.name + (onePages?.let { " · $it páginas" } ?: ""), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (p != null && onePages != null) AllThisTextField(ranges, { ranges = it }, "Páginas", placeholder = "Ej.: 1-3, 5, 8-", supporting = "«8-» es de la 8 al final")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SubtleButton(if (p == null) "Elegir PDF" else "Cambiar", { pickOne.launch(arrayOf("application/pdf")) }, icon = AllThisIcons.Add)
                    Spacer(Modifier.weight(1f))
                    PrimaryButton("Sacar", {
                        val src = one ?: return@PrimaryButton
                        when (val r = PageRanges.parse(ranges, onePages ?: 0)) {
                            is PageRanges.Result.Error -> message.value = r.message
                            is PageRanges.Result.Ok -> produce("Sacando páginas…", src.name.substringBeforeLast('.') + "-paginas.pdf") { f ->
                                val n = f.outputStream().use { out -> context.contentResolver.openInputStream(src.uri)!!.use { PdfOps.extract(it, r.pages, out) } }
                                "PDF nuevo con $n ${if (n == 1) "página" else "páginas"}. Elige dónde guardarlo."
                            }
                        }
                    }, enabled = p != null && onePages != null && ranges.isNotBlank() && busy == null)
                }
            }
            ToolCard(AllThisIcons.Compress, "Comprimir", "Ideal para documentos escaneados y PDF con fotos. El texto del resultado ya no se podrá seleccionar.") {
                val p = toCompress
                if (p != null) Text(p.name + (p.bytes?.let { " · ${sizeText(it)}" } ?: ""), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                ChoiceChips(Quality.entries.toList(), quality, { it.label }, { quality = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SubtleButton(if (p == null) "Elegir PDF" else "Cambiar", { pickCompress.launch(arrayOf("application/pdf")) }, icon = AllThisIcons.Add)
                    Spacer(Modifier.weight(1f))
                    PrimaryButton("Comprimir", {
                        val src = toCompress ?: return@PrimaryButton
                        val q = quality
                        produce("Comprimiendo…", src.name.substringBeforeLast('.') + "-comprimido.pdf") { f ->
                            val pfd = context.contentResolver.openFileDescriptor(src.uri, "r") ?: throw PdfToolError("No se pudo abrir el PDF")
                            pfd.use { f.outputStream().use { out -> PdfOps.compress(it, q.dpi, q.jpeg, out) } }
                            val before = src.bytes
                            if (before != null && f.length() >= before) {
                                f.delete()
                                message.value = "Ese PDF ya es ligero: comprimido ocuparía ${sizeText(f.length().coerceAtLeast(before))}. No se ha creado nada."
                                null
                            } else "De ${before?.let { sizeText(it) } ?: "?"} a ${sizeText(f.length())}. Elige dónde guardarlo."
                        }
                    }, enabled = p != null && busy == null)
                }
            }
            ToolCard(AllThisIcons.Edit, "Firmar un PDF", "Dibuja tu firma y colócala en una página. El texto del PDF se mantiene y el original no cambia.") {
                val p = toSign
                if (p != null) Text(p.name + (signPages?.let { " · $it ${if (it == 1) "página" else "páginas"}" } ?: ""), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                SubtleButton(if (p == null) "Elegir PDF" else "Cambiar", { pickSign.launch(arrayOf("application/pdf")) }, icon = AllThisIcons.Add)
                if (p != null && signPages != null) {
                    SignaturePad(strokes, strokeDp)
                    if (strokes.isNotEmpty()) SubtleButton("Borrar la firma", { strokes.clear() }, icon = AllThisIcons.Close)
                    AllThisTextField(signPage, { signPage = it.filter(Char::isDigit).take(5) }, "Página", number = true, supporting = "De 1 a $signPages")
                    ChoiceChips(SignSpot.entries.toList(), spot, { it.label }, { spot = it })
                    ChoiceChips(SignSize.entries.toList(), signSize, { it.label }, { signSize = it })
                    val today = LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                    SwitchRow("Añadir la fecha debajo", addDate, { addDate = it }, subtitle = "«Firmado el $today»")
                    PrimaryButton("Firmar", {
                        val src = toSign ?: return@PrimaryButton
                        val n = signPage.toIntOrNull()
                        if (n == null || n !in 1..(signPages ?: 0)) { message.value = "Elige una página entre 1 y $signPages"; return@PrimaryButton }
                        val bmp = PdfSign.render(strokes.map { s -> s.map { it.x to it.y } }, strokePx)
                        if (bmp == null) { message.value = "Dibuja primero tu firma"; return@PrimaryButton }
                        val text = if (addDate) "Firmado el $today" else null
                        val sp = spot; val sz = signSize
                        produce("Firmando…", src.name.substringBeforeLast('.') + "-firmado.pdf") { f ->
                            try {
                                f.outputStream().use { out -> context.contentResolver.openInputStream(src.uri)!!.use { PdfSign.sign(it, n - 1, bmp, sp, sz, text, out) } }
                            } finally { bmp.recycle() }
                            "Firma colocada en la página $n. Elige dónde guardar el PDF."
                        }
                    }, Modifier.fillMaxWidth(), enabled = strokes.isNotEmpty() && busy == null)
                    Text("Es una firma de imagen, como firmar a mano un papel. No es una firma electrónica con certificado.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
            ToolCard(AllThisIcons.LocationOff, "Quitar la ubicación de las fotos", "Hace una copia de cada foto sin los datos de GPS, en Imágenes/AllThis. Las fotos originales no se tocan.") {
                PrimaryButton("Elegir fotos", { pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth(), enabled = busy == null)
            }
            NoteCard("Todo se hace en tu móvil: los archivos no se suben a ningún sitio. AllThis solo lee lo que eliges y guarda el resultado donde tú digas.")
        }
    }
}

@Composable
private fun ToolCard(icon: ImageVector, title: String, subtitle: String, content: @Composable () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(AllThisColors.SageContainer), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
            content()
        }
    }
}

@Composable
private fun MutableStateFlow<String?>.collectAsStateWithLifecycleCompat() = collectAsStateWithLifecycle()

