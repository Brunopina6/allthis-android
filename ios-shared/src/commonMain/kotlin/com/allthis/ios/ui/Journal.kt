package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Format
import com.allthis.ios.data.Rec
import com.allthis.ios.data.isoDate
import kotlinx.datetime.LocalDate

/** Diario: «un día como hoy» (hace 1, 2 y 5 años) y línea temporal por meses. */
internal object JournalView {
    const val KIND = "journal"

    /** Entradas de este mismo día hace [years] años (el 29-feb se recuerda el 28-feb en años no bisiestos). */
    fun onThisDay(entries: List<Rec>, today: LocalDate, years: Int): List<Rec> = entries.filter { e ->
        val d = isoDate(e.date) ?: return@filter false
        d.year == today.year - years && d.month == today.month &&
            (d.day == today.day || (d.day == 29 && today.day == 28 && d.month.ordinal == 1 && !leap(today.year)))
    }

    private fun leap(y: Int) = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0

    /** Entradas de la más nueva a la más antigua, agrupadas por mes («Diciembre 2026»). Las que no tienen fecha, al final. */
    fun timeline(entries: List<Rec>): List<Pair<String, List<Rec>>> {
        val dated = entries.filter { isoDate(it.date) != null }.sortedByDescending { it.date }
        val groups = dated.groupBy { it.date!!.take(7) }.map { (ym, l) -> Format.month(ym.take(4).toInt(), ym.substring(5, 7).toInt()) to l }
        val undated = entries.filter { isoDate(it.date) == null }
        return if (undated.isEmpty()) groups else groups + ("Sin fecha" to undated)
    }
}

@Composable
internal fun JournalScreen(data: AppData, go: (Screen) -> Unit, back: () -> Unit) {
    val today = Format.today()
    val entries = data.records.filter { it.kind == JournalView.KIND }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Diario y recuerdos", back, icon = AllThisIcons.Journal) {
            IconButton({ go(Screen.RecordEdit(JournalView.KIND, null)) }) { Icon(AllThisIcons.Add, "Escribir entrada", tint = AllThisColors.SageDark) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "hoy") {
                AllThisCard(Modifier.fillMaxWidth().testTag("un-dia-como-hoy")) {
                    Text("Un día como hoy", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                    listOf(1, 2, 5).forEach { y ->
                        val found = JournalView.onThisDay(entries, today, y)
                        val label = "Hace $y año${if (y == 1) "" else "s"}"
                        Text(if (found.isEmpty()) "$label: no escribiste nada." else "$label: " + found.joinToString("; ") { it.title },
                            style = MaterialTheme.typography.bodyMedium, color = if (found.isEmpty()) AllThisColors.InkMuted else AllThisColors.Ink,
                            modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            item(key = "acciones") {
                Column {
                    PrimaryButton("Escribir entrada de hoy", { go(Screen.RecordEdit(JournalView.KIND, null)) }, Modifier.fillMaxWidth().testTag("escribir-diario"), icon = AllThisIcons.Edit)
                    SubtleButton("Ver como lista y buscar ›", { go(Screen.Records("mind.journal")) })
                }
            }
            if (entries.isEmpty()) item(key = "vacio") { EmptyState(AllThisIcons.Journal, "Diario vacío", "Escribe qué pasó hoy; dentro de un año te lo recordará.") }
            JournalView.timeline(entries).forEach { (month, list) ->
                item(key = "m-$month") { Text(month, style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp)) }
                items(list, key = { it.id }) { e ->
                    AllThisCard(Modifier.fillMaxWidth(), onClick = { go(Screen.RecordEdit(e.kind, e.id)) }, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(listOfNotNull(isoDate(e.date)?.let(Format::longDate), e.status.ifBlank { null }).joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
                        Text(e.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                        if (e.note.isNotBlank()) Text(e.note, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        // Etiquetas, como en Android.
                        if (e.tags.isNotEmpty()) Text(e.tags.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.labelMedium, color = AllThisColors.SageDeep)
                    }
                }
            }
        }
    }
}
