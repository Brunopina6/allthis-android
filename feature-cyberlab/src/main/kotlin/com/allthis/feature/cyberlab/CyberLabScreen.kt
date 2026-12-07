package com.allthis.feature.cyberlab

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.cyberlab.ApkSignals
import com.allthis.core.cyberlab.CharClass
import com.allthis.core.cyberlab.FileHasher
import com.allthis.core.cyberlab.Finding
import com.allthis.core.cyberlab.HashAlgo
import com.allthis.core.cyberlab.HashMatch
import com.allthis.core.cyberlab.PasswordGenerator
import com.allthis.core.cyberlab.PortAdvice
import com.allthis.core.cyberlab.PortSpec
import com.allthis.core.cyberlab.PortState
import com.allthis.core.cyberlab.Report
import com.allthis.core.cyberlab.ReportFormatter
import com.allthis.core.cyberlab.ReportKind
import com.allthis.core.cyberlab.ScanOutcome
import com.allthis.core.cyberlab.Severity
import com.allthis.core.cyberlab.StepState
import com.allthis.core.cyberlab.UrlInspector
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.scan.CodeScanner
import com.allthis.core.scan.ImageCodeReader
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date

/** FileProvider propio (nombre distinto a los de otros módulos para no chocar al fusionar manifiestos). */
class CyberLabFileProvider : FileProvider()

private enum class Section(val title: String) {
    NET("Red y conexión"), LAN("Mi red"), PORTS("Puertos de un equipo"), FILES("Archivos y certificados"),
    URL("URL y QR"), APPS("Apps y APK"), REPORTS("Informes"),
}

/**
 * NODE-CYB · CyberLab: herramientas DEFENSIVAS sin root sobre la red y los equipos propios. Nada de explotación,
 * pruebas de contraseñas, ataques Wi-Fi ni análisis de equipos de Internet.
 */
@Composable
fun CyberLabScreen(onBack: () -> Unit, vm: CyberLabViewModel = viewModel()) {
    var section by rememberSaveable { mutableStateOf<String?>(null) }
    var portTarget by rememberSaveable { mutableStateOf("") }
    val message by vm.message.collectAsStateWithLifecycle()
    val current = section?.let { Section.valueOf(it) }
    BackHandler(enabled = current != null) { section = null }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        ScreenTopBar(current?.title ?: "CyberLab", if (current != null) ({ section = null }) else onBack, icon = Icons.Outlined.Security)
        LaunchedEffect(message) { if (message != null) { kotlinx.coroutines.delay(3500); vm.message.value = null } }
        message?.let { Pill(it, Modifier.padding(horizontal = 18.dp, vertical = 6.dp), container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, icon = AllThisIcons.Info) }
        val pad = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 40.dp)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (current) {
                null -> home(vm) { section = it.name }
                Section.NET -> item { NetPane(vm) }
                Section.LAN -> lanPane(vm) { ip -> portTarget = ip; section = Section.PORTS.name }
                Section.PORTS -> item { PortsPane(vm, portTarget) { portTarget = it } }
                Section.FILES -> item { FilesPane(vm) }
                Section.URL -> item { UrlPane(vm) }
                Section.APPS -> appsPane(vm)
                Section.REPORTS -> reportsPane(vm)
            }
        }
    }
}

// ------------------------------------------------------------------ comunes
@Composable
internal fun Note(text: String, container: Color = AllThisColors.BlueContainer, accent: Color = AllThisColors.Blue, icon: ImageVector = AllThisIcons.Info) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(container).padding(14.dp)) {
        Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink)
    }
}

@Composable
private fun Line(label: String, value: String, mono: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.width(118.dp))
        Text(value, style = MaterialTheme.typography.bodySmall.let { if (mono) it.copy(fontFamily = FontFamily.Monospace) else it }, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)

private fun sevColors(s: Severity): Pair<Color, Color> = when (s) {
    Severity.HIGH -> AllThisColors.PinkContainer to AllThisColors.Danger
    Severity.MEDIUM -> AllThisColors.PeachContainer to AllThisColors.Peach
    Severity.LOW -> AllThisColors.YellowContainer to AllThisColors.Ink
    Severity.INFO -> AllThisColors.BlueContainer to AllThisColors.Blue
}

@Composable
private fun SevPill(s: Severity, extra: String? = null) {
    val (c, a) = sevColors(s)
    Pill(s.label + (extra?.let { " · $it" } ?: ""), container = c, content = a)
}

