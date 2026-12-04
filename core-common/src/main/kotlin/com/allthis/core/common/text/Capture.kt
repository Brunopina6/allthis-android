package com.allthis.core.common.text

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** Tipo sugerido para una captura de «Vaciar mi mente». Es una sugerencia por reglas, nunca una decisión automática. */
enum class CaptureType { TASK, NOTE, LINK }

data class CaptureSuggestion(val type: CaptureType, val due: LocalDateTime?, val hasTime: Boolean, val url: String?)

object CaptureSplitter {
    private val bullet = "^\\s*(?:[-*•·–]|\\d+[.)]|\\[ ?\\])\\s*".toRegex()

    /** Separa un texto libre en asuntos: líneas, viñetas o punto y coma. Conserva el texto original de cada asunto. */
    fun split(text: String): List<String> =
        text.split('\n', ';')
            .map { it.replace(bullet, "").trim() }
            .filter { it.isNotEmpty() }
}

/**
 * Clasificador heurístico local (sin IA): detecta enlaces, verbos de acción y expresiones de fecha/hora
 * en español («mañana», «el lunes», «a las 18», «12/05», «pasado mañana»).
 */
object CaptureClassifier {
    private val url = "(https?://\\S+|www\\.\\S+)".toRegex(RegexOption.IGNORE_CASE)
    private val actionVerbs = setOf(
        "comprar", "llamar", "pagar", "enviar", "mandar", "recoger", "pedir", "reservar", "renovar", "hacer",
        "preparar", "revisar", "contestar", "responder", "escribir", "ir", "llevar", "devolver", "cambiar", "arreglar",
        "limpiar", "estudiar", "terminar", "entregar", "cancelar", "pedir", "sacar", "buscar", "apuntar", "tomar",
    )
    private val time = "\\ba las (\\d{1,2})(?::(\\d{2}))?\\b|\\b(\\d{1,2}):(\\d{2})\\b|\\b(\\d{1,2}) ?h\\b".toRegex()
    private val date = "\\b(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{2,4}))?\\b".toRegex()
    private val weekdays = mapOf(
        "lunes" to DayOfWeek.MONDAY, "martes" to DayOfWeek.TUESDAY, "miercoles" to DayOfWeek.WEDNESDAY,
        "jueves" to DayOfWeek.THURSDAY, "viernes" to DayOfWeek.FRIDAY, "sabado" to DayOfWeek.SATURDAY, "domingo" to DayOfWeek.SUNDAY,
    )

    fun classify(raw: String, now: LocalDateTime): CaptureSuggestion {
        url.find(raw)?.let { return CaptureSuggestion(CaptureType.LINK, null, false, it.value.let { u -> if (u.startsWith("www.", true)) "https://$u" else u }) }
        val n = TextNormalizer.normalize(raw)
        val words = TextNormalizer.words(raw)
        val today = now.toLocalDate()
        var day: LocalDate? = when {
            "pasado manana" in n -> today.plusDays(2)
            // «mañana» = día siguiente, salvo «por/de/la mañana» (franja horaria).
            Regex("(?<!la )\\bmanana\\b").containsMatchIn(n) -> today.plusDays(1)
            Regex("\\b(hoy|esta tarde|esta noche)\\b").containsMatchIn(n) -> today
            else -> null
        }
        if (day == null) weekdays.entries.firstOrNull { it.key in words }?.let { day = today.with(TemporalAdjusters.next(it.value)) }
        if (day == null) date.find(n)?.let { m ->
            val d = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
            val y = m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt()?.let { if (it < 100) 2000 + it else it }
            runCatching {
                var c = LocalDate.of(y ?: today.year, mo, d)
                if (y == null && c.isBefore(today)) c = c.plusYears(1)
                day = c
            }
        }
        var t: LocalTime? = null
        time.find(n)?.let { m ->
            val h = (m.groups[1] ?: m.groups[3] ?: m.groups[5])?.value?.toInt()
            val min = (m.groups[2] ?: m.groups[4])?.value?.toInt() ?: 0
            if (h != null && h in 0..23 && min in 0..59) t = LocalTime.of(if (h in 1..11 && ("tarde" in n || "noche" in n)) h + 12 else h, min)
        }
        if (t == null) {
            if ("esta tarde" in n) t = LocalTime.of(18, 0) else if ("esta noche" in n) t = LocalTime.of(21, 0)
        }
        if (day == null && t != null) day = if (t!!.isAfter(now.toLocalTime())) today else today.plusDays(1)
        val isAction = words.take(3).any { it in actionVerbs } || n.startsWith("tengo que") || n.startsWith("hay que") || n.startsWith("recordar")
        val type = if (day != null || isAction) CaptureType.TASK else CaptureType.NOTE
        return CaptureSuggestion(type, day?.atTime(t ?: LocalTime.of(9, 0)), t != null, null)
    }
}
