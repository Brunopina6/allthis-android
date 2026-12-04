package com.allthis.core.mobility

import java.io.Reader

/**
 * Lector JSON en flujo, sin dependencias (el listado oficial de gasolineras ocupa varios MB:
 * se recorre estación a estación sin cargarlo entero en memoria).
 */
class JsonCursor(private val reader: Reader) {
    enum class Token { BEGIN_OBJECT, END_OBJECT, BEGIN_ARRAY, END_ARRAY, NAME, STRING, NUMBER, BOOLEAN, NULL, END }

    private val buf = CharArray(16 * 1024)
    private var pos = 0
    private var limit = 0
    private var peeked: Token? = null
    /** Pila de contexto: 'o' objeto (espera nombre), 'v' objeto (espera valor), 'a' array. */
    private val stack = StringBuilder()
    private var first = true

    private fun fill(): Boolean {
        if (pos < limit) return true
        limit = reader.read(buf, 0, buf.size); pos = 0
        return limit > 0
    }

    private fun nextNonWs(): Int {
        while (fill()) {
            val c = buf[pos]
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '﻿') pos++ else return c.code
        }
        return -1
    }

    fun peek(): Token {
        peeked?.let { return it }
        var c = nextNonWs()
        val ctx = stack.lastOrNull()
        if (ctx != null && !first && (c == ','.code)) { pos++; c = nextNonWs() }
        if (ctx == 'v') {
            if (c != ':'.code) error("Se esperaba ':'")
            pos++; c = nextNonWs()
        }
        val t = when (c) {
            -1 -> Token.END
            '{'.code -> Token.BEGIN_OBJECT
            '}'.code -> Token.END_OBJECT
            '['.code -> Token.BEGIN_ARRAY
            ']'.code -> Token.END_ARRAY
            '"'.code -> if (ctx == 'o') Token.NAME else Token.STRING
            't'.code, 'f'.code -> Token.BOOLEAN
            'n'.code -> Token.NULL
            else -> Token.NUMBER
        }
        peeked = t
        return t
    }

    private fun consumed(valueDone: Boolean) {
        peeked = null
        first = false
        if (valueDone && stack.lastOrNull() == 'v') stack.setCharAt(stack.length - 1, 'o')
    }

    fun beginObject() { expect(Token.BEGIN_OBJECT); pos++; peeked = null; stack.append('o'); first = true }
    fun endObject() { expect(Token.END_OBJECT); pos++; stack.setLength(stack.length - 1); consumed(true) }
    fun beginArray() { expect(Token.BEGIN_ARRAY); pos++; peeked = null; stack.append('a'); first = true }
    fun endArray() { expect(Token.END_ARRAY); pos++; stack.setLength(stack.length - 1); consumed(true) }
    fun hasNext(): Boolean = peek().let { it != Token.END_OBJECT && it != Token.END_ARRAY && it != Token.END }

    fun nextName(): String {
        expect(Token.NAME)
        val s = readString()
        peeked = null; first = false
        stack.setCharAt(stack.length - 1, 'v')
        return s
    }

    fun nextString(): String = when (peek()) {
        Token.STRING -> readString().also { consumed(true) }
        Token.NUMBER -> readLiteral().also { consumed(true) }
        Token.BOOLEAN -> readLiteral().also { consumed(true) }
        Token.NULL -> { readLiteral(); consumed(true); "" }
        else -> error("Se esperaba un texto y hay ${peek()}")
    }

    fun nextDoubleOrNull(): Double? = nextString().trim().replace(',', '.').toDoubleOrNull()

    fun skipValue() {
        when (peek()) {
            Token.BEGIN_OBJECT -> { beginObject(); while (hasNext()) { nextName(); skipValue() }; endObject() }
            Token.BEGIN_ARRAY -> { beginArray(); while (hasNext()) skipValue(); endArray() }
            Token.NAME -> { nextName(); skipValue() }
            Token.END -> error("Fin inesperado")
            else -> nextString()
        }
    }

    /** Lee un objeto plano (valores simples) a un mapa; los valores compuestos se ignoran. */
    fun nextFlatObject(): Map<String, String> {
        val m = LinkedHashMap<String, String>()
        beginObject()
        while (hasNext()) {
            val k = nextName()
            when (peek()) { Token.BEGIN_OBJECT, Token.BEGIN_ARRAY -> skipValue(); else -> m[k] = nextString() }
        }
        endObject()
        return m
    }

    private fun expect(t: Token) { val p = peek(); if (p != t) error("Se esperaba $t y hay $p") }

    private fun readString(): String {
        pos++ // comilla inicial
        val sb = StringBuilder()
        while (true) {
            if (!fill()) error("Texto sin cerrar")
            val c = buf[pos++]
            when (c) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (!fill()) error("Escape incompleto")
                    when (val e = buf[pos++]) {
                        'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r'); 'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                        'u' -> { val h = CharArray(4) { if (!fill()) error("Escape incompleto"); buf[pos++] }; sb.append(String(h).toInt(16).toChar()) }
                        else -> sb.append(e)
                    }
                }
                else -> sb.append(c)
            }
        }
    }

    private fun readLiteral(): String {
        val sb = StringBuilder()
        while (fill()) {
            val c = buf[pos]
            if (c == ',' || c == '}' || c == ']' || c.isWhitespace()) break
            sb.append(c); pos++
        }
        val s = sb.toString()
        return if (s == "null") "" else s
    }

    private fun error(msg: String): Nothing = throw IllegalStateException("JSON no válido: $msg")
}
