package com.allthis.ios.data

// Modo doble (10-dic): AllThis puede ir dentro de LiveContainer o instalada directamente con SideStore. Aquí se decide qué
// funciona en cada modo; la detección real está en iosMain (HostAppIos.kt) y en las pruebas se fija a mano (desktopMain).

/** Cómo está instalada AllThis en este iPhone. */
enum class InstallMode { LIVECONTAINER, DIRECT, UNKNOWN }

/**
 * Lo que se sabe de la instalación. Nada personal: nombres de carpetas de apps, versiones y qué permisos declara la app que de
 * verdad se ejecuta (dentro de LiveContainer, su Info.plist; instalada directamente, el de AllThis).
 */
data class HostInfo(
    val mode: InstallMode,
    /** Nombre de la app que aloja a AllThis («LiveContainer»), si va dentro de otra. */
    val hostName: String? = null,
    /** Versión de esa app («3.8.0»), si se puede leer. */
    val hostVersion: String? = null,
    /** Carpeta .app de AllThis (lo que LiveContainer llama «bundle-name»). */
    val bundleName: String? = null,
    /** Carpeta de datos de AllThis dentro de LiveContainer («container-folder-name»), si se puede deducir. */
    val containerFolder: String? = null,
    /** Versión de iOS («27.0»). */
    val iosVersion: String = "",
    /** Claves de permiso (`NS…UsageDescription`) que declara la app que se ejecuta, de entre [InstallModes.keysOfInterest]. */
    val declared: Set<String> = emptySet(),
)

/** Detección del modo de instalación (iOS: `LC_HOME_PATH` y la ruta de la app; escritorio: fijada en las pruebas). */
expect object HostEnv {
    fun info(): HostInfo
}

/** Una función y si se puede usar en el modo actual. */
data class InstallFeature(val key: String, val title: String, val state: FeatureState, val why: String)

enum class FeatureState(val label: String) { YES("Sí"), PARTIAL("Con condiciones"), NO("No") }

/** Qué funciona en cada modo, con el porqué (y la fuente en docs/IOS_HOME_REVIEW.md). Lógica pura. */
object InstallModes {
    internal const val REMINDERS_KEY = "NSRemindersFullAccessUsageDescription"
    internal const val ALARMS_KEY = "NSAlarmKitUsageDescription"

    /** Claves que se miran en el Info.plist de la app que se ejecuta. */
    val keysOfInterest = listOf(
        REMINDERS_KEY, ALARMS_KEY, "NSCalendarsFullAccessUsageDescription", "NSSpeechRecognitionUsageDescription", "NSMotionUsageDescription",
        "NSLocationWhenInUseUsageDescription", "NSLocalNetworkUsageDescription", "NSPhotoLibraryUsageDescription", "NSCameraUsageDescription",
        "NSMicrophoneUsageDescription", "NSFaceIDUsageDescription",
    )

    /** «27.0» → 27; null si no se entiende. */
    fun iosMajor(v: String): Int? = v.trim().substringBefore('.').toIntOrNull()

    /** Frase de cabecera: «Dentro de LiveContainer 3.8.0» o «Instalada directamente». */
    fun headline(h: HostInfo): String = when (h.mode) {
        InstallMode.LIVECONTAINER -> "Dentro de ${h.hostName ?: "LiveContainer"}" + (h.hostVersion?.let { " $it" } ?: " (versión desconocida)")
        InstallMode.DIRECT -> "Instalada directamente (como app propia, por ejemplo con SideStore)"
        InstallMode.UNKNOWN -> "No se ha podido saber cómo está instalada"
    }

