@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.allthis.feature.inbox

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.common.text.CaptureType
import com.allthis.core.data.model.Document
import com.allthis.core.data.model.InboxItem
import com.allthis.core.data.model.InboxKind
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.FileTypeBadge
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.formatBytes
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val es = Locale.forLanguageTag("es-ES")
private val whenFmt = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", es)
private val createdFmt = DateTimeFormatter.ofPattern("d MMM · HH:mm", es)

data class InboxActions(
    val onBack: () -> Unit,
    val openTask: (Long) -> Unit,
    val openNote: (Long) -> Unit,
    val openDocument: (Long) -> Unit,
)

@Composable
fun InboxScreen(actions: InboxActions, vm: InboxViewModel = viewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val draft by vm.draft.collectAsStateWithLifecycle()
    val split by vm.split.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableStateOf(InboxTab.PENDING) }
    var converting by remember { mutableStateOf<Pair<InboxItem, CaptureType>?>(null) }
    var deleting by remember { mutableStateOf<InboxItem?>(null) }

    LaunchedEffect(message) { message?.let { snack.showSnackbar(it); vm.consumeMessage() } }

    Box(Modifier.fillMaxSize().background(AllThisColors.Background)) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { ScreenTopBar("Mi mente", actions.onBack, icon = AllThisIcons.Mind) }
            item { BrainDumpCard(draft, split, vm::setDraft, vm::setSplit, vm::appendDictation, vm.previewCount()) { vm.saveDraft(it) } }
            item {
                ChoiceChips(InboxTab.entries, tab, { t -> if (t == InboxTab.PENDING && ui.pendingCount > 0) "${t.label} (${ui.pendingCount})" else t.label }, { tab = it })
            }
            if (tab == InboxTab.PENDING && ui.pendingFiles.isNotEmpty()) {
                item { Text("Archivos recibidos", style = MaterialTheme.typography.titleMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp)) }
                items(ui.pendingFiles, key = { "d${it.id}" }) { d -> PendingFileCard(d, { actions.openDocument(d.id) }, { vm.fileOrganized(d) }) }
                item { Spacer(Modifier.height(2.dp)) }
            }
            val list = ui.of(tab)
            if (ui.loaded && list.isEmpty() && !(tab == InboxTab.PENDING && ui.pendingFiles.isNotEmpty())) {
                item {
                    EmptyState(
                        AllThisIcons.Inbox,
                        when (tab) { InboxTab.PENDING -> "Tu mente está despejada"; InboxTab.ARCHIVED -> "Nada archivado"; InboxTab.ORGANIZED -> "Aún no has organizado nada" },
                        when (tab) {
                            InboxTab.PENDING -> "Escribe o dicta arriba todo lo que tengas en la cabeza. También puedes compartir aquí archivos y enlaces desde otras apps."
                            InboxTab.ARCHIVED -> "Lo que archives se guarda aquí; nunca se borra solo."
                            InboxTab.ORGANIZED -> "Cuando conviertas un asunto en tarea, nota o enlace aparecerá aquí."
                        },
                        Modifier.padding(top = 24.dp),
                    )
                }
            }
            items(list, key = { it.id }) { item ->
                InboxItemCard(
                    item = item, suggestion = remember(item.text) { vm.suggest(item) },
                    onConvert = { converting = item to it },
                    onLink = { url -> vm.toLink(item, url) },
                    onArchive = { vm.archive(item) }, onRestore = { vm.restore(item) }, onDelete = { deleting = item },
                    onOpen = {
                        when (item.organizedType) {
                            "TASK" -> actions.openTask(item.organizedId ?: 0)
                            "NOTE" -> item.organizedId?.let(actions.openNote)
                            "DOCUMENT" -> item.organizedId?.let(actions.openDocument)
                        }
                    },
                )
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    converting?.let { (item, type) ->
        ConvertSheet(item, type, vm.suggest(item), onDismiss = { converting = null }) { title, due, hasTime, notify ->
            if (type == CaptureType.TASK) vm.toTask(item, title, due, hasTime, notify) else vm.toNote(item, title)
            converting = null
        }
    }
    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("¿Eliminar este asunto?") },
            text = { Text("Se borrará de forma definitiva. Si solo quieres quitarlo de la vista, archívalo.") },
            confirmButton = { TextButton({ vm.delete(item); deleting = null }) { Text("Eliminar", color = AllThisColors.Danger) } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun BrainDumpCard(
    draft: String, split: Boolean, onDraft: (String) -> Unit, onSplit: (Boolean) -> Unit,
    onDictation: (String) -> Unit, count: Int, onSave: (InboxKind) -> Unit,
) {
    val context = LocalContext.current
    var dictated by remember { mutableStateOf(false) }
    val speechAvailable = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(context.packageManager) != null
    }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { onDictation(it); dictated = true }
    }
    AllThisCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(AllThisIcons.Mind, AllThisColors.LavenderContainer, AllThisColors.Lavender, size = 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Vaciar mi mente", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
                Text("Escribe sin pensar; luego lo organizas", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            if (speechAvailable) {
                Box(
                    Modifier.size(46.dp).clip(CircleShape).background(AllThisColors.SageContainer).pressable {
                        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
                            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Dime lo que tienes en la cabeza")
                        try { speech.launch(i) } catch (_: ActivityNotFoundException) {}
                    },
                    contentAlignment = Alignment.Center,
                ) { Icon(AllThisIcons.Mic, "Dictar", tint = AllThisColors.SageDark) }
            }
        }
        Spacer(Modifier.height(12.dp))
        AllThisTextField(draft, onDraft, "¿Qué tienes en la cabeza?", singleLine = false, minLines = 3,
            placeholder = "comprar pan\nllamar al dentista mañana a las 10\nidea para el viaje…")
        SwitchRow("Separar en asuntos", split, onSplit, subtitle = "Cada línea o viñeta será un elemento distinto")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (count) { 0 -> "Nada que guardar todavía"; 1 -> "Se guardará 1 asunto"; else -> "Se guardarán $count asuntos" },
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f),
            )
            PrimaryButton("Guardar", { onSave(if (dictated) InboxKind.VOICE else InboxKind.TEXT); dictated = false }, enabled = count > 0, icon = AllThisIcons.Check)
        }
    }
}

