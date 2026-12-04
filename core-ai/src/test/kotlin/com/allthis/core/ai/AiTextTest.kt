package com.allthis.core.ai

import com.allthis.core.common.text.CaptureType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime

class AiTextTest {
    private val now = LocalDateTime.of(2026, 12, 4, 12, 0)
    private val text = "Mañana llamar al dentista a las 10 y comprar leche. Idea: pintar el salón de verde."

    @Test fun parsesLinesAndComputesDatesWithRules() {
        val raw = """
            TAREA | Llamar al dentista | Mañana llamar al dentista a las 10
            TAREA | Comprar leche | comprar leche
            NOTA | Pintar el salón | Idea: pintar el salón de verde
        """.trimIndent()
        val items = AiText.parseOrganize(raw, text, now)
        assertEquals(3, items.size)
        assertTrue(items.all { it.fromAi })
        val call = items[0]
        assertEquals(CaptureType.TASK, call.type)
        assertEquals(LocalDateTime.of(2026, 12, 5, 10, 0), call.due)
        assertTrue(call.hasTime)
        assertEquals(CaptureType.NOTE, items[2].type)
        assertNull("Las notas no llevan fecha", items[2].due)
    }

    @Test fun dropsItemsTheModelInvented() {
        val raw = "TAREA | Comprar leche | comprar leche\nTAREA | Renovar el pasaporte | renovar el pasaporte urgente"
        val items = AiText.parseOrganize(raw, text, now)
        assertEquals(listOf("Comprar leche"), items.map { it.title })
    }

    @Test fun fallsBackToLocalRulesWhenOutputIsUseless() {
        val items = AiText.parseOrganize("Lo siento, no puedo ayudar con eso.", "Comprar pan\nLlamar a mamá mañana", now)
        assertEquals(2, items.size)
        assertTrue(items.none { it.fromAi })
        assertEquals(LocalDateTime.of(2026, 12, 5, 9, 0), items[1].due)
    }

    @Test fun ignoresThinkingNumberingAndDuplicates() {
        val raw = "<think>el usuario quiere…</think>\n1. TAREA | Comprar leche | comprar leche\n2) tarea | comprar leche | comprar leche"
        val items = AiText.parseOrganize(raw, text, now)
        assertEquals(1, items.size)
        assertEquals("Comprar leche", items.single().title)
        assertEquals("Hola", AiText.clean("<think>x</think> Hola "))
    }

    @Test fun linksAreDetectedByRules() {
        val t = "Mirar www.ejemplo.com/receta"
        val items = AiText.parseOrganize("NOTA | Receta | Mirar www.ejemplo.com/receta", t, now)
        assertEquals(CaptureType.LINK, items.single().type)
        assertEquals("https://www.ejemplo.com/receta", items.single().url)
    }

    @Test fun keywordsSkipQuestionWords() {
        assertEquals(listOf("itv", "coche"), AiText.keywords("¿Cuándo tengo la ITV del coche?"))
        assertTrue(AiText.askPrompt("¿Y?", listOf("[Notas] A")).contains("- [Notas] A"))
    }

    @Test fun catalogIsPinnedAndRecommendsByRam() {
        val gb = 1024L * 1024 * 1024
        assertEquals(AiCatalog.QWEN3_SMALL, AiCatalog.recommended(4 * gb))
        assertEquals(AiCatalog.GEMMA4_E2B, AiCatalog.recommended((5.6 * gb).toLong()))
        AiCatalog.all.forEach {
            assertTrue(it.url.startsWith("https://huggingface.co/litert-community/"))
            assertTrue("Revisión fija", it.url.contains("/resolve/${it.revision}/"))
            assertEquals(64, it.sha256.length)
            assertFalse(it.revision == "main")
        }
    }

    @Test fun sha256MatchesKnownValue() {
        val f = File.createTempFile("allthis", ".bin").apply { writeText("abc"); deleteOnExit() }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", AiModelManager.sha256(f))
    }
}
