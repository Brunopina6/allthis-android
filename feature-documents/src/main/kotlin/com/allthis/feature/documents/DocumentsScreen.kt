@file:OptIn(ExperimentalMaterial3Api::class)

package com.allthis.feature.documents

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.Document
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.FileTypeBadge
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.formatBytes
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.scan.CodeScanner
import com.allthis.core.scan.QrResult
import com.allthis.core.scan.rememberDocumentScanner
import com.allthis.core.scan.scannerErrorMessage
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val es = Locale.forLanguageTag("es-ES")
private val dayFmt = DateTimeFormatter.ofPattern("d MMM yyyy", es)

@Composable
fun DocumentsScreen(onBack: () -> Unit, onOpen: (Long) -> Unit, startAction: String? = null, onOpenVault: () -> Unit = {}, vm: DocumentsViewModel = viewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val opened by vm.opened.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var qr by remember { mutableStateOf<QrResult?>(null) }
    var addLink by remember { mutableStateOf(false) }

    val scanner = rememberDocumentScanner(onResult = { vm.importScan(it.pdf, it.pages) }, onError = vm::showMessage)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty()) vm.importFiles(it) }
    val scanQr: () -> Unit = {
        scope.launch {
            runCatching { CodeScanner.scan(context) }.onSuccess { r -> qr = r; if (r != null) vm.recordQr(r) }.onFailure { vm.showMessage(scannerErrorMessage(it)) }
        }
    }
    LaunchedEffect(startAction) {
        when (startAction) { "scan" -> scanner.launch(); "qr" -> scanQr(); "import" -> picker.launch(arrayOf("*/*")) }
    }
    LaunchedEffect(message) { message?.let { snack.showSnackbar(it); vm.consumeMessage() } }
    LaunchedEffect(opened) { opened?.let { onOpen(it); vm.consumeOpened() } }

    Box(Modifier.fillMaxSize().background(AllThisColors.Background)) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { ScreenTopBar("Archivos", onBack, icon = AllThisIcons.Files) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickAction("Escanear", AllThisIcons.Scan, AllThisColors.TealContainer, AllThisColors.Teal, Modifier.weight(1f)) { scanner.launch() }
                    QuickAction("Importar", AllThisIcons.Upload, AllThisColors.LavenderContainer, AllThisColors.Lavender, Modifier.weight(1f)) { picker.launch(arrayOf("*/*")) }
                    QuickAction("Leer QR", AllThisIcons.Qr, AllThisColors.PeachContainer, AllThisColors.Peach, Modifier.weight(1f), scanQr)
                    QuickAction("Enlace", AllThisIcons.Link, AllThisColors.BlueContainer, AllThisColors.Blue, Modifier.weight(1f)) { addLink = true }
                }
            }
            item {
                AllThisCard(contentPadding = PaddingValues(14.dp), onClick = onOpenVault) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        com.allthis.core.designsystem.component.IconBadge(AllThisIcons.Vault, AllThisColors.LavenderContainer, AllThisColors.Lavender, size = 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Bóveda privada", style = MaterialTheme.typography.titleMedium)
                            Text("DNI, nóminas, salud… cifrados y con huella", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                        androidx.compose.material3.Icon(AllThisIcons.Lock, null, tint = AllThisColors.InkMuted)
                    }
                }
            }
            if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth(), color = AllThisColors.Sage, trackColor = AllThisColors.SageLight) }
            if (ui.all.isNotEmpty()) {
                item { AllThisTextField(ui.query, vm::setQuery, "Buscar en archivos (también el texto leído)", leading = AllThisIcons.Search) }
                item {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterPill("Todos (${ui.all.size})", ui.filter == DocFilter.All) { vm.setFilter(DocFilter.All) }
                        if (ui.expiringCount > 0) FilterPill("Caducan pronto (${ui.expiringCount})", ui.filter == DocFilter.Expiring, AllThisIcons.Expiry) { vm.setFilter(DocFilter.Expiring) }
                        ui.categoriesInUse.forEach { c -> FilterPill(c.label, (ui.filter as? DocFilter.Category)?.c == c) { vm.setFilter(DocFilter.Category(c)) } }
                    }
                }
            }
            val list = ui.visible
            if (ui.loaded && ui.all.isEmpty()) {
                item {
                    EmptyState(AllThisIcons.Files, "Tus documentos, a mano",
                        "Escanea contratos, tickets o garantías, importa PDF y fotos o comparte archivos con AllThis desde cualquier app. Todo se guarda solo en tu teléfono y se puede buscar por su texto.",
                        Modifier.padding(top = 24.dp))
                }
            } else if (ui.loaded && list.isEmpty()) {
                item { Text("Nada coincide con el filtro.", color = AllThisColors.InkSoft, modifier = Modifier.padding(8.dp)) }
            }
            items(list, key = { it.id }) { d -> DocumentRow(d) { onOpen(d.id) } }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    qr?.let { r -> QrResultDialog(r, onDismiss = { qr = null }, onSave = { vm.saveQr(r); qr = null }) }
    if (addLink) LinkDialog(onDismiss = { addLink = false }) { url, title -> vm.saveLink(url, title); addLink = false }
}

