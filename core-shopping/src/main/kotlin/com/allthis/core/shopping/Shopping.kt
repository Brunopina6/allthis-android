package com.allthis.core.shopping

import com.allthis.core.common.text.TextNormalizer
import com.allthis.core.finance.PriceMath
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToLong

/** Secciones del supermercado para ordenar la lista (por palabras clave; el usuario puede cambiarla). */
enum class Aisle(val label: String, val words: List<String>) {
    FRUIT("Fruta y verdura", listOf("manzana", "platano", "naranja", "pera", "uva", "fresa", "limon", "tomate", "lechuga", "cebolla", "patata", "zanahoria", "pimiento", "calabacin", "ajo", "aguacate", "fruta", "verdura", "kiwi", "melon", "sandia", "espinaca", "brocoli", "pepino", "mandarina", "melocoton")),
    BAKERY("Panadería", listOf("pan", "barra", "baguette", "bolleria", "croissant", "magdalena", "tostada", "bizcocho")),
    DAIRY("Lácteos y huevos", listOf("leche", "yogur", "queso", "mantequilla", "nata", "huevo", "huevos", "kefir", "batido")),
    MEAT("Carne", listOf("pollo", "ternera", "cerdo", "carne", "filete", "hamburguesa", "salchicha", "chuleta", "pavo", "cordero", "jamon", "chorizo", "embutido", "lomo", "bacon")),
    FISH("Pescado", listOf("pescado", "merluza", "salmon", "atun", "bacalao", "gamba", "langostino", "sardina", "boqueron", "calamar", "mejillon")),
    PANTRY("Despensa", listOf("arroz", "pasta", "macarron", "espagueti", "lenteja", "garbanzo", "alubia", "harina", "azucar", "sal", "aceite", "vinagre", "tomate frito", "conserva", "cafe", "te", "cacao", "galleta", "cereal", "miel", "mermelada", "especia", "caldo")),
    FROZEN("Congelados", listOf("congelado", "helado", "pizza", "croqueta", "guisante")),
    DRINKS("Bebidas", listOf("agua", "zumo", "refresco", "cerveza", "vino", "cola", "gaseosa", "tonica", "bebida")),
    CLEANING("Limpieza", listOf("detergente", "suavizante", "lejia", "friegasuelos", "lavavajillas", "estropajo", "bayeta", "bolsa basura", "limpiador", "papel cocina", "servilleta")),
    HYGIENE("Higiene", listOf("champu", "gel", "jabon", "pasta dientes", "dentifrico", "cepillo", "desodorante", "papel higienico", "compresa", "tampon", "maquinilla", "crema", "colonia", "panal", "toallita")),
    PETS("Mascotas", listOf("pienso", "comida perro", "comida gato", "arena gato", "mascota")),
    OTHER("Otros", emptyList());

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.name == key } ?: OTHER

        fun guess(name: String): Aisle {
            val n = " " + TextNormalizer.normalize(name) + " "
            // Coincidencias de varias palabras primero (p. ej. «tomate frito» antes que «tomate»).
            return entries.flatMap { a -> a.words.map { a to it } }.sortedByDescending { it.second.length }
                .firstOrNull { (_, w) -> n.contains(" $w ") || n.contains(" ${w}s ") || n.contains(" ${w}es ") }?.first ?: OTHER
        }
    }
}

data class ParsedItem(val name: String, val quantity: String)

object ShoppingText {
    private val leadingQty = Regex("^(\\d+(?:[.,]\\d+)?)\\s*(kg|g|gr|l|lt|litros?|ml|uds?|unidades?|paquetes?|latas?|botellas?|docenas?|x)?\\s+(?:de\\s+)?(.+)$", RegexOption.IGNORE_CASE)
    private val trailingQty = Regex("^(.+?)\\s*(?:x\\s*(\\d+)|(\\d+)\\s*(?:uds?|unidades?))$", RegexOption.IGNORE_CASE)

    /** «2 kg de manzanas» → (Manzanas, 2 kg); «leche x3» → (Leche, 3); «pan» → (Pan, ""). */
    fun parse(input: String): ParsedItem? {
        val t = input.trim().trimEnd('.', ',', ';')
        if (t.isBlank()) return null
        leadingQty.matchEntire(t)?.let { m ->
            val unit = m.groupValues[2].lowercase().let { if (it == "x") "" else it }
            return ParsedItem(cap(m.groupValues[3]), listOf(m.groupValues[1], unit).filter { it.isNotBlank() }.joinToString(" "))
        }
        trailingQty.matchEntire(t)?.let { m -> return ParsedItem(cap(m.groupValues[1]), m.groupValues[2].ifBlank { m.groupValues[3] }) }
        return ParsedItem(cap(t), "")
    }

