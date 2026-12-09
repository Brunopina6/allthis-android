package com.allthis.ios.data

/*
 * Mejoras del 9-dic en Documentos, bóveda, bandeja, buscador y Asistente (ver docs/IOS_DOCUMENTS_REVIEW.md, «🆕 9-dic»).
 * Aquí está la lógica que se puede probar sin pantalla; las pantallas la usan desde ui/.
 */

/** Borrador de «Vaciar mi mente». */
object InboxDraft {
    /**
     * Añade lo dictado al borrador en una línea nueva, como `appendDictation` de Android. Así, con «Separar en asuntos»,
     * cada dictado es un asunto distinto (antes se pegaba con un espacio y dos dictados acababan en un solo asunto).
     */
    fun appendDictation(draft: String, dictated: String): String =
        listOf(draft.trimEnd(), dictated.trim()).filter { it.isNotEmpty() }.joinToString("\n")
}

/** Títulos largos en las barras de arriba (la barra no recorta el texto y un nombre de 300 letras ocupaba media pantalla). */
object LongText {
    /** Largo máximo de un nombre de documento o de nota cifrada (como los títulos de Android, que se cortan al guardar). */
    internal const val MAX_TITLE = 200

    /** Título para la barra: como mucho [max] caracteres, cortado en un espacio si se puede y con «…». */
    fun bar(title: String, max: Int = 40): String {
        val t = title.replace(Regex("\\s+"), " ").trim()
        if (t.length <= max) return t
        val cut = t.take(max)
        // Si el corte cae justo al final de una palabra, se queda entera; si no, se corta en el último espacio.
        val space = if (t[max] == ' ') max else cut.lastIndexOf(' ')
        return (if (space >= max / 2) cut.take(space) else cut).trimEnd('.', ',', ';', ':', ' ') + "…"
    }
}

/** Lo que se guardó desde «Organizar» del Asistente. */
data class OrganizedSaved(val tasks: Int, val notes: Int, val links: Int) {
    val total get() = tasks + notes + links

    /** Mensaje para la persona. Sin enlaces, el de siempre; con enlaces, dice dónde están (Documentos › Enlaces, como Android). */
    fun message(): String = when {
        total == 0 -> "No había nada marcado."
        links == 0 -> "Guardado: $total en Tareas y Notas."
        else -> "Guardado: $total. " + (if (links == 1) "El enlace está" else "Los $links enlaces están") + " en Documentos › Enlaces."
    }
}

/**
 * Guarda lo marcado en «Organizar» del Asistente: tareas (con su fecha y hora), notas y enlaces. Como Android (`AiAssistant.save`,
 * que manda los enlaces a Archivos), los enlaces van a Documentos con la categoría «Enlaces» y no se repiten si ya estaban; si
 * una dirección no vale (no es http ni https), se guarda como nota para no perderla.
 */
fun Store.saveOrganized(items: List<Organized>): OrganizedSaved {
    var tasks = 0; var notes = 0; var links = 0
    for (it in items) {
        when (it.type) {
            CaptureType.TASK -> { addTask(it.title, it.due?.toString(), it.time?.let(HourMin::text)); tasks++ }
            CaptureType.NOTE -> { saveNote(null, it.title.take(60), it.source); notes++ }
            CaptureType.LINK -> {
                val url = it.url ?: it.source
                val title = it.title.takeIf { t -> t != url }.orEmpty()
                if (saveLinkDoc(url, title.take(LongText.MAX_TITLE)) != null) links++
                else { saveNote(null, it.title.take(60), url); notes++ }
            }
        }
    }
    return OrganizedSaved(tasks, notes, links)
}
