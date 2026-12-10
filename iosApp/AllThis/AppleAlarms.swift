import Foundation
import SwiftUI
import AllThisShared
#if canImport(AlarmKit)
import AlarmKit
import ActivityKit
import AppIntents
#endif

/// Alarmas de verdad con AlarmKit (iOS 26 o posterior): suenan con el iPhone en silencio y a pantalla completa, con el botón
/// «Parar» del sistema. La parte Kotlin (AvisosFiables.kt y AlarmsIos.kt) decide qué alarmas tocan y comprueba antes que la app que
/// se ejecuta declara `NSAlarmKitUsageDescription` (dentro de LiveContainer, la de LiveContainer); aquí solo se ponen y se quitan.
/// Solo alarmas de fecha fija (`.fixed`): sin cuenta atrás ni botones propios, que necesitan una extensión o intents.
/// Los avisos a Kotlin pueden ir desde cualquier hilo (Kotlin los pasa al principal).
final class AppleAlarms: NSObject, NativeAlarms {
    /// Registro propio de las alarmas de AllThis (clave del aviso → «uuid|segundos|título»): dentro de LiveContainer,
    /// `AlarmManager.alarms` también devuelve las de otras apps invitadas, y esas no se tocan nunca.
    static let registryKey = "allthis.alarmas.registro"
    /// La última sincronización lanzada (la siguiente la espera) y el cerrojo que protege la variable.
    private let syncLock = NSLock()
    private var lastSync: Task<Void, Never>?

    func available() -> Bool {
        #if canImport(AlarmKit)
        if #available(iOS 26.0, *) { return true }
        #endif
        return false
    }

    func authorization() -> Int32 {
        #if canImport(AlarmKit)
        if #available(iOS 26.0, *) {
            switch AlarmManager.shared.authorizationState {
            case .notDetermined: return 0
            case .denied: return 1
            case .authorized: return 2
            @unknown default: return 0
            }
        }
        #endif
        return -1
    }

    func requestPermission(done: @escaping (String?) -> Void) {
        #if canImport(AlarmKit)
        if #available(iOS 26.0, *) {
            Task {
                do {
                    let state = try await AlarmManager.shared.requestAuthorization()
                    done(state == .authorized ? nil : "No diste permiso para las alarmas. Puedes activarlo en Ajustes del iPhone.")
                } catch {
                    done("iOS no ha dejado pedir el permiso de alarmas.")
                }
            }
            return
        }
        #endif
        done("Las alarmas de verdad necesitan iOS 26 o posterior.")
    }

    func sync(alarms: [AlarmSpec], done: @escaping ([String]) -> Void) {
        #if canImport(AlarmKit)
        if #available(iOS 26.0, *) {
            // Se copian a valores de Swift antes de salir del hilo de Kotlin.
            let wanted = alarms.map { WantedAlarm(key: $0.key, title: $0.title, at: $0.epochSeconds) }
            // Una tras otra (revisión del 10-dic): cada una espera a que acabe la anterior. Si dos corrieran a la vez, las dos verían
            // la misma alarma como nueva y la pondrían dos veces, y solo una quedaría en el registro (la otra no se cancelaría nunca).
            // Kotlin ya las pone en cola (ReminderDelivery); esto lo asegura también aquí.
            syncLock.lock()
            let previous = lastSync
            lastSync = Task {
                _ = await previous?.value
                let keys = await AlarmSync.run(wanted)
                done(keys)
            }
            syncLock.unlock()
            return
        }
        #endif
        done([])
    }
}

/// Una alarma pedida desde Kotlin: clave del aviso, título y hora (segundos desde 1970).
struct WantedAlarm {
    let key: String
    let title: String
    let at: Int64
}

#if canImport(AlarmKit)
/// Metadatos de las alarmas de AllThis: no hacen falta datos (AlarmKit los exige como tipo).
@available(iOS 26.0, *)
struct AllThisAlarmData: AlarmMetadata {}

@available(iOS 26.0, *)
enum AlarmSync {
    /// Deja puestas exactamente `wanted`: conserva las que no han cambiado, cancela las que sobran y pone las nuevas.
    /// Devuelve las claves que quedaron puestas (las demás, Kotlin las deja como aviso normal con sonido).
    static func run(_ wanted: [WantedAlarm]) async -> [String] {
        let manager = AlarmManager.shared
        let defaults = UserDefaults.standard
        let registry = defaults.dictionary(forKey: AppleAlarms.registryKey) as? [String: String] ?? [:]
        let wantedKeys = Set(wanted.map { $0.key })
        // Las de AllThis que ya no tocan (o todas, si se apagó el ajuste): se cancelan.
        for (key, value) in registry where !wantedKeys.contains(key) {
            if let id = uuid(of: value) { try? manager.cancel(id: id) }
        }
        guard manager.authorizationState == .authorized else {
            defaults.set([String: String](), forKey: AppleAlarms.registryKey)
            return []
        }
        let existing = Set(((try? manager.alarms) ?? []).map { $0.id })
        var next: [String: String] = [:]
        var confirmed: [String] = []
        for w in wanted {
            let stamp = "\(w.at)|\(w.title)"
            if let old = registry[w.key], let id = uuid(of: old) {
                if old.hasSuffix("|" + stamp), existing.contains(id) {
                    next[w.key] = old
                    confirmed.append(w.key)
                    continue
                }
                try? manager.cancel(id: id)
            }
            let date = Date(timeIntervalSince1970: TimeInterval(w.at))
            if date <= Date() { continue }
            let id = UUID()
            do {
                let alert = makeAlert(w.title)
                let attributes = AlarmAttributes<AllThisAlarmData>(
                    presentation: AlarmPresentation(alert: alert, countdown: nil, paused: nil),
                    metadata: AllThisAlarmData(),
                    tintColor: Color.orange)
                let configuration = AlarmManager.AlarmConfiguration<AllThisAlarmData>.alarm(
                    schedule: .fixed(date),
                    attributes: attributes,
                    stopIntent: nil,
                    secondaryIntent: nil,
                    sound: .default)
                _ = try await manager.schedule(id: id, configuration: configuration)
                next[w.key] = "\(id.uuidString)|\(stamp)"
                confirmed.append(w.key)
            } catch {
                // No se pudo: Kotlin la deja como aviso normal (con sonido).
            }
        }
        defaults.set(next, forKey: AppleAlarms.registryKey)
        return confirmed
    }

    /// La alerta de la alarma (revisión del 10-dic). `init(title:secondaryButton:secondaryButtonBehavior:)`, con el botón de parar
    /// del sistema, solo existe desde iOS 26.1 (y desde el SDK de Xcode 26.1, Swift 6.2.1); en iOS 26.0 hay que usar el de
    /// `stopButton:`, obsoleto desde 26.1. Así compila con el SDK 26.0 y con el 26.1 o posterior, y funciona en los dos sistemas.
    private static func makeAlert(_ title: String) -> AlarmPresentation.Alert {
        let text = LocalizedStringResource(stringLiteral: title)
        #if compiler(>=6.2.1)
        if #available(iOS 26.1, *) {
            return AlarmPresentation.Alert(title: text, secondaryButton: nil, secondaryButtonBehavior: nil)
        }
        #endif
        return AlarmPresentation.Alert(
            title: text,
            stopButton: AlarmButton(text: "Parar", textColor: .white, systemImageName: "stop.circle"),
            secondaryButton: nil,
            secondaryButtonBehavior: nil)
    }

    private static func uuid(of value: String) -> UUID? {
        guard let first = value.split(separator: "|", maxSplits: 1).first else { return nil }
        return UUID(uuidString: String(first))
    }
}
#endif
