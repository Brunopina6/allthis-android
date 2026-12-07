package com.allthis.ios.data

import java.io.File

/** Solo para pruebas en el ordenador: una carpeta temporal (propiedad «allthis.ios.dir»). */
actual object LocalFiles {
    private val dir: File
        get() = File(System.getProperty("allthis.ios.dir") ?: (System.getProperty("java.io.tmpdir") + "/allthis-ios-preview")).apply { mkdirs() }

    actual fun read(name: String): String? = File(dir, name).takeIf { it.exists() }?.readText()

    actual fun write(name: String, text: String) {
        val tmp = File(dir, "$name.tmp")
        tmp.writeText(text)
        val target = File(dir, name)
        if (!tmp.renameTo(target)) { target.delete(); tmp.renameTo(target) }
    }

    actual fun keepCopy(name: String, copyName: String) { File(dir, name).copyTo(File(dir, copyName), overwrite = false) }
}