@Composable
private fun QuickAction(label: String, icon: ImageVector, container: Color, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(container).pressable(onClick = onClick).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        androidx.compose.material3.Icon(icon, null, tint = tint, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = AllThisColors.Ink, maxLines = 1)
    }
}

@Composable
private fun FilterPill(label: String, selected: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    Pill(label, Modifier.pressable(onClick = onClick),
        if (selected) AllThisColors.SageContainer else AllThisColors.Surface, if (selected) AllThisColors.SageDeep else AllThisColors.InkSoft,
        icon ?: if (selected) AllThisIcons.Check else null)
}

@Composable
fun DocumentThumb(d: Document, size: androidx.compose.ui.unit.Dp = 52.dp) {
    val f = d.file
    // Las imágenes de la bóveda están cifradas en disco: nunca se generan miniaturas.
    if (f != null && f.isImage && !d.vault) {
        AsyncImage(AllThisData.get.files.fileOf(f), null, Modifier.size(size).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
    } else FileTypeBadge(f?.mimeType, d.linkUrl != null, size = size)
}

@Composable
internal fun DocumentRow(d: Document, onClick: () -> Unit) {
    AllThisCard(contentPadding = PaddingValues(14.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DocumentThumb(d)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(d.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (d.favorite) { Spacer(Modifier.width(4.dp)); androidx.compose.material3.Icon(AllThisIcons.StarFilled, null, tint = AllThisColors.Yellow, modifier = Modifier.size(16.dp)) }
                }
                val date = dayFmt.format(Instant.ofEpochMilli(d.createdAt).atZone(ZoneId.systemDefault()))
                Text(listOfNotNull(d.category.label, d.file?.let { formatBytes(it.sizeBytes) }, date).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 1)
                d.expiresAt?.let { ExpiryPill(it, Modifier.padding(top = 6.dp)) }
            }
            if (d.inInbox) Pill("Bandeja", container = AllThisColors.LavenderContainer, content = AllThisColors.Lavender)
        }
    }
}

@Composable
fun ExpiryPill(expiresAt: Long, modifier: Modifier = Modifier) {
    val zone = ZoneId.systemDefault()
    val days = ChronoUnit.DAYS.between(java.time.LocalDate.now(zone), Instant.ofEpochMilli(expiresAt).atZone(zone).toLocalDate())
    val (text, c, t) = when {
        days < 0 -> Triple("Caducado", AllThisColors.PinkContainer, AllThisColors.Danger)
        days == 0L -> Triple("Caduca hoy", AllThisColors.PinkContainer, AllThisColors.Danger)
        days <= 60 -> Triple("Caduca en $days ${if (days == 1L) "día" else "días"}", AllThisColors.YellowContainer, AllThisColors.Yellow)
        else -> Triple("Caduca el " + dayFmt.format(Instant.ofEpochMilli(expiresAt).atZone(zone)), AllThisColors.SurfaceSubtle, AllThisColors.InkSoft)
    }
    Pill(text, modifier, c, t, AllThisIcons.Expiry)
}

/** Resultado de QR: se muestra el contenido completo y NUNCA se abre ni ejecuta nada sin confirmación. */
@Composable
private fun QrResultDialog(r: QrResult, onDismiss: () -> Unit, onSave: () -> Unit) {
    val context = LocalContext.current
    var confirmOpen by remember { mutableStateOf(false) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { IconBadge(AllThisIcons.Qr, AllThisColors.PeachContainer, AllThisColors.Peach) },
        title = { Text("${r.format} · ${r.kind.label}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(r.raw, style = MaterialTheme.typography.bodyMedium, maxLines = 12, overflow = TextOverflow.Ellipsis)
                }
                if (r.safeUrl == null && r.raw.contains(":") && r.kind != com.allthis.core.scan.QrKind.TEXT)
                    Text("Por seguridad, AllThis no ejecuta acciones de códigos QR. Puedes copiar o guardar el contenido.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                if (r.isInsecureHttp) Text("Este enlace no usa conexión segura (https).", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Copiar", Modifier.pressable { clipboard.setText(androidx.compose.ui.text.AnnotatedString(r.raw)) }, icon = AllThisIcons.Copy)
                    r.safeUrl?.let { Pill("Abrir enlace", Modifier.pressable { confirmOpen = true }, icon = AllThisIcons.OpenExternal) }
                }
            }
        },
        confirmButton = { TextButton(onSave) { Text("Guardar") } },
        dismissButton = { TextButton(onDismiss) { Text("Cerrar") } },
    )
    if (confirmOpen) r.safeUrl?.let { url ->
        AlertDialog(
            onDismissRequest = { confirmOpen = false },
            title = { Text("¿Abrir este enlace?") },
            text = { Text(url, fontWeight = FontWeight.Medium) },
            confirmButton = { TextButton({ FileActions.openUrl(context, url); confirmOpen = false }) { Text("Abrir") } },
            dismissButton = { TextButton({ confirmOpen = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun LinkDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var url by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Guardar enlace") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(url, { url = it }, "Dirección (https://…)", leading = AllThisIcons.Link)
                AllThisTextField(title, { title = it }, "Nombre (opcional)")
            }
        },
        confirmButton = { TextButton({ onSave(url, title) }, enabled = url.trim().contains('.')) { Text("Guardar") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
}
