package com.allthis.feature.tools

import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.data.model.QrEntry
import com.allthis.core.data.model.QrSource
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.scan.CodeScanner
import com.allthis.core.scan.ImageCodeReader
import com.allthis.core.scan.QrEncoder
import com.allthis.core.scan.QrKind
import com.allthis.core.scan.QrParse
import com.allthis.core.scan.QrResult
import com.allthis.core.scan.scannerErrorMessage
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

internal fun kindOf(e: QrEntry): QrKind = runCatching { QrKind.valueOf(e.kind) }.getOrElse { QrParse.kindOf(e.raw) }

internal fun kindStyle(k: QrKind): Triple<ImageVector, Color, Color> = when (k) {
    QrKind.URL -> Triple(AllThisIcons.Link, AllThisColors.BlueContainer, AllThisColors.Blue)
    QrKind.WIFI -> Triple(AllThisIcons.Wifi, AllThisColors.TealContainer, AllThisColors.Teal)
    QrKind.CONTACT -> Triple(AllThisIcons.Contact, AllThisColors.PinkContainer, AllThisColors.Pink)
    QrKind.EMAIL -> Triple(AllThisIcons.Mail, AllThisColors.LavenderContainer, AllThisColors.Lavender)
    QrKind.PHONE, QrKind.SMS -> Triple(if (k == QrKind.SMS) AllThisIcons.Sms else AllThisIcons.Phone, AllThisColors.SageContainer, AllThisColors.SageDeep)
    QrKind.EVENT -> Triple(AllThisIcons.Events, AllThisColors.YellowContainer, AllThisColors.Yellow)
    QrKind.PRODUCT -> Triple(AllThisIcons.Cart, AllThisColors.PeachContainer, AllThisColors.Peach)
    QrKind.GEO -> Triple(AllThisIcons.Place, AllThisColors.TealContainer, AllThisColors.Teal)
    else -> Triple(AllThisIcons.Qr, AllThisColors.SurfaceSubtle, AllThisColors.InkSoft)
}

private fun whenText(ms: Long): String {
    val d = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDateTime()
    return "${d.dayOfMonth}/${d.monthValue}/${d.year} %02d:%02d".format(d.hour, d.minute)
}

private enum class QrFilter(val label: String) { ALL("Todo"), FAV("Favoritos"), SCAN("Leídos"), CREATED("Creados") }

/** Lo que se está viendo en el diálogo: una lectura nueva o un código del historial. */
private data class CodeView(val raw: String, val kind: QrKind, val format: String, val fresh: QrResult? = null)

