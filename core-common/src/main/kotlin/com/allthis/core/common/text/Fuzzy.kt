package com.allthis.core.common.text

/** Tolerancia a errores de escritura para el buscador (sin IA, 100 % local). */
object Fuzzy {
    fun distance(a: String, b: String, max: Int = Int.MAX_VALUE): Int {
        if (a == b) return 0
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                // Transposición adyacente (Damerau): «cumpelaños» → «cumpleaños».
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) cur[j] = minOf(cur[j], prev[j - 1])
                rowMin = minOf(rowMin, cur[j])
            }
            if (rowMin > max) return max + 1
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }

    /** Errores tolerados según la longitud del término. */
    fun allowedErrors(term: String): Int = when {
        term.length <= 3 -> 0
        term.length <= 6 -> 1
        else -> 2
    }

    /**
     * Corrige [term] con la palabra más cercana del [vocabulary] (que puede empezar por ella).
     * Devuelve null si no hay ninguna dentro del margen.
     */
    fun correct(term: String, vocabulary: Collection<String>): String? {
        val max = allowedErrors(term)
        if (max == 0) return null
        var best: String? = null
        var bestD = max + 1
        for (w in vocabulary) {
            if (w.length < term.length - max) continue
            val candidate = if (w.length > term.length + max) w.substring(0, term.length) else w
            val d = distance(term, candidate, max)
            if (d < bestD || (d == bestD && best != null && w.length < best.length)) { best = w; bestD = d }
        }
        return best?.takeIf { bestD in 1..max }
    }
}
