package com.allthis.core.cyberlab

/** Datos estáticos de una app (instalada o APK). Los rellena la pantalla con PackageManager. */
data class AppFacts(
    val packageName: String,
    val label: String,
    val versionName: String?,
    val versionCode: Long,
    val minSdk: Int?,
    val targetSdk: Int,
    val permissions: List<String>,
    /** SHA-256 de cada certificado de firma (hex con «:»). */
    val signers: List<String>,
    val debuggable: Boolean,
    val installer: String?,
    val exported: List<String>,
    val system: Boolean,
    val installed: Boolean,
) {
    override fun toString() = "AppFacts($packageName, perms=${permissions.size})"
}

object ApkSignals {
    /** Permisos peligrosos (protección «dangerous») y otros sensibles que conviene resaltar. */
    val dangerous: Map<String, String> = mapOf(
        "android.permission.READ_CONTACTS" to "Leer contactos", "android.permission.WRITE_CONTACTS" to "Modificar contactos",
        "android.permission.GET_ACCOUNTS" to "Ver cuentas", "android.permission.READ_CALENDAR" to "Leer calendario",
        "android.permission.WRITE_CALENDAR" to "Modificar calendario", "android.permission.CAMERA" to "Cámara",
        "android.permission.RECORD_AUDIO" to "Micrófono", "android.permission.ACCESS_FINE_LOCATION" to "Ubicación precisa",
        "android.permission.ACCESS_COARSE_LOCATION" to "Ubicación aproximada", "android.permission.ACCESS_BACKGROUND_LOCATION" to "Ubicación en segundo plano",
        "android.permission.READ_PHONE_STATE" to "Estado e identidad del teléfono", "android.permission.READ_PHONE_NUMBERS" to "Números de teléfono",
        "android.permission.CALL_PHONE" to "Hacer llamadas", "android.permission.READ_CALL_LOG" to "Leer registro de llamadas",
        "android.permission.WRITE_CALL_LOG" to "Modificar registro de llamadas", "android.permission.PROCESS_OUTGOING_CALLS" to "Ver llamadas salientes",
        "android.permission.ANSWER_PHONE_CALLS" to "Contestar llamadas", "android.permission.SEND_SMS" to "Enviar SMS",
        "android.permission.RECEIVE_SMS" to "Recibir SMS", "android.permission.READ_SMS" to "Leer SMS", "android.permission.RECEIVE_MMS" to "Recibir MMS",
        "android.permission.BODY_SENSORS" to "Sensores corporales", "android.permission.ACTIVITY_RECOGNITION" to "Actividad física",
        "android.permission.READ_EXTERNAL_STORAGE" to "Leer almacenamiento", "android.permission.WRITE_EXTERNAL_STORAGE" to "Escribir almacenamiento",
        "android.permission.READ_MEDIA_IMAGES" to "Fotos", "android.permission.READ_MEDIA_VIDEO" to "Vídeos", "android.permission.READ_MEDIA_AUDIO" to "Audio",
        "android.permission.POST_NOTIFICATIONS" to "Notificaciones", "android.permission.NEARBY_WIFI_DEVICES" to "Dispositivos Wi-Fi cercanos",
        "android.permission.BLUETOOTH_SCAN" to "Buscar Bluetooth", "android.permission.BLUETOOTH_CONNECT" to "Conectar Bluetooth",
        "android.permission.UWB_RANGING" to "Banda ultraancha",
    )

    /** Accesos especiales que el usuario concede en Ajustes y que dan mucho poder. */
    val special: Map<String, String> = mapOf(
        "android.permission.SYSTEM_ALERT_WINDOW" to "Mostrar encima de otras apps",
        "android.permission.BIND_ACCESSIBILITY_SERVICE" to "Servicio de accesibilidad (puede leer y pulsar la pantalla)",
        "android.permission.BIND_DEVICE_ADMIN" to "Administrador del dispositivo",
        "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE" to "Leer todas las notificaciones",
        "android.permission.REQUEST_INSTALL_PACKAGES" to "Instalar otras apps",
        "android.permission.MANAGE_EXTERNAL_STORAGE" to "Acceso a todos los archivos",
        "android.permission.QUERY_ALL_PACKAGES" to "Ver todas las apps instaladas",
        "android.permission.PACKAGE_USAGE_STATS" to "Acceso de uso",
        "android.permission.BIND_VPN_SERVICE" to "VPN (ve el tráfico)",
        "android.permission.READ_LOGS" to "Leer registros del sistema",
        "android.permission.WRITE_SETTINGS" to "Modificar ajustes del sistema",
    )

