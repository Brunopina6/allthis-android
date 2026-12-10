package com.allthis.ios.data

/**
 * Traductor del iPhone: usa la traducción de Apple (en el propio iPhone; cada idioma se descarga una vez y después funciona sin
 * Internet, y el texto no sale del teléfono). iOS pide descargar el idioma la primera vez que hace falta.
 */
expect object Translator {
    /** [from] null = que lo detecte. [onResult] recibe (traducción, null) o (null, motivo), siempre en el hilo principal. */
    fun translate(text: String, from: String?, to: String, onResult: (String?, String?) -> Unit)
    /** Idioma probable del texto (código como los de [Languages]) o null. */
    fun detect(text: String): String?
}

/** Idiomas del traductor: los de la traducción de Apple y, aparte, catalán y gallego ([TranslateRoute.notApple]). */
object Languages {
    val all: List<Pair<String, String>> = listOf(
        "es" to "Español", "en" to "Inglés", "fr" to "Francés", "de" to "Alemán", "it" to "Italiano", "pt" to "Portugués",
        "nl" to "Neerlandés", "pl" to "Polaco", "ru" to "Ruso", "uk" to "Ucraniano", "tr" to "Turco", "ar" to "Árabe",
        "zh-Hans" to "Chino simplificado", "zh-Hant" to "Chino tradicional", "ja" to "Japonés", "ko" to "Coreano",
        "hi" to "Hindi", "id" to "Indonesio", "th" to "Tailandés", "vi" to "Vietnamita",
        // 10-dic (plan 3.7): Apple no los traduce en iOS 27; van con un traductor extra o en línea ([TranslateRoute]).
        "ca" to "Catalán", "gl" to "Gallego",
    )
    fun name(code: String?): String = all.firstOrNull { it.first == code }?.second ?: code.orEmpty()

    /** «en-US» → «en», «zh-Hans-CN» → «zh-Hans»; null si no es uno de los nuestros. */
    fun normalize(code: String?): String? {
        if (code.isNullOrBlank()) return null
        val c = code.replace('_', '-')
        all.firstOrNull { c.equals(it.first, ignoreCase = true) || c.startsWith(it.first + "-", ignoreCase = true) }?.let { return it.first }
        return when {
            c.startsWith("zh", true) && (c.contains("TW", true) || c.contains("HK", true)) -> "zh-Hant"
            c.startsWith("zh", true) -> "zh-Hans"
            else -> all.firstOrNull { c.substringBefore('-').equals(it.first, ignoreCase = true) }?.first
        }
    }
}
