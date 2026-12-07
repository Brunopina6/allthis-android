package com.allthis.core.devicetools

/**
 * Un comando de shell YA validado. Su constructor es `internal`: fuera de core-devicetools (la UI, el ViewModel)
 * es imposible crear uno con texto libre; solo se obtienen de [AdbCommands] y [DiagCommand]. Cada argumento se
 * entrecomilla para `/system/bin/sh`, así que ni `;`, ni `|`, ni `$()` ni comillas pueden encadenar otra orden.
 */
class ShellCommand internal constructor(
    /** Nombre de la operación (para registros: nunca lleva argumentos del usuario). */
    val operation: String,
    val argv: List<String>,
) {
    /** Texto exacto que se envía al TV (el que se enseña en el plan). */
    val text: String get() = argv.joinToString(" ") { ShellQuote.quote(it) }
    override fun toString(): String = text
    override fun equals(other: Any?) = other is ShellCommand && other.argv == argv
    override fun hashCode() = argv.hashCode()
}

/** Comillas de shell POSIX: lo que no es claramente inocuo va entre comillas simples (y `'` como `'\''`). */
object ShellQuote {
    private val SAFE = Regex("^[A-Za-z0-9_@%+=:,./-]+$")
    fun quote(arg: String): String = if (arg.isNotEmpty() && SAFE.matches(arg)) arg else "'" + arg.replace("'", "'\\''") + "'"
}

/** Nombre de paquete Android: segmentos que empiezan por letra, separados por punto, al menos dos. */
object PackageName {
    private val RE = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
    fun isValid(name: String): Boolean = name.length in 3..255 && RE.matches(name)
    fun require(name: String): String = name.also { require(isValid(it)) { "Nombre de paquete no válido" } }
}

/** Teclas del mando (KeyEvent de Android). Solo estas: no se acepta un código arbitrario. */
enum class TvKey(val label: String, val code: Int) {
    UP("Arriba", 19), DOWN("Abajo", 20), LEFT("Izquierda", 21), RIGHT("Derecha", 22), OK("OK", 23),
    HOME("Inicio", 3), BACK("Atrás", 4), MENU("Menú", 82), PLAY_PAUSE("Reproducir/pausa", 85),
    VOLUME_UP("Volumen +", 24), VOLUME_DOWN("Volumen −", 25), MUTE("Silencio", 164),
}

enum class PackageScope(val flag: String?, val label: String) {
    USER("-3", "De usuario"), SYSTEM("-s", "De sistema"), ALL(null, "Todas"),
}

/** Por qué no se puede enviar un texto al teclado del TV. null = se puede. */
object TextInput {
    const val MAX = 200
    fun problem(text: String): String? = when {
        text.isEmpty() -> "Escribe algo"
        text.length > MAX -> "Máximo $MAX caracteres"
        text.any { it.code !in 0x20..0x7E } -> "El teclado del TV por ADB solo admite letras sin tilde, números y signos básicos (sin ñ ni emojis)"
        '%' in text -> "El signo % no se puede enviar (Android lo usa para los espacios)"
        else -> null
    }
}

/** Nombre seguro para un archivo enviado a /sdcard/Download del TV. */
object RemotePath {
    const val DOWNLOAD_DIR = "/sdcard/Download"
    fun downloadTarget(fileName: String): String {
        val cleaned = fileName.substringAfterLast('/').substringAfterLast('\\')
            .map { if (it.isLetterOrDigit() && it.code < 128 || it == '.' || it == '-' || it == '_') it else '_' }
            .joinToString("").trimStart('.', '-').take(100)
        val name = if (cleaned.isBlank() || cleaned.all { it == '_' || it == '.' }) "archivo" else cleaned
        return "$DOWNLOAD_DIR/$name"
    }
}

/**
 * La lista blanca de operaciones. TODO lo que se ejecuta en el TV sale de aquí, con argumentos validados.
 * No existe ninguna función que acepte un comando libre.
 */
object AdbCommands {
    private fun cmd(op: String, vararg argv: String) = ShellCommand(op, argv.toList())
    private fun pkg(name: String) = PackageName.require(name)

    // Información y estado
    fun getprop() = cmd("getprop", "getprop")
    fun echoOk() = cmd("echo", "echo", "ok")

