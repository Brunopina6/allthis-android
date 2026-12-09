package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable

/** Producto comprado antes: para sugerir al escribir y recordar su pasillo. */
@Serializable
data class ShopHist(
    val name: String, val aisle: String = "", val count: Int = 1, val last: Long = 0,
    /**
     * Días de compra (AAAA-MM-DD, los últimos [Shop.MAX_DATES]): para «Quizá necesites» (revisión de compras, 8-dic). Desde el
     * 9-dic, un día por compra: dos compras el mismo día lo repiten (los anteriores tienen cada día una vez).
     */
    val dates: List<String> = emptyList(),
)

/** Lista de la compra: pasillos, sugerencias e historial. */
object Shop {
    internal const val MAX_DATES = 24

    val aisles = listOf("Fruta y verdura", "Carne y pescado", "Lácteos y huevos", "Panadería", "Despensa", "Congelados", "Bebidas", "Limpieza", "Higiene", "Bebé y mascotas", "Otros")

    private val words: Map<String, List<String>> = mapOf(
        "Fruta y verdura" to listOf("manzana", "platano", "naranja", "limon", "pera", "uva", "fresa", "kiwi", "melon", "sandia", "tomate", "lechuga", "cebolla", "ajo",
            "patata", "zanahoria", "pimiento", "calabacin", "berenjena", "pepino", "espinaca", "brocoli", "aguacate", "fruta", "verdura", "puerro", "champinon", "judia verde"),
        "Carne y pescado" to listOf("pollo", "ternera", "cerdo", "carne", "filete", "hamburguesa", "salchicha", "jamon", "chorizo", "pavo", "pescado", "merluza", "salmon",
            "atun fresco", "bacalao", "gamba", "langostino", "calamar", "mejillon", "lomo", "costilla", "picada"),
        "Lácteos y huevos" to listOf("leche", "yogur", "queso", "mantequilla", "nata", "huevo", "huevos", "kefir", "requeson", "batido"),
        "Panadería" to listOf("pan", "barra", "baguette", "croissant", "magdalena", "bolleria", "tostada", "pan de molde"),
        "Despensa" to listOf("arroz", "pasta", "macarron", "espagueti", "harina", "azucar", "sal", "aceite", "vinagre", "lenteja", "garbanzo", "alubia", "atun", "tomate frito",
            "cafe", "te", "cacao", "galleta", "cereal", "conserva", "especia", "caldo", "mermelada", "miel", "chocolate", "legumbre", "tortilla"),
        "Congelados" to listOf("congelado", "helado", "pizza", "guisantes congelados", "croqueta", "varitas"),
        "Bebidas" to listOf("agua", "zumo", "refresco", "cola", "cerveza", "vino", "gaseosa", "tonica", "bebida"),
        "Limpieza" to listOf("detergente", "suavizante", "lejia", "friegasuelos", "lavavajillas", "bayeta", "estropajo", "papel cocina", "bolsa basura", "limpiador", "fregona", "jabon platos"),
        "Higiene" to listOf("champu", "gel", "desodorante", "pasta de dientes", "dentifrico", "cepillo", "papel higienico", "compresa", "tampon", "maquinilla", "crema", "colonia", "jabon"),
        "Bebé y mascotas" to listOf("panal", "toallita", "pienso", "comida gato", "comida perro", "arena gato", "potito"),
    )

    /** Pasillo probable: el del historial si ya se compró, si no por palabras. */
    fun aisle(name: String, history: List<ShopHist> = emptyList()): String {
        val n = Norm.text(name)
        history.firstOrNull { Norm.text(it.name) == n && it.aisle.isNotBlank() }?.let { return it.aisle }
        val w = " $n "
        var best: Pair<String, Int>? = null
        for ((a, kws) in words) for (k in kws) {
            val kn = Norm.text(k)
            if (w.contains(" $kn ") || w.contains(" ${kn}s ") || w.contains(" ${kn}es ")) if (best == null || kn.length > best.second) best = a to kn.length
        }
        return best?.first ?: "Otros"
    }

    /** Pasillo con el que se agrupa un producto: el guardado si es uno de [aisles]; si no (vacío o de otra versión), el probable. */
    fun aisleOf(item: ShoppingItem, history: List<ShopHist> = emptyList()): String =
        item.aisle.takeIf { it in aisles } ?: aisle(item.title, history)

