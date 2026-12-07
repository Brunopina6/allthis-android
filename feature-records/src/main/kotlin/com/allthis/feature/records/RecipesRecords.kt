package com.allthis.feature.records

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.data.model.LifeRecord
import com.allthis.core.data.model.RecordKind
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.organize.Ingredients
import com.allthis.core.organize.MealSlot
import com.allthis.core.organize.Recipes
import com.allthis.core.organize.WeekPlan
import java.time.LocalDate
import java.time.format.DateTimeFormatter

// =====================================================================================================
// 0.9.20 · NODE-RCT · Recetas, menú semanal y «Qué puedo cocinar» (compara con la despensa; no cambia nada en ella).
// =====================================================================================================

private enum class RecipeTab(val label: String) { RECIPES("Recetas"), MENU("Menú semanal"), COOK("Qué puedo cocinar") }

private val weekdayFmt = DateTimeFormatter.ofPattern("EEEE d", es)

internal fun ingredientsOf(r: LifeRecord) = Ingredients.lines(r.place)

private fun recipeSubtitle(r: LifeRecord) = listOfNotNull(
    r.progress?.let { if (it == 1L) "1 ración" else "$it raciones" },
    r.target?.takeIf { it > 0 }?.let { "$it min" },
    r.tags.joinToString(", ").ifBlank { null },
    if (r.isDemo) "Ejemplo" else null,
).joinToString(" · ")

/** «Semana del 7 al 13 dic» o «Semana del 28 dic al 3 ene». */
internal fun weekTitle(monday: LocalDate, today: LocalDate): String {
    val sunday = monday.plusDays(6)
    val from = if (monday.month == sunday.month) monday.dayOfMonth.toString() else dateShort(monday, today)
    return "Semana del $from al ${dateShort(sunday, today)}"
}

/** Flechas para cambiar de semana y «Esta semana» si no es la actual. */
@Composable
internal fun WeekSwitcher(monday: LocalDate, today: LocalDate, onChange: (LocalDate) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconAction(AllThisIcons.ChevronLeft, "Semana anterior", tint = AllThisColors.Ink) { onChange(monday.minusWeeks(1)) }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(weekTitle(monday, today), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
            if (monday != WeekPlan.monday(today)) Text("Volver a esta semana", style = MaterialTheme.typography.labelMedium, color = AllThisColors.SageDark,
                modifier = Modifier.semantics { role = Role.Button }.pressable { onChange(WeekPlan.monday(today)) }.padding(4.dp))
        }
        IconAction(AllThisIcons.ChevronRight, "Semana siguiente", tint = AllThisColors.Ink) { onChange(monday.plusWeeks(1)) }
    }
}