/** NODE-QR · Lector de códigos QR y de barras, con historial y favoritos. Nada se abre sin confirmación. */
@Composable
fun QrScreen(onBack: () -> Unit, autoScan: Boolean = false, onCreate: () -> Unit = {}, vm: ToolsViewModel = viewModel { ToolsViewModel() }) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val message by vm.message.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    var view by remember { mutableStateOf<CodeView?>(null) }
    var filter by rememberSaveable { mutableStateOf(QrFilter.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    BackHandler(enabled = view != null) { view = null }

    val scan: () -> Unit = {
        scope.launch {
            runCatching { CodeScanner.scan(context) }
                .onSuccess { r -> if (r != null) { vm.recordScan(r); view = CodeView(r.raw, r.kind, r.format, r) } }
                .onFailure { vm.message.value = scannerErrorMessage(it) }
        }
    }
    LaunchedEffect(autoScan) { if (autoScan) scan() }
    // Leer desde una foto: selector de fotos de Android (sin permisos); la foto solo se lee en memoria.
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            when (val o = ImageCodeReader.read(context, uri)) {
                is ImageCodeReader.Outcome.Found -> { vm.recordScan(o.result); view = CodeView(o.result.raw, o.result.kind, o.result.format, o.result) }
                ImageCodeReader.Outcome.NotFound -> vm.message.value = "No se ha encontrado ningún código en la foto"
                ImageCodeReader.Outcome.Unreadable -> vm.message.value = "No se ha podido abrir la foto"
            }
        }
    }

    val all = history.orEmpty()
    val q = query.trim().lowercase()
    val shown = all.filter {
        when (filter) { QrFilter.ALL -> true; QrFilter.FAV -> it.favorite; QrFilter.SCAN -> it.source == QrSource.SCAN; QrFilter.CREATED -> it.source == QrSource.CREATED }
    }.filter { q.isEmpty() || it.label.lowercase().contains(q) || QrParse.preview(it.raw, kindOf(it)).lowercase().contains(q) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        ScreenTopBar("Lector de códigos QR", onBack, icon = AllThisIcons.Qr)
        MessagePill(vm.message, message)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryButton("Escanear un código", scan, Modifier.fillMaxWidth(), icon = AllThisIcons.Scan)
                        Text("QR y códigos de barras. Verás lo que contiene antes de abrir nada.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        SubtleButton("Desde una foto", { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, icon = AllThisIcons.Image)
                        SubtleButton("Crear un código QR", onCreate, icon = AllThisIcons.QrCreate)
                    }
                }
            }
            if (all.isNotEmpty()) {
                item { SectionTitle("Historial") }
                item { ChoiceChips(QrFilter.entries.toList(), filter, { it.label }, { filter = it }) }
                if (all.size > 5) item { AllThisTextField(query, { query = it }, "Buscar en el historial", leading = AllThisIcons.Search) }
            }
            if (history != null && shown.isEmpty()) item {
                EmptyState(
                    if (filter == QrFilter.FAV) AllThisIcons.Star else AllThisIcons.Qr,
                    if (all.isEmpty()) "Aún no hay códigos" else "Nada por aquí",
                    when {
                        all.isEmpty() && prefs?.qrHistory == false -> "El historial está desactivado: los códigos que leas no se guardan."
                        all.isEmpty() -> "Los códigos que leas aparecerán aquí para encontrarlos después. Marca con la estrella los que uses a menudo."
                        filter == QrFilter.FAV -> "Pulsa la estrella de un código para tenerlo a mano."
                        else -> "Prueba con otro filtro o búsqueda."
                    },
                )
            }
            items(shown, key = { it.id }) { e -> CodeRow(e, onOpen = { view = CodeView(e.raw, kindOf(e), e.format) }, onStar = { vm.setFavorite(e.id, !e.favorite) }) }
            if (all.any { !it.favorite }) item {
                SubtleButton("Vaciar historial (se quedan los favoritos)", { confirmClear = true }, icon = AllThisIcons.Delete, color = AllThisColors.InkSoft)
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    SwitchRow(
                        "Guardar los códigos que leo", prefs?.qrHistory ?: true, { vm.setHistoryEnabled(it) },
                        subtitle = "Se guardan solo en este móvil. Los códigos que creas se guardan solo si tú lo pides.",
                    )
                }
            }
            item { NoteCard("Por seguridad, AllThis nunca abre enlaces, llama, envía mensajes ni se conecta a redes por su cuenta: lo decides tú en cada código. La cámara la abre Google Play Services y AllThis no pide permiso de cámara.") }
        }
    }

    view?.let { v ->
        val entry = all.firstOrNull { it.raw == v.raw && (v.fresh == null || it.source == QrSource.SCAN) }
        CodeDialog(v, entry, vm, onDismiss = { view = null })
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("¿Vaciar el historial?") },
        text = { Text("Se borran los códigos leídos y creados que no estén en favoritos. Los favoritos se quedan.") },
        confirmButton = { TextButton({ vm.clearHistory(); confirmClear = false }) { Text("Vaciar", color = AllThisColors.Danger) } },
        dismissButton = { TextButton({ confirmClear = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun CodeRow(e: QrEntry, onOpen: () -> Unit, onStar: () -> Unit) {
    val k = kindOf(e)
    val (icon, bg, fg) = kindStyle(k)
    AllThisCard(Modifier.fillMaxWidth().pressable(onClick = onOpen)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, bg, fg, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(e.label.ifBlank { QrParse.preview(e.raw, k) }, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(k.label, if (e.source == QrSource.CREATED) "creado" else e.format.takeIf { it != "QR" }, whenText(e.createdAt)).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted,
                )
            }
            IconAction(if (e.favorite) AllThisIcons.StarFilled else AllThisIcons.Star, if (e.favorite) "Quitar de favoritos" else "Añadir a favoritos",
                tint = if (e.favorite) AllThisColors.Yellow else AllThisColors.InkMuted, onClick = onStar)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CodeDialog(v: CodeView, entry: QrEntry?, vm: ToolsViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val secret = QrParse.hasSecret(v.raw)
    var reveal by remember { mutableStateOf(false) }
    var confirmOpen by remember { mutableStateOf(false) }
    var showQr by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val result = v.fresh ?: QrResult(v.raw, v.kind, v.format)
    val (icon, bg, fg) = kindStyle(v.kind)

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { IconBadge(icon, bg, fg) },
        title = { Text(entry?.label?.ifBlank { null } ?: "${v.format} · ${v.kind.label}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (v.kind == QrKind.WIFI || v.kind == QrKind.CONTACT || v.kind == QrKind.EVENT)
                    Text(QrParse.preview(v.raw, v.kind, reveal), style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                if (!secret || reveal) SelectionContainer {
                    Text(v.raw, style = MaterialTheme.typography.bodyMedium, maxLines = 12, overflow = TextOverflow.Ellipsis, color = AllThisColors.InkSoft)
                }
                if (result.safeUrl == null && v.raw.contains(":") && v.kind != QrKind.TEXT)
                    Text("AllThis no ejecuta acciones de códigos: puedes copiar, compartir o guardar el contenido.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                if (result.isInsecureHttp) Text("Este enlace no usa conexión segura (https).", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (secret) {
                        Pill(if (reveal) "Ocultar contraseña" else "Ver contraseña", Modifier.pressable { reveal = !reveal }, icon = if (reveal) AllThisIcons.VisibilityOff else AllThisIcons.Visibility)
                        Pill("Copiar contraseña", Modifier.pressable {
                            QrParse.wifi(v.raw)?.let { ToolActions.copy(context, "Contraseña Wi-Fi", it.password, sensitive = true) }
                            vm.message.value = "Contraseña copiada"
                        }, icon = AllThisIcons.Key)
                    } else {
                        Pill("Copiar", Modifier.pressable { ToolActions.copy(context, "Código", v.raw); vm.message.value = "Copiado" }, icon = AllThisIcons.Copy)
                        Pill("Compartir", Modifier.pressable { ToolActions.shareText(context, v.raw) }, icon = AllThisIcons.Share)
                    }
                    result.safeUrl?.let { Pill("Abrir enlace", Modifier.pressable { confirmOpen = true }, icon = AllThisIcons.OpenExternal) }
                    if (QrEncoder.encode(v.raw) != null && v.kind != QrKind.PRODUCT) Pill("Ver como QR", Modifier.pressable { showQr = true }, icon = AllThisIcons.QrCreate)
                    if (v.fresh != null && !secret) Pill(if (result.safeUrl != null) "Guardar en Archivos" else "Guardar en la bandeja", Modifier.pressable { vm.keepInApp(result); onDismiss() }, icon = AllThisIcons.Inbox)
                }
                if (entry != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    IconAction(if (entry.favorite) AllThisIcons.StarFilled else AllThisIcons.Star, if (entry.favorite) "Quitar de favoritos" else "Añadir a favoritos",
                        tint = if (entry.favorite) AllThisColors.Yellow else AllThisColors.InkMuted) { vm.setFavorite(entry.id, !entry.favorite) }
                    IconAction(AllThisIcons.Edit, "Poner nombre") { renaming = true }
                    IconAction(AllThisIcons.Delete, "Borrar del historial") { confirmDelete = true }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Cerrar") } },
    )
    if (confirmOpen) result.safeUrl?.let { url ->
        AlertDialog(
            onDismissRequest = { confirmOpen = false },
            title = { Text("¿Abrir este enlace?") },
            text = { Text(url, fontWeight = FontWeight.Medium) },
            confirmButton = { TextButton({ if (!ToolActions.openUrl(context, url)) vm.message.value = "No hay ninguna app para abrir enlaces"; confirmOpen = false }) { Text("Abrir") } },
            dismissButton = { TextButton({ confirmOpen = false }) { Text("Cancelar") } },
        )
    }
    if (showQr) QrEncoder.encode(v.raw)?.let { m ->
        AlertDialog(
            onDismissRequest = { showQr = false },
            title = { Text(entry?.label?.ifBlank { null } ?: v.kind.label) },
            text = { QrImage(m, Modifier.fillMaxWidth(), "Código QR de ${v.kind.label}") },
            confirmButton = { TextButton({ showQr = false }) { Text("Cerrar") } },
            dismissButton = { TextButton({ ToolActions.shareQrImage(context, v.raw, "Compartir código QR") }) { Text("Compartir imagen") } },
        )
    }
    if (renaming && entry != null) {
        var name by remember { mutableStateOf(entry.label) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Nombre del código") },
            text = { AllThisTextField(name, { name = it.take(60) }, "Por ejemplo: Wi-Fi de casa") },
            confirmButton = { TextButton({ vm.rename(entry.id, name); renaming = false }) { Text("Guardar") } },
            dismissButton = { TextButton({ renaming = false }) { Text("Cancelar") } },
        )
    }
    if (confirmDelete && entry != null) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("¿Borrar este código del historial?") },
        confirmButton = { TextButton({ vm.deleteCode(entry.id); confirmDelete = false; onDismiss() }) { Text("Borrar", color = AllThisColors.Danger) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancelar") } },
    )
}

