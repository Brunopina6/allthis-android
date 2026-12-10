package com.allthis.ios.data

/**
 * En el ordenador no hay acción de Atajos: los archivos que dejaría «Evento del coche en AllThis» se ponen a mano en las pruebas
 * ([put]) y se ve cómo quedan ([done], [failed], [textOf]). Como en el iPhone, lo tratado se vacía.
 */
actual object CarDrop {
    private val files = linkedMapOf<String, CarDropFile>()
    val done = mutableListOf<String>()
    val failed = mutableListOf<String>()
    /** En las pruebas: la carpeta no se puede leer. */
    var readFails = false
    internal const val SCRUBBED = """{"v":1,"tratado":"1"}"""

    /** Pruebas: la acción deja un archivo. */
    fun put(name: String, text: String, createdAt: Long) { files[name] = CarDropFile(name, text, createdAt) }

    /** Pruebas: lo que hay ahora dentro del archivo. */
    fun textOf(name: String): String? = files[name]?.text

    /** En las pruebas: la app trae los metadatos de la acción del coche (EventoCocheIntent en Metadata.appintents). */
    var metadata = true

    fun reset() { files.clear(); done.clear(); failed.clear(); readFails = false; metadata = true }

    actual fun pending(): List<CarDropFile> {
        if (readFails) throw IllegalStateException("sin acceso")
        return files.values.filter { it.name !in done && it.name !in failed }.sortedBy { it.createdAt }.take(200)
    }

    actual fun finish(name: String, ok: Boolean, scrub: Boolean): String? {
        val f = files[name] ?: return "No está el archivo."
        if (scrub) files[name] = f.copy(text = SCRUBBED)
        if (ok) done += name else failed += name
        return null
    }

    actual fun actionMetadata(): Boolean = metadata

    actual fun prune(keep: Int): Int {
        val old = done.filter { files[it]?.text == SCRUBBED }.sortedBy { files[it]?.createdAt ?: 0 }.dropLast(keep)
        old.forEach { files.remove(it); done.remove(it) }
        return old.size
    }
}
