package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

/**
 * Asistente del iPhone sin modelo de IA (el iPhone 13 no tiene Apple Intelligence): las mismas reglas que usa Android cuando no
 * hay modelo descargado (`CaptureSplitter`, `CaptureClassifier` y `TextNormalizer` de `core-common`), con kotlinx-datetime.
 */
object TextNorm {
    private val accents = mapOf('á' to 'a', 'à' to 'a', 'ä' to 'a', 'â' to 'a', 'é' to 'e', 'è' to 'e', 'ë' to 'e', 'ê' to 'e',
        'í' to 'i', 'ì' to 'i', 'ï' to 'i', 'î' to 'i', 'ó' to 'o', 'ò' to 'o', 'ö' to 'o', 'ô' to 'o', 'ú' to 'u', 'ù' to 'u',
        'ü' to 'u', 'û' to 'u', 'ñ' to 'n', 'ç' to 'c')
    private val spaces = Regex("\\s+")

    /** Minúsculas, sin acentos y con los espacios compactados. */
    fun normalize(s: String): String = s.lowercase().map { accents[it] ?: it }.joinToString("").replace(spaces, " ").trim()
    fun words(s: String): List<String> = normalize(s).split(Regex("[^a-z0-9\\p{L}]+")).filter { it.isNotBlank() }
    fun matches(haystack: String, query: String): Boolean { val h = normalize(haystack); return normalize(query).split(' ').filter { it.isNotBlank() }.all { h.contains(it) } }
}

enum class CaptureType(val label: String) { TASK("Tarea"), NOTE("Nota"), LINK("Enlace") }

data class Organized(val type: CaptureType, val title: String, val due: LocalDate?, val time: LocalTime?, val url: String?, val source: String)

object Capture {
    private val bullet = Regex("^\\s*(?:[-*•·–]|\\d+[.)]|\\[ ?\\])\\s*")
    private val url = Regex("(https?://\\S+|www\\.\\S+)", RegexOption.IGNORE_CASE)
    private val actionVerbs = setOf(
        "comprar", "llamar", "pagar", "enviar", "mandar", "recoger", "pedir", "reservar", "renovar", "hacer",
        "preparar", "revisar", "contestar", "responder", "escribir", "ir", "llevar", "devolver", "cambiar", "arreglar",
        "limpiar", "estudiar", "terminar", "entregar", "cancelar", "sacar", "buscar", "apuntar", "tomar",
    )
    private val time = Regex("\\ba las (\\d{1,2})(?::(\\d{2}))?\\b|\\b(\\d{1,2}):(\\d{2})\\b|\\b(\\d{1,2}) ?h\\b")
    private val date = Regex("\\b(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{2,4}))?\\b")
    private val weekdays = mapOf("lunes" to DayOfWeek.MONDAY, "martes" to DayOfWeek.TUESDAY, "miercoles" to DayOfWeek.WEDNESDAY,
        "jueves" to DayOfWeek.THURSDAY, "viernes" to DayOfWeek.FRIDAY, "sabado" to DayOfWeek.SATURDAY, "domingo" to DayOfWeek.SUNDAY)

    /** Separa un texto libre en asuntos: líneas, viñetas o punto y coma. */
    fun split(text: String): List<String> = text.split('\n', ';').map { it.replace(bullet, "").trim() }.filter { it.isNotEmpty() }

    fun organize(text: String, now: LocalDateTime, max: Int = 30): List<Organized> = split(text).take(max).map { classify(it, now) }

