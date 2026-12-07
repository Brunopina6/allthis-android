package com.allthis.feature.devicetools

import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.data.AllThisData
import com.allthis.core.devicetools.AdbCommands
import com.allthis.core.devicetools.AdbUnavailableException
import com.allthis.core.devicetools.Classification
import com.allthis.core.devicetools.DebloatCatalog
import com.allthis.core.devicetools.DebloatClass
import com.allthis.core.devicetools.DebloatClassifier
import com.allthis.core.devicetools.DebloatPlan
import com.allthis.core.devicetools.DebloatPlanner
import com.allthis.core.devicetools.DebloatRunner
import com.allthis.core.devicetools.DeviceCodec
import com.allthis.core.devicetools.DeviceInfo
import com.allthis.core.devicetools.DiagCommand
import com.allthis.core.devicetools.DiskUsage
import com.allthis.core.devicetools.HistoryCodec
import com.allthis.core.devicetools.HistoryEntry
import com.allthis.core.devicetools.LanAddress
import com.allthis.core.devicetools.MemInfo
import com.allthis.core.devicetools.PackageName
import com.allthis.core.devicetools.PackageOrigin
import com.allthis.core.devicetools.PackageScope
import com.allthis.core.devicetools.Parsers
import com.allthis.core.devicetools.RemotePath
import com.allthis.core.devicetools.SavedDevice
import com.allthis.core.devicetools.ScreenCheck
import com.allthis.core.devicetools.TextInput
import com.allthis.core.devicetools.TvKey
import com.allthis.core.devicetools.UserAppGuard
import com.allthis.core.devicetools.originOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.source
import java.io.File
import java.security.MessageDigest
import java.util.UUID

enum class DevTab(val label: String) {
    REMOTE("Mando"), APPS("Apps"), FILES("Archivos"), SCREEN("Captura"), OPTIMIZE("Optimizar"), MONITOR("Monitor"), CONSOLE("Consola"),
}

enum class LinkState(val label: String) { DISCONNECTED("Desconectado"), CONNECTING("Esperando autorización"), CONNECTED("Conectado"), ERROR("Sin conexión") }

enum class AppSort(val label: String) { NAME("Nombre"), SIZE("Tamaño") }

data class AppRow(val pkg: String, val versionCode: Long?, val sizeBytes: Long?, val user: Boolean)

data class InvRow(val pkg: String, val origin: PackageOrigin, val enabled: Boolean, val c: Classification)

data class ApkPreview(
    val file: File, val pkg: String, val versionName: String?, val versionCode: Long, val sizeBytes: Long,
    val certSha256: String?, val minSdk: Int?,
)

data class Transfer(val name: String, val total: Long?, val sent: Long, val done: Boolean = false, val error: String? = null)

class Screenshot(val png: ByteArray, val bitmap: Bitmap?, val black: Boolean, val at: Long)

data class MonitorSnapshot(val cpuPercent: Int?, val mem: MemInfo?, val disk: DiskUsage?, val tempC: Float?, val uptime: String?, val at: Long)

/** Acciones que piden confirmación expresa antes de ejecutarse. */
sealed interface Confirm {
    data class ForceStop(val pkg: String) : Confirm
    data class Uninstall(val pkg: String) : Confirm
    data class Install(val apk: ApkPreview) : Confirm
    data object Reboot : Confirm
    data class ApplyPlan(val plan: DebloatPlan) : Confirm
    data class Restore(val packages: List<String>) : Confirm
    data class Forget(val device: SavedDevice) : Confirm
}

