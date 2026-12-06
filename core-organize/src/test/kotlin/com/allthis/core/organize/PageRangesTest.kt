package com.allthis.core.organize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageRangesTest {
    private fun ok(text: String, n: Int) = (PageRanges.parse(text, n) as PageRanges.Result.Ok).pages
    private fun err(text: String, n: Int) = (PageRanges.parse(text, n) as PageRanges.Result.Error).message

    @Test fun singleAndRanges() {
        assertEquals(listOf(0, 1, 2, 4), ok("1-3, 5", 10))
        assertEquals(listOf(7, 8, 9), ok("8-", 10))
        assertEquals(listOf(0, 1), ok("-2", 10))
        assertEquals(listOf(4, 0), ok("5,1", 10))
    }

    @Test fun duplicatesAndSeparators() {
        assertEquals(listOf(0, 1, 2), ok("1-2; 2–3, 1", 5))
        assertEquals(listOf(2), ok(" 3 ", 5))
    }

    @Test fun errors() {
        assertTrue(err("", 5).startsWith("Escribe"))
        assertTrue(err("7", 5).contains("5 páginas"))
        assertTrue(err("4-2", 5).contains("mayor"))
        assertTrue(err("a", 5).contains("no es un número"))
        assertTrue(err("0", 5).contains("se sale"))
        assertEquals("El PDF solo tiene 1 página", err("2", 1))
    }
}
