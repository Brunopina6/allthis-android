package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.CycleCalendar
import com.allthis.ios.data.ErrandHistory
import com.allthis.ios.data.Format
import com.allthis.ios.data.PantryEnd
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.addErrandLog
import com.allthis.ios.data.finishPantry
import com.allthis.ios.data.removeErrandLog
import com.allthis.ios.data.reopenPantry

// Tercera vuelta de la revisión de registros: calendario del ciclo, historial de las gestiones y despensa «gastado» o «tirado».

private val weekLetters = listOf("L", "M", "X", "J", "V", "S", "D")

@Composable
private fun CardTitle(t: String) = Text(t, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)

/**
 * Calendario del mes con las reglas anotadas, la próxima regla y los días fértiles ESTIMADOS, y una marca en los días con
 * relaciones o con anotaciones (como el calendario de Android). Al tocar un día se abre su anotación (o una nueva).
 */
@Composable
internal fun CycleCalendarCard(records: List<Rec>, onDay: (date: String, id: String?) -> Unit) {
    val today = Format.today()
    var ym by remember { mutableStateOf(today.year * 12 + today.month.ordinal) }
    val year = ym / 12
    val month = ym % 12 + 1
    val cells = CycleCalendar.month(records, year, month, today)
    AllThisCard(Modifier.fillMaxWidth().testTag("ciclo-calendario")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ ym-- }, Modifier.testTag("ciclo-mes-anterior")) { Icon(AllThisIcons.ChevronLeft, "Mes anterior", tint = AllThisColors.Ink) }
            Text(Format.month(year, month), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f).testTag("ciclo-mes"))
            IconButton({ ym++ }, Modifier.testTag("ciclo-mes-siguiente")) { Icon(AllThisIcons.ChevronRight, "Mes siguiente", tint = AllThisColors.Ink) }
        }
        Row(Modifier.fillMaxWidth()) { weekLetters.forEach { Text(it, Modifier.weight(1f), color = AllThisColors.InkMuted, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center) } }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                for (i in 0 until 7) {
                    val c = week.getOrNull(i)
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                        if (c != null) CycleDayCell(c, today, onDay)
                    }
                }
            }
        }
        Legend()
        Text("Toca un día para anotarlo. La regla prevista y los días fértiles son una ESTIMACIÓN con tus ciclos anteriores: pueden fallar y no sirven como método anticonceptivo.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun CycleDayCell(d: CycleCalendar.Day, today: kotlinx.datetime.LocalDate, onDay: (String, String?) -> Unit) {
    val bg = when { d.period -> AllThisColors.Pink; d.predicted -> AllThisColors.PinkContainer; d.fertile -> AllThisColors.TealContainer; else -> Color.Transparent }
    val fg = when { d.period -> AllThisColors.OnAccent; d.predicted -> AllThisColors.Pink; d.fertile -> AllThisColors.Teal; else -> AllThisColors.Ink }
    val desc = CycleCalendar.describe(d)
    Box(
        Modifier.fillMaxSize().clip(CircleShape).background(bg)
            .then(if (d.date == today) Modifier.border(2.dp, AllThisColors.SageDark, CircleShape) else if (d.predicted) Modifier.border(1.dp, AllThisColors.Pink, CircleShape) else Modifier)
            .semantics { contentDescription = desc }
            .testTag("ciclo-dia-${d.date}")
            .pressable { onDay(d.date.toString(), d.dayId) },
        contentAlignment = Alignment.Center,
    ) {
        Text(d.date.day.toString(), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (d.date == today) FontWeight.Bold else FontWeight.Normal), color = fg)
        // Marcas pequeñas: lavanda = relaciones; gris = síntomas, ánimo o nota.
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (d.sex) Box(Modifier.size(5.dp).clip(CircleShape).background(if (d.period) AllThisColors.OnAccent else AllThisColors.Lavender))
            if (d.notes) Box(Modifier.size(5.dp).clip(CircleShape).background(if (d.period) AllThisColors.OnAccent else AllThisColors.InkSoft))
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Legend() {
    @Composable fun item(color: Color, border: Color?, text: String) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(color).then(if (border != null) Modifier.border(1.dp, border, CircleShape) else Modifier))
            Spacer(Modifier.width(4.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
        }
    }
    androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item(AllThisColors.Pink, null, "Regla")
        item(AllThisColors.PinkContainer, AllThisColors.Pink, "Regla prevista")
        item(AllThisColors.TealContainer, null, "Días fértiles (estimado)")
        item(AllThisColors.Lavender, null, "Relaciones")
        item(AllThisColors.InkSoft, null, "Síntomas o notas")
    }
}

/** Historial de la gestión con fecha (como el de Android): lo más reciente arriba; se puede apuntar y quitar. */
@Composable
internal fun ErrandHistoryCard(r: Rec, store: Store) {
    val list = ErrandHistory.list(r)
    var day by remember(r.id) { mutableStateOf<String?>(Format.today().toString()) }
    var text by remember(r.id) { mutableStateOf("") }
    AllThisCard(Modifier.fillMaxWidth().testTag("gestion-historial")) {
        CardTitle("Historial")
        if (list.isEmpty()) Text("Apunta lo que vas haciendo: llamadas, papeles entregados, respuestas… Los cambios de estado se apuntan solos.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        list.forEach { (i, e) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Format.date(e.date), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.SageDeep, modifier = Modifier.width(92.dp))
                Text(e.note, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                IconButton({ store.removeErrandLog(r.id, i) }) { Icon(AllThisIcons.Close, "Quitar del historial: ${e.note}", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp)) }
            }
        }
        DateField("Día", day, { day = it })
        AllThisTextField(text, { text = it }, "Qué ha pasado", Modifier.fillMaxWidth().testTag("gestion-historial-texto"), placeholder = "Llamé y me dicen que…")
        PrimaryButton("Apuntar en el historial", {
            val d = day ?: Format.today().toString()
            store.addErrandLog(r.id, d, text); text = ""
        }, Modifier.fillMaxWidth().testTag("gestion-historial-anadir"), enabled = text.isNotBlank(), icon = AllThisIcons.Add)
    }
}

/** Despensa: «Gastado» o «Tirado» (como Android); si ya se acabó, cómo y cuándo, y volver a la despensa. */
@Composable
internal fun PantryEndCard(r: Rec, store: Store) {
    AllThisCard(Modifier.fillMaxWidth().testTag("despensa-fin")) {
        if (!r.done) {
            CardTitle("¿Se ha acabado?")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubtleButton(PantryEnd.USED, { store.finishPantry(r.id, PantryEnd.USED) }, Modifier.testTag("despensa-gastado"), icon = AllThisIcons.Check)
                SubtleButton(PantryEnd.WASTED, { store.finishPantry(r.id, PantryEnd.WASTED) }, Modifier.testTag("despensa-tirado"), icon = AllThisIcons.Close)
            }
        } else {
            Text(listOfNotNull(PantryEnd.of(r), r.doneAt?.let { "el ${Format.date(it)}" }).joinToString(" "), color = AllThisColors.Ink, modifier = Modifier.testTag("despensa-estado"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val other = if (PantryEnd.of(r) == PantryEnd.WASTED) PantryEnd.USED else PantryEnd.WASTED
                SubtleButton("Fue ${other.lowercase()}", { store.finishPantry(r.id, other) }, Modifier.testTag("despensa-cambiar"))
                SubtleButton("Volver a la despensa", { store.reopenPantry(r.id) }, Modifier.testTag("despensa-volver"))
            }
        }
    }
}
