package com.allthis.core.organize

import com.allthis.core.common.text.TextNormalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

// =====================================================================================================
// 0.9.20 · NODE-RCT · Recetas, menú semanal y «Qué puedo cocinar». Lógica pura, sin Android, probada en JVM.
// La despensa se compara por nombre normalizado: minúsculas, sin tildes, sin cantidades ni unidades y en
// singular simple. Es una ayuda aproximada: nunca se borra ni se cambia nada de la despensa.
// =====================================================================================================

/** Comida o cena de un día del menú semanal. */
enum class MealSlot(val label: String) { LUNCH("Comida"), DINNER("Cena") }

/** Cuánto de una receta hay en la despensa: [have] y [missing] son las líneas de ingredientes tal y como se escribieron. */
data class RecipeCoverage<T>(val recipe: T, val have: List<String>, val missing: List<String>) {
    val total get() = have.size + missing.size
    /** Porcentaje de ingredientes disponibles (0–100, redondeado hacia abajo). Sin ingredientes = 0. */
    val percent: Int get() = if (total == 0) 0 else have.size * 100 / total
}

object Ingredients {
    private val numberToken = Regex("""^(\d+([.,]\d+)?|\d+/\d+|[½¼¾⅓⅔]|un|una|unos|unas|medio|media)$""")
    private val leadingNumber = Regex("""^(\d+([.,]\d+)?|\d+/\d+)([a-z]+)$""") // «200g», «1kg»

    /** Unidades y medidas que se quitan al principio de una línea («2 cucharadas de aceite» → «aceite»). */
    private val units = setOf(
        "g", "gr", "grs", "gramo", "gramos", "kg", "kilo", "kilos", "mg", "ml", "cl", "dl", "l", "litro", "litros",
        "cucharada", "cucharadas", "cucharadita", "cucharaditas", "cda", "cdas", "cdta", "cdtas", "taza", "tazas", "vaso", "vasos",
        "pizca", "pizcas", "puñado", "punado", "puñados", "punados", "chorro", "chorrito", "diente", "dientes", "lata", "latas",
        "sobre", "sobres", "paquete", "paquetes", "bote", "botes", "unidad", "unidades", "ud", "uds", "rodaja", "rodajas",
        "loncha", "lonchas", "rama", "ramas", "hoja", "hojas", "manojo", "trozo", "trozos", "tarrina", "brick", "bricks",
    )

    /** Palabras sin significado para comparar nombres. */
    private val stopWords = setOf("de", "del", "la", "el", "las", "los", "en", "con", "y", "o", "a", "al", "para")

    /** Líneas de ingredientes del texto de la receta (una por línea; sin viñetas ni líneas vacías). */
    fun lines(text: String): List<String> =
        text.lines().map { it.trim().trimStart('-', '•', '*', '·').trim() }.filter { it.isNotEmpty() }

    /** Singular simple en español: «limones» → «limon», «nueces» → «nuez», «huevos» → «huevo»; lo corto se deja. */
    fun singular(word: String): String = when {
        word.length > 4 && word.endsWith("ces") -> word.dropLast(3) + "z"
        word.length > 4 && word.endsWith("es") && word[word.length - 3] in "lrndjy" -> word.dropLast(2)
        word.length > 3 && word.endsWith("s") && !word.endsWith("ss") -> word.dropLast(1)
        else -> word
    }

    /**
     * Nombre normalizado de un ingrediente o producto: sin lo que va entre paréntesis ni detrás de una coma,
     * sin cantidades ni unidades al principio, en minúsculas, sin tildes y en singular.
     * «200 g de Arroz bomba» → «arroz bomba»; «Huevos (ejemplo)» → «huevo»; «Tomates, maduros» → «tomate».
     */
    fun normalize(text: String): String = words(text).joinToString(" ")