@Composable
private fun InboxItemCard(
    item: InboxItem, suggestion: com.allthis.core.common.text.CaptureSuggestion,
    onConvert: (CaptureType) -> Unit, onLink: (String) -> Unit, onArchive: () -> Unit, onRestore: () -> Unit,
    onDelete: () -> Unit, onOpen: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val created = Instant.ofEpochMilli(item.createdAt).atZone(ZoneId.systemDefault())
    AllThisCard(contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(if (item.kind == InboxKind.VOICE) AllThisIcons.Mic else if (item.kind == InboxKind.LINK) AllThisIcons.Link else AllThisIcons.Mind, null,
                tint = AllThisColors.Lavender, modifier = Modifier.padding(top = 2.dp).size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(item.text, style = MaterialTheme.typography.bodyLarge, maxLines = 6, overflow = TextOverflow.Ellipsis)
                Text(createdFmt.format(created), style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
            }
            Box {
                Icon(AllThisIcons.More, "Más opciones", tint = AllThisColors.InkSoft, modifier = Modifier.size(36.dp).clip(CircleShape).pressable { menu = true }.padding(6.dp))
                DropdownMenu(menu, { menu = false }) {
                    if (item.status == com.allthis.core.data.model.InboxStatus.PENDING) DropdownMenuItem({ Text("Archivar") }, { menu = false; onArchive() }, leadingIcon = { Icon(AllThisIcons.Archive, null) })
                    else DropdownMenuItem({ Text("Volver a pendientes") }, { menu = false; onRestore() }, leadingIcon = { Icon(AllThisIcons.Unarchive, null) })
                    DropdownMenuItem({ Text("Eliminar", color = AllThisColors.Danger) }, { menu = false; onDelete() }, leadingIcon = { Icon(AllThisIcons.Delete, null, tint = AllThisColors.Danger) })
                }
            }
        }
        when (item.status) {
            com.allthis.core.data.model.InboxStatus.ORGANIZED -> {
                Spacer(Modifier.height(10.dp))
                Pill(
                    when (item.organizedType) { "TASK" -> "Ahora es una tarea"; "NOTE" -> "Ahora es una nota"; else -> "Guardado en Archivos" },
                    Modifier.pressable(onClick = onOpen), AllThisColors.SageContainer, AllThisColors.SageDeep, AllThisIcons.Arrow,
                )
            }
            else -> {
                Spacer(Modifier.height(10.dp))
                val hint = when (suggestion.type) {
                    CaptureType.TASK -> "Sugerencia: tarea" + (suggestion.due?.let { " · " + whenFmt.format(it) } ?: "")
                    CaptureType.NOTE -> "Sugerencia: nota"
                    CaptureType.LINK -> "Sugerencia: guardar enlace"
                }
                Text(hint, style = MaterialTheme.typography.labelMedium, color = AllThisColors.SageDark)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionChip("Tarea", AllThisIcons.Reminders, suggestion.type == CaptureType.TASK) { onConvert(CaptureType.TASK) }
                    ActionChip("Nota", AllThisIcons.Note, suggestion.type == CaptureType.NOTE) { onConvert(CaptureType.NOTE) }
                    suggestion.url?.let { url -> ActionChip("Enlace", AllThisIcons.Link, true) { onLink(url) } }
                    if (item.status == com.allthis.core.data.model.InboxStatus.PENDING) ActionChip("Archivar", AllThisIcons.Archive, false, onArchive)
                }
            }
        }
    }
}