@Composable
private fun FindingCard(f: Finding) {
    AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(f.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
        }
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { SevPill(f.severity, if (f.confirmed) "confirmado" else "indicio") }
        if (f.detail.isNotBlank()) Text(f.detail, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
        if (f.recommendation.isNotBlank()) Text("→ " + f.recommendation, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Toggle(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected, onClick, { Text(label) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AllThisColors.SageContainer, selectedLabelColor = AllThisColors.SageDeep))
}

@Composable
private fun ProgressBlock(p: Progress?, onCancel: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(p?.phase ?: "Trabajando…", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        if (p != null && p.total > 0) LinearProgressIndicator(progress = { p.done.toFloat() / p.total }, modifier = Modifier.fillMaxWidth(), color = AllThisColors.Sage)
        else LinearProgressIndicator(Modifier.fillMaxWidth(), color = AllThisColors.Sage)
        if (p != null && p.total > 0) Text("${p.done} de ${p.total}", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
        SubtleButton("Cancelar", onCancel, color = AllThisColors.Danger, icon = AllThisIcons.Close)
    }
}

private fun date(ms: Long) = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))

private fun copy(context: Context, label: String, text: String, sensitive: Boolean = false) {
    val clip = ClipData.newPlainText(label, text)
    if (sensitive) clip.description.extras = PersistableBundle().apply {
        putBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true)
    }
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
}

// ------------------------------------------------------------------ Inicio
private fun LazyListScope.home(vm: CyberLabViewModel, open: (Section) -> Unit) {
    item {
        Note("Para revisar TU red y TUS equipos (o aquellos para los que tienes permiso). CyberLab no ataca, no prueba contraseñas, no desconecta a nadie ni analiza equipos de Internet. Sin root.")
    }
    item {
        FormSection("Herramientas") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                ToolRow(Icons.Outlined.Wifi, Section.NET.title, "Wi-Fi o datos, IP, router, DNS, VPN, ping y diagnóstico") { open(Section.NET) }
                ToolRow(Icons.Outlined.Lan, "Mi red (inventario)", "Equipos de tu Wi-Fi, servicios anunciados, nuevos y desaparecidos") { open(Section.LAN) }
                ToolRow(Icons.Outlined.Router, Section.PORTS.title, "Puertos abiertos de UN equipo tuyo y qué hacer") { open(Section.PORTS) }
                ToolRow(AllThisIcons.Fingerprint, Section.FILES.title, "Hash, tipo real, certificado TLS y contraseñas") { open(Section.FILES) }
                ToolRow(Icons.Outlined.Link, Section.URL.title, "Revisar un enlace sin abrirlo") { open(Section.URL) }
                ToolRow(Icons.Outlined.Android, Section.APPS.title, "Permisos, firma y señales de una app o un APK") { open(Section.APPS) }
                ToolRow(Icons.Outlined.Description, Section.REPORTS.title, "Guardados y exportables en texto o Markdown") { open(Section.REPORTS) }
            }
        }
    }
    item {
        val err by vm.storeError.collectAsStateWithLifecycle()
        err?.let { Note(it, AllThisColors.PinkContainer, AllThisColors.Danger, AllThisIcons.Warning) }
    }
    item {
        Note("Pronto: monitor de conexiones con VPN local, cortafuegos y bloqueo DNS, motor profesional externo (Nmap, YARA…), laboratorio CTF local y exportación a PDF.", AllThisColors.SurfaceSubtle, AllThisColors.InkSoft)
    }
}

@Composable
private fun ToolRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).pressable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = AllThisColors.SageDark, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
        Icon(AllThisIcons.ChevronRight, null, tint = AllThisColors.InkMuted)
    }
}

