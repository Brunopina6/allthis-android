package com.allthis.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Visto en el Redmi: con la plantilla incluida en el Qwen3 de litert-community, LiteRT-LM dejaba vacíos el sistema y el
 * mensaje del usuario y el modelo respondía «I'm sorry, but I can't assist with that». La plantilla propia debe leer el
 * texto tanto si llega como cadena como en partes, y respetar los saltos de línea de ChatML.
 */
class AiCatalogTemplateTest {
    @Test fun qwenUsesOwnChatMlTemplate() {
        val t = AiCatalog.QWEN3_SMALL.promptTemplate!!
        assertEquals(AiCatalog.CHATML_NO_THINK, t)
        assertTrue(t.contains("{{ c['text'] }}"))
        assertTrue(t.contains("{{ message['content'] }}"))
        assertTrue(t.contains("<|im_start|>{{ message['role'] }}\n"))
        assertTrue(t.contains("<|im_end|>\n"))
        assertTrue(t.contains("<|im_start|>assistant\n<think>\n\n</think>\n\n"))
        // Sin «{%-» ni «-%}»: se comerían los saltos de línea que ChatML necesita.
        assertTrue(!t.contains("{%-") && !t.contains("-%}"))
    }

    @Test fun gemmaKeepsItsOwnTemplate() {
        assertNull(AiCatalog.GEMMA4_E2B.promptTemplate)
    }
}