data class DevState(
    val devices: List<SavedDevice> = emptyList(),
    val discovering: Boolean = false,
    val discovered: List<Discovered> = emptyList(),
    val nsdAvailable: Boolean = true,
    val activeId: String? = null,
    val link: LinkState = LinkState.DISCONNECTED,
    val linkMessage: String? = null,
    val fingerprint: String? = null,
    val info: DeviceInfo? = null,
    val tab: DevTab = DevTab.REMOTE,
    val busy: String? = null,
    val message: String? = null,
    val confirm: Confirm? = null,
    // Apps
    val appScope: PackageScope = PackageScope.USER,
    val apps: List<AppRow>? = null,
    val userPackages: Set<String> = emptySet(),
    val appQuery: String = "",
    val appSort: AppSort = AppSort.NAME,
    // Archivos
    val transfer: Transfer? = null,
    // Captura
    val screenshot: Screenshot? = null,
    // Optimización
    val catalogVersion: Int? = null,
    val catalogDate: String? = null,
    val inventory: List<InvRow>? = null,
    val selected: Set<String> = emptySet(),
    val plan: DebloatPlan? = null,
    val history: List<HistoryEntry> = emptyList(),
    // Monitor y consola
    val monitor: MonitorSnapshot? = null,
    val console: Pair<DiagCommand, String>? = null,
) {
    val active: SavedDevice? get() = devices.firstOrNull { it.id == activeId }
    val connected: Boolean get() = link == LinkState.CONNECTED
    val pendingRestore: List<String> get() = HistoryCodec.pendingRestore(history)
    val visibleApps: List<AppRow> get() = apps.orEmpty()
        .filter { appQuery.isBlank() || it.pkg.contains(appQuery.trim(), ignoreCase = true) }
        .let { l -> if (appSort == AppSort.SIZE) l.sortedByDescending { it.sizeBytes ?: -1 } else l.sortedBy { it.pkg } }
}

/**
 * Device Tools: administra por ADB un TV o TV Box de la red local tras la autorización en su pantalla.
 * Todas las operaciones ADB van en Dispatchers.IO (dentro de [AdbSession]) con tiempo límite y se pueden cancelar.
 * Los registros de diagnóstico solo llevan el nombre de la operación y la IP enmascarada: nunca claves ni salidas.
 */
class DeviceToolsViewModel(app: Application) : AndroidViewModel(app) {
    private val context get() = getApplication<Application>()
    private val store = DeviceStore(app)
    private val keys = DeviceKeys(app)
    private val discovery = LanDiscovery(app)
    private val _state = MutableStateFlow(DevState(nsdAvailable = discovery.available))
    val state: StateFlow<DevState> = _state.asStateFlow()
    private var session: AdbSession? = null
    private var job: Job? = null
    private var transferJob: Job? = null
    @Volatile private var transferCancelled = false
    private val catalog: DebloatCatalog? by lazy {
        runCatching { context.assets.open("devicetools/debloat_catalog.json").use { DebloatCatalog.parse(it.readBytes().toString(Charsets.UTF_8)) } }.getOrNull()
    }

    init {
        viewModelScope.launch(Dispatchers.IO) { _state.update { it.copy(devices = store.load()) } }
        viewModelScope.launch { discovery.found.collect { f -> _state.update { it.copy(discovered = f) } } }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }
    fun dismissConfirm() {
        (_state.value.confirm as? Confirm.Install)?.apk?.file?.delete()
        _state.update { it.copy(confirm = null) }
    }
    fun setTab(t: DevTab) {
        _state.update { it.copy(tab = t) }
        when (t) {
            DevTab.APPS -> if (_state.value.apps == null) loadApps()
            DevTab.OPTIMIZE -> if (_state.value.inventory == null) loadInventory()
            DevTab.MONITOR -> if (_state.value.monitor == null) refreshMonitor()
            else -> Unit
        }
    }

    // ---------- Equipos ----------
    fun toggleDiscovery() {
        if (_state.value.discovering) { discovery.stop(); _state.update { it.copy(discovering = false) }; return }
        discovery.start()
        _state.update { it.copy(discovering = true) }
        viewModelScope.launch { delay(20_000); if (_state.value.discovering) { discovery.stop(); _state.update { it.copy(discovering = false) } } }
    }

    /** @return mensaje de error o null si se añadió. */
    fun addDevice(alias: String, address: String): String? {
        val ep = when (val r = LanAddress.parse(address)) {
            is LanAddress.Result.Error -> return r.reason
            is LanAddress.Result.Ok -> r.endpoint
        }
        val s = _state.value
        if (s.devices.any { it.host == ep.host && it.port == ep.port }) return "Ese equipo ya está guardado"
        val d = SavedDevice(UUID.randomUUID().toString().replace("-", "").take(16), DeviceCodec.clean(alias).ifBlank { "TV" }, ep.host, ep.port)
        saveDevices(s.devices + d)
        log("Equipo añadido (${ep.masked})")
        return null
    }

    fun rename(id: String, alias: String) = saveDevices(_state.value.devices.map { if (it.id == id) it.copy(alias = DeviceCodec.clean(alias).ifBlank { it.alias }) else it })

    private fun saveDevices(list: List<SavedDevice>) {
        _state.update { it.copy(devices = list) }
        viewModelScope.launch(Dispatchers.IO) { runCatching { store.save(list) } }
    }

