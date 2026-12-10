import AppIntents
import Foundation
import UserNotifications

// Acción de Atajos «Registrar gasto en AllThis» (10-dic, plan 3.1 y docs/IOS_CAPTURA_GASTOS_ENCARGO.md, «Modo doble»).
// Solo sirve con AllThis instalada directamente (SideStore o App Store): dentro de LiveContainer iOS no registra las acciones de
// la app invitada (LiveContainer #1567) y se usa el buzón de Recordatorios.
//
// La acción NO toca la parte Kotlin ni los datos de AllThis (con el iPhone bloqueado podrían no poder leerse): deja cada gasto
// como un archivo JSON en «Application Support/BuzonGastos», con el mismo formato que el buzón de Recordatorios
// ({"v":1,"tipo":"gasto","fuente":…}). AllThis lo lee al abrirse o al volver a ella (ExpenseCapture.syncDrop) y lo marca como
// tratado (no lo borra). No se compila en Windows: se comprueba en la CI (macos-26, Xcode 26).

/// De dónde viene el gasto (lo que se elige en la acción). Los valores son los de `CaptureSource` en Kotlin.
enum FuenteGasto: String, AppEnum {
    case walletAviso = "wallet-aviso"
    case transaccion = "transaccion"
    case kutxabank = "kutxabank"
    case banco = "banco"

    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Fuente del gasto"
    static let caseDisplayRepresentations: [FuenteGasto: DisplayRepresentation] = [
        .walletAviso: "Aviso de Wallet",
        .transaccion: "Transacción (al acercar el iPhone)",
        .kutxabank: "Aviso de Kutxabank",
        .banco: "Aviso de otro banco",
    ]
}

/// «Registrar gasto en AllThis»: recibe lo que da la automatización (todo opcional) y lo deja en el buzón de archivos.
struct RegistrarGastoIntent: AppIntent {
    static let title: LocalizedStringResource = "Registrar gasto en AllThis"
    static let description = IntentDescription("Anota en AllThis un pago con Apple Pay a partir de la automatización «Transacción» o del aviso de Wallet o del banco. Entra en Finanzas al abrir AllThis; no abre la app.")

    // Respaldo para iOS 17–25 (obsoleto desde iOS 26, donde manda `supportedModes`).
    static let openAppWhenRun: Bool = false

    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .background }

    @Parameter(title: "Fuente")
    var fuente: FuenteGasto?

    @Parameter(title: "Título del aviso")
    var titulo: String?

    @Parameter(title: "Subtítulo del aviso")
    var subtitulo: String?

    @Parameter(title: "Cuerpo del aviso")
    var cuerpo: String?

    @Parameter(title: "Importe")
    var importe: String?

    @Parameter(title: "Comercio")
    var comercio: String?

    @Parameter(title: "Tarjeta")
    var tarjeta: String?

    static var parameterSummary: some ParameterSummary {
        Summary("Registrar gasto de \(\.$fuente) en AllThis") {
            \.$importe
            \.$comercio
            \.$tarjeta
            \.$titulo
            \.$subtitulo
            \.$cuerpo
        }
    }

    func perform() async throws -> some IntentResult & ReturnsValue<String> {
        var campos: [String: String] = [:]
        campos["fuente"] = fuente?.rawValue ?? ""
        campos["titulo"] = titulo ?? ""
        campos["subtitulo"] = subtitulo ?? ""
        campos["cuerpo"] = cuerpo ?? ""
        campos["importe"] = importe ?? ""
        campos["comercio"] = comercio ?? ""
        campos["tarjeta"] = tarjeta ?? ""
        let vacio = campos.values.allSatisfy { $0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        if vacio { return .result(value: "No llegó ningún dato del pago: no se ha anotado nada.") }
        try BuzonGastos.guardar(campos)
        await BuzonGastos.avisarSiToca(importe: importe ?? "", comercio: comercio ?? subtitulo ?? "")
        return .result(value: "Gasto enviado a AllThis. Entrará en Finanzas al abrir la app.")
    }
}

/// Atajos de la app: salen solos en la app Atajos y en Spotlight, sin tener que crearlos.
struct AllThisAtajos: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: RegistrarGastoIntent(),
            phrases: [
                "Registrar gasto en \(.applicationName)",
                "Anotar gasto en \(.applicationName)",
            ],
            shortTitle: "Registrar gasto",
            systemImageName: "eurosign.circle"
        )
    }
}

/// La carpeta compartida con la parte Kotlin (ExpenseDropIos.kt): mismos nombres.
enum BuzonGastos {
    static func carpeta() throws -> URL {
        let base = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
        let dir = base.appendingPathComponent("BuzonGastos", isDirectory: true)
        if !FileManager.default.fileExists(atPath: dir.path) {
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true,
                                                    attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication])
        }
        return dir
    }

    /// Escribe `gasto-<ms>-<uuid>.json`. Protección «hasta el primer desbloqueo»: se puede escribir con el iPhone bloqueado.
    static func guardar(_ campos: [String: String]) throws {
        var obj: [String: Any] = ["v": 1, "tipo": "gasto"]
        for (k, v) in campos where !v.isEmpty { obj[k] = String(v.prefix(4000)) }
        let ms = Int64(Date().timeIntervalSince1970 * 1000)
        obj["creado"] = String(ms)
        let data = try JSONSerialization.data(withJSONObject: obj, options: [])
        let url = try carpeta().appendingPathComponent("gasto-\(ms)-\(UUID().uuidString).json")
        try data.write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
    }

    /// «Gasto recibido» al pagar, solo si la persona lo activó en AllThis (marca `avisar-gasto` que deja Kotlin) y hay permiso.
    static func avisarSiToca(importe: String, comercio: String) async {
        guard let dir = try? carpeta(), FileManager.default.fileExists(atPath: dir.appendingPathComponent("avisar-gasto").path) else { return }
        let center = UNUserNotificationCenter.current()
        let settings = await center.notificationSettings()
        guard settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional else { return }
        let content = UNMutableNotificationContent()
        content.title = "Gasto anotado"
        let partes = [importe, comercio].map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
        content.body = partes.isEmpty ? "Entrará en Finanzas al abrir AllThis." : partes.joined(separator: " · ") + ". Entrará en Finanzas al abrir AllThis."
        // Identificador propio de AllThis (no lo pisa la reprogramación de avisos, que solo toca los pendientes).
        let request = UNNotificationRequest(identifier: "allthis.captura.\(UUID().uuidString)", content: content, trigger: nil)
        try? await center.add(request)
    }
}
