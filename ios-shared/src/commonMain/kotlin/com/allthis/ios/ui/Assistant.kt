package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Capture
import com.allthis.ios.data.CaptureType
import com.allthis.ios.data.Daily
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.Format
import com.allthis.ios.data.Organized
import com.allthis.ios.data.Store
import com.allthis.ios.data.Time
import com.allthis.feature.dashboard.nodeStyle
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus

/**
 * Asistente del iPhone, sin modelo de IA (el iPhone 13 no tiene Apple Intelligence): organiza un texto en tareas, notas y enlaces
 * con reglas, busca en tus datos y resume el día. Nada sale del teléfono y siempre se confirma antes de guardar.
 */
@Composable
fun AssistantScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var tab by remember { mutableStateOf("Organizar") }
    var text by remember { mutableStateOf("") }
    val items = remember { mutableStateListOf<Organized>() }
    val keep = remember { mutableStateListOf<Boolean>() }
    var question by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Asistente", onBack, icon = nodeStyle("ai.assistant").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { ChoiceChips(listOf("Organizar", "Preguntar", "Mi día", "Mi servidor"), tab, { it }, { tab = it; msg = null }) }
            when (tab) {
                "Organizar" -> {
                    item {
                        AllThisTextField(text, { text = it; items.clear(); keep.clear(); msg = null }, "Escribe o pega lo que tienes en la cabeza",
                            Modifier.fillMaxWidth().testTag("texto-organizar"), singleLine = false, minLines = 4,
                            supporting = "Una cosa por línea. Entiende «mañana», «el lunes», «12/05», «a las 18»…")
                    }
                    item {
                        PrimaryButton("Organizar", {
                            items.clear(); keep.clear()
                            val now = Time.local(Store.now())
                            Capture.organize(text, now).forEach { items += it; keep += true }
                            if (items.isEmpty()) msg = "Escribe algo primero."
                        }, Modifier.fillMaxWidth().testTag("organizar"))
                    }
                    itemsIndexed(items) { i, it ->
                        AllThisCard(Modifier.fillMaxWidth().testTag("organizado-$i")) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(keep.getOrElse(i) { true }, { v -> if (i < keep.size) keep[i] = v })
                                Column(Modifier.weight(1f)) {
                                    Text(it.title, color = AllThisColors.Ink)
                                    Text(listOfNotNull(it.type.label, it.due?.let { d -> Format.date(d.toString()) }, it.time?.let { t -> "${t.hour}:${t.minute.toString().padStart(2, '0')}" }, it.url).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                                }
                            }
                        }
                    }
                    if (items.isNotEmpty()) item {
                        PrimaryButton("Guardar lo marcado", {
                            var n = 0
                            items.forEachIndexed { i, it ->
                                if (!keep.getOrElse(i) { true }) return@forEachIndexed
                                when (it.type) {
                                    CaptureType.TASK -> store.addTask(it.title, it.due?.toString())
                                    CaptureType.NOTE -> store.saveNote(null, it.title.take(60), it.source)
                                    CaptureType.LINK -> store.saveNote(null, it.title.take(60), it.url ?: it.source)
                                }
                                n++
                            }
                            items.clear(); keep.clear(); text = ""
                            msg = if (n == 0) "No había nada marcado." else "Guardado: $n en Tareas y Notas."
                        }, Modifier.fillMaxWidth().testTag("guardar-organizado"))
                    }
                }
                "Preguntar" -> {
                    item {
                        AllThisTextField(question, { question = it }, "¿Qué buscas? (p. ej. «seguro del coche», «Ana»)", Modifier.fillMaxWidth().testTag("pregunta"), leading = AllThisIcons.Search)
                    }
                    val hits = DataSearch.search(data, question)
                    if (question.isNotBlank() && hits.isEmpty()) item { Text("No he encontrado nada relacionado en tus datos.", color = AllThisColors.InkSoft) }
                    items(hits) { h ->
                        AllThisCard(Modifier.fillMaxWidth()) {
                            Text(h.title, color = AllThisColors.Ink)
                            Text(listOf(h.section, h.detail).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                    }
                }
                "Mi día" -> {
                    val s = com.allthis.ios.data.DaySummary.of(data)
                    listOf(Triple("Hoy", s.today, s.todayLines), Triple("Mañana", s.tomorrow, s.tomorrowLines)).forEach { (name, day, lines) ->
                        item {
                            AllThisCard(Modifier.fillMaxWidth().testTag("dia-$name")) {
                                Text("$name · ${Format.longDate(day)}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                                if (lines.isEmpty()) Text("Nada pendiente.", color = AllThisColors.InkSoft) else lines.forEach { Text("• $it", color = AllThisColors.Ink) }
                            }
                        }
                    }
                    item {
                        AllThisCard(Modifier.fillMaxWidth().testTag("gastos-mes")) {
                            Text("Este mes", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                            Text("Gastos: ${Format.money(s.monthSpent)} (${s.monthCount} movimientos)", color = AllThisColors.Ink, modifier = Modifier.testTag("gastos-total"))
                            Text("Ingresos: ${Format.money(s.monthIncome)}", color = AllThisColors.InkSoft)
                        }
                    }
                    item { SubtleButton("Compartir resumen", { com.allthis.ios.data.BackupFiles.shareText(s.text()) }, Modifier.testTag("compartir-resumen"), icon = AllThisIcons.Share) }
                }
                else -> item { AiServerPanel(data, store) }
            }
            msg?.let { m -> item { Text(m, color = AllThisColors.Ink, modifier = Modifier.testTag("mensaje-asistente")) } }
            item {
                Text(
                    "Sin modelo de IA: el iPhone 13 no tiene Apple Intelligence y AllThis no envía tus datos fuera (salvo a tu propio servidor, si lo configuras en «Mi servidor» y lo envías tú). Organiza con reglas, busca en lo que tienes guardado y siempre te deja revisar antes de guardar.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                )
            }
        }
    }
}
