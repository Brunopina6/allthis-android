import AppIntents
import CoreLocation
import Foundation
import AllThisShared

// Acciones propias de AllThis para Atajos (10-dic, Centro de automatizaciones, apartado 10 del encargo): apuntar gastos e ingresos,
// consultar saldo y gastos, añadir recordatorios, crear cuentas atrás, apuntar horas extra, guardar el aparcamiento, la lista de la
// compra (añadir, ver, marcar como comprado y quitar lo comprado), crear notas, consultar las próximas alarmas y exportar la copia.
//
// Solo con AllThis instalada directamente (SideStore): dentro de LiveContainer iOS no registra las acciones de la app invitada
// (LiveContainer #1567); allí se usan los enlaces allthis://accion/… (livecontainer-launch) y los buzones de Recordatorios.
//
// Toda la lógica está en Kotlin (OwnActions.runFromShortcut, ios-shared/…/data/OwnActions.kt), la misma que usan los enlaces y el
// botón «Probar en AllThis». Las App Intents del target principal se ejecutan dentro del proceso de AllThis (si la app está abierta,
// en el mismo): Kotlin usa el mismo almacén que la pantalla (AppStore.shared), así que no hay dos copias de los datos que se pisen.
// Por eso cada acción corre en el hilo principal (@MainActor) y pide el iPhone desbloqueado (requiresLocalDeviceAuthentication):
// los datos de AllThis están cifrados con NSFileProtectionComplete y con el iPhone bloqueado no se pueden leer. Si aun así no se
// pueden leer, Kotlin no hace nada y lo dice.
// Las de gastos de Wallet y del coche (ExpenseIntent.swift, AllThisCarIntents.swift) siguen con su buzón de archivos porque deben
// funcionar con el iPhone bloqueado desde una automatización.
// Los atajos de app (frases) de estas acciones están en AllThisAtajos (ExpenseIntent.swift): solo puede haber un AppShortcutsProvider.
// No se compila en Windows: se comprueba en la CI (macos-26, Xcode 26).

/// Llama a Kotlin y devuelve el texto que se dice (diálogo) y el valor que pasa al paso siguiente del atajo.
enum AccionesAllThis {
    @MainActor
    static func hacer(_ accion: String, _ campos: [String: String]) -> (texto: String, valor: String) {
        let r = OwnActions.shared.runFromShortcut(action: accion, params: campos)
        return (r.message, r.value)
    }

    /// Una fecha de Atajos a milisegundos desde 1970 (Kotlin la pasa a la hora local del iPhone).
    static func momento(_ fecha: Date?) -> String? {
        guard let f = fecha else { return nil }
        return String(Int64(f.timeIntervalSince1970 * 1000))
    }

    /// Quita los campos vacíos.
    static func limpio(_ campos: [String: String?]) -> [String: String] {
        var out: [String: String] = [:]
        for (k, v) in campos {
            if let v, !v.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { out[k] = v }
        }
        return out
    }
}

/// Gasto o ingreso. Los valores son los que lee Kotlin (`tipo=gasto|ingreso`).
enum TipoMovimiento: String, AppEnum {
    case gasto = "gasto"
    case ingreso = "ingreso"

    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Tipo de movimiento"
    static let caseDisplayRepresentations: [TipoMovimiento: DisplayRepresentation] = [
        .gasto: "Gasto",
        .ingreso: "Ingreso",
    ]
}

/// Dónde hacer la copia. Los valores son los de `allthis://copia?destino=`.
enum DestinoCopia: String, AppEnum {
    case todo = "todo"
    case carpeta = "carpeta"
    case drive = "drive"

    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Destino de la copia"
    static let caseDisplayRepresentations: [DestinoCopia: DisplayRepresentation] = [
        .todo: "Carpeta y Google Drive",
        .carpeta: "Solo la carpeta",
        .drive: "Solo Google Drive",
    ]
}

