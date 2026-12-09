package com.allthis.ios.data

/**
 * En el ordenador (pruebas): doble determinista. [previewsAnswer] es lo que «dice» iOS de los avisos; [withGps] son las rutas
 * de fotos que «llevan» ubicación. Quitarla crea la copia con el mismo contenido en [FileIo.fake] y sin GPS: en su mismo formato
 * (como `CGImageDestinationCopyImageSource` en el iPhone) o, con [losslessWorks] en false, como JPEG solo para JPEG y HEIC.
 */
actual object SecurityProbe {
    var previewsAnswer: String? = Previews.UNLOCKED
    val withGps = mutableSetOf<String>()
    var stripWorks = true
    /** false: iOS no sabe quitar el GPS de ese formato sin volver a comprimir la imagen. */
    var losslessWorks = true

    actual fun previews(onResult: (String?) -> Unit) = onResult(previewsAnswer)

    actual fun photoHasLocation(path: String): Boolean? = if (FileIo.readBytes(path) == null) null else path in withGps

    actual fun stripLocation(path: String): String? {
        if (!stripWorks) return null
        val bytes = FileIo.readBytes(path) ?: return null
        val ext = path.substringAfterLast('.', "").lowercase()
        val outExt = when {
            losslessWorks -> path.substringAfterLast('.', "jpg")
            ext in lossyFallback -> "jpg"
            else -> return null
        }
        val rel = path.substringBeforeLast('.', path) + "-sin-ubicacion.$outExt"
        FileIo.fake[rel] = bytes + "-limpia".encodeToByteArray()
        return rel
    }

    fun reset() { previewsAnswer = Previews.UNLOCKED; withGps.clear(); stripWorks = true; losslessWorks = true }
}