// ------------------------------------------------------------------ Red y conexión
@Composable
private fun NetPane(vm: CyberLabViewModel) {
    val s by vm.net.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refreshNet() }
    var host by rememberSaveable { mutableStateOf("") }
    var count by rememberSaveable { mutableStateOf(4) }
    var dnsHost by rememberSaveable { mutableStateOf("") }
    var diagHost by rememberSaveable { mutableStateOf(CyberLabViewModel.DEFAULT_HOST) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FormSection("Conexión actual") {
            val n = s.snap
            if (n == null) Text("Leyendo…", style = MaterialTheme.typography.bodySmall) else Column {
                Line("Tipo", n.transport + if (!n.connected) " (sin Internet)" else if (n.validated) " · Internet comprobado" else "")
                if (n.transport == "Wi-Fi" || n.wifiIpv4 != null) {
                    Line("Wi-Fi", n.ssid ?: if (n.ssidHidden) "Oculto por Android" else "—")
                    n.rssi?.let { Line("Señal", "$it dBm" + (n.signalLevel?.let { l -> " · ${"▮".repeat(l)}${"▯".repeat(4 - l.coerceIn(0, 4))}" } ?: "")) }
                    n.linkMbps?.let { Line("Velocidad", "$it Mbps" + (n.frequencyMhz?.let { f -> " · ${if (f > 5900) "6" else if (f > 4900) "5" else "2,4"} GHz" } ?: "")) }
                }
                n.mobileLevel?.let { Line("Señal móvil", "${"▮".repeat(it)}${"▯".repeat(4 - it.coerceIn(0, 4))} ($it de 4)") }
                Line("IP local", n.ipv4?.let { "$it/${n.prefix}" } ?: "—", mono = true)
                if (n.ipv6.isNotEmpty()) Line("IPv6", n.ipv6.take(3).joinToString("\n"), mono = true)
                Line("Puerta de enlace", n.gateway ?: "—", mono = true)
                Line("DNS", n.dns.joinToString("\n").ifEmpty { "—" }, mono = true)
                n.privateDns?.let { Line("DNS privado", it) }
                Line("MTU", n.mtu?.toString() ?: "No disponible")
                Line("VPN activa", if (n.vpn) "Sí" else "No")
                Line("Red medida", if (n.metered) "Sí (puede costar datos)" else "No")
                if (n.ssidHidden && !NetReader.hasLocationPermission(context)) {
                    Text("Android oculta el nombre de la Wi-Fi si la app no tiene permiso de ubicación. Solo se usa para mostrarlo aquí.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
                    SubtleButton("Ver el nombre de la Wi-Fi", { askLocation.launch(Manifest.permission.ACCESS_FINE_LOCATION) }, icon = Icons.Outlined.Wifi)
                } else if (n.ssidHidden) Text("Activa la ubicación del teléfono para ver el nombre.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                SubtleButton("Actualizar", { vm.refreshNet() }, icon = AllThisIcons.Repeat)
            }
        }
        FormSection("Latencia (ping)") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(host, { host = it.take(253) }, "Servidor o IP", placeholder = "www.wikipedia.org")
                ChoiceChips(listOf(1, 4, 10), count, { "$it intentos" }, { count = it })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubtleButton("Ping al router", { vm.pingGateway(count) }, icon = Icons.Outlined.Router)
                    SubtleButton("Ping", { if (host.isNotBlank()) vm.ping(host, count) }, icon = Icons.Outlined.NetworkCheck)
                }
                if (s.pinging) LinearProgressIndicator(Modifier.fillMaxWidth(), color = AllThisColors.Sage)
                s.ping?.let { p ->
                    if (p.error != null && p.received == 0) Note("${p.host}: ${p.error} (${p.method})", AllThisColors.PeachContainer, AllThisColors.Peach, AllThisIcons.Warning)
                    else Column {
                        Line("Destino", p.host, mono = true)
                        Line("Método", p.method + if (p.method.startsWith("TCP")) " (el ping ICMP no está disponible)" else "")
                        Line("Respuestas", "${p.received} de ${p.sent} · pérdida ${p.lossPercent} %")
                        Line("Tiempo", "mín ${"%.1f".format(p.min ?: 0.0)} · media ${"%.1f".format(p.avg ?: 0.0)} · máx ${"%.1f".format(p.max ?: 0.0)} ms")
                    }
                }
            }
        }
        FormSection("Resolución DNS") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(dnsHost, { dnsHost = it.take(253) }, "Nombre", placeholder = "www.wikipedia.org")
                SubtleButton("Resolver (A y AAAA)", { if (dnsHost.isNotBlank()) vm.dns(dnsHost) }, icon = AllThisIcons.Search)
                if (s.dnsRunning) LinearProgressIndicator(Modifier.fillMaxWidth(), color = AllThisColors.Sage)
                s.dns?.let { d ->
                    if (d.error != null) Note("${d.host}: ${d.error}", AllThisColors.PeachContainer, AllThisColors.Peach, AllThisIcons.Warning)
                    else Column {
                        Line("Tiempo", "${d.millis} ms")
                        Line("IPv4 (A)", d.v4.joinToString("\n").ifEmpty { "—" }, mono = true)
                        Line("IPv6 (AAAA)", d.v6.joinToString("\n").ifEmpty { "—" }, mono = true)
                    }
                }
            }
        }
        FormSection("Diagnóstico de conexión") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Hay red → responde el router → el DNS resuelve → conexión HTTPS con un servidor.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                AllThisTextField(diagHost, { diagHost = it.take(253) }, "Servidor HTTPS")
                PrimaryButton("Diagnosticar", { vm.diagnose(diagHost) }, enabled = !s.diagRunning, icon = Icons.Outlined.NetworkCheck)
                if (s.diagRunning) LinearProgressIndicator(Modifier.fillMaxWidth(), color = AllThisColors.Sage)
                s.diag?.let { steps ->
                    steps.forEach { st ->
                        val (c, a) = when (st.state) { StepState.OK -> AllThisColors.SageContainer to AllThisColors.SageDeep; StepState.FAIL -> AllThisColors.PinkContainer to AllThisColors.Danger; StepState.SKIPPED -> AllThisColors.SurfaceSubtle to AllThisColors.InkMuted }
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c).padding(10.dp)) {
                            Text("${st.state.label}: ${st.name}", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = a)
                            Text(st.detail, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink)
                            if (st.advice.isNotBlank()) Text("→ " + st.advice, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink)
                        }
                    }
                    SubtleButton("Guardar como informe", { vm.diagReport() }, icon = AllThisIcons.Export)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Mi red
private fun LazyListScope.lanPane(vm: CyberLabViewModel, checkPorts: (String) -> Unit) {
    item { LanHeader(vm) }
    item { LanList(vm, checkPorts) }
}

