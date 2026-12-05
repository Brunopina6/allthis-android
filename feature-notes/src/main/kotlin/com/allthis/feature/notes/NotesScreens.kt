@file:OptIn(ExperimentalLayoutApi::class)

package com.allthis.feature.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.common.text.TextNormalizer
import com.allthis.core.common.time.DateText
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.Note
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ColorDot
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.component.softShadow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class NotesViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    val notes = data.notes.observeNotes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun NotesListScreen(onBack: (() -> Unit)?, onOpen: (Long) -> Unit, vm: NotesViewModel = viewModel { NotesViewModel() }) {
    val notes by vm.notes.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var onlyFav by rememberSaveable { mutableStateOf(false) }
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    val folders = notes.orEmpty().map { it.folder }.filter { it.isNotBlank() }.distinct().sorted()
    val filtered = notes.orEmpty().filter {
        (!onlyFav || it.favorite) && (folder == null || it.folder == folder) &&
            (query.isBlank() || TextNormalizer.matches("${it.title} ${it.body} ${it.folder} ${it.tags.joinToString(" ")}", query))
    }
    Box(Modifier.fillMaxSize().background(AllThisColors.Background)) {
        LazyVerticalStaggeredGrid(
            StaggeredGridCells.Fixed(2), Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 140.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalItemSpacing = 12.dp,
        ) {
            item(span = StaggeredGridItemSpan.FullLine) { ScreenTopBar("Notas", onBack, icon = AllThisIcons.Notes) }
            item(span = StaggeredGridItemSpan.FullLine) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(query, { query = it }, "Buscar en notas", leading = AllThisIcons.Search)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val all = !onlyFav && folder == null
                        Pill("Todas", Modifier.pressable { onlyFav = false; folder = null }, container = if (all) AllThisColors.SageContainer else AllThisColors.Surface, content = if (all) AllThisColors.SageDeep else AllThisColors.InkSoft)
                        Pill("Favoritas", Modifier.pressable { onlyFav = !onlyFav }, container = if (onlyFav) AllThisColors.SageContainer else AllThisColors.Surface, content = if (onlyFav) AllThisColors.SageDeep else AllThisColors.InkSoft, icon = AllThisIcons.StarFilled)
                        folders.forEach { f ->
                            val sel = folder == f
                            Pill(f, Modifier.pressable { folder = if (sel) null else f }, container = if (sel) AllThisColors.SageContainer else AllThisColors.Surface, content = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft, icon = AllThisIcons.Files)
                        }
                    }
                }
            }
            if (notes != null && filtered.isEmpty()) item(span = StaggeredGridItemSpan.FullLine) {
                EmptyState(AllThisIcons.Notes, if (query.isBlank()) "Tu memoria está vacía" else "Sin coincidencias", if (query.isBlank()) "Guarda ideas, listas, enlaces o cualquier cosa que no quieras olvidar." else "Prueba con otras palabras.")
            }
            items(filtered, key = { it.id }) { n -> NoteCard(n) { onOpen(n.id) } }
        }
        Box(
            Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 110.dp).size(58.dp).softShadow(12.dp, CircleShape).clip(CircleShape)
                .background(Brush.verticalGradient(listOf(AllThisColors.Sage, AllThisColors.SageDark))).pressable { onOpen(0) },
            contentAlignment = Alignment.Center,
        ) { Icon(AllThisIcons.Add, "Nueva nota", tint = AllThisColors.OnAccent, modifier = Modifier.size(28.dp)) }
    }
}

@Composable
private fun NoteCard(n: Note, onClick: () -> Unit) {
    val pal = EventPalettes.byKey(n.colorKey)
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.fillMaxWidth().softShadow(5.dp, shape).clip(shape).background(pal.container).border(1.dp, AllThisColors.Surface.copy(alpha = 0.6f), shape).pressable(onClick = onClick).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(n.title.ifBlank { "Sin título" }, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (n.pinned) Icon(AllThisIcons.Pin, "Fijada", tint = pal.accent, modifier = Modifier.size(16.dp))
            if (n.favorite) Icon(AllThisIcons.StarFilled, "Favorita", tint = AllThisColors.Yellow, modifier = Modifier.size(16.dp))
        }
        if (n.body.isNotBlank()) { Spacer(Modifier.height(6.dp)); Text(n.body, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, maxLines = 8, overflow = TextOverflow.Ellipsis) }
        if (n.tags.isNotEmpty()) { Spacer(Modifier.height(8.dp)); Text(n.tags.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.labelMedium, color = pal.accent) }
        if (n.folder.isNotBlank()) { Spacer(Modifier.height(4.dp)); Text("▸ ${n.folder}", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkSoft, maxLines = 1) }
        Spacer(Modifier.height(6.dp))
        Text(DateText.shortDay(DateText.local(n.updatedAt).toLocalDate()), style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
    }
}

