package com.allthis.core.devicetools

/**
 * Lector JSON mínimo (objetos, listas, textos, números, true/false/null) para el catálogo local de optimización.
 * Sin dependencias para que core-devicetools siga siendo JVM puro y se pruebe tal cual. Profundidad y tamaño limitados.
 */
object MiniJson {
    class ParseException(msg: String) : Exception(msg)

    fun parse(text: String): Any? {
        if (text.length > 1_000_000) throw ParseException("Catálogo demasiado grande")
        val p = P(text)
        val v = p.value(0)
        p.ws()
        if (p.i != text.length) throw ParseException("Texto sobrante en ${p.i}")
        return v
    }

    private class P(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun fail(m: String): Nothing = throw ParseException("$m en $i")

        fun value(depth: Int): Any? {
            if (depth > 32) fail("Demasiado anidado")
            ws()
            if (i >= s.length) fail("Fin inesperado")
            return when (s[i]) {
                '{' -> obj(depth)
                '[' -> arr(depth)
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> num()
            }
        }

        fun lit(w: String, v: Any?): Any? { if (!s.startsWith(w, i)) fail("Valor no válido"); i += w.length; return v }

        fun num(): Number {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            val t = s.substring(start, i)
            return t.toLongOrNull() ?: t.toDoubleOrNull() ?: fail("Número no válido")
        }

        fun str(): String {
            i++ // "
            val sb = StringBuilder()
            while (true) {
                if (i >= s.length) fail("Texto sin cerrar")
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= s.length) fail("Escape incompleto")
                        when (val e = s[i++]) {
                            '"', '\\', '/' -> sb.append(e)
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000C'); 'n' -> sb.append('\n'); 'r' -> sb.append('\r'); 't' -> sb.append('\t')
                            'u' -> { if (i + 4 > s.length) fail("Escape incompleto"); sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                            else -> fail("Escape no válido")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        fun arr(depth: Int): List<Any?> {
            i++
            val out = mutableListOf<Any?>()
            ws(); if (i < s.length && s[i] == ']') { i++; return out }
            while (true) {
                out += value(depth + 1); ws()
                if (i >= s.length) fail("Lista sin cerrar")
                when (s[i++]) { ',' -> continue; ']' -> return out; else -> fail("Se esperaba , o ]") }
            }
        }

        fun obj(depth: Int): Map<String, Any?> {
            i++
            val out = LinkedHashMap<String, Any?>()
            ws(); if (i < s.length && s[i] == '}') { i++; return out }
            while (true) {
                ws(); if (i >= s.length || s[i] != '"') fail("Se esperaba una clave")
                val k = str(); ws()
                if (i >= s.length || s[i++] != ':') fail("Se esperaba :")
                out[k] = value(depth + 1); ws()
                if (i >= s.length) fail("Objeto sin cerrar")
                when (s[i++]) { ',' -> continue; '}' -> return out; else -> fail("Se esperaba , o }") }
            }
        }
    }
}