@Composable
private fun LanHeader(vm: CyberLabViewModel) {
    val s by vm.lan.collectAsStateWithLifecycle()
    var authorized by rememberSaveable { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Note("Solo la Wi-Fi actual y como mucho su /24 (254 direcciones). Escucha anuncios mDNS y prueba cada IP con un toque suave (máx. 16 a la vez). No ataca ni desconecta a nadie. Android 10+ no deja ver la MAC de otros equipos.")
        FormSection("Analizar mi red") {
            Column {
                SwitchRow("Es mi red o tengo permiso para analizarla", authorized, { authorized = it }, subtitle = "Analizar redes ajenas sin permiso puede ser ilegal.")
                if (s.running) ProgressBlock(s.progress) { vm.cancelSweep() }
                else PrimaryButton(if (s.lastAt == null) "Analizar" else "Analizar de nuevo", { vm.startSweep() }, enabled = authorized, icon = Icons.Outlined.Lan)
                s.subnet?.let { Text("Red: $it" + (if (s.narrowed) " (limitada a la /24 de este teléfono)" else "") + (s.lastAt?.let { a -> " · ${date(a)}" } ?: ""), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp)) }
                s.error?.let { Note(it, AllThisColors.PeachContainer, AllThisColors.Peach, AllThisIcons.Warning) }
            }
        }
        if (!s.running && s.findings != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubtleButton("Guardar como informe", { vm.lanReport() }, icon = AllThisIcons.Export)
        }
        if (s.rows.isNotEmpty() && !s.running) SubtleButton("Borrar el inventario guardado", { confirmClear = true }, color = AllThisColors.InkSoft, icon = AllThisIcons.Delete)
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("¿Borrar el inventario?") },
        text = { Text("Se borran los equipos guardados y sus nombres. El próximo análisis empezará de cero. Los informes no se borran.") },
        confirmButton = { TextButton({ confirmClear = false; vm.clearInventory() }) { Text("Borrar", color = AllThisColors.Danger) } },
        dismissButton = { TextButton({ confirmClear = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun LanList(vm: CyberLabViewModel, checkPorts: (String) -> Unit) {
    val s by vm.lan.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<DeviceRow?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (s.rows.isEmpty() && s.lastAt == null && !s.running) EmptyState(Icons.Outlined.Lan, "Sin inventario", "Confirma que es tu red y pulsa «Analizar».")
        if (s.rows.isNotEmpty()) Text("EQUIPOS (${s.rows.size})", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted, modifier = Modifier.padding(start = 4.dp))
        s.rows.forEach { r ->
            AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp), onClick = { editing = r }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.device.displayName, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(r.device.ip + (r.device.names.firstOrNull()?.takeIf { it != r.device.displayName }?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = AllThisColors.InkSoft)
                    }
                    if (r.isNew) Pill("Nuevo", container = AllThisColors.YellowContainer, content = AllThisColors.Ink)
                }
                if (r.device.services.isNotEmpty()) Text(r.device.services.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp))
            }
        }
        if (s.gone.isNotEmpty()) {
            Text("YA NO VISTOS (${s.gone.size})", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
            s.gone.forEach { d -> Text("${d.displayName} · ${d.ip}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(start = 4.dp)) }
        }
    }
    editing?.let { r ->
        var alias by remember(r) { mutableStateOf(r.device.alias.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(r.device.displayName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("IP ${r.device.ip}" + (if (r.device.names.isNotEmpty()) "\nNombres: ${r.device.names.joinToString()}" else ""), style = MaterialTheme.typography.bodySmall)
                    AllThisTextField(alias, { alias = it.take(40) }, "Alias (p. ej. «Tele del salón»)")
                }
            },
            confirmButton = { TextButton({ vm.setAlias(r.device, alias); editing = null }) { Text("Guardar") } },
            dismissButton = { TextButton({ editing = null; checkPorts(r.device.ip) }) { Text("Comprobar puertos") } },
        )
    }
}

// ------------------------------------------------------------------ Puertos
@Composable
private fun PortsPane(vm: CyberLabViewModel, target: String, setTarget: (String) -> Unit) {
    val s by vm.ports.collectAsStateWithLifecycle()
    var authorized by rememberSaveable { mutableStateOf(false) }
    var custom by rememberSaveable { mutableStateOf(false) }
    var spec by rememberSaveable { mutableStateOf("1-1024") }
    var error by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Note("Comprueba qué puertos TCP acepta UN equipo de tu red (IP privada). Conexión normal con tiempo límite, máx. 32 a la vez; como mucho lee lo que el servicio envíe solo. Sin explotación ni pruebas de contraseñas. Las IP públicas se rechazan.")
        FormSection("Equipo") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(target, { setTarget(it.trim().take(45)) }, "IP del equipo", placeholder = "192.168.1.20")
                SwitchRow("Es mi equipo o tengo permiso", authorized, { authorized = it })
                ChoiceChips(listOf(false, true), custom, { if (it) "Lista o rango" else "Comunes (${PortAdvice.common.size})" }, { custom = it })
                if (custom) AllThisTextField(spec, { spec = it.take(200) }, "Puertos (máx. ${PortSpec.MAX_PORTS})", placeholder = "22, 80, 8000-8100")
                error?.let { Note(it, AllThisColors.PeachContainer, AllThisColors.Peach, AllThisIcons.Warning) }
                if (s.running) ProgressBlock(s.progress) { vm.cancelPorts() }
                else PrimaryButton("Comprobar", {
                    error = null
                    val list = if (custom) when (val p = PortSpec.parse(spec)) { is PortSpec.Parsed.Ok -> p.ports; is PortSpec.Parsed.Error -> { error = p.message; null } } else PortAdvice.common
                    if (list != null) vm.scanPorts(target, list)
                }, enabled = authorized && target.isNotBlank(), icon = Icons.Outlined.Router)
            }
        }
        if (s.outsideSubnet) Note("Esta IP no está en la subred de tu Wi-Fi actual. Asegúrate de que es un equipo tuyo (p. ej. otra red de casa).", AllThisColors.YellowContainer, AllThisColors.Ink, AllThisIcons.Warning)
        when (val o = s.outcome) {
            is ScanOutcome.Rejected -> Note(o.reason, AllThisColors.PinkContainer, AllThisColors.Danger, AllThisIcons.Warning)
            is ScanOutcome.Done -> {
                val closed = o.results.count { it.state == PortState.CLOSED }
                val silent = o.results.count { it.state == PortState.FILTERED || it.state == PortState.ERROR }
                Text("${o.open.size} abiertos · $closed cerrados · $silent sin respuesta (de ${o.results.size})", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                o.open.forEach { r ->
                    val info = PortAdvice.of(r.port)
                    AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${r.port} · ${info.service}", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
                            SevPill(info.severity)
                        }
                        Text(info.advice, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp))
                        r.banner?.let { Text("Se presenta como: $it", style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp)) }
                        r.latencyMs?.let { Text("$it ms", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted) }
                    }
                }
                Text("El servicio se deduce por el número de puerto: es un indicio, no una comprobación.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                SubtleButton("Guardar como informe", { vm.portsReport(o, null) }, icon = AllThisIcons.Export)
            }
            null -> Unit
        }
    }
}

