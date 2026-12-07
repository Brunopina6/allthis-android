package com.allthis.core.common.modules

/**
 * Árbol funcional de AllThis: NODO PRINCIPAL (área) → SUBNODO → FUNCIONALIDAD.
 *
 * - Las ÁREAS son lo único que aparece como acceso principal en Inicio; no saturan el menú.
 * - Cada SUBNODO es técnicamente independiente: tiene su id, su código de diagnóstico, su versión, sus dependencias
 *   y su estado real. Si corresponde a un nodo de [ModuleCatalog] ([moduleId]), se activa, se protege y se diagnostica con él.
 * - Los SERVICIOS son compartidos (OCR, mapas, alarmas, búsqueda…): un solo servicio para todos los módulos.
 * - La jerarquía es funcional: varios subnodos pueden vivir en el mismo módulo Gradle (p. ej. pestañas de Movilidad).
 *
 * Nada se presenta como hecho si no lo está: los subnodos PLANNED se ven con «Pronto» y no abren ninguna pantalla.
 * Ver NODE_TREE.md.
 */
enum class NodeKind { AREA, SUBNODE, SERVICE }

/** Permisos de Android que necesita un nodo (el centro de diagnóstico enseña cuáles faltan). */
enum class NodePermission(val label: String) {
    NOTIFICATIONS("Notificaciones"),
    EXACT_ALARMS("Alarmas exactas"),
    LOCATION("Ubicación"),
    BACKGROUND_LOCATION("Ubicación todo el tiempo"),
    NOTIFICATION_LISTENER("Acceso a notificaciones"),
    DEVICE_LOCK("Bloqueo de pantalla"),
    MEDIA("Fotos, vídeos y audio"),
    USAGE_ACCESS("Acceso de uso"),
    /** Android 12+: «Dispositivos cercanos» (BLUETOOTH_CONNECT), para saber cuándo se conecta el coche. */
    BLUETOOTH("Dispositivos cercanos (Bluetooth)"),
}

/** Dónde se abre un subnodo: el módulo de [ModuleCatalog] y, si hace falta, la pestaña o acción dentro de él. */
data class NodeTarget(val moduleId: String, val arg: String? = null)

data class NodeEntry(
    val id: String,
    val code: String,
    val name: String,
    val kind: NodeKind,
    val parent: String?,
    val status: ModuleStatus,
    /** Funcionalidades que agrupa (las que existen; las previstas van en [planned]). */
    val functions: List<String> = emptyList(),
    val planned: List<String> = emptyList(),
    /** Nodo de [ModuleCatalog] que lo implementa (activación, protección y diagnóstico). */
    val moduleId: String? = null,
    val target: NodeTarget? = null,
    val gradleModule: String? = null,
    /** Versión de la app en la que llegó o cambió por última vez. */
    val version: String = "",
    val dependsOn: List<String> = emptyList(),
) {
    val usable get() = status != ModuleStatus.PLANNED && target != null
}

object NodeIds {
    const val AREA_AGENDA = "area.agenda"
    const val AREA_MIND = "area.mind"
    const val AREA_FILES = "area.files"
    const val AREA_FINANCE = "area.finance"
    const val AREA_WORK = "area.work"
    const val AREA_GARAGE = "area.garage"
    const val AREA_HOME = "area.home"
    const val AREA_SHOPPING = "area.shopping"
    const val AREA_FAMILY = "area.family"
    const val AREA_HEALTH = "area.health"
    const val AREA_TRAVEL = "area.travel"
    const val AREA_MAIL = "area.mail"
    const val AREA_TOOLS = "area.tools"
    const val AREA_AUTOMATIONS = "area.automations"
    const val AREA_AI = "area.ai"
    const val AREA_SYSTEM = "area.system"
}

object NodeTree {
    private val P = ModuleStatus.PLANNED
    private val I = ModuleStatus.IMPLEMENTED

    private fun area(id: String, code: String, name: String, status: ModuleStatus = I) = NodeEntry(id, code, name, NodeKind.AREA, null, status)

    private fun sub(
        id: String, code: String, name: String, parent: String, status: ModuleStatus,
        functions: List<String> = emptyList(), planned: List<String> = emptyList(),
        moduleId: String? = null, target: NodeTarget? = null, gradle: String? = null, version: String = "", dependsOn: List<String> = emptyList(),
    ) = NodeEntry(id, code, name, NodeKind.SUBNODE, parent, status, functions, planned, moduleId, target, gradle, version, dependsOn)

    private fun service(id: String, code: String, name: String, moduleId: String?, gradle: String, functions: List<String>, version: String) =
        NodeEntry(id, code, name, NodeKind.SERVICE, NodeIds.AREA_SYSTEM, I, functions, moduleId = moduleId, gradleModule = gradle, version = version)

