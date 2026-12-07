package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import com.allthis.core.designsystem.component.pressable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.AppThemes
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.data.Categories
import com.allthis.ios.data.Format
import com.allthis.ios.data.Movement
import com.allthis.ios.data.Note
import com.allthis.ios.data.TaskItem

// ---------- Notas ----------

@Composable
fun NotesScreen(notes: List<Note>, onOpen: (String?) -> Unit, onPin: (String) -> Unit, onBack: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val shown = notes
        .filter { query.isBlank() || it.title.contains(query, true) || it.body.contains(query, true) }
        .sortedWith(compareByDescending<Note> { it.pinned }.thenByDescending { it.updatedAt })
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Notas", onBack, icon = AllThisIcons.Notes) {
            IconButton({ onOpen(null) }) { Icon(AllThisIcons.Add, "Nueva nota", tint = AllThisColors.SageDark) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { AllThisTextField(query, { query = it }, "Buscar en las notas", Modifier.fillMaxWidth(), leading = AllThisIcons.Search) }
            if (shown.isEmpty()) item {
                EmptyState(AllThisIcons.Notes, if (notes.isEmpty()) "Sin notas" else "Nada coincide", if (notes.isEmpty()) "Pulsa + para escribir la primera." else "Prueba con otras palabras.")
            }
            items(shown, key = { it.id }) { n ->
                AllThisCard(Modifier.fillMaxWidth(), onClick = { onOpen(n.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(n.title.ifBlank { "Sin título" }, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (n.body.isNotBlank()) Text(n.body, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton({ onPin(n.id) }) {
                            Icon(AllThisIcons.Pin, if (n.pinned) "Desfijar" else "Fijar", tint = if (n.pinned) AllThisColors.SageDark else AllThisColors.InkMuted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NoteEditScreen(note: Note?, onSave: (String, String) -> Unit, onDelete: () -> Unit, onBack: () -> Unit) {
    var title by remember { mutableStateOf(note?.title.orEmpty()) }
    var body by remember { mutableStateOf(note?.body.orEmpty()) }
    var confirmDelete by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (note == null) "Nueva nota" else "Editar nota", onBack) {
            if (note != null) IconButton({ confirmDelete = true }) { Icon(AllThisIcons.Delete, "Borrar", tint = AllThisColors.Danger) }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AllThisTextField(title, { title = it }, "Título", Modifier.fillMaxWidth())
            AllThisTextField(body, { body = it }, "Nota", Modifier.fillMaxWidth(), singleLine = false, minLines = 8)
            if (confirmDelete) AllThisCard(Modifier.fillMaxWidth()) {
                Text("¿Borrar esta nota? No se puede deshacer.", color = AllThisColors.Ink)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    SubtleButton("Cancelar", { confirmDelete = false })
                    SubtleButton("Borrar", onDelete, color = AllThisColors.Danger)
                }
            }
            PrimaryButton("Guardar", { onSave(title, body) }, Modifier.fillMaxWidth(), enabled = title.isNotBlank() || body.isNotBlank())
        }
    }
}

// ---------- Tareas ----------

@Composable
fun TasksScreen(
    tasks: List<TaskItem>,
    onAdd: (String, String?) -> Unit,
    onToggle: (String) -> Unit,
    onDelete: (String) -> Unit,
    onBack: () -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var due by remember { mutableStateOf<String?>(null) }
    val today = Format.today().toString()
    val pending = tasks.filter { !it.done }.sortedWith(compareBy<TaskItem> { it.due ?: "9999" }.thenBy { it.createdAt })
    val done = tasks.filter { it.done }.sortedByDescending { it.doneAt ?: 0 }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Tareas", onBack, icon = AllThisIcons.Reminders)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    AllThisTextField(title, { title = it }, "Nueva tarea", Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    DateField("Fecha límite", due, { due = it }, allowClear = true)
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton("Añadir", { onAdd(title, due); title = ""; due = null }, Modifier.fillMaxWidth(), enabled = title.isNotBlank(), icon = AllThisIcons.Add)
                }
            }
            if (tasks.isEmpty()) item { EmptyState(AllThisIcons.Reminders, "Sin tareas", "Escribe arriba la primera.") }
            items(pending, key = { it.id }) { t -> TaskRow(t, today, onToggle, onDelete) }
            if (done.isNotEmpty()) item { Text("Hechas (${done.size})", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp)) }
            items(done, key = { it.id }) { t -> TaskRow(t, today, onToggle, onDelete) }
        }
    }
}

@Composable
private fun TaskRow(t: TaskItem, today: String, onToggle: (String) -> Unit, onDelete: (String) -> Unit) {
    AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundCheck(t.done) { onToggle(t.id) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, style = MaterialTheme.typography.bodyLarge, color = if (t.done) AllThisColors.InkMuted else AllThisColors.Ink,
                    textDecoration = if (t.done) TextDecoration.LineThrough else null)
                if (t.due != null) {
                    val late = !t.done && t.due < today
                    Text((if (late) "Vencida · " else "") + Format.date(t.due), style = MaterialTheme.typography.bodySmall, color = if (late) AllThisColors.Danger else AllThisColors.InkSoft)
                }
            }
            IconButton({ onDelete(t.id) }) { Icon(AllThisIcons.Delete, "Borrar", tint = AllThisColors.InkMuted, modifier = Modifier.size(20.dp)) }
        }
    }
}

