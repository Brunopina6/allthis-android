package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSBundle
import platform.Foundation.NSDate
import platform.Foundation.NSFileCreationDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileProtectionCompleteUntilFirstUserAuthentication
import platform.Foundation.NSFileProtectionKey
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile
import platform.UIKit.UIActivityViewController

/**
 * Carpeta «Application Support/BuzonGastos», la misma en la que escribe la acción de Atajos «Registrar gasto en AllThis»
 * (`iosApp/AllThis/ExpenseIntent.swift`, `BuzonGastos.carpeta()`). Cada gasto es un archivo `gasto-<ms>-<uuid>.json`; al
 * tratarlo se renombra a `.hecho` (o `.error`), nunca se borra. Dentro de LiveContainer la acción no existe y no hay archivos.
 */
@OptIn(ExperimentalForeignApi::class)
actual object ExpenseDrop {
    private const val FOLDER = "BuzonGastos"
    private const val NOTIFY_FLAG = "avisar-gasto"
    private const val SHORTCUT = "Registrar gasto en AllThis"
    private val fm get() = NSFileManager.defaultManager

    private fun dir(create: Boolean): String? {
        val base = (fm.URLsForDirectory(NSApplicationSupportDirectory, NSUserDomainMask).firstOrNull() as? NSURL)?.path ?: return null
        val d = "$base/$FOLDER"
        if (create && !fm.fileExistsAtPath(d)) {
            fm.createDirectoryAtPath(d, withIntermediateDirectories = true,
                attributes = mapOf<Any?, Any?>(NSFileProtectionKey to NSFileProtectionCompleteUntilFirstUserAuthentication), error = null)
        }
        return d
    }

    actual fun pending(): List<DropFile> {
        val d = dir(create = false) ?: return emptyList()
        if (!fm.fileExistsAtPath(d)) return emptyList()
        val names = fm.contentsOfDirectoryAtPath(d, error = null)?.mapNotNull { it as? String } ?: return emptyList()
        val out = ArrayList<DropFile>()
        for (n in names.filter { it.endsWith(".json") }.sorted().take(200)) {
            val p = "$d/$n"
            val text = NSString.stringWithContentsOfFile(p, NSUTF8StringEncoding, null) ?: continue
            val a = fm.attributesOfItemAtPath(p, error = null)
            val date = (a?.get(NSFileCreationDate) as? NSDate) ?: (a?.get(NSFileModificationDate) as? NSDate)
            val ms = ((date?.timeIntervalSince1970 ?: 0.0) * 1000).toLong()
            // Un archivo enorme no es de la acción: se trata como ilegible (se aparta, no se borra).
            out += DropFile(n, if (text.length > 20_000) "" else text, ms)
        }
        return out.sortedBy { it.createdAt }
    }

    actual fun finish(name: String, ok: Boolean): String? {
        val d = dir(create = false) ?: return "No está la carpeta."
        if (name.contains('/') || !name.endsWith(".json")) return "Nombre no válido."
        val from = "$d/$name"
        val to = "$d/" + name.removeSuffix(".json") + if (ok) ".hecho" else ".error"
        if (!fm.fileExistsAtPath(from)) return "Ya no está el archivo."
        if (fm.fileExistsAtPath(to)) return "Ya estaba tratado."
        return if (fm.moveItemAtPath(from, toPath = to, error = null)) null else "No se pudo marcar el archivo."
    }

    actual fun setNotify(on: Boolean) {
        val d = dir(create = true) ?: return
        val p = "$d/$NOTIFY_FLAG"
        if (on) {
            @Suppress("CAST_NEVER_SUCCEEDS")
            ("1" as NSString).writeToFile(p, atomically = true, encoding = NSUTF8StringEncoding, error = null)
        } else if (fm.fileExistsAtPath(p)) {
            // La marca es un ajuste de AllThis (no un dato de la persona): quitarla es apagar el aviso.
            fm.removeItemAtPath(p, error = null)
        }
    }

    actual fun bundledShortcut(): String? = NSBundle.mainBundle.pathForResource(SHORTCUT, ofType = "shortcut")

    actual fun shareBundledShortcut(): Boolean {
        val p = bundledShortcut() ?: return false
        val top = BackupFiles.top() ?: return false
        top.presentViewController(UIActivityViewController(activityItems = listOf(NSURL.fileURLWithPath(p)), applicationActivities = null), animated = true, completion = null)
        return true
    }
}
