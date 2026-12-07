package com.allthis.core.devicetools

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Optimización REVERSIBLE (debloat) en modo plan.
 * - Solo se propone `pm disable-user --user 0 <pkg>` (se deshace con `pm enable <pkg>`). Nunca `pm uninstall` de
 *   sistema, nada de particiones, SELinux ni arranque.
 * - Solo puede desactivarse lo que el catálogo local marca como «candidato» Y no está en la lista de protegidos.
 * - Lo no catalogado es «desconocido» y NUNCA entra en un plan.
 */
enum class DebloatClass(val label: String, val description: String) {
    PROTECTED("Protegido", "Nunca se toca: el equipo lo necesita (lanzador, ajustes, teclado, red, permisos, DRM, actualizaciones…)"),
    ESSENTIAL("Imprescindible", "El catálogo lo marca como necesario"),
    CANDIDATE("Candidato a desactivar", "El catálogo dice que se puede desactivar y volver a activar"),
    UNKNOWN("Desconocido", "No está en el catálogo: no se ofrece desactivarlo"),
}

enum class Risk(val label: String) { LOW("Bajo"), MEDIUM("Medio"), HIGH("Alto") }

data class CatalogEntry(
    val pkg: String,
    val klass: DebloatClass,
    val name: String,
    val effect: String,
    val risk: Risk,
    val source: String,
    val date: String,
)

