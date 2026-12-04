package com.allthis.core.finance

import com.allthis.core.common.text.TextNormalizer

/** Categoría de gasto o ingreso. [colorKey] usa las paletas pastel del sistema de diseño. */
data class CategoryDef(
    val key: String,
    val name: String,
    val colorKey: String,
    val iconKey: String,
    val income: Boolean = false,
    val parentKey: String? = null,
)

object Categories {
    const val OTHER = "otros"
    const val OTHER_INCOME = "otros_ingresos"
    const val TRANSFER = "transferencias"
    const val SUBSCRIPTIONS = "suscripciones"
    const val PAYROLL = "nomina"
    const val LOANS = "prestamos"

    /** Categorías iniciales (editables: el usuario puede renombrar, añadir subcategorías o archivarlas). */
    val builtin: List<CategoryDef> = listOf(
        CategoryDef("supermercados", "Supermercados", "sage", "cart"),
        CategoryDef("alimentacion", "Alimentación", "yellow", "food"),
        CategoryDef("gasolineras", "Gasolineras", "peach", "fuel"),
        CategoryDef("recarga", "Recarga eléctrica", "teal", "bolt"),
        CategoryDef("estancos", "Estancos", "lavender", "store"),
        CategoryDef("restaurantes", "Restaurantes", "pink", "restaurant"),
        CategoryDef("bares", "Bares", "peach", "bar"),
        CategoryDef("cafeterias", "Cafeterías", "yellow", "coffee"),
        CategoryDef("farmacias", "Farmacias", "teal", "pharmacy"),
        CategoryDef("ropa", "Ropa", "pink", "clothes"),
        CategoryDef("electronica", "Electrónica", "blue", "devices"),
        CategoryDef("online", "Compras por Internet", "blue", "online"),
        CategoryDef("hogar", "Hogar", "sage", "home"),
        CategoryDef("seguros", "Seguros", "lavender", "shield"),
        CategoryDef("transporte", "Transporte", "blue", "transport"),
        CategoryDef(SUBSCRIPTIONS, "Suscripciones", "lavender", "subscriptions"),
        CategoryDef("ocio", "Ocio", "pink", "leisure"),
        CategoryDef("salud", "Salud", "teal", "health"),
        CategoryDef("educacion", "Educación", "yellow", "school"),
        CategoryDef("familia", "Familia", "peach", "family"),
        CategoryDef(LOANS, "Préstamos e hipoteca", "lavender", "bank"),
        CategoryDef(OTHER, "Otros", "sage", "other"),
        CategoryDef(PAYROLL, "Nómina", "sage", "work", income = true),
        CategoryDef("devoluciones", "Devoluciones", "teal", "refund", income = true),
        CategoryDef(OTHER_INCOME, "Otros ingresos", "blue", "income", income = true),
        CategoryDef(TRANSFER, "Transferencias propias", "sage", "transfer"),
    )

    fun byKey(key: String?): CategoryDef? = builtin.firstOrNull { it.key == key }
}

/** Normaliza nombres de comercio para reconocer el mismo comercio escrito de formas distintas. */
object Merchants {
    private val noise = setOf(
        "sl", "sa", "slu", "sau", "sll", "scoop", "s", "l", "u", "cb", "www", "com", "es", "tpv", "pos", "compra", "pago",
        "en", "de", "del", "la", "el", "y", "spain", "espana", "esp", "eur", "visa", "mastercard",
    )

    /** «MERCADONA S.A. 2345 BILBAO» → «mercadona bilbao». */
    fun key(raw: String): String =
        TextNormalizer.words(raw.replace("*", " ").replace(".", ""))
            .filter { it !in noise && !it.all(Char::isDigit) && it.length > 1 }
            .take(4)
            .joinToString(" ")

    /** Primera palabra significativa: sirve para reconocer cadenas con muchos establecimientos. */
    fun brand(raw: String): String = key(raw).substringBefore(' ')

    /** Nombre legible: respeta lo que vino del banco pero sin mayúsculas gritonas ni códigos de terminal. */
    fun display(raw: String): String {
        val cleaned = raw.replace(Regex("\\s{2,}"), " ").replace(Regex("\\b\\d{4,}\\b"), "").trim().trim('*', '-', '.', ',')
        if (cleaned.isEmpty()) return raw.trim()
        val upper = cleaned.count { it.isUpperCase() }
        val letters = cleaned.count { it.isLetter() }.coerceAtLeast(1)
        return if (upper * 10 > letters * 7) {
            cleaned.lowercase().split(' ').joinToString(" ") { w -> if (w.length <= 3 && w in setOf("sl", "sa", "slu")) w.uppercase() else w.replaceFirstChar { it.uppercase() } }
        } else cleaned
    }
}

data class Classification(val categoryKey: String, val learned: Boolean, val confidence: Float)

/**
 * Clasificación por reglas locales (sin IA ni Internet). Prioridad:
 * 1) corrección del usuario para ese comercio; 2) diccionario de comercios y palabras clave; 3) «Otros».
 */
