package com.allthis.feature.iptv

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.iptv.ChannelFilter
import com.allthis.core.iptv.ChannelQuery
import com.allthis.core.iptv.ChannelSort
import com.allthis.core.iptv.CheckResult
import com.allthis.core.iptv.CheckStatus
import com.allthis.core.iptv.ImportSource
import com.allthis.core.iptv.IptvChannel
import com.allthis.core.iptv.IptvEntry
import com.allthis.core.iptv.IptvNormalize
import com.allthis.core.iptv.IptvPlaylist
import com.allthis.core.iptv.UrlSecrets
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date

/** FileProvider propio (nombre distinto a los de otros módulos para no chocar al fusionar manifiestos). */
class IptvFileProvider : FileProvider()

private val M3U_TYPES = arrayOf(
    "audio/x-mpegurl", "audio/mpegurl", "application/vnd.apple.mpegurl", "application/x-mpegurl", "text/plain", "text/*", "application/octet-stream",
)

/**
 * NODE-IPT · IPTV Analyzer: importar y revisar listas M3U/M3U8 propias o autorizadas, comprobar si responden
 * (solo con permiso declarado) y exportarlas. AllThis no reproduce ni descarga emisiones.
 */
@Composable
fun IptvScreen(onBack: () -> Unit, vm: IptvViewModel = viewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val preview = s.preview
    val open = s.open
    BackHandler(enabled = preview != null || open != null) { if (preview != null) vm.cancelPreview() else vm.close() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        when {
            preview != null -> ScreenTopBar("Revisar antes de guardar", { vm.cancelPreview() }, icon = Icons.Outlined.LiveTv)
            open != null -> ScreenTopBar(open.name, { vm.close() }, icon = Icons.Outlined.LiveTv)
            else -> ScreenTopBar("IPTV Analyzer", onBack, icon = Icons.Outlined.LiveTv)
        }
        LaunchedEffect(message) { if (message != null) { kotlinx.coroutines.delay(3500); vm.message.value = null } }
        message?.let { Pill(it, Modifier.padding(horizontal = 18.dp, vertical = 6.dp), container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, icon = AllThisIcons.Info) }
        val busy = s.busy
        when {
            busy != null -> Busy(busy)
            preview != null -> PreviewPane(preview, vm)
            open != null -> PlaylistPane(open, s, vm)
            s.loading -> Busy("Cargando…")
            else -> HomePane(s, vm)
        }
    }
}

@Composable
private fun Busy(text: String) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        CircularProgressIndicator(color = AllThisColors.Sage)
        Spacer(Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
    }
}

@Composable
internal fun Note(text: String, container: Color = AllThisColors.BlueContainer, accent: Color = AllThisColors.Blue, icon: androidx.compose.ui.graphics.vector.ImageVector = AllThisIcons.Info) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(container).padding(14.dp)) {
        Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink)
    }
}

/** Enmascara los secretos carácter a carácter («•») sin mover el cursor: se puede corregir sin verlos. */
private object SecretMask : VisualTransformation {
    override fun filter(text: AnnotatedString) = TransformedText(AnnotatedString(UrlSecrets.visualMask(text.text)), OffsetMapping.Identity)
}

@Composable
private fun MaskedField(value: String, onChange: (String) -> Unit, label: String, minLines: Int = 1, singleLine: Boolean = false) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, visualTransformation = SecretMask,
        minLines = minLines, singleLine = singleLine, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(autoCorrectEnabled = false),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AllThisColors.Sage, unfocusedBorderColor = AllThisColors.Outline,
            focusedContainerColor = AllThisColors.Surface, unfocusedContainerColor = AllThisColors.Surface, cursorColor = AllThisColors.SageDark,
        ),
    )
}

private fun date(ms: Long) = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))

