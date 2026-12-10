package com.allthis.ios.data

// «Atajos propios de AllThis» del Centro de automatizaciones (10-dic): las acciones de AllThis para Atajos (App Intents, solo con la
// app instalada directamente) y las recetas de automatización con los pasos exactos para crearlas en Atajos › Automatización de
// iOS 27, enlazadas con lo que AllThis ya tiene (buzones de Recordatorios y enlaces allthis:// comprobados en IncomingLinks.kt).
// El siguiente paso del plan añadirá aquí las App Intents nuevas (consultar saldo, añadir recordatorios…): basta con sumarlas a
// [OwnAutomations.intents]. Nada de esto ejecuta atajos ni toca la biblioteca de Atajos.

/** Tipo de atajo propio. */
enum class OwnKind(val label: String) {
    /** Acción de AllThis en Atajos (App Intent): solo con AllThis instalada directamente. */
    INTENT("Acción de AllThis en Atajos"),
    /** Receta: automatización que se crea en Atajos con los pasos que da AllThis. */
    RECIPE("Receta de automatización"),
}

/** Enlace de AllThis que se puede pegar en una acción «Abrir URL» de Atajos. */
data class OwnLink(val label: String, val url: String)

/**
 * Un atajo propio. [screen]: pantalla de AllThis relacionada (clave de [OwnAutomations.screens]); [inbox]: lista de Recordatorios que
 * hace de buzón; [intentName]: nombre de la acción en Atajos (App Intent del target principal).
 */
data class OwnAutomation(
    val id: String,
    val title: String,
    val kind: OwnKind,
    val category: AutoCategory,
    val summary: String,
    val whatFor: String,
    val triggers: List<String> = emptyList(),
    val steps: List<String> = emptyList(),
    val links: List<OwnLink> = emptyList(),
    val inbox: String? = null,
    val intentName: String? = null,
    val screen: String? = null,
    val permissions: String = "",
    val iosText: String = "",
    val riskNote: String? = null,
    val keywords: List<String> = emptyList(),
    /** Documentación en la que se basa (Apple o la publicación de la receta). */
    val sourceUrl: String = "",
)

object OwnAutomations {
    /** Pasos comunes para crear una automatización en iOS 27 (guía de Apple «Add automations», iOS 27). */
    internal val ios27Steps = listOf(
        "Abre Atajos y crea un atajo nuevo (o abre uno tuyo).",
        "Toca «Editar» › «Automatización» y elige el disparador.",
        "Añade las acciones de abajo en ese orden.",
        "Para que se ejecute sin preguntar, también con el iPhone bloqueado: «Editar» › «Info» › «Privacidad» › «Allow Running When Locked» (en español puede llamarse «Permitir ejecución con bloqueo»). Solo algunos disparadores lo admiten.",
    )
    internal const val IOS27_SOURCE = "https://support.apple.com/guide/shortcuts/add-automations-apdfbdbd7123/10.0/ios/27"

    /** Acciones de AllThis para Atajos que ya existen en iosApp/AllThis (App Intents del target principal, solo en modo directo). */
    val intents: List<OwnAutomation> = listOf(
        OwnAutomation(
            "intent-gasto", "Registrar gasto en AllThis", OwnKind.INTENT, AutoCategory.FINANCE,
            "Guarda un gasto (importe, comercio, tarjeta y fecha) sin abrir AllThis; entra en Finanzas al abrirla.",
            "Registrar gastos e ingresos desde una automatización de Atajos, por ejemplo al pagar con Wallet.",
            intentName = "Registrar gasto en AllThis", screen = "finance.capture", inbox = ExpenseCapture.LIST_NAME,
            steps = listOf("En Atajos, busca «AllThis» entre las acciones y añade «Registrar gasto en AllThis».",
                "Pasa el importe, el comercio y la tarjeta de la entrada del atajo (p. ej. del disparador «Transacción»).",
                "Dentro de LiveContainer esta acción no existe: usa el buzón de Recordatorios «${ExpenseCapture.LIST_NAME}» (Finanzas › Captura automática de gastos)."),
            keywords = listOf("registrar gastos", "quiero registrar gastos", "gasto", "gastos", "ingresos", "apple pay", "wallet", "finanzas", "pago", "saldo"),
            iosText = "App Intent del target principal (iOS 16 o posterior); solo con AllThis instalada directamente.",
        ),
        OwnAutomation(
            "intent-coche", "Evento del coche en AllThis", OwnKind.INTENT, AutoCategory.CAR,
            "Apunta inicio o fin de trayecto y, al terminar, guarda dónde aparcaste, sin abrir AllThis.",
            "Saber dónde aparqué y llevar los trayectos solos al conectar o desconectar CarPlay o el Bluetooth del coche.",
            intentName = CarLog.ACTION_NAME, screen = "garage.carauto", inbox = CarLog.LIST_NAME,
            steps = listOf("En Atajos, busca «AllThis» entre las acciones y añade «${CarLog.ACTION_NAME}» con el evento «fin» (y, en otro paso, la ubicación de «Obtener ubicación actual»).",
                "Dentro de LiveContainer esta acción no existe: usa el buzón «${CarLog.LIST_NAME}» (Garaje › Aparcar y trayectos automáticos)."),
            keywords = listOf("aparcamiento", "donde aparque", "quiero saber donde aparque", "aparcar", "coche aparcado", "trayecto", "carplay", "parking"),
            iosText = "App Intent del target principal; solo con AllThis instalada directamente.",
        ),
    )

