package com.allthis.ios.data

/** Archivos de la app en el propio teléfono (iPhone: carpeta Documentos de AllThis, protegida por iOS). */
expect object LocalFiles {
    fun read(name: String): String?
    /** Escritura atómica: o queda el archivo nuevo entero o se conserva el anterior. */
    fun write(name: String, text: String)
    /** Copia de seguridad de un archivo ilegible antes de empezar de cero (nunca se borra). */
    fun keepCopy(name: String, copyName: String)
}