// ------------------------------------------------------------------ Inicio
@Composable
private fun HomePane(s: IptvUiState, vm: IptvViewModel) {
    var pasting by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<PlaylistSummary?>(null) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::importUri) }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(vm::importImage) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Note("Para analizar listas propias, públicas autorizadas o de tu proveedor con acceso legítimo. AllThis no reproduce ni descarga emisiones, no prueba usuarios ni contraseñas y no elude restricciones.")
        }
        item {
            FormSection("Importar una lista") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ImportRow(Icons.Outlined.ContentPaste, "Pegar texto", "Una lista M3U o un texto con enlaces") { pasting = true }
                    ImportRow(AllThisIcons.FolderOpen, "Abrir archivo M3U/M3U8", "Con el selector de archivos del sistema") { pickFile.launch(M3U_TYPES) }
                    ImportRow(Icons.Outlined.PhotoCamera, "Foto o captura", "Lee el texto en el móvil (OCR local, sin Internet)") {
                        pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                }
            }
        }
        s.loadError?.let { err -> item { Note(err, AllThisColors.PinkContainer, AllThisColors.Danger, AllThisIcons.Warning) } }
        if (s.playlists.isEmpty() && s.loadError == null) {
            item { EmptyState(Icons.Outlined.LiveTv, "Sin listas", "Importa una lista para revisarla. Las credenciales se guardan cifradas y nunca se muestran.") }
        } else if (s.playlists.isNotEmpty()) {
            item { Text("MIS LISTAS", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted, modifier = Modifier.padding(start = 4.dp, top = 6.dp)) }
            items(s.playlists, key = { it.id }) { p ->
                AllThisCard(Modifier.fillMaxWidth(), onClick = { vm.open(p.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${p.channels} canales · ${date(p.importedAt)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            p.lastRun?.let { r ->
                                val ok = r.counts.filterKeys { it.ok }.values.sum()
                                Text("Última comprobación: $ok de ${r.total} responden" + if (r.cancelled) " (cancelada)" else "", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            }
                        }
                        IconButton({ deleting = p }) { Icon(AllThisIcons.Delete, "Borrar la lista", tint = AllThisColors.InkSoft) }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                        if (p.withSecrets > 0) Pill("Con credenciales (cifradas)", container = AllThisColors.YellowContainer, content = AllThisColors.Ink, icon = AllThisIcons.Lock)
                        if (p.permission) Pill("Comprobación autorizada", container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, icon = AllThisIcons.Check)
                    }
                }
            }
        }
        item { Note("Las listas se guardan cifradas solo en este teléfono y no entran en las copias de seguridad.", AllThisColors.SurfaceSubtle, AllThisColors.InkSoft, AllThisIcons.Lock) }
    }

    if (pasting) {
        var text by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pasting = false },
            title = { Text("Pegar lista o texto") },
            text = {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    MaskedField(text, { text = it.take(IptvViewModel.TEXT_EDIT_MAX) }, "#EXTM3U… o un texto con enlaces", minLines = 6)
                    Text("Las contraseñas y tokens se ocultan con «•» mientras escribes.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
                }
            },
            confirmButton = { TextButton({ pasting = false; vm.analyzeText(text, ImportSource.PASTE) }, enabled = text.isNotBlank()) { Text("Analizar") } },
            dismissButton = { TextButton({ pasting = false }) { Text("Cancelar") } },
        )
    }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("¿Borrar «${p.name}»?") },
            text = { Text("Se borran la lista, sus favoritos y su historial de este teléfono. No se puede deshacer.") },
            confirmButton = { TextButton({ vm.delete(p.id); deleting = null }) { Text("Borrar", color = AllThisColors.Danger) } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun ImportRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).pressable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = AllThisColors.SageDark, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
    }
}