    fun classify(raw: String, now: LocalDateTime): Organized {
        url.find(raw)?.let { m ->
            val u = m.value.let { if (it.startsWith("www.", true)) "https://$it" else it }
            return Organized(CaptureType.LINK, raw.replace(m.value, "").trim().ifBlank { u }, null, null, u, raw)
        }
        val n = TextNorm.normalize(raw)
        val words = TextNorm.words(raw)
        val today = now.date
        var day: LocalDate? = when {
            "pasado manana" in n -> today.plus(2, DateTimeUnit.DAY)
            // «mañana» = día siguiente, salvo «por/de/la mañana» (franja horaria).
            Regex("(?<!la )\\bmanana\\b").containsMatchIn(n) -> today.plus(1, DateTimeUnit.DAY)
            Regex("\\b(hoy|esta tarde|esta noche)\\b").containsMatchIn(n) -> today
            else -> null
        }
        if (day == null) weekdays.entries.firstOrNull { it.key in words }?.let { (_, dow) ->
            var d = today.plus(1, DateTimeUnit.DAY)
            while (d.dayOfWeek != dow) d = d.plus(1, DateTimeUnit.DAY)
            day = d
        }
        if (day == null) date.find(n)?.let { m ->
            val d = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
            val y = m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt()?.let { if (it < 100) 2000 + it else it }
            runCatching {
                var c = LocalDate(y ?: today.year, mo, d)
                if (y == null && c < today) c = LocalDate(c.year + 1, mo, d)
                day = c
            }
        }
        var t: LocalTime? = null
        time.find(n)?.let { m ->
            val h = (m.groups[1] ?: m.groups[3] ?: m.groups[5])?.value?.toInt()
            val min = (m.groups[2] ?: m.groups[4])?.value?.toInt() ?: 0
            if (h != null && h in 0..23 && min in 0..59) t = LocalTime(if (h in 1..11 && ("tarde" in n || "noche" in n)) h + 12 else h, min)
        }
        if (t == null) { if ("esta tarde" in n) t = LocalTime(18, 0) else if ("esta noche" in n) t = LocalTime(21, 0) }
        if (day == null && t != null) day = if (t!! > now.time) today else today.plus(1, DateTimeUnit.DAY)
        val isAction = words.take(3).any { it in actionVerbs } || n.startsWith("tengo que") || n.startsWith("hay que") || n.startsWith("recordar")
        val type = if (day != null || isAction) CaptureType.TASK else CaptureType.NOTE
        return Organized(type, raw.trim(), day, t, null, raw)
    }
}

/** «Preguntar sobre tus datos»: busca en todo lo guardado y devuelve dónde aparece. */
object DataSearch {
    data class Hit(val section: String, val title: String, val detail: String)

    fun search(d: AppData, query: String, max: Int = 40): List<Hit> {
        val stop = setOf("el", "la", "los", "las", "de", "del", "que", "cuando", "donde", "como", "mi", "mis", "un", "una", "y", "a", "en", "por", "para", "es", "fue", "hay", "tengo", "cual", "cuanto", "cuantos", "lo", "se", "me", "al", "con", "su")
        val terms = TextNorm.words(query).filter { it.length > 1 && it !in stop }
        if (terms.isEmpty()) return emptyList()
        fun hit(text: String) = TextNorm.normalize(text).let { h -> terms.count { h.contains(it) } }
        val out = mutableListOf<Pair<Int, Hit>>()
        fun add(score: Int, h: Hit) { if (score > 0) out += score to h }
        d.notes.forEach { add(hit(it.title + " " + it.body), Hit("Notas", it.title.ifBlank { "Sin título" }, it.body.lineSequence().firstOrNull().orEmpty().take(120))) }
        d.tasks.forEach { add(hit(it.title), Hit("Tareas", it.title, listOfNotNull(it.due?.let(Format::date), if (it.done) "hecha" else "pendiente").joinToString(" · "))) }
        d.events.forEach { add(hit(it.title), Hit("Cuentas atrás", it.title, Format.date(it.date))) }
        d.shopping.forEach { add(hit(it.title), Hit("Compra", it.title, if (it.done) "comprado" else "pendiente")) }
        d.movements.forEach { add(hit(it.category + " " + it.note), Hit("Finanzas", it.note.ifBlank { it.category }, "${if (it.income) "+" else "−"}${Format.money(it.cents)} · ${Format.date(it.date)}")) }
        val kindTitle = RecordSpecs.allKinds.associate { it.kind to it.tab }
        d.records.forEach { r ->
            add(hit(listOf(r.title, r.person, r.place, r.status, r.note, r.tags.joinToString(" ")).joinToString(" ")),
                Hit(kindTitle[r.kind] ?: "Registros", r.title, listOfNotNull(r.date?.let(Format::date), r.place.ifBlank { null }, r.person.ifBlank { null }, r.amountCents?.let(Format::money)).joinToString(" · ")))
        }
        return out.sortedByDescending { it.first }.take(max).map { it.second }
    }
}
