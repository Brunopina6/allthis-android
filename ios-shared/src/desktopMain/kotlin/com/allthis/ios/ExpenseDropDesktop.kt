package com.allthis.ios.data

/**
 * En el ordenador no hay acción de Atajos: los archivos que dejaría «Registrar gasto en AllThis» se ponen a mano en las pruebas
 * ([put]) y se ve cómo quedan ([done], [failed]). Nada se borra, como en el iPhone.
 */
actual object ExpenseDrop {
    private val files = linkedMapOf<String, DropFile>()
    val done = mutableListOf<String>()
    val failed = mutableListOf<String>()
    var notifyFlag = false
    /** Ruta del atajo firmado que «viaja» en la app (null = no hay, como ahora en iosApp/AllThis/Resources). */
    var bundled: String? = null
    var shared = 0
    /** En las pruebas: la carpeta no se puede leer. */
    var readFails = false

    /** Pruebas: la acción deja un archivo. */
    fun put(name: String, text: String, createdAt: Long) { files[name] = DropFile(name, text, createdAt) }

    fun reset() { files.clear(); done.clear(); failed.clear(); notifyFlag = false; bundled = null; shared = 0; readFails = false }

    actual fun pending(): List<DropFile> {
        if (readFails) throw IllegalStateException("sin acceso")
        return files.values.filter { it.name !in done && it.name !in failed }.sortedBy { it.createdAt }.take(200)
    }

    actual fun finish(name: String, ok: Boolean): String? {
        if (name !in files) return "No está el archivo."
        if (ok) done += name else failed += name
        return null
    }

    actual fun setNotify(on: Boolean) { notifyFlag = on }
    actual fun bundledShortcut(): String? = bundled
    actual fun shareBundledShortcut(): Boolean { if (bundled == null) return false; shared++; return true }
}
