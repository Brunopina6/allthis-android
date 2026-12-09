package com.allthis.ios.data

import kotlinx.datetime.LocalDateTime

/**
 * Instrucciones para el modelo local y lectura estricta de sus respuestas (las mismas reglas que `AiText` de Android).
 * - Organizar: el modelo separa y titula; las fechas, horas y enlaces los calcula siempre [Capture] (nunca el modelo).
 * - Preguntar: la búsqueda local ([DataSearch]) elige los datos y el modelo solo redacta con ellos.
 * - Mi día: la lista la hace la app ([DaySummary]); el modelo solo la resume.
 */
object LlmPrompts {
    internal const val NOT_FOUND = "No lo encuentro en tus datos."
    internal const val NOTHING = "No he encontrado nada relacionado en tus datos."

    /** Máximo de texto del usuario o de datos que se pasa al modelo (lo pequeño va rápido y cabe en memoria). */
    internal const val MAX_INPUT = 2_400
    internal const val MAX_FACTS = 12

    internal const val ORGANIZE_TOKENS = 512
    internal const val ASK_TOKENS = 256
    internal const val DAY_TOKENS = 200

    internal val organizeSystem = """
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

    internal val askSystem = """
        Eres el asistente de la app AllThis. Respondes en español, de forma breve y clara.
        Usa SOLO la información de la sección DATOS. No inventes fechas, importes, nombres ni nada que no esté ahí.
        Si los DATOS no responden a la PREGUNTA, di: $NOT_FOUND
        Responde a la PREGUNTA con los DATOS que sirvan, en una o dos frases.
        Ejemplo:
        DATOS:
        - [Tareas] Pedir cita en el dentista — pendiente
        - [Notas] Talla de zapato de Leo: 32
        PREGUNTA: ¿Qué tengo pendiente?
        Tienes pendiente pedir cita en el dentista.
    """.trimIndent()

    internal val daySystem = """
        Escribes un resumen breve y amable (como máximo 4 frases) del día del usuario, en español.
        Usa SOLO los elementos de la lista. No añadas consejos médicos ni económicos, ni nada que no esté en la lista.
    """.trimIndent()

    /** Quita el razonamiento interno que algunos modelos escriben entre <think> y </think> (también si está a medias). */
    fun clean(raw: String): String =
        raw.replace(Regex("(?s)<think>.*?</think>"), "")
            .replace(Regex("(?s)^.*</think>"), "")
            .replace(Regex("(?s)<think>.*$"), "")
            .replace("<|im_end|>", "")
            .trim()

    /** Recorta un texto a [max] caracteres sin partir palabras. */
    fun cut(text: String, max: Int = MAX_INPUT): String {
        val t = text.trim()
        if (t.length <= max) return t
        val head = t.take(max)
        val at = head.lastIndexOfAny(charArrayOf(' ', '\n'))
        return (if (at > max / 2) head.take(at) else head).trimEnd() + "…"
    }

    fun organizePrompt(text: String): String = "Texto: ${cut(text)}"

    private val lead = Regex("^\\s*(?:[-*•·–]|\\d+[.)])\\s*")

    /**
     * Lee la respuesta del modelo. Cada asunto debe apoyarse en el texto del usuario: si el fragmento no aparece en el
     * original (el modelo se lo ha inventado), se descarta. Si no queda nada útil, se usan las reglas de siempre.
     */
    fun parseOrganize(raw: String, original: String, now: LocalDateTime, max: Int = 30): List<Organized> {
        val normOriginal = TextNorm.normalize(original)
        val items = clean(raw).lines().mapNotNull { line ->
            val parts = line.replace(lead, "").split('|').map { it.trim().trim('"', '«', '»', '*') }
            if (parts.size < 2) return@mapNotNull null
            val type = when (TextNorm.normalize(parts[0])) {
                "tarea", "recordatorio", "task" -> CaptureType.TASK
                "nota", "idea", "note" -> CaptureType.NOTE
                else -> return@mapNotNull null
            }
            val title = parts[1].take(120)
            val fragment = parts.getOrNull(2)?.takeIf { it.isNotBlank() } ?: title
            if (title.isBlank() || !supported(fragment, normOriginal)) return@mapNotNull null
            build(type, title, fragment, now)
        }.distinctBy { TextNorm.normalize(it.title) }.take(max)
        return items.ifEmpty { Capture.organize(original, now, max) }
    }

    private fun build(type: CaptureType, title: String, fragment: String, now: LocalDateTime): Organized {
        val s = Capture.classify(fragment, now)
        if (s.type == CaptureType.LINK) return s.copy(title = title.replaceFirstChar { it.uppercase() }, fromAi = true)
        val task = type == CaptureType.TASK
        return Organized(type, title.replaceFirstChar { it.uppercase() }, if (task) s.due else null, if (task) s.time else null, null, fragment, fromAi = true)
    }

    /** El fragmento debe estar en el texto original (al menos el 70 % de sus palabras con significado). */
    internal fun supported(fragment: String, normOriginal: String): Boolean {
        val words = TextNorm.words(fragment).filter { it.length >= 3 }
        if (words.isEmpty()) return TextNorm.normalize(fragment).let { it.isNotBlank() && it in normOriginal }
        val hits = words.count { it in normOriginal }
        return hits * 10 >= words.size * 7
    }

    /** Datos para «Preguntar»: los mejores resultados de la búsqueda local, con tope de número y de texto. */
    fun facts(hits: List<DataSearch.Hit>, max: Int = MAX_FACTS, budget: Int = MAX_INPUT): List<String> {
        val out = mutableListOf<String>()
        var used = 0
        for (h in hits.take(max)) {
            val line = "[${h.section}] ${h.title}" + if (h.detail.isNotBlank()) " — ${h.detail}" else ""
            val l = cut(line, 240)
            if (used + l.length > budget) break
            out += l
            used += l.length + 3
        }
        return out
    }

    /** Palabras vacías de las preguntas (las mismas que `AiText.questionStop` de Android). */
    private val questionStop = setOf(
        "que", "cual", "cuales", "cuando", "cuanto", "cuanta", "cuantos", "cuantas", "donde", "como", "quien", "quienes",
        "tengo", "tiene", "tenia", "hay", "son", "esta", "estan", "para", "por", "con", "sin", "los", "las", "del", "una", "unos", "unas",
        "mis", "mio", "mia", "este", "esta", "ese", "esa", "dime", "sabes", "puedes", "algo", "todo", "todos", "toca", "proximo", "proxima",
        "the", "pero", "muy", "mas", "menos", "fue", "era", "ser", "sobre", "entre", "hasta", "desde", "cada", "otro", "otra",
    )

    /** Palabras de la pregunta que merece la pena buscar (Android: `AiText.keywords`): ≥ 3 letras, sin palabras vacías, 8 como mucho. */
    fun keywords(question: String): List<String> =
        TextNorm.words(question).filter { it.length >= 3 && it !in questionStop }.distinct().take(8)

    /**
     * Resultados para «Preguntar», como `AiAssistant.findSources` de Android: la pregunta entera (entiende meses, años y
     * fechas) vale 2 y cada palabra clave por separado vale 1; primero lo que más suma. Solo con los datos que recibe
     * (la pantalla ya quita las secciones protegidas sin desbloquear).
     */
    fun askSources(d: AppData, question: String, max: Int = 40): List<DataSearch.Hit> {
        if (question.isBlank()) return emptyList()
        val score = LinkedHashMap<String, Pair<DataSearch.Hit, Int>>()
        fun add(hits: List<DataSearch.Hit>, weight: Int) = hits.forEach { h ->
            val k = listOf(h.kind, h.id, h.section, h.title).joinToString("\u0000")
            score[k] = (score[k]?.first ?: h) to ((score[k]?.second ?: 0) + weight)
        }
        add(DataSearch.search(d, question, max, requireAll = true, strictAll = true), 2)
        keywords(question).forEach { add(DataSearch.search(d, it, max), 1) }
        return score.values.sortedByDescending { it.second }.map { it.first }.take(max)
    }

    fun askPrompt(question: String, facts: List<String>): String = buildString {
        appendLine("DATOS:")
        facts.forEach { appendLine("- $it") }
        appendLine()
        append("PREGUNTA: ").append(cut(question, 400))
    }

    /** Lista para «Mi día», hecha por la app (hoy, mañana y gastos del mes) y recortada. */
    fun dayLines(s: DaySummary): List<String> {
        val out = mutableListOf<String>()
        s.todayLines.forEach { out += "Hoy: $it" }
        s.tomorrowLines.forEach { out += "Mañana: $it" }
        out += "Gastos del mes: ${Format.money(s.monthSpent)} en ${s.monthCount} movimientos"
        var used = 0
        return out.takeWhile { used += it.length + 3; used <= MAX_INPUT }
    }

    /**
     * Instrucción de «Preguntar» o null si la búsqueda en tus datos no encontró nada: entonces no se llama al modelo,
     * como Android (`askWithoutMatchingDataDoesNotCallTheModel`). [hits] salen de los datos visibles: sin las secciones
     * protegidas aún bloqueadas, ni salud, ciclo, emergencia, aparcamiento o trayectos.
     */
    fun askOrNull(question: String, hits: List<DataSearch.Hit>): String? =
        if (question.isBlank() || hits.isEmpty()) null else askPrompt(question, facts(hits))

    /** ¿Hay algo que resumir en «Mi día»? Si no (nada hoy ni mañana y ningún gasto este mes), no se llama al modelo. */
    fun hasDayData(s: DaySummary): Boolean = s.todayLines.isNotEmpty() || s.tomorrowLines.isNotEmpty() || s.monthCount > 0

    internal const val NOTHING_TODAY = "No tienes nada para hoy ni para mañana, ni gastos este mes: no hay nada que resumir."

    fun dayPrompt(lines: List<String>): String = buildString {
        appendLine("Elementos del día:")
        lines.forEach { appendLine("- $it") }
    }
}
