package com.allthis.ios.data

/**
 * Copiar datos sensibles con caducidad y solo en este iPhone (9-dic, 2.ª ronda). Cierra el hueco con `EXTRA_IS_SENSITIVE` de
 * Android: allí el sistema oculta la vista previa; aquí iOS borra lo copiado a los [AppData.clipboardSeconds] segundos y no lo pasa
 * por el Portapapeles universal al Mac o al iPad ([Clipboard.copySensitive]).
 */
object SensitiveClip {
    val choices = listOf(30, 60, 300)
    internal const val DEFAULT_SECONDS = 60

    /** Un valor de [choices]; cualquier otro (copias antiguas o manipuladas) vuelve al de fábrica. */
    fun normalize(seconds: Int): Int = if (seconds in choices) seconds else DEFAULT_SECONDS

    /** 30 → «30 s»; 60 → «1 min»; 300 → «5 min». */
    fun label(seconds: Int): String = normalize(seconds).let { if (it < 60) "$it s" else "${it / 60} min" }

    fun message(seconds: Int, what: String = "Copiado"): String = "$what; se borrará en ${label(seconds)}"

    /** Copia [text] como sensible y devuelve el aviso para la pantalla («Copiado; se borrará en 1 min»). */
    fun copy(text: String, seconds: Int, what: String = "Copiado"): String {
        val s = normalize(seconds)
        Clipboard.copySensitive(text, s)
        return message(s, what)
    }
}

fun Store.setClipboardSeconds(seconds: Int) = update { it.copy(clipboardSeconds = SensitiveClip.normalize(seconds)) }
