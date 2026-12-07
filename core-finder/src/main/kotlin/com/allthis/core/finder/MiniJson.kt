package com.allthis.core.finder

/**
 * JSON mínimo sin dependencias (JVM puro, se prueba sin Android). Las respuestas de GitHub son pequeñas
 * (≤ 100 elementos por página), así que se leen a un árbol de Map/List/String/Long/Double/Boolean/null.
 */
object MiniJson {
    class JsonError(msg: String) : IllegalArgumentException("JSON no válido: $msg")

    fun parse(text: String): Any? {
        val p = Parser(text)
        p.ws()
        val v = p.value(0)
        p.ws()
        if (p.i != text.length) throw JsonError("texto sobrante en ${p.i}")
        return v
    }

    private class Parser(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && (s[i] == ' ' || s[i] == '\n' || s[i] == '\r' || s[i] == '\t' || s[i] == '﻿')) i++ }
        fun value(depth: Int): Any? {
            if (depth > 64) throw JsonError("anidamiento excesivo")
            if (i >= s.length) throw JsonError("fin inesperado")
            return when (val c = s[i]) {
                '{' -> obj(depth)
                '[' -> arr(depth)
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> if (c == '-' || c.isDigit()) num() else throw JsonError("carácter '$c' en $i")
            }
        }
        fun lit(w: String, v: Any?): Any? { if (!s.startsWith(w, i)) throw JsonError("se esperaba $w"); i += w.length; return v }
        fun num(): Any {
            val start = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
            val t = s.substring(start, i)
            return t.toLongOrNull() ?: t.toDoubleOrNull() ?: throw JsonError("número $t")
        }
        fun str(): String {
            i++
            val sb = StringBuilder()
            while (true) {
                if (i >= s.length) throw JsonError("texto sin cerrar")
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= s.length) throw JsonError("escape incompleto")
                        when (val e = s[i++]) {
                            'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r'); 'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                            'u' -> { if (i + 4 > s.length) throw JsonError("escape incompleto"); sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                            else -> sb.append(e)
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }
        fun obj(depth: Int): Map<String, Any?> {
            i++
            val m = LinkedHashMap<String, Any?>()
            ws()
            if (i < s.length && s[i] == '}') { i++; return m }
            while (true) {
                ws()
                if (i >= s.length || s[i] != '"') throw JsonError("se esperaba un nombre en $i")
                val k = str()
                ws()
                if (i >= s.length || s[i] != ':') throw JsonError("se esperaba ':' en $i")
                i++; ws()
                m[k] = value(depth + 1)
                ws()
                if (i < s.length && s[i] == ',') { i++; continue }
                if (i < s.length && s[i] == '}') { i++; return m }
                throw JsonError("se esperaba ',' o '}' en $i")
            }
        }
        fun arr(depth: Int): List<Any?> {
            i++
            val l = ArrayList<Any?>()
            ws()
            if (i < s.length && s[i] == ']') { i++; return l }
            while (true) {
                ws(); l += value(depth + 1); ws()
                if (i < s.length && s[i] == ',') { i++; continue }
                if (i < s.length && s[i] == ']') { i++; return l }
                throw JsonError("se esperaba ',' o ']' en $i")
            }
        }
    }

    fun write(v: Any?): String = StringBuilder().also { write(v, it) }.toString()

    private fun write(v: Any?, sb: StringBuilder) {
        when (v) {
            null -> sb.append("null")
            is String -> quote(v, sb)
            is Boolean, is Int, is Long -> sb.append(v.toString())
            is Double -> if (v.isFinite()) sb.append(v.toString()) else sb.append("null")
            is Number -> sb.append(v.toString())
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                v.forEach { (k, value) -> if (!first) sb.append(','); first = false; quote(k.toString(), sb); sb.append(':'); write(value, sb) }
                sb.append('}')
            }
            is Iterable<*> -> { sb.append('['); v.forEachIndexed { idx, e -> if (idx > 0) sb.append(','); write(e, sb) }; sb.append(']') }
            else -> quote(v.toString(), sb)
        }
    }

    private fun quote(s: String, sb: StringBuilder) {
        sb.append('"')
        s.forEach { c ->
            when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == '\t' -> sb.append("\\t")
                c < ' ' || c == ' ' || c == ' ' -> sb.append("\\u%04x".format(c.code))
                else -> sb.append(c)
            }
        }
        sb.append('"')
    }
}

/** Lectura cómoda y tolerante del árbol (campos ausentes o de otro tipo → null). */
@Suppress("UNCHECKED_CAST")
internal fun Any?.obj(): Map<String, Any?>? = this as? Map<String, Any?>
internal fun Any?.arr(): List<Any?>? = this as? List<Any?>
internal fun Map<String, Any?>.str(k: String): String? = (this[k] as? String)?.takeIf { it.isNotEmpty() }
internal fun Map<String, Any?>.long(k: String): Long? = when (val v = this[k]) { is Long -> v; is Double -> v.toLong(); is String -> v.toLongOrNull(); else -> null }
internal fun Map<String, Any?>.bool(k: String): Boolean? = this[k] as? Boolean
