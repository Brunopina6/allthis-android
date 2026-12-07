package com.allthis.core.common.modules

enum class ModuleStatus(val label: String) {
    IMPLEMENTED("Implementado"),
    PARTIAL("Parcial"),
    PLANNED("Planificado"),
}

/**
 * Descriptor de un nodo funcional de AllThis.
 * [diagnosticId] identifica el nodo en registros y en la pantalla de diagnóstico.
 */
data class ModuleDescriptor(
    val id: String,
    val diagnosticId: String,
    val name: String,
    val gradleModule: String,
    val phase: Int,
    val status: ModuleStatus,
    val showOnHome: Boolean,
    val canDisable: Boolean = true,
    val dependsOn: List<String> = emptyList(),
)

object ModuleIds {
    const val COUNTDOWN = "countdown"
    const val REMINDERS = "reminders"
    const val NOTES = "notes"
    const val CALENDAR = "calendar"
    const val INBOX = "inbox"
    const val DOCUMENTS = "documents"
    const val FINANCES = "finances"
    const val WORK = "work"
    const val MOBILITY = "mobility"
    const val SHOPPING = "shopping"
    const val PLACES = "places"
    const val FAMILY = "family"
    const val HEALTH = "health"
    const val HOME = "home"
    const val ORDERS = "orders"
    const val AI = "ai"
    const val LASTTIME = "lasttime"
    const val ERRANDS = "errands"
    const val ROUTINES = "routines"
    const val SUMMARY = "summary"
    const val QR = "qrtools"
    const val QRGEN = "qrgen"
    const val CALC = "calc"
    const val TIMERS = "timers"
    const val PDF = "pdftools"
    const val TRANSLATE = "translate"
    const val RECORDER = "recorder"
    // 0.9.18: registros personales y ciclo menstrual
    const val LENT = "lent"
    const val WHEREIS = "whereis"
    const val PLANTS = "plants"
    const val PETS = "pets"
    const val GIFTS = "gifts"
    const val DEBTS = "debts"
    const val TRIPS = "trips"
    const val JOURNAL = "journal"
    const val GOALS = "goals"
    const val CYCLE = "cycle"
    // 0.9.19: despensa, lista de deseos y ficha de emergencia (también sobre life_records)
    const val PANTRY = "pantry"
    const val WISHLIST = "wishlist"
    const val EMERGENCY = "emergency"
    // 0.9.20: recetas y menú semanal, suministros y fichaje (también sobre life_records)
    const val RECIPES = "recipes"
    const val SUPPLIES = "supplies"
    const val CLOCK = "timeclock"
    // Ampliación de Herramientas (docs/HERRAMIENTAS.md)
    const val CLEANDROID = "cleandroid"
    // Ampliación de Herramientas: IPTV Analyzer (módulos :feature-iptv y :core-iptv)
    const val IPTV = "iptv"
    // 0.9.21: Mi garaje › aparcamiento por Bluetooth y trayectos (sobre life_records; pantallas en feature-mobility)
    const val PARKING = "parking"
    const val DRIVES = "drives"
    const val DEVICETOOLS = "devicetools"
    const val FINDER = "finder"
    // Ampliación de Herramientas: CyberLab (módulos :feature-cyberlab y :core-cyberlab)
    const val CYBERLAB = "cyberlab"
    const val SEARCH = "search"
    const val SETTINGS = "settings"
    const val ALARMS = "alarms"
}