    val all: List<NodeEntry> = listOf(
        // ---- Agenda y organización personal ----
        area(NodeIds.AREA_AGENDA, "AREA-AGE", "Agenda"),
        sub("agenda.calendar", "NODE-CAL", "Calendario", NodeIds.AREA_AGENDA, I, listOf("Mes, semana, día y agenda", "Importar y exportar ICS"),
            listOf("Google, Outlook e iCloud", "Calendarios de Android", "Conflictos y duplicados"), ModuleIds.CALENDAR, NodeTarget(ModuleIds.CALENDAR), ":feature-calendar", "0.2.0"),
        sub("agenda.countdown", "NODE-CNT", "Cuentas atrás", NodeIds.AREA_AGENDA, I, listOf("Cápsulas", "Avisos múltiples", "Recurrencia y ciclos"),
            moduleId = ModuleIds.COUNTDOWN, target = NodeTarget(ModuleIds.COUNTDOWN), gradle = ":feature-countdown", version = "0.1.0", dependsOn = listOf("system.alarms")),
        sub("agenda.reminders", "NODE-REM", "Recordatorios y tareas", NodeIds.AREA_AGENDA, I, listOf("Tareas y recordatorios", "Posponer", "Insistir hasta completar", "Horas de descanso"),
            emptyList(), ModuleIds.REMINDERS, NodeTarget(ModuleIds.REMINDERS), ":feature-reminders", "0.1.0", listOf("system.alarms")),
        sub("agenda.routines", "NODE-RUT", "Rutinas", NodeIds.AREA_AGENDA, I, listOf("Mañana, noche, trabajo, limpieza, estudio, deporte", "Pasos de cada día", "Aviso que insiste"),
            moduleId = ModuleIds.ROUTINES, target = NodeTarget(ModuleIds.ROUTINES), gradle = ":feature-planner", version = "0.8.0", dependsOn = listOf("agenda.reminders")),
        sub("agenda.errands", "NODE-GES", "Gestiones pendientes", NodeIds.AREA_AGENDA, I, listOf("Estados y cápsula de progreso", "Plazos, expediente y contacto", "Próxima acción", "Aviso sin respuesta", "Historial"),
            moduleId = ModuleIds.ERRANDS, target = NodeTarget(ModuleIds.ERRANDS), gradle = ":feature-planner", version = "0.8.0", dependsOn = listOf("agenda.reminders")),
        sub("agenda.lasttime", "NODE-ULT", "¿Cuándo fue la última vez?", NodeIds.AREA_AGENDA, I, listOf("Actividades por última realización", "Periodos y aviso cuando toca", "Historial"),
            moduleId = ModuleIds.LASTTIME, target = NodeTarget(ModuleIds.LASTTIME), gradle = ":feature-planner", version = "0.8.0"),
        sub("agenda.goals", "NODE-OBJ", "Objetivos y hábitos", NodeIds.AREA_AGENDA, I, listOf("Hábitos con marca diaria y racha", "Objetivos con progreso"),
            listOf("Proyectos"), ModuleIds.GOALS, NodeTarget(ModuleIds.GOALS), ":feature-records", "0.9.18"),
        sub("agenda.daily", "NODE-RES", "Resumen diario", NodeIds.AREA_AGENDA, I, listOf("Resumen de mañana", "Resumen de noche", "Apartados configurables"),
            listOf("Tiempo, correo y precio de la luz (cuando existan sus nodos)"), ModuleIds.SUMMARY, NodeTarget(ModuleIds.SUMMARY), ":feature-planner", "0.8.0", listOf("system.alarms")),

        // ---- Mi mente ----
        area(NodeIds.AREA_MIND, "AREA-MEN", "Mi mente"),
        sub("mind.inbox", "NODE-INB", "Vaciar mi mente", NodeIds.AREA_MIND, I, listOf("Bandeja", "Dictado", "Recibir lo compartido", "Convertir en tarea, nota o enlace"),
            moduleId = ModuleIds.INBOX, target = NodeTarget(ModuleIds.INBOX), gradle = ":feature-inbox", version = "0.2.0"),
        sub("mind.notes", "NODE-NOT", "Notas", NodeIds.AREA_MIND, I, listOf("Notas", "Fijadas y favoritas"),
            moduleId = ModuleIds.NOTES, target = NodeTarget(ModuleIds.NOTES), gradle = ":feature-notes", version = "0.1.0"),
        sub("mind.journal", "NODE-DIA", "Diario y recuerdos", NodeIds.AREA_MIND, I, listOf("Entradas por día", "Línea temporal", "Hace 1, 2 y 5 años"),
            listOf("Fotos"), ModuleIds.JOURNAL, NodeTarget(ModuleIds.JOURNAL), ":feature-records", "0.9.18"),
        sub("mind.screenshots", "NODE-CAP", "Capturas inteligentes", NodeIds.AREA_MIND, P, planned = listOf("OCR local de capturas", "Convertir en tareas o eventos")),
        sub("mind.recorder", "NODE-GRA", "Grabadora", NodeIds.AREA_MIND, I, listOf("Notas de voz", "Escuchar, renombrar y compartir", "Transcripción local"), emptyList(),
            ModuleIds.RECORDER, NodeTarget(ModuleIds.RECORDER), ":feature-tools", "0.9.16"),

        // ---- Archivos ----
        area(NodeIds.AREA_FILES, "AREA-ARC", "Archivos"),
        sub("files.documents", "NODE-DOC", "Documentos", NodeIds.AREA_FILES, I, listOf("Importar y enlaces", "Categorías y caducidades", "OCR local", "Bóveda cifrada"),
            moduleId = ModuleIds.DOCUMENTS, target = NodeTarget(ModuleIds.DOCUMENTS), gradle = ":feature-documents", version = "0.3.0", dependsOn = listOf("system.scan")),
        sub("files.scanner", "NODE-ESC", "Escanear a PDF", NodeIds.AREA_FILES, I, listOf("Escáner de documentos de Google"),
            listOf("Unir, dividir y reordenar PDF desde el escáner"), ModuleIds.DOCUMENTS, NodeTarget(ModuleIds.DOCUMENTS, "scan"), ":feature-documents", "0.2.0", listOf("system.scan")),

        // ---- Finanzas ----
        area(NodeIds.AREA_FINANCE, "AREA-FIN", "Finanzas"),
        sub("finance.main", "NODE-FIN", "Gastos, ingresos y presupuestos", NodeIds.AREA_FINANCE, I,
            listOf("Movimientos y categorías", "Presupuestos", "Tickets y precios", "Suscripciones", "Préstamos e hipotecas", "Estadísticas"),
            moduleId = ModuleIds.FINANCES, target = NodeTarget(ModuleIds.FINANCES), gradle = ":feature-finance", version = "0.4.0", dependsOn = listOf("system.scan")),
        sub("finance.bank", "NODE-BNK", "Gastos desde avisos del banco", NodeIds.AREA_FINANCE, I, listOf("Kutxabank, Google Wallet y genérico", "Duplicados"),
            moduleId = "bank", target = NodeTarget(ModuleIds.FINANCES), gradle = ":core-bank", version = "0.4.0", dependsOn = listOf("finance.main")),
        sub("finance.lent", "NODE-PRE", "Dinero prestado y gastos compartidos", NodeIds.AREA_FINANCE, I,
            listOf("Me deben y debo", "Saldo por persona", "Marcar devuelto", "Repartos entre varios", "Quién paga a quién con el mínimo de pagos"),
            emptyList(), ModuleIds.DEBTS, NodeTarget(ModuleIds.DEBTS), ":feature-records", "0.9.19"),

        // ---- Trabajo ----
        area(NodeIds.AREA_WORK, "AREA-TRA", "Trabajo"),
        sub("work.main", "NODE-WRK", "Turnos, horas y nóminas", NodeIds.AREA_WORK, I, listOf("Calendario laboral", "Horas extra", "Nóminas con OCR", "Ausencias"),
            listOf("Tarifas por tipo de hora con vigencia", "Informes mensuales"), ModuleIds.WORK, NodeTarget(ModuleIds.WORK), ":feature-work", "0.4.0", listOf("system.scan")),
        sub("work.clock", "NODE-FIC", "Fichaje y horas", NodeIds.AREA_WORK, I,
            listOf("Fichar entrada y salida con la hora actual", "Pausas", "Corregir cada fichaje a mano", "Horas por día y por semana", "Jornada semanal y horas de más o que faltan", "Exportar CSV"),
            listOf("Proponer entrada y salida por ubicación"), ModuleIds.CLOCK, NodeTarget(ModuleIds.CLOCK), ":feature-records", "0.9.20"),

        // ---- Mi garaje ----
        area(NodeIds.AREA_GARAGE, "AREA-GAR", "Mi garaje"),
        sub("garage.vehicles", "NODE-VEH", "Vehículos", NodeIds.AREA_GARAGE, I, listOf("Fichas", "ITV", "Seguro", "Avisos de ITV y seguro por etapas", "Mantenimiento por fecha o km", "Repostajes y consumo"),
            listOf("Coste por km", "Documentación con OCR"),
            ModuleIds.MOBILITY, NodeTarget(ModuleIds.MOBILITY, "GARAGE"), ":feature-mobility", "0.5.0"),
        sub("garage.fuel", "NODE-GAS", "Gasolineras", NodeIds.AREA_GARAGE, I, listOf("Precios oficiales", "Orden por precio con colores", "Mapa", "Favoritas"),
            listOf("Avisos de bajada", "Ahorro con el desplazamiento"), ModuleIds.MOBILITY, NodeTarget(ModuleIds.MOBILITY, "STATIONS"), ":feature-mobility", "0.6.0", listOf("system.maps")),
        sub("garage.charge", "NODE-RCG", "Recarga eléctrica", NodeIds.AREA_GARAGE, I, listOf("Puntos de OpenStreetMap", "Potencia y conectores", "Precio por kWh si existe"),
            moduleId = ModuleIds.MOBILITY, target = NodeTarget(ModuleIds.MOBILITY, "CHARGERS"), gradle = ":feature-mobility", version = "0.5.1", dependsOn = listOf("system.maps")),
        sub("garage.calculator", "NODE-CLC", "Calculadora de trayecto", NodeIds.AREA_GARAGE, I, listOf("Coste de un viaje", "Consumo"),
            moduleId = ModuleIds.MOBILITY, target = NodeTarget(ModuleIds.MOBILITY, "CALCULATOR"), gradle = ":feature-mobility", version = "0.5.0"),
        sub("garage.parking", "NODE-APC", "Aparcamiento por Bluetooth", NodeIds.AREA_GARAGE, I,
            listOf("Elegir el Bluetooth del coche", "Guardar dónde aparcaste al desconectar", "Guardar aquí a mano", "Abrir en el mapa y cómo llegar a pie",
                "Foto y nota (planta, plaza)", "Parquímetro con aviso", "Historial"),
            listOf("Mapa dentro de la app"), ModuleIds.PARKING, NodeTarget(ModuleIds.PARKING), ":feature-mobility", "0.9.21", listOf("system.places", "system.alarms")),
        sub("garage.trips", "NODE-TRY", "Trayectos", NodeIds.AREA_GARAGE, I,
            listOf("Inicio y fin con el Bluetooth del coche", "Trayectos a mano con cuentakilómetros o km", "Laborales y personales", "Resumen por mes y coste por km", "Exportar CSV"),
            listOf("Distancia real por carretera"), ModuleIds.DRIVES, NodeTarget(ModuleIds.DRIVES), ":feature-mobility", "0.9.21", listOf("system.places")),

        // ---- Hogar ----
        area(NodeIds.AREA_HOME, "AREA-HOG", "Hogar"),
        sub("home.inventory", "NODE-HOG", "Inventario y mantenimiento", NodeIds.AREA_HOME, I, listOf("Objetos por estancia", "Garantías", "Mantenimiento periódico", "Reparaciones", "CSV"),
            moduleId = ModuleIds.HOME, target = NodeTarget(ModuleIds.HOME), gradle = ":feature-home", version = "0.6.0"),
        sub("home.whereis", "NODE-DON", "Dónde guardé las cosas", NodeIds.AREA_HOME, I, listOf("Armario, cajón, caja o estante", "Etiquetas", "Buscar por objeto o sitio"),
            listOf("Fotos", "NFC"), ModuleIds.WHEREIS, NodeTarget(ModuleIds.WHEREIS), ":feature-records", "0.9.18"),
        sub("home.lent", "NODE-PRS", "Objetos prestados", NodeIds.AREA_HOME, I, listOf("Qué, a quién y cuándo", "Aviso de devolución", "Marcar devuelto"),
            moduleId = ModuleIds.LENT, target = NodeTarget(ModuleIds.LENT), gradle = ":feature-records", version = "0.9.18", dependsOn = listOf("system.alarms")),
        sub("home.supplies", "NODE-SUM", "Suministros", NodeIds.AREA_HOME, I,
            listOf("Luz, gas y agua", "Compañía, precio por unidad y cuota fija", "Lecturas del contador", "Consumo y coste de cada periodo", "Consumo medio diario y previsión del mes", "Aviso si una lectura baja (contador cambiado)"),
            listOf("Precio oficial de la luz por horas", "Lecturas con OCR"), ModuleIds.SUPPLIES, NodeTarget(ModuleIds.SUPPLIES), ":feature-records", "0.9.20"),
        sub("home.pantry", "NODE-DES", "Despensa y caducidades", NodeIds.AREA_HOME, I,
            listOf("Nevera, congelador y despensa", "Cantidad y unidad", "Orden por caducidad con colores", "Aviso el día antes de caducar", "Gastado o tirado"),
            emptyList(), ModuleIds.PANTRY, NodeTarget(ModuleIds.PANTRY), ":feature-records", "0.9.19", listOf("system.alarms")),
        sub("home.recipes", "NODE-RCT", "Recetas y menú semanal", NodeIds.AREA_HOME, I,
            listOf("Recetas con raciones, tiempo, ingredientes y pasos", "Etiquetas", "Menú semanal de comida y cena", "Qué puedo cocinar con lo que hay en la despensa", "Copiar lo que falta del menú"),
            emptyList(), ModuleIds.RECIPES, NodeTarget(ModuleIds.RECIPES), ":feature-records", "0.9.20", listOf("home.pantry")),
        sub("home.plants", "NODE-PLA", "Plantas y jardín", NodeIds.AREA_HOME, I, listOf("Riego cada N días con aviso", "«Regada hoy» e historial"),
            listOf("Abonado y poda"), ModuleIds.PLANTS, NodeTarget(ModuleIds.PLANTS), ":feature-records", "0.9.18", listOf("system.alarms")),

        // ---- Compras ----
        area(NodeIds.AREA_SHOPPING, "AREA-COM", "Compras"),
        sub("shopping.list", "NODE-SHP", "Lista de la compra", NodeIds.AREA_SHOPPING, I, listOf("Lista inteligente", "Aviso al salir de casa"),
            moduleId = ModuleIds.SHOPPING, target = NodeTarget(ModuleIds.SHOPPING), gradle = ":feature-shopping", version = "0.5.0", dependsOn = listOf("system.places")),
        sub("shopping.orders", "NODE-PED", "Pedidos, devoluciones y garantías", NodeIds.AREA_SHOPPING, I, listOf("Plazos de devolución", "Garantías", "Gasto a Finanzas"),
            moduleId = ModuleIds.ORDERS, target = NodeTarget(ModuleIds.ORDERS), gradle = ":feature-orders", version = "0.6.0"),
        sub("shopping.prices", "NODE-PRC", "Precios y deseos", NodeIds.AREA_SHOPPING, I,
            listOf("Lista de deseos con precio objetivo", "Precio actualizado a mano e historial", "Marca cuando llega al precio", "Comprado"),
            listOf("Comparar supermercados"), ModuleIds.WISHLIST, NodeTarget(ModuleIds.WISHLIST), ":feature-records", "0.9.19"),

        // ---- Familia y personas ----
        area(NodeIds.AREA_FAMILY, "AREA-FAM", "Familia"),
        sub("family.people", "NODE-FAM", "Personas y acontecimientos", NodeIds.AREA_FAMILY, I, listOf("Cumpleaños como cuenta atrás", "Aniversarios, cole y citas"),
            moduleId = ModuleIds.FAMILY, target = NodeTarget(ModuleIds.FAMILY), gradle = ":feature-family", version = "0.6.0", dependsOn = listOf("agenda.countdown")),
        sub("family.gifts", "NODE-REG", "Regalos y relaciones", NodeIds.AREA_FAMILY, I, listOf("Ideas de regalo por persona", "Comprado y dado", "Último contacto"),
            moduleId = ModuleIds.GIFTS, target = NodeTarget(ModuleIds.GIFTS), gradle = ":feature-records", version = "0.9.18"),
        sub("family.pets", "NODE-MAS", "Mascotas", NodeIds.AREA_FAMILY, I, listOf("Vacunas y veterinario con aviso", "Historial"),
            listOf("Gastos"), ModuleIds.PETS, NodeTarget(ModuleIds.PETS), ":feature-records", "0.9.18", listOf("system.alarms")),
        sub("family.contacts", "NODE-CON", "Contactos", NodeIds.AREA_FAMILY, P, planned = listOf("Contactos del móvil y externos", "Unir duplicados con confirmación")),
        sub("family.shared", "NODE-ESP", "Espacio familiar compartido", NodeIds.AREA_FAMILY, P, planned = listOf("Sincronización segura entre móviles")),

        // ---- Salud ----
        area(NodeIds.AREA_HEALTH, "AREA-SAL", "Salud"),
        sub("health.main", "NODE-SAL", "Medicación, citas e historial", NodeIds.AREA_HEALTH, I, listOf("Avisos de toma", "Citas", "Informes, vacunas y alergias"),
            emptyList(), ModuleIds.HEALTH, NodeTarget(ModuleIds.HEALTH), ":feature-health", "0.6.0", listOf("system.alarms")),
        sub("health.emergency", "NODE-EME", "Ficha de emergencia", NodeIds.AREA_HEALTH, I,
            listOf("Grupo sanguíneo, alergias, enfermedades y medicación", "Contactos y médicos con botón de llamar", "Fuera del buscador y del widget"),
            emptyList(), ModuleIds.EMERGENCY, NodeTarget(ModuleIds.EMERGENCY), ":feature-records", "0.9.19"),
        sub("health.cycle", "NODE-CIC", "Ciclo menstrual", NodeIds.AREA_HEALTH, I,
            listOf("Días de periodo e intensidad", "Síntomas y estado de ánimo", "Relaciones sexuales (con o sin protección)", "Calendario con estimación del próximo periodo y días fértiles"),
            listOf("Exportar informe para la consulta"), ModuleIds.CYCLE, NodeTarget(ModuleIds.CYCLE), ":feature-records", "0.9.18"),

        // ---- Viajes (0.9.18) y correo (previsto) ----
        area(NodeIds.AREA_TRAVEL, "AREA-VIA", "Viajes"),
        sub("travel.trips", "NODE-VIA", "Viajes", NodeIds.AREA_TRAVEL, I, listOf("Destino y fechas", "Presupuesto", "Lista de equipaje", "Notas de reservas", "Itinerario por días"),
            listOf("Billetes desde el correo"), ModuleIds.TRIPS, NodeTarget(ModuleIds.TRIPS), ":feature-records", "0.9.19"),
        area(NodeIds.AREA_MAIL, "AREA-COR", "Correo", P),
        sub("mail.accounts", "NODE-MAI", "Cuentas de correo", NodeIds.AREA_MAIL, P, planned = listOf("Gmail, Outlook, iCloud e IMAP", "Sincronización incremental")),
        sub("mail.classify", "NODE-MCL", "Clasificación y nóminas", NodeIds.AREA_MAIL, P, planned = listOf("Nóminas y facturas automáticas", "Pedidos y citas")),
        sub("mail.cleanup", "NODE-MLI", "Limpieza de publicidad", NodeIds.AREA_MAIL, P, planned = listOf("Modo simulación", "Mover a la papelera del proveedor")),

        // ---- Herramientas ----
        area(NodeIds.AREA_TOOLS, "AREA-HER", "Herramientas"),
        sub("tools.qr", "NODE-QR", "Leer códigos QR", NodeIds.AREA_TOOLS, I,
            listOf("Vista previa antes de abrir nada", "QR y códigos de barras", "Historial y favoritos", "Contraseñas Wi-Fi ocultas", "Ver como QR y compartir", "Desde una foto"),
            emptyList(), ModuleIds.QR, NodeTarget(ModuleIds.QR), ":feature-tools", "0.9.0", listOf("system.scan")),
        sub("tools.qrgen", "NODE-QRG", "Generar códigos QR", NodeIds.AREA_TOOLS, I,
            listOf("Web, Wi-Fi, texto y contacto", "Correo, teléfono, SMS y evento", "Compartir la imagen", "Guardar en el historial"),
            moduleId = ModuleIds.QRGEN, target = NodeTarget(ModuleIds.QRGEN), gradle = ":feature-tools", version = "0.9.0", dependsOn = listOf("system.scan")),
        sub("tools.pdf", "NODE-PDF", "PDF e imágenes", NodeIds.AREA_TOOLS, I,
            listOf("Unir varios PDF", "Sacar páginas", "Comprimir", "Firma visual", "Quitar la ubicación de las fotos"), emptyList(),
            ModuleIds.PDF, NodeTarget(ModuleIds.PDF), ":feature-tools", "0.9.14"),
        sub("tools.translate", "NODE-TRD", "Traductor", NodeIds.AREA_TOOLS, I,
            listOf("Sin conexión tras descargar cada idioma", "Detecta el idioma", "Texto de una foto", "Más de 50 idiomas"), listOf("Cámara en directo"),
            ModuleIds.TRANSLATE, NodeTarget(ModuleIds.TRANSLATE), ":feature-tools", "0.9.15"),
        sub("tools.calc", "NODE-CNV", "Calculadoras y conversores", NodeIds.AREA_TOOLS, I,
            listOf("Calculadora básica y científica", "Porcentajes y descuentos", "IVA", "Repartir la cuenta", "Unidades (longitud, peso, volumen, temperatura, consumo…)", "Monedas con tipos oficiales del BCE"),
            emptyList(), ModuleIds.CALC, NodeTarget(ModuleIds.CALC), ":feature-tools", "0.9.0"),
        sub("tools.timers", "NODE-TMP", "Temporizadores", NodeIds.AREA_TOOLS, I, listOf("Varios a la vez", "Pomodoro", "Aviso con la app cerrada", "Pausar y +1 minuto"),
            moduleId = ModuleIds.TIMERS, target = NodeTarget(ModuleIds.TIMERS), gradle = ":feature-tools", version = "0.9.0", dependsOn = listOf("system.alarms")),
        sub("tools.nfc", "NODE-NFC", "Etiquetas NFC", NodeIds.AREA_TOOLS, P, planned = listOf("Abrir una ficha al acercar el móvil")),
        // Ampliación (docs/HERRAMIENTAS.md): cinco módulos de dominio; cada uno pasa a implementado solo cuando funciona de verdad.
        // CyberLab: uso defensivo sin root sobre la red y los equipos PROPIOS (nada de explotación ni escaneo de Internet).
        sub("tools.cyberlab", "NODE-CYB", "CyberLab", NodeIds.AREA_TOOLS, I,
            listOf(
                "Red y conexión: IP, router, DNS, VPN, señal, ping y diagnóstico por pasos", "Inventario de mi red (/24, mDNS, nuevos y desaparecidos)",
                "Puertos de un equipo autorizado con recomendaciones", "Hash, tipo real de archivo y certificado TLS", "Generador de contraseñas con entropía",
                "Inspección de URL y QR sin abrirlos", "Señales estáticas de apps y APK (permisos, firma)", "Informes en texto o Markdown",
            ),
            listOf("Monitor de conexiones (VPN local)", "Cortafuegos y bloqueo DNS", "Motor profesional externo (Nmap, YARA…)", "Laboratorio CTF local", "Exportar informes a PDF"),
            ModuleIds.CYBERLAB, NodeTarget(ModuleIds.CYBERLAB), ":feature-cyberlab", "0.9.21", listOf("system.scan")),
        sub("tools.iptv", "NODE-IPT", "IPTV Analyzer", NodeIds.AREA_TOOLS, I,
            listOf(
                "Importar M3U/M3U8: pegar, abrir archivo, compartir desde otra app y foto con OCR", "Vista previa y corrección antes de guardar",
                "Credenciales enmascaradas y listas cifradas", "Diagnóstico de listas autorizadas (accesible, formato, errores)",
                "Orden, filtros y buscador", "Favoritos e historial local", "Exportar a M3U sin credenciales",
            ),
            listOf("Guía de programación (EPG)", "Recibir texto compartido directamente", "Copia de seguridad de las listas"),
            ModuleIds.IPTV, NodeTarget(ModuleIds.IPTV), ":feature-iptv", "0.9.21", listOf("system.scan")),
        // Device Tools: ADB clásico por TCP (adb tcpip 5555) con autorización en la pantalla del TV. Sin probar con el Ugoos.
        sub("tools.device", "NODE-DEV", "Device Tools (TV y TV Box)", NodeIds.AREA_TOOLS, I,
            listOf("ADB autorizado en el TV y mDNS", "Mando, apps y archivos", "Captura y reinicio", "Optimización reversible", "Monitor y consola de lectura"),
            listOf("Emparejamiento con código", "Asistente con IA y Ollama", "Complemento separado"),
            ModuleIds.DEVICETOOLS, NodeTarget(ModuleIds.DEVICETOOLS), ":feature-devicetools", "0.9.21"),
        // File Finder: solo APIs oficiales (GitHub) y enlaces del usuario; descargas del sistema verificadas, nada se abre solo.
        sub("tools.finder", "NODE-FND", "File Finder", NodeIds.AREA_TOOLS, I,
            listOf(
                "Búsqueda en GitHub (API oficial)", "Enlaces pegados o compartidos", "Filtros, orden y versiones",
                "Variantes y duplicados agrupados", "Favoritos, historial y búsquedas guardadas", "Avisos de versiones nuevas",
                "Descargas verificadas (tipo real y SHA-256)",
            ),
            listOf("Reddit (requiere API oficial)", "Telegram (requiere API oficial)", "Buscador web"),
            ModuleIds.FINDER, NodeTarget(ModuleIds.FINDER), ":feature-finder", "0.9.21", listOf("system.alarms", "system.security")),
        // CleanDroid: solo análisis en lectura; la única acción es la papelera del SISTEMA (Android 11+, con su confirmación).
        sub("tools.cleandroid", "NODE-CLN", "CleanDroid", NodeIds.AREA_TOOLS, I,
            listOf(
                "Espacio y tamaño por categoría", "Tamaño por app (con «Acceso de uso»)", "Archivos grandes y APK antiguas",
                "Duplicados por contenido", "Revisión a mano y papelera del sistema", "Historial",
            ),
            listOf("Cachés de apps (Shizuku o ADB)", "Residuos de apps desinstaladas", "SystemCleaner", "Media Squeeze", "Programar análisis", "Papelera propia con cuarentena"),
            ModuleIds.CLEANDROID, NodeTarget(ModuleIds.CLEANDROID), ":feature-cleandroid", "0.9.21"),

        // ---- Automatizaciones ----
        area(NodeIds.AREA_AUTOMATIONS, "AREA-AUT", "Automatizaciones"),
        sub("auto.places", "NODE-LOC", "Lugares y avisos por ubicación", NodeIds.AREA_AUTOMATIONS, I, listOf("Domicilio", "Aviso al salir de casa con la compra", "Recordatorios por ubicación"),
            moduleId = ModuleIds.PLACES, target = NodeTarget(ModuleIds.PLACES), gradle = ":core-location", version = "0.5.0", dependsOn = listOf("system.maps")),
        sub("auto.notifications", "NODE-HNT", "Historial de notificaciones", NodeIds.AREA_AUTOMATIONS, P, planned = listOf("Guardar avisos con permiso explícito", "Buscar y convertir en tarea")),
        sub("auto.rules", "NODE-AUT", "Reglas CUANDO · SI · ENTONCES", NodeIds.AREA_AUTOMATIONS, P, planned = listOf("Editor visual", "Historial y explicación", "Pausa global y simulación")),

        // ---- IA local ----
        area(NodeIds.AREA_AI, "AREA-IA", "IA local"),
        sub("ai.assistant", "NODE-AI", "Asistente local", NodeIds.AREA_AI, I, listOf("Organizar", "Preguntar sobre tus datos", "Resumen del día", "Modelos descargables"),
            listOf("Búsqueda semántica", "Dictado local"), ModuleIds.AI, NodeTarget(ModuleIds.AI), ":feature-ai", "0.7.0"),

        // ---- Sistema y servicios compartidos (no salen en Inicio) ----
        area(NodeIds.AREA_SYSTEM, "AREA-SIS", "Sistema"),
        service("system.search", "NODE-SRC", "Buscador universal", ModuleIds.SEARCH, ":core-data", listOf("Índice FTS", "Erratas y meses", "Respeta módulos bloqueados"), "0.2.0"),
        service("system.alarms", "NODE-ALM", "Alarmas y avisos", ModuleIds.ALARMS, ":core-alarms", listOf("Alarmas exactas", "Notificaciones protegidas", "Reprogramación"), "0.1.0"),
        service("system.scan", "NODE-SCN", "Escáner, OCR y QR", "scan", ":core-scan", listOf("ML Kit empaquetado", "Escáner de Play Services"), "0.2.0"),
        service("system.maps", "NODE-MAP", "Mapas", "maps", ":core-maps", listOf("OpenStreetMap con osmdroid"), "0.5.0"),
        service("system.places", "NODE-GEO", "Ubicación y geovallas", ModuleIds.PLACES, ":core-location", listOf("Ubicación", "Geovallas"), "0.5.0"),
        service("system.organize", "NODE-ORG", "Lógica de organización", "organize", ":core-organize", listOf("Plazos, mantenimiento, tomas, CSV"), "0.6.0"),
        service("system.ai", "NODE-AIE", "Motor de IA local", ModuleIds.AI, ":core-ai", listOf("LiteRT-LM", "Descarga verificada de modelos"), "0.7.0"),
        service("system.backup", "NODE-BAK", "Copias de seguridad", null, ":core-backup", listOf("Copias cifradas", "Restauración verificada"), "0.3.0"),
        service("system.security", "NODE-SEC", "Seguridad y bóveda", null, ":core-security", listOf("Bloqueo por módulos", "Cifrado"), "0.3.0"),
        service("system.settings", "NODE-SET", "Ajustes y diagnóstico", ModuleIds.SETTINGS, ":feature-settings", listOf("Módulos", "Permisos", "Diagnóstico"), "0.1.0"),
    )

