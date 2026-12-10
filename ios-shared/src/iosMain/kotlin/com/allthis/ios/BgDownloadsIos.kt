package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDataWritingAtomic
import platform.Foundation.NSDataWritingFileProtectionCompleteUntilFirstUserAuthentication
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileProtectionCompleteUntilFirstUserAuthentication
import platform.Foundation.NSFileProtectionKey
import platform.Foundation.NSFileSize
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSNumber
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLErrorCancelled
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionDownloadDelegateProtocol
import platform.Foundation.NSURLSessionDownloadTask
import platform.Foundation.NSURLSessionDownloadTaskResumeData
import platform.Foundation.NSURLSessionTask
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.downloadTaskWithResumeData
import platform.Foundation.downloadTaskWithURL
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Descargas en segundo plano con URLSession (plan 3.7). Dos sesiones con identificador fijo ([BgQueueLogic.SESSION] y la de
 * «solo Wi-Fi»), creadas al primer uso o cuando iOS despierta a AllThis para entregar lo terminado
 * ([backgroundSessionEvents], llamada desde `application(_:handleEventsForBackgroundURLSession:completionHandler:)`).
 *
 * - Cada tarea lleva en `taskDescription` «id|ruta relativa|máximo» (la ruta absoluta del contenedor cambia).
 * - Al terminar, el archivo se mueve ya a Application Support/descargas/<rel> (iOS borra el temporal al volver del delegado).
 * - Si se corta, los datos para reanudar se guardan en <id>.resume y se usan al volver a pedirla.
 * - Los archivos y la cola quedan con protección «hasta el primer desbloqueo»: iOS puede despertar a AllThis con el iPhone bloqueado.
 *
 * Fuentes: https://developer.apple.com/documentation/foundation/downloading-files-in-the-background y
 * https://developer.apple.com/documentation/uikit/uiapplicationdelegate/application(_:handleeventsforbackgroundurlsession:completionhandler:)
 */