    /** Recetas: las 10 del catálogo, con la parte de AllThis comprobada en el código. */
    val recipes: List<OwnAutomation> get() = recipeList

    /**
     * Pasos del catálogo que se enseñan (revisión 10-dic): los que hablan de AllThis se quitan, porque en el catálogo eran notas de la
     * investigación («nombre sin verificar», «parámetros sin confirmar aquí») y la parte de AllThis la ponen los pasos comprobados en el
     * código de cada receta. Los demás (las acciones de Atajos) se dejan tal cual.
     */
    internal fun catalogSteps(steps: List<String>): List<String> = steps.filter { !it.contains("AllThis", ignoreCase = true) }

    private val recipeList: List<OwnAutomation> by lazy {
        val base = AutoCatalog.bundled.recipes.associateBy { it.id }
        fun r(id: String, title: String, cat: AutoCategory, extraSteps: List<String> = emptyList(), links: List<OwnLink> = emptyList(),
              inbox: String? = null, screen: String? = null, extraKeywords: List<String> = emptyList()): OwnAutomation {
            val b = base[id]
            return OwnAutomation(
                id = id, title = b?.name ?: title, kind = OwnKind.RECIPE, category = b?.category ?: cat,
                summary = b?.summary.orEmpty(), whatFor = b?.whatFor.orEmpty(), triggers = b?.triggers.orEmpty(),
                steps = catalogSteps(b?.steps.orEmpty()) + extraSteps, links = links, inbox = inbox, screen = screen,
                permissions = b?.permissions.orEmpty(), iosText = b?.iosText.orEmpty(),
                riskNote = b?.riskNote,
                keywords = b?.keywords.orEmpty() + extraKeywords, sourceUrl = b?.url.orEmpty(),
            )
        }
        listOf(
            r("receta-ahorro-bateria", "Ahorro de batería", AutoCategory.BATTERY),
            r("receta-aparcamiento", "Aparcamiento", AutoCategory.CAR,
                extraSteps = listOf(
                    "Con AllThis: en lugar del recordatorio, añade «${CarLog.ACTION_NAME}» (instalada directamente) o un recordatorio en la lista «${CarLog.LIST_NAME}» con «allthis://trayecto?evento=fin» (también dentro de LiveContainer). AllThis guarda el aparcamiento con la hora real al abrirse.",
                    "También vale «Abrir URL» con allthis://aparcar (abre AllThis y guarda dónde estás)."),
                links = listOf(OwnLink("Fin de trayecto (aparca)", "allthis://trayecto?evento=fin"), OwnLink("Aparcar aquí", "allthis://aparcar")),
                inbox = CarLog.LIST_NAME, screen = "garage.carauto"),
            r("receta-alarma-calendario", "Alarma según el calendario", AutoCategory.PRODUCTIVITY,
                extraSteps = listOf("En AllThis, las cuentas atrás con «Alarma» suenan como el despertador si AllThis está instalada directamente y activas «Alarmas de verdad» (AlarmKit); dentro de LiveContainer llegan como aviso urgente.",
                    "Opcional: añade «Abrir URL» con allthis://reprogramar para que AllThis vuelva a programar sus avisos."),
                links = listOf(OwnLink("Volver a programar los avisos", "allthis://reprogramar")), screen = "agenda.countdown"),
            r("receta-gastos-apple-pay", "Gastos con Apple Pay", AutoCategory.FINANCE,
                extraSteps = listOf(
                    "La lista que lee AllThis se llama «${ExpenseCapture.LIST_NAME}»: prepárala antes en Finanzas › Captura automática de gastos.",
                ) + ExpenseCapture.recipe(CaptureSource.TRANSACTION, direct = false).take(2) + listOf(
                    "Instalada directamente, en lugar del diccionario y el recordatorio puedes usar la acción «${ExpenseCapture.SHORTCUT_NAME}» (importe, comercio y tarjeta de la entrada del atajo).",
                    "Alternativa que abre AllThis: «Abrir URL» con allthis://gasto?importe=[Importe]&comercio=[Comercio]&origen=wallet (pasa cada valor por «Codificar URL»). Se abre la vista previa y no se guarda nada sin confirmar."),
                links = listOf(OwnLink("Gasto rápido (plantilla)", "allthis://gasto?importe=12,50&comercio=Ejemplo&origen=wallet")),
                inbox = ExpenseCapture.LIST_NAME, screen = "finance.capture"),
            r("receta-horario-laboral", "Horario laboral", AutoCategory.WORK,
                extraSteps = listOf("Con AllThis: en la llegada añade «Abrir URL» con allthis://fichar?accion=entrada y en la salida allthis://fichar?accion=salida. AllThis apunta el fichaje en Fichaje y horas y calcula las horas de más."),
                links = listOf(OwnLink("Fichar entrada", "allthis://fichar?accion=entrada"), OwnLink("Fichar salida", "allthis://fichar?accion=salida")),
                screen = "work.clock", extraKeywords = listOf("horas extraordinarias", "fichaje")),
            r("receta-carplay", "CarPlay", AutoCategory.CAR,
                extraSteps = listOf("Opcional con AllThis: «Abrir URL» con allthis://trayecto?evento=inicio para empezar el trayecto (no lo abras mientras conduces si te pide mirar la pantalla)."),
                links = listOf(OwnLink("Inicio de trayecto", "allthis://trayecto?evento=inicio")), screen = "garage.carauto"),
            r("receta-nfc", "Etiquetas NFC", AutoCategory.NFC,
                extraSteps = listOf("Con AllThis: etiqueta de la cartera → «Abrir URL» con allthis://gasto (abre el gasto rápido); etiqueta del coche → allthis://aparcar; etiqueta del escritorio → allthis://fichar?accion=alternar."),
                links = listOf(OwnLink("Gasto rápido", "allthis://gasto"), OwnLink("Aparcar aquí", "allthis://aparcar"), OwnLink("Fichar (alternar)", "allthis://fichar?accion=alternar"))),
            r("receta-limpieza-capturas", "Limpieza de capturas", AutoCategory.SYSTEM,
                extraSteps = listOf("Con AllThis (iOS 27): con el disparador «Captura de pantalla», «Abrir URL» con allthis://capturas?nuevas=1 lleva la captura a Capturas inteligentes para convertirla en tarea, nota o gasto. AllThis no borra fotos."),
                links = listOf(OwnLink("Capturas nuevas", "allthis://capturas?nuevas=1")), screen = "mind.screenshots"),
            r("receta-fondos-inteligentes", "Fondos inteligentes", AutoCategory.CUSTOM),
            r("receta-domotica", "Domótica", AutoCategory.HOME),
        )
    }

