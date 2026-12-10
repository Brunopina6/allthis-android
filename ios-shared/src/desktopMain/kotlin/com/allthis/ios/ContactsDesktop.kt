package com.allthis.ios.data

/** En el ordenador no hay Contactos: las pruebas fijan el contacto que «elige» la persona (null = cancela) o el fallo. */
actual object ContactPicker {
    var next: PickedContact? = null
    var error: String? = null
    var opened = 0

    fun reset() { next = null; error = null; opened = 0 }

    actual fun pick(onResult: (PickedContact?, String?) -> Unit) {
        opened++
        onResult(if (error != null) null else next, error)
    }
}