// ------------------------------------------------------------------ Vista previa
@Composable
private fun PreviewPane(p: PreviewState, vm: IptvViewModel) {
    var text by remember(p.result) { mutableStateOf(p.text ?: "") }
    var editing by remember { mutableStateOf<Int?>(null) }
    val r = p.result
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            FormSection("Resumen") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AllThisTextField(p.name, vm::setPreviewName, "Nombre de la lista")
                    Text(
                        buildString {
                            append("${p.entries.size} entradas · ${p.source.label}")
                            append(if (r.wasM3u) " · lista M3U" else " · enlaces sacados de un texto")
                            if (r.duplicatesMerged > 0) append(" · ${r.duplicatesMerged} duplicadas fusionadas (se conservan sus nombres y logotipos)")
                            if (r.epgUrls.isNotEmpty()) append(" · guía EPG indicada")
                        },
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                    )
                    if (r.withSecrets > 0) Note("${r.withSecrets} entradas llevan usuario, contraseña o token. Se guardan cifrados y en pantalla se ven como «•••».", AllThisColors.YellowContainer, AllThisColors.Ink, AllThisIcons.Lock)
                    if (r.corrected) Note("Se han corregido errores típicos del OCR en los enlaces (espacios, «hxxp»…). Revísalos.")
                    r.limit?.let { Note(it.label, AllThisColors.PeachContainer, AllThisColors.Peach, AllThisIcons.Warning) }
                    if (r.truncated && r.limit == null) Note("El archivo parece cortado al final: falta la dirección de la última entrada.", AllThisColors.PeachContainer, AllThisColors.Peach, AllThisIcons.Warning)
                    if (r.invalidCount > 0) Note(
                        "${r.invalidCount} líneas no se han podido leer:\n" + r.invalid.take(5).joinToString("\n") { "· línea ${it.line}: ${it.reason}" } + if (r.invalidCount > 5) "\n…" else "",
                        AllThisColors.PeachContainer, AllThisColors.Peach, AllThisIcons.Warning,
                    )
                    if (r.notCheckable > 0) Note("${r.notCheckable} entradas usan un esquema que no se puede comprobar (rtmp, udp…). Se guardan igual.")
                }
            }
        }
        if (p.text != null) item {
            FormSection("Texto (puedes corregirlo)") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MaskedField(text, { text = it.take(IptvViewModel.TEXT_EDIT_MAX) }, "Lista o texto", minLines = 4)
                    Row { SubtleButton("Volver a analizar", { vm.analyzeText(text, p.source) }, icon = AllThisIcons.Refresh) }
                }
            }
        }
        item { Text("ENTRADAS (toca una para corregirla)", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted, modifier = Modifier.padding(start = 4.dp, top = 4.dp)) }
        if (p.entries.isEmpty()) item { EmptyState(Icons.Outlined.LiveTv, "Nada que guardar", "No se ha encontrado ninguna dirección http o https.") }
        itemsIndexed(p.entries, key = { i, _ -> i }) { i, e ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(AllThisColors.Surface).pressable { editing = i }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(e.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text((e.group ?: IptvNormalize.NO_GROUP) + " · " + e.maskedUrl, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton({ vm.removePreviewEntry(i) }) { Icon(AllThisIcons.Close, "Quitar de la lista", tint = AllThisColors.InkSoft) }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                PrimaryButton("Guardar la lista", vm::savePreview, Modifier.fillMaxWidth(), enabled = p.entries.isNotEmpty(), icon = AllThisIcons.Check)
                SubtleButton("Descartar", vm::cancelPreview)
            }
        }
    }
    editing?.let { i ->
        val e = p.entries.getOrNull(i) ?: return@let
        EditEntryDialog(e, onDismiss = { editing = null }) { name, group, url -> vm.editPreviewEntry(i, name, group, url); editing = null }
    }
}

