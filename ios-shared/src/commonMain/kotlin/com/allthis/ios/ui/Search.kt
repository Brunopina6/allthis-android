package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Store
import com.allthis.ios.data.clearSearchHistory
import com.allthis.ios.data.rememberSearch
import com.allthis.core.designsystem.component.SubtleButton
import androidx.compose.foundation.clickable
import com.allthis.core.designsystem.theme.ThemeState
import androidx.compose.foundation.layout.FlowRow

/** Lo último buscado: al volver de un resultado sigue ahí (el Inicio lo vacía al abrir el buscador). */
object SearchMemory {
    var query by mutableStateOf("")
    var group by mutableStateOf("Todo")
    fun clear() { query = ""; group = "Todo" }
}

/** Qué pantalla abre cada resultado. */
internal fun searchTarget(h: DataSearch.Hit): Screen? = when (h.kind) {
    DataSearch.Target.NOTE -> Screen.NoteEdit(h.id)
    // 9-dic: se abre la tarea o la cuenta atrás encontrada (antes, solo la lista, y había que buscarla otra vez).
    DataSearch.Target.TASK -> if (h.id.isNotBlank()) Screen.TaskEdit(h.id) else Screen.Tasks
    DataSearch.Target.EVENT -> if (h.id.isNotBlank()) Screen.CountdownEdit(h.id) else Screen.Countdown
    DataSearch.Target.MOVEMENT -> Screen.Finance
    DataSearch.Target.SHOP -> Screen.Shopping
    DataSearch.Target.REC -> Screen.RecordEdit(h.recKind, h.id)
    DataSearch.Target.QR -> Screen.QrRead
    DataSearch.Target.FILE -> if (h.recKind == FileKind.VOICE) Screen.Recorder else Screen.Scanner
    DataSearch.Target.DOC -> Screen.Documents(h.id)
    else -> null
}

/**
 * Buscador universal: notas, tareas, eventos, movimientos, registros, compra, QR, archivos y documentos (también su texto OCR).
 * Sin tildes ni mayúsculas, con meses y fechas y perdonando alguna letra. La bóveda no entra.
 */
@Composable
fun SearchScreen(data: AppData, go: (Screen) -> Unit, onBack: () -> Unit, store: Store? = null, locked: Set<String> = emptySet()) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (SearchMemory.query.isEmpty()) runCatching { focus.requestFocus() } }
    val q = SearchMemory.query
    val group = SearchMemory.group
    val hits = remember(data, q, group) { if (q.isBlank()) emptyList() else DataSearch.search(data, q, max = 100, group = group.takeIf { it != "Todo" }, requireAll = true) }
    // Como Android: sin resultados exactos pero con uno tolerante a erratas, se propone la búsqueda corregida.
    val suggestion = remember(data, q, group) { if (q.isBlank()) null else DataSearch.didYouMean(data, q, group.takeIf { it != "Todo" }) }
    val completions = remember(data, q, group) { DataSearch.suggestions(data, q, group = group.takeIf { it != "Todo" }) }
    var lockMsg by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Buscar", onBack, icon = AllThisIcons.Search)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                AllThisTextField(q, { SearchMemory.query = it }, "Buscar en AllThis", Modifier.fillMaxWidth().focusRequester(focus).testTag("buscar-todo"),
                    leading = AllThisIcons.Search, placeholder = "«nómina julio», «seguro coche», «15/7»…")
            }
            item { ChoiceChips(listOf("Todo") + DataSearch.groups, group, { it }, { SearchMemory.group = it }) }
            // Autocompletado (como Android): palabras de tus títulos que empiezan por lo último que has escrito.
            if (completions.isNotEmpty()) item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("sugerencias")) {
                    completions.forEach { s ->
                        Pill(s, Modifier.clickable(onClickLabel = "Buscar «$s»") { SearchMemory.query = "$s " }.testTag("sugerencia"), icon = AllThisIcons.Search)
                    }
                }
            }
            // Como Android: si hay secciones protegidas y cerradas no se buscan en ellas (sin decir si habría resultados); se pueden abrir aquí.
            if (locked.isNotEmpty()) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("buscar-protegidas"), onClick = {
                    Biometrics.authenticate("Buscar también en las secciones protegidas") { ok ->
                        if (ok) { locked.forEach(NodeLock::unlock); lockMsg = null } else lockMsg = "No se han abierto."
                    }
                }) {
                    Text("Hay secciones protegidas", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    Text(lockMsg ?: "No se busca en ellas hasta que las abras. Toca para usar Face ID o el código.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
            if (q.isBlank()) {
                // Búsquedas recientes (solo en este iPhone), como Android; se borran aquí mismo.
                val history = store?.let { data.searchHistory }.orEmpty()
                if (history.isNotEmpty()) item {
                    AllThisCard(Modifier.fillMaxWidth().testTag("busquedas-recientes")) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Búsquedas recientes", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkMuted, modifier = Modifier.weight(1f))
                            SubtleButton("Borrar", { store?.clearSearchHistory() }, Modifier.testTag("borrar-historial"))
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            history.forEach { h -> Pill(h, Modifier.clickable { SearchMemory.query = h }.testTag("reciente"), icon = AllThisIcons.History) }
                        }
                    }
                }
                item {
                    EmptyState(AllThisIcons.Search, "Busca en todo", "Notas, tareas, eventos, finanzas, fichas, compra, QR, archivos y documentos (también el texto leído con OCR). La bóveda no sale aquí. Para buscar por voz, usa el micrófono del teclado.")
                }
            } else {
                if (suggestion != null) item {
                    Text("Quizá quisiste decir: $suggestion", style = MaterialTheme.typography.bodyMedium, color = ThemeState.current.accent,
                        modifier = Modifier.clickable { SearchMemory.query = suggestion }.testTag("quisiste-decir"))
                }
                if (hits.isEmpty()) item {
                    Text("Sin resultados para «$q»${if (group != "Todo") " en $group" else ""}.", color = AllThisColors.InkSoft, modifier = Modifier.testTag("sin-resultados"))
                } else item { Text("${hits.size} resultado${if (hits.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.testTag("num-resultados")) }
            }
            itemsIndexed(hits, key = { i, h -> h.kind + h.id + i }) { _, h ->
                AllThisCard(Modifier.fillMaxWidth().testTag("resultado"), onClick = { store?.rememberSearch(q); searchTarget(h)?.let(go) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(h.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (h.detail.isNotBlank()) Text(h.detail, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                        Pill(h.section, container = AllThisColors.SurfaceSubtle, content = AllThisColors.InkSoft, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}
