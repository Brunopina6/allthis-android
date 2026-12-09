package com.allthis.ios.data

/**
 * En el ordenador (pruebas): no hay UIKit. Devuelve unos bytes deterministas con forma de PDF y el texto de cada renglón, y recuerda
 * el último documento para comprobarlo. [fail] simula que no se pudo hacer.
 */
actual object PdfRender {
    var last: PdfDoc? = null
    var fail = false
    actual fun render(doc: PdfDoc): ByteArray? {
        last = doc
        if (fail) return null
        val body = PdfLayout.wrap(doc).joinToString("\n") { l -> if (l.value.isBlank()) l.text else "${l.text} | ${l.value}" }
        return "%PDF-1.4\n% Doble de prueba de AllThis\n$body\n%%EOF\n".encodeToByteArray()
    }
}
