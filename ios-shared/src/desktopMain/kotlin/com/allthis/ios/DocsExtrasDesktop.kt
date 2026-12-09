package com.allthis.ios.data

/**
 * En el ordenador (pruebas): el brillo es un número que se puede mirar y las páginas «renderizadas» se fijan en las pruebas.
 * Por defecto una imagen se devuelve tal cual (una página) y un PDF no se puede renderizar.
 */
actual object ScreenShow {
    /** Brillo simulado (0–1) y si la pantalla puede apagarse sola. */
    var brightness = 0.4
    var idleTimerDisabled = false
    var active = false
    private var saved: Double? = null
    var starts = 0
    /** Páginas que devuelve para un PDF (null = falla con [error]). */
    var pdfPages: List<ByteArray>? = null
    var error = "No se pudo preparar el documento para enseñarlo."

    actual fun start() {
        starts++
        if (saved == null) saved = brightness
        brightness = 1.0; idleTimerDisabled = true; active = true
    }

    actual fun stop() {
        saved?.let { brightness = it }
        saved = null; idleTimerDisabled = false; active = false
    }

    actual fun pages(bytes: ByteArray, mime: String, onResult: (List<ByteArray>?, String?) -> Unit) {
        val r = if (mime == "application/pdf") pdfPages else listOf(bytes)
        onResult(r, if (r == null) error else null)
    }

    fun reset() { brightness = 0.4; idleTimerDisabled = false; active = false; saved = null; starts = 0; pdfPages = null }
}

/** PDF del plan: guarda lo que se le pide (contenido y contraseña) y devuelve unos bytes que empiezan como un PDF. */
actual object PlanPdf {
    var lastDoc: PlanDoc? = null
    var lastPassword: String? = null
    var fail = false
    actual fun build(doc: PlanDoc, password: String): ByteArray? {
        if (fail) return null
        lastDoc = doc; lastPassword = password
        return ("%PDF-1.7 (prueba, cifrado)\n" + LostPhonePlan.text(doc)).encodeToByteArray()
    }
}
