package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.convert
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFURLRef
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.writeToFile
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateWithURL
import platform.ImageIO.CGImageSourceGetCount
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UserNotifications.UNShowPreviewsSetting
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Chequeo de seguridad en el iPhone: cómo enseña iOS los avisos con el iPhone bloqueado (`showPreviewsSetting`) y si una foto
 * guardada lleva GPS (ImageIO: `CGImageSourceCopyPropertiesAtIndex`, diccionario «{GPS}»). Solo lee la foto; quitar la ubicación
 * guarda una copia nueva (UIImage → JPEG, sin metadatos) y no borra nada.
 */
@OptIn(ExperimentalForeignApi::class)
actual object SecurityProbe {
    private fun abs(path: String) = if (path.startsWith("/")) path else AppDisk.documents() + "/" + path

    actual fun previews(onResult: (String?) -> Unit) {
        UNUserNotificationCenter.currentNotificationCenter().getNotificationSettingsWithCompletionHandler { s ->
            val r: String? = when (s?.showPreviewsSetting) {
                UNShowPreviewsSetting.UNShowPreviewsSettingAlways -> Previews.ALWAYS
                UNShowPreviewsSetting.UNShowPreviewsSettingWhenAuthenticated -> Previews.UNLOCKED
                UNShowPreviewsSetting.UNShowPreviewsSettingNever -> Previews.NEVER
                else -> null
            }
            dispatch_async(dispatch_get_main_queue()) { onResult(r) }
        }
    }

    actual fun photoHasLocation(path: String): Boolean? {
        val full = abs(path)
        if (!NSFileManager.defaultManager.fileExistsAtPath(full)) return null
        val url = NSURL.fileURLWithPath(full)
        @Suppress("UNCHECKED_CAST")
        val cfUrl = CFBridgingRetain(url) as CFURLRef? ?: return null
        try {
            val src = CGImageSourceCreateWithURL(cfUrl, null) ?: return null
            try {
                if (CGImageSourceGetCount(src).toLong() == 0L) return null
                val props: CFDictionaryRef = CGImageSourceCopyPropertiesAtIndex(src, 0.convert(), null) ?: return null
                val dict = CFBridgingRelease(props) as? Map<*, *> ?: return null
                return dict["{GPS}"] != null
            } finally {
                CFRelease(src)
            }
        } finally {
            CFRelease(cfUrl)
        }
    }

    actual fun stripLocation(path: String): String? {
        val img = UIImage.imageWithContentsOfFile(abs(path)) ?: return null
        val jpg = UIImageJPEGRepresentation(img, 0.92) ?: return null
        val base = path.substringBeforeLast('.', path).removeSuffix("-sin-ubicacion")
        var rel = "$base-sin-ubicacion.jpg"
        var n = 2
        while (NSFileManager.defaultManager.fileExistsAtPath(abs(rel)) && rel != path) { rel = "$base-sin-ubicacion-$n.jpg"; n++ }
        return if (jpg.writeToFile(abs(rel), atomically = true)) rel else null
    }
}