@Composable
internal fun RecipesList(vm: RecordsViewModel, open: OpenEditor) {
    val records by vm.records.collectAsStateWithLifecycle()
    val pantryRecords by vm.pantry.collectAsStateWithLifecycle()
    val today = remember { vm.today() }
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(RecipeTab.RECIPES) }
    var tag by rememberSaveable { mutableStateOf("") }
    var monday by rememberSaveable { mutableStateOf(WeekPlan.monday(today)) }
    var expanded by rememberSaveable { mutableStateOf(setOf<Long>()) }
    var toDelete by remember { mutableStateOf<LifeRecord?>(null) }
    var choosing by remember { mutableStateOf<Pair<LocalDate, MealSlot>?>(null) }
    val all = records.orEmpty()
    val recipes = all.filter { it.kind == RecordKind.RECIPE }.sortedBy { it.title.lowercase() }
    val byId = recipes.associateBy { it.id }
    val meals = all.filter { it.kind == RecordKind.MEAL }
    val pantry = pantryRecords?.map { it.title }
    val tags = recipes.flatMap { it.tags }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ChoiceChips(RecipeTab.entries, tab, { it.label }, { tab = it }) }
        when (tab) {
            RecipeTab.RECIPES -> {
                addButton("Añadir receta") { open(Specs.recipe, null, null) }
                if (records != null && recipes.isEmpty()) item {
                    EmptyState(AllThisIcons.Recipe, "Aún no hay recetas", "Apunta tus recetas con sus ingredientes (uno por línea) y sus pasos. Luego podrás organizar el menú de la semana y ver qué puedes cocinar con lo que tienes.")
                }
                if (tags.isNotEmpty()) item {
                    ChoiceChips(listOf("") + tags, tag.takeIf { t -> t.isEmpty() || tags.any { it.equals(t, true) } } ?: "", { it.ifEmpty { "Todas" } }, { tag = it })
                }
                val shown = recipes.filter { r -> tag.isEmpty() || r.tags.any { it.equals(tag, true) } }
                items(shown, key = { it.id }) { r ->
                    val open1 = r.id in expanded
                    AllThisCard(Modifier.fillMaxWidth()) {
                        CardHeader(AllThisIcons.Recipe, AllThisColors.PeachContainer, AllThisColors.Peach, r.title, recipeSubtitle(r))
                        if (open1) {
                            val lines = ingredientsOf(r)
                            if (lines.isNotEmpty()) {
                                SectionTitle("Ingredientes", Modifier.padding(top = 8.dp))
                                lines.forEach { line ->
                                    val have = pantry != null && Ingredients.inPantry(line, pantry)
                                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(if (have) AllThisIcons.Check else AllThisIcons.Dot, if (have) "Hay en la despensa" else null,
                                            tint = if (have) AllThisColors.SageDeep else AllThisColors.InkMuted, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(line, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
                                    }
                                }
                            }
                            if (r.note.isNotBlank()) {
                                SectionTitle("Pasos", Modifier.padding(top = 8.dp))
                                Text(r.note, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                        CardActions(r.title, { open(Specs.recipe, r, null) }, { toDelete = r }) {
                            SubtleButton(if (open1) "Ocultar" else "Ver receta", { expanded = if (open1) expanded - r.id else expanded + r.id },
                                icon = if (open1) AllThisIcons.ArrowUp else AllThisIcons.List)
                        }
                    }
                }
            }

            RecipeTab.MENU -> {
                item { WeekSwitcher(monday, today) { monday = it } }
                if (records != null && recipes.isEmpty()) item {
                    NoteCard("Puedes escribir cualquier plato, o añadir recetas en «Recetas» para elegirlas aquí y saber qué ingredientes te faltan.")
                }
                val days = WeekPlan.days(monday)
                items(days, key = { "d-$it" }) { d ->
                    AllThisCard(Modifier.fillMaxWidth()) {
                        Text(weekdayFmt.format(d).replaceFirstChar { it.uppercase() } + if (d == today) " · hoy" else "",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = if (d == today) AllThisColors.SageDeep else AllThisColors.Ink)
                        MealSlot.entries.forEach { slot ->
                            val meal = meals.firstOrNull { it.date == d && it.status == slot.name }
                            val recipe = meal?.target?.let { byId[it] }
                            Row(
                                Modifier.fillMaxWidth().padding(top = 6.dp).semantics { role = Role.Button }.pressable { choosing = d to slot }.padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(slot.label, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted, modifier = Modifier.width(72.dp))
                                Text(meal?.title ?: "Sin elegir", style = MaterialTheme.typography.bodyMedium,
                                    color = if (meal == null) AllThisColors.InkMuted else AllThisColors.Ink, modifier = Modifier.weight(1f))
                                if (recipe != null) Icon(AllThisIcons.Recipe, "Receta", tint = AllThisColors.Peach, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Icon(AllThisIcons.Edit, "Elegir ${slot.label.lowercase()} del ${weekdayFmt.format(d)}", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                item {
                    val weekRecipes = meals.filter { it.date in days }.mapNotNull { m -> m.target?.let { byId[it] } }
                    val missing = if (pantry == null) null else Recipes.missingForMenu(weekRecipes.map { ingredientsOf(it) }, pantry)
                    AllThisCard(Modifier.fillMaxWidth()) {
                        SectionTitle("Lo que falta para el menú")
                        when {
                            pantry == null -> Text("La despensa está desactivada o bloqueada: actívala o desbloquéala para comparar los ingredientes.",
                                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            weekRecipes.isEmpty() -> Text("Elige recetas en el menú de esta semana para ver qué ingredientes te faltan.",
                                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            missing.isNullOrEmpty() -> Text("Tienes todo lo de las recetas de esta semana.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.SageDeep)
                            else -> {
                                missing.forEach { Text("· $it", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 2.dp)) }
                                PrimaryButton("Copiar lo que falta", {
                                    val text = Recipes.shoppingText(missing)
                                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Lo que falta", text))
                                    vm.message.value = if (missing.size == 1) "Copiado 1 ingrediente" else "Copiados ${missing.size} ingredientes"
                                }, Modifier.fillMaxWidth().padding(top = 10.dp), icon = AllThisIcons.Copy)
                                Text("Se copia como texto: puedes pegarlo en la lista de la compra o en un mensaje.", style = MaterialTheme.typography.bodySmall,
                                    color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    }
                }
            }

            RecipeTab.COOK -> {
                if (pantry == null) item {
                    NoteCard("La despensa está desactivada o bloqueada. Actívala (Ajustes › Módulos) o desbloquéala para saber qué puedes cocinar.",
                        container = AllThisColors.YellowContainer, tint = AllThisColors.Yellow, icon = AllThisIcons.Warning)
                } else {
                    item { NoteCard("Comparamos los ingredientes de cada receta con lo que hay en tu despensa (sin contar lo gastado o tirado) por el nombre. Es aproximado: revisa las cantidades.") }
                    if (records != null && recipes.isEmpty()) item {
                        EmptyState(AllThisIcons.Recipe, "Aún no hay recetas", "Añade recetas con sus ingredientes para ver cuáles puedes cocinar.")
                    }
                    val list = Recipes.whatCanICook(recipes, ::ingredientsOf, { it.title }, pantry)
                    items(list, key = { "c-${it.recipe.id}" }) { c ->
                        val (bg, fg) = when {
                            c.total > 0 && c.percent == 100 -> AllThisColors.SageContainer to AllThisColors.SageDeep
                            c.percent >= 50 -> AllThisColors.YellowContainer to AllThisColors.Yellow
                            else -> AllThisColors.PeachContainer to AllThisColors.Peach
                        }
                        AllThisCard(Modifier.fillMaxWidth()) {
                            CardHeader(AllThisIcons.Recipe, bg, fg, c.recipe.title, recipeSubtitle(c.recipe)) {
                                Text("${c.percent} %", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = fg)
                            }
                            if (c.total == 0) Text("Esta receta no tiene ingredientes.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
                            else {
                                Column(Modifier.padding(top = 10.dp)) { Progress(c.percent / 100f, fg) }
                                Pills {
                                    Pill(if (c.missing.isEmpty()) "Tienes todo" else "Tienes ${c.have.size} de ${c.total}", container = bg, content = fg, icon = AllThisIcons.Check)
                                }
                                if (c.missing.isNotEmpty()) Text("Falta: " + c.missing.joinToString(", "), style = MaterialTheme.typography.bodyMedium,
                                    color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp))
                            }
                        }
                    }
                }
            }
        }
    }
    choosing?.let { (d, slot) ->
        val meal = meals.firstOrNull { it.date == d && it.status == slot.name }
        MealDialog("${slot.label} del ${weekdayFmt.format(d)}", recipes, meal, onSave = { id, text -> vm.setMeal(d, slot, id, text) }, onDismiss = { choosing = null })
    }
    toDelete?.let { r ->
        ConfirmDelete("¿Eliminar «${r.title}»?", "Se borra la receta. Los días del menú que la usaban conservan el nombre del plato.", { vm.delete(r) }, { toDelete = null })
    }
}

/** Elegir la comida o la cena: una receta o un plato escrito a mano. «Quitar» lo deja sin elegir. */
@Composable
private fun MealDialog(title: String, recipes: List<LifeRecord>, meal: LifeRecord?, onSave: (Long?, String) -> Unit, onDismiss: () -> Unit) {
    val initialRecipe = meal?.target?.takeIf { id -> recipes.any { it.id == id } }
    var recipeId by rememberSaveable { mutableStateOf(initialRecipe) }
    var text by rememberSaveable { mutableStateOf(if (initialRecipe == null) meal?.title.orEmpty() else "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title.replaceFirstChar { it.uppercase() }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (recipes.isNotEmpty()) {
                    Text("Elige una receta", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                    ChoiceChips(listOf<Long?>(null) + recipes.map { it.id }, recipeId, { id -> recipes.firstOrNull { it.id == id }?.title ?: "Ninguna" },
                        { recipeId = it; if (it != null) text = "" })
                }
                AllThisTextField(text, { text = it.take(80); if (it.isNotBlank()) recipeId = null }, if (recipes.isEmpty()) "Plato" else "O escribe el plato",
                    placeholder = "Ensalada, comer fuera…")
            }
        },
        confirmButton = {
            TextButton({ onSave(recipeId, text); onDismiss() }, enabled = recipeId != null || text.isNotBlank()) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (meal != null) TextButton({ onSave(null, ""); onDismiss() }) { Text("Quitar", color = AllThisColors.Danger) }
                TextButton(onDismiss) { Text("Cancelar") }
            }
        },
    )
}
