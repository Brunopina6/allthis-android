package com.allthis.feature.health

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.icon.EventIcons
import com.allthis.core.designsystem.theme.AllThisColors
import java.time.LocalDate

internal enum class HealthTab(val label: String, val icon: ImageVector) {
    MEDS("Medicación", AllThisIcons.Alarm),
    APPOINTMENTS("Citas", AllThisIcons.CalendarToday),
    RECORDS("Historial", AllThisIcons.History),
}

/** NODE-SAL · Salud personal: medicación, citas e historial. */
@Composable
fun HealthScreen(onBack: () -> Unit, openSecurity: () -> Unit, vm: HealthViewModel = viewModel { HealthViewModel() }) {
    var tab by rememberSaveable { mutableStateOf(HealthTab.MEDS) }
    val isProtected by vm.isProtected.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) { if (message != null) { kotlinx.coroutines.delay(3500); vm.message.value = null } }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        ScreenTopBar("Salud", onBack, icon = EventIcons.byKey("health"))
        Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (isProtected == false) ProtectBanner(openSecurity)
            Row(verticalAlignment = Alignment.Top) {
                Icon(AllThisIcons.Info, null, tint = AllThisColors.InkMuted, modifier = Modifier.size(16.dp).padding(top = 2.dp))
                Spacer(Modifier.width(6.dp))
                Text("AllThis solo te recuerda lo que tú apuntas: no da consejos médicos ni calcula ni cambia dosis.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
        }
        Spacer(Modifier.size(10.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HealthTab.entries.forEach { t ->
                val sel = t == tab
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(if (sel) AllThisColors.SageContainer else AllThisColors.Surface)
                        .border(1.dp, if (sel) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(50))
                        .semantics { role = Role.Tab; selected = sel }
                        .pressable { tab = t }.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(t.icon, null, tint = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(t.label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal), color = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft)
                }
            }
        }
        message?.let { Pill(it, Modifier.padding(horizontal = 18.dp, vertical = 6.dp), container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, icon = AllThisIcons.Info) }
        Box(Modifier.fillMaxSize().padding(top = 8.dp)) {
            when (tab) {
                HealthTab.MEDS -> MedicationTab(vm)
                HealthTab.APPOINTMENTS -> AppointmentsTab(vm)
                HealthTab.RECORDS -> RecordsTab(vm)
            }
        }
    }
}

/** Invitación a proteger el módulo. Solo abre Seguridad: nunca cambia el ajuste por su cuenta. */
@Composable
private fun ProtectBanner(openSecurity: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AllThisColors.LavenderContainer).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(AllThisIcons.Lock, null, tint = AllThisColors.Lavender)
            Spacer(Modifier.width(10.dp))
            Text("Tus datos de salud son privados. Puedes protegerlos con tu huella o el bloqueo del móvil.",
                style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.size(6.dp))
        SubtleButton("Proteger Salud", openSecurity, color = AllThisColors.Lavender, icon = AllThisIcons.Fingerprint)
    }
}

// ------------------------------------------------------------------------------------------ comunes

internal fun dateText(d: LocalDate) = "${d.dayOfMonth}/${d.monthValue}/${d.year}"

/** Diálogo de edición con contenido desplazable y, si ya existe, botón de eliminar (con confirmación). */
@Composable
internal fun EditorDialog(
    title: String,
    canSave: Boolean,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    deleteQuestion: String? = null,
    onDelete: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AllThisColors.Surface,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                content()
                if (onDelete != null) SubtleButton("Eliminar", { confirmDelete = true }, color = AllThisColors.Danger, icon = AllThisIcons.Delete)
            }
        },
        confirmButton = { TextButton(onSave, enabled = canSave) { Text("Guardar") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
    if (confirmDelete && onDelete != null) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        containerColor = AllThisColors.Surface,
        title = { Text(deleteQuestion ?: "¿Eliminar?") },
        text = { Text("No se puede deshacer.") },
        confirmButton = { TextButton({ confirmDelete = false; onDelete() }) { Text("Eliminar", color = AllThisColors.Danger) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancelar") } },
    )
}

@Composable
internal fun FieldLabel(text: String) = Text(text, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)

@Composable
internal fun OptionalDate(label: String, value: LocalDate?, onChange: (LocalDate?) -> Unit, addLabel: String = "Añadir fecha") {
    Column(Modifier.padding(vertical = 4.dp)) {
        FieldLabel(label)
        Spacer(Modifier.size(4.dp))
        if (value == null) SubtleButton(addLabel, { onChange(LocalDate.now()) }, icon = AllThisIcons.CalendarToday)
        else Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { DateTimeRow(value, null, { onChange(it) }, null) }
            SubtleButton("Quitar", { onChange(null) }, color = AllThisColors.InkSoft)
        }
    }
}

@Composable
internal fun AddButton(text: String, onClick: () -> Unit) = PrimaryButton(text, onClick, Modifier.fillMaxWidth(), icon = AllThisIcons.Add)
