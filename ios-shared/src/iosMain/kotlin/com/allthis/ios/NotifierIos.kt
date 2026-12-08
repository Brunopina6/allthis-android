package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDateComponents
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.dataTaskWithURL
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.HTTPMethod
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.stringWithContentsOfURL
import platform.Foundation.writeToURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UniformTypeIdentifiers.UTTypeJSON
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNCalendarNotificationTrigger
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

@OptIn(ExperimentalForeignApi::class)
actual object Notifier {
    private val center get() = UNUserNotificationCenter.currentNotificationCenter()

    actual fun requestPermission(onResult: (Boolean) -> Unit) {
        center.requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound or UNAuthorizationOptionBadge) { granted, _ ->
            dispatch_async(dispatch_get_main_queue()) { onResult(granted) }
        }
    }

    actual fun schedule(list: List<PlannedReminder>) {
        installNotificationActions()
        center.getPendingNotificationRequestsWithCompletionHandler { pending ->
            val ours = pending.orEmpty().mapNotNull { (it as? UNNotificationRequest)?.identifier }.filter { it.startsWith(ReminderPlan.PREFIX) }
            if (ours.isNotEmpty()) center.removePendingNotificationRequestsWithIdentifiers(ours)
            list.forEach { r ->
                val content = UNMutableNotificationContent().apply {
                    setTitle(r.title)
                    setBody(r.body)
                    setSound(UNNotificationSound.defaultSound())
                    r.category?.let { setCategoryIdentifier(it) }
                }
                val place = r.place
                val trigger = if (place != null) {
                    val region = platform.CoreLocation.CLCircularRegion(center = platform.CoreLocation.CLLocationCoordinate2DMake(place.lat, place.lon), radius = place.radius.toDouble(), identifier = r.id)
                    region.notifyOnEntry = place.onEntry; region.notifyOnExit = !place.onEntry
                    platform.UserNotifications.UNLocationNotificationTrigger.triggerWithRegion(@Suppress("CAST_NEVER_SUCCEEDS") (region as objcnames.classes.CLRegion), repeats = true)
                } else {
                    val when_ = NSDateComponents().apply {
                    year = r.at.year.toLong(); month = r.at.month.ordinal.toLong() + 1; day = r.at.day.toLong()
                    hour = r.at.hour.toLong(); minute = r.at.minute.toLong(); second = r.at.second.toLong()
                    }
                    UNCalendarNotificationTrigger.triggerWithDateMatchingComponents(when_, repeats = false)
                }
                center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(r.id, content, trigger), withCompletionHandler = null)
            }
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
actual object BackupFiles {
    /** El selector de archivos no guarda su delegado: se mantiene aquí mientras está abierto. */
    private var delegate: PickerDelegate? = null

    internal fun top(): UIViewController? {
        @Suppress("DEPRECATION")
        val window = UIApplication.sharedApplication.windows.mapNotNull { it as? UIWindow }.firstOrNull { it.isKeyWindow() }
            ?: UIApplication.sharedApplication.windows.firstOrNull() as? UIWindow
        var vc = window?.rootViewController
        while (vc?.presentedViewController != null) vc = vc.presentedViewController
        return vc
    }

    actual fun share(fileName: String, text: String) {
        val url = NSURL.fileURLWithPath(NSTemporaryDirectory() + fileName)
        @Suppress("CAST_NEVER_SUCCEEDS")
        val ok = (text as NSString).writeToURL(url, atomically = true, encoding = NSUTF8StringEncoding, error = null)
        if (!ok) throw IllegalStateException("No se pudo preparar la copia")
        val sheet = UIActivityViewController(activityItems = listOf(url), applicationActivities = null)
        top()?.presentViewController(sheet, animated = true, completion = null)
    }

    actual fun shareText(text: String) {
        top()?.presentViewController(UIActivityViewController(activityItems = listOf(text), applicationActivities = null), animated = true, completion = null)
    }

    actual fun pickText(onPicked: (String?) -> Unit) = present(listOf(platform.UniformTypeIdentifiers.UTTypePlainText, platform.UniformTypeIdentifiers.UTTypeData), onPicked)

    actual fun pick(onPicked: (String?) -> Unit) = present(listOf(UTTypeJSON), onPicked)

    actual fun pickBytes(onPicked: (ByteArray?) -> Unit) {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(platform.UniformTypeIdentifiers.UTTypeData), asCopy = true)
        val d = BytesDelegate { b -> bytesDelegate = null; onPicked(b) }
        bytesDelegate = d
        picker.delegate = d
        top()?.presentViewController(picker, animated = true, completion = null)
    }
    private var bytesDelegate: BytesDelegate? = null

    private class BytesDelegate(private val done: (ByteArray?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
            val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL
            val scoped = url?.startAccessingSecurityScopedResource() == true
            val data = url?.let { platform.Foundation.NSData.create(contentsOfURL = it) }
            if (scoped) url?.stopAccessingSecurityScopedResource()
            done(data?.toByteArray())
        }

        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = done(null)
    }

    private fun present(types: List<*>, onPicked: (String?) -> Unit) {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = types, asCopy = true)
        val d = PickerDelegate { text -> delegate = null; onPicked(text) }
        delegate = d
        picker.delegate = d
        top()?.presentViewController(picker, animated = true, completion = null)
    }

    private class PickerDelegate(private val done: (String?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
            val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL
            val scoped = url?.startAccessingSecurityScopedResource() == true
            val text = url?.let { NSString.stringWithContentsOfURL(it, NSUTF8StringEncoding, null) ?: NSString.stringWithContentsOfURL(it, platform.Foundation.NSISOLatin1StringEncoding, null) }
            if (scoped) url?.stopAccessingSecurityScopedResource()
            done(text)
        }

        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = done(null)
    }
}

