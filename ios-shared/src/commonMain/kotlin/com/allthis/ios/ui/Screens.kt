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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import kotlinx.datetime.plus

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
fun NoteEditScreen(note: Note?, isNew: Boolean, onSave: (id: String?, title: String, body: String) -> String, onDelete: () -> Unit, onBack: () -> Unit) {
    var title by remember { mutableStateOf(note?.title.orEmpty()) }
    var body by remember { mutableStateOf(note?.body.orEmpty()) }
    var confirmDelete by remember { mutableStateOf(false) }
    // Como en Notas de iPhone: lo escrito se guarda solo al salir (con la flecha o deslizando); nada se pierde.
    var savedTitle by remember { mutableStateOf(note?.title.orEmpty()) }
    var savedBody by remember { mutableStateOf(note?.body.orEmpty()) }
    var deleted by remember { mutableStateOf(false) }
    var noteId by remember { mutableStateOf(note?.id) }
    val latestSave by rememberUpdatedState(onSave)
    val currentTitle by rememberUpdatedState(title)
    val currentBody by rememberUpdatedState(body)
    val saveIfChanged = {
        val changed = currentTitle.trim() != savedTitle.trim() || currentBody != savedBody
        if (!deleted && changed && (currentTitle.isNotBlank() || currentBody.isNotBlank() || !isNew)) {
            noteId = latestSave(noteId, currentTitle, currentBody)
            savedTitle = currentTitle; savedBody = currentBody
        }
    }
    DisposableEffect(Unit) { onDispose { saveIfChanged() } }
    if (!isNew && note == null && !deleted) {
        // La nota ya no existe (borrada desde otra pantalla).
        Column(Modifier.fillMaxSize()) { ScreenTopBar("Nota", onBack); EmptyState(AllThisIcons.Notes, "Esta nota ya no existe", "Vuelve a la lista de notas.") }
        return
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (isNew) "Nueva nota" else "Editar nota", onBack) {
            if (!isNew) IconButton({ confirmDelete = true }) { Icon(AllThisIcons.Delete, "Borrar nota", tint = AllThisColors.Danger) }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AllThisTextField(title, { title = it }, "Título", Modifier.fillMaxWidth().testTag("nota-titulo"))
            AllThisTextField(body, { body = it }, "Nota", Modifier.fillMaxWidth().testTag("nota-texto"), singleLine = false, minLines = 8)
            if (confirmDelete) AllThisCard(Modifier.fillMaxWidth()) {
                Text("¿Borrar esta nota? No se puede deshacer.", color = AllThisColors.Ink)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    SubtleButton("Cancelar", { confirmDelete = false })
                    SubtleButton("Borrar", { deleted = true; onDelete() }, color = AllThisColors.Danger)
                }
            }
            PrimaryButton("Guardar", { saveIfChanged(); onBack() }, Modifier.fillMaxWidth().testTag("guardar"), enabled = title.isNotBlank() || body.isNotBlank())
            Text("Se guarda también al volver atrás.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        }
    }
}

// ---------- Tareas ----------

// La pantalla de tareas está en Tasks.kt (vistas, repetición, posponer e insistir).

// ---------- Finanzas ----------

