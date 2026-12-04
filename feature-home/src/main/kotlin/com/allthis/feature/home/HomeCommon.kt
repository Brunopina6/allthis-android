package com.allthis.feature.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.finance.Money
import com.allthis.core.organize.DeadlineState
import java.time.LocalDate

internal fun dateText(d: LocalDate) = "${d.dayOfMonth}/${d.monthValue}/${d.year}"

/** Importe en euros escrito a mano → céntimos. Vacío o no válido → null. */
internal fun euros(s: String): Long? = if (s.isBlank()) null else Money.parse(s)?.takeIf { it >= 0 }

/** Céntimos → texto editable («12,50»). */
internal fun eurosInput(cents: Long?): String = cents?.let { "${it / 100},${(it % 100).toString().padStart(2, '0')}" } ?: ""

/** Colores pastel por estado del plazo: fondo y texto. */
internal fun deadlineColors(s: DeadlineState): Pair<Color, Color> = when (s) {
    DeadlineState.OK -> AllThisColors.SageContainer to AllThisColors.SageDeep
    DeadlineState.SOON -> AllThisColors.PeachContainer to AllThisColors.Peach
    DeadlineState.LAST_DAYS -> AllThisColors.PinkContainer to AllThisColors.Pink
    DeadlineState.EXPIRED -> AllThisColors.SurfaceSubtle to AllThisColors.InkMuted
}

@Composable
internal fun OptionalDate(label: String, value: LocalDate?, today: LocalDate, onChange: (LocalDate?) -> Unit) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
        Spacer(Modifier.size(4.dp))
        if (value == null) SubtleButton("Añadir fecha", { onChange(today) }, icon = AllThisIcons.CalendarToday)
        else Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { DateTimeRow(value, null, { onChange(it) }, null) }
            SubtleButton("Quitar", { onChange(null) }, color = AllThisColors.InkSoft)
        }
    }
}

@Composable
internal fun ConfirmDelete(title: String, text: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton({ onDismiss(); onConfirm() }) { Text("Eliminar", color = AllThisColors.Danger) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
}