@Composable
private fun EditEntryDialog(e: IptvEntry, onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    var name by remember { mutableStateOf(e.name) }
    var group by remember { mutableStateOf(e.group ?: "") }
    var url by remember { mutableStateOf(e.url) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Corregir entrada") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(name, { name = it.take(120) }, "Nombre")
                AllThisTextField(group, { group = it.take(80) }, "Categoría")
                MaskedField(url, { url = it.replace("\n", "").take(4096) }, "Dirección (los secretos se ven como •)", minLines = 2)
            }
        },
        confirmButton = { TextButton({ onSave(name, group, url) }) { Text("Aplicar") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
}

// ------------------------------------------------------------------ Lista guardada
private fun statusColors(st: CheckStatus?): Pair<Color, Color> = when (st) {
    null -> AllThisColors.SurfaceSubtle to AllThisColors.InkSoft
    CheckStatus.VALID_FORMAT -> AllThisColors.SageContainer to AllThisColors.SageDeep
    CheckStatus.ACCESSIBLE -> AllThisColors.TealContainer to AllThisColors.Ink
    CheckStatus.TIMEOUT, CheckStatus.NETWORK, CheckStatus.DNS -> AllThisColors.YellowContainer to AllThisColors.Ink
    else -> AllThisColors.PinkContainer to AllThisColors.Ink
}

private enum class StatusFilter(val label: String, val status: CheckStatus?, val unchecked: Boolean = false) {
    ALL("Todos", null), OK("Con cabecera M3U/HLS", CheckStatus.VALID_FORMAT), ACCESSIBLE("Accesibles", CheckStatus.ACCESSIBLE),
    HTTP("Error HTTP", CheckStatus.HTTP_ERROR), TIMEOUT("Tiempo agotado", CheckStatus.TIMEOUT), UNCHECKED("Sin comprobar", null, true),
}

@Composable
private fun PlaylistPane(p: IptvPlaylist, s: IptvUiState, vm: IptvViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(ChannelSort.NAME) }
    var statusFilter by rememberSaveable { mutableStateOf(StatusFilter.ALL) }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var favorites by rememberSaveable { mutableStateOf(false) }
    var details by remember { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var confirmPermission by remember { mutableStateOf(false) }
    var showGroups by remember { mutableStateOf(false) }
    val filter = ChannelFilter(query, group, statusFilter.status, favorites, statusFilter.unchecked)
    val visible = remember(p.channels, filter, sort) { ChannelQuery.apply(p.channels, filter, sort) }
    val groups = remember(p.channels) { ChannelQuery.groups(p.channels) }
    val summary = remember(p.channels) { ChannelQuery.summary(p.channels) }
    val progress = s.progress

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("${p.channels.size} canales · ${groups.size} categorías · importada ${date(p.importedAt)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                if (summary.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                    summary.entries.sortedBy { it.key.ordinal }.forEach { (st, n) -> val (c, t) = statusColors(st); Pill("${st.label}: $n", container = c, content = t) }
                }
                SwitchRow("Tengo permiso para comprobar esta lista", p.permissionConfirmed, { v -> if (v) confirmPermission = true else vm.setPermission(false) },
                    subtitle = "Es mía, es pública y autorizada o mi proveedor me da acceso legítimo")
                if (p.permissionConfirmed) SwitchRow("Es un equipo de mi red", p.localNetwork, vm::setLocalNetwork,
                    subtitle = "Permite direcciones privadas (192.168…, 10…) y este móvil. Desactivado, se bloquean.")
                if (s.offline) Note("Sin conexión: conéctate a una red para comprobar la lista.", AllThisColors.YellowContainer, AllThisColors.Ink, Icons.Outlined.WifiOff)
                if (progress != null) {
                    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(progress = { if (progress.total == 0) 0f else progress.done.toFloat() / progress.total }, modifier = Modifier.fillMaxWidth(), color = AllThisColors.Sage)
                        Text("Comprobando ${progress.done} de ${progress.total} (máximo 4 a la vez)", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        SubtleButton("Cancelar", vm::cancelCheck, icon = AllThisIcons.Close)
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        PrimaryButton(if (visible.size > IptvViewModel.MAX_PER_RUN) "Comprobar ${IptvViewModel.MAX_PER_RUN}" else "Comprobar ${visible.size}", { vm.startCheck(visible) },
                            Modifier.weight(1f), enabled = p.permissionConfirmed && visible.isNotEmpty(), icon = AllThisIcons.Refresh)
                    }
                    Row {
                        SubtleButton("Exportar M3U", { exporting = true }, icon = AllThisIcons.Share)
                    }
                }
                Text("Comprobar solo dice si el servidor responde y si la cabecera es de una lista M3U/HLS; no garantiza que se pueda ver.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 4.dp))
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(query, { query = it.take(60) }, "Buscar por nombre o categoría", leading = AllThisIcons.Search)
                ChoiceChips(StatusFilter.entries.toList(), statusFilter, { it.label }, { statusFilter = it })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Pill(if (favorites) "Solo favoritos" else "Todos los canales", Modifier.pressable { favorites = !favorites },
                        container = if (favorites) AllThisColors.YellowContainer else AllThisColors.SurfaceSubtle, icon = if (favorites) AllThisIcons.StarFilled else AllThisIcons.Star)
                    Spacer(Modifier.width(8.dp))
                    Pill(group ?: "Todas las categorías", Modifier.pressable { showGroups = true }, icon = AllThisIcons.Files)
                }
                Text("ORDENAR POR", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
                ChoiceChips(ChannelSort.entries.toList(), sort, { it.label }, { sort = it })
                Text("${visible.size} de ${p.channels.size}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
        }
        if (visible.isEmpty()) item { EmptyState(AllThisIcons.Search, "Sin resultados", "Cambia el filtro o la búsqueda.") }
        items(visible, key = { it.id }) { c -> ChannelRow(c, onClick = { details = c.id }, onStar = { vm.toggleFavorite(c.id) }) }
        if (p.runs.isNotEmpty()) {
            item { Text("HISTORIAL DE COMPROBACIONES", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted, modifier = Modifier.padding(start = 4.dp, top = 10.dp)) }
            items(p.runs.reversed()) { r ->
                val ok = r.counts.filterKeys { it.ok }.values.sum()
                Text("${date(r.at)} · $ok de ${r.total} responden" + if (r.cancelled) " · cancelada" else "", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(start = 4.dp))
            }
        }
    }

    if (confirmPermission) AlertDialog(
        onDismissRequest = { confirmPermission = false },
        title = { Text("¿Tienes permiso?") },
        text = { Text("Confirma que esta lista es tuya, es pública y autorizada o que tu proveedor te da acceso legítimo. AllThis solo pedirá a cada servidor la cabecera o el primer kilobyte, como mucho 4 a la vez, y nunca probará otros usuarios ni contraseñas. Las direcciones http viajan sin cifrar: quien controle la red podría ver la dirección y los datos de acceso que lleve.") },
        confirmButton = { TextButton({ vm.setPermission(true); confirmPermission = false }) { Text("Tengo permiso") } },
        dismissButton = { TextButton({ confirmPermission = false }) { Text("Cancelar") } },
    )
    if (showGroups) AlertDialog(
        onDismissRequest = { showGroups = false },
        title = { Text("Categoría") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                item { TextButton({ group = null; showGroups = false }) { Text("Todas las categorías") } }
                items(groups) { (g, n) -> TextButton({ group = g; showGroups = false }) { Text("$g ($n)") } }
            }
        },
        confirmButton = { TextButton({ showGroups = false }) { Text("Cerrar") } },
    )
    details?.let { id ->
        val c = p.channels.firstOrNull { it.id == id } ?: return@let
        ChannelDialog(c, { details = null }, { vm.toggleFavorite(c.id) })
    }
    if (exporting) {
        var withCreds by remember { mutableStateOf(false) }
        fun go(open: Boolean) {
            exporting = false
            scope.launch {
                val f = vm.exportFile(withCreds) ?: run { vm.message.value = "No se pudo crear el archivo"; return@launch }
                shareM3u(context, f, open)
            }
        }
        AlertDialog(
            onDismissRequest = { exporting = false },
            title = { Text("Exportar a M3U") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SwitchRow("Incluir credenciales", withCreds, { withCreds = it }, subtitle = "Desactivado: sin usuario, contraseña ni tokens")
                    if (withCreds) Note("Cualquiera que reciba el archivo podrá usar tu cuenta. Compártelo solo contigo o con un reproductor de confianza.", AllThisColors.PinkContainer, AllThisColors.Danger, AllThisIcons.Warning)
                    else if (p.withSecrets > 0) Note("Las ${p.withSecrets} entradas con credenciales se exportan con «usuario/clave» en su lugar: no funcionarán hasta que pongas tus datos.", AllThisColors.YellowContainer, AllThisColors.Ink, AllThisIcons.Info)
                }
            },
            confirmButton = { TextButton({ go(open = true) }) { Text("Abrir en un reproductor") } },
            dismissButton = { TextButton({ go(open = false) }) { Text("Compartir") } },
        )
    }
}

