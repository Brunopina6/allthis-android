package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.HabitWeek
import com.allthis.ios.data.Rec
import kotlinx.datetime.LocalDate

// Mejoras de la agenda (9-dic): piezas de pantalla nuevas (la semana de los hábitos).

private val weekInitials = listOf("L", "M", "X", "J", "V", "S", "D")

/**
 * Los últimos 7 días de un hábito, como en Android: tocar un día lo marca o lo desmarca (para apuntar el día que se olvidó).
 * Cada día dice a VoiceOver su fecha y si está hecho.
 */
@Composable
internal fun HabitWeekStrip(r: Rec, today: LocalDate, onToggle: (LocalDate) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp).testTag("semana-habito-${r.id}"), horizontalArrangement = Arrangement.SpaceBetween) {
        HabitWeek.days(today).forEach { d ->
            val on = d.toString() in r.history
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(weekInitials[d.dayOfWeek.ordinal], style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkSoft)
                Box(
                    Modifier.padding(top = 4.dp).size(36.dp).clip(CircleShape)
                        .background(if (on) AllThisColors.Sage else AllThisColors.SurfaceSubtle)
                        .then(if (d == today) Modifier.border(2.dp, AllThisColors.SageDark, CircleShape) else Modifier)
                        .pressable { onToggle(d) }
                        .semantics { role = Role.Button; contentDescription = HabitWeek.label(d, today, on) }
                        .testTag("habito-${r.id}-$d"),
                    contentAlignment = Alignment.Center,
                ) {
                    if (on) Icon(AllThisIcons.Check, null, tint = AllThisColors.OnAccent, modifier = Modifier.size(18.dp))
                    else Text(d.day.toString(), style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
                }
            }
        }
    }
}