@OptIn(ExperimentalForeignApi::class)
actual object BgTransfer {
    actual var listener: ((BgEvent) -> Unit)? = null
    private val fm get() = NSFileManager.defaultManager
    private val sessions = HashMap<String, NSURLSession>()
    private val delegates = HashMap<String, BgSessionDelegate>()
    /** Tareas de este proceso por id (las de antes se buscan con `getAllTasks`). */
    private val tasks = HashMap<String, NSURLSessionDownloadTask>()
    internal val cancelledIds = HashSet<String>()
    internal val tooBig = HashSet<String>()
    internal val saveErrors = HashMap<String, String>()
    /** Lo que iOS dio para avisar cuando termina de entregar los eventos (uno por sesión). */
    internal val pendingCompletion = HashMap<String, () -> Unit>()

    actual fun available(): Boolean = true

    actual fun folder(): String {
        val base = (fm.URLsForDirectory(NSApplicationSupportDirectory, NSUserDomainMask).first() as NSURL).path!!
        val dir = "$base/descargas"
        if (!fm.fileExistsAtPath(dir)) {
            fm.createDirectoryAtPath(dir, withIntermediateDirectories = true,
                attributes = mapOf<Any?, Any?>(NSFileProtectionKey to NSFileProtectionCompleteUntilFirstUserAuthentication), error = null)
        }
        return dir
    }

    internal fun session(identifier: String): NSURLSession = sessions.getOrPut(identifier) {
        val config = NSURLSessionConfiguration.backgroundSessionConfigurationWithIdentifier(identifier)
        config.sessionSendsLaunchEvents = true
        config.discretionary = false
        config.timeoutIntervalForResource = BgQueueLogic.RESOURCE_TIMEOUT_S
        if (identifier == BgQueueLogic.SESSION_WIFI) { config.allowsCellularAccess = false; config.allowsExpensiveNetworkAccess = false }
        val d = BgSessionDelegate(identifier)
        delegates[identifier] = d
        NSURLSession.sessionWithConfiguration(config, delegate = d, delegateQueue = NSOperationQueue.mainQueue)
    }

    private fun resumeFile(id: String) = folder() + "/" + id + ".resume"

    actual fun start(task: BgTask) {
        val rel = BgQueueLogic.safeRel(task.rel) ?: return emit(BgEvent.Finished(task.id, "Ruta de descarga no válida."))
        if (!task.url.startsWith("https://")) return emit(BgEvent.Finished(task.id, "Solo se descargan enlaces https."))
        val url = NSURL.URLWithString(task.url) ?: return emit(BgEvent.Finished(task.id, "Dirección no válida."))
        if (tasks.containsKey(task.id)) return
        cancelledIds -= task.id; tooBig -= task.id; saveErrors -= task.id
        val s = session(BgQueueLogic.session(task.wifiOnly))
        val resume = NSData.dataWithContentsOfFile(resumeFile(task.id))
        fm.removeItemAtPath(resumeFile(task.id), error = null)
        val t = (resume?.let { s.downloadTaskWithResumeData(it) }) ?: s.downloadTaskWithURL(url)
        t.taskDescription = BgQueueLogic.describe(task.copy(rel = rel))
        tasks[task.id] = t
        t.resume()
    }

    actual fun cancel(id: String) {
        cancelledIds += id
        fm.removeItemAtPath(resumeFile(id), error = null)
        tasks[id]?.let { it.cancel(); return }
        // De un proceso anterior: se busca en las dos sesiones.
        listOf(BgQueueLogic.SESSION, BgQueueLogic.SESSION_WIFI).forEach { sid ->
            session(sid).getAllTasksWithCompletionHandler { list ->
                dispatch_async(dispatch_get_main_queue()) {
                    list?.mapNotNull { it as? NSURLSessionTask }?.filter { BgQueueLogic.parse(it.taskDescription)?.id == id }?.forEach { it.cancel() }
                }
            }
        }
    }

    actual fun saveQueue(text: String): Boolean {
        val data = NSString.create(string = text).dataUsingEncoding(NSUTF8StringEncoding) ?: return false
        return data.writeToFile(folder() + "/" + BgQueueLogic.FILE,
            options = NSDataWritingAtomic or NSDataWritingFileProtectionCompleteUntilFirstUserAuthentication, error = null)
    }

    actual fun loadQueue(): String? = NSString.stringWithContentsOfFile(folder() + "/" + BgQueueLogic.FILE, encoding = NSUTF8StringEncoding, error = null)

    actual fun alive(onResult: (List<String>) -> Unit) {
        val ids = ArrayList<String>()
        var pending = 2
        listOf(BgQueueLogic.SESSION, BgQueueLogic.SESSION_WIFI).forEach { sid ->
            session(sid).getAllTasksWithCompletionHandler { list ->
                dispatch_async(dispatch_get_main_queue()) {
                    list?.mapNotNull { it as? NSURLSessionDownloadTask }?.forEach { t ->
                        BgQueueLogic.parse(t.taskDescription)?.let { p -> ids += p.id; tasks.getOrPut(p.id) { t } }
                    }
                    pending--
                    if (pending == 0) onResult(ids)
                }
            }
        }
    }

    internal fun forgetTask(id: String) { tasks.remove(id) }

    /** Avisa a quien escuche; si aún no hay nadie (iOS despertó a AllThis sin pantalla), la cola guardada se pone al día igual. */
    internal fun emit(ev: BgEvent) {
        val l = listener
        if (l != null) l(ev) else BgQueue.onEvent(ev)
    }

    internal fun saveResume(id: String, data: NSData) {
        data.writeToFile(resumeFile(id), options = NSDataWritingAtomic or NSDataWritingFileProtectionCompleteUntilFirstUserAuthentication, error = null)
    }

    /** Mueve lo descargado a su sitio; null si salió bien, o el motivo. */
    internal fun place(id: String, rel: String, max: Long, status: Int, from: NSURL): String? {
        if (status !in 200..299) return "El servidor respondió con el código $status."
        val size = (fm.attributesOfItemAtPath(from.path!!, error = null)?.get(NSFileSize) as? NSNumber)?.longLongValue ?: 0L
        if (size > max) { tooBig += id; return "Supera el límite de tamaño: se ha cancelado." }
        val safe = BgQueueLogic.safeRel(rel) ?: return "Ruta de descarga no válida."
        val dest = folder() + "/" + safe
        fm.removeItemAtPath(dest, error = null)
        fm.createDirectoryAtPath(dest.substringBeforeLast('/'), withIntermediateDirectories = true,
            attributes = mapOf<Any?, Any?>(NSFileProtectionKey to NSFileProtectionCompleteUntilFirstUserAuthentication), error = null)
        if (!fm.moveItemAtURL(from, NSURL.fileURLWithPath(dest), error = null)) return "No se pudo guardar el archivo."
        fm.setAttributes(mapOf<Any?, Any?>(NSFileProtectionKey to NSFileProtectionCompleteUntilFirstUserAuthentication), ofItemAtPath = dest, error = null)
        return null
    }
}