// ------------------------------------------------------------------ Archivos
@Composable
private fun FilesPane(vm: CyberLabViewModel) {
    val s by vm.files.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var algos by rememberSaveable { mutableStateOf(setOf(HashAlgo.SHA256.name)) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.hashFile(it, algos.map(HashAlgo::valueOf).toSet()) } }
    var expected by rememberSaveable { mutableStateOf("") }
    var tlsHost by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FormSection("Hash y tipo real de un archivo") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HashAlgo.entries.forEach { a -> Toggle(a.label + if (a.secure) "" else " *", a.name in algos) { algos = if (a.name in algos) algos - a.name else algos + a.name } }
                }
                Text("* SHA-1 y MD5: solo para comparar con hashes antiguos; no son seguros.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                if (s.hashing) ProgressBlock(Progress(0, 0, "Leyendo… ${"%.1f".format(s.bytes / 1_048_576.0)} MB")) { vm.cancelHash() }
                else PrimaryButton("Elegir archivo", { pick.launch(arrayOf("*/*")) }, enabled = algos.isNotEmpty(), icon = AllThisIcons.FolderOpen)
                s.meta?.let { m ->
                    Line("Archivo", m.name)
                    Line("Tipo real", m.kind.label)
                    Line("Tamaño", m.size?.let { "%,d bytes".format(it) } ?: "Desconocido")
                    Line("Modificado", m.modified?.let { date(it) } ?: "No disponible")
                    Line("Creado", "Android no lo da por el selector de archivos")
                    if (m.mismatch) Note("La extensión no corresponde al contenido real (${m.kind.label}). Puede ser un engaño.", AllThisColors.PinkContainer, AllThisColors.Danger, AllThisIcons.Warning)
                    else if (m.kind.risky) Note("Es un ejecutable o código: ábrelo solo si sabes de dónde viene.", AllThisColors.YellowContainer, AllThisColors.Ink, AllThisIcons.Warning)
                }
                s.hashes?.let { h ->
                    h.entries.sortedBy { it.key.ordinal }.forEach { (a, v) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(a.label, style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
                                Text(v, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                            }
                            IconButton({ copy(context, a.label, v) }) { Icon(AllThisIcons.Copy, "Copiar ${a.label}", tint = AllThisColors.InkSoft) }
                        }
                    }
                    AllThisTextField(expected, { expected = it.take(300) }, "Pega el hash esperado para comprobarlo")
                    if (expected.isNotBlank()) {
                        val algo = FileHasher.guessAlgo(expected)
                        val actual = algo?.let { h[it] }
                        val (text, ok) = when {
                            algo == null -> "No parece un hash SHA-256, SHA-512, SHA-1 ni MD5." to null
                            actual == null -> "Parece ${algo.label}: márcalo arriba y vuelve a elegir el archivo." to null
                            else -> when (FileHasher.compare(actual, expected, algo)) {
                                HashMatch.MATCH -> "Coincide (${algo.label}). El archivo es idéntico al publicado." to true
                                HashMatch.MISMATCH -> "NO coincide (${algo.label}). El archivo es distinto o está dañado." to false
                                HashMatch.INVALID -> "Hash no válido." to null
                            }
                        }
                        Note(text, when (ok) { true -> AllThisColors.SageContainer; false -> AllThisColors.PinkContainer; null -> AllThisColors.SurfaceSubtle }, when (ok) { true -> AllThisColors.SageDeep; false -> AllThisColors.Danger; null -> AllThisColors.InkSoft }, if (ok == true) AllThisIcons.Check else AllThisIcons.Info)
                    }
                }
            }
        }
        FormSection("Certificado TLS de un servidor") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(tlsHost, { tlsHost = it.take(253) }, "Servidor (opcional :puerto)", placeholder = "www.wikipedia.org")
                PrimaryButton("Inspeccionar", { vm.inspectTls(tlsHost, tlsHost.substringAfterLast(':', "443").toIntOrNull() ?: 443) }, enabled = !s.tlsRunning && tlsHost.isNotBlank(), icon = AllThisIcons.Lock)
                if (s.tlsRunning) LinearProgressIndicator(Modifier.fillMaxWidth(), color = AllThisColors.Sage)
                s.tls?.let { t ->
                    Line("Servidor", "${t.host}:${t.port}")
                    Line("Confianza", if (t.trusted) "Android confía en la cadena" else "No confiable")
                    t.cipher?.let { Line("Cifrado", "$it (${t.protocol})") }
                    t.chain.forEachIndexed { i, c ->
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AllThisColors.SurfaceSubtle).padding(10.dp)) {
                            Title(if (i == 0) "Certificado del servidor" else "Intermedio/raíz $i")
                            Line("Sujeto", c.subject)
                            Line("Emisor", c.issuer)
                            Line("Válido", "${date(c.notBefore)} → ${date(c.notAfter)}")
                            if (c.san.isNotEmpty()) Line("Nombres (SAN)", c.san.take(8).joinToString(", ") + if (c.san.size > 8) "… (+${c.san.size - 8})" else "")
                            Line("Firma", c.signatureAlgorithm)
                            Line("Clave", c.publicKey)
                            Line("SHA-256", c.sha256, mono = true)
                        }
                    }
                    t.findings.forEach { FindingCard(it) }
                    SubtleButton("Guardar como informe", { vm.saveReport(ReportKind.CERT, "${t.host}:${t.port}", "Certificado público de un servidor elegido por el usuario", t.findings) }, icon = AllThisIcons.Export)
                }
            }
        }
        PasswordSection()
    }
}

