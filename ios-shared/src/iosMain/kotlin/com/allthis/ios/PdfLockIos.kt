package com.allthis.ios.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSURL
import platform.PDFKit.PDFDocument
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue

/** PDF con contraseña (11-dic): PDFKit dice si pide contraseña y lo abre con `unlockWithPassword`, todo en el propio iPhone. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object PdfLock {
    actual fun isLocked(path: String): Boolean {
        if (!path.lowercase().endsWith(".pdf")) return false
        return runCatching { PDFDocument(uRL = NSURL.fileURLWithPath(appPath(path)))?.isLocked == true }.getOrDefault(false)
    }

    actual fun readWithPassword(path: String, candidates: List<String>, languages: List<String>, onResult: (PdfUnlockResult) -> Unit) {
        val abs = appPath(path)
        dispatch_async(dispatch_get_global_queue(0L, 0u)) {
            val r = runCatching { Ocr.readWithPasswords(abs, candidates, languages) }
            dispatch_async(dispatch_get_main_queue()) { onResult(r.getOrNull() ?: PdfUnlockResult.Failed("No se pudo leer el PDF.")) }
        }
    }
}