@Composable
private fun ChannelRow(c: IptvChannel, onClick: () -> Unit, onStar: () -> Unit) {
    val last = c.last
    val (bg, fg) = statusColors(last?.status)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AllThisColors.Surface).pressable(onClick = onClick).padding(start = 12.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(c.entry.name, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(c.groupLabel + " · " + c.entry.maskedUrl, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.padding(top = 4.dp)) { Pill(last?.summary ?: "Sin comprobar", container = bg, content = fg) }
        }
        IconButton(onStar) { Icon(if (c.favorite) AllThisIcons.StarFilled else AllThisIcons.Star, if (c.favorite) "Quitar de favoritos" else "Añadir a favoritos", tint = if (c.favorite) AllThisColors.Yellow else AllThisColors.InkSoft) }
    }
}

@Composable
private fun ChannelDialog(c: IptvChannel, onDismiss: () -> Unit, onStar: () -> Unit) {
    val e = c.entry
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(e.name) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Line("Categoría", c.groupLabel)
                Line("Dirección", e.maskedUrl)
                if (e.hasSecrets) Text("Lleva credenciales: se guardan cifradas y no se muestran.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                e.tvgId?.let { Line("tvg-id", it) }
                e.tvgName?.let { Line("tvg-name", it) }
                e.logo?.let { Line("Logotipo", UrlSecrets.mask(it)) }
                if (e.altNames.isNotEmpty()) Line("Otros nombres", e.altNames.joinToString(", "))
                if (e.altLogos.isNotEmpty()) Line("Otros logotipos", e.altLogos.size.toString())
                if (e.line > 0) Line("Línea del archivo", e.line.toString())
                Text("HISTORIAL", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
                if (c.history.isEmpty()) Text("Aún no se ha comprobado.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                c.history.reversed().forEach { r: CheckResult ->
                    Text("${date(r.checkedAt)} · ${r.summary}" + (if (r.detail.isNotEmpty()) " · ${r.detail}" else "") + (if (r.redirects > 0) " · ${r.redirects} redirecciones" else ""),
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink)
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Cerrar") } },
        dismissButton = { TextButton({ onStar() }) { Text(if (c.favorite) "Quitar de favoritos" else "Añadir a favoritos") } },
    )
}

@Composable
private fun Line(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
        Text(value, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink)
    }
}

/** Comparte el M3U (o lo abre en un reproductor compatible) con permiso temporal de lectura. */
private fun shareM3u(context: Context, f: File, open: Boolean) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".iptv", f)
    val type = "audio/x-mpegurl"
    val intent = if (open) Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
    else Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, f.nameWithoutExtension)
    intent.clipData = ClipData.newRawUri(f.name, uri)
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(Intent.createChooser(intent, if (open) "Abrir con" else "Compartir lista").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        android.widget.Toast.makeText(context, "No hay ninguna app compatible instalada", android.widget.Toast.LENGTH_SHORT).show()
    }
}