@Composable
private fun PasswordSection() {
    val context = LocalContext.current
    val gen = remember { PasswordGenerator() }
    var phrase by rememberSaveable { mutableStateOf(false) }
    var length by rememberSaveable { mutableStateOf(20f) }
    var words by rememberSaveable { mutableStateOf(5f) }
    var classes by rememberSaveable { mutableStateOf(CharClass.entries.map { it.name }.toSet()) }
    // La contraseña generada vive solo en memoria (no se guarda en el estado restaurable ni en registros).
    var value by remember { mutableStateOf<Pair<String, Double>?>(null) }
    var check by remember { mutableStateOf("") }
    FormSection("Generador de contraseñas") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChips(listOf(false, true), phrase, { if (it) "Frase de palabras" else "Contraseña" }, { phrase = it; value = null })
            if (!phrase) {
                Text("Longitud: ${length.toInt()}", style = MaterialTheme.typography.bodySmall)
                Slider(length, { length = it }, valueRange = 8f..64f, colors = SliderDefaults.colors(thumbColor = AllThisColors.SageDark, activeTrackColor = AllThisColors.Sage))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CharClass.entries.forEach { c -> Toggle(c.label, c.name in classes) { classes = if (c.name in classes && classes.size > 1) classes - c.name else classes + c.name } }
                }
            } else {
                Text("Palabras: ${words.toInt()} (lista española propia de ${com.allthis.core.cyberlab.SpanishWords.list.size})", style = MaterialTheme.typography.bodySmall)
                Slider(words, { words = it }, valueRange = 3f..10f, steps = 6, colors = SliderDefaults.colors(thumbColor = AllThisColors.SageDark, activeTrackColor = AllThisColors.Sage))
            }
            PrimaryButton("Generar", {
                val g = if (phrase) gen.passphrase(words.toInt(), "-", capitalize = true, addNumber = true) else gen.password(length.toInt(), classes.map(CharClass::valueOf).toSet())
                value = g.value to g.entropyBits
            }, icon = Icons.Outlined.Password)
            value?.let { (v, bits) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(v, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), modifier = Modifier.weight(1f))
                    IconButton({ copy(context, "Contraseña", v, sensitive = true) }) { Icon(AllThisIcons.Copy, "Copiar contraseña", tint = AllThisColors.InkSoft) }
                }
                Text("Entropía: ${bits.toInt()} bits · ${PasswordGenerator.strength(bits).label}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            AllThisTextField(check, { check = it.take(128) }, "Estimar una contraseña (no se guarda)", password = true)
            if (check.isNotEmpty()) {
                val b = PasswordGenerator.estimate(check)
                Text("≈ ${b.toInt()} bits · ${PasswordGenerator.strength(b).label} (estimación orientativa)", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
        }
    }
}