    /** Sugerencias al escribir: favoritos y lo más comprado que empiece (o contenga) lo escrito y no esté ya en la lista. */
    fun suggest(text: String, d: AppData, limit: Int = 6): List<String> {
        val q = Norm.text(text)
        val pending = d.shopping.filter { !it.done }.map { Norm.text(it.title) }.toSet()
        val pool = (d.shopFavs.map { it to Int.MAX_VALUE } + d.shopHistory.map { it.name to it.count })
            .groupBy { Norm.text(it.first) }.map { (_, l) -> l.maxBy { it.second } }
            .filter { Norm.text(it.first) !in pending }
        val hits = if (q.isEmpty()) pool else pool.filter { Norm.text(it.first).startsWith(q) || Norm.text(it.first).contains(" $q") }
        return hits.sortedByDescending { it.second }.map { it.first }.take(limit)
    }

    /**
     * Anota en el historial un producto comprado. 9-dic (segunda ronda): si se compra dos veces el mismo día, el día se apunta
     * dos veces (antes una sola), para que deshacer una de las dos ([forget]) no borre la otra, que sí fue real. «Quizá
     * necesites» cuenta los días sin repetir, así que no cambia.
     */
    fun remember(h: List<ShopHist>, item: ShoppingItem, now: Long): List<ShopHist> {
        val n = Norm.text(item.title)
        val old = h.firstOrNull { Norm.text(it.name) == n }
        val dates = ((old?.dates ?: emptyList()) + Format.dayOf(now)).sorted().takeLast(MAX_DATES)
        val next = ShopHist(item.title.trim(), item.aisle.ifBlank { old?.aisle.orEmpty() }, (old?.count ?: 0) + 1, now, dates)
        return (listOf(next) + h.filter { Norm.text(it.name) != n }).take(300)
    }

    /**
     * Deshace [remember] al desmarcar un producto que se marcó por error (revisión 9-dic): antes la compra se quedaba en el
     * historial y «Quizá necesites» y «Sueles comprar» contaban una compra que no hubo. Solo se toca si la última compra
     * apuntada es justo la de [item] (su [ShoppingItem.doneAt]); si era la única, el producto sale del historial.
     */
    fun forget(h: List<ShopHist>, item: ShoppingItem): List<ShopHist> {
        val at = item.doneAt ?: return h
        val n = Norm.text(item.title)
        val day = Format.dayOf(at)
        // También vale si ya se deshizo otra compra de ese mismo día (entonces [ShopHist.last] es el inicio de ese día).
        val old = h.firstOrNull { Norm.text(it.name) == n && (it.last == at || it.last == dayStart(day)) } ?: return h
        if (old.count <= 1) return h.filter { it !== old }
        // Se quita UNA vez el día (9-dic, segunda ronda): antes se quitaban todas y, con dos compras el mismo día, se perdía la real.
        val i = old.dates.lastIndexOf(day)
        val prev = if (i >= 0) old.dates.filterIndexed { k, _ -> k != i } else old.dates
        // La compra anterior no guarda su hora: se usa el inicio de su día (solo sirve para ordenar).
        val last = prev.lastOrNull()?.let(::dayStart) ?: 0L
        return h.map { if (it === old) it.copy(count = it.count - 1, dates = prev, last = last) else it }
    }

    private fun dayStart(iso: String): Long? = Days.parse(iso)?.let { Time.millis(kotlinx.datetime.LocalDateTime(it, kotlinx.datetime.LocalTime(0, 0))) }

    /** Junta los días de compra de dos historiales: cada día, tantas veces como en el que más (sin duplicar al importar dos veces). */
    internal fun mergeDates(a: List<String>, b: List<String>): List<String> {
        val ca = a.groupingBy { it }.eachCount(); val cb = b.groupingBy { it }.eachCount()
        return (ca.keys + cb.keys).sorted().flatMap { d -> List(maxOf(ca[d] ?: 0, cb[d] ?: 0)) { d } }.takeLast(MAX_DATES)
    }
}

/** Recetas y despensa: qué se puede cocinar y qué falta. */
object Cook {
    private val units = setOf("g", "gr", "gramos", "kg", "ml", "l", "litro", "litros", "cl", "cucharada", "cucharadas", "cucharadita", "cucharaditas", "taza", "tazas",
        "vaso", "vasos", "pizca", "puñado", "punado", "diente", "dientes", "lata", "latas", "paquete", "sobre", "unidad", "unidades", "uds", "ud", "chorro", "rama", "hoja", "hojas")
    private val filler = setOf("de", "del", "la", "el", "los", "las", "un", "una", "unos", "unas", "al", "y", "o", "a", "gusto", "opcional", "fresco", "fresca", "picado", "picada", "grande", "pequeño", "pequeno", "mediano", "mediana")

