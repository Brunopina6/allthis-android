package com.allthis.core.organize

/**
 * Páginas escritas por el usuario para sacarlas de un PDF: «1-3, 5, 8-» (8 hasta el final) o «-2» (hasta la 2).
 * Devuelve índices desde 0, en el orden escrito y sin repetir, o un mensaje claro si algo no cuadra.
 */
object PageRanges {
    sealed interface Result {
        data class Ok(val pages: List<Int>) : Result
        data class Error(val message: String) : Result
    }

    fun parse(text: String, pageCount: Int): Result {
        if (pageCount <= 0) return Result.Error("El PDF no tiene páginas")
        val parts = text.replace(';', ',').replace('–', '-').replace('—', '-').split(',').map { it.replace(" ", "") }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return Result.Error("Escribe qué páginas quieres, por ejemplo 1-3, 5")
        val out = LinkedHashSet<Int>()
        for (p in parts) {
            val range = if ('-' in p) {
                val (a, b) = p.split('-', limit = 2)
                val from = if (a.isEmpty()) 1 else a.toIntOrNull() ?: return Result.Error("«$p» no es un intervalo válido")
                val to = if (b.isEmpty()) pageCount else b.toIntOrNull() ?: return Result.Error("«$p» no es un intervalo válido")
                if (from > to) return Result.Error("En «$p» la primera página es mayor que la última")
                from..to
            } else {
                val n = p.toIntOrNull() ?: return Result.Error("«$p» no es un número de página")
                n..n
            }
            if (range.first < 1 || range.last > pageCount) {
                return Result.Error(if (pageCount == 1) "El PDF solo tiene 1 página" else "El PDF tiene $pageCount páginas: «$p» se sale")
            }
            range.forEach { out += it - 1 }
        }
        return Result.Ok(out.toList())
    }
}
