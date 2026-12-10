import SwiftUI
import UIKit
import AllThisShared
#if canImport(Translation)
import Translation
#endif

/// Traducción en el propio iPhone con el framework Translation de Apple (iOS 18 o posterior).
/// La parte Kotlin (TranslateIos.kt) la llama a través de `TranslatorBridge`; aquí solo se traduce.
/// La primera vez que hace falta un idioma, iOS muestra su propia hoja para descargarlo.
final class AppleTranslator: NSObject, NativeTranslator {
    func translateNative(text: String, from: String?, to: String, done: @escaping (String?, String?) -> Void) {
        #if canImport(Translation)
        if #available(iOS 18.0, *) {
            DispatchQueue.main.async { TranslateHost.run(text: text, from: from, to: to, done: done) }
            return
        }
        #endif
        done(nil, "La traducción de Apple necesita iOS 18 o posterior.")
    }
}

#if canImport(Translation)
@available(iOS 18.0, *)
private struct TranslateRunner: View {
    let config: TranslationSession.Configuration
    let text: String
    let finish: (String?, String?) -> Void

    var body: some View {
        Color.clear
            .frame(width: 1, height: 1)
            .translationTask(config) { session in
                do {
                    let r = try await session.translate(text)
                    finish(r.targetText, nil)
                } catch {
                    finish(nil, "No se pudo traducir. Si iOS pidió descargar el idioma, acepta la descarga y vuelve a intentarlo.")
                }
            }
    }
}

@available(iOS 18.0, *)
private enum TranslateHost {
    /// Una vista SwiftUI invisible dentro de la pantalla actual hace la traducción y se quita al terminar.
    static func run(text: String, from: String?, to: String, done: @escaping (String?, String?) -> Void) {
        guard let top = topController() else { done(nil, "No se pudo abrir el traductor."); return }
        var host: UIViewController?
        var finished = false
        let config = TranslationSession.Configuration(
            source: from.map { Locale.Language(identifier: $0) },
            target: Locale.Language(identifier: to)
        )
        let runner = TranslateRunner(config: config, text: text) { result, error in
            DispatchQueue.main.async {
                if finished { return }
                finished = true
                host?.willMove(toParent: nil)
                host?.view.removeFromSuperview()
                host?.removeFromParent()
                host = nil
                done(result, error)
            }
        }
        let h = UIHostingController(rootView: runner)
        h.view.frame = CGRect(x: 0, y: 0, width: 1, height: 1)
        h.view.backgroundColor = .clear
        h.view.isUserInteractionEnabled = false
        top.addChild(h)
        top.view.addSubview(h.view)
        h.didMove(toParent: top)
        host = h
    }

    private static func topController() -> UIViewController? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let window = scenes.flatMap { $0.windows }.first { $0.isKeyWindow } ?? scenes.first?.windows.first
        var c = window?.rootViewController
        while let p = c?.presentedViewController { c = p }
        return c
    }
}
#endif