@Composable
private fun ActionChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, highlighted: Boolean, onClick: () -> Unit) {
    Pill(label, Modifier.pressable(onClick = onClick),
        if (highlighted) AllThisColors.SageContainer else AllThisColors.SurfaceSubtle,
        if (highlighted) AllThisColors.SageDeep else AllThisColors.InkSoft, icon)
}

@Composable
private fun PendingFileCard(doc: Document, onOpen: () -> Unit, onDone: () -> Unit) {
    AllThisCard(contentPadding = PaddingValues(14.dp), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FileTypeBadge(doc.file?.mimeType, doc.linkUrl != null)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(doc.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(doc.category.label, doc.file?.let { formatBytes(it.sizeBytes) }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            SubtleButton("Listo", onDone, icon = AllThisIcons.Check)
        }
    }
}

@Composable
private fun ConvertSheet(
    item: InboxItem, type: CaptureType, suggestion: com.allthis.core.common.text.CaptureSuggestion,
    onDismiss: () -> Unit, onSave: (String, LocalDateTime?, Boolean, Boolean) -> Unit,
) {
    var title by remember { mutableStateOf(item.text.lineSequence().first().take(120)) }
    var withDate by remember { mutableStateOf(suggestion.due != null) }
    var date by remember { mutableStateOf(suggestion.due?.toLocalDate() ?: LocalDate.now().plusDays(1)) }
    var time by remember { mutableStateOf(suggestion.due?.toLocalTime() ?: LocalTime.of(9, 0)) }
    var hasTime by remember { mutableStateOf(suggestion.hasTime || suggestion.due != null) }
    var notify by remember { mutableStateOf(suggestion.due != null) }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = AllThisColors.Background) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (type == CaptureType.TASK) "Convertir en tarea" else "Convertir en nota", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
            AllThisTextField(title, { title = it }, "Título")
            if (type == CaptureType.TASK) {
                SwitchRow("Con fecha", withDate, { withDate = it })
                if (withDate) {
                    DateTimeRow(date, if (hasTime) time else null, { date = it }, if (hasTime) ({ t: LocalTime -> time = t }) else null)
                    SwitchRow("Hora concreta", hasTime, { hasTime = it })
                    SwitchRow("Avisarme", notify, { notify = it }, subtitle = "Notificación a la hora indicada")
                }
            } else {
                Text("El texto completo se guardará como cuerpo de la nota.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            PrimaryButton("Guardar", {
                val due = if (type == CaptureType.TASK && withDate) date.atTime(if (hasTime) time else LocalTime.of(9, 0)) else null
                onSave(title, due, hasTime && withDate, notify && withDate)
            }, Modifier.fillMaxWidth(), enabled = title.isNotBlank() || type == CaptureType.NOTE)
        }
    }
}