struct ApuntarMovimientoIntent: AppIntent {
    static let title: LocalizedStringResource = "Apuntar gasto o ingreso en AllThis"
    static let description = IntentDescription("Apunta en Finanzas de AllThis un gasto o un ingreso con su importe, categoría, nota y fecha.")
    static let openAppWhenRun: Bool = false
    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .background }
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    /// Sin valor por defecto (revisión 10-dic): o lo pone la frase del atajo de app («Apuntar un Ingreso en AllThis»), o el atajo de
    /// la persona, o Atajos lo pregunta. Con `default: .gasto` la frase del ingreso apuntaba un gasto sin preguntar.
    @Parameter(title: "Tipo")
    var tipo: TipoMovimiento

    /// Texto para admitir la coma decimal («12,50»).
    @Parameter(title: "Importe")
    var importe: String

    @Parameter(title: "Categoría")
    var categoria: String?

    @Parameter(title: "Nota")
    var nota: String?

    @Parameter(title: "Fecha")
    var fecha: Date?

    static var parameterSummary: some ParameterSummary {
        Summary("Apuntar \(\.$tipo) de \(\.$importe) en AllThis") {
            \.$categoria
            \.$nota
            \.$fecha
        }
    }

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog {
        let r = AccionesAllThis.hacer("movimiento", AccionesAllThis.limpio([
            "tipo": tipo.rawValue, "importe": importe, "categoria": categoria, "nota": nota, "momento": AccionesAllThis.momento(fecha),
        ]))
        return .result(value: r.valor, dialog: "\(r.texto)")
    }
}

struct ConsultarSaldoIntent: AppIntent {
    static let title: LocalizedStringResource = "Consultar saldo y gastos en AllThis"
    static let description = IntentDescription("Dice los gastos e ingresos del mes en AllThis, el saldo estimado de la cuenta y con cuánto acabarás previsiblemente el mes (es una estimación). No dice nada si Finanzas está protegida con Face ID.")
    static let openAppWhenRun: Bool = false
    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .background }
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog {
        let r = AccionesAllThis.hacer("saldo", [:])
        return .result(value: r.valor, dialog: "\(r.texto)")
    }
}

struct AnadirRecordatorioIntent: AppIntent {
    static let title: LocalizedStringResource = "Añadir recordatorio en AllThis"
    static let description = IntentDescription("Crea un recordatorio en AllThis con fecha y hora; AllThis avisa a esa hora si tienes los avisos activados.")
    static let openAppWhenRun: Bool = false
    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .background }
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @Parameter(title: "Qué recordar")
    var texto: String

    /// Sin fecha, queda en Tareas sin aviso. Si la hora es las 00:00 (una fecha sin hora o un evento de todo el día), avisa a la hora
    /// general de los avisos de AllThis, no a medianoche (lo decide Kotlin, como en la cuenta atrás).
    @Parameter(title: "Fecha y hora")
    var fecha: Date?

    static var parameterSummary: some ParameterSummary {
        Summary("Recordar \(\.$texto) en AllThis") {
            \.$fecha
        }
    }

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog {
        let r = AccionesAllThis.hacer("recordatorio", AccionesAllThis.limpio(["texto": texto, "momento": AccionesAllThis.momento(fecha)]))
        return .result(value: r.valor, dialog: "\(r.texto)")
    }
}

struct CrearCuentaAtrasIntent: AppIntent {
    static let title: LocalizedStringResource = "Crear cuenta atrás en AllThis"
    static let description = IntentDescription("Crea una cuenta atrás en AllThis y dice cuántos días faltan.")
    static let openAppWhenRun: Bool = false
    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .background }
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @Parameter(title: "Nombre")
    var titulo: String

    /// Si la hora es las 00:00, la cuenta atrás va por días.
    @Parameter(title: "Fecha")
    var fecha: Date

    static var parameterSummary: some ParameterSummary {
        Summary("Cuenta atrás \(\.$titulo) para el \(\.$fecha) en AllThis")
    }

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog {
        let r = AccionesAllThis.hacer("cuenta-atras", AccionesAllThis.limpio(["titulo": titulo, "momento": AccionesAllThis.momento(fecha)]))
        return .result(value: r.valor, dialog: "\(r.texto)")
    }
}

