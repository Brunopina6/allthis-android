package com.allthis.core.ai

import com.allthis.core.common.text.CaptureClassifier
import com.allthis.core.common.text.CaptureSplitter
import com.allthis.core.common.text.CaptureType
import com.allthis.core.common.text.TextNormalizer
import java.time.LocalDateTime

/** Un asunto propuesto. La fecha la calcula siempre la lógica convencional, nunca el modelo. */
data class OrganizedItem(
    val type: CaptureType,
    val title: String,
    /** Texto original del usuario del que sale el asunto (se guarda tal cual). */
    val source: String,
    val due: LocalDateTime?,
    val hasTime: Boolean,
    val url: String?,
    /** false si el modelo no dio una respuesta aprovechable y se usaron las reglas locales. */
    val fromAi: Boolean,
)

/** Instrucciones para el modelo y lectura estricta de sus respuestas. Sin Android: se prueba en la JVM. */
object AiText {
    const val NOT_FOUND = "No lo encuentro en tus datos."

    val ORGANIZE_SYSTEM = """
        Divides el texto del usuario en asuntos independientes (tareas, recordatorios, ideas, notas).
        Responde SOLO con una línea por asunto, con este formato exacto:
        TIPO | título breve | fragmento original
        TIPO es TAREA (algo que hacer) o NOTA (idea o información).
        El fragmento original es la parte del texto del usuario de la que sale el asunto, copiada sin cambios.
        No añadas explicaciones, numeración ni asuntos que no estén en el texto.
        Ejemplo:
        Texto: Mañana llamar al dentista y comprar pan. Idea: pintar el salón.
        TAREA | Llamar al dentista | Mañana llamar al dentista
        TAREA | Comprar pan | comprar pan
        NOTA | Pintar el salón | Idea: pintar el salón
    """.trimIndent()

    val ASK_SYSTEM = """
        Eres el asistente de la app AllThis. Respondes en español, de forma breve y clara.
        Usa SOLO la información de la sección DATOS. No inventes fechas, importes, nombres ni nada que no esté ahí.
        Responde a la PREGUNTA con los DATOS que sirvan, en una o dos frases.
        Ejemplo:
        DATOS:
        - [Tareas y recordatorios] Pedir cita en el dentista — Pendiente
        - [Notas] Talla de zapato de Leo: 32
        PREGUNTA: ¿Qué tengo pendiente?
        Tienes pendiente pedir cita en el dentista.
    """.trimIndent()

    val DAY_SYSTEM = """
        Escribes un resumen breve y amable (como máximo 4 frases) del día del usuario, en español.
        Usa SOLO los elementos de la lista. No añadas consejos médicos ni económicos, ni nada que no esté en la lista.
    """.trimIndent()

    /** Quita el razonamiento interno que algunos modelos escriben entre <think> y </think>. */
    fun clean(raw: String): String =
        raw.replace(Regex("(?s)<think>.*?</think>"), "").replace(Regex("(?s)^.*</think>"), "").trim()

    private val lead = Regex("^\\s*(?:[-*•·–]|\\d+[.)])\\s*")

    /**
     * Lee la respuesta del modelo. Cada asunto debe apoyarse en el texto del usuario: si el fragmento no aparece
     * en el original (el modelo se lo ha inventado), se descarta. Si no queda nada útil, se usan las reglas locales.
     */
    fun parseOrganize(raw: String, original: String, now: LocalDateTime, max: Int = 30): List<OrganizedItem> {
        val normOriginal = TextNormalizer.normalize(original)
        val items = clean(raw).lines().mapNotNull { line ->
            val parts = line.replace(lead, "").split('|').map { it.trim().trim('"', '«', '»') }
            if (parts.size < 2) return@mapNotNull null
            val type = when (TextNormalizer.normalize(parts[0])) {
                "tarea", "recordatorio", "task" -> CaptureType.TASK
                "nota", "idea", "note" -> CaptureType.NOTE
                else -> return@mapNotNull null
            }
            val title = parts[1].take(120)
            val fragment = parts.getOrNull(2)?.takeIf { it.isNotBlank() } ?: title
            if (title.isBlank() || !supported(fragment, normOriginal)) return@mapNotNull null
            build(type, title, fragment, now, fromAi = true)
        }.distinctBy { TextNormalizer.normalize(it.title) }.take(max)
        return items.ifEmpty { fallback(original, now, max) }
    }

    /** Reglas locales de «Vaciar mi mente» (sin IA). */
    fun fallback(original: String, now: LocalDateTime, max: Int = 30): List<OrganizedItem> =
        CaptureSplitter.split(original).take(max).map { p ->
            val s = CaptureClassifier.classify(p, now)
            build(if (s.type == CaptureType.NOTE) CaptureType.NOTE else CaptureType.TASK, p, p, now, fromAi = false)
        }

    private fun build(type: CaptureType, title: String, fragment: String, now: LocalDateTime, fromAi: Boolean): OrganizedItem {
        val s = CaptureClassifier.classify(fragment, now)
        val finalType = if (s.url != null) CaptureType.LINK else type
        val due = if (finalType == CaptureType.TASK) s.due else null
        return OrganizedItem(finalType, title.replaceFirstChar { it.uppercase() }, fragment, due, due != null && s.hasTime, s.url, fromAi)
    }

    /** El fragmento debe estar en el texto original (al menos el 70 % de sus palabras con significado). */
    internal fun supported(fragment: String, normOriginal: String): Boolean {
        val words = TextNormalizer.words(fragment).filter { it.length >= 3 }
        if (words.isEmpty()) return TextNormalizer.normalize(fragment).let { it.isNotBlank() && it in normOriginal }
        val hits = words.count { it in normOriginal }
        return hits * 10 >= words.size * 7
    }

    private val questionStop = setOf(
        "que", "cual", "cuales", "cuando", "cuanto", "cuanta", "cuantos", "cuantas", "donde", "como", "quien", "quienes",
        "tengo", "tiene", "tenia", "hay", "son", "esta", "estan", "para", "por", "con", "sin", "los", "las", "del", "una", "unos", "unas",
        "mis", "mio", "mia", "este", "esta", "ese", "esa", "dime", "sabes", "puedes", "algo", "todo", "todos", "toca", "proximo", "proxima",
        "the", "pero", "muy", "mas", "menos", "fue", "era", "ser", "sobre", "entre", "hasta", "desde", "cada", "otro", "otra",
    )

    /** Palabras de la pregunta que merece la pena buscar en el índice local. */
    fun keywords(question: String): List<String> =
        TextNormalizer.words(question).filter { it.length >= 3 && it !in questionStop }.distinct().take(8)

    fun askPrompt(question: String, facts: List<String>): String = buildString {
        appendLine("DATOS:")
        facts.forEach { appendLine("- $it") }
        appendLine()
        append("PREGUNTA: ").append(question.trim())
    }

    fun dayPrompt(lines: List<String>): String = buildString {
        appendLine("Elementos de hoy:")
        lines.forEach { appendLine("- $it") }
    }
}