data class DebloatCatalog(val version: Int, val updated: String, val entries: Map<String, CatalogEntry>) {
    companion object {
        /**
         * Lee el JSON del catálogo. Una entrada mal formada (paquete no válido, clase o riesgo desconocidos, sin fuente)
         * se descarta: nunca se convierte en candidato por defecto.
         */
        fun parse(json: String): DebloatCatalog {
            val root = MiniJson.parse(json) as? Map<*, *> ?: throw MiniJson.ParseException("El catálogo no es un objeto")
            val version = (root["version"] as? Number)?.toInt() ?: throw MiniJson.ParseException("Falta la versión")
            val updated = root["updated"] as? String ?: ""
            val list = root["entries"] as? List<*> ?: emptyList<Any>()
            val entries = list.mapNotNull { e ->
                val m = e as? Map<*, *> ?: return@mapNotNull null
                val pkg = m["package"] as? String ?: return@mapNotNull null
                if (!PackageName.isValid(pkg)) return@mapNotNull null
                val klass = when (m["class"]) { "candidate" -> DebloatClass.CANDIDATE; "essential" -> DebloatClass.ESSENTIAL; else -> return@mapNotNull null }
                val risk = when (m["risk"]) { "low" -> Risk.LOW; "medium" -> Risk.MEDIUM; "high" -> Risk.HIGH; else -> return@mapNotNull null }
                val source = (m["source"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                CatalogEntry(pkg, klass, m["name"] as? String ?: pkg, m["effect"] as? String ?: "", risk, source, m["date"] as? String ?: updated)
            }.associateBy { it.pkg }
            return DebloatCatalog(version, updated, entries)
        }
    }
}

/** Paquetes que NUNCA se tocan, estén o no en el catálogo (gana siempre sobre «candidato»). */
object ProtectedPackages {
    private val EXACT = setOf(
        "android", "com.android.systemui", "com.android.settings", "com.android.tv.settings", "com.android.shell",
        "com.android.phone", "com.android.vending", "com.google.android.gms", "com.google.android.gsf",
        "com.android.packageinstaller", "com.google.android.packageinstaller",
        "com.android.permissioncontroller", "com.google.android.permissioncontroller",
        "com.android.externalstorage", "com.android.keychain", "com.android.certinstaller", "com.android.se",
        "com.android.location.fused", "com.android.server.telecom", "com.android.inputdevices",
        "com.google.android.tvlauncher", "com.google.android.apps.tv.launcherx", "com.google.android.leanbacklauncher",
        "com.google.android.tungsten.setupwraith", "com.google.android.tv.remote.service", "com.google.android.katniss",
        "com.android.webview", "com.google.android.webview", "com.android.dynsystem", "com.android.mtp",
        "com.android.documentsui", "com.google.android.documentsui", "com.android.media.tv.remoteprovider",
        "com.allthis.app",
    )
    private val PREFIXES = listOf(
        "com.android.providers.", "com.google.android.providers.", "com.android.networkstack", "com.google.android.networkstack",
        "com.android.bluetooth", "com.google.android.bluetooth", "com.android.wifi", "com.google.android.wifi",
        "com.android.permission", "com.google.android.permission", "com.google.android.gms.", "com.google.android.ext.",
        "com.android.inputmethod", "com.google.android.inputmethod", "com.google.android.leanback.ime",
        "com.android.tv.", "com.google.android.tv.", "com.droidlogic", "com.amlogic", "com.android.connectivity",
        "com.google.android.connectivity", "com.android.tethering", "com.google.android.tethering",
        "com.android.cellbroadcast", "com.google.android.cellbroadcast", "com.android.adservices", "com.google.android.adservices",
        "com.android.media", "com.google.android.media", "com.android.os.statsd", "com.google.android.os.statsd",
        "com.android.ondevicepersonalization", "com.google.android.ondevicepersonalization",
    )
    /** Palabras largas: basta con que aparezcan. */
    private val CONTAINS = listOf(
        "launcher", "systemui", "settings", "inputmethod", "keyboard", "bluetooth", "wifi", "network", "connectivity",
        "permission", "packageinstaller", "widevine", "playready", "update", "setupwizard", "setupwraith", "provision",
        "webview", "hdmi", "tvinput", "framework", "telephony", "remotecontrol", "keystore",
    )
    /** Palabras cortas: solo como segmento completo (así «phototable» no cuenta como «ota»). */
    private val SEGMENTS = setOf("ime", "ota", "drm", "gms", "gsf", "cec", "fota", "tv_input", "input", "remote", "rcu")

    fun reason(pkg: String): String? {
        val p = pkg.lowercase()
        if (p in EXACT) return "Componente básico del sistema"
        PREFIXES.firstOrNull { p.startsWith(it) }?.let { return "Parte del sistema (${it.trimEnd('.')})" }
        CONTAINS.firstOrNull { it in p }?.let { return "Relacionado con «$it»" }
        p.split('.').firstOrNull { it in SEGMENTS }?.let { return "Relacionado con «$it»" }
        return null
    }

    fun isProtected(pkg: String) = reason(pkg) != null
}

data class Classification(val pkg: String, val klass: DebloatClass, val entry: CatalogEntry?, val reason: String)

class DebloatClassifier(private val catalog: DebloatCatalog) {
    fun classify(pkg: String): Classification {
        // Primero los protegidos (incluye «android», que no tiene forma de paquete normal).
        ProtectedPackages.reason(pkg)?.let { return Classification(pkg, DebloatClass.PROTECTED, catalog.entries[pkg], it) }
        if (!PackageName.isValid(pkg)) return Classification(pkg, DebloatClass.UNKNOWN, null, "Nombre no válido")
        val e = catalog.entries[pkg] ?: return Classification(pkg, DebloatClass.UNKNOWN, null, "No está en el catálogo")
        return Classification(pkg, e.klass, e, e.effect)
    }
}

/** Origen aproximado de un paquete de sistema (solo para agrupar el inventario). */
enum class PackageOrigin(val label: String) { AOSP("Android"), GOOGLE("Google"), OEM("Fabricante u otros") }

fun originOf(pkg: String): PackageOrigin = when {
    pkg == "android" || pkg.startsWith("com.android.") -> PackageOrigin.AOSP
    pkg.startsWith("com.google.") -> PackageOrigin.GOOGLE
    else -> PackageOrigin.OEM
}

data class PlanStep(
    val pkg: String,
    val name: String,
    val effect: String,
    val risk: Risk,
    val source: String,
    /** Estado antes del cambio (true = activado). */
    val initiallyEnabled: Boolean,
    val command: ShellCommand,
    val revert: ShellCommand,
)

data class DebloatPlan(val steps: List<PlanStep>, val rejected: List<Pair<String, String>>)

object DebloatPlanner {
    /**
     * @param enabled estado actual de cada paquete de sistema (true = activado). Un paquete sin estado conocido no entra.
     */
    fun plan(selected: Collection<String>, classifier: DebloatClassifier, enabled: Map<String, Boolean>): DebloatPlan {
        val steps = mutableListOf<PlanStep>()
        val rejected = mutableListOf<Pair<String, String>>()
        for (pkg in selected.distinct()) {
            val c = classifier.classify(pkg)
            when {
                c.klass == DebloatClass.PROTECTED -> rejected += pkg to "Protegido: ${c.reason}"
                c.klass == DebloatClass.UNKNOWN -> rejected += pkg to "Desconocido: no se desactiva nada que no esté catalogado"
                c.klass == DebloatClass.ESSENTIAL -> rejected += pkg to "Imprescindible según el catálogo"
                enabled[pkg] == null -> rejected += pkg to "No está instalado en este equipo"
                enabled[pkg] == false -> rejected += pkg to "Ya está desactivado"
                else -> {
                    val e = c.entry!!
                    steps += PlanStep(pkg, e.name, e.effect, e.risk, e.source, true, AdbCommands.disableUser(pkg), AdbCommands.enable(pkg))
                }
            }
        }
        return DebloatPlan(steps, rejected)
    }
}

enum class DebloatAction { DISABLE, ENABLE }

data class HistoryEntry(val time: Long, val pkg: String, val action: DebloatAction, val ok: Boolean, val note: String = "")

/** Historial por equipo (un archivo por equipo). Solo paquetes y resultados: nada de IP ni salidas. */
object HistoryCodec {
    fun encode(e: HistoryEntry) = listOf(e.time, e.pkg, e.action.name, if (e.ok) "OK" else "ERROR", DeviceCodec.clean(e.note)).joinToString("\t")
    fun decode(text: String): List<HistoryEntry> = text.lineSequence().mapNotNull { l ->
        val f = l.split('\t')
        if (f.size < 4) return@mapNotNull null
        val t = f[0].toLongOrNull() ?: return@mapNotNull null
        if (!PackageName.isValid(f[1])) return@mapNotNull null
        val a = runCatching { DebloatAction.valueOf(f[2]) }.getOrNull() ?: return@mapNotNull null
        HistoryEntry(t, f[1], a, f[3] == "OK", f.getOrElse(4) { "" })
    }.toList()

    /** Paquetes que AllThis desactivó y siguen sin reactivar (lo que «Restaurar» puede deshacer), del más reciente al más antiguo. */
    fun pendingRestore(entries: List<HistoryEntry>): List<String> {
        val last = LinkedHashMap<String, DebloatAction>()
        entries.filter { it.ok }.sortedBy { it.time }.forEach { last.remove(it.pkg); last[it.pkg] = it.action }
        return last.filterValues { it == DebloatAction.DISABLE }.keys.reversed()
    }
}

data class RunReport(val entries: List<HistoryEntry>, val error: String?) {
    val done: Int get() = entries.count { it.ok }
}

/**
 * Ejecuta un plan o una restauración paso a paso: tras cada cambio VERIFICA el estado con `pm list packages -d|-e`
 * y se detiene en el primer error (los pasos siguientes no se ejecutan).
 */
class DebloatRunner(private val adb: AdbExecutor, private val clock: () -> Long = System::currentTimeMillis) {

    suspend fun apply(plan: DebloatPlan): RunReport = run(plan.steps.map { it.pkg }, DebloatAction.DISABLE)

    suspend fun restore(packages: List<String>): RunReport = run(packages, DebloatAction.ENABLE)

    private suspend fun run(packages: List<String>, action: DebloatAction): RunReport {
        val out = mutableListOf<HistoryEntry>()
        for (pkg in packages) {
            currentCoroutineContext().ensureActive()
            if (!PackageName.isValid(pkg) || (action == DebloatAction.DISABLE && ProtectedPackages.isProtected(pkg))) {
                out += HistoryEntry(clock(), pkg.take(80).filter { it.isLetterOrDigit() || it == '.' || it == '_' }.ifEmpty { "x.x" }, action, false, "Rechazado")
                return RunReport(out, "Paquete rechazado por seguridad")
            }
            val error = try {
                val r = adb.shell(if (action == DebloatAction.DISABLE) AdbCommands.disableUser(pkg) else AdbCommands.enable(pkg))
                if (!r.ok) "El equipo rechazó el cambio"
                else {
                    val check = adb.shell(if (action == DebloatAction.DISABLE) AdbCommands.disabledFilter(pkg) else AdbCommands.enabledFilter(pkg))
                    if (check.exitCode == 0 && Parsers.containsPackage(check.output, pkg)) null else "El estado no cambió al comprobarlo"
                }
            } catch (e: AdbUnavailableException) {
                "Conexión perdida"
            }
            out += HistoryEntry(clock(), pkg, action, error == null, error ?: "")
            if (error != null) return RunReport(out, "$pkg: $error. Se ha parado aquí; lo anterior queda en el historial.")
        }
        return RunReport(out, null)
    }
}