struct ApuntarHorasExtraIntent: AppIntent {
    static let title: LocalizedStringResource = "Apuntar horas extra en AllThis"
    static let description = IntentDescription("Apunta horas extraordinarias en el calendario laboral de tu empleo en AllThis.")
    static let openAppWhenRun: Bool = false
    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .background }
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @Parameter(title: "Horas")
    var horas: Double

    @Parameter(title: "Fecha")
    var fecha: Date?

    /// Nombre del empleo, si tienes varios (si no, el primero).
    @Parameter(title: "Empleo")
    var empleo: String?

    @Parameter(title: "Compensar con descanso", default: false)
    var compensar: Bool

    @Parameter(title: "Nota")
    var nota: String?

    static var parameterSummary: some ParameterSummary {
        Summary("Apuntar \(\.$horas) h extra en AllThis") {
            \.$fecha
            \.$empleo
            \.$compensar
            \.$nota
        }
    }

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog {
        // String(format:) usa siempre el punto decimal, que es lo que lee Kotlin.
        let r = AccionesAllThis.hacer("horas-extra", AccionesAllThis.limpio([
            "horas": String(format: "%.2f", horas), "momento": AccionesAllThis.momento(fecha), "empleo": empleo,
            "compensar": compensar ? "si" : nil, "nota": nota,
        ]))
        return .result(value: r.valor, dialog: "\(r.texto)")
    }
}

struct GuardarAparcamientoIntent: AppIntent {
    static let title: LocalizedStringResource = "Guardar aparcamiento en AllThis"
    static let description = IntentDescription("Guarda dónde has aparcado con la ubicación que le pases (de «Obtener ubicación actual»). Para CarPlay o el Bluetooth del coche, mejor «Evento del coche en AllThis».")
    static let openAppWhenRun: Bool = false
    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .background }
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @Parameter(title: "Ubicación")
    var ubicacion: CLPlacemark

    @Parameter(title: "Nota")
    var nota: String?

    static var parameterSummary: some ParameterSummary {
        Summary("Guardar aparcamiento en \(\.$ubicacion) en AllThis") {
            \.$nota
        }
    }

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog {
        var campos: [String: String] = [:]
        if let c = ubicacion.location?.coordinate, CLLocationCoordinate2DIsValid(c), !(c.latitude == 0 && c.longitude == 0) {
            campos["lat"] = String(format: "%.6f", c.latitude)
            campos["lon"] = String(format: "%.6f", c.longitude)
        }
        if let nota, !nota.isEmpty { campos["nota"] = nota }
        let r = AccionesAllThis.hacer("aparcar", campos)
        return .result(value: r.valor, dialog: "\(r.texto)")
    }
}

struct AnadirCompraIntent: AppIntent {
    static let title: LocalizedStringResource = "Añadir a la compra en AllThis"
    static let description = IntentDescription("Añade productos a la lista de la compra de AllThis («leche, pan y 2 kg de manzanas»). Lo que ya está no se repite.")
    static let openAppWhenRun: Bool = false
    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .background }
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @Parameter(title: "Productos")
    var texto: String

    static var parameterSummary: some ParameterSummary {
        Summary("Añadir \(\.$texto) a la compra de AllThis")
    }

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog {
        let r = AccionesAllThis.hacer("compra", ["texto": texto])
        return .result(value: r.valor, dialog: "\(r.texto)")
    }
}

struct VerCompraIntent: AppIntent {
    static let title: LocalizedStringResource = "Ver lista de la compra de AllThis"
    static let description = IntentDescription("Dice lo que falta en la lista de la compra de AllThis y lo devuelve como texto (un producto por línea).")
    static let openAppWhenRun: Bool = false
    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .background }
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog {
        let r = AccionesAllThis.hacer("compras", [:])
        return .result(value: r.valor, dialog: "\(r.texto)")
    }
}