    /** Copia de seguridad desde Atajos (allthis://copia ya existe): atajo propio sin App Intent. */
    val extras: List<OwnAutomation> = listOf(
        OwnAutomation(
            "enlace-copia", "Copia de seguridad desde Atajos", OwnKind.RECIPE, AutoCategory.SYSTEM,
            "Hace la copia automática de AllThis cuando lo diga una automatización (por ejemplo, cada noche).",
            "Exportar copias de seguridad sin acordarse.",
            triggers = listOf("Hora del día › por ejemplo 23:30 › a diario"),
            steps = listOf("Acción «Abrir URL» con allthis://copia (o allthis://copia?destino=carpeta o ?destino=drive).",
                "Antes, activa la copia automática en Ajustes › Copia de seguridad › Copia automática y elige la carpeta."),
            links = listOf(OwnLink("Hacer la copia ahora", "allthis://copia")), screen = "system.autobackup",
            keywords = listOf("copia de seguridad", "exportar copias", "backup", "copia automatica"),
            iosText = "«Hora del día» admite ejecutarse sin preguntar (guía de Apple de iOS 27). Abrir AllThis necesita el iPhone desbloqueado.",
            sourceUrl = IOS27_SOURCE,
        ),
    )

    /** Todo lo de la sección «Atajos propios de AllThis». */
    val all: List<OwnAutomation> get() = intents + recipes + extras

    fun byId(id: String): OwnAutomation? = all.firstOrNull { it.id == id }

    /** Pantallas de AllThis a las que lleva cada clave de [OwnAutomation.screen] (la pantalla la decide ui/Automations.kt). */
    internal val screens = setOf("finance.capture", "garage.carauto", "work.clock", "mind.screenshots", "agenda.countdown", "system.autobackup")

    /**
     * ¿Está disponible la acción en esta instalación? Las App Intents solo se registran con AllThis instalada directamente (dentro de
     * LiveContainer no: LiveContainer #1567). Las recetas valen en los dos modos.
     */
    fun available(a: OwnAutomation, h: HostInfo): Boolean = a.kind != OwnKind.INTENT || h.mode == InstallMode.DIRECT

    /** Qué decir de la disponibilidad en esta instalación. */
    fun modeNote(a: OwnAutomation, h: HostInfo): String = when {
        a.kind == OwnKind.RECIPE && h.mode == InstallMode.LIVECONTAINER ->
            "Dentro de LiveContainer: los enlaces allthis:// abren LiveContainer y este abre AllThis (copia el enlace desde aquí, ya va preparado). Los buzones de Recordatorios funcionan igual."
        a.kind == OwnKind.RECIPE -> "Funciona con AllThis instalada directamente y dentro de LiveContainer."
        h.mode == InstallMode.DIRECT -> "Disponible: AllThis está instalada directamente."
        h.mode == InstallMode.LIVECONTAINER -> "No disponible dentro de LiveContainer: no registra las acciones de la app invitada (LiveContainer #1567). Usa el buzón de Recordatorios" + (a.inbox?.let { " «$it»" } ?: "") + "."
        else -> "No se sabe cómo está instalada AllThis: la acción solo existe con la instalación directa."
    }
}
