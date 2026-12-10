import SwiftUI
import UIKit
import AllThisShared

/// Accesos rápidos del icono (mantener pulsado), los mismos que en Android: Añadir, Buscar, Leer QR y Traducir.
/// Cada uno lleva su enlace allthis:// en `type` y se entrega a la parte Kotlin (IncomingLinks) igual que un enlace de Atajos:
/// nada se guarda, solo se abre la sección. Dentro de LiveContainer el icono es el de LiveContainer y no salen.
enum QuickActions {
    static let items: [UIApplicationShortcutItem] = [
        UIApplicationShortcutItem(type: "allthis://nuevo", localizedTitle: "Añadir", localizedSubtitle: "Añadir algo nuevo",
                                  icon: UIApplicationShortcutIcon(systemImageName: "plus.circle"), userInfo: nil),
        UIApplicationShortcutItem(type: "allthis://buscar", localizedTitle: "Buscar", localizedSubtitle: "Buscar en AllThis",
                                  icon: UIApplicationShortcutIcon(systemImageName: "magnifyingglass"), userInfo: nil),
        UIApplicationShortcutItem(type: "allthis://qr", localizedTitle: "Leer QR", localizedSubtitle: "Leer un código QR",
                                  icon: UIApplicationShortcutIcon(systemImageName: "qrcode.viewfinder"), userInfo: nil),
        UIApplicationShortcutItem(type: "allthis://traducir", localizedTitle: "Traducir", localizedSubtitle: "Abrir el traductor",
                                  icon: UIApplicationShortcutIcon(systemImageName: "character.bubble"), userInfo: nil),
    ]

    /// Entrega el acceso pulsado. Solo acepta los enlaces de la lista (no cualquier `type`).
    @discardableResult
    static func handle(_ item: UIApplicationShortcutItem) -> Bool {
        guard items.contains(where: { $0.type == item.type }) else { return false }
        return IncomingLinks.shared.handle(url: item.type)
    }
}

/// Delegado de la app: registra los accesos y pone el delegado de escena que los recibe.
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        application.shortcutItems = QuickActions.items
        // Plan 3.6 (10-dic): tarea ligera en segundo plano. Apple pide registrarla antes de que termine de abrirse la app;
        // la parte Kotlin solo la registra instalada directamente y si el Info.plist la declara (en LiveContainer, nunca).
        InicioIosKt.registerBackgroundTasks()
        return true
    }

    /// Plan 3.7 (10-dic): iOS despierta a AllThis cuando terminan las descargas en segundo plano (modelo de IA, File Finder).
    /// Kotlin vuelve a crear la sesión con ese identificador y llama a `completionHandler` cuando ha recibido todo.
    /// Fuente: https://developer.apple.com/documentation/uikit/uiapplicationdelegate/application(_:handleeventsforbackgroundurlsession:completionhandler:)
    func application(_ application: UIApplication, handleEventsForBackgroundURLSession identifier: String,
                     completionHandler: @escaping () -> Void) {
        BgDownloadsIosKt.backgroundSessionEvents(identifier: identifier, completion: completionHandler)
    }

    func application(_ application: UIApplication, configurationForConnecting connectingSceneSession: UISceneSession,
                     options: UIScene.ConnectionOptions) -> UISceneConfiguration {
        // Con la app cerrada, el acceso pulsado llega aquí al abrirla.
        if let item = options.shortcutItem { QuickActions.handle(item) }
        // Con la app cerrada, un enlace web compartido puede llegar aquí como actividad (ver QuickActionSceneDelegate).
        for activity in options.userActivities where activity.activityType == NSUserActivityTypeBrowsingWeb {
            if let url = activity.webpageURL { _ = IncomingLinks.shared.handleWeb(url: url.absoluteString) }
        }
        let config = UISceneConfiguration(name: nil, sessionRole: connectingSceneSession.role)
        config.delegateClass = QuickActionSceneDelegate.self
        return config
    }
}

/// Con la app ya abierta (o en segundo plano), iOS entrega el acceso a la escena.
final class QuickActionSceneDelegate: NSObject, UIWindowSceneDelegate {
    func windowScene(_ windowScene: UIWindowScene, performActionFor shortcutItem: UIApplicationShortcutItem,
                     completionHandler: @escaping (Bool) -> Void) {
        completionHandler(QuickActions.handle(shortcutItem))
    }

    /// Enlaces web que llegan como actividad con la app abierta: así los entrega LiveContainer al compartir un enlace
    /// (UIActivityContinuationManager con NSUserActivityTypeBrowsingWeb). Por si SwiftUI no llama a onContinueUserActivity
    /// al haber un delegado de escena propio; si llegan por los dos sitios, Kotlin los cuenta una vez.
    func scene(_ scene: UIScene, continue userActivity: NSUserActivity) {
        guard userActivity.activityType == NSUserActivityTypeBrowsingWeb, let url = userActivity.webpageURL else { return }
        _ = IncomingLinks.shared.handleWeb(url: url.absoluteString)
    }
}
