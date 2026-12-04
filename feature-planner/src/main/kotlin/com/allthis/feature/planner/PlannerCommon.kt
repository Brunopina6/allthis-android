package com.allthis.feature.planner

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.organize.DeadlineState
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

internal fun dayMonth(d: LocalDate) = "${d.dayOfMonth}/${d.monthValue}"
internal fun dateText(d: LocalDate) = "${d.dayOfMonth}/${d.monthValue}/${d.year}"
internal fun timeText(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)

/** Colores pastel por estado del plazo. */
internal fun deadlineColors(state: DeadlineState): Pair<Color, Color> = when (state) {
    DeadlineState.OK -> AllThisColors.SageContainer to AllThisColors.SageDeep
    DeadlineState.SOON -> AllThisColors.YellowContainer to AllThisColors.Yellow
    DeadlineState.LAST_DAYS -> AllThisColors.PinkContainer to AllThisColors.Pink
    DeadlineState.EXPIRED -> AllThisColors.SurfaceSubtle to AllThisColors.InkSoft
}

@Composable
internal fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp))
}

@Composable
internal fun IconAction(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).semantics { role = Role.Button }.pressable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, description, tint = AllThisColors.InkMuted, modifier = Modifier.size(20.dp))
    }
}

/** Mensaje breve que desaparece solo. */
@Composable
internal fun MessagePill(message: MutableStateFlow<String?>, text: String?) {
    LaunchedEffect(text) { if (text != null) { kotlinx.coroutines.delay(3500); message.value = null } }
    text?.let { Pill(it, Modifier.padding(horizontal = 18.dp, vertical = 6.dp), container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, icon = AllThisIcons.Info) }
}

@Composable
internal fun NoteCard(text: String) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AllThisColors.BlueContainer).padding(14.dp)) {
        Icon(AllThisIcons.Info, null, tint = AllThisColors.Blue, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink)
    }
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

/** Selector de fecha suelto (p. ej. «lo hice otro día»). No deja elegir días futuros si [notAfter] no es null. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PickDateDialog(initial: LocalDate, title: String, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit, notAfter: LocalDate? = null) {
    val limit = notAfter?.plusDays(1)?.atStartOfDay()?.toInstant(ZoneOffset.UTC)?.toEpochMilli()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
        selectableDates = object : androidx.compose.material3.SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = limit == null || utcTimeMillis < limit
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton({ state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }; onDismiss() }) { Text("Aceptar") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    ) { DatePicker(state, title = { Text(title, Modifier.padding(start = 24.dp, top = 16.dp)) }) }
}

internal fun hasNotificationPermission(context: Context) =
    Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

/** Devuelve una función que pide el permiso de notificaciones si hace falta (Android 13+). */
@Composable
internal fun rememberNotificationAsk(): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    return { if (!hasNotificationPermission(context)) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
}