    private val byId = all.associateBy { it.id }

    private val permissions: Map<String, List<NodePermission>> = mapOf(
        "agenda.countdown" to listOf(NodePermission.NOTIFICATIONS, NodePermission.EXACT_ALARMS),
        "agenda.reminders" to listOf(NodePermission.NOTIFICATIONS, NodePermission.EXACT_ALARMS),
        "agenda.routines" to listOf(NodePermission.NOTIFICATIONS, NodePermission.EXACT_ALARMS),
        "agenda.errands" to listOf(NodePermission.NOTIFICATIONS),
        "agenda.daily" to listOf(NodePermission.NOTIFICATIONS),
        "health.main" to listOf(NodePermission.NOTIFICATIONS, NodePermission.EXACT_ALARMS),
        "home.lent" to listOf(NodePermission.NOTIFICATIONS),
        "home.plants" to listOf(NodePermission.NOTIFICATIONS),
        "home.pantry" to listOf(NodePermission.NOTIFICATIONS),
        "family.pets" to listOf(NodePermission.NOTIFICATIONS),
        "health.cycle" to listOf(NodePermission.NOTIFICATIONS, NodePermission.DEVICE_LOCK),
        "garage.fuel" to listOf(NodePermission.LOCATION),
        "garage.charge" to listOf(NodePermission.LOCATION),
        "garage.parking" to listOf(NodePermission.BLUETOOTH, NodePermission.LOCATION, NodePermission.BACKGROUND_LOCATION, NodePermission.NOTIFICATIONS, NodePermission.EXACT_ALARMS),
        "garage.trips" to listOf(NodePermission.BLUETOOTH, NodePermission.LOCATION, NodePermission.BACKGROUND_LOCATION),
        "shopping.list" to listOf(NodePermission.BACKGROUND_LOCATION),
        "auto.places" to listOf(NodePermission.LOCATION, NodePermission.BACKGROUND_LOCATION),
        "finance.bank" to listOf(NodePermission.NOTIFICATION_LISTENER),
        "system.alarms" to listOf(NodePermission.NOTIFICATIONS, NodePermission.EXACT_ALARMS),
        "system.security" to listOf(NodePermission.DEVICE_LOCK),
        "tools.cleandroid" to listOf(NodePermission.MEDIA, NodePermission.USAGE_ACCESS),
        "tools.finder" to listOf(NodePermission.NOTIFICATIONS),
        // Solo para ver el nombre (SSID) de la Wi-Fi, y solo si el usuario lo pide.
        "tools.cyberlab" to listOf(NodePermission.LOCATION),
    )

