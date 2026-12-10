package com.allthis.ios.data

// ── ¿Es un cumpleaños? (iPhone 0.14, 10-dic) ──
// Las cuentas atrás de cumpleaños llevan la cápsula de lámpara de lava (ui/LavaCapsules.kt); las demás, la de siempre.

object Birthdays {
    /** Palabras con las que empieza el título de un cumpleaños («Cumpleaños de Ana», «Cumple de la abuela», «¡Feliz cumple!»). */
    private val words = setOf("cumpleaños", "cumpleanos", "cumple", "birthday")

    /**
     * ¿La cuenta atrás [e] es un cumpleaños? Sí si es el cumpleaños de una persona de Familia ([FamilyKind.BIRTHDAY]), si lleva el
     * icono de la tarta («cake», el que pone Familia), si su categoría es «Cumpleaños» o si el título empieza por «Cumpleaños»,
     * «Cumple» o «Feliz cumple». La categoría «Familia» sola no basta: también la llevan aniversarios y santos.
     */
    fun isBirthday(e: CountdownEvent): Boolean =
        e.familyKind == FamilyKind.BIRTHDAY ||
            e.icon == FamilyKind.icon(FamilyKind.BIRTHDAY) ||
            e.category.trim().lowercase().let { it == "cumpleaños" || it == "cumpleanos" } ||
            titleSaysBirthday(e.title)

    /** ¿El título empieza por «Cumpleaños», «Cumple» o «Feliz cumple…» (sin distinguir mayúsculas ni signos delante)? */
    fun titleSaysBirthday(title: String): Boolean {
        val parts = title.trim().lowercase().split(' ', ',', ':', ';', '-', '.', '!', '¡', '?', '¿', '«', '»', '"').filter { it.isNotEmpty() }
        val first = parts.firstOrNull() ?: return false
        val word = if (first == "feliz" || first == "happy") parts.getOrNull(1) ?: return false else first
        return word in words
    }
}