    /** Palabras significativas del nombre normalizado. */
    fun words(text: String): List<String> {
        val base = TextNormalizer.normalize(text.replace(Regex("""\([^)]*\)"""), " ").split(Regex(""",(?!\d)""")).first().substringBefore(':'))
            .replace(Regex("""[^\p{L}\p{Nd}/.,½¼¾⅓⅔ ]"""), " ")
        val tokens = base.split(' ').filter { it.isNotBlank() }.toMutableList()
        // Quita cantidades, unidades y el «de» que las une con el nombre, solo al principio.
        while (tokens.isNotEmpty()) {
            val t = tokens.first().trimEnd('.')
            when {
                numberToken.matches(t) -> tokens.removeAt(0)
                leadingNumber.matches(t) && leadingNumber.find(t)!!.groupValues[3] in units -> tokens.removeAt(0)
                t in units -> tokens.removeAt(0)
                t in stopWords -> tokens.removeAt(0)
                else -> break
            }
        }
        // «al gusto», «opcional» al final no son parte del nombre.
        val text2 = tokens.joinToString(" ").removeSuffix(" al gusto").removeSuffix(" opcional").trim()
        return text2.split(' ').map { it.trim('.', ',') }.filter { it.isNotBlank() && it !in stopWords && !numberToken.matches(it) }.map(::singular)
    }

    /**
     * ¿Hay este ingrediente en la despensa? Coinciden si las palabras de uno están todas en el otro
     * («arroz» con «arroz bomba», «aceite de oliva» con «aceite»), pero no «pan rallado» con «pan de molde».
     */
    fun matches(ingredient: String, product: String): Boolean {
        val a = words(ingredient).toSet()
        val b = words(product).toSet()
        if (a.isEmpty() || b.isEmpty()) return false
        return a.containsAll(b) || b.containsAll(a)
    }

    fun inPantry(ingredient: String, pantry: List<String>): Boolean = pantry.any { matches(ingredient, it) }
}

object Recipes {
    /** Qué hay y qué falta de una receta según los productos de la despensa (solo los que no están gastados ni tirados). */
    fun <T> coverage(recipe: T, ingredients: List<String>, pantry: List<String>): RecipeCoverage<T> {
        val (have, missing) = ingredients.partition { Ingredients.inPantry(it, pantry) }
        return RecipeCoverage(recipe, have, missing)
    }

    /**
     * «Qué puedo cocinar»: recetas ordenadas por porcentaje de ingredientes disponibles (de más a menos); a igualdad,
     * la que tiene menos faltantes y luego por nombre. Las recetas sin ingredientes van al final.
     */
    fun <T> whatCanICook(recipes: List<T>, ingredients: (T) -> List<String>, name: (T) -> String, pantry: List<String>): List<RecipeCoverage<T>> =
        recipes.map { coverage(it, ingredients(it), pantry) }
            .sortedWith(compareBy<RecipeCoverage<T>> { it.total == 0 }.thenByDescending { it.percent }.thenBy { it.missing.size }
                .thenBy { TextNormalizer.normalize(name(it.recipe)) })

    /**
     * Lo que falta para el menú: ingredientes de las recetas elegidas que no están en la despensa, sin repetir
     * (comparados por nombre normalizado) y en el orden en que aparecen. Una receta repetida no duplica nada.
     */
    fun missingForMenu(menuIngredients: List<List<String>>, pantry: List<String>): List<String> {
        val seen = LinkedHashMap<String, String>()
        menuIngredients.flatten().forEach { line ->
            if (Ingredients.inPantry(line, pantry)) return@forEach
            val key = Ingredients.normalize(line).ifBlank { TextNormalizer.normalize(line) }
            if (key.isNotEmpty() && seen.keys.none { it == key || Ingredients.matches(it, key) }) seen[key] = line
        }
        return seen.values.toList()
    }

    /** Texto para copiar: una línea por ingrediente que falta. */
    fun shoppingText(missing: List<String>, title: String = "Falta para el menú de la semana"): String =
        if (missing.isEmpty()) "" else (listOf("$title:") + missing.map { "- $it" }).joinToString("\n")
}

object WeekPlan {
    /** Lunes de la semana de [day]. */
    fun monday(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** Los 7 días (lunes a domingo) de la semana de [day]. */
    fun days(day: LocalDate): List<LocalDate> = monday(day).let { m -> (0L..6L).map { m.plusDays(it) } }
}
