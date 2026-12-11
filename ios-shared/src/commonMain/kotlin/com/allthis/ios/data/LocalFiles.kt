package com.allthis.ios.data

/** Archivos de la app en el propio teléfono (iPhone: carpeta Documentos de AllThis, protegida por iOS). */
expect object LocalFiles {
    fun read(name: String): String?
    /**
     * Escritura atómica: o queda el archivo nuevo entero o se conserva el anterior. En el iPhone, además, con la protección «solo
     * con el iPhone desbloqueado», y se comprueba que iOS la ha aplicado de verdad ([FileProtection]).
     */
    fun write(name: String, text: String)
    /** Copia de seguridad de un archivo ilegible antes de empezar de cero (nunca se borra). */
    fun keepCopy(name: String, copyName: String)
    /** Nombres de los archivos de la carpeta (sin subcarpetas) que empiezan por [prefix]. Vacío si no hay o no se puede mirar. */
    fun names(prefix: String): List<String>
}