/** Registro estático de nodos. El estado habilitado/deshabilitado vive en preferencias (core-data). */
object ModuleCatalog {
    val all: List<ModuleDescriptor> = listOf(
        ModuleDescriptor(ModuleIds.COUNTDOWN, "NODE-CNT", "Cuenta atrás", ":feature-countdown", 1, ModuleStatus.IMPLEMENTED, true, dependsOn = listOf(ModuleIds.ALARMS)),
        ModuleDescriptor(ModuleIds.REMINDERS, "NODE-REM", "Recordatorios", ":feature-reminders", 1, ModuleStatus.IMPLEMENTED, true, dependsOn = listOf(ModuleIds.ALARMS)),
        ModuleDescriptor(ModuleIds.NOTES, "NODE-NOT", "Notas", ":feature-notes", 2, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.CALENDAR, "NODE-CAL", "Calendario", ":feature-calendar", 2, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.SEARCH, "NODE-SRC", "Buscador universal", ":core-data", 2, ModuleStatus.IMPLEMENTED, false, canDisable = false),
        ModuleDescriptor("scan", "NODE-SCN", "Escáner, OCR y QR", ":core-scan", 2, ModuleStatus.IMPLEMENTED, false, canDisable = false),
        ModuleDescriptor(ModuleIds.ALARMS, "NODE-ALM", "Alarmas y avisos", ":core-alarms", 1, ModuleStatus.IMPLEMENTED, false, canDisable = false),
        ModuleDescriptor(ModuleIds.SETTINGS, "NODE-SET", "Ajustes y diagnóstico", ":feature-settings", 1, ModuleStatus.IMPLEMENTED, false, canDisable = false),
        ModuleDescriptor(ModuleIds.INBOX, "NODE-INB", "Bandeja / Vaciar mi mente", ":feature-inbox", 2, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.DOCUMENTS, "NODE-DOC", "Documentos, escáner y QR", ":feature-documents", 2, ModuleStatus.IMPLEMENTED, true, dependsOn = listOf("scan")),
        ModuleDescriptor(ModuleIds.FINANCES, "NODE-FIN", "Finanzas", ":feature-finance", 4, ModuleStatus.IMPLEMENTED, true, dependsOn = listOf("scan")),
        ModuleDescriptor("bank", "NODE-BNK", "Gastos desde avisos del banco", ":core-bank", 4, ModuleStatus.IMPLEMENTED, false, dependsOn = listOf(ModuleIds.FINANCES)),
        ModuleDescriptor(ModuleIds.WORK, "NODE-WRK", "Trabajo, turnos y nóminas", ":feature-work", 4, ModuleStatus.IMPLEMENTED, true, dependsOn = listOf("scan")),
        ModuleDescriptor(ModuleIds.MOBILITY, "NODE-MOV", "Movilidad: gasolineras, recarga y garaje", ":feature-mobility", 5, ModuleStatus.IMPLEMENTED, true, dependsOn = listOf("maps", ModuleIds.PLACES)),
        ModuleDescriptor(ModuleIds.SHOPPING, "NODE-SHP", "Lista de la compra", ":feature-shopping", 5, ModuleStatus.IMPLEMENTED, true, dependsOn = listOf(ModuleIds.PLACES)),
        ModuleDescriptor(ModuleIds.PLACES, "NODE-LOC", "Lugares, domicilio y avisos por ubicación", ":core-location", 5, ModuleStatus.IMPLEMENTED, false, dependsOn = listOf("maps")),
        ModuleDescriptor("maps", "NODE-MAP", "Mapas (OpenStreetMap)", ":core-maps", 5, ModuleStatus.IMPLEMENTED, false, canDisable = false),
        ModuleDescriptor(ModuleIds.FAMILY, "NODE-FAM", "Familia", ":feature-family", 6, ModuleStatus.IMPLEMENTED, true, dependsOn = listOf(ModuleIds.COUNTDOWN)),
        ModuleDescriptor(ModuleIds.HEALTH, "NODE-SAL", "Salud personal", ":feature-health", 6, ModuleStatus.IMPLEMENTED, true, dependsOn = listOf(ModuleIds.ALARMS)),
        ModuleDescriptor(ModuleIds.HOME, "NODE-HOG", "Hogar e inventario", ":feature-home", 6, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.ORDERS, "NODE-PED", "Pedidos, garantías y devoluciones", ":feature-orders", 6, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor("organize", "NODE-ORG", "Lógica de organización (fase 6)", ":core-organize", 6, ModuleStatus.IMPLEMENTED, false, canDisable = false),
        ModuleDescriptor(ModuleIds.AI, "NODE-AI", "IA local", ":feature-ai", 7, ModuleStatus.IMPLEMENTED, true),
        // Ampliación A1 (Agenda)
        ModuleDescriptor(ModuleIds.ROUTINES, "NODE-RUT", "Rutinas", ":feature-planner", 8, ModuleStatus.IMPLEMENTED, true, dependsOn = listOf(ModuleIds.ALARMS)),
        ModuleDescriptor(ModuleIds.LASTTIME, "NODE-ULT", "¿Cuándo fue la última vez?", ":feature-planner", 8, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.ERRANDS, "NODE-GES", "Gestiones pendientes", ":feature-planner", 8, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.SUMMARY, "NODE-RES", "Resumen diario", ":feature-planner", 8, ModuleStatus.IMPLEMENTED, true, dependsOn = listOf(ModuleIds.ALARMS)),
        // Ampliación A2 (Herramientas)
        ModuleDescriptor(ModuleIds.QR, "NODE-QR", "Lector de códigos QR", ":feature-tools", 9, ModuleStatus.IMPLEMENTED, true, dependsOn = listOf("scan")),
        ModuleDescriptor(ModuleIds.QRGEN, "NODE-QRG", "Generar códigos QR", ":feature-tools", 9, ModuleStatus.IMPLEMENTED, true, dependsOn = listOf("scan")),
        ModuleDescriptor(ModuleIds.CALC, "NODE-CNV", "Calculadoras y conversores", ":feature-tools", 9, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.TIMERS, "NODE-TMP", "Temporizadores", ":feature-tools", 9, ModuleStatus.IMPLEMENTED, true, dependsOn = listOf(ModuleIds.ALARMS)),
        ModuleDescriptor(ModuleIds.PDF, "NODE-PDF", "PDF e imágenes", ":feature-tools", 9, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.TRANSLATE, "NODE-TRD", "Traductor", ":feature-tools", 9, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.RECORDER, "NODE-GRA", "Grabadora", ":feature-tools", 9, ModuleStatus.IMPLEMENTED, true),
        // 0.9.18: registros personales (un solo módulo Gradle, un nodo por tipo para activarlo o protegerlo por separado)
        ModuleDescriptor(ModuleIds.LENT, "NODE-PRS", "Objetos prestados", ":feature-records", 10, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.WHEREIS, "NODE-DON", "Dónde guardé las cosas", ":feature-records", 10, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.PLANTS, "NODE-PLA", "Plantas y jardín", ":feature-records", 10, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.PETS, "NODE-MAS", "Mascotas", ":feature-records", 10, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.GIFTS, "NODE-REG", "Regalos y relaciones", ":feature-records", 10, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.DEBTS, "NODE-PRE", "Dinero prestado y gastos compartidos", ":feature-records", 10, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.TRIPS, "NODE-VIA", "Viajes", ":feature-records", 10, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.JOURNAL, "NODE-DIA", "Diario y recuerdos", ":feature-records", 10, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.GOALS, "NODE-OBJ", "Objetivos y hábitos", ":feature-records", 10, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.CYCLE, "NODE-CIC", "Ciclo menstrual", ":feature-records", 10, ModuleStatus.IMPLEMENTED, true),
        // 0.9.19: más registros sobre el mismo modelo (sin cambiar la base de datos)
        ModuleDescriptor(ModuleIds.PANTRY, "NODE-DES", "Despensa y caducidades", ":feature-records", 10, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.WISHLIST, "NODE-PRC", "Lista de deseos con precio objetivo", ":feature-records", 10, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.EMERGENCY, "NODE-EME", "Ficha de emergencia", ":feature-records", 10, ModuleStatus.IMPLEMENTED, true),
        // 0.9.20: más registros sobre el mismo modelo (sin cambiar la base de datos)
        ModuleDescriptor(ModuleIds.RECIPES, "NODE-RCT", "Recetas y menú semanal", ":feature-records", 10, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.SUPPLIES, "NODE-SUM", "Suministros", ":feature-records", 10, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.CLOCK, "NODE-FIC", "Fichaje y horas", ":feature-records", 10, ModuleStatus.IMPLEMENTED, true),
        // Ampliación de Herramientas: CleanDroid (análisis en solo lectura y papelera del sistema).
        ModuleDescriptor(ModuleIds.CLEANDROID, "NODE-CLN", "CleanDroid", ":feature-cleandroid", 11, ModuleStatus.IMPLEMENTED, true),
        // Ampliación de Herramientas (docs/HERRAMIENTAS.md)
        ModuleDescriptor(ModuleIds.IPTV, "NODE-IPT", "IPTV Analyzer", ":feature-iptv", 11, ModuleStatus.IMPLEMENTED, true),
        // 0.9.21: Mi garaje (mismo modelo life_records; pantallas en feature-mobility, Bluetooth y ubicación en core-location)
        ModuleDescriptor(ModuleIds.PARKING, "NODE-APC", "Aparcamiento por Bluetooth", ":feature-mobility", 11, ModuleStatus.IMPLEMENTED, true, dependsOn = listOf(ModuleIds.ALARMS, ModuleIds.PLACES)),
        ModuleDescriptor(ModuleIds.DRIVES, "NODE-TRY", "Trayectos", ":feature-mobility", 11, ModuleStatus.IMPLEMENTED, true, dependsOn = listOf(ModuleIds.PLACES)),
        // Ampliación de Herramientas: Device Tools (TV y TV Box por ADB autorizado en la pantalla del equipo).
        ModuleDescriptor(ModuleIds.DEVICETOOLS, "NODE-DEV", "Device Tools (TV y TV Box)", ":feature-devicetools", 11, ModuleStatus.IMPLEMENTED, true),
        // Ampliación de Herramientas: File Finder (APIs oficiales, descargas del sistema verificadas).
        ModuleDescriptor(ModuleIds.FINDER, "NODE-FND", "File Finder", ":feature-finder", 11, ModuleStatus.IMPLEMENTED, true),
        ModuleDescriptor(ModuleIds.CYBERLAB, "NODE-CYB", "CyberLab", ":feature-cyberlab", 11, ModuleStatus.IMPLEMENTED, true),
    )

    fun byId(id: String): ModuleDescriptor? = all.firstOrNull { it.id == id }

    /** Un nodo solo puede abrirse si tiene implementación real (nada de pantallas vacías). */
    fun isUsable(id: String): Boolean = byId(id)?.status != ModuleStatus.PLANNED
}
