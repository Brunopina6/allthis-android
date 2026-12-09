package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSNumber
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionDownloadDelegateProtocol
import platform.Foundation.NSURLSessionDownloadTask
import platform.Foundation.NSURLSessionTask
import platform.Foundation.downloadTaskWithURL
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.NSObject

/** Una descarga con su propia sesión (los avisos llegan en el hilo principal). Nunca se abre ni ejecuta lo descargado. */
@OptIn(ExperimentalForeignApi::class)
private class DownloadDelegate(
    private val dest: String,
    private val maxBytes: Long,
    private val progress: (Long, Long) -> Unit,
    private val done: (String?) -> Unit,
    private val unmetered: Boolean = false,
) : NSObject(), NSURLSessionDownloadDelegateProtocol {
    var userCancelled = false
    private var tooBig = false
    private var saveError: String? = null
    private var finished = false

    override fun URLSession(session: NSURLSession, downloadTask: NSURLSessionDownloadTask, didFinishDownloadingToURL: NSURL) {
        val fm = NSFileManager.defaultManager
        val status = (downloadTask.response as? NSHTTPURLResponse)?.statusCode?.toInt() ?: 0
        if (status !in 200..299) { saveError = "El servidor respondió con el código $status."; return }
        val size = (fm.attributesOfItemAtPath(didFinishDownloadingToURL.path!!, error = null)?.get(NSFileSize) as? NSNumber)?.longLongValue ?: 0L
        if (size > maxBytes) { tooBig = true; return }
        // iOS borra el temporal al volver de aquí: se mueve ya a la carpeta de la app.
        fm.removeItemAtPath(dest, error = null)
        fm.createDirectoryAtPath(dest.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null)
        if (!fm.moveItemAtURL(didFinishDownloadingToURL, NSURL.fileURLWithPath(dest), error = null)) saveError = "No se pudo guardar el archivo."
    }

    override fun URLSession(session: NSURLSession, downloadTask: NSURLSessionDownloadTask, didWriteData: Long, totalBytesWritten: Long, totalBytesExpectedToWrite: Long) {
        if (totalBytesExpectedToWrite > maxBytes || totalBytesWritten > maxBytes) { tooBig = true; downloadTask.cancel(); return }
        progress(totalBytesWritten, totalBytesExpectedToWrite)
    }

    override fun URLSession(session: NSURLSession, task: NSURLSessionTask, didCompleteWithError: NSError?) {
        if (finished) return
        finished = true
        val err = when {
            tooBig -> "Supera el límite de tamaño: se ha cancelado."
            userCancelled -> DownloadQueue.CANCELLED
            didCompleteWithError != null && unmetered -> "No se pudo descargar: sin Wi-Fi o se cortó (con «Solo con Wi-Fi» no se usan los datos móviles)."
            didCompleteWithError != null -> "No se pudo descargar (sin conexión o se cortó)."
            saveError != null -> saveError
            else -> null
        }
        session.finishTasksAndInvalidate()
        Downloader.forget(this)
        done(err)
    }
}

@OptIn(ExperimentalForeignApi::class)
actual object Downloader {
    private val tasks = HashMap<String, Pair<NSURLSessionDownloadTask, DownloadDelegate>>()

    internal fun forget(d: NSObject) { tasks.entries.removeAll { it.value.second === d } }

    actual fun start(id: String, url: String, dest: String, maxBytes: Long, progress: (Long, Long) -> Unit, done: (String?) -> Unit) =
        begin(id, url, dest, maxBytes, false, progress, done)

    actual fun startUnmetered(id: String, url: String, dest: String, maxBytes: Long, progress: (Long, Long) -> Unit, done: (String?) -> Unit) =
        begin(id, url, dest, maxBytes, true, progress, done)

    private fun begin(id: String, url: String, dest: String, maxBytes: Long, unmetered: Boolean, progress: (Long, Long) -> Unit, done: (String?) -> Unit) {
        if (!url.startsWith("https://")) return done("Solo se descargan enlaces https.")
        val u = NSURL.URLWithString(url) ?: return done("Dirección no válida.")
        val d = DownloadDelegate(dest, maxBytes, progress, done, unmetered)
        val config = NSURLSessionConfiguration.defaultSessionConfiguration
        // «Solo con Wi-Fi»: ni datos móviles ni redes caras (compartir internet). Si se pierde la Wi-Fi, falla en vez de seguir por datos.
        if (unmetered) { config.allowsCellularAccess = false; config.allowsExpensiveNetworkAccess = false }
        val session = NSURLSession.sessionWithConfiguration(config, delegate = d, delegateQueue = NSOperationQueue.mainQueue)
        val task = session.downloadTaskWithURL(u)
        tasks[id] = task to d
        task.resume()
    }

    actual fun cancel(id: String) {
        val (task, d) = tasks[id] ?: return
        d.userCancelled = true
        task.cancel()
    }
}

internal actual object MainThread {
    actual fun post(f: () -> Unit) = platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue(), f)
}

actual object LocalNotice {
    actual fun post(id: String, title: String, body: String) {
        val content = UNMutableNotificationContent().apply {
            setTitle(title)
            setBody(body)
            setSound(UNNotificationSound.defaultSound())
        }
        // Sin disparador: se muestra en el acto (si la persona dio permiso de avisos).
        UNUserNotificationCenter.currentNotificationCenter().addNotificationRequest(UNNotificationRequest.requestWithIdentifier(id, content, null), withCompletionHandler = null)
    }
}
