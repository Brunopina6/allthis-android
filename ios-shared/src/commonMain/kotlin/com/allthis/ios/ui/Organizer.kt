package com.allthis.ios.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.*
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.core.designsystem.capsule.LiquidPill
import com.allthis.core.designsystem.capsule.PillLook
import com.allthis.ios.data.*
import kotlinx.datetime.LocalDate

internal fun remaining(date: String, today: LocalDate): Int =
    (LocalDate.parse(date).toEpochDays() - today.toEpochDays()).toInt()

internal fun eventProgress(event: CountdownEvent, today: LocalDate): Float {
    val total = remaining(event.date, LocalDate.parse(event.start))
    val left = remaining(event.date, today)
    return if (left <= 0) 1f else if (total <= 0) 0f else (1f - left.toFloat() / total).coerceIn(0f, 0.999f)
}

@Composable
fun CountdownsScreen(events: List<CountdownEvent>, save: (String?, String, String) -> Unit, delete: (String) -> Unit, back: () -> Unit) {
    var editing by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf("") }
    var date by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<String?>(null) }
    val today = Format.today()
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Cuentas atrás", back)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    AllThisTextField(title, { title = it }, "Nombre del evento", Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    DateField("Fecha objetivo", date, { date = it })
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton(if (editing == null) "Añadir evento" else "Guardar cambios", {
                        date?.let { save(editing, title, it) }; editing = null; title = ""; date = null
                    }, Modifier.fillMaxWidth(), enabled = title.isNotBlank() && date != null)
                    if (editing != null) SubtleButton("Cancelar", { editing = null; title = ""; date = null })
                    Text("Cuenta por días de calendario. Avisos y repetición todavía pendientes.", color = AllThisColors.InkSoft, style = MaterialTheme.typography.bodySmall)
                }
            }
            items(events.sortedBy { it.date }, key = { it.id }) { event ->
                AllThisCard(Modifier.fillMaxWidth()) {
                    val theme = ThemeState.current
                    val left = remaining(event.date, today)
                    LiquidPill(progress = eventProgress(event, today), liquidTop = theme.liquidTop, liquidBottom = theme.liquidBottom,
                        look = PillLook.GLASS, rim = AllThisColors.Sage, glow = theme.liquidGlow,
                        modifier = Modifier.fillMaxWidth().height(110.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(event.title, color = AllThisColors.Ink, style = MaterialTheme.typography.titleMedium)
                            Text(if (left < 0) "Pasado" else if (left == 0) "Hoy" else "$left días", color = AllThisColors.Ink, style = MaterialTheme.typography.headlineMedium)
                            Text(Format.date(event.date), color = AllThisColors.Ink)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubtleButton("Editar", { editing = event.id; title = event.title; date = event.date })
                        SubtleButton("Borrar", { confirm = event.id })
                    }
                    if (confirm == event.id) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubtleButton("Cancelar", { confirm = null })
                        SubtleButton("Confirmar borrado", { delete(event.id); confirm = null; if (editing == event.id) { editing = null; title = ""; date = null } }, color = AllThisColors.Danger)
                    }
                }
            }
        }
    }
}

@Composable
fun ShoppingScreen(products: List<ShoppingItem>, add: (String, String) -> Unit, toggle: (String) -> Unit, delete: (String) -> Unit, back: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var quantity by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Lista de la compra", back)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    AllThisTextField(title, { title = it }, "Producto", Modifier.fillMaxWidth())
                    AllThisTextField(quantity, { quantity = it }, "Cantidad (opcional)", Modifier.fillMaxWidth())
                    PrimaryButton("Añadir", { add(title, quantity); title = ""; quantity = "" }, Modifier.fillMaxWidth(), enabled = title.isNotBlank())
                    Text("Pendientes: ${products.count { !it.done }} · Comprados: ${products.count { it.done }}", color = AllThisColors.InkSoft)
                }
            }
            items(products.sortedBy { it.done }, key = { it.id }) { item ->
                AllThisCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RoundCheck(item.done, item.title) { toggle(item.id) }
                        Column(Modifier.weight(1f)) {
                            Text(item.title, color = AllThisColors.Ink)
                            if (item.quantity.isNotBlank()) Text(item.quantity, color = AllThisColors.InkSoft)
                        }
                        SubtleButton("Borrar", { confirm = item.id })
                    }
                    if (confirm == item.id) Row {
                        SubtleButton("Cancelar", { confirm = null })
                        SubtleButton("Confirmar", { delete(item.id); confirm = null }, color = AllThisColors.Danger)
                    }
                }
            }
        }
    }
}

@Composable
fun AgendaScreen(data: AppData, back: () -> Unit) {
    var selected by remember { mutableStateOf<String?>(Format.today().toString()) }
    val rows = data.events.map { Triple(it.date, it.title, "Evento") } +
        data.tasks.filter { it.due != null }.map { Triple(it.due!!, it.title, if (it.done) "Tarea hecha" else "Tarea pendiente") }
    val shown = rows.filter { selected == null || it.first == selected }.sortedBy { it.first }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Agenda", back)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                DateField("Elegir día", selected, { selected = it }, allowClear = true)
                SubtleButton("Ver todas las fechas", { selected = null })
                Text(if (selected == null) "Todas las fechas" else Format.date(selected!!), color = AllThisColors.Ink)
            }
            if (shown.isEmpty()) item { Text("No hay eventos ni tareas para esta selección.", color = AllThisColors.InkSoft) }
            items(shown) { row ->
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text(row.second, color = AllThisColors.Ink, style = MaterialTheme.typography.titleMedium)
                    Text("${Format.date(row.first)} · ${row.third}", color = AllThisColors.InkSoft)
                }
            }
        }
    }
}
