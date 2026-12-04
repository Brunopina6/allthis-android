@file:OptIn(ExperimentalLayoutApi::class)

package com.allthis.feature.inbox

import android.net.Uri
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
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil3.compose.AsyncImage
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.DocumentCategory
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.FileTypeBadge
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.formatBytes
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import java.time.LocalDate
import java.time.LocalTime

/** Pantalla rápida de importación al compartir con AllThis desde otra app. */
@Composable
fun ImportScreen(uris: List<Uri>, sharedText: String?, subject: String?, onClose: (saved: Boolean) -> Unit) {
    val vm: ImportViewModel = viewModel(factory = viewModelFactory { initializer { ImportViewModel(uris, sharedText, subject) } })
    val f by vm.form.collectAsStateWithLifecycle()
    val events by vm.events.collectAsStateWithLifecycle()
    LaunchedEffect(f.done) { if (f.done) onClose(true) }

    Box(Modifier.fillMaxSize().background(AllThisColors.Background)) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                ScreenTopBar("Guardar en AllThis", onBack = { onClose(false) }, icon = AllThisIcons.Upload)
                Text(
                    when {
                        f.entries.size > 1 -> "${f.entries.size} archivos. Se copian a AllThis para que no se pierdan si desaparecen del origen."
                        f.entries.size == 1 -> "Se guarda una copia privada en AllThis."
                        f.url != null -> "Enlace recibido. No se abrirá hasta que tú lo decidas."
                        else -> "Texto recibido."
                    },
                    style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            items(f.entries, key = { it.key }) { e -> EntryCard(e, { vm.setTitle(e.key, it) }, { vm.remove(e.key) }) }
            if (f.text.isNotBlank() || (f.entries.isEmpty() && f.url == null)) {
                item {
                    FormSection(if (f.url != null) "Enlace y texto" else "Texto") {
                        AllThisTextField(f.text, vm::setText, if (f.entries.isEmpty() && f.url == null) "Se guardará en tu bandeja" else "Texto compartido", singleLine = false, minLines = 2)
                    }
                }
            }
            if (f.entries.isNotEmpty() || f.url != null) {
                item {
                    FormSection("Categoría") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            DocumentCategory.entries.forEach { c ->
                                val sel = c == f.category
                                Pill(c.label, Modifier.pressable { vm.setCategory(c) },
                                    if (sel) AllThisColors.SageContainer else AllThisColors.SurfaceSubtle, if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft,
                                    if (sel) AllThisIcons.Check else null)
                            }
                        }
                    }
                }
                item {
                    FormSection("Detalles") {
                        AllThisTextField(f.description, vm::setDescription, "Descripción (opcional)", singleLine = false)
                        Spacer(Modifier.height(8.dp))
                        AllThisTextField(f.tags, vm::setTags, "Etiquetas separadas por comas", leading = AllThisIcons.Label)
                        SwitchRow("Dejar en la bandeja", f.toInbox, vm::setToInbox, subtitle = if (f.toInbox) "Lo organizarás después desde «Mi mente»" else "Se guardará directamente en Archivos")
                    }
                }
                if (events.isNotEmpty()) {
                    item {
                        FormSection("Vincular a un acontecimiento") {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                val none = f.linkedEventId == null
                                Pill("Ninguno", Modifier.pressable { vm.setLinkedEvent(null) }, if (none) AllThisColors.SageContainer else AllThisColors.SurfaceSubtle, if (none) AllThisColors.SageDeep else AllThisColors.InkSoft)
                                events.take(12).forEach { ev ->
                                    val sel = f.linkedEventId == ev.id
                                    Pill(ev.title, Modifier.pressable { vm.setLinkedEvent(ev.id) }, if (sel) AllThisColors.SageContainer else AllThisColors.SurfaceSubtle, if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft)
                                }
                            }
                        }
                    }
                }
            }
            item {
                FormSection("Recordatorio") {
                    SwitchRow("Recordarme revisarlo", f.reminder != null, { on -> vm.setReminder(if (on) LocalDate.now().plusDays(1).atTime(10, 0) else null) })
                    f.reminder?.let { r ->
                        DateTimeRow(r.toLocalDate(), r.toLocalTime(), { d -> vm.setReminder(d.atTime(r.toLocalTime())) }, { t: LocalTime -> vm.setReminder(r.toLocalDate().atTime(t)) })
                    }
                }
            }
            f.error?.let { item { Text(it, color = AllThisColors.Danger, style = MaterialTheme.typography.bodyMedium) } }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(AllThisColors.Background).navigationBarsPadding().padding(16.dp)) {
            PrimaryButton(
                if (f.copying) "Copiando…" else if (f.saving) "Guardando…" else "Guardar",
                vm::save, Modifier.fillMaxWidth(), enabled = f.canSave, icon = AllThisIcons.Check,
            )
        }
    }
}

@Composable
private fun EntryCard(e: ImportEntry, onTitle: (String) -> Unit, onRemove: () -> Unit) {
    AllThisCard(contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val ready = e.state as? ImportState.Ready
            if (ready != null && ready.file.isImage) {
                AsyncImage(
                    model = AllThisData.get.files.fileOf(ready.file), contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)),
                )
            } else FileTypeBadge(e.mime, size = 52.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(e.name, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                when (val s = e.state) {
                    is ImportState.Copying -> {
                        Spacer(Modifier.height(6.dp))
                        if (s.total != null && s.total > 0) LinearProgressIndicator({ (s.copied.toFloat() / s.total).coerceIn(0f, 1f) }, Modifier.fillMaxWidth(), color = AllThisColors.Sage, trackColor = AllThisColors.SageLight)
                        else LinearProgressIndicator(Modifier.fillMaxWidth(), color = AllThisColors.Sage, trackColor = AllThisColors.SageLight)
                        Text("Copiando… ${formatBytes(s.copied)}", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
                    }
                    is ImportState.Ready -> Text(
                        formatBytes(s.file.sizeBytes) + (s.duplicateOf?.let { " · Ya lo tenías como «$it»" } ?: ""),
                        style = MaterialTheme.typography.labelMedium, color = if (s.duplicateOf != null) AllThisColors.Yellow else AllThisColors.SageDark,
                    )
                    is ImportState.Failed -> Text(s.reason, style = MaterialTheme.typography.labelMedium, color = AllThisColors.Danger)
                }
            }
            Icon(AllThisIcons.Close, "Quitar", tint = AllThisColors.InkSoft, modifier = Modifier.size(36.dp).clip(CircleShape).pressable(onClick = onRemove).padding(6.dp))
        }
        if (e.state is ImportState.Ready) {
            Spacer(Modifier.height(8.dp))
            AllThisTextField(e.title, onTitle, "Nombre")
        }
    }
}