object Classifier {
    private val dictionary: List<Pair<String, List<String>>> = listOf(
        "supermercados" to listOf(
            "mercadona", "carrefour", "eroski", "lidl", "aldi", "dia", "alcampo", "hipercor", "bm", "bm supermercados", "simply",
            "consum", "caprabo", "ahorramas", "condis", "froiz", "gadis", "eroski city", "spar", "supercor", "masymas",
            "hiper", "supermercado", "super", "covirán", "coviran", "family cash", "el corte ingles supermercado",
        ),
        "gasolineras" to listOf("repsol", "cepsa", "moeve", "galp", "bp", "shell", "petronor", "avia", "ballenoil", "plenoil", "petroprix", "gasolinera", "carburantes", "estacion de servicio", "e s "),
        "recarga" to listOf("iberdrola recarga", "zunder", "ionity", "tesla supercharger", "endesa x", "wenea", "electrolinera", "recarga", "easycharger", "powerdot"),
        "estancos" to listOf("estanco", "expendeduria", "tabacos", "tabaco"),
        "farmacias" to listOf("farmacia", "parafarmacia", "farma"),
        "cafeterias" to listOf("cafeteria", "starbucks", "cafe", "coffee", "granier", "pasteleria", "panaderia"),
        "bares" to listOf("bar", "taberna", "cerveceria", "pub", "txoko", "pintxos"),
        "restaurantes" to listOf("restaurante", "rest", "asador", "pizzeria", "burger", "mcdonalds", "telepizza", "kfc", "foster", "vips", "goiko", "sushi", "just eat", "glovo", "uber eats", "deliveroo", "wok"),
        "ropa" to listOf("zara", "bershka", "pull bear", "stradivarius", "mango", "primark", "h m", "hm", "decathlon", "kiabi", "massimo dutti", "oysho", "lefties", "springfield", "cortefiel", "shein", "zalando", "calzados", "zapateria"),
        "electronica" to listOf("mediamarkt", "media markt", "fnac", "pccomponentes", "apple", "xiaomi", "samsung", "worten", "phone house"),
        "online" to listOf("amazon", "amzn", "aliexpress", "ebay", "paypal", "temu", "wallapop", "vinted", "miravia"),
        "hogar" to listOf("ikea", "leroy merlin", "bricomart", "brico", "bauhaus", "ferreteria", "conforama", "jysk", "maisons du monde", "aki"),
        "seguros" to listOf("seguro", "seguros", "mapfre", "mutua", "allianz", "axa", "linea directa", "generali", "sanitas", "adeslas", "dkv", "zurich", "reale"),
        "transporte" to listOf("renfe", "bizkaibus", "metro bilbao", "metro", "bilbobus", "euskotren", "tmb", "emt", "alsa", "uber", "cabify", "bolt", "taxi", "iryo", "ouigo", "vueling", "iberia", "ryanair", "parking", "aparcamiento", "peaje", "autopista", "bidegi", "telepeaje", "via t"),
        Categories.SUBSCRIPTIONS to listOf("netflix", "spotify", "hbo", "max", "disney", "prime video", "amazon prime", "youtube premium", "apple com bill", "icloud", "google one", "google play", "chatgpt", "openai", "claude", "anthropic", "dazn", "movistar plus", "filmin", "audible", "patreon"),
        "ocio" to listOf("cine", "cines", "yelmo", "kinepolis", "teatro", "entradas", "ticketmaster", "steam", "playstation", "nintendo", "xbox", "museo", "gimnasio", "gym", "basic fit", "mcfit", "viva gym", "dreamfit"),
        "salud" to listOf("clinica", "dentista", "dental", "optica", "fisioterapia", "hospital", "medico", "laboratorio", "veterinario"),
        "educacion" to listOf("academia", "colegio", "universidad", "libreria", "escuela", "udemy", "coursera", "matricula"),
        "familia" to listOf("guarderia", "jugueteria", "toys", "bebe", "imaginarium"),
        "alimentacion" to listOf("fruteria", "carniceria", "pescaderia", "charcuteria", "mercado", "alimentacion", "ultramarinos", "herboristeria"),
    )

    private val compiled: List<Pair<String, List<List<String>>>> =
        dictionary.map { (cat, kws) -> cat to kws.map { TextNormalizer.words(it) } }

    /** [learned]: correcciones previas del usuario (clave de comercio → categoría). */
    fun classify(merchant: String, learned: Map<String, String> = emptyMap(), type: TxType = TxType.EXPENSE): Classification {
        when (type) {
            TxType.TRANSFER -> return Classification(Categories.TRANSFER, false, 1f)
            TxType.REFUND -> return Classification("devoluciones", false, 0.9f)
            TxType.INCOME -> {
                val w = TextNormalizer.words(merchant)
                return if ("nomina" in w || "salario" in w) Classification(Categories.PAYROLL, false, 0.9f) else Classification(Categories.OTHER_INCOME, false, 0.5f)
            }
            TxType.EXPENSE -> Unit
        }
        val key = Merchants.key(merchant)
        if (key.isNotEmpty()) {
            learned[key]?.let { return Classification(it, true, 1f) }
            // Misma cadena en otra ciudad u otro establecimiento: «mercadona bilbao» ↔ «mercadona getxo».
            val brand = Merchants.brand(merchant)
            learned.entries.firstOrNull { it.key.substringBefore(' ') == brand && brand.length >= 4 }?.let { return Classification(it.value, true, 0.85f) }
        }
        val words = TextNormalizer.words(merchant)
        var best: Pair<String, Int>? = null
        for ((cat, kws) in compiled) {
            for (kw in kws) {
                if (containsSequence(words, kw)) {
                    val score = kw.sumOf { it.length }
                    if (best == null || score > best.second) best = cat to score
                }
            }
        }
        return best?.let { Classification(it.first, false, if (it.second >= 5) 0.8f else 0.6f) } ?: Classification(Categories.OTHER, false, 0f)
    }

    private fun containsSequence(words: List<String>, seq: List<String>): Boolean {
        if (seq.isEmpty() || seq.size > words.size) return false
        for (i in 0..words.size - seq.size) if ((seq.indices).all { words[i + it] == seq[it] }) return true
        return false
    }
}