    fun features(h: HostInfo): List<InstallFeature> {
        val lc = h.mode == InstallMode.LIVECONTAINER
        val major = iosMajor(h.iosVersion)
        val out = mutableListOf<InstallFeature>()
        out += if (!lc) InstallFeature("recordatorios", "Buzón de Recordatorios (Atajos → AllThis)", FeatureState.YES,
            "AllThis pide el permiso de Recordatorios con su propia explicación.")
        else if (REMINDERS_KEY in h.declared) InstallFeature("recordatorios", "Buzón de Recordatorios (Atajos → AllThis)", FeatureState.YES,
            "LiveContainer declara el permiso de Recordatorios. Lo que deja un atajo entra al abrir AllThis o al volver a ella.")
        else InstallFeature("recordatorios", "Buzón de Recordatorios (Atajos → AllThis)", FeatureState.NO,
            "Esta versión de LiveContainer no declara el permiso de Recordatorios: pedirlo cerraría la app. Actualiza LiveContainer.")
        out += if (lc) InstallFeature("avisos", "Avisos", FeatureState.PARTIAL,
            "Llegan a nombre de LiveContainer y solo con «Fix Local Notification» activado en los ajustes de AllThis en LiveContainer. Tocar un aviso abre LiveContainer, no AllThis.")
        else InstallFeature("avisos", "Avisos", FeatureState.YES, "Llegan a nombre de AllThis y tocarlos abre AllThis en su pantalla.")
        out += if (lc) InstallFeature("enlaces", "Enlaces allthis:// desde Atajos", FeatureState.PARTIAL,
            "iOS no conoce allthis:// mientras AllThis vive en LiveContainer. Usa el enlace de lanzamiento de LiveContainer (abajo): abre AllThis aunque esté cerrada.")
        else InstallFeature("enlaces", "Enlaces allthis:// desde Atajos", FeatureState.YES, "iOS abre AllThis con allthis:// directamente.")
        out += if (lc) InstallFeature("acciones", "Acciones propias de AllThis en Atajos (App Intents)", FeatureState.NO,
            "LiveContainer no puede registrarlas (LiveContainer #1567). Se usa el buzón de Recordatorios.")
        else InstallFeature("acciones", "Acciones propias de AllThis en Atajos (App Intents)", FeatureState.YES,
            "iOS registra las acciones que traiga AllThis en la app Atajos.")
        out += when {
            major != null && major < 26 -> InstallFeature("alarmas", "Alarmas de verdad (AlarmKit)", FeatureState.NO, "AlarmKit necesita iOS 26 o posterior.")
            lc && ALARMS_KEY !in h.declared -> InstallFeature("alarmas", "Alarmas de verdad (AlarmKit)", FeatureState.NO,
                "Esta versión de LiveContainer no declara el permiso de alarmas (la 3.8.0 no lo hace; la nightly 3.8.7 o posterior, sí).")
            lc -> InstallFeature("alarmas", "Alarmas de verdad (AlarmKit)", FeatureState.PARTIAL,
                "LiveContainer declara el permiso de alarmas: suenan con el botón «Parar» del sistema, sin botones propios.")
            else -> InstallFeature("alarmas", "Alarmas de verdad (AlarmKit)", FeatureState.YES, "Instalada directamente, iOS 26 o posterior.")
        }
        out += if (lc) InstallFeature("segundo-plano", "Tareas en segundo plano", FeatureState.NO,
            "LiveContainer no registra las tareas de la app invitada ni la vuelve a abrir. Todo se pone al día al abrir AllThis.")
        else InstallFeature("segundo-plano", "Tareas en segundo plano", FeatureState.PARTIAL,
            "iOS deja pedir un rato en segundo plano, pero decide él cuándo: sin hora garantizada.")
        out += InstallFeature("llavero", "Claves en el Llavero", FeatureState.YES, if (lc)
            "LiveContainer separa el Llavero por contenedor: si abres AllThis en otro contenedor o pasas a la instalación directa, las claves guardadas no pasan y hay que volver a guardarlas."
            else "Solo en este iPhone, no van a iCloud.")
        out += InstallFeature("extensiones", "Widget propio y «Compartir con AllThis»", FeatureState.NO, if (lc)
            "LiveContainer no carga las extensiones de la app invitada."
            else "No en esta versión: cada extensión gasta un identificador de app de la cuenta gratuita.")
        out += InstallFeature("de-pago", "Avisos push, iCloud, Siri propio y FinanceKit", FeatureState.NO,
            "Necesitan permisos que una firma gratuita no da.")
        if (!lc && h.mode == InstallMode.DIRECT) out += InstallFeature("renovar", "Renovación", FeatureState.PARTIAL,
            "SideStore la renueva cada 7 días y ocupa una de las 3 apps de la cuenta gratuita.")
        return out
    }

    /**
     * Enlace que hay que poner en Atajos para abrir [url] en AllThis: instalada directamente, el propio allthis://; dentro de
     * LiveContainer, el de lanzamiento (con el «Copy Launch URL» pegado, si lo hay; si no, con lo detectado) y, si no se sabe la
     * carpeta de la app, el de open-url (plan B: necesita AllThis abierta en LiveContainer).
     */
    fun shortcutLink(url: String, h: HostInfo, pastedLaunchUrl: String): String {
        IncomingLinks.parseLaunchUrl(pastedLaunchUrl)?.let { return IncomingLinks.viaLiveContainerLaunch(url, it.bundleName, it.containerFolder, it.scheme) }
        if (h.mode != InstallMode.LIVECONTAINER) return url
        val bundle = h.bundleName ?: return IncomingLinks.viaLiveContainer(url)
        return IncomingLinks.viaLiveContainerLaunch(url, bundle, h.containerFolder)
    }

    /** Qué enlace sale de [shortcutLink], dicho para la persona. */
    fun shortcutLinkKind(h: HostInfo, pastedLaunchUrl: String): String = when {
        IncomingLinks.parseLaunchUrl(pastedLaunchUrl) != null -> "Enlace de lanzamiento con el «Copy Launch URL» que pegaste."
        h.mode != InstallMode.LIVECONTAINER -> "Instalada directamente: el enlace allthis:// tal cual."
        h.bundleName != null -> "Enlace de lanzamiento de LiveContainer con la carpeta detectada" +
            (if (h.containerFolder == null) " (sin carpeta de datos: si tienes varios contenedores, pega el «Copy Launch URL»)." else ".")
        else -> "No se ha podido detectar la carpeta de AllThis: enlace open-url, que solo funciona con AllThis abierta en LiveContainer. Pega el «Copy Launch URL» para mejorarlo."
    }
}

/** Guarda el «Copy Launch URL» pegado (vacío = quitarlo). Devuelve el error para la persona, o null si se guardó. */
fun Store.setLcLaunchUrl(pasted: String): String? {
    val t = pasted.trim()
    if (t.isEmpty()) { update { it.copy(lcLaunchUrl = "") }; return null }
    val p = IncomingLinks.parseLaunchUrl(t)
        ?: return "Eso no es un enlace de lanzamiento de LiveContainer. En LiveContainer, mantén pulsada AllThis › «Add to Home Screen» › «Copy Launch URL» y pégalo aquí."
    // Se guarda sin open-url: solo hace falta saber qué app y qué contenedor abrir.
    val clean = "${p.scheme}://${LcLaunch.HOST}?bundle-name=${IncomingLinks.encodeValue(p.bundleName)}" +
        (p.containerFolder?.let { "&container-folder-name=" + IncomingLinks.encodeValue(it) } ?: "")
    update { it.copy(lcLaunchUrl = clean) }
    return null
}