    /** Permisos que usa un nodo. Casi todos son opcionales: sin ellos el resto del nodo sigue funcionando. */
    fun permissionsOf(id: String): List<NodePermission> = permissions[id].orEmpty()
    internal val permissionKeys get() = permissions.keys

    fun byId(id: String): NodeEntry? = byId[id]
    fun children(parentId: String): List<NodeEntry> = all.filter { it.parent == parentId }

    /** Áreas que pueden salir en Inicio (las de sistema no; las solo previstas tampoco, para no saturar). */
    val homeAreas: List<NodeEntry> = all.filter { it.kind == NodeKind.AREA && it.id != NodeIds.AREA_SYSTEM }

    /** Subnodos de un área que se pueden abrir con los módulos que el usuario tiene activos. */
    fun usableChildren(areaId: String, disabledModules: Set<String>): List<NodeEntry> =
        children(areaId).filter {
            it.kind == NodeKind.SUBNODE && it.usable && it.moduleId !in disabledModules && it.target!!.moduleId !in disabledModules
        }

    /** Área a la que pertenece un nodo de [ModuleCatalog] (por compatibilidad con el orden de Inicio guardado). */
    fun areaOfModule(moduleId: String): String? =
        all.firstOrNull { it.kind == NodeKind.SUBNODE && it.moduleId == moduleId }?.parent

    /** Nodos (subnodos y servicios) que implementa un nodo de [ModuleCatalog]. */
    fun nodesOfModule(moduleId: String): List<NodeEntry> = all.filter { it.moduleId == moduleId }
}
