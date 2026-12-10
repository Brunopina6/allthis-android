import AppIntents
import CoreLocation
import Foundation

// Acción de Atajos «Evento del coche en AllThis» (10-dic, plan 3.5, Garaje: aparcar y trayectos automáticos).
// Solo sirve con AllThis instalada directamente (SideStore): dentro de LiveContainer iOS no registra las acciones de la app invitada
// (LiveContainer #1567) y se usa el buzón de Recordatorios «AllThis · Coche».
//
// Va con la de gastos (ExpenseIntent.swift) pero en su propio archivo y con su propia carpeta: la acción NO toca los datos de AllThis
// (con el iPhone bloqueado podrían no poder leerse). Deja cada evento como un archivo JSON en «Application Support/BuzonCoche», con el
// mismo formato que el buzón de Recordatorios ({"v":1,"tipo":"coche","evento":"fin","lat":"…","lon":"…"}). AllThis lo lee al abrirse o
// al volver a ella (CarLog.syncDrop en Kotlin), lo aplica con la hora del evento, vacía el archivo y lo marca como tratado.
// La ubicación la da Atajos («Obtener ubicación actual»): la acción no pide ningún permiso.
// No se compila en Windows: se comprueba en la CI (macos-26, Xcode 26).

/// Qué ha pasado en el coche. Los valores son los de `CarEventKind.code` en Kotlin.
enum EventoCoche: String, AppEnum {
    case inicio = "inicio"
    case fin = "fin"
    case ubicacion = "ubicacion"
    case recoger = "recoger"

    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Evento del coche"
    static let caseDisplayRepresentations: [EventoCoche: DisplayRepresentation] = [
        .inicio: "Empieza el trayecto (al conectar)",
        .fin: "Termina el trayecto y aparco (al desconectar)",
        .ubicacion: "Solo la ubicación",
        .recoger: "He recogido el coche",
    ]
}

/// «Evento del coche en AllThis»: recibe el evento y, si se le pasa, la ubicación actual; lo deja en el buzón de archivos.
struct EventoCocheIntent: AppIntent {
    static let title: LocalizedStringResource = "Evento del coche en AllThis"
    static let description = IntentDescription("Apunta en AllThis que empieza o termina un trayecto (con CarPlay, el Bluetooth del coche o la Concentración «Conducción»). Al terminar guarda dónde aparcas. Entra en el Garaje al abrir AllThis; no abre la app.")

    // Respaldo para iOS 17–25 (obsoleto desde iOS 26, donde manda `supportedModes`).
    static let openAppWhenRun: Bool = false

    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .background }

    @Parameter(title: "Evento")
    var evento: EventoCoche

    /// Lo que da «Obtener ubicación actual». Opcional: sin ella se guarda igual el evento, con la hora.
    @Parameter(title: "Ubicación")
    var ubicacion: CLPlacemark?

    /// Si iOS ejecuta la automatización con retraso, el evento queda con esta hora y no con la de ejecución.
    @Parameter(title: "Fecha del evento")
    var fecha: Date?

    static var parameterSummary: some ParameterSummary {
        Summary("\(\.$evento) en AllThis") {
            \.$ubicacion
            \.$fecha
        }
    }

    func perform() async throws -> some IntentResult & ReturnsValue<String> {
        var campos: [String: String] = ["evento": evento.rawValue]
        if let loc = ubicacion?.location {
            let c = loc.coordinate
            // Se descarta lo que no es una posición (fuera de rango o 0,0). String(format:) usa siempre el punto decimal.
            if CLLocationCoordinate2DIsValid(c) && !(c.latitude == 0 && c.longitude == 0) {
                campos["lat"] = String(format: "%.6f", c.latitude)
                campos["lon"] = String(format: "%.6f", c.longitude)
                if loc.horizontalAccuracy > 0 && loc.horizontalAccuracy <= 5000 {
                    campos["precision"] = String(Int(loc.horizontalAccuracy.rounded()))
                }
            }
        }
        if evento == .ubicacion && campos["lat"] == nil {
            return .result(value: "No llegó la ubicación: no se ha anotado nada.")
        }
        if let f = fecha {
            campos["momento"] = String(Int64(f.timeIntervalSince1970 * 1000))
        }
        try BuzonCoche.guardar(campos)
        let texto: String
        switch evento {
        case .inicio: texto = "Trayecto enviado a AllThis."
        case .fin: texto = campos["lat"] == nil ? "Fin del trayecto enviado a AllThis (sin ubicación)." : "Fin del trayecto y aparcamiento enviados a AllThis."
        case .ubicacion: texto = "Ubicación enviada a AllThis."
        case .recoger: texto = "Enviado a AllThis: coche recogido."
        }
        return .result(value: texto + " Entrará al abrir la app.")
    }
}

/// La carpeta compartida con la parte Kotlin (CarDropIos.kt): mismos nombres.
enum BuzonCoche {
    static func carpeta() throws -> URL {
        let base = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
        let dir = base.appendingPathComponent("BuzonCoche", isDirectory: true)
        if !FileManager.default.fileExists(atPath: dir.path) {
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true,
                                                    attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication])
        }
        return dir
    }

    /// Escribe `coche-<ms>-<uuid>.json`. Protección «hasta el primer desbloqueo»: se puede escribir con el iPhone bloqueado.
    static func guardar(_ campos: [String: String]) throws {
        var obj: [String: Any] = ["v": 1, "tipo": "coche"]
        for (k, v) in campos where !v.isEmpty { obj[k] = String(v.prefix(200)) }
        let ms = Int64(Date().timeIntervalSince1970 * 1000)
        obj["creado"] = String(ms)
        let data = try JSONSerialization.data(withJSONObject: obj, options: [])
        let url = try carpeta().appendingPathComponent("coche-\(ms)-\(UUID().uuidString).json")
        try data.write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
    }
}