// ------------------------------------------------------------------ URL y QR
@Composable
private fun UrlPane(vm: CyberLabViewModel) {
    val r by vm.url.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            when (val o = ImageCodeReader.read(context, uri)) {
                is ImageCodeReader.Outcome.Found -> { text = o.result.raw.take(UrlInspector.MAX_INPUT); vm.inspectUrl(text) }
                else -> vm.message.value = "No se encontró ningún código en la foto"
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Note("Pega un enlace o lee un QR: se analiza el texto sin abrir nada ni consultar Internet.")
        FormSection("Enlace o texto") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(text, { text = it.take(UrlInspector.MAX_INPUT) }, "https://…", singleLine = false, minLines = 2)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Analizar", { vm.inspectUrl(text) }, enabled = text.isNotBlank(), icon = AllThisIcons.Search)
                    SubtleButton("Leer QR", {
                        scope.launch {
                            runCatching { CodeScanner.scan(context) }.onSuccess { q -> if (q != null) { text = q.raw.take(UrlInspector.MAX_INPUT); vm.inspectUrl(text) } }
                                .onFailure { vm.message.value = "No se pudo abrir el lector de QR (necesita Google Play Services)" }
                        }
                    }, icon = AllThisIcons.Qr)
                    SubtleButton("QR de una foto", { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, icon = AllThisIcons.Image)
                }
            }
        }
        r?.let { u ->
            FormSection("Resultado") {
                Column {
                    Line("Esquema", u.scheme ?: "(ninguno)")
                    Line("Servidor", u.unicodeHost ?: u.host ?: "—")
                    u.asciiHost?.takeIf { it != u.unicodeHost }?.let { Line("Forma real", it, mono = true) }
                    u.registeredDomain?.let { Line("Dominio", it) }
                    u.port?.let { Line("Puerto", it.toString()) }
                    Line("Longitud", "${u.length} caracteres")
                    Row(Modifier.padding(top = 6.dp)) { SevPill(u.maxSeverity, if (u.warnings.isEmpty()) "sin avisos" else "${u.warnings.size} avisos") }
                }
            }
            u.warnings.forEach { w -> FindingCard(Finding(w.title, w.detail, w.severity, false)) }
            if (u.warnings.isEmpty()) Note("No se ve nada raro en el texto. Eso no garantiza que la web sea segura.", AllThisColors.SageContainer, AllThisColors.SageDeep, AllThisIcons.Check)
            SubtleButton("Guardar como informe", { vm.saveReport(ReportKind.URL, u.registeredDomain ?: u.host ?: "texto", "Enlace pegado o leído por el usuario (no se abrió)", UrlInspector.findings(u)) }, icon = AllThisIcons.Export)
        }
    }
}

// ------------------------------------------------------------------ Apps y APK
private fun LazyListScope.appsPane(vm: CyberLabViewModel) {
    item { AppsHeader(vm) }
    item { AppsBody(vm) }
}

@Composable
private fun AppsHeader(vm: CyberLabViewModel) {
    LaunchedEffect(Unit) { vm.loadApps() }
    val pickApk = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::openApk) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Note("Análisis estático: permisos, firma, depurable, instalador y componentes exportados. Son SEÑALES para revisar, no un diagnóstico de malware. Solo se ven las apps con icono (sin «ver todas las apps»).")
        SubtleButton("Analizar un archivo APK", { pickApk.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "application/zip")) }, icon = AllThisIcons.FolderOpen)
    }
}

