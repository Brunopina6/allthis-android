package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSBundle
import platform.Foundation.NSDataWritingAtomic
import platform.Foundation.NSDataWritingFileProtectionComplete
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileProtectionComplete
import platform.Foundation.NSFileProtectionKey
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.stringWithContentsOfURL
import platform.Foundation.writeToURL

@OptIn(ExperimentalForeignApi::class)
actual object LocalFiles {
    private val dir: NSURL by lazy {
        NSFileManager.defaultManager.URLsForDirectory(NSDocumentDirectory, NSUserDomainMask).first() as NSURL
    }

    private fun url(name: String): NSURL = dir.URLByAppendingPathComponent(name)!!

    /** null solo si el archivo no existe; si existe y no se puede leer, falla (para no empezar de cero encima). */
    actual fun read(name: String): String? {
        val u = url(name)
        if (!NSFileManager.defaultManager.fileExistsAtPath(u.path!!)) return null
        return NSString.stringWithContentsOfURL(u, NSUTF8StringEncoding, null)
            ?: throw IllegalStateException("No se pudo leer $name")
    }

    /**
     * 11-dic (hoja de ruta 0.14, punto 6): el archivo se escribe ya con la protección puesta (antes se ponía después, y si ese paso
     * fallaba nadie se enteraba). Después se comprueba con los atributos del archivo que iOS la ha aplicado; si no, se vuelve a
     * intentar una vez y el resultado queda en [FileProtection] (Diagnóstico › Tus datos) y en el registro técnico.
     */
    actual fun write(name: String, text: String) {
        val ok = text.encodeToByteArray().toNSData()
            .writeToURL(url(name), options = NSDataWritingAtomic or NSDataWritingFileProtectionComplete, error = null)
        if (!ok) throw IllegalStateException("No se pudo guardar $name")
        runCatching { FileProtection.note(name, ensureProtected(url(name).path!!)) }
    }

    private fun protectedNow(path: String): Boolean =
        NSFileManager.defaultManager.attributesOfItemAtPath(path, error = null)?.get(NSFileProtectionKey) as? String == NSFileProtectionComplete

    private fun ensureProtected(path: String): Boolean {
        if (protectedNow(path)) return true
        NSFileManager.defaultManager.setAttributes(mapOf(NSFileProtectionKey to NSFileProtectionComplete), ofItemAtPath = path, error = null)
        return protectedNow(path)
    }

    actual fun keepCopy(name: String, copyName: String) {
        if (!NSFileManager.defaultManager.copyItemAtURL(url(name), url(copyName), null)) throw IllegalStateException("No se pudo copiar $name")
        // La copia lleva todos tus datos: la misma protección que el original (copiar no siempre la conserva).
        runCatching { FileProtection.note(copyName, ensureProtected(url(copyName).path!!)) }
    }

    actual fun names(prefix: String): List<String> =
        NSFileManager.defaultManager.contentsOfDirectoryAtPath(dir.path!!, error = null).orEmpty()
            .mapNotNull { it as? String }.filter { it.startsWith(prefix) }.sorted()
}

/** CFBundleVersion de AllThis (dentro de LiveContainer, el paquete principal es el de AllThis). 0 si no se puede leer. */
actual object AppBuild {
    actual fun number(): Int = (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleVersion") as? String)?.trim()?.toIntOrNull() ?: 0
}
