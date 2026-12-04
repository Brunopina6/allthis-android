package com.allthis.feature.health

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.data.model.HealthRecord
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.organize.HealthRecordKind

@Composable
internal fun RecordsTab(vm: HealthViewModel) {
    val records by vm.records.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<HealthRecord?>(null) }
    val list = records.orEmpty().sortedWith(compareByDescending<HealthRecord> { it.date }.thenByDescending { it.updatedAt })

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (records != null && list.isEmpty()) item {
            EmptyState(AllThisIcons.History, "Historial vacío", "Guarda informes, análisis, vacunas, alergias o diagnósticos para tenerlos a mano.")
        }
        items(list, key = { it.id }) { r -> RecordCard(r) { editing = r } }
        item { AddButton("Añadir al historial") { editing = HealthRecord(title = "") } }
    }

    editing?.let { r -> RecordEditor(r, onDismiss = { editing = null }, onSave = { vm.saveRecord(it); editing = null }, onDelete = { vm.deleteRecord(r.id); editing = null }) }
}

@Composable
private fun RecordCard(r: HealthRecord, onClick: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().semantics { contentDescription = "${r.kind.label}: ${r.title}" }, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(AllThisIcons.History, AllThisColors.PeachContainer, AllThisColors.Peach)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(r.kind.label, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                Text(r.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                Text(listOfNotNull(r.date?.let { dateText(it) } ?: "Sin fecha", if (r.isDemo) "Ejemplo" else null).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
        }
    }
}

@Composable
private fun RecordEditor(initial: HealthRecord, onDismiss: () -> Unit, onSave: (HealthRecord) -> Unit, onDelete: () -> Unit) {
    var kind by remember { mutableStateOf(initial.kind) }
    var title by remember { mutableStateOf(initial.title) }
    var date by remember { mutableStateOf(initial.date) }
    var note by remember { mutableStateOf(initial.note) }
    val isNew = initial.id == 0L

    EditorDialog(
        title = if (isNew) "Nuevo registro" else "Editar registro",
        canSave = title.isNotBlank(),
        onSave = { onSave(initial.copy(kind = kind, title = title.trim(), date = date, note = note.trim())) },
        onDismiss = onDismiss,
        deleteQuestion = "¿Eliminar este registro?",
        onDelete = if (isNew) null else onDelete,
    ) {
        FieldLabel("Tipo")
        ChoiceChips(HealthRecordKind.entries, kind, { it.label }, { kind = it })
        AllThisTextField(title, { title = it }, "Título", isError = title.isBlank(), supporting = if (title.isBlank()) "Obligatorio" else null)
        OptionalDate("Fecha", date, { date = it })
        AllThisTextField(note, { note = it }, "Nota", singleLine = false, minLines = 3)
    }
}