    fun askForget(d: SavedDevice) = _state.update { it.copy(confirm = Confirm.Forget(d)) }

    private fun forget(d: SavedDevice) {
        if (_state.value.activeId == d.id) disconnect()
        keys.forget(d.id)
        saveDevices(_state.value.devices.filterNot { it.id == d.id })
        log("Equipo olvidado: clave borrada")
        say("Equipo olvidado y su clave borrada del móvil. En el TV puedes revocar también el permiso: Opciones de desarrollador › Revocar autorizaciones de depuración.")
    }

    fun connect(d: SavedDevice) {
        val ep = d.endpoint ?: return say("La dirección guardada no es válida")
        disconnect()
        job = viewModelScope.launch {
            _state.update {
                it.copy(activeId = d.id, link = LinkState.CONNECTING, linkMessage = null, info = null, apps = null, inventory = null,
                    plan = null, selected = emptySet(), monitor = null, console = null, screenshot = null, transfer = null, tab = DevTab.REMOTE)
            }
            try {
                val (pair, fp) = withContext(Dispatchers.IO) { keys.keyPair(d.id) to keys.fingerprint(d.id) }
                _state.update { it.copy(fingerprint = fp) }
                val s = AdbSession(ep, pair)
                session = s
                log("Conectando con ${ep.masked}")
                s.handshake()
                val props = Parsers.getprop(s.shell(AdbCommands.getprop()).output)
                val info = DeviceInfo.fromProps(props)
                val history = withContext(Dispatchers.IO) { store.history(d.id) }
                val updated = d.copy(manufacturer = info.manufacturer, model = info.model, androidVersion = info.androidVersion,
                    lastConnected = System.currentTimeMillis(), authorized = true)
                saveDevices(_state.value.devices.map { if (it.id == d.id) updated else it })
                _state.update { it.copy(link = LinkState.CONNECTED, info = info, history = history) }
                log("Conectado (${ep.masked}, Android ${info.androidVersion ?: "?"})")
            } catch (e: AdbUnavailableException) {
                session?.close(); session = null
                _state.update { it.copy(link = LinkState.ERROR, linkMessage = e.message) }
                log("Conexión fallida (${ep.masked})")
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                session?.close(); session = null
                _state.update { it.copy(link = LinkState.ERROR, linkMessage = "No se pudo conectar") }
            }
        }
    }

    fun reconnect() { _state.value.active?.let(::connect) }

    fun disconnect() {
        job?.cancel(); transferJob?.cancel()
        session?.close(); session = null
        _state.update { it.copy(link = LinkState.DISCONNECTED, activeId = null, busy = null, linkMessage = null) }
    }

    /** Ejecuta algo con la sesión; si la conexión cae, lo dice y ofrece reconectar. */
    private fun withAdb(busy: String?, block: suspend (AdbSession) -> Unit) {
        val s = session ?: return say("Conecta primero un equipo")
        if (job?.isActive == true) return say("Espera a que termine la operación en curso")
        job = viewModelScope.launch {
            _state.update { it.copy(busy = busy) }
            try { block(s) }
            catch (e: AdbUnavailableException) { _state.update { it.copy(link = LinkState.ERROR, linkMessage = e.message) } }
            catch (e: IllegalArgumentException) { say(e.message ?: "Dato no válido") }
            finally { _state.update { it.copy(busy = null) } }
        }
    }

    fun cancelBusy() {
        job?.cancel()
        _state.update { it.copy(busy = null) }
        say("Cancelado")
    }

    // ---------- Mando ----------
    fun key(k: TvKey) = withAdb(null) { s -> s.shell(AdbCommands.keyEvent(k)) }

    /** @return el problema del texto o null si se envió. */
    fun sendText(text: String): String? {
        TextInput.problem(text)?.let { return it }
        withAdb("Enviando texto") { s -> s.shell(AdbCommands.inputText(text)) }
        return null
    }

    // ---------- Aplicaciones ----------
    fun setAppScope(scope: PackageScope) { _state.update { it.copy(appScope = scope, apps = null) }; loadApps() }
    fun setAppQuery(q: String) = _state.update { it.copy(appQuery = q.take(60)) }
    fun setAppSort(s: AppSort) = _state.update { it.copy(appSort = s) }

