package com.allthis.core.shopping

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ShoppingTest {
    @Test fun `texto libre a productos con cantidad y seccion`() {
        assertEquals(ParsedItem("Manzanas", "2 kg"), ShoppingText.parse("2 kg de manzanas"))
        assertEquals(ParsedItem("Leche", "3"), ShoppingText.parse("leche x3"))
        assertEquals(ParsedItem("Pan", ""), ShoppingText.parse("pan"))
        assertEquals(ParsedItem("Huevos", "12"), ShoppingText.parse("12 huevos"))
        assertNull(ShoppingText.parse("  "))
        assertEquals(listOf("Leche", "Pan", "Manzanas"), ShoppingText.parseMany("leche, pan y 2 kg de manzanas").map { it.name })
        assertEquals(Aisle.DAIRY, Aisle.guess("Leche entera"))
        assertEquals(Aisle.FRUIT, Aisle.guess("Manzanas"))
        assertEquals(Aisle.PANTRY, Aisle.guess("Tomate frito"))
        assertEquals(Aisle.CLEANING, Aisle.guess("Detergente"))
        assertEquals(Aisle.OTHER, Aisle.guess("Pilas"))
        assertEquals(ShoppingText.key("Manzanas"), ShoppingText.key("manzana"))
    }

    @Test fun `sugerencias por frecuencia sin anadir nada solo`() {
        val d = { m: Int, day: Int -> LocalDate.of(2026, m, day) }
        val h = listOf(
            Purchase("leche", "Leche", d(11, 1)), Purchase("leche", "Leche", d(11, 8)), Purchase("leche", "Leche", d(11, 15)), Purchase("leche", "Leche", d(11, 22)),
            Purchase("aceite", "Aceite", d(9, 1)), Purchase("aceite", "Aceite", d(10, 1)), Purchase("aceite", "Aceite", d(11, 1)),
            Purchase("pilas", "Pilas", d(11, 1)),
        )
        val s = ShoppingSuggestions.suggest(h, onList = emptySet(), today = d(12, 4))
        assertEquals(listOf("leche", "aceite"), s.map { it.productKey })
        assertEquals(7, s.first().everyDays)
        assertTrue(ShoppingSuggestions.suggest(h, onList = setOf("leche"), today = d(12, 4)).none { it.productKey == "leche" })
        assertTrue(ShoppingSuggestions.suggest(h, emptySet(), today = d(11, 25)).isEmpty())
    }

    @Test fun `estimacion con tus precios y tienda mas barata`() {
        val d = LocalDate.of(2026, 11, 20)
        val prices = listOf(
            KnownPrice("leche entera", "Supermercado Ejemplo", 95, d), KnownPrice("leche entera", "Mercado Ficticio", 89, d.minusDays(3)),
            KnownPrice("pan barra", "Supermercado Ejemplo", 60, d), KnownPrice("pan barra", "Mercado Ficticio", 70, d.minusDays(3)),
            KnownPrice("aceite oliva", "Supermercado Ejemplo", 895, d),
        )
        val e = ShoppingEstimate.estimate(listOf("leche", "pan", "pilas"), prices)
        assertEquals(2, e.pricedItems); assertEquals(1, e.unpricedItems)
        assertEquals(155L, e.totalCents) // últimos precios vistos (95 + 60)
        assertEquals("Supermercado Ejemplo", e.bestStore); assertEquals(155L, e.bestStoreCents); assertEquals(159L, e.byStore["Mercado Ficticio"])
        assertTrue(ShoppingEstimate.pricesFor("aceite", prices).isNotEmpty())
        assertTrue(ShoppingEstimate.pricesFor("pilas", prices).isEmpty())
    }
}
