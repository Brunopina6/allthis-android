@file:OptIn(ExperimentalLayoutApi::class)

package com.allthis.feature.documents

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil3.compose.AsyncImage
import com.allthis.core.data.model.Document
import com.allthis.core.data.model.DocumentCategory
import com.allthis.core.data.model.OcrState
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.formatBytes
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import java.time.LocalDate

@Composable
fun DocumentDetailScreen(id: Long, onBack: () -> Unit) {
    val vm: DocumentDetailViewModel = viewModel(key = "doc$id", factory = viewModelFactory { initializer { DocumentDetailViewModel(id) } })
    val doc by vm.doc.collectAsStateWithLifecycle()
    val unlocked by com.allthis.core.security.UnlockSession.unlocked.collectAsStateWithLifecycle()
    val current = doc
    // Un documento de la bóveda no se muestra (ni su título) sin autenticar.
    if (current != null && current.vault && com.allthis.core.security.UnlockSession.VAULT !in unlocked) {
        VaultGate(onBack) {}
        return
    }
    LaunchedEffect(current?.file?.id, current?.vault) { current?.let(vm::preparePlain) }
    val plain by vm.plain.collectAsStateWithLifecycle()
    var confirmVault by remember { mutableStateOf(false) }
    val message by vm.message.collectAsStateWithLifecycle()
    val deleted by vm.deleted.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var confirmUrl by remember { mutableStateOf(false) }

    LaunchedEffect(message) { message?.let { snack.showSnackbar(it); vm.consumeMessage() } }
    LaunchedEffect(deleted) { if (deleted) onBack() }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(doc?.file?.mimeType ?: "application/octet-stream")) { uri ->
        if (uri != null) vm.exportTo(context.contentResolver.openOutputStream(uri))
    }

    Box(Modifier.fillMaxSize().background(AllThisColors.Background)) {
        val d = doc
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                ScreenTopBar(d?.title ?: "", onBack) {
                    if (d != null) {
                        Icon(if (d.favorite) AllThisIcons.StarFilled else AllThisIcons.Star, "Favorito", tint = if (d.favorite) AllThisColors.Yellow else AllThisColors.InkSoft,
                            modifier = Modifier.size(44.dp).clip(CircleShape).pressable { vm.setFavorite(!d.favorite) }.padding(10.dp))
                        Icon(AllThisIcons.Edit, "Editar", tint = AllThisColors.InkSoft, modifier = Modifier.size(44.dp).clip(CircleShape).pressable { editing = !editing }.padding(10.dp))
                    }
                }
            }
            if (d == null) return@LazyColumn
            if (d.inInbox) item {
                AllThisCard(contentPadding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(AllThisIcons.Inbox, null, tint = AllThisColors.Lavender)
                        Spacer(Modifier.width(10.dp))
                        Text("Está en tu bandeja. Revisa el nombre y la categoría y márcalo como organizado.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        SubtleButton("Listo", vm::markOrganized, icon = AllThisIcons.Check)
                    }
                }
            }
            item { Preview(d, plain, onOpenUrl = { confirmUrl = true }) }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Compartir", Modifier.pressable { FileActions.share(context, d, plain) }, AllThisColors.SageContainer, AllThisColors.SageDeep, AllThisIcons.Share)
                    plain?.let { f ->
                        Pill("Abrir con…", Modifier.pressable { FileActions.openWith(context, d, f) }, AllThisColors.SageContainer, AllThisColors.SageDeep, AllThisIcons.OpenExternal)
                        Pill("Exportar", Modifier.pressable { exporter.launch(d.file!!.originalName) }, AllThisColors.SageContainer, AllThisColors.SageDeep, AllThisIcons.Export)
                    }
                    if (d.linkUrl != null) Pill("Abrir enlace", Modifier.pressable { confirmUrl = true }, AllThisColors.SageContainer, AllThisColors.SageDeep, AllThisIcons.OpenExternal)
                    if (d.vault) Pill("Sacar de la bóveda", Modifier.pressable { vm.removeFromVault() }, AllThisColors.LavenderContainer, AllThisColors.Lavender, AllThisIcons.LockOpen)
                    else Pill("Mover a la bóveda", Modifier.pressable { confirmVault = true }, AllThisColors.LavenderContainer, AllThisColors.Lavender, AllThisIcons.Vault)
                }
            }
            if (d.vault) item {
                AllThisCard(contentPadding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(AllThisIcons.Vault, null, tint = AllThisColors.Lavender)
                        Spacer(Modifier.width(10.dp))
                        Text("En la bóveda: cifrado en el teléfono y oculto del buscador. Al compartirlo, la otra app recibe una copia legible.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                }
            }
            item { if (editing) EditForm(d, vm) { editing = false } else InfoCard(d) }
            item { ExpiryCard(d, vm) }
            if (d.file != null) item { OcrCard(d, vm) }
            item {
                TextButton({ confirmDelete = true }) {
                    Icon(AllThisIcons.Delete, null, tint = AllThisColors.Danger); Spacer(Modifier.width(6.dp)); Text("Eliminar documento", color = AllThisColors.Danger)
                }
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    if (confirmVault) {
        val secure = remember { com.allthis.core.security.DeviceAuth.availability(context) != com.allthis.core.security.AuthAvailability.NOT_SECURE }
        AlertDialog(
            onDismissRequest = { confirmVault = false },
            icon = { Icon(AllThisIcons.Vault, null, tint = AllThisColors.Lavender) },
            title = { Text("¿Mover a la bóveda?") },
            text = {
                Text(
                    if (secure) "El archivo, la descripción y el texto leído se cifrarán con una clave de este teléfono. Dejará de aparecer en Archivos y en el buscador, y para verlo se pedirá tu huella o bloqueo de pantalla. Las copias de seguridad lo incluyen protegido por tu contraseña de recuperación."
                    else "Para usar la bóveda el teléfono necesita un PIN, patrón, contraseña o huella. Configúralo en los ajustes de seguridad de Android.",
                )
            },
            confirmButton = {
                if (secure) TextButton({
                    confirmVault = false
                    com.allthis.core.security.UnlockSession.unlock(com.allthis.core.security.UnlockSession.VAULT)
                    vm.moveToVault()
                }) { Text("Mover y cifrar") }
            },
            dismissButton = { TextButton({ confirmVault = false }) { Text(if (secure) "Cancelar" else "Entendido") } },
        )
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("¿Eliminar «${doc?.title}»?") },
        text = { Text("Se borrará de AllThis junto con su copia del archivo (si ningún otro documento la usa) y su aviso de caducidad. No se puede deshacer.") },
        confirmButton = { TextButton({ confirmDelete = false; vm.delete() }) { Text("Eliminar", color = AllThisColors.Danger) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancelar") } },
    )
    if (confirmUrl) doc?.linkUrl?.let { url ->
        AlertDialog(
            onDismissRequest = { confirmUrl = false },
            title = { Text("¿Abrir este enlace?") },
            text = { Text(url, fontWeight = FontWeight.Medium) },
            confirmButton = { TextButton({ FileActions.openUrl(context, url); confirmUrl = false }) { Text("Abrir") } },
            dismissButton = { TextButton({ confirmUrl = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun Preview(d: Document, file: java.io.File?, onOpenUrl: () -> Unit) {
    val f = d.file
    when {
        f != null && file != null && f.isImage -> AsyncImage(file, d.title, Modifier.fillMaxWidth().heightIn(max = 520.dp).clip(RoundedCornerShape(18.dp)), contentScale = ContentScale.Fit)
        f != null && file != null && f.isPdf -> PdfPreview(file, Modifier.fillMaxWidth())
        d.linkUrl != null -> AllThisCard(onClick = onOpenUrl) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DocumentThumb(d)
                Spacer(Modifier.width(12.dp))
                Text(d.linkUrl.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Blue, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        f != null -> AllThisCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DocumentThumb(d)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(f.originalName, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("Sin vista previa. Usa «Abrir con…».", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
        }
    }
}

@Composable
private fun InfoCard(d: Document) {
    AllThisCard {
        Text(d.title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill(d.category.label, container = AllThisColors.SageContainer, content = AllThisColors.SageDeep)
            d.tags.forEach { Pill("#$it") }
        }
        if (d.description.isNotBlank()) { Spacer(Modifier.height(8.dp)); Text(d.description, style = MaterialTheme.typography.bodyMedium) }
        d.file?.let { Spacer(Modifier.height(8.dp)); Text("${it.originalName} · ${formatBytes(it.sizeBytes)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
    }
}

@Composable
private fun EditForm(d: Document, vm: DocumentDetailViewModel, onDone: () -> Unit) {
    var title by remember(d.id) { mutableStateOf(d.title) }
    var desc by remember(d.id) { mutableStateOf(d.description) }
    var tags by remember(d.id) { mutableStateOf(d.tags.joinToString(", ")) }
    var cat by remember(d.id) { mutableStateOf(d.category) }
    FormSection("Editar") {
        AllThisTextField(title, { title = it }, "Nombre")
        Spacer(Modifier.height(8.dp))
        AllThisTextField(desc, { desc = it }, "Descripción", singleLine = false)
        Spacer(Modifier.height(8.dp))
        AllThisTextField(tags, { tags = it }, "Etiquetas separadas por comas", leading = AllThisIcons.Label)
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            DocumentCategory.entries.forEach { c ->
                val sel = c == cat
                Pill(c.label, Modifier.pressable { cat = c }, if (sel) AllThisColors.SageContainer else AllThisColors.SurfaceSubtle, if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft)
            }
        }
        Spacer(Modifier.height(12.dp))
        PrimaryButton("Guardar cambios", {
            vm.update { it.copy(title = title.trim().ifEmpty { it.title }, description = desc.trim(), category = cat, tags = tags.split(',').map { t -> t.trim() }.filter { t -> t.isNotEmpty() }) }
            onDone()
        }, Modifier.fillMaxWidth(), icon = AllThisIcons.Check)
    }
}

@Composable
private fun ExpiryCard(d: Document, vm: DocumentDetailViewModel) {
    val day = vm.expiryDay(d)
    FormSection("Caducidad y renovación") {
        SwitchRow("Tiene fecha de caducidad", day != null, { on -> vm.setExpiry(if (on) LocalDate.now().plusYears(1) else null, if (on) 30 else null) },
            subtitle = "DNI, pasaporte, seguros, garantías, ITV…")
        if (day != null) {
            DateTimeRow(day, null, { vm.setExpiry(it, d.remindDaysBefore) }, null)
            Spacer(Modifier.height(10.dp))
            Text("Avisarme antes", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(null to "Sin aviso", 7 to "1 semana", 15 to "15 días", 30 to "1 mes", 60 to "2 meses", 90 to "3 meses").forEach { (v, label) ->
                    val sel = d.remindDaysBefore == v
                    Pill(label, Modifier.pressable { vm.setExpiry(day, v) }, if (sel) AllThisColors.SageContainer else AllThisColors.SurfaceSubtle, if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft)
                }
            }
            d.expiresAt?.let { Spacer(Modifier.height(8.dp)); ExpiryPill(it) }
            if (d.reminderTaskId != null) Text("Se creó un recordatorio «Renovar: ${d.title}» en Recordatorios.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun OcrCard(d: Document, vm: DocumentDetailViewModel) {
    var expanded by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    FormSection("Texto del documento") {
        when (d.ocrState) {
            OcrState.PENDING -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = AllThisColors.Sage)
                Spacer(Modifier.width(10.dp)); Text("Leyendo el texto en tu teléfono…", style = MaterialTheme.typography.bodyMedium)
            }
            OcrState.FAILED -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("No se pudo leer el texto.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                SubtleButton("Reintentar", vm::retryOcr)
            }
            OcrState.UNSUPPORTED, OcrState.NONE -> Text("Este tipo de archivo no admite lectura de texto. Sí puedes buscarlo por su nombre, etiquetas y descripción.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            OcrState.DONE -> if (d.ocrText.isBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("No se encontró texto legible.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    SubtleButton("Reintentar", vm::retryOcr)
                }
            } else {
                SelectionContainer { Text(d.ocrText, style = MaterialTheme.typography.bodyMedium, maxLines = if (expanded) Int.MAX_VALUE else 8, overflow = TextOverflow.Ellipsis) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    if (d.ocrText.lines().size > 8 || d.ocrText.length > 400) Pill(if (expanded) "Ver menos" else "Ver todo", Modifier.pressable { expanded = !expanded })
                    Pill("Copiar texto", Modifier.pressable { clipboard.setText(AnnotatedString(d.ocrText)) }, icon = AllThisIcons.Copy)
                }
                Text("Lectura automática local: puede contener errores. El texto se usa en el buscador.", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}