    fun loadApps() = withAdb("Leyendo aplicaciones") { s ->
        val scope = _state.value.appScope
        suspend fun list(sc: PackageScope) = s.shell(AdbCommands.listPackages(sc)).let { r ->
            if (r.ok) r else s.shell(AdbCommands.listPackages(sc, withVersions = false)) // Android antiguo sin --show-versioncode
        }.let { Parsers.packages(it.output) }
        val user = list(PackageScope.USER)
        val listed = if (scope == PackageScope.USER) user else list(scope)
        val sizes = Parsers.diskStats(s.shell(AdbCommands.diskStats()).output)
        val userSet = user.map { it.name }.toSet()
        _state.update { st ->
            st.copy(userPackages = userSet, apps = listed.map { AppRow(it.name, it.versionCode, sizes[it.name]?.total, it.name in userSet) })
        }
    }

    fun openApp(pkg: String) = withAdb("Abriendo") { s ->
        val r = s.shell(AdbCommands.launch(pkg, leanback = true))
        if (!r.ok || r.output.contains("No activities found")) {
            val r2 = s.shell(AdbCommands.launch(pkg, leanback = false))
            if (!r2.ok || r2.output.contains("No activities found")) say("Esa app no tiene pantalla de inicio que abrir")
        }
        log("Abrir app")
    }

    fun askForceStop(pkg: String) { if (PackageName.isValid(pkg)) _state.update { it.copy(confirm = Confirm.ForceStop(pkg)) } }
    fun askUninstall(pkg: String) {
        if (!UserAppGuard.canUninstall(pkg, _state.value.userPackages)) return say("Solo se pueden desinstalar apps de usuario")
        _state.update { it.copy(confirm = Confirm.Uninstall(pkg)) }
    }

