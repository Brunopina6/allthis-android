package com.allthis.core.ai

/**
 * Modelos de lenguaje que el usuario puede descargar. Todos son gratuitos, sin cuenta y con licencia Apache 2.0.
 * La dirección apunta a una revisión fija del repositorio y el archivo se comprueba con su SHA-256:
 * si Hugging Face cambiara el archivo, la descarga se rechazaría en vez de cargar algo desconocido.
 */
data class AiModelSpec(
    val id: String,
    val name: String,
    val summary: String,
    val repo: String,
    val revision: String,
    val file: String,
    val sizeBytes: Long,
    val sha256: String,
    val license: String,
    /** RAM total del móvil a partir de la cual se recomienda (orientativo, no una medición). */
    val recommendedRamGb: Int,
    /** Qwen3 «piensa» antes de responder si no se le indica lo contrario: se desactiva para ir más rápido. */
    val disableThinking: Boolean,
    /**
     * Plantilla de conversación propia (Jinja) en lugar de la incluida en el archivo. Visto en el Redmi: con la del
     * Qwen3 de litert-community el texto del usuario y las instrucciones llegaban VACÍOS y el modelo se negaba.
     */
    val promptTemplate: String? = null,
) {
    val url: String get() = "https://huggingface.co/$repo/resolve/$revision/$file"
    val pageUrl: String get() = "https://huggingface.co/$repo"
}

object AiCatalog {
    /**
     * ChatML de Qwen. Acepta el contenido como texto o como lista de partes ({type: text, text: …}), que es como lo
     * pasa LiteRT-LM, y abre la respuesta con el bloque de razonamiento vacío (sin «pensar»: más rápido).
     */
    const val CHATML_NO_THINK =
        "{% for message in messages %}" +
            "<|im_start|>{{ message['role'] }}\n" +
            "{% if message['content'] is string %}{{ message['content'] }}" +
            "{% else %}{% for c in message['content'] %}{% if c['type'] == 'text' %}{{ c['text'] }}{% endif %}{% endfor %}{% endif %}" +
            "<|im_end|>\n" +
            "{% endfor %}" +
            "{% if add_generation_prompt %}<|im_start|>assistant\n<think>\n\n</think>\n\n{% endif %}"

    val QWEN3_SMALL = AiModelSpec(
        id = "qwen3-0.6b",
        name = "Qwen3 0,6B · ligero",
        summary = "Pequeño y rápido. Sirve para separar y clasificar textos cortos y para respuestas sencillas; comete más errores.",
        repo = "litert-community/Qwen3-0.6B",
        revision = "8d42ab5f1db14cad987fac57aeb17d070f9e180d",
        file = "Qwen3-0.6B.litertlm",
        sizeBytes = 613_722_264L,
        sha256 = "c5f39b4191926786c3e6668b62af4d6eb15248dfc7a5348252a9b406f33f2108",
        license = "Apache 2.0 · Qwen (Alibaba)",
        recommendedRamGb = 3,
        disableThinking = true,
        promptTemplate = AiCatalog.CHATML_NO_THINK,
    )

    val GEMMA4_E2B = AiModelSpec(
        id = "gemma-4-e2b",
        name = "Gemma 4 E2B · completo",
        summary = "Entiende mucho mejor el español y responde con más acierto, pero ocupa más y tarda más en cargar.",
        repo = "litert-community/gemma-4-E2B-it-litert-lm",
        revision = "2e12bfd869b2962984f97a1f2a26807316d534cc",
        file = "gemma-4-E2B-it.litertlm",
        sizeBytes = 2_588_147_712L,
        sha256 = "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c",
        license = "Apache 2.0 · Gemma 4 (Google)",
        recommendedRamGb = 6,
        disableThinking = false,
    )

    val all = listOf(QWEN3_SMALL, GEMMA4_E2B)

    fun byId(id: String?): AiModelSpec? = all.firstOrNull { it.id == id }

    /** El más capaz que se recomienda para la RAM del móvil; con poca RAM, el ligero. */
    fun recommended(totalRamBytes: Long): AiModelSpec {
        val gb = totalRamBytes / (1024.0 * 1024 * 1024)
        // Android informa algo menos de la RAM nominal (6 GB ≈ 5,5 GB): margen de medio giga.
        return all.filter { gb + 0.6 >= it.recommendedRamGb }.maxByOrNull { it.recommendedRamGb } ?: QWEN3_SMALL
    }
}
