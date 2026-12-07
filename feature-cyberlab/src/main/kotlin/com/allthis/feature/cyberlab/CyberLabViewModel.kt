package com.allthis.feature.cyberlab

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.cyberlab.ApkSignals
import com.allthis.core.cyberlab.AppFacts
import com.allthis.core.cyberlab.CertInspector
import com.allthis.core.cyberlab.ConnectionDiagnosis
import com.allthis.core.cyberlab.DiagStep
import com.allthis.core.cyberlab.Device
import com.allthis.core.cyberlab.Dns
import com.allthis.core.cyberlab.DnsResult
import com.allthis.core.cyberlab.FileHasher
import com.allthis.core.cyberlab.FileKind
import com.allthis.core.cyberlab.Finding
import com.allthis.core.cyberlab.HashAlgo
import com.allthis.core.cyberlab.Inventory
import com.allthis.core.cyberlab.InventorySnapshot
import com.allthis.core.cyberlab.Ipv4
import com.allthis.core.cyberlab.Ipv4Subnet
import com.allthis.core.cyberlab.IpPolicy
import com.allthis.core.cyberlab.LanSweeper
import com.allthis.core.cyberlab.MagicBytes
import com.allthis.core.cyberlab.Ping
import com.allthis.core.cyberlab.PingResult
import com.allthis.core.cyberlab.PortScanner
import com.allthis.core.cyberlab.Report
import com.allthis.core.cyberlab.ReportFormatter
import com.allthis.core.cyberlab.ReportKind
import com.allthis.core.cyberlab.ScanOutcome
import com.allthis.core.cyberlab.Severity
import com.allthis.core.cyberlab.SweepPlan
import com.allthis.core.cyberlab.TargetCheck
import com.allthis.core.cyberlab.TlsReport
import com.allthis.core.cyberlab.UrlInspector
import com.allthis.core.cyberlab.UrlReport
import com.allthis.core.data.AllThisData
import com.allthis.core.security.KeyUnavailableException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class Progress(val done: Int, val total: Int, val phase: String)

data class NetState(
    val snap: NetSnapshot? = null,
    val pinging: Boolean = false,
    val ping: PingResult? = null,
    val dnsRunning: Boolean = false,
    val dns: DnsResult? = null,
    val diagRunning: Boolean = false,
    val diag: List<DiagStep>? = null,
    val diagHost: String = "",
)

data class DeviceRow(val device: Device, val isNew: Boolean)

data class LanState(
    val running: Boolean = false,
    val progress: Progress? = null,
    val subnet: String? = null,
    val narrowed: Boolean = false,
    val rows: List<DeviceRow> = emptyList(),
    val gone: List<Device> = emptyList(),
    val lastAt: Long? = null,
    val error: String? = null,
    /** Hallazgos del último análisis hecho en esta sesión (para guardarlo como informe). */
    val findings: List<Finding>? = null,
)

data class PortsState(
    val running: Boolean = false,
    val progress: Progress? = null,
    val outcome: ScanOutcome? = null,
    val outsideSubnet: Boolean = false,
)

data class FileMeta(val name: String, val size: Long?, val modified: Long?, val kind: FileKind, val mismatch: Boolean)

data class FilesState(
    val hashing: Boolean = false,
    val bytes: Long = 0,
    val meta: FileMeta? = null,
    val hashes: Map<HashAlgo, String>? = null,
    val tlsRunning: Boolean = false,
    val tls: TlsReport? = null,
)

data class AppsState(
    val loading: Boolean = false,
    val apps: List<AppRow> = emptyList(),
    val selected: AppFacts? = null,
    val fromApk: Boolean = false,
    val compare: ApkSignals.SignatureCompare? = null,
)

class CyberLabViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()
    private val store by lazy { CyberStore(File(ctx.filesDir, "cyberlab")) { AllThisData.get.secrets.getOrCreateKey(KEY) } }

    val net = MutableStateFlow(NetState())
    val lan = MutableStateFlow(LanState())
    val ports = MutableStateFlow(PortsState())
    val files = MutableStateFlow(FilesState())
    val url = MutableStateFlow<UrlReport?>(null)
    val apps = MutableStateFlow(AppsState())
    val reports = MutableStateFlow<List<Report>>(emptyList())
    val message = MutableStateFlow<String?>(null)
    val storeError = MutableStateFlow<String?>(null)

    private var lanJob: Job? = null
    private var portsJob: Job? = null
    private var hashJob: Job? = null

    init {
        refreshNet()
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { store.reports() to store.inventory() } }
            r.onSuccess { (rep, inv) ->
                reports.value = rep
                if (inv != null) lan.update { it.copy(subnet = inv.subnet, lastAt = inv.at, rows = inv.devices.filter { d -> d.lastSeen == inv.at }.map { d -> DeviceRow(d, false) }) }
            }.onFailure { storeError.value = storeErrorText(it) }
        }
    }

    private fun storeErrorText(t: Throwable) = when (t) {
        is KeyUnavailableException -> "No se pueden abrir el inventario ni los informes: la clave de este teléfono no está disponible. No se ha borrado nada."
        else -> "No se pudieron leer los datos guardados de CyberLab. No se ha borrado nada."
    }

    private fun log(text: String) = viewModelScope.launch(Dispatchers.IO) { runCatching { AllThisData.get.diagnostics.log(NODE, "INFO", text) } }

    // ------------------------------------------------------------------ Red y conexión
    fun refreshNet() = viewModelScope.launch {
        val s = withContext(Dispatchers.IO) { runCatching { NetReader.read(ctx) }.getOrNull() }
        net.update { it.copy(snap = s) }
    }

    fun ping(host: String, count: Int) {
        if (net.value.pinging) return
        net.update { it.copy(pinging = true, ping = null) }
        viewModelScope.launch {
            val r = Ping.run(host, count.coerceIn(1, Ping.MAX_COUNT))
            net.update { it.copy(pinging = false, ping = r) }
            log("ping method=${r.method} sent=${r.sent} received=${r.received}")
        }
    }

    fun pingGateway(count: Int) { net.value.snap?.gateway?.let { gw -> pingWithPort(gw, count) } }

    private fun pingWithPort(gw: String, count: Int) {
        if (net.value.pinging) return
        net.update { it.copy(pinging = true, ping = null) }
        viewModelScope.launch {
            val r = Ping.run(gw, count, tcpPort = 53).takeIf { it.received > 0 } ?: Ping.tcpPing(gw, count.coerceIn(1, Ping.MAX_COUNT), 80)
            net.update { it.copy(pinging = false, ping = r) }
        }
    }

    fun dns(host: String) {
        net.update { it.copy(dnsRunning = true, dns = null) }
        viewModelScope.launch { val r = Dns.lookup(host); net.update { it.copy(dnsRunning = false, dns = r) } }
    }

    fun diagnose(hostInput: String) {
        val host = CertInspector.normalizeHost(hostInput.ifBlank { DEFAULT_HOST }) ?: run { message.value = "Escribe un nombre de servidor válido (p. ej. www.wikipedia.org)."; return }
        net.update { it.copy(diagRunning = true, diag = null, diagHost = host) }
        viewModelScope.launch {
            val steps = ConnectionDiagnosis.run(AndroidDiagChecks(ctx), host)
            net.update { it.copy(diagRunning = false, diag = steps) }
            log("diagnosis ok=${steps.count { it.state.name == "OK" }}/${steps.size}")
        }
    }

    // ------------------------------------------------------------------ Inventario de la red propia
    fun startSweep() {
        if (lanJob?.isActive == true) return
        val snap = NetReader.read(ctx).also { s -> net.update { it.copy(snap = s) } }
        val ip = snap.wifiIpv4
        val prefix = snap.wifiPrefix
        if (ip == null || prefix == null) { lan.update { it.copy(error = "Conéctate a tu Wi-Fi: el inventario solo analiza la red Wi-Fi actual.") }; return }
        val plan = SweepPlan.build(ip, prefix)
        if (plan is SweepPlan.Rejected) { lan.update { it.copy(error = plan.reason) }; return }
        plan as SweepPlan.Ready
        lan.update { it.copy(running = true, error = null, progress = Progress(0, plan.hosts.size, "Escuchando anuncios mDNS…"), subnet = plan.subnet.toString(), narrowed = plan.narrowed) }
        lanJob = viewModelScope.launch {
            try {
                val now = System.currentTimeMillis()
                // mDNS escucha a la vez que el barrido.
                val mdns = async { runCatching { MdnsDiscovery(ctx).discover() }.getOrDefault(emptyList()) }
                val alive = LanSweeper().sweep(plan) { d, t -> lan.update { it.copy(progress = Progress(d, t, "Comprobando equipos de ${plan.subnet}…")) } }
                lan.update { it.copy(progress = it.progress?.copy(phase = "Terminando de escuchar mDNS…")) }
                val services = mdns.await()
                val rdns = if (NetReader.reverseDnsAllowed(snap)) NetReader.reverseDns(alive.map { it.ip } + services.mapNotNull { it.ip }.filter { plan.subnet.contains(it) }) else emptyMap()
                val current = Inventory.merge(plan.subnet, alive, services, rdns, now)
                val previous = withContext(Dispatchers.IO) { runCatching { store.inventory() }.getOrNull() }
                val sameNet = previous?.subnet == plan.subnet.toString()
                val known = if (sameNet) previous!!.devices else emptyList()
                val diff = Inventory.diff(known, current)
                val goneNow = diff.gone.filter { previous != null && it.lastSeen == previous.at }
                val seen = (diff.kept + diff.added).map { it.copy(lastSeen = now) }
                val keepKnown = (seen + diff.gone).sortedByDescending { it.lastSeen }.take(MAX_KNOWN)
                withContext(Dispatchers.IO) { store.saveInventory(InventorySnapshot(UUID.randomUUID().toString(), now, plan.subnet.toString(), keepKnown)) }
                val firstRun = !sameNet
                val addedKeys = diff.added.map { it.key }.toSet()
                val rows = seen.sortedBy { Ipv4.parse(it.ip)?.toLong()?.and(0xFFFFFFFFL) ?: Long.MAX_VALUE }.map { DeviceRow(it, !firstRun && it.key in addedKeys) }
                val findings = Inventory.findings(diff.copy(gone = goneNow), firstRun)
                lan.update { it.copy(running = false, progress = null, rows = rows, gone = goneNow, lastAt = now, findings = findings) }
                log("sweep hosts=${plan.hosts.size} alive=${alive.size} mdns=${services.size} new=${if (firstRun) 0 else diff.added.size} gone=${goneNow.size}")
            } catch (e: CancellationException) {
                lan.update { it.copy(running = false, progress = null, error = "Análisis cancelado. No se ha guardado nada.") }
                throw e
            } catch (e: Exception) {
                lan.update { it.copy(running = false, progress = null, error = "No se pudo completar el análisis.") }
            }
        }
    }

    fun cancelSweep() { lanJob?.cancel() }

    fun setAlias(device: Device, alias: String) = viewModelScope.launch {
        val a = alias.trim().take(40).ifEmpty { null }
        withContext(Dispatchers.IO) {
            runCatching {
                store.inventory()?.let { inv -> store.saveInventory(inv.copy(devices = inv.devices.map { if (it.key == device.key && it.ip == device.ip) it.copy(alias = a) else it })) }
            }
        }
        lan.update { s -> s.copy(rows = s.rows.map { if (it.device.key == device.key && it.device.ip == device.ip) it.copy(device = it.device.copy(alias = a)) else it }) }
    }

    fun clearInventory() = viewModelScope.launch {
        withContext(Dispatchers.IO) { runCatching { store.clearInventory() } }
        lan.value = LanState()
        message.value = "Inventario borrado"
    }

    // ------------------------------------------------------------------ Puertos de un equipo
    fun scanPorts(target: String, list: List<Int>) {
        if (portsJob?.isActive == true) return
        val snap = net.value.snap
        val subnet = snap?.wifiIpv4?.let { ip -> snap.wifiPrefix?.let { Ipv4Subnet.of(Ipv4.parse(ip) ?: 0, it) } }
        val outside = (IpPolicy.checkTarget(target) as? TargetCheck.Allowed)?.let { subnet != null && !subnet.contains(target.trim()) } ?: false
        ports.value = PortsState(running = true, progress = Progress(0, list.size, "Comprobando puertos…"), outsideSubnet = outside)
        portsJob = viewModelScope.launch {
            try {
                val r = PortScanner().scan(target, list) { d, t -> ports.update { it.copy(progress = Progress(d, t, "Comprobando puertos…")) } }
                ports.update { it.copy(running = false, progress = null, outcome = r) }
                if (r is ScanOutcome.Done) log("ports checked=${r.results.size} open=${r.open.size}")
            } catch (e: CancellationException) {
                ports.update { it.copy(running = false, progress = null) }
                message.value = "Comprobación cancelada"
                throw e
            }
        }
    }

    fun cancelPorts() { portsJob?.cancel() }

    // ------------------------------------------------------------------ Archivos
    fun hashFile(uri: Uri, algos: Set<HashAlgo>) {
        if (hashJob?.isActive == true || algos.isEmpty()) return
        files.update { it.copy(hashing = true, bytes = 0, hashes = null, meta = null) }
        hashJob = viewModelScope.launch {
            try {
                val meta = withContext(Dispatchers.IO) { readMeta(uri) }
                files.update { it.copy(meta = meta) }
                val h = withContext(Dispatchers.IO) {
                    ctx.contentResolver.openInputStream(uri)?.use { input -> FileHasher.hash(input.buffered(64 * 1024), algos) { b -> files.update { it.copy(bytes = b) } } }
                }
                files.update { it.copy(hashing = false, hashes = h) }
                if (h == null) message.value = "No se pudo abrir el archivo"
                log("hash algos=${algos.size}")
            } catch (e: CancellationException) {
                files.update { it.copy(hashing = false) }
                throw e
            } catch (e: Exception) {
                files.update { it.copy(hashing = false) }
                message.value = "No se pudo leer el archivo"
            }
        }
    }

    fun cancelHash() { hashJob?.cancel() }

    private fun readMeta(uri: Uri): FileMeta {
        var name = "archivo"; var size: Long? = null; var modified: Long? = null
        ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) ?: name }
                c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
                c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED).takeIf { it >= 0 && !c.isNull(it) }?.let { modified = c.getLong(it).takeIf { v -> v > 0 } }
            }
        }
        val header = ctx.contentResolver.openInputStream(uri)?.use { s ->
            val buf = ByteArray(MagicBytes.HEADER_SIZE); var n = 0
            while (n < buf.size) { val r = s.read(buf, n, buf.size - n); if (r < 0) break; n += r }
            buf.copyOf(n)
        } ?: ByteArray(0)
        val kind = MagicBytes.detect(header)
        return FileMeta(name, size, modified, kind, MagicBytes.extensionMismatch(name, kind))
    }

    fun inspectTls(hostInput: String, port: Int) {
        val host = CertInspector.normalizeHost(hostInput) ?: run { message.value = "Escribe un nombre de servidor válido"; return }
        files.update { it.copy(tlsRunning = true, tls = null) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { CertInspector.fetch(host, port.coerceIn(1, 65535)) }.getOrNull() }
            files.update { it.copy(tlsRunning = false, tls = r) }
            if (r == null) message.value = "No se pudo inspeccionar el certificado"
        }
    }

    // ------------------------------------------------------------------ URL / QR
    fun inspectUrl(text: String) { url.value = if (text.isBlank()) null else UrlInspector.inspect(text) }

    // ------------------------------------------------------------------ Apps
    fun loadApps() {
        if (apps.value.apps.isNotEmpty() || apps.value.loading) return
        apps.update { it.copy(loading = true) }
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { runCatching { AppInspector.launcherApps(ctx) }.getOrDefault(emptyList()) }
            apps.update { it.copy(loading = false, apps = list) }
        }
    }

    fun selectApp(pkg: String) = viewModelScope.launch {
        val f = withContext(Dispatchers.IO) { AppInspector.installed(ctx, pkg) }
        apps.update { it.copy(selected = f, fromApk = false, compare = null) }
    }

    fun openApk(uri: Uri) {
        apps.update { it.copy(loading = true) }
        viewModelScope.launch {
            val f = withContext(Dispatchers.IO) { runCatching { AppInspector.archive(ctx, uri) }.getOrNull() }
            if (f == null) { apps.update { it.copy(loading = false) }; message.value = "No es un APK válido o es demasiado grande"; return@launch }
            val installed = withContext(Dispatchers.IO) { AppInspector.installedSigners(ctx, f.packageName) }
            apps.update { it.copy(loading = false, selected = f, fromApk = true, compare = ApkSignals.compareSigners(f.signers, installed)) }
        }
    }

    fun closeApp() = apps.update { it.copy(selected = null, compare = null) }

    // ------------------------------------------------------------------ Informes
    fun saveReport(kind: ReportKind, target: String, scope: String, findings: List<Finding>, notes: List<String> = emptyList()) = viewModelScope.launch {
        val r = Report(UUID.randomUUID().toString(), kind, System.currentTimeMillis(), target, scope, findings, notes)
        val ok = withContext(Dispatchers.IO) { runCatching { store.addReport(r) } }
        ok.fold(
            { saved ->
                if (saved) { reports.value = listOf(r) + reports.value; message.value = "Informe guardado"; log("report saved kind=${kind.name} findings=${findings.size}") }
                else message.value = "Hay ${CyberStore.MAX_REPORTS} informes: borra alguno para guardar más"
            },
            { message.value = "No se pudo guardar el informe" },
        )
    }

    fun deleteReport(id: String) = viewModelScope.launch {
        withContext(Dispatchers.IO) { runCatching { store.deleteReport(id) } }
        reports.value = reports.value.filter { it.id != id }
    }

    /** Escribe el informe en `cache/cyberlab-share/` (se vacía antes) y devuelve el archivo para compartirlo. */
    suspend fun exportReport(r: Report, markdown: Boolean): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "cyberlab-share")
        dir.deleteRecursively(); dir.mkdirs()
        File(dir, ReportFormatter.fileName(r, markdown)).apply { writeText(if (markdown) ReportFormatter.markdown(r) else ReportFormatter.plain(r)) }
    }

    fun portsReport(done: ScanOutcome.Done, alias: String?) = saveReport(
        ReportKind.PORTS, done.target + (alias?.let { " ($it)" } ?: ""),
        "Un equipo de la red local (IP privada) que el usuario confirmó como propio o con permiso",
        PortScanner.findings(done),
        listOf("${done.results.size} puertos TCP comprobados con conexión normal y tiempo límite; sin explotación ni pruebas de contraseñas.",
            "El servicio de cada puerto se deduce por su número (indicio)."),
    )

    fun lanReport() {
        val s = lan.value
        val f = s.findings ?: return
        saveReport(
            ReportKind.INVENTORY, "Red ${s.subnet}", "Wi-Fi actual (${s.subnet}), confirmada por el usuario como propia o con permiso",
            f + s.rows.map { r -> Finding("${r.device.displayName} · ${r.device.ip}", r.device.services.joinToString().ifEmpty { "Sin servicios anunciados" }, Severity.INFO, true) },
            listOf("Barrido suave (como mucho 16 a la vez) y anuncios mDNS. Android 10+ no permite leer la MAC de otros equipos.",
                "Los equipos apagados o que no responden no aparecen."),
        )
    }

    fun diagReport() {
        val s = net.value
        val steps = s.diag ?: return
        saveReport(ReportKind.DIAGNOSIS, "Este teléfono → ${s.diagHost}", "Conexión de este teléfono y el servidor elegido por el usuario",
            ConnectionDiagnosis.findings(steps), listOf("Red: ${s.snap?.transport ?: "—"}${if (s.snap?.vpn == true) " (VPN activa)" else ""}."))
    }

    companion object {
        const val NODE = "NODE-CYB"
        const val KEY = "cyberlab-dek"
        const val DEFAULT_HOST = "www.wikipedia.org"
        const val MAX_KNOWN = 512
    }
}