@Composable
fun FinanceScreen(
    movements: List<Movement>,
    onAdd: (Long, Boolean, String, String, String) -> Unit,
    onDelete: (String) -> Unit,
    onBack: () -> Unit,
    links: List<Pair<String, () -> Unit>> = emptyList(),
    /** Guardar los cambios de un movimiento ya apuntado (al tocarlo en la lista). */
    onUpdate: ((Movement) -> Unit)? = null,
    /** Tarjetas del mes elegido (presupuestos…), encima del formulario. */
    monthCards: @Composable (year: Int, month: Int) -> Unit = { _, _ -> },
    /** Categorías de gasto e ingreso (las de serie y las creadas por la persona). */
    expenseCats: List<String> = Categories.expense,
    incomeCats: List<String> = Categories.income,
    /** Apuntar una devolución (resta del gasto de su categoría); null = sin la opción. */
    onAddRefund: ((Long, String, String, String) -> Unit)? = null,
    /** Crear una categoría propia (nombre, ¿de ingreso?). */
    onNewCategory: ((String, Boolean) -> Unit)? = null,
    /** Al cambiar a mano la categoría de un movimiento con comercio, recordar la regla (comercio, categoría). */
    onLearn: ((String, String) -> Unit)? = null,
    /** Movimientos de Android que no cuentan (duplicados, anulados, transferencias propias). */
    held: List<Movement> = emptyList(),
    onKeepHeld: (String) -> Unit = {},
    onDeleteHeld: (String) -> Unit = {},
) {
    val today = Format.today()
    var editing by remember { mutableStateOf<Movement?>(null) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var year by remember { mutableStateOf(today.year) }
    var month by remember { mutableStateOf(today.month.ordinal + 1) }
    var income by remember { mutableStateOf(false) }
    var refund by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(expenseCats.first()) }
    var note by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(today.toString()) }
    var toDelete by remember { mutableStateOf<Movement?>(null) }
    var newCat by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf("Todos") }
    var showHeld by remember { mutableStateOf(false) }
    var heldDelete by remember { mutableStateOf<Movement?>(null) }
    val focus = LocalFocusManager.current
    val cents = Format.parseMoney(amount)
    val validDate = Format.parseDate(date)
    val prefix = "$year-${month.toString().padStart(2, '0')}"
    val allOfMonth = movements.filter { it.date.startsWith(prefix) }.sortedWith(compareByDescending<Movement> { it.date }.thenByDescending { it.createdAt })
    val toReview = allOfMonth.count { it.status == com.allthis.ios.data.MoveKind.REVIEW || it.status == com.allthis.ios.data.MoveKind.PENDING }
    val ofMonth = when (filter) {
        "Por revisar" -> allOfMonth.filter { it.status == com.allthis.ios.data.MoveKind.REVIEW || it.status == com.allthis.ios.data.MoveKind.PENDING }
        "Ingresos" -> allOfMonth.filter { it.income }
        "Gastos" -> allOfMonth.filter { !it.income }
        else -> allOfMonth
    }
    // Como Android: las devoluciones restan del gasto y no son ingresos; transferencias, anulados y duplicados no cuentan.
    val firstDay = kotlinx.datetime.LocalDate(year, month, 1)
    val totals = com.allthis.ios.data.FinMath.totals(movements, firstDay, firstDay.plus(1, kotlinx.datetime.DateTimeUnit.MONTH).plus(-1, kotlinx.datetime.DateTimeUnit.DAY))
    val inSum = totals.income
    val outSum = totals.netExpenses

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Finanzas", onBack, icon = AllThisIcons.Finances)
        LazyColumn(state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (links.isNotEmpty()) item {
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { links.forEach { (t, go) -> SubtleButton("$t ›", go) } }
            }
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
                    val ed = editing
                    if (ed != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Editando el movimiento del ${Format.date(ed.date)}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                        SubtleButton("Cancelar", { editing = null; amount = ""; note = ""; date = today.toString() })
                    }
                    if (ed != null) com.allthis.ios.data.MoveKind.statusLabel(ed)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
                    val types = if (onAddRefund != null || ed?.kind == com.allthis.ios.data.MoveKind.REFUND) listOf("Gasto", "Ingreso", "Devolución") else listOf("Gasto", "Ingreso")
                    ChoiceChips(types, if (refund) "Devolución" else if (income) "Ingreso" else "Gasto", { it }, {
                        refund = it == "Devolución"; income = it != "Gasto"
                        category = (if (income && !refund) incomeCats else expenseCats).first()
                    })
                    if (refund) Text("Una devolución resta del gasto de su categoría; no cuenta como ingreso.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    Spacer(Modifier.height(8.dp))
                    AllThisTextField(amount, { amount = it }, "Importe (€)", Modifier.fillMaxWidth().testTag("importe"), number = true, isError = amount.isNotBlank() && cents == null,
                        supporting = if (amount.isNotBlank() && cents == null) "Escribe un importe como 12,50" else null)
                    Spacer(Modifier.height(8.dp))
                    val cats = (if (income && !refund) incomeCats else expenseCats).let { base -> if (category in base) base else base + category }
                    ChoiceChips(cats, category, { it }, { category = it })
                    if (onNewCategory != null) {
                        val nc = newCat
                        if (nc == null) SubtleButton("+ Nueva categoría", { newCat = "" })
                        else Row(verticalAlignment = Alignment.CenterVertically) {
                            AllThisTextField(nc, { newCat = it }, "Nombre de la categoría", Modifier.weight(1f))
                            SubtleButton("Crear", { if (nc.isNotBlank()) { onNewCategory(nc.trim(), income && !refund); category = nc.trim().take(40) }; newCat = null })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    AllThisTextField(note, { note = it }, "Nota (opcional)", Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    DateField("Fecha", date, { if (it != null) date = it })
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton(if (ed != null) "Guardar cambios" else "Guardar", {
                        if (ed != null && onUpdate != null) {
                            // Guardar a mano confirma lo que estaba «por revisar»; cambiar la categoría enseña la regla del comercio.
                            onUpdate(ed.copy(cents = cents!!, income = income, category = category, note = note.trim(), date = validDate!!,
                                kind = if (refund) com.allthis.ios.data.MoveKind.REFUND else if (ed.kind == com.allthis.ios.data.MoveKind.REFUND) "" else ed.kind,
                                status = if (ed.status == com.allthis.ios.data.MoveKind.REVIEW) "" else ed.status))
                            if (category != ed.category && ed.merchant.isNotBlank()) onLearn?.invoke(ed.merchant, category)
                        } else if (refund && onAddRefund != null) onAddRefund(cents!!, category, note, validDate!!)
                        else onAdd(cents!!, income, category, note, validDate!!)
                        editing = null; amount = ""; note = ""; focus.clearFocus()
                    }, Modifier.fillMaxWidth().testTag("guardar-movimiento"), enabled = cents != null && validDate != null, icon = if (ed != null) AllThisIcons.Check else AllThisIcons.Add)
                }
            }
            if (allOfMonth.isNotEmpty()) item {
                ChoiceChips(listOf("Todos", "Gastos", "Ingresos") + if (toReview > 0) listOf("Por revisar") else emptyList(), filter,
                    { if (it == "Por revisar") "Por revisar ($toReview)" else it }, { filter = it })
            }
            if (ofMonth.isEmpty()) item { EmptyState(AllThisIcons.Finances, if (allOfMonth.isEmpty()) "Sin movimientos este mes" else "Nada con este filtro", if (allOfMonth.isEmpty()) "Apunta arriba un gasto o un ingreso." else "Elige «Todos» para verlos todos.") }
            items(ofMonth, key = { it.id }) { m ->
                val open = if (onUpdate == null) null else ({
                    editing = m; income = m.income; refund = m.kind == com.allthis.ios.data.MoveKind.REFUND; category = m.category; note = m.note; date = m.date
                    amount = Format.money(m.cents).removeSuffix(" €")
                    // Sube hasta el formulario (los enlaces y el mes van antes).
                    scope.launch { listState.animateScrollToItem(if (links.isNotEmpty()) 2 else 1) }
                    Unit
                })
                AllThisCard(Modifier.fillMaxWidth().testTag("movimiento-${m.id}"), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp), onClick = open) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.category + if (m.note.isNotBlank()) " · ${m.note}" else "", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val tags = listOfNotNull(
                                if (m.kind == com.allthis.ios.data.MoveKind.REFUND || m.kind == com.allthis.ios.data.MoveKind.TRANSFER) com.allthis.ios.data.MoveKind.typeLabel(m) else null,
                                when (m.status) { com.allthis.ios.data.MoveKind.REVIEW -> "Por revisar"; com.allthis.ios.data.MoveKind.PENDING -> "Pendiente"; else -> null },
                                m.card.takeIf { it.isNotBlank() }?.let { "Tarjeta ···$it" }, m.currency.takeIf { it.isNotBlank() })
                            Text((listOf(Format.date(m.date)) + tags).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                        Text((if (m.income) "+" else "−") + Format.money(m.cents), style = MaterialTheme.typography.titleMedium, color = if (m.income) AllThisColors.SageDeep else AllThisColors.Ink)
                        IconButton({ toDelete = m }) { Icon(AllThisIcons.Delete, "Borrar movimiento", tint = AllThisColors.InkMuted, modifier = Modifier.size(20.dp)) }
                    }
                }
            }
            // Lo que llegó de Android y no cuenta en los totales: se revisa aquí (nunca se borra solo).
            if (held.isNotEmpty()) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("no-cuentan")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("No cuentan (${held.size})", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                            Text("Posibles duplicados, anulados y transferencias entre tus cuentas.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                        SubtleButton(if (showHeld) "Ocultar" else "Ver", { showHeld = !showHeld })
                    }
                    if (showHeld) held.sortedByDescending { it.date }.forEach { h ->
                        Column(Modifier.padding(top = 8.dp)) {
                            Text("${Format.date(h.date)} · ${h.note.ifBlank { h.category }} · ${Format.money(h.cents)}", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(com.allthis.ios.data.MoveKind.statusLabel(h) ?: com.allthis.ios.data.MoveKind.typeLabel(h), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (h.status == com.allthis.ios.data.MoveKind.DUPLICATE) SubtleButton("Es distinto: que cuente", { onKeepHeld(h.id) })
                                SubtleButton("Borrar", { heldDelete = h }, color = AllThisColors.Danger)
                            }
                        }
                    }
                }
            }
            // Presupuestos y aviso del banco, al final para no esconder el formulario ni los movimientos.
            item { monthCards(year, month) }
        }
    }
    toDelete?.let { m -> ConfirmDelete("¿Borrar este movimiento de ${Format.money(m.cents)}?", { onDelete(m.id); toDelete = null }, { toDelete = null }) }
    heldDelete?.let { m -> ConfirmDelete("¿Borrar este movimiento de ${Format.money(m.cents)} que no cuenta?", { onDeleteHeld(m.id); heldDelete = null }, { heldDelete = null }) }
}

// ---------- Ajustes ----------


/** Casilla redonda, como en el Inicio y en iOS. */
@Composable
internal fun RoundCheck(done: Boolean, title: String, onToggle: () -> Unit) {
    val accent = ThemeState.current.accent
    androidx.compose.foundation.layout.Box(
        Modifier.padding(8.dp).size(26.dp).clip(CircleShape)
            .then(if (done) Modifier.background(accent) else Modifier.border(2.dp, accent, CircleShape))
            .pressable(onClick = onToggle)
            .semantics { contentDescription = if (done) "Hecha: $title" else "Marcar como hecha: $title" },
        contentAlignment = Alignment.Center,
    ) { if (done) Icon(AllThisIcons.Check, null, tint = ThemeState.current.onAccent, modifier = Modifier.size(18.dp)) }
}

/** Confirmación antes de borrar (un toque sin querer no debe perder datos). */
@Composable
internal fun ConfirmDelete(text: String, onConfirm: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = AllThisColors.Surface,
        text = { Text(text, color = AllThisColors.Ink, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { TextButton(onConfirm) { Text("Borrar", color = AllThisColors.Danger) } },
        dismissButton = { TextButton(onCancel) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
}