    // Mando
    fun keyEvent(key: TvKey) = cmd("keyevent", "input", "keyevent", key.code.toString())
    fun inputText(text: String): ShellCommand {
        TextInput.problem(text)?.let { throw IllegalArgumentException(it) }
        return cmd("input-text", "input", "text", text.replace(" ", "%s"))
    }

    // Aplicaciones
    fun listPackages(scope: PackageScope, withVersions: Boolean = true): ShellCommand =
        ShellCommand("pm-list", listOfNotNull("pm", "list", "packages", scope.flag, if (withVersions) "--show-versioncode" else null))
    /** `pm list packages -d|-e <pkg>`: para comprobar el estado de UN paquete tras desactivarlo o activarlo. */
    fun disabledFilter(name: String) = cmd("pm-list-disabled", "pm", "list", "packages", "-d", pkg(name))
    fun enabledFilter(name: String) = cmd("pm-list-enabled", "pm", "list", "packages", "-e", pkg(name))
    fun dumpsysPackage(name: String) = cmd("dumpsys-package", "dumpsys", "package", pkg(name))
    fun diskStats() = cmd("dumpsys-diskstats", "dumpsys", "diskstats")
    /** Abre la app con su lanzador de TV (LEANBACK) o, si no tiene, el normal. */
    fun launch(name: String, leanback: Boolean) = cmd(
        "launch", "monkey", "-p", pkg(name), "-c",
        if (leanback) "android.intent.category.LEANBACK_LAUNCHER" else "android.intent.category.LAUNCHER", "1",
    )
    fun forceStop(name: String) = cmd("force-stop", "am", "force-stop", pkg(name))
    /** Solo apps de usuario: quien llama debe comprobarlo con [UserAppGuard] (aquí se valida el nombre). */
    fun uninstallUserApp(name: String) = cmd("uninstall", "pm", "uninstall", pkg(name))

    // Optimización reversible
    fun disableUser(name: String) = cmd("disable-user", "pm", "disable-user", "--user", "0", pkg(name))
    fun enable(name: String) = cmd("enable", "pm", "enable", pkg(name))

    // Equipo
    fun reboot() = cmd("reboot", "reboot")
    /** Se ejecuta por `exec:` (salida binaria), no por el shell. */
    fun screencap() = cmd("screencap", "screencap", "-p")

    // Monitorización (solo lectura)
    fun memInfo() = cmd("meminfo", "cat", "/proc/meminfo")
    fun cpuStat() = cmd("cpu-stat", "cat", "/proc/stat")
    fun storage() = cmd("df", "df", "-k", "/data")
    fun thermalService() = cmd("thermal", "dumpsys", "thermalservice")
    fun thermalZone0() = cmd("thermal-zone", "cat", "/sys/class/thermal/thermal_zone0/temp")
    fun uptime() = cmd("uptime", "uptime")
}

/** Consola de diagnóstico: SOLO estas órdenes de lectura. No hay shell libre. */
enum class DiagCommand(val label: String, val argv: List<String>) {
    GETPROP("Propiedades (getprop)", listOf("getprop")),
    UPTIME("Tiempo encendido (uptime)", listOf("uptime")),
    DF("Almacenamiento (df -h)", listOf("df", "-h")),
    PM_USER("Apps de usuario (pm list packages -3)", listOf("pm", "list", "packages", "-3")),
    PM_SYSTEM("Apps de sistema (pm list packages -s)", listOf("pm", "list", "packages", "-s")),
    PM_DISABLED("Apps desactivadas (pm list packages -d)", listOf("pm", "list", "packages", "-d")),
    BATTERY("Energía (dumpsys battery)", listOf("dumpsys", "battery")),
    MEMINFO("Memoria (dumpsys meminfo)", listOf("dumpsys", "meminfo")),
    CPUINFO("Procesador (dumpsys cpuinfo)", listOf("dumpsys", "cpuinfo")),
    THERMAL("Temperatura (dumpsys thermalservice)", listOf("dumpsys", "thermalservice")),
    DISPLAY("Pantalla (dumpsys display)", listOf("dumpsys", "display")),
    HDMI("HDMI-CEC (dumpsys hdmi_control)", listOf("dumpsys", "hdmi_control")),
    ;

    val command: ShellCommand get() = ShellCommand("diag-" + name.lowercase(), argv)
}

/** Solo se desinstala lo que el TV lista como app de usuario (`pm list packages -3`). */
object UserAppGuard {
    fun canUninstall(name: String, userPackages: Set<String>): Boolean = PackageName.isValid(name) && name in userPackages
}