actual object Net {
    actual fun get(url: String, onResult: (String?) -> Unit) {
        val u = NSURL.URLWithString(url) ?: return onResult(null)
        val task = platform.Foundation.NSURLSession.sharedSession.dataTaskWithURL(url = u, completionHandler = { data: platform.Foundation.NSData?, response: platform.Foundation.NSURLResponse?, error: platform.Foundation.NSError? ->
            val code = (response as? platform.Foundation.NSHTTPURLResponse)?.statusCode ?: 0L
            val text = if (error == null && data != null && code in 200L..299L) NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString() else null
            dispatch_async(dispatch_get_main_queue()) { onResult(text) }
        })
        task.resume()
    }

    actual fun probe(url: String, onResult: (Int?, String?) -> Unit) = netProbe(url, onResult)
}

internal fun netProbe(url: String, onResult: (Int?, String?) -> Unit) {
    val u = NSURL.URLWithString(url) ?: return onResult(null, null)
    val req = platform.Foundation.NSMutableURLRequest(uRL = u, cachePolicy = platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData, timeoutInterval = 8.0).apply { HTTPMethod = "HEAD" }
    val task = platform.Foundation.NSURLSession.sharedSession.dataTaskWithRequest(req, completionHandler = { _: platform.Foundation.NSData?, response: platform.Foundation.NSURLResponse?, _: platform.Foundation.NSError? ->
        val http = response as? platform.Foundation.NSHTTPURLResponse
        dispatch_async(dispatch_get_main_queue()) { onResult(http?.statusCode?.toInt(), http?.MIMEType) }
    })
    task.resume()
}

/** Con la app abierta, iOS no muestra los avisos salvo que se le pida: banner, sonido y lista. */
// La delegada es débil en iOS: se guarda aquí para que no se libere. Una clase (no un object) porque Kotlin/Native no admite objects que heredan de NSObject.
private val foreground = Foreground()

private var actionsInstalled = false

/**
 * Pone el delegado de avisos y registra los botones de las tareas («Posponer 10 min», «Posponer 1 h», «Hecho»).
 * Swift lo llama al arrancar (`AllThisApp.init`): iOS pide el delegado antes de terminar de abrir la app para entregar
 * el botón pulsado aunque la app estuviera cerrada. También se llama al programar avisos (no hace nada la segunda vez).
 */
@Suppress("unused")
fun installNotificationActions() {
    val center = UNUserNotificationCenter.currentNotificationCenter()
    if (center.delegate == null) center.delegate = foreground
    if (actionsInstalled) return
    actionsInstalled = true
    // Sin la opción «foreground»: posponer o marcar hecho no abre la app.
    val actions = NotificationActions.taskButtons.map { (id, title) -> platform.UserNotifications.UNNotificationAction.actionWithIdentifier(id, title, 0uL) }
    val task = platform.UserNotifications.UNNotificationCategory.categoryWithIdentifier(NotificationActions.taskCategory, actions, emptyList<String>(), 0uL)
    center.setNotificationCategories(setOf(task))
}

private class Foreground : NSObject(), platform.UserNotifications.UNUserNotificationCenterDelegateProtocol {
    override fun userNotificationCenter(center: UNUserNotificationCenter, willPresentNotification: platform.UserNotifications.UNNotification, withCompletionHandler: (platform.UserNotifications.UNNotificationPresentationOptions) -> Unit) {
        withCompletionHandler(platform.UserNotifications.UNNotificationPresentationOptionBanner or platform.UserNotifications.UNNotificationPresentationOptionSound or platform.UserNotifications.UNNotificationPresentationOptionList)
    }

    /** Botón pulsado en un aviso: se aplica en el hilo principal sobre los datos compartidos con la pantalla. */
    override fun userNotificationCenter(center: UNUserNotificationCenter, didReceiveNotificationResponse: platform.UserNotifications.UNNotificationResponse, withCompletionHandler: () -> Unit) {
        val action = didReceiveNotificationResponse.actionIdentifier
        val id = didReceiveNotificationResponse.notification.request.identifier
        dispatch_async(dispatch_get_main_queue()) {
            runCatching { NotificationActions.handle(AppStore.shared, id, action) }
            withCompletionHandler()
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
actual object Biometrics {
    actual fun kind(): String? {
        val ctx = platform.LocalAuthentication.LAContext()
        if (!ctx.canEvaluatePolicy(platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication, error = null)) return null
        return when (ctx.biometryType) {
            platform.LocalAuthentication.LABiometryTypeFaceID -> "Face ID"
            platform.LocalAuthentication.LABiometryTypeTouchID -> "Touch ID"
            else -> "el código del iPhone"
        }
    }

    actual fun authenticate(reason: String, onResult: (Boolean) -> Unit) {
        val ctx = platform.LocalAuthentication.LAContext()
        ctx.evaluatePolicy(platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication, localizedReason = reason) { ok, _ ->
            dispatch_async(dispatch_get_main_queue()) { onResult(ok) }
        }
    }

    actual fun onBackground(f: () -> Unit): () -> Unit {
        val nc = platform.Foundation.NSNotificationCenter.defaultCenter
        val token = nc.addObserverForName(platform.UIKit.UIApplicationDidEnterBackgroundNotification, `object` = null, queue = platform.Foundation.NSOperationQueue.mainQueue) { _ -> f() }
        return { nc.removeObserver(token) }
    }
}