class NoteEditorViewModel(private val id: Long, private val data: AllThisData = AllThisData.get) : ViewModel() {
    val note = mutableStateOf<Note?>(if (id == 0L) Note(title = "") else null)
    init { if (id != 0L) viewModelScope.launch { note.value = data.notes.get(id) ?: Note(title = "") } }
    fun save(n: Note, done: () -> Unit) = viewModelScope.launch {
        if (n.title.isNotBlank() || n.body.isNotBlank()) data.notes.save(n)
        done()
    }
    fun delete(done: () -> Unit) = viewModelScope.launch { if (id != 0L) data.notes.delete(id); done() }
}

@Composable
fun NoteEditorScreen(id: Long, onBack: () -> Unit, vm: NoteEditorViewModel = viewModel(key = "note-$id") { NoteEditorViewModel(id) }) {
    val loaded = vm.note.value ?: run { Box(Modifier.fillMaxSize().background(AllThisColors.Background)); return }
    var title by remember(loaded) { mutableStateOf(loaded.title) }
    var body by remember(loaded) { mutableStateOf(loaded.body) }
    var tags by remember(loaded) { mutableStateOf(loaded.tags.joinToString(", ")) }
    var folder by remember(loaded) { mutableStateOf(loaded.folder) }
    var color by remember(loaded) { mutableStateOf(loaded.colorKey) }
    var pinned by remember(loaded) { mutableStateOf(loaded.pinned) }
    var fav by remember(loaded) { mutableStateOf(loaded.favorite) }
    var confirmDelete by remember { mutableStateOf(false) }
    val pal = EventPalettes.byKey(color)
    fun current() = loaded.copy(title = title.trim(), body = body, colorKey = color, pinned = pinned, favorite = fav, folder = folder.trim(), tags = tags.split(',').map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() })
    val saveAndBack: () -> Unit = { vm.save(current(), onBack) }
    androidx.activity.compose.BackHandler(onBack = saveAndBack)
    Column(Modifier.fillMaxSize().background(pal.container).statusBarsPadding().imePadding()) {
        ScreenTopBar("", saveAndBack) {
            Box(Modifier.size(44.dp).clip(CircleShape).pressable { pinned = !pinned }, contentAlignment = Alignment.Center) { Icon(AllThisIcons.Pin, "Fijar", tint = if (pinned) pal.accent else AllThisColors.InkMuted) }
            Box(Modifier.size(44.dp).clip(CircleShape).pressable { fav = !fav }, contentAlignment = Alignment.Center) { Icon(if (fav) AllThisIcons.StarFilled else AllThisIcons.Star, "Favorita", tint = if (fav) AllThisColors.Yellow else AllThisColors.InkMuted) }
            if (id != 0L) Box(Modifier.size(44.dp).clip(CircleShape).pressable { confirmDelete = true }, contentAlignment = Alignment.Center) { Icon(AllThisIcons.Delete, "Eliminar", tint = AllThisColors.Danger) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            BasicTextField(title, { title = it }, textStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold, color = AllThisColors.Ink), cursorBrush = SolidColor(pal.accent),
                decorationBox = { inner -> if (title.isEmpty()) Text("Título", style = MaterialTheme.typography.headlineMedium, color = AllThisColors.InkMuted); inner() }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            BasicTextField(body, { body = it }, textStyle = MaterialTheme.typography.bodyLarge.copy(color = AllThisColors.Ink), cursorBrush = SolidColor(pal.accent),
                decorationBox = { inner -> if (body.isEmpty()) Text("Escribe lo que no quieras olvidar…", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkMuted); inner() }, modifier = Modifier.fillMaxWidth().height(320.dp))
        }
        Column(Modifier.fillMaxWidth().background(AllThisColors.Surface.copy(alpha = 0.6f)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(folder, { folder = it }, "Carpeta", Modifier.weight(1f), placeholder = "Casa", leading = AllThisIcons.Files)
                AllThisTextField(tags, { tags = it }, "Etiquetas", Modifier.weight(1.4f), placeholder = "hogar, ideas")
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) { EventPalettes.all.forEach { p -> ColorDot(p.liquidBottom, p.key == color, { color = p.key }) } }
            SubtleButton("Guardar", saveAndBack, icon = AllThisIcons.Check)
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("¿Eliminar nota?") },
        text = { Text("Esta acción no se puede deshacer.") },
        confirmButton = { TextButton({ confirmDelete = false; vm.delete(onBack) }) { Text("Eliminar", color = AllThisColors.Danger) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancelar") } },
    )
}

