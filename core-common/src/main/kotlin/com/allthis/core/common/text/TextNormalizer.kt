package com.allthis.core.common.text

import java.text.Normalizer

/** Normaliza texto para búsqueda: minúsculas, sin acentos ni diacríticos, espacios compactados. */
object TextNormalizer {
    private val diacritics = "\\p{Mn}+".toRegex()
    private val spaces = "\\s+".toRegex()

    fun normalize(input: String): String =
        Normalizer.normalize(input, Normalizer.Form.NFD)
            .replace(diacritics, "")
            .lowercase()
            .replace(spaces, " ")
            .trim()

    fun tokens(input: String): List<String> = normalize(input).split(' ').filter { it.isNotBlank() }

    private val nonWord = "[^\\p{L}\\p{Nd}]+".toRegex()

    /** Palabras normalizadas sin signos de puntuación (apto para el índice FTS). */
    fun words(input: String): List<String> = normalize(input).split(nonWord).filter { it.isNotBlank() }

    /** Coincidencia tolerante: todos los tokens de la consulta aparecen (como prefijo de palabra o subcadena). */
    fun matches(haystack: String, query: String): Boolean {
        val h = normalize(haystack)
        return tokens(query).all { h.contains(it) }
    }
}