    /** «200 g de harina de trigo» → «harina trigo». */
    fun key(line: String): String {
        val w = Norm.words(line.substringBefore('(').substringBefore(','))
            .filter { it !in units && it !in filler && !it.any(Char::isDigit) && it.length > 1 }
        return w.take(3).joinToString(" ")
    }

    fun ingredients(recipe: Rec): List<String> = recipe.place.lines().map { it.trim().trimStart('-', '•', '*', ' ') }.filter { it.isNotBlank() }

    // Revisión 9-dic: la comparación con la despensa es la de Android (`Ingredients` de core-organize). Antes bastaba con que
    // coincidiera la primera palabra («pan rallado» valía con «Pan de molde») y «nueces» no era «nuez».
    private val parens = Regex("\\([^)]*\\)")
    private val numberToken = Regex("^(\\d+([.,]\\d+)?|\\d+/\\d+|[½¼¾⅓⅔]|un|una|unos|unas|medio|media)$")
    private val leadingNumber = Regex("^(\\d+([.,]\\d+)?|\\d+/\\d+)([a-z]+)$")
    /** Unidades que se quitan al principio de una línea (las de Android). */
    private val unitWords = setOf("g", "gr", "grs", "gramo", "gramos", "kg", "kilo", "kilos", "mg", "ml", "cl", "dl", "l", "litro", "litros",
        "cucharada", "cucharadas", "cucharadita", "cucharaditas", "cda", "cdas", "cdta", "cdtas", "taza", "tazas", "vaso", "vasos",
        "pizca", "pizcas", "puñado", "punado", "puñados", "punados", "chorro", "chorrito", "diente", "dientes", "lata", "latas",
        "sobre", "sobres", "paquete", "paquetes", "bote", "botes", "unidad", "unidades", "ud", "uds", "rodaja", "rodajas",
        "loncha", "lonchas", "rama", "ramas", "hoja", "hojas", "manojo", "trozo", "trozos", "tarrina", "brick", "bricks")
    private val stopWords = setOf("de", "del", "la", "el", "las", "los", "en", "con", "y", "o", "a", "al", "para")

    /**
     * Palabras significativas de un ingrediente o producto, como `Ingredients.words` de Android: sin lo que va entre paréntesis
     * ni detrás de una coma, sin cantidades ni unidades al principio, sin tildes y en singular («2 cucharadas de aceite de
     * oliva» → [aceite, oliva]; «100g de nueces» → [nuez]; «Sal al gusto» → [sal]).
     */
    fun words(text: String): List<String> {
        var t = text.replace(parens, " ")
        // Hasta la primera coma que no va seguida de una cifra («1,5 kg» sigue; «Tomates, maduros» se corta).
        val cut = t.indices.firstOrNull { i -> t[i] == ',' && (i + 1 >= t.length || !t[i + 1].isDigit()) }
        if (cut != null) t = t.substring(0, cut)
        t = t.substringBefore(':')
        val base = TextNorm.normalize(t).map { c -> if (c.isLetterOrDigit() || c in "/.,½¼¾⅓⅔ ") c else ' ' }.joinToString("")
        val tokens = base.split(' ').filter { it.isNotBlank() }.toMutableList()
        while (tokens.isNotEmpty()) {
            val w = tokens.first().trimEnd('.')
            val lead = leadingNumber.matchEntire(w)
            when {
                numberToken.matches(w) -> tokens.removeAt(0)
                lead != null && lead.groupValues[3] in unitWords -> tokens.removeAt(0)
                w in unitWords || w in stopWords -> tokens.removeAt(0)
                else -> break
            }
        }
        val rest = tokens.joinToString(" ").removeSuffix(" al gusto").removeSuffix(" opcional").trim()
        return rest.split(' ').map { it.trim('.', ',') }.filter { it.isNotBlank() && it !in stopWords && !numberToken.matches(it) }.map(::singular)
    }

    /** Singular simple en español, como Android: «limones» → «limon», «nueces» → «nuez», «huevos» → «huevo». */
    internal fun singular(w: String) = when {
        w.length > 4 && w.endsWith("ces") -> w.dropLast(3) + "z"
        w.length > 4 && w.endsWith("es") && w[w.length - 3] in "lrndjy" -> w.dropLast(2)
        w.length > 3 && w.endsWith("s") && !w.endsWith("ss") -> w.dropLast(1)
        else -> w
    }

