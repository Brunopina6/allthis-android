import XCTest

/// Prueba de AllThis en un iPhone simulado: pulsa, escribe y desliza como una persona y comprueba el resultado.
/// Las capturas quedan en los resultados de la prueba (GitHub las sube como artefacto).
final class AllThisUITests: XCTestCase {
    private var app: XCUIApplication!

    override func setUp() {
        continueAfterFailure = false
        app = XCUIApplication()
    }

    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name
        a.lifetime = .keepAlways
        add(a)
    }

    /// Elemento por marca de prueba o por etiqueta exacta.
    private func el(_ id: String) -> XCUIElement { app.descendants(matching: .any)[id].firstMatch }

    /// Elemento cuya etiqueta contiene el texto (las tarjetas juntan sus textos en una sola etiqueta).
    private func withText(_ text: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", text)).firstMatch
    }

    private func wait(_ e: XCUIElement, _ what: String, timeout: TimeInterval = 15) {
        XCTAssertTrue(e.waitForExistence(timeout: timeout), "No aparece: \(what)")
    }

    private func type(into id: String, _ text: String) {
        let f = el(id)
        wait(f, id)
        f.tap()
        sleep(1)
        app.typeText(text)
    }

    private func swipeBackFromEdge() {
        let start = app.coordinate(withNormalizedOffset: CGVector(dx: 0.01, dy: 0.5))
        let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.85, dy: 0.5))
        start.press(forDuration: 0.05, thenDragTo: end)
        sleep(1)
    }

    func testUsoCompleto() {
        app.launch()
        wait(el("ir-notas"), "Inicio", timeout: 60)
        sleep(2)
        shot("01 Inicio vacío")

        // Nota nueva con Guardar
        el("Nueva nota").tap()
        type(into: "nota-titulo", "Prueba iPhone")
        type(into: "nota-texto", "Escrita en el simulador")
        shot("02 Nota escribiendo")
        el("guardar").tap()
        wait(withText("Prueba iPhone"), "la nota en el Inicio")
        sleep(1)
        shot("03 Inicio con nota")

        // Nota nueva que se guarda sola al volver deslizando desde el borde
        el("Nueva nota").tap()
        type(into: "nota-titulo", "Guardada al deslizar")
        swipeBackFromEdge()
        wait(el("ir-notas"), "volver al Inicio deslizando desde el borde")
        el("ir-notas").tap()
        wait(withText("Guardada al deslizar"), "la nota guardada al volver deslizando")
        shot("04 Lista de notas")
        el("Volver").tap()

        // Tareas: añadir y marcar
        wait(el("ir-tareas"), "Inicio")
        el("ir-tareas").tap()
        type(into: "tarea-titulo", "Llamar al banco")
        el("anadir").tap()
        wait(el("Marcar como hecha: Llamar al banco"), "la tarea añadida")
        el("Marcar como hecha: Llamar al banco").tap()
        wait(el("Hecha: Llamar al banco"), "la tarea marcada")
        shot("05 Tareas")
        el("Volver").tap()

        // Finanzas: gasto con el teclado numérico y tocar fuera para cerrarlo
        wait(el("ir-finanzas"), "Inicio")
        el("ir-finanzas").tap()
        type(into: "importe", "12,50")
        shot("06 Finanzas con teclado")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.12)).tap()
        sleep(1)
        XCTAssertEqual(app.keyboards.count, 0, "El teclado no se cierra al tocar fuera")
        el("guardar-movimiento").tap()
        wait(withText("12,50"), "el gasto guardado")
        sleep(1)
        shot("07 Finanzas con gasto")
        el("Volver").tap()

        // Tema Neón
        wait(el("Ajustes"), "Inicio")
        el("Ajustes").tap()
        el("tema-neon").tap()
        sleep(1)
        shot("08 Ajustes Neón")
        el("Volver").tap()
        sleep(2)
        shot("09 Inicio Neón")

        // Cerrar y volver a abrir: los datos siguen ahí
        app.terminate()
        app.launch()
        wait(el("ir-notas"), "Inicio tras reabrir", timeout: 60)
        wait(withText("Prueba iPhone"), "la nota tras reabrir la app")
        sleep(2)
        shot("10 Reabierta")
        el("ir-tareas").tap()
        wait(el("Hecha: Llamar al banco"), "la tarea hecha tras reabrir")
    }
}
