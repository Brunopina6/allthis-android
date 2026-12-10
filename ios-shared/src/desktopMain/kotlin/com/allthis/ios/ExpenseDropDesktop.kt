package com.allthis.ios.data

/**
 * En el ordenador no hay acción de Atajos: los archivos que dejaría «Registrar gasto en AllThis» se ponen a mano en las pruebas
 * ([put]) y se ve cómo quedan ([done], [failed], [textOf]). Como en el iPhone, lo tratado se vacía y solo se quitan los marcadores
 * vacíos más antiguos.
 */
actual object ExpenseDrop {
    private val files = linkedMapOf<String, DropFile>()
    val done = mutableListOf<String>()
    val failed = mutableListOf<String>()
    /** Archivos vaciados al tratarlos y marcadores vacíos quitados por [prune]. */
    val scrubbed = mutableListOf<String>()
    val pruned = mutableListOf<String>()
    /** Contenido de la marca «avisar-gasto» (null = no hay marca). */
    var flagText: String? = null
    val notifyFlag: Boolean get() = flagText != null
    /** Ruta del atajo firmado que «viaja» en la app (null = no hay, como ahora en iosApp/AllThis/Resources). */
    var bundled: String? = null
    var shared = 0
    /** En las pruebas: la carpeta no se puede leer. */
    var readFails = false
    /** En las pruebas: la app trae Metadata.appintents (como la IPA de la CI). */
    var metadata = true

    /** Pruebas: la acción deja un archivo. */
    fun put(name: String, text: String, createdAt: Long) { files[name] = DropFile(name, text, createdAt) }

    /** Pruebas: lo que hay ahora dentro del archivo. */
    fun textOf(name: String): String? = files[name]?.text

    fun reset() {
        files.clear(); done.clear(); failed.clear(); scrubbed.clear(); pruned.clear(); flagText = null; bundled = null; shared = 0; readFails = false; metadata = true
    }

    actual fun pending(): List<DropFile> {
        if (readFails) throw IllegalStateException("sin acceso")
        return files.values.filter { it.name !in done && it.name !in failed }.sortedBy { it.createdAt }.take(200)
    }

    actual fun finish(name: String, ok: Boolean, scrub: Boolean): String? {
        val f = files[name] ?: return "No está el archivo."
        if (scrub) { files[name] = f.copy(text = SCRUBBED); scrubbed += name }
        if (ok) done += name else failed += name
        return null
    }

    actual fun prune(keep: Int): Int {
        val old = done.filter { files[it]?.text == SCRUBBED }.sortedBy { files[it]?.createdAt ?: 0 }.dropLast(keep)
        old.forEach { files.remove(it); done.remove(it); pruned += it }
        return old.size
    }

    actual fun setNotifyFlag(text: String?) { flagText = text }
    actual fun actionMetadata(): Boolean = metadata
    actual fun bundledShortcut(): String? = bundled
    actual fun shareBundledShortcut(): Boolean { if (bundled == null) return false; shared++; return true }

    internal const val SCRUBBED = """{"v":1,"tratado":"1"}"""
}