    /**
     * ¿Es lo mismo? Como `Ingredients.matches` de Android: todas las palabras de uno están en el otro («arroz» con «Arroz
     * bomba», «aceite de oliva» con «Aceite»), pero no «pan rallado» con «Pan de molde».
     */
    fun same(ingredient: String, product: String): Boolean {
        val a = words(ingredient).toSet(); val b = words(product).toSet()
        if (a.isEmpty() || b.isEmpty()) return false
        return a.containsAll(b) || b.containsAll(a)
    }

    /** ¿Hay en casa algo que valga para este ingrediente? */
    fun have(ingredient: String, pantry: List<String>): Boolean = pantry.any { same(ingredient, it) }

    data class Match(val recipe: Rec, val have: List<String>, val missing: List<String>) {
        val total: Int get() = have.size + missing.size
        /** Porcentaje de ingredientes que hay (0–100, hacia abajo), como `RecipeCoverage.percent` de Android. */
        val percent: Int get() = if (total == 0) 0 else have.size * 100 / total
    }

    /** «¿Qué puedo cocinar?» como Android: más porcentaje primero; a igualdad, menos faltantes y por nombre. Sin ingredientes no salen. */
    fun matches(records: List<Rec>): List<Match> {
        val pantry = records.filter { it.kind == "pantry" && !it.done }.map { it.title }
        return records.filter { it.kind == "recipe" }.map { r ->
            val (h, m) = ingredients(r).partition { have(it, pantry) }
            Match(r, h, m)
        }.filter { it.total > 0 }.sortedWith(compareByDescending<Match> { it.percent }.thenBy { it.missing.size }.thenBy { Norm.text(it.recipe.title) })
    }

    /** Ingredientes que faltan para los platos del menú entre [from] y 7 días después, sin repetir los que ya están en la lista. */
    fun missingForMenu(d: AppData, from: LocalDate): List<String> {
        val to = from.plus(6, DateTimeUnit.DAY).toString()
        val meals = d.records.filter { it.kind == "meal" && it.date != null && it.date >= from.toString() && it.date <= to }
        val byTitle = d.records.filter { it.kind == "recipe" }.associateBy { Norm.text(it.title) }
        val pantry = d.records.filter { it.kind == "pantry" && !it.done }.map { it.title }
        val inList = d.shopping.filter { !it.done }.map { it.title }
        val out = linkedMapOf<String, String>()
        for (m in meals) {
            val recipe = byTitle[Norm.text(m.title)] ?: continue
            for (i in ingredients(recipe)) {
                // Como `Recipes.missingForMenu` de Android: «2 tomates» y «1 tomate» son lo mismo (antes salían los dos), y lo que
                // ya está pendiente en la lista no se repite.
                val k = words(i).joinToString(" ")
                if (k.isEmpty() || have(i, pantry) || inList.any { same(i, it) }) continue
                if (out.keys.none { it == k || same(it, k) }) out[k] = i
            }
        }
        return out.values.toList()
    }
}

/** Suministros: consumo medio y previsión a partir de las lecturas del contador. */
object Supplies {
    data class Forecast(val type: String, val perDay: Double, val monthlyUnits: Double, val monthlyCents: Long?, val lastDate: String, val readings: Int)

    fun forecast(records: List<Rec>): List<Forecast> =
        records.filter { it.kind == "supply" }.groupBy { it.status.ifBlank { "Luz" } }.mapNotNull { (type, rs) ->
            val s = rs.filter { it.number != null && it.date != null }.sortedBy { it.date }
            if (s.size < 2) return@mapNotNull null
            // Como `Supplies.periods` de Android: tramos entre lecturas seguidas. Se salta el tramo que acaba en una lectura con
            // «contador cambiado» (no se sabe lo que marcó el viejo al final), los de 0 días y los que bajan sin esa marca.
            val periods = s.zipWithNext().mapNotNull { (a, b) ->
                val days = Days.since(a.date, Days.parse(b.date)!!) ?: 0
                val used = b.number!! - a.number!!
                if (MeterChange.changed(b) || days <= 0 || used < 0) null else used to days
            }
            val days = periods.sumOf { it.second }
            if (days <= 0) return@mapNotNull null
            val perDay = periods.sumOf { it.first } / days
            // Un mes de 365/12 días, como `Supplies.monthlyForecast` de Android.
            val monthly = perDay * SupplyKinds.MONTH_DAYS
            val price = s.last().target ?: s.mapNotNull { it.target }.lastOrNull()
            val fixed = s.last().amountCents ?: s.mapNotNull { it.amountCents }.lastOrNull() ?: 0
            Forecast(type, perDay, monthly, price?.let { SupplyKinds.cents(monthly * it) + fixed }, s.last().date!!, s.size)
        }
}