/// Revisión del 10-dic: gestionar la lista de la compra desde Atajos (antes solo se podía llenar y leer). Sin frase de atajo de app:
/// iOS admite 10 por app y ya están usados (AllThisAtajos en ExpenseIntent.swift).
struct MarcarCompradoIntent: AppIntent {
    static let title: LocalizedStringResource = "Marcar como comprado en AllThis"
    static let description = IntentDescription("Marca como comprados en la lista de la compra de AllThis los productos que digas («leche y pan»), si están por comprar.")
    static let openAppWhenRun: Bool = false
    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .background }
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @Parameter(title: "Productos")
    var texto: String

    static var parameterSummary: some ParameterSummary {
        Summary("Marcar \(\.$texto) como comprado en AllThis")
    }

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog {
        let r = AccionesAllThis.hacer("comprado", ["texto": texto])
        return .result(value: r.valor, dialog: "\(r.texto)")
    }
}

struct QuitarCompradoIntent: AppIntent {
    static let title: LocalizedStringResource = "Quitar lo comprado de la compra en AllThis"
    static let description = IntentDescription("Quita de la lista de la compra de AllThis lo que ya está comprado. Va a «Eliminados recientemente» por si lo quieres recuperar.")
    static let openAppWhenRun: Bool = false
    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .background }
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog {
        let r = AccionesAllThis.hacer("quitar-comprado", [:])
        return .result(value: r.valor, dialog: "\(r.texto)")
    }
}

struct CrearNotaIntent: AppIntent {
    static let title: LocalizedStringResource = "Crear nota en AllThis"
    static let description = IntentDescription("Guarda una nota en Notas de AllThis.")
    static let openAppWhenRun: Bool = false
    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .background }
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @Parameter(title: "Texto")
    var texto: String

    @Parameter(title: "Título")
    var titulo: String?

    static var parameterSummary: some ParameterSummary {
        Summary("Crear nota \(\.$texto) en AllThis") {
            \.$titulo
        }
    }

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog {
        let r = AccionesAllThis.hacer("nota", AccionesAllThis.limpio(["texto": texto, "titulo": titulo]))
        return .result(value: r.valor, dialog: "\(r.texto)")
    }
}

struct ProximasAlarmasIntent: AppIntent {
    static let title: LocalizedStringResource = "Próximas alarmas de AllThis"
    static let description = IntentDescription("Dice las próximas alarmas de AllThis (cuentas atrás con «Alarma» y temporizadores). No puede ver las alarmas de la app Reloj.")
    static let openAppWhenRun: Bool = false
    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .background }
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog {
        let r = AccionesAllThis.hacer("alarmas", [:])
        return .result(value: r.valor, dialog: "\(r.texto)")
    }
}

/// La copia necesita AllThis delante (carpeta elegida, contraseña del Llavero y, con bloqueo, Face ID): esta acción abre la app y le
/// pasa allthis://copia (Kotlin lo entrega a IncomingLinks, como cuando llega el enlace).
struct ExportarCopiaIntent: AppIntent {
    static let title: LocalizedStringResource = "Exportar copia de AllThis"
    static let description = IntentDescription("Abre AllThis y hace ahora la copia automática en la carpeta y en Google Drive que elegiste en Ajustes.")
    // Respaldo para iOS 17–25 (obsoleto desde iOS 26, donde manda `supportedModes`).
    static let openAppWhenRun: Bool = true
    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .foreground }
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @Parameter(title: "Destino", default: .todo)
    var destino: DestinoCopia

    static var parameterSummary: some ParameterSummary {
        Summary("Exportar copia de AllThis en \(\.$destino)")
    }

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog {
        let r = AccionesAllThis.hacer("copia", ["destino": destino.rawValue])
        return .result(value: r.valor, dialog: "\(r.texto)")
    }
}
