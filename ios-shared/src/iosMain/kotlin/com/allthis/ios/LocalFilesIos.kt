package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileProtectionComplete
import platform.Foundation.NSFileProtectionKey
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.stringWithContentsOfURL
import platform.Foundation.writeToURL

@OptIn(ExperimentalForeignApi::class)
actual object LocalFiles {
    private val dir: NSURL by lazy {
        NSFileManager.defaultManager.URLsForDirectory(NSDocumentDirectory, NSUserDomainMask).first() as NSURL
    }

    private fun url(name: String): NSURL = dir.URLByAppendingPathComponent(name)!!

    actual fun read(name: String): String? =
        NSString.stringWithContentsOfURL(url(name), NSUTF8StringEncoding, null)

    actual fun write(name: String, text: String) {
        @Suppress("CAST_NEVER_SUCCEEDS")
        val ok = (text as NSString).writeToURL(url(name), atomically = true, encoding = NSUTF8StringEncoding, error = null)
        if (!ok) throw IllegalStateException("No se pudo guardar $name")
        // Cifrado de iOS: el archivo solo se puede leer con el iPhone desbloqueado.
        NSFileManager.defaultManager.setAttributes(mapOf(NSFileProtectionKey to NSFileProtectionComplete), ofItemAtPath = url(name).path!!, error = null)
    }

    actual fun keepCopy(name: String, copyName: String) {
        NSFileManager.defaultManager.copyItemAtURL(url(name), url(copyName), null)
    }
}