/** Delegado de una sesión en segundo plano (en la cola principal). Nunca se abre ni ejecuta lo descargado. */
@OptIn(ExperimentalForeignApi::class)
private class BgSessionDelegate(private val identifier: String) : NSObject(), NSURLSessionDownloadDelegateProtocol {
    override fun URLSession(session: NSURLSession, downloadTask: NSURLSessionDownloadTask, didFinishDownloadingToURL: NSURL) {
        val p = BgQueueLogic.parse(downloadTask.taskDescription) ?: return
        val status = (downloadTask.response as? NSHTTPURLResponse)?.statusCode?.toInt() ?: 0
        BgTransfer.place(p.id, p.rel, p.maxBytes, status, didFinishDownloadingToURL)?.let { BgTransfer.saveErrors[p.id] = it }
    }

    override fun URLSession(session: NSURLSession, downloadTask: NSURLSessionDownloadTask, didWriteData: Long, totalBytesWritten: Long, totalBytesExpectedToWrite: Long) {
        val p = BgQueueLogic.parse(downloadTask.taskDescription) ?: return
        if (totalBytesExpectedToWrite > p.maxBytes || totalBytesWritten > p.maxBytes) { BgTransfer.tooBig += p.id; downloadTask.cancel(); return }
        BgTransfer.emit(BgEvent.Progress(p.id, totalBytesWritten, totalBytesExpectedToWrite))
    }

    override fun URLSession(session: NSURLSession, task: NSURLSessionTask, didCompleteWithError: NSError?) {
        val p = BgQueueLogic.parse(task.taskDescription) ?: return
        val id = p.id
        BgTransfer.forgetTask(id)
        val userCancelled = id in BgTransfer.cancelledIds
        // Cortada (sin red, iOS la paró…): se guarda lo bajado para seguir desde ahí la próxima vez.
        if (didCompleteWithError != null && !userCancelled && id !in BgTransfer.tooBig) {
            (didCompleteWithError.userInfo[NSURLSessionDownloadTaskResumeData] as? NSData)?.let { BgTransfer.saveResume(id, it) }
        }
        val cancelledCode = didCompleteWithError?.domain == NSURLErrorDomain && didCompleteWithError?.code == NSURLErrorCancelled
        val err = when {
            id in BgTransfer.tooBig -> "Supera el límite de tamaño: se ha cancelado."
            userCancelled -> DownloadQueue.CANCELLED
            didCompleteWithError != null && cancelledCode -> "Descarga detenida por iOS. Se reanudará al volver a pedirla."
            didCompleteWithError != null && identifier == BgQueueLogic.SESSION_WIFI -> "No se pudo descargar: sin Wi-Fi durante demasiado tiempo (con «Solo con Wi-Fi» no se usan los datos móviles)."
            didCompleteWithError != null -> "No se pudo descargar (sin conexión durante demasiado tiempo o se cortó)."
            else -> BgTransfer.saveErrors.remove(id)
        }
        BgTransfer.cancelledIds -= id; BgTransfer.tooBig -= id
        BgTransfer.emit(BgEvent.Finished(id, err))
    }

    /** iOS ha entregado todo lo pendiente de esta sesión: se le avisa para que pueda volver a suspender la app. */
    override fun URLSessionDidFinishEventsForBackgroundURLSession(session: NSURLSession) {
        val done = BgTransfer.pendingCompletion.remove(identifier) ?: return
        dispatch_async(dispatch_get_main_queue()) { done() }
    }
}

/**
 * La llama Swift desde `application(_:handleEventsForBackgroundURLSession:completionHandler:)`: vuelve a crear la sesión con su
 * identificador (así iOS le entrega los eventos) y guarda [completion] para llamarlo cuando terminen. Si el identificador no es
 * nuestro, se llama enseguida.
 */
@Suppress("unused")
fun backgroundSessionEvents(identifier: String, completion: () -> Unit) {
    if (identifier != BgQueueLogic.SESSION && identifier != BgQueueLogic.SESSION_WIFI) return completion()
    BgTransfer.pendingCompletion[identifier] = completion
    BgTransfer.session(identifier)
    runCatching { TechLog.event("descargas", "despertar") }
}