// ---------- Finanzas ----------

@Composable
fun FinanceScreen(
    movements: List<Movement>,
    onAdd: (Long, Boolean, String, String, String) -> Unit,
    onDelete: (String) -> Unit,
    onBack: () -> Unit,
) {
    val today = Format.today()
    var year by remember { mutableStateOf(today.year) }
    var month by remember { mutableStateOf(today.month.ordinal + 1) }
    var income by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(Categories.expense.first()) }
    var note by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(today.toString()) }
    val cents = Format.parseMoney(amount)
    val validDate = Format.parseDate(date)
    val prefix = "$year-${month.toString().padStart(2, '0')}"
    val ofMonth = movements.filter { it.date.startsWith(prefix) }.sortedWith(compareByDescending<Movement> { it.date }.thenByDescending { it.createdAt })
    val inSum = ofMonth.filter { it.income }.sumOf { it.cents }
    val outSum = ofMonth.filter { !it.income }.sumOf { it.cents }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Finanzas", onBack, icon = AllThisIcons.Finances)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SubtleButton("‹", { if (month == 1) { month = 12; year-- } else month-- })
                        Text(Format.month(year, month), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                        SubtleButton("›", { if (month == 12) { month = 1; year++ } else month++ })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Pill("Ingresos ${Format.money(inSum)}", container = AllThisColors.SageContainer, content = AllThisColors.SageDeep)
                        Pill("Gastos ${Format.money(outSum)}", container = AllThisColors.PeachContainer, content = AllThisColors.Ink)
                    }
                    Text("Balance: ${Format.money(inSum - outSum)}", style = MaterialTheme.typography.titleMedium, color = if (inSum >= outSum) AllThisColors.SageDeep else AllThisColors.Danger, modifier = Modifier.padding(top = 8.dp))
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    ChoiceChips(listOf(false, true), income, { if (it) "Ingreso" else "Gasto" }, { income = it; category = (if (it) Categories.income else Categories.expense).first() })
                    Spacer(Modifier.height(8.dp))
                    AllThisTextField(amount, { amount = it }, "Importe (€)", Modifier.fillMaxWidth(), number = true, isError = amount.isNotBlank() && cents == null,
                        supporting = if (amount.isNotBlank() && cents == null) "Escribe un importe como 12,50" else null)
                    Spacer(Modifier.height(8.dp))
                    ChoiceChips(if (income) Categories.income else Categories.expense, category, { it }, { category = it })
                    Spacer(Modifier.height(8.dp))
                    AllThisTextField(note, { note = it }, "Nota (opcional)", Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    DateField("Fecha", date, { if (it != null) date = it })
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton("Guardar", {
                        onAdd(cents!!, income, category, note, validDate!!)
                        amount = ""; note = ""
                    }, Modifier.fillMaxWidth(), enabled = cents != null && validDate != null, icon = AllThisIcons.Add)
                }
            }
            if (ofMonth.isEmpty()) item { EmptyState(AllThisIcons.Finances, "Sin movimientos este mes", "Apunta arriba un gasto o un ingreso.") }
            items(ofMonth, key = { it.id }) { m ->
                AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.category + if (m.note.isNotBlank()) " · ${m.note}" else "", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(Format.date(m.date), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                        Text((if (m.income) "+" else "−") + Format.money(m.cents), style = MaterialTheme.typography.titleMedium, color = if (m.income) AllThisColors.SageDeep else AllThisColors.Ink)
                        IconButton({ onDelete(m.id) }) { Icon(AllThisIcons.Delete, "Borrar", tint = AllThisColors.InkMuted, modifier = Modifier.size(20.dp)) }
                    }
                }
            }
        }
    }
}

// ---------- Ajustes ----------

@Composable
fun SettingsScreen(themeKey: String, onTheme: (String) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Ajustes", onBack, icon = AllThisIcons.Settings)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Text("Tema", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink) }
            items(AppThemes.all, key = { it.key }) { t ->
                AllThisCard(Modifier.fillMaxWidth(), onClick = { onTheme(t.key) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t.name + if (t.isDark) " (oscuro)" else "", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                        if (t.key == themeKey) Icon(AllThisIcons.Check, "Elegido", tint = ThemeState.current.accent)
                    }
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Tus datos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    Text(
                        "Se guardan solo en este iPhone, en la carpeta de AllThis, y iOS los cifra mientras el teléfono está bloqueado. " +
                            "Todavía no se sincronizan con la app de Android.",
                        style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            item { Text("AllThis para iPhone · versión de prueba 0.2", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) }
        }
    }
}

/** Casilla redonda, como en el Inicio y en iOS. */
@Composable
internal fun RoundCheck(done: Boolean, onToggle: () -> Unit) {
    val accent = ThemeState.current.accent
    androidx.compose.foundation.layout.Box(
        Modifier.padding(8.dp).size(26.dp).clip(CircleShape)
            .then(if (done) Modifier.background(accent) else Modifier.border(2.dp, accent, CircleShape))
            .pressable(onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) { if (done) Icon(AllThisIcons.Check, "Hecha", tint = ThemeState.current.onAccent, modifier = Modifier.size(18.dp)) }
}
