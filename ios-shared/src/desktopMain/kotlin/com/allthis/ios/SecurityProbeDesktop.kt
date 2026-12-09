package com.allthis.ios.data

/**
 * En el ordenador (pruebas): doble determinista. [previewsAnswer] es lo que «dice» iOS de los avisos; [withGps] son las rutas
 * de fotos que «llevan» ubicación. Quitarla crea la copia con el mismo contenido en [FileIo.fake] y sin GPS.
 */
actual object SecurityProbe {
    var previewsAnswer: String? = Previews.UNLOCKED
    val withGps = mutableSetOf<String>()
    var stripWorks = true

    actual fun previews(onResult: (String?) -> Unit) = onResult(previewsAnswer)

    actual fun photoHasLocation(path: String): Boolean? = if (FileIo.readBytes(path) == null) null else path in withGps

    actual fun stripLocation(path: String): String? {
        if (!stripWorks) return null
        val bytes = FileIo.readBytes(path) ?: return null
        val rel = path.substringBeforeLast('.', path) + "-sin-ubicacion.jpg"
        FileIo.fake[rel] = bytes + "-limpia".encodeToByteArray()
        return rel
    }

    fun reset() { previewsAnswer = Previews.UNLOCKED; withGps.clear(); stripWorks = true }
}