    /** Varias cosas de una vez: «leche, pan y 2 kg de manzanas» o una por línea. */
    fun parseMany(input: String): List<ParsedItem> =
        input.split('\n', ',', ';').flatMap { it.split(Regex("\\s+y\\s+")) }.mapNotNull(::parse).distinctBy { key(it.name) }

    fun key(name: String): String = PriceMath.productKey(name).ifBlank { TextNormalizer.normalize(name) }.let(::singular)

    private fun singular(k: String) = k.split(' ').joinToString(" ") { w ->
        when {
            w.length > 4 && w.endsWith("es") && !w.endsWith("ses") -> w.dropLast(2).let { if (it.endsWith("on") || it.endsWith("or") || it.endsWith("al")) it else w.dropLast(1) }
            w.length > 3 && w.endsWith("s") -> w.dropLast(1)
            else -> w
        }
    }

    private fun cap(s: String) = s.trim().replaceFirstChar { it.uppercase() }
}

/** Compra registrada (de la propia lista o de un ticket) para aprender la frecuencia. */
data class Purchase(val productKey: String, val name: String, val date: LocalDate)

data class Suggestion(val productKey: String, val name: String, val everyDays: Int, val lastBought: LocalDate, val dueOn: LocalDate)

object ShoppingSuggestions {
    /**
     * «Quizá necesites»: productos comprados al menos 3 veces con una frecuencia estable cuya próxima compra
     * prevista ya llegó y que no están en la lista. Solo se SUGIEREN: nunca se añaden solos.
     */
    fun suggest(history: List<Purchase>, onList: Set<String>, today: LocalDate, max: Int = 8): List<Suggestion> =
        history.groupBy { it.productKey }.mapNotNull { (key, list) ->
            if (key in onList || key.isBlank()) return@mapNotNull null
            val dates = list.map { it.date }.distinct().sorted()
            if (dates.size < 3) return@mapNotNull null
            val gaps = dates.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b).toInt() }.filter { it > 0 }
            if (gaps.isEmpty()) return@mapNotNull null
            val median = gaps.sorted()[gaps.size / 2]
            if (median > 60) return@mapNotNull null
            val due = dates.last().plusDays(median.toLong())
            if (due.isAfter(today)) return@mapNotNull null
            Suggestion(key, list.maxByOrNull { it.date }!!.name, median, dates.last(), due)
        }.sortedBy { it.dueOn }.take(max)
}

/** Último precio conocido de un producto en una tienda (de tus tickets). */
data class KnownPrice(val productKey: String, val store: String, val unitCents: Long, val date: LocalDate)

data class Estimate(val totalCents: Long, val pricedItems: Int, val unpricedItems: Int, val bestStore: String?, val bestStoreCents: Long?, val byStore: Map<String, Long>)

object ShoppingEstimate {
    /** Precios que corresponden a un producto de la lista: misma clave o la clave de la lista contenida en la del ticket. */
    fun pricesFor(key: String, prices: List<KnownPrice>): List<KnownPrice> {
        val words = key.split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return prices.filter { p -> p.productKey == key || words.all { w -> p.productKey.split(' ').any { it.startsWith(w) } } }
    }

    /**
     * Estimación con TUS últimos precios: total con el último precio visto de cada producto y la tienda donde
     * saldría más barata la cesta (solo entre tiendas con precio para todos los productos con precio conocido).
     */
    fun estimate(keys: List<String>, prices: List<KnownPrice>): Estimate {
        var total = 0L; var priced = 0
        val perStore = HashMap<String, MutableMap<String, Long>>()
        for (k in keys) {
            val ps = pricesFor(k, prices)
            if (ps.isEmpty()) continue
            priced++
            total += ps.maxByOrNull { it.date }!!.unitCents
            ps.groupBy { it.store }.forEach { (store, l) -> perStore.getOrPut(store) { HashMap() }[k] = l.maxByOrNull { it.date }!!.unitCents }
        }
        val pricedKeys = keys.filter { pricesFor(it, prices).isNotEmpty() }.toSet()
        val complete = perStore.filter { it.value.keys.containsAll(pricedKeys) && pricedKeys.isNotEmpty() }.mapValues { it.value.values.sum() }
        val best = complete.minByOrNull { it.value }
        return Estimate(total, priced, keys.size - priced, best?.key, best?.value, complete)
    }

    fun perUnitText(cents: Long) = (cents / 100.0).let { String.format(java.util.Locale.forLanguageTag("es-ES"), "%.2f €", it) }
    @Suppress("unused") private fun round(d: Double) = d.roundToLong()
}
