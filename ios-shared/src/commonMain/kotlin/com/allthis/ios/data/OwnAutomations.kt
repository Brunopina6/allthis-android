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
    /** Acción propia de [OwnActions] (código) que hace este atajo: la misma desde Atajos, el enlace y «Probar en AllThis». */
    val action: String? = null,
    /** Frase del atajo de app (App Shortcut) que sale sola en Atajos y en Spotlight; null = solo como acción dentro de Atajos. */
    val phrase: String? = null,
    /**
     * Qué hace el buzón [inbox] cuando NO es lo mismo que la acción (revisión 10-dic): el de gastos descarta los ingresos y la Bandeja
     * lleva a «Vaciar mi mente», no a Notas ni a Tareas. Null = el buzón hace lo mismo que la acción.
     */
    val inboxNote: String? = null,
    /**
     * Acciones propias relacionadas (ids de [OwnAutomations.intents] y [OwnAutomations.actions]) que la receta usa o puede usar
     * (revisión del 10-dic: el enlace iba solo de la acción a la receta). La ficha enseña un botón para cada una.
     */
    val related: List<String> = emptyList(),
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

    /** ¿Es un paso opcional del catálogo («Opcional: Mostrar notificación…»)? Van después de los obligatorios y de los de AllThis. */
    private fun optional(step: String) = TextNorm.normalize(step).startsWith("opcional")

    /**
     * Pasos de una receta en el orden de la automatización (revisión del 10-dic): los obligatorios del catálogo, los de AllThis
     * ([extra]), los opcionales del catálogo y al final las alternativas ([alternatives]). Antes iban catálogo + AllThis tal cual y, en
     * la de gastos, el paso opcional «Mostrar notificación» salía el primero, antes de crear el recordatorio.
     */
    internal fun recipeSteps(catalog: List<String>, extra: List<String>, alternatives: List<String> = emptyList()): List<String> {
        val shown = catalogSteps(catalog)
        return shown.filterNot(::optional) + extra + shown.filter(::optional) + alternatives
    }

    private val recipeList: List<OwnAutomation> by lazy {
        val base = AutoCatalog.bundled.recipes.associateBy { it.id }
        fun r(id: String, title: String, cat: AutoCategory, extraSteps: List<String> = emptyList(), links: List<OwnLink> = emptyList(),
              inbox: String? = null, screen: String? = null, extraKeywords: List<String> = emptyList(), alternatives: List<String> = emptyList(),
              related: List<String> = emptyList()): OwnAutomation {
            val b = base[id]
            return OwnAutomation(
                id = id, title = b?.name ?: title, kind = OwnKind.RECIPE, category = b?.category ?: cat,
                summary = b?.summary.orEmpty(), whatFor = b?.whatFor.orEmpty(), triggers = b?.triggers.orEmpty(),
                steps = recipeSteps(b?.steps.orEmpty(), extraSteps, alternatives), links = links, inbox = inbox, screen = screen,
                permissions = b?.permissions.orEmpty(), iosText = b?.iosText.orEmpty(),
                riskNote = b?.riskNote,
                keywords = b?.keywords.orEmpty() + extraKeywords, sourceUrl = b?.url.orEmpty(), related = related,
            )
        }
        listOf(
            r("receta-ahorro-bateria", "Ahorro de batería", AutoCategory.BATTERY),
            r("receta-aparcamiento", "Aparcamiento", AutoCategory.CAR,
                extraSteps = listOf(
                    "Con AllThis: en lugar del recordatorio, añade «${CarLog.ACTION_NAME}» (instalada directamente) o un recordatorio en la lista «${CarLog.LIST_NAME}» con «allthis://trayecto?evento=fin» (también dentro de LiveContainer). AllThis guarda el aparcamiento con la hora real al abrirse.",
                    "También vale «Abrir URL» con allthis://aparcar (abre AllThis y guarda dónde estás).",
                    "Instalada directamente, otra opción que no abre AllThis: «Guardar aparcamiento en AllThis» con la ubicación del paso 1 (no lleva los trayectos)."),
                links = listOf(OwnLink("Fin de trayecto (aparca)", "allthis://trayecto?evento=fin"), OwnLink("Aparcar aquí", "allthis://aparcar")),
                inbox = CarLog.LIST_NAME, screen = "garage.carauto", related = listOf("intent-coche", "accion-aparcar")),
            r("receta-alarma-calendario", "Alarma según el calendario", AutoCategory.PRODUCTIVITY,
                extraSteps = listOf("En AllThis, las cuentas atrás con «Alarma» suenan como el despertador si AllThis está instalada directamente y activas «Alarmas de verdad» (AlarmKit); dentro de LiveContainer llegan como aviso urgente.",
                    "Opcional: añade «Abrir URL» con allthis://reprogramar para que AllThis vuelva a programar sus avisos.",
                    "Para saber qué alarmas de AllThis hay (las de la app Reloj no las ve), añade «Próximas alarmas de AllThis» (instalada directamente) o ábrela desde su ficha con «Probar en AllThis»."),
                links = listOf(OwnLink("Volver a programar los avisos", "allthis://reprogramar")), screen = "agenda.countdown", related = listOf("accion-alarmas")),
            r("receta-gastos-apple-pay", "Gastos con Apple Pay", AutoCategory.FINANCE,
                extraSteps = listOf(
                    "Antes de nada, prepara en AllThis la lista que lee: se llama «${ExpenseCapture.LIST_NAME}» (Finanzas › Captura automática de gastos).",
                ) + ExpenseCapture.recipe(CaptureSource.TRANSACTION, direct = false).take(2),
                alternatives = listOf(
                    "Instalada directamente, en lugar del diccionario y el recordatorio puedes usar la acción «${ExpenseCapture.SHORTCUT_NAME}» (importe, comercio y tarjeta de la entrada del atajo).",
                    "Alternativa que abre AllThis: «Abrir URL» con allthis://gasto?importe=[Importe]&comercio=[Comercio]&origen=wallet (pasa cada valor por «Codificar URL»). Se abre la vista previa y no se guarda nada sin confirmar."),
                links = listOf(OwnLink("Gasto rápido (plantilla)", "allthis://gasto?importe=12,50&comercio=Ejemplo&origen=wallet")),
                inbox = ExpenseCapture.LIST_NAME, screen = "finance.capture", related = listOf("intent-gasto", "accion-movimiento")),
            r("receta-horario-laboral", "Horario laboral", AutoCategory.WORK,
                extraSteps = listOf("Con AllThis: en la llegada añade «Abrir URL» con allthis://fichar?accion=entrada y en la salida allthis://fichar?accion=salida. AllThis apunta el fichaje en Fichaje y horas y calcula las horas de más."),
                alternatives = listOf("Si no fichas con AllThis y llevas un empleo en Trabajo › Turnos, horas y nóminas: en la salida, cuando el paso B calcule horas de más, añade «Apuntar horas extra en AllThis» con esas horas (instalada directamente) en vez de solo avisar; dentro de LiveContainer, «Abrir URL» con allthis://accion/horas-extra?horas=[Horas]. No uses las dos cosas a la vez: contarías las horas dos veces."),
                links = listOf(OwnLink("Fichar entrada", "allthis://fichar?accion=entrada"), OwnLink("Fichar salida", "allthis://fichar?accion=salida")),
                screen = "work.clock", extraKeywords = listOf("horas extraordinarias", "fichaje"), related = listOf("accion-horas-extra")),
            r("receta-carplay", "CarPlay", AutoCategory.CAR,
                extraSteps = listOf("Opcional con AllThis: «Abrir URL» con allthis://trayecto?evento=inicio para empezar el trayecto (no lo abras mientras conduces si te pide mirar la pantalla)."),
                links = listOf(OwnLink("Inicio de trayecto", "allthis://trayecto?evento=inicio")), screen = "garage.carauto", related = listOf("intent-coche")),
            r("receta-nfc", "Etiquetas NFC", AutoCategory.NFC,
                extraSteps = listOf("Con AllThis: etiqueta de la cartera → «Abrir URL» con allthis://gasto (abre el gasto rápido); etiqueta del coche → allthis://aparcar; etiqueta del escritorio → allthis://fichar?accion=alternar.",
                    "Instalada directamente, sin abrir AllThis: etiqueta del coche → «Obtener ubicación actual» y «Guardar aparcamiento en AllThis»; etiqueta de la cartera → «Apuntar gasto o ingreso en AllThis» (Atajos te pregunta el importe)."),
                links = listOf(OwnLink("Gasto rápido", "allthis://gasto"), OwnLink("Aparcar aquí", "allthis://aparcar"), OwnLink("Fichar (alternar)", "allthis://fichar?accion=alternar")),
                related = listOf("accion-aparcar", "accion-movimiento")),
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

    /**
     * Lo que se dice de Siri en cada acción (revisión del 10-dic). Siri ejecuta cualquier atajo de la persona al decir su nombre (guía de
     * Apple «Run shortcuts with Siri», https://support.apple.com/guide/shortcuts/apd07c25bb38/ios), así que el camino que vale en los dos
     * modos es guardar un atajo propio con la acción (o, en LiveContainer, con el enlace). Que Siri reconozca la frase del atajo de app
     * con la instalación de SideStore está sin probar en el iPhone: no se promete.
     */
    internal const val SIRI_NOTE = "Con Siri: guarda un atajo tuyo con esta acción (dentro de LiveContainer, con su enlace) y dale un nombre corto; Siri lo lanza al decir ese nombre (receta «Crear notas con Siri»). Que Siri entienda directamente la frase del atajo de app con la instalación de SideStore está sin probar en el iPhone."
    internal const val SIRI_SOURCE = "https://support.apple.com/guide/shortcuts/apd07c25bb38/ios"
    internal const val INTENTS_SOURCE = "https://developer.apple.com/documentation/appintents/app-intents"

    private fun act(
        code: String, title: String, intentName: String, cat: AutoCategory, summary: String, whatFor: String, example: Map<String, String>,
        phrase: String?, keywords: List<String>, inbox: String? = null, extraSteps: List<String> = emptyList(), screen: String? = null,
        inboxNote: String? = null,
    ) = OwnAutomation(
        "accion-$code", title, OwnKind.INTENT, cat, summary, whatFor,
        steps = listOf(
            "Instalada directamente: en Atajos, busca «AllThis» entre las acciones y añade «$intentName». Rellena los datos o pásale los de pasos anteriores.",
        ) + extraSteps + listOf(
            "Dentro de LiveContainer (la acción no existe allí): usa «Abrir URL» con el enlace de abajo (cópialo desde aquí: ya va preparado para LiveContainer). AllThis se abre y enseña lo que va a hacer antes de guardarlo.",
        ),
        links = listOf(OwnLink("Ejemplo para «Abrir URL»", OwnActions.link(code, example))),
        inbox = inbox, intentName = intentName, screen = screen, keywords = keywords,
        iosText = "App Intent del target principal (se comprueba en la CI con Xcode 26); solo con AllThis instalada directamente. Pide el iPhone desbloqueado (tus datos están cifrados con el iPhone bloqueado).",
        sourceUrl = INTENTS_SOURCE, action = code, phrase = phrase, inboxNote = inboxNote,
    )

    /** Lo que se dice del buzón de una acción: su nombre y, si no hace lo mismo, en qué se diferencia. */
    fun inboxText(a: OwnAutomation): String? = a.inbox?.let { "el buzón de Recordatorios «$it»" + (a.inboxNote?.let { n -> " ($n)" } ?: "") }

    internal const val EXPENSE_INBOX_NOTE = "solo gastos: los ingresos que lleguen ahí se descartan; para un ingreso usa el enlace"
    internal const val BANDEJA_NOTE = "no es lo mismo: lo que dejes ahí entra en «Vaciar mi mente» y desde allí lo conviertes tú"

    /**
     * Acciones propias de AllThis (apartado 10 del encargo): App Intents de iosApp/AllThis/AllThisActionsIntents.swift y enlaces
     * allthis://accion/… para LiveContainer. Las 9 con [OwnAutomation.phrase] van, con la de gastos de Wallet, en los 10 atajos de app
     * que permite iOS (AllThisAtajos en ExpenseIntent.swift); aparcar y la copia quedan como acciones dentro de Atajos.
     */
    val actions: List<OwnAutomation> = listOf(
        act(OwnActions.MOVEMENT, "Apuntar gasto o ingreso", "Apuntar gasto o ingreso en AllThis", AutoCategory.FINANCE,
            "Apunta en Finanzas un gasto o un ingreso con su importe, categoría, nota y fecha.", "Registrar gastos e ingresos sin abrir AllThis (por ejemplo, un pago en efectivo).",
            mapOf("tipo" to "gasto", "importe" to "12,50", "categoria" to "Comida", "nota" to "Menú del día"), "Apuntar un movimiento en AllThis",
            listOf("registrar gastos", "registrar ingresos", "apuntar gasto", "ingreso", "gasto en efectivo", "finanzas", "movimiento"), inbox = ExpenseCapture.LIST_NAME, inboxNote = EXPENSE_INBOX_NOTE,
            extraSteps = listOf("Para los pagos con Apple Pay sigue usando «Registrar gasto en AllThis» o el buzón «${ExpenseCapture.LIST_NAME}»: leen el aviso de Wallet o del banco. Ese buzón solo apunta gastos: un ingreso que llegue ahí se descarta.")),
        act(OwnActions.BALANCE, "Consultar saldo y gastos", "Consultar saldo y gastos en AllThis", AutoCategory.FINANCE,
            "Dice los gastos e ingresos del mes, en qué gastas más, el saldo estimado de la cuenta (si lo escribiste en Finanzas › Previsión) y con cuánto acabarás previsiblemente el mes (es una estimación).", "Saber cómo vas este mes sin abrir AllThis.",
            emptyMap(), "Consultar mi saldo en AllThis", listOf("saldo", "consultar saldo", "cuanto he gastado", "gastos del mes", "balance", "finanzas"),
            extraSteps = listOf("Si Finanzas está protegida con Face ID o AllThis tiene el bloqueo puesto, la acción no dice cifras fuera de la app.")),
        act(OwnActions.REMINDER, "Añadir recordatorio", "Añadir recordatorio en AllThis", AutoCategory.PRODUCTIVITY,
            "Crea un recordatorio (con campana) en Tareas con fecha y hora; AllThis avisa a esa hora (con los avisos activados).", "Añadir recordatorios desde Atajos o el botón de Acción.",
            mapOf("texto" to "Llamar al dentista", "fecha" to "mañana", "hora" to "10:00"), "Añadir un recordatorio en AllThis",
            listOf("recordatorio", "añadir recordatorio", "recordar", "tarea", "aviso"), inbox = Inboxes.bandeja.listName, inboxNote = BANDEJA_NOTE,
            extraSteps = listOf("Otra vía dentro de LiveContainer, que no es lo mismo: un recordatorio en la lista «${Inboxes.bandeja.listName}» entra en «Vaciar mi mente» (sin fecha ni aviso) y desde allí lo conviertes en tarea."), screen = null),
        act(OwnActions.COUNTDOWN, "Crear cuenta atrás", "Crear cuenta atrás en AllThis", AutoCategory.PRODUCTIVITY,
            "Crea una cuenta atrás para una fecha (y hora, si quieres) y dice cuántos días faltan.", "Crear cuentas atrás para viajes, cumpleaños o exámenes sin abrir AllThis.",
            mapOf("titulo" to "Vacaciones", "fecha" to "2027-07-15"), "Crear una cuenta atrás en AllThis", listOf("cuenta atras", "crear cuenta atras", "cuantos dias faltan", "countdown"),
            screen = "agenda.countdown"),
        act(OwnActions.OVERTIME, "Apuntar horas extra", "Apuntar horas extra en AllThis", AutoCategory.WORK,
            "Apunta horas extraordinarias en el calendario laboral de tu empleo (cobradas o compensadas con descanso).", "Registrar horas extraordinarias al salir del trabajo.",
            mapOf("horas" to "1,5", "fecha" to "hoy"), "Apuntar horas extra en AllThis", listOf("horas extra", "horas extraordinarias", "registrar horas extraordinarias", "trabajo", "jornada"),
            extraSteps = listOf("Necesita un empleo creado en Trabajo › Turnos, horas y nóminas. Con varios, di cuál en «Empleo» (si no, va al primero).")),
        act(OwnActions.PARK, "Guardar aparcamiento", "Guardar aparcamiento en AllThis", AutoCategory.CAR,
            "Guarda dónde has aparcado con la ubicación que le pasa Atajos.", "Guardar el aparcamiento desde una etiqueta NFC o un atajo.",
            mapOf("lat" to "40.4168", "lon" to "-3.7038", "nota" to "Planta -2"), null, listOf("guardar aparcamiento", "aparcamiento", "aparcar", "donde aparque", "parking"), inbox = CarLog.LIST_NAME,
            extraSteps = listOf("Antes, «Obtener ubicación actual» y pásala en «Ubicación».", "Al conectar o desconectar CarPlay es mejor «${CarLog.ACTION_NAME}», que también lleva los trayectos; dentro de LiveContainer, el buzón «${CarLog.LIST_NAME}»."),
            screen = "garage.carauto"),
        act(OwnActions.SHOP_ADD, "Añadir a la lista de la compra", "Añadir a la compra en AllThis", AutoCategory.HOME,
            "Añade productos a la lista de la compra (varios a la vez: «leche, pan y 2 kg de manzanas»); lo que ya está no se repite.", "Gestionar la lista de la compra sin abrir AllThis.",
            mapOf("texto" to "leche, pan y huevos"), "Añadir a la lista de la compra de AllThis", listOf("lista de la compra", "compra", "añadir a la compra", "comprar", "supermercado")),
        act(OwnActions.SHOP_LIST, "Ver la lista de la compra", "Ver lista de la compra de AllThis", AutoCategory.HOME,
            "Dice lo que falta por comprar y lo devuelve como lista para usarlo en otro paso.", "Consultar la lista de la compra en el súper.",
            emptyMap(), "Ver la lista de la compra de AllThis", listOf("lista de la compra", "que falta", "consultar compra", "supermercado")),
        // Revisión del 10-dic: gestionar la lista desde Atajos (antes solo llenarla y leerla). Sin frase: los 10 atajos de app ya están usados.
        act(OwnActions.SHOP_DONE, "Marcar como comprado", "Marcar como comprado en AllThis", AutoCategory.HOME,
            "Marca como comprados los productos que digas («leche y pan») si están en la lista por comprar; los demás no se tocan.", "Gestionar la lista de la compra mientras compras, sin abrir AllThis.",
            mapOf("texto" to "leche y pan"), null, listOf("lista de la compra", "marcar comprado", "ya lo he comprado", "tachar de la compra", "gestionar lista de la compra")),
        act(OwnActions.SHOP_CLEAR, "Quitar lo comprado", "Quitar lo comprado de la compra en AllThis", AutoCategory.HOME,
            "Quita de la lista de la compra lo que ya está marcado como comprado; va a «Eliminados recientemente» por si lo quieres recuperar.", "Dejar la lista limpia al volver del súper.",
            emptyMap(), null, listOf("lista de la compra", "vaciar comprados", "quitar comprados", "limpiar lista de la compra", "gestionar lista de la compra")),
        act(OwnActions.NOTE, "Crear nota", "Crear nota en AllThis", AutoCategory.PRODUCTIVITY,
            "Guarda una nota en Notas (título y texto; el texto puede venir de un dictado o de otro paso).", "Crear notas rápidas desde Atajos o el botón de Acción.",
            mapOf("titulo" to "Idea", "texto" to "Probar la receta nueva"), "Crear una nota en AllThis", listOf("nota", "crear nota", "notas", "apuntar", "dictar"), inbox = Inboxes.bandeja.listName, inboxNote = BANDEJA_NOTE,
            extraSteps = listOf("Otra vía dentro de LiveContainer, que no es lo mismo: un recordatorio en la lista «${Inboxes.bandeja.listName}» entra en «Vaciar mi mente», no en Notas; desde allí lo conviertes en nota.")),
        act(OwnActions.ALARMS, "Próximas alarmas", "Próximas alarmas de AllThis", AutoCategory.PRODUCTIVITY,
            "Dice las próximas alarmas de AllThis (cuentas atrás con «Alarma» y temporizadores) y si sonarán como alarma o como aviso urgente.", "Consultar las próximas alarmas antes de dormir.",
            emptyMap(), "Próximas alarmas de AllThis", listOf("alarmas", "proximas alarmas", "consultar alarmas", "despertador"),
            extraSteps = listOf("AllThis no puede leer las alarmas de la app Reloj: solo las suyas."), screen = "agenda.countdown"),
        act(OwnActions.BACKUP, "Exportar copia de seguridad", "Exportar copia de AllThis", AutoCategory.SYSTEM,
            "Abre AllThis y hace la copia automática ahora, en la carpeta y en Google Drive que elegiste.", "Exportar copias de seguridad desde una automatización.",
            mapOf("destino" to "carpeta"), null, listOf("exportar copia", "copia de seguridad", "backup", "exportar copias"),
            extraSteps = listOf("Esta acción abre AllThis (la copia necesita la app delante y, con bloqueo, Face ID). Antes, actívala en Ajustes › Copia de seguridad › Copia automática."),
            screen = "system.autobackup"),
    )

    /**
     * Receta «Crear notas con Siri» (apartado 10 del encargo, revisión del 10-dic): un atajo de la persona con «Dictar texto» y «Crear nota
     * en AllThis» (o el enlace allthis://accion/nota dentro de LiveContainer) que Siri lanza por su nombre. Vale en los dos modos.
     */
    val siriNote: OwnAutomation get() = OwnAutomation(
        "receta-nota-siri", "Crear notas con Siri", OwnKind.RECIPE, AutoCategory.PRODUCTIVITY,
        "Un atajo tuyo, con un nombre fácil de decir, que te deja dictar una nota y la guarda en Notas de AllThis.",
        "Crear notas mediante Siri: «Oye Siri, nota rápida» y dictas.",
        triggers = listOf("Sin automatización: lo lanzas tú con Siri diciendo el nombre del atajo (también desde la pantalla de inicio o un widget)."),
        steps = listOf(
            "En Atajos, crea un atajo nuevo (no una automatización) y ponle un nombre corto y fácil de decir, por ejemplo «Nota rápida»: Siri lo lanza por su nombre.",
            "Añade «Dictar texto» (idioma: español).",
            "Instalada directamente: añade «Crear nota en AllThis» y pon «Texto dictado» en «Texto». Se guarda sin abrir AllThis (con el iPhone desbloqueado).",
            "Dentro de LiveContainer (la acción no existe allí): añade «Codificar URL» con el «Texto dictado» y después «Abrir URL» con el enlace de abajo, cambiando el texto de ejemplo por la «URL codificada». AllThis se abre y te enseña la nota antes de guardarla.",
            "Di «Oye Siri, nota rápida» (o mantén pulsado el botón lateral y di el nombre). Con el iPhone bloqueado, Siri pide desbloquearlo para los atajos que abren una app.",
        ),
        links = listOf(OwnLink("Nota (plantilla)", OwnActions.link(OwnActions.NOTE, mapOf("texto" to "Texto de la nota")))),
        inbox = Inboxes.bandeja.listName, inboxNote = BANDEJA_NOTE,
        keywords = listOf("crear notas con siri", "crear notas mediante siri", "nota con siri", "siri", "dictar nota", "nota de voz", "nota rapida"),
        iosText = "Siri ejecuta los atajos de la persona por su nombre (guía de Apple de Atajos). Sin probar todavía en el iPhone 13 Pro Max con iOS 27, ni instalada directamente ni dentro de LiveContainer.",
        sourceUrl = SIRI_SOURCE, related = listOf("accion-nota"),
    )

    /** Receta del Centro que va con cada acción propia (si la hay): se enlaza desde la ficha. */
    fun recipeFor(a: OwnAutomation): OwnAutomation? = when (a.action) {
        OwnActions.MOVEMENT -> "receta-gastos-apple-pay"
        OwnActions.OVERTIME -> "receta-horario-laboral"
        OwnActions.PARK -> "receta-aparcamiento"
        OwnActions.ALARMS -> "receta-alarma-calendario"
        OwnActions.NOTE -> "receta-nota-siri"
        OwnActions.BACKUP -> "enlace-copia"
        else -> null
    }?.let { byId(it) }

    /** Las acciones que van como atajo de app (App Shortcut), con la de gastos de Wallet: iOS admite como mucho 10 por app. */
    internal val appShortcutIds: List<String> get() = listOf("intent-gasto") + actions.filter { it.phrase != null }.map { it.id }

    /** Todo lo de la sección «Atajos propios de AllThis». */
    val all: List<OwnAutomation> get() = intents + actions + recipes + extras + siriNote

    /** Acciones propias relacionadas con una receta ([OwnAutomation.related]), las que existen. */
    fun relatedActions(a: OwnAutomation): List<OwnAutomation> = a.related.mapNotNull { id -> (intents + actions).firstOrNull { it.id == id } }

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
        a.action != null && h.mode == InstallMode.LIVECONTAINER -> "Dentro de LiveContainer esta acción de Atajos no existe (no registra las acciones de la app invitada, LiveContainer #1567): usa el enlace allthis:// de abajo, que abre AllThis y te enseña lo que va a hacer" +
            (inboxText(a)?.let { ", o $it" } ?: "") + ". También puedes probarla aquí."
        h.mode == InstallMode.LIVECONTAINER -> "No disponible dentro de LiveContainer: no registra las acciones de la app invitada (LiveContainer #1567). Usa el buzón de Recordatorios" + (a.inbox?.let { " «$it»" } ?: "") + "."
        a.action != null -> "No se sabe cómo está instalada AllThis: la acción de Atajos solo existe con la instalación directa; el enlace allthis:// y «Probar en AllThis» sirven siempre."
        else -> "No se sabe cómo está instalada AllThis: la acción solo existe con la instalación directa."
    }
}