@Composable
private fun AppsBody(vm: CyberLabViewModel) {
    val s by vm.apps.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val sel = s.selected
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (s.loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = AllThisColors.Sage)
        if (sel != null) {
            SubtleButton("Volver a la lista", { vm.closeApp() }, icon = AllThisIcons.Back)
            FormSection(if (s.fromApk) "APK elegido" else "App instalada") {
                Column {
                    Title(sel.label)
                    Line("Paquete", sel.packageName, mono = true)
                    Line("Versión", "${sel.versionName ?: "—"} (${sel.versionCode})")
                    Line("SDK", "mín ${sel.minSdk ?: "—"} · objetivo ${sel.targetSdk}")
                    if (sel.installed) Line("Instalador", ApkSignals.installerLabel(sel.installer))
                    Line("Depurable", if (sel.debuggable) "Sí" else "No")
                    if (sel.system) Line("Sistema", "App del sistema")
                    sel.signers.forEach { Line("Firma SHA-256", it, mono = true) }
                }
            }
            s.compare?.let { c ->
                val bad = c == ApkSignals.SignatureCompare.DIFFERENT
                Note(c.label, if (bad) AllThisColors.PinkContainer else if (c == ApkSignals.SignatureCompare.SAME) AllThisColors.SageContainer else AllThisColors.SurfaceSubtle,
                    if (bad) AllThisColors.Danger else AllThisColors.SageDeep, if (bad) AllThisIcons.Warning else AllThisIcons.Info)
            }
            val signals = ApkSignals.signals(sel)
            signals.forEach { FindingCard(it) }
            FormSection("Permisos (${sel.permissions.size})") {
                Column {
                    sel.permissions.sortedByDescending { it in ApkSignals.dangerous || it in ApkSignals.special }.forEach { p ->
                        val label = ApkSignals.special[p] ?: ApkSignals.dangerous[p]
                        Text((if (label != null) "● $label — " else "") + p.removePrefix("android.permission."), style = MaterialTheme.typography.bodySmall,
                            color = if (p in ApkSignals.special) AllThisColors.Danger else if (label != null) AllThisColors.Peach else AllThisColors.InkSoft, modifier = Modifier.padding(vertical = 2.dp))
                    }
                    if (sel.permissions.isEmpty()) Text("Ninguno", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (sel.exported.isNotEmpty()) FormSection("Componentes exportados (${sel.exported.size})") {
                Column { sel.exported.take(30).forEach { Text(it, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = AllThisColors.InkSoft) } ; if (sel.exported.size > 30) Text("… y ${sel.exported.size - 30} más", style = MaterialTheme.typography.bodySmall) }
            }
            SubtleButton("Guardar como informe", {
                vm.saveReport(ReportKind.APK, "${sel.label} (${sel.packageName} ${sel.versionName ?: ""})".trim(), if (s.fromApk) "Archivo APK elegido por el usuario (no se instaló)" else "App instalada en este teléfono", signals,
                    listOf("Señales estáticas, no un diagnóstico.") + (s.compare?.let { listOf(it.label) } ?: emptyList()))
            }, icon = AllThisIcons.Export)
        } else {
            AllThisTextField(query, { query = it.take(60) }, "Buscar app", leading = AllThisIcons.Search)
            val list = s.apps.filter { query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true) }
            list.take(200).forEach { a ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable { vm.selectApp(a.packageName) }.padding(vertical = 8.dp, horizontal = 4.dp)) {
                    Column {
                        Text(a.label, style = MaterialTheme.typography.bodyMedium)
                        Text(a.packageName, style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
                    }
                }
            }
            if (!s.loading && s.apps.isEmpty()) EmptyState(Icons.Outlined.Android, "Sin apps visibles", "No se pudo leer la lista de apps.")
        }
    }
}

// ------------------------------------------------------------------ Informes
private fun LazyListScope.reportsPane(vm: CyberLabViewModel) {
    item { ReportsList(vm) }
}

@Composable
private fun ReportsList(vm: CyberLabViewModel) {
    val list by vm.reports.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<Report?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Note("Cada informe guarda fecha, equipo, alcance autorizado, hallazgos (confirmado o indicio), severidad y recomendaciones. Se guardan cifrados solo en este teléfono y no entran en las copias.", AllThisColors.SurfaceSubtle, AllThisColors.InkSoft, AllThisIcons.Lock)
        if (list.isEmpty()) EmptyState(Icons.Outlined.Description, "Sin informes", "Guarda un análisis de red, puertos, diagnóstico, URL, app o certificado.")
        list.forEach { r ->
            AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp), onClick = { open = if (open == r.id) null else r.id }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.kind.label, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold))
                        Text(r.target, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${date(r.createdAt)} · ${r.findings.size} hallazgos", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
                    }
                    SevPill(r.maxSeverity)
                }
                if (open == r.id) {
                    Text(ReportFormatter.plain(r), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtleButton("Markdown", { scope.launch { share(context, vm.exportReport(r, true), "text/markdown") } }, icon = AllThisIcons.Share)
                        SubtleButton("Texto", { scope.launch { share(context, vm.exportReport(r, false), "text/plain") } }, icon = AllThisIcons.Share)
                        SubtleButton("Borrar", { deleting = r }, color = AllThisColors.Danger, icon = AllThisIcons.Delete)
                    }
                }
            }
        }
    }
    deleting?.let { r ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("¿Borrar el informe?") },
            text = { Text("«${r.kind.label}» del ${date(r.createdAt)}. No se puede deshacer.") },
            confirmButton = { TextButton({ vm.deleteReport(r.id); deleting = null }) { Text("Borrar", color = AllThisColors.Danger) } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancelar") } },
        )
    }
}

/** Comparte el informe con permiso temporal de lectura (FileProvider propio, solo cache/cyberlab-share/). */
private fun share(context: Context, f: File, type: String) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".cyberlab", f)
    val intent = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, f.nameWithoutExtension)
    intent.clipData = ClipData.newRawUri(f.name, uri)
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(Intent.createChooser(intent, "Compartir informe").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        android.widget.Toast.makeText(context, "No hay ninguna app para compartir", android.widget.Toast.LENGTH_SHORT).show()
    }
}