    private val knownStores = mapOf(
        "com.android.vending" to "Google Play", "com.google.android.packageinstaller" to "Instalador de paquetes (manual)",
        "com.android.packageinstaller" to "Instalador de paquetes (manual)", "com.xiaomi.market" to "GetApps (Xiaomi)",
        "com.huawei.appmarket" to "AppGallery", "com.sec.android.app.samsungapps" to "Galaxy Store", "org.fdroid.fdroid" to "F-Droid",
        "com.amazon.venezia" to "Amazon Appstore", "com.aurora.store" to "Aurora Store",
    )

    fun installerLabel(pkg: String?): String = when {
        pkg.isNullOrBlank() -> "Desconocido (instalada a mano, por ADB o de sistema)"
        else -> knownStores[pkg] ?: pkg
    }

    /** Señales (no diagnóstico): cosas que conviene mirar, nunca un veredicto de «malware». */
    fun signals(a: AppFacts): List<Finding> {
        val out = ArrayList<Finding>()
        if (a.debuggable) out += Finding("Compilada como depurable", "Una app publicada no debería serlo: permite inspeccionarla con herramientas de desarrollo.", Severity.MEDIUM, true, "Si no es tuya ni de pruebas, desconfía de su origen.")
        val sp = a.permissions.filter { it in special }
        sp.forEach { out += Finding("Pide «${special.getValue(it)}»", it, Severity.MEDIUM, true, "Concédelo solo si sabes por qué lo necesita.") }
        val dp = a.permissions.filter { it in dangerous }
        if (dp.isNotEmpty()) out += Finding("${dp.size} permisos sensibles declarados", dp.joinToString { dangerous.getValue(it) }, if (dp.size >= 8) Severity.MEDIUM else Severity.LOW, true, "Declarados no significa concedidos: revisa en Ajustes › Apps cuáles tiene activos.")
        if (dp.any { "SMS" in it } && dp.any { "CALL_LOG" in it || "CONTACTS" in it }) out += Finding("SMS junto a contactos o llamadas", "Combinación habitual en apps de mensajería, pero también en apps abusivas.", Severity.MEDIUM, false)
        if (a.targetSdk in 1..28) out += Finding("Hecha para Android antiguo (targetSdk ${a.targetSdk})", "Evita protecciones de privacidad modernas.", Severity.LOW, true)
        if (a.installed && !a.system && (a.installer.isNullOrBlank() || a.installer!!.contains("packageinstaller"))) out += Finding("Instalada fuera de una tienda", installerLabel(a.installer), Severity.LOW, false, "Asegúrate de que el APK venía de una fuente de confianza.")
        if (a.exported.size >= 10) out += Finding("${a.exported.size} componentes exportados", "Otras apps pueden abrirlos. No es un fallo por sí mismo.", Severity.INFO, true)
        if (a.signers.isEmpty()) out += Finding("Sin firma legible", "No se pudo leer el certificado de firma.", Severity.MEDIUM, true)
        if (out.isEmpty()) out += Finding("Sin señales destacables", "Esto no garantiza que la app sea segura.", Severity.INFO, true)
        return out
    }

    enum class SignatureCompare(val label: String) {
        SAME("Misma firma que la app instalada: viene del mismo desarrollador."),
        DIFFERENT("Firma DISTINTA a la app instalada: no es del mismo desarrollador (o es una versión modificada). No la instales encima."),
        NOT_INSTALLED("Esa app no está instalada (o no es visible para AllThis)."),
        UNKNOWN("No se pudo leer alguna de las firmas."),
    }

    fun compareSigners(apk: List<String>, installed: List<String>?): SignatureCompare = when {
        installed == null -> SignatureCompare.NOT_INSTALLED
        apk.isEmpty() || installed.isEmpty() -> SignatureCompare.UNKNOWN
        apk.map { it.uppercase() }.toSet() == installed.map { it.uppercase() }.toSet() -> SignatureCompare.SAME
        else -> SignatureCompare.DIFFERENT
    }
}