    /** Copia el APK elegido a la caché y lee en el MÓVIL su paquete, versión y firma antes de pedir confirmación. */
    fun prepareInstall(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        _state.update { it.copy(busy = "Leyendo el APK") }
        try {
            val dir = File(context.cacheDir, "devicetools").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val f = File(dir, "pendiente.apk")
            context.contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } } ?: return@launch say("No se pudo leer el archivo")
            val preview = readApk(f)
            if (preview == null) { f.delete(); say("No es un APK válido") }
            else _state.update { it.copy(confirm = Confirm.Install(preview)) }
        } catch (e: Exception) {
            say("No se pudo leer el archivo")
        } finally { _state.update { it.copy(busy = null) } }
    }

    @Suppress("DEPRECATION")
    private fun readApk(f: File): ApkPreview? {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val info = pm.getPackageArchiveInfo(f.absolutePath, flags) ?: return null
        if (!PackageName.isValid(info.packageName)) return null
        val sigs = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.let { si -> if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory } else info.signatures
        val cert = sigs?.firstOrNull()?.toByteArray()?.let { b -> MessageDigest.getInstance("SHA-256").digest(b).joinToString(":") { "%02X".format(it) } }
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        val minSdk = if (Build.VERSION.SDK_INT >= 24) info.applicationInfo?.minSdkVersion else null
        return ApkPreview(f, info.packageName, info.versionName, code, f.length(), cert, minSdk)
    }

    // ---------- Archivos ----------
    fun sendFile(uri: Uri) {
        val s = session ?: return say("Conecta primero un equipo")
        if (transferJob?.isActive == true) return say("Ya hay un envío en curso")
        val (name, size) = nameAndSize(uri)
        val target = RemotePath.downloadTarget(name)
        transferCancelled = false
        transferJob = viewModelScope.launch {
            _state.update { it.copy(transfer = Transfer(target.substringAfterLast('/'), size, 0)) }
            try {
                val error = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        s.push(input.source(), target, { n -> _state.update { st -> st.copy(transfer = st.transfer?.copy(sent = n)) } }, { transferCancelled })
                    } ?: "No se pudo leer el archivo"
                }
                _state.update { st -> st.copy(transfer = st.transfer?.copy(done = error == null, error = error)) }
                log(if (error == null) "Archivo enviado" else "Envío fallido")
            } catch (e: AdbUnavailableException) {
                val msg = if (transferCancelled) "Envío cancelado" else e.message
                _state.update { st -> st.copy(transfer = st.transfer?.copy(error = msg)) }
            }
        }
    }

    fun cancelTransfer() {
        transferCancelled = true
        transferJob?.cancel()
        _state.update { st -> st.copy(transfer = st.transfer?.copy(error = "Envío cancelado")) }
    }

    private fun nameAndSize(uri: Uri): Pair<String, Long?> = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) (c.getString(0) ?: "archivo") to (if (c.isNull(1)) null else c.getLong(1)) else null
        }
    }.getOrNull() ?: ("archivo" to null)

    // ---------- Captura ----------
    fun capture() = withAdb("Capturando la pantalla del TV") { s ->
        val png = s.screencap()
        val shot = withContext(Dispatchers.Default) {
            if (!ScreenCheck.isPng(png)) return@withContext null
            val bmp = BitmapFactory.decodeByteArray(png, 0, png.size) ?: return@withContext null
            val small = Bitmap.createScaledBitmap(bmp, 64, 36, true)
            val px = IntArray(64 * 36).also { small.getPixels(it, 0, 64, 0, 0, 64, 36) }
            Screenshot(png, bmp, ScreenCheck.looksBlack(px), System.currentTimeMillis())
        }
        if (shot == null) say("El TV no devolvió una imagen") else _state.update { it.copy(screenshot = shot) }
        log("Captura de pantalla")
    }

    fun saveScreenshot(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        val shot = _state.value.screenshot ?: return@launch
        val ok = runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(shot.png) } != null }.getOrDefault(false)
        say(if (ok) "Captura guardada" else "No se pudo guardar")
    }

    // ---------- Reiniciar ----------
    fun askReboot() = _state.update { it.copy(confirm = Confirm.Reboot) }

    // ---------- Optimización reversible ----------
    fun loadInventory() = withAdb("Leyendo paquetes del sistema") { s ->
        val cat = catalog ?: return@withAdb say("No se pudo leer el catálogo local")
        val classifier = DebloatClassifier(cat)
        val system = Parsers.packages(s.shell(AdbCommands.listPackages(PackageScope.SYSTEM, withVersions = false)).output)
        val disabled = Parsers.packages(s.shell(com.allthis.core.devicetools.DiagCommand.PM_DISABLED.command).output).map { it.name }.toSet()
        val rows = system.map { InvRow(it.name, originOf(it.name), it.name !in disabled, classifier.classify(it.name)) }
            .sortedWith(compareBy<InvRow>({ if (it.c.klass == DebloatClass.CANDIDATE) -1 else it.c.klass.ordinal }, { it.pkg }))
        _state.update { it.copy(inventory = rows, catalogVersion = cat.version, catalogDate = cat.updated, selected = emptySet(), plan = null) }
    }

    fun toggleSelected(pkg: String) {
        val row = _state.value.inventory?.firstOrNull { it.pkg == pkg } ?: return
        if (row.c.klass != DebloatClass.CANDIDATE || !row.enabled) return // desconocido/protegido: nunca seleccionable
        _state.update { it.copy(selected = if (pkg in it.selected) it.selected - pkg else it.selected + pkg, plan = null) }
    }

    fun makePlan() {
        val s = _state.value
        val cat = catalog ?: return
        val inv = s.inventory ?: return
        _state.update { it.copy(plan = DebloatPlanner.plan(s.selected, DebloatClassifier(cat), inv.associate { r -> r.pkg to r.enabled })) }
    }

    fun askApplyPlan() { _state.value.plan?.takeIf { it.steps.isNotEmpty() }?.let { p -> _state.update { it.copy(confirm = Confirm.ApplyPlan(p)) } } }
    fun askRestore(packages: List<String>) { if (packages.isNotEmpty()) _state.update { it.copy(confirm = Confirm.Restore(packages)) } }

    // ---------- Monitor ----------
    fun refreshMonitor() = withAdb("Midiendo") { s ->
        suspend fun out(c: com.allthis.core.devicetools.ShellCommand) = runCatching { s.shell(c) }.getOrNull()?.takeIf { it.exitCode == 0 }?.output
        val a = out(AdbCommands.cpuStat())?.let(Parsers::cpuSample)
        delay(1_000)
        val b = out(AdbCommands.cpuStat())?.let(Parsers::cpuSample)
        val cpu = if (a != null && b != null) Parsers.cpuUsage(a, b) else null
        val mem = out(AdbCommands.memInfo())?.let(Parsers::memInfo)
        val disk = out(AdbCommands.storage())?.let(Parsers::df)
        val temp = Parsers.temperature(out(AdbCommands.thermalService()), out(AdbCommands.thermalZone0()))
        val up = out(AdbCommands.uptime())?.trim()?.take(120)
        _state.update { it.copy(monitor = MonitorSnapshot(cpu, mem, disk, temp, up, System.currentTimeMillis())) }
    }

    // ---------- Consola ----------
    fun runDiag(d: DiagCommand) = withAdb("Ejecutando ${d.argv.joinToString(" ")}") { s ->
        val r = s.shell(d.command)
        _state.update { it.copy(console = d to r.output.ifBlank { "(sin salida, código ${r.exitCode})" }) }
        log("Consola: ${d.name}")
    }

    // ---------- Confirmaciones ----------
    fun confirm() {
        val c = _state.value.confirm ?: return
        _state.update { it.copy(confirm = null) }
        when (c) {
            is Confirm.Forget -> forget(c.device)
            is Confirm.ForceStop -> withAdb("Deteniendo") { s ->
                val r = s.shell(AdbCommands.forceStop(c.pkg)); say(if (r.ok) "App detenida" else "El TV no pudo detenerla"); log("Forzar detención")
            }
            is Confirm.Uninstall -> withAdb("Desinstalando") { s ->
                if (!UserAppGuard.canUninstall(c.pkg, _state.value.userPackages)) return@withAdb say("Solo se pueden desinstalar apps de usuario")
                val r = s.shell(AdbCommands.uninstallUserApp(c.pkg))
                say(if (r.ok && r.output.contains("Success")) "App desinstalada" else "El TV no la desinstaló")
                log("Desinstalar app de usuario")
                _state.update { it.copy(apps = it.apps?.filterNot { a -> a.pkg == c.pkg && r.ok }) }
            }
            is Confirm.Install -> withAdb("Instalando en el TV") { s ->
                try {
                    val err = s.install(c.apk.file)
                    say(if (err == null) "Instalada ${c.apk.pkg}" else "El TV rechazó la instalación: $err")
                    log(if (err == null) "Instalar APK" else "Instalación rechazada")
                } finally { withContext(Dispatchers.IO) { c.apk.file.delete() } }
            }
            Confirm.Reboot -> withAdb("Reiniciando") { s ->
                runCatching { s.shell(AdbCommands.reboot()) }
                log("Reiniciar equipo")
                session?.close(); session = null
                _state.update { it.copy(link = LinkState.ERROR, linkMessage = "El TV se está reiniciando. Vuelve a conectar en un minuto.") }
            }
            is Confirm.ApplyPlan -> withAdb("Aplicando el plan") { s ->
                val id = _state.value.activeId ?: return@withAdb
                val report = DebloatRunner(s).apply(c.plan)
                withContext(Dispatchers.IO) { store.append(id, report.entries) }
                _state.update { it.copy(history = it.history + report.entries, plan = null, selected = emptySet()) }
                say(report.error ?: "Hecho: ${report.done} desactivadas. Se pueden restaurar desde el historial.")
                log("Optimización: ${report.done} cambios${if (report.error != null) ", parada por error" else ""}")
                refreshInventoryQuietly(s)
            }
            is Confirm.Restore -> withAdb("Restaurando") { s ->
                val id = _state.value.activeId ?: return@withAdb
                val report = DebloatRunner(s).restore(c.packages)
                withContext(Dispatchers.IO) { store.append(id, report.entries) }
                _state.update { it.copy(history = it.history + report.entries) }
                say(report.error ?: "Restauradas ${report.done}")
                log("Restauración: ${report.done} cambios${if (report.error != null) ", parada por error" else ""}")
                refreshInventoryQuietly(s)
            }
        }
    }

    private suspend fun refreshInventoryQuietly(s: AdbSession) {
        val cat = catalog ?: return
        if (_state.value.inventory == null) return
        val disabled = runCatching { Parsers.packages(s.shell(DiagCommand.PM_DISABLED.command).output).map { it.name }.toSet() }.getOrNull() ?: return
        val classifier = DebloatClassifier(cat)
        _state.update { st -> st.copy(inventory = st.inventory?.map { r -> r.copy(enabled = r.pkg !in disabled, c = classifier.classify(r.pkg)) }) }
    }

    private fun say(m: String) = _state.update { it.copy(message = m) }

    /** Diagnóstico local: solo operación e IP enmascarada. Nunca claves, salidas ni nombres de archivo. */
    private fun log(message: String) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { AllThisData.get.diagnostics.log("NODE-DEV", "INFO", message) } }
    }

    override fun onCleared() {
        discovery.stop()
        session?.close()
        File(context.cacheDir, "devicetools").listFiles()?.forEach { it.delete() }
    }
}
