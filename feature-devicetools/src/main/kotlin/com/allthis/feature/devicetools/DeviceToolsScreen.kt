package com.allthis.feature.devicetools

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.VolumeDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.devicetools.DebloatClass
import com.allthis.core.devicetools.DebloatAction
import com.allthis.core.devicetools.DiagCommand
import com.allthis.core.devicetools.PackageScope
import com.allthis.core.devicetools.SavedDevice
import com.allthis.core.devicetools.TvKey
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Device Tools (NODE-DEV): TV y TV Box por ADB autorizado en la pantalla del propio equipo. */
@Composable
fun DeviceToolsScreen(onBack: () -> Unit, vm: DeviceToolsViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::sendFile) }
    val pickApk = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::prepareInstall) }
    val savePng = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { it?.let(vm::saveScreenshot) }
    DeviceToolsContent(
        state,
        DevActions(
            onBack = onBack, consumeMessage = vm::consumeMessage, toggleDiscovery = vm::toggleDiscovery, addDevice = vm::addDevice,
            connect = vm::connect, forget = vm::askForget, rename = vm::rename, reconnect = vm::reconnect, disconnect = vm::disconnect,
            tab = vm::setTab, key = vm::key, sendText = vm::sendText, cancelBusy = vm::cancelBusy,
            appScope = vm::setAppScope, appQuery = vm::setAppQuery, appSort = vm::setAppSort, loadApps = { vm.loadApps() },
            openApp = { vm.openApp(it) }, forceStop = vm::askForceStop, uninstall = vm::askUninstall,
            pickApk = { pickApk.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream")) },
            pickFile = { pickFile.launch(arrayOf("*/*")) }, cancelTransfer = vm::cancelTransfer,
            capture = { vm.capture() }, saveScreenshot = { savePng.launch("captura-tv.png") }, reboot = vm::askReboot,
            loadInventory = { vm.loadInventory() }, toggleSelected = vm::toggleSelected, makePlan = vm::makePlan, applyPlan = vm::askApplyPlan,
            restore = vm::askRestore, refreshMonitor = { vm.refreshMonitor() }, runDiag = { vm.runDiag(it) },
            confirm = vm::confirm, dismissConfirm = vm::dismissConfirm,
        ),
    )
}

/** Callbacks de la pantalla (así se puede dibujar con un estado ya calculado). */
data class DevActions(
    val onBack: () -> Unit = {}, val consumeMessage: () -> Unit = {}, val toggleDiscovery: () -> Unit = {},
    val addDevice: (String, String) -> String? = { _, _ -> null }, val connect: (SavedDevice) -> Unit = {}, val forget: (SavedDevice) -> Unit = {},
    val rename: (String, String) -> Unit = { _, _ -> }, val reconnect: () -> Unit = {}, val disconnect: () -> Unit = {},
    val tab: (DevTab) -> Unit = {}, val key: (TvKey) -> Unit = {}, val sendText: (String) -> String? = { null }, val cancelBusy: () -> Unit = {},
    val appScope: (PackageScope) -> Unit = {}, val appQuery: (String) -> Unit = {}, val appSort: (AppSort) -> Unit = {}, val loadApps: () -> Unit = {},
    val openApp: (String) -> Unit = {}, val forceStop: (String) -> Unit = {}, val uninstall: (String) -> Unit = {}, val pickApk: () -> Unit = {},
    val pickFile: () -> Unit = {}, val cancelTransfer: () -> Unit = {}, val capture: () -> Unit = {}, val saveScreenshot: () -> Unit = {},
    val reboot: () -> Unit = {}, val loadInventory: () -> Unit = {}, val toggleSelected: (String) -> Unit = {}, val makePlan: () -> Unit = {},
    val applyPlan: () -> Unit = {}, val restore: (List<String>) -> Unit = {}, val refreshMonitor: () -> Unit = {}, val runDiag: (DiagCommand) -> Unit = {},
    val confirm: () -> Unit = {}, val dismissConfirm: () -> Unit = {},
)

@Composable
fun DeviceToolsContent(state: DevState, actions: DevActions) {
    LaunchedEffect(state.message) { if (state.message != null) { kotlinx.coroutines.delay(6000); actions.consumeMessage() } }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        ScreenTopBar("Device Tools", actions.onBack, icon = AllThisIcons.Tv)
        state.message?.let { Pill(it, Modifier.padding(horizontal = 18.dp, vertical = 4.dp), container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, icon = AllThisIcons.Info) }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val active = state.active
            if (active == null) devices(state, actions)
            else {
                item { LinkCard(state, active, actions) }
                state.busy?.let { b -> item { BusyCard(b, actions.cancelBusy) } }
                if (state.connected) {
                    item { ChoiceChips(DevTab.entries, state.tab, { it.label }, actions.tab, Modifier.fillMaxWidth()) }
                    when (state.tab) {
                        DevTab.REMOTE -> remote(actions)
                        DevTab.APPS -> apps(state, actions)
                        DevTab.FILES -> files(state, actions)
                        DevTab.SCREEN -> screen(state, actions)
                        DevTab.OPTIMIZE -> optimize(state, actions)
                        DevTab.MONITOR -> monitor(state, actions)
                        DevTab.CONSOLE -> console(state, actions)
                    }
                }
            }
        }
    }
    state.confirm?.let { ConfirmDialog(it, state, actions) }
}

// ---------------- Equipos ----------------
private fun LazyListScope.devices(state: DevState, actions: DevActions) {
    item { SafetyCard() }
    if (state.devices.isEmpty()) {
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                EmptyState(AllThisIcons.Tv, "Sin equipos", "Añade tu TV o TV Box con su IP de la red local, o búscalo en la red si anuncia ADB.", Modifier.fillMaxWidth())
            }
        }
    }
    items(state.devices, key = { it.id }) { d -> DeviceCard(d, actions) }
    item { AddDeviceCard(actions) }
    item { DiscoveryCard(state, actions) }
    item { HowToCard() }
}

@Composable
private fun SafetyCard() {
    AllThisCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(AllThisIcons.Vault, null, tint = AllThisColors.SageDark, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Solo tus equipos, con tu permiso", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                Text(
                    "AllThis se conecta por ADB a una IP privada de tu red y el TV te pregunta en pantalla si lo permites. " +
                        "Nunca abre puertos, ni prueba PIN o contraseñas, ni fuerza emparejamientos. Las acciones que cambian algo piden confirmación.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                )
            }
        }
    }
}

@Composable
private fun DeviceCard(d: SavedDevice, actions: DevActions) {
    var renaming by remember { mutableStateOf(false) }
    var alias by remember(d.alias) { mutableStateOf(d.alias) }
    AllThisCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(AllThisIcons.Tv, null, tint = AllThisColors.SageDark, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(d.alias, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                Text(d.subtitle, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                Text("${d.host}:${d.port}" + (d.lastConnected?.let { " · última conexión ${dateTime(it)}" } ?: ""), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
            if (d.authorized) Pill("Autorizado", container = AllThisColors.SageContainer, content = AllThisColors.SageDeep)
        }
        if (renaming) {
            AllThisTextField(alias, { alias = it.take(40) }, "Nombre", Modifier.fillMaxWidth().padding(top = 8.dp))
            Row { SubtleButton("Guardar", { actions.rename(d.id, alias); renaming = false }); SubtleButton("Cancelar", { renaming = false }, color = AllThisColors.InkSoft) }
        }
        Spacer(Modifier.height(8.dp))
        PrimaryButton("Conectar", { actions.connect(d) }, Modifier.fillMaxWidth(), icon = AllThisIcons.Link)
        Row {
            SubtleButton("Renombrar", { renaming = true }, icon = AllThisIcons.Edit)
            SubtleButton("Olvidar equipo", { actions.forget(d) }, color = AllThisColors.Danger, icon = AllThisIcons.Delete)
        }
    }
}

@Composable
private fun AddDeviceCard(actions: DevActions) {
    var alias by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AllThisCard(Modifier.fillMaxWidth()) {
        Text("Añadir a mano", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
        Spacer(Modifier.height(8.dp))
        AllThisTextField(alias, { alias = it.take(40) }, "Nombre (p. ej. TV del salón)", Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        AllThisTextField(
            address, { address = it.take(21); error = null }, "IP y puerto", Modifier.fillMaxWidth(), placeholder = "192.168.1.50:5555",
            supporting = error ?: "Solo IP privadas de tu red local. Si no pones puerto se usa 5555.", isError = error != null,
        )
        Spacer(Modifier.height(8.dp))
        PrimaryButton("Guardar equipo", {
            error = actions.addDevice(alias, address)
            if (error == null) { alias = ""; address = "" }
        }, Modifier.fillMaxWidth(), enabled = address.isNotBlank(), icon = AllThisIcons.Add)
    }
}

@Composable
private fun DiscoveryCard(state: DevState, actions: DevActions) {
    var alias by remember { mutableStateOf("") }
    AllThisCard(Modifier.fillMaxWidth()) {
        Text("Buscar en la red", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
        Text(
            "Escucha los anuncios mDNS de ADB (_adb._tcp y _adb-tls-connect._tcp) durante 20 segundos. No se sondean puertos ni se conecta a nada.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted,
        )
        Spacer(Modifier.height(8.dp))
        if (!state.nsdAvailable) Text("No disponible en este móvil", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
        else SubtleButton(if (state.discovering) "Detener búsqueda" else "Buscar", actions.toggleDiscovery, icon = if (state.discovering) AllThisIcons.Close else AllThisIcons.Search)
        if (state.discovering) LinearProgressIndicator(Modifier.fillMaxWidth(), color = AllThisColors.Sage, trackColor = AllThisColors.SageContainer)
        state.discovered.forEach { d ->
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(d.name, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(d.type.label, d.endpoint?.toString(), d.note).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                }
                val ep = d.endpoint
                if (d.type == Discovered.Kind.CLASSIC && ep != null) SubtleButton("Añadir", { actions.addDevice(alias.ifBlank { d.name }, ep.toString()) }, icon = AllThisIcons.Add)
            }
        }
    }
}

@Composable
private fun HowToCard() {
    AllThisCard(Modifier.fillMaxWidth()) {
        Text("Cómo preparar el TV", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
        Spacer(Modifier.height(4.dp))
        listOf(
            "1. En el TV: Ajustes › Preferencias del dispositivo › Información, pulsa 7 veces «Compilación» para ver las opciones de desarrollador.",
            "2. Activa la depuración ADB por red (puerto 5555). En muchas TV Box, como el Ugoos SK1, hay un interruptor «ADB por red» en los ajustes del fabricante.",
            "3. Conecta desde aquí y acepta en el TV «¿Permitir la depuración?». La huella que muestra el TV debe coincidir con la de AllThis.",
            "La depuración inalámbrica con código de Android 11+ (emparejamiento) todavía no está disponible.",
        ).forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp)) }
    }
}

// ---------------- Equipo activo ----------------
@Composable
private fun LinkCard(state: DevState, d: SavedDevice, actions: DevActions) {
    AllThisCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(AllThisIcons.Tv, null, tint = AllThisColors.SageDark, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(d.alias, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                Text(state.info?.let { listOfNotNull(it.title, it.androidVersion?.let { v -> "Android $v" }).joinToString(" · ") } ?: d.subtitle,
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            Pill(state.link.label, container = if (state.connected) AllThisColors.SageContainer else AllThisColors.YellowContainer,
                content = if (state.connected) AllThisColors.SageDeep else AllThisColors.Ink)
        }
        when (state.link) {
            LinkState.CONNECTING -> {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = AllThisColors.Sage, trackColor = AllThisColors.SageContainer)
                Text("Mira el TV y acepta «¿Permitir la depuración?». Marca «Permitir siempre desde este ordenador» si no quieres que vuelva a preguntar.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
            }
            LinkState.ERROR -> state.linkMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.padding(top = 6.dp)) }
            else -> Unit
        }
        state.fingerprint?.let {
            Text("Huella de la clave de AllThis: $it", style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (state.link == LinkState.ERROR) SubtleButton("Reconectar", actions.reconnect, icon = AllThisIcons.Refresh)
            if (state.connected) SubtleButton("Reiniciar el TV", actions.reboot, icon = AllThisIcons.Restore)
            SubtleButton("Desconectar", actions.disconnect, color = AllThisColors.InkSoft, icon = AllThisIcons.Close)
        }
    }
}

@Composable
private fun BusyCard(text: String, cancel: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth()) {
        Text(text, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(Modifier.fillMaxWidth(), color = AllThisColors.Sage, trackColor = AllThisColors.SageContainer)
        SubtleButton("Cancelar", cancel, icon = AllThisIcons.Close)
    }
}

// ---------------- Mando ----------------
private fun LazyListScope.remote(actions: DevActions) {
    item {
        AllThisCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RemoteKey(Icons.Outlined.KeyboardArrowUp, "Arriba") { actions.key(TvKey.UP) }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    RemoteKey(Icons.Outlined.KeyboardArrowLeft, "Izquierda") { actions.key(TvKey.LEFT) }
                    RemoteKey(null, "OK", big = true) { actions.key(TvKey.OK) }
                    RemoteKey(Icons.Outlined.KeyboardArrowRight, "Derecha") { actions.key(TvKey.RIGHT) }
                }
                RemoteKey(Icons.Outlined.KeyboardArrowDown, "Abajo") { actions.key(TvKey.DOWN) }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RemoteKey(AllThisIcons.Back, "Atrás") { actions.key(TvKey.BACK) }
                    RemoteKey(AllThisIcons.Home, "Inicio") { actions.key(TvKey.HOME) }
                    RemoteKey(Icons.Outlined.Menu, "Menú") { actions.key(TvKey.MENU) }
                    RemoteKey(Icons.Outlined.PlayArrow, "Reproducir o pausar") { actions.key(TvKey.PLAY_PAUSE) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RemoteKey(Icons.Outlined.VolumeDown, "Bajar volumen") { actions.key(TvKey.VOLUME_DOWN) }
                    RemoteKey(Icons.AutoMirrored.Outlined.VolumeOff, "Silencio") { actions.key(TvKey.MUTE) }
                    RemoteKey(Icons.AutoMirrored.Outlined.VolumeUp, "Subir volumen") { actions.key(TvKey.VOLUME_UP) }
                }
            }
        }
    }
    item { KeyboardCard(actions) }
}

@Composable
private fun RemoteKey(icon: ImageVector?, label: String, big: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(if (big) 72.dp else 56.dp).clip(CircleShape).background(if (big) AllThisColors.SageContainer else AllThisColors.SurfaceSubtle)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) Icon(icon, label, tint = AllThisColors.Ink, modifier = Modifier.size(26.dp))
        else Text(label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.SageDeep)
    }
}

@Composable
private fun KeyboardCard(actions: DevActions) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AllThisCard(Modifier.fillMaxWidth()) {
        Text("Teclado", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
        AllThisTextField(text, { text = it.take(200); error = null }, "Texto para el campo activo del TV", Modifier.fillMaxWidth().padding(top = 8.dp),
            supporting = error ?: "Letras sin tilde, números y signos básicos.", isError = error != null)
        PrimaryButton("Enviar al TV", { error = actions.sendText(text); if (error == null) text = "" }, Modifier.fillMaxWidth().padding(top = 8.dp), enabled = text.isNotEmpty())
    }
}

// ---------------- Aplicaciones ----------------
private fun LazyListScope.apps(state: DevState, actions: DevActions) {
    item {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChips(PackageScope.entries, state.appScope, { it.label }, actions.appScope)
            AllThisTextField(state.appQuery, actions.appQuery, "Buscar paquete", Modifier.fillMaxWidth(), leading = AllThisIcons.Search)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ordenar: ", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
                ChoiceChips(AppSort.entries, state.appSort, { it.label }, actions.appSort)
            }
            Row {
                SubtleButton("Actualizar", actions.loadApps, icon = AllThisIcons.Refresh)
                SubtleButton("Instalar APK…", actions.pickApk, icon = AllThisIcons.Upload)
            }
        }
    }
    val list = state.visibleApps
    if (state.apps == null) { item { Hint("Leyendo la lista del TV…") }; return }
    if (list.isEmpty()) { item { Hint("No hay aplicaciones que mostrar.") }; return }
    if (list.all { it.sizeBytes == null }) item { Hint("Tamaño: No disponible (el fabricante no lo publica en dumpsys diskstats).") }
    items(list, key = { "a" + it.pkg }) { a ->
        AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
            Text(a.pkg, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(if (a.user) "De usuario" else "De sistema", a.versionCode?.let { "versión $it" }, a.sizeBytes?.let { bytes(it) }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            Row {
                SubtleButton("Abrir", { actions.openApp(a.pkg) }, icon = AllThisIcons.Play)
                SubtleButton("Forzar detención", { actions.forceStop(a.pkg) }, color = AllThisColors.InkSoft)
                if (a.user) SubtleButton("Desinstalar", { actions.uninstall(a.pkg) }, color = AllThisColors.Danger)
            }
        }
    }
}

// ---------------- Archivos ----------------
private fun LazyListScope.files(state: DevState, actions: DevActions) {
    item {
        AllThisCard(Modifier.fillMaxWidth()) {
            Text("Enviar un archivo al TV", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
            Text("Se copia en /sdcard/Download del TV con un nombre seguro. Puedes cancelarlo.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            Spacer(Modifier.height(8.dp))
            val t = state.transfer
            if (t != null) {
                Text(t.name, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val total = t.total
                if (total != null && total > 0) LinearProgressIndicator(progress = { (t.sent.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(),
                    color = AllThisColors.Sage, trackColor = AllThisColors.SageContainer, drawStopIndicator = {})
                Text(when {
                    t.error != null -> t.error
                    t.done -> "Enviado (${bytes(t.sent)})"
                    else -> bytes(t.sent) + (total?.let { " de ${bytes(it)}" } ?: "")
                }, style = MaterialTheme.typography.bodySmall, color = if (t.error != null) AllThisColors.Danger else AllThisColors.InkMuted)
                if (!t.done && t.error == null) SubtleButton("Cancelar", actions.cancelTransfer, icon = AllThisIcons.Close)
            }
            PrimaryButton("Elegir archivo", actions.pickFile, Modifier.fillMaxWidth(), enabled = t == null || t.done || t.error != null, icon = AllThisIcons.Upload)
        }
    }
}

// ---------------- Captura ----------------
private fun LazyListScope.screen(state: DevState, actions: DevActions) {
    item {
        AllThisCard(Modifier.fillMaxWidth()) {
            Text("Captura de la pantalla del TV", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
            Spacer(Modifier.height(8.dp))
            val shot = state.screenshot
            if (shot?.bitmap != null) {
                Image(shot.bitmap.asImageBitmap(), "Captura del TV", Modifier.fillMaxWidth().aspectRatio(shot.bitmap.width.toFloat() / shot.bitmap.height.coerceAtLeast(1)).clip(RoundedCornerShape(12.dp)))
                if (shot.black) Text("La imagen sale negra: el contenido está protegido (DRM, como Netflix o Disney+) o la pantalla está apagada. Android no deja capturarlo.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
                Text(dateTime(shot.at), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                SubtleButton("Guardar…", actions.saveScreenshot, icon = AllThisIcons.Export)
            }
            PrimaryButton(if (shot == null) "Capturar" else "Capturar de nuevo", actions.capture, Modifier.fillMaxWidth(), icon = AllThisIcons.Photo)
        }
    }
}

// ---------------- Optimización ----------------
private fun LazyListScope.optimize(state: DevState, actions: DevActions) {
    item {
        AllThisCard(Modifier.fillMaxWidth()) {
            Text("Optimización reversible", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
            Text(
                "Solo se desactiva (pm disable-user) lo que el catálogo local marca como candidato, y siempre se puede volver a activar. " +
                    "Nunca se desinstalan apps de sistema ni se tocan particiones o el arranque. Lo desconocido no se desactiva." +
                    (state.catalogVersion?.let { " Catálogo v$it (${state.catalogDate})." } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
            )
            SubtleButton("Leer paquetes del sistema", actions.loadInventory, icon = AllThisIcons.Refresh)
        }
    }
    state.plan?.let { plan ->
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("Plan (${plan.steps.size} cambios)", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                plan.steps.forEach { s ->
                    Column(Modifier.padding(top = 8.dp)) {
                        Text("${s.name} (${s.pkg})", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                        Text("Efecto: ${s.effect}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        Text("Riesgo: ${s.risk.label} · Estado inicial: ${if (s.initiallyEnabled) "activada" else "desactivada"} · Fuente: ${s.source}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                        Mono("Comando: ${s.command.text}")
                        Mono("Reversión: ${s.revert.text}")
                    }
                }
                plan.rejected.forEach { (p, why) -> Text("No se incluye $p: $why", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 4.dp)) }
                if (plan.steps.isNotEmpty()) PrimaryButton("Aplicar el plan", actions.applyPlan, Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
    }
    if (state.history.isNotEmpty()) item { HistoryCard(state, actions) }
    val inv = state.inventory ?: return
    item {
        Column {
            Text("${inv.size} paquetes de sistema · ${inv.count { it.c.klass == DebloatClass.CANDIDATE }} candidatos", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
            if (state.selected.isNotEmpty()) PrimaryButton("Ver el plan (${state.selected.size})", actions.makePlan, Modifier.fillMaxWidth().padding(top = 6.dp))
        }
    }
    items(inv, key = { "i" + it.pkg }) { r ->
        val selectable = r.c.klass == DebloatClass.CANDIDATE && r.enabled
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AllThisColors.Surface)
                .then(if (selectable) Modifier.clickable(role = Role.Checkbox) { actions.toggleSelected(r.pkg) } else Modifier).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = r.pkg in state.selected, onCheckedChange = if (selectable) { _ -> actions.toggleSelected(r.pkg) } else null, enabled = selectable,
                colors = CheckboxDefaults.colors(checkedColor = AllThisColors.SageDark))
            Column(Modifier.weight(1f)) {
                Text(r.c.entry?.name ?: r.pkg, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOf(r.pkg, r.origin.label, if (r.enabled) "activada" else "desactivada").joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            ClassPill(r.c.klass)
        }
    }
}

@Composable
private fun HistoryCard(state: DevState, actions: DevActions) {
    AllThisCard(Modifier.fillMaxWidth()) {
        Text("Historial de este equipo", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
        val pending = state.pendingRestore
        if (pending.isNotEmpty()) SubtleButton("Restaurar todo (${pending.size})", { actions.restore(pending) }, icon = AllThisIcons.Undo)
        state.history.takeLast(30).reversed().forEach { h ->
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(h.pkg, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${dateTime(h.time)} · ${if (h.action == DebloatAction.DISABLE) "desactivada" else "reactivada"}${if (!h.ok) " · error: ${h.note}" else ""}",
                        style = MaterialTheme.typography.bodySmall, color = if (h.ok) AllThisColors.InkMuted else AllThisColors.Danger)
                }
                if (h.ok && h.action == DebloatAction.DISABLE && h.pkg in pending) SubtleButton("Restaurar", { actions.restore(listOf(h.pkg)) })
            }
        }
    }
}

@Composable
private fun ClassPill(k: DebloatClass) {
    val (bg, fg) = when (k) {
        DebloatClass.PROTECTED -> AllThisColors.BlueContainer to AllThisColors.Ink
        DebloatClass.ESSENTIAL -> AllThisColors.LavenderContainer to AllThisColors.Ink
        DebloatClass.CANDIDATE -> AllThisColors.SageContainer to AllThisColors.SageDeep
        DebloatClass.UNKNOWN -> AllThisColors.SurfaceSubtle to AllThisColors.InkSoft
    }
    Pill(k.label, container = bg, content = fg)
}

// ---------------- Monitor ----------------
private fun LazyListScope.monitor(state: DevState, actions: DevActions) {
    item {
        AllThisCard(Modifier.fillMaxWidth()) {
            Text("Estado del equipo", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
            val m = state.monitor
            val na = "No disponible"
            Metric("CPU", m?.cpuPercent?.let { "$it %" } ?: na)
            Metric("RAM", m?.mem?.let { "${(it.usedFraction * 100).toInt()} % usada de ${bytes(it.totalKb * 1024)}" } ?: na)
            Metric("Almacenamiento (/data)", m?.disk?.let { "${bytes(it.availableKb * 1024)} libres de ${bytes(it.totalKb * 1024)}" } ?: na)
            Metric("Temperatura", m?.tempC?.let { String.format(Locale("es", "ES"), "%.1f °C", it) } ?: na)
            m?.uptime?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 4.dp)) }
            Text("«No disponible» = el fabricante no permite leerlo por ADB.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
            SubtleButton("Actualizar", actions.refreshMonitor, icon = AllThisIcons.Refresh)
        }
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, textAlign = TextAlign.End)
    }
}

// ---------------- Consola ----------------
private fun LazyListScope.console(state: DevState, actions: DevActions) {
    item {
        AllThisCard(Modifier.fillMaxWidth()) {
            Text("Consola de diagnóstico", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
            Text("Solo órdenes de lectura de esta lista. No hay shell libre.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                DiagCommand.entries.forEach { d -> Pill(d.label, Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button) { actions.runDiag(d) }) }
            }
        }
    }
    state.console?.let { (d, out) ->
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                Mono("$ ${d.command.text}")
                Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    Text(out.take(60_000), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp), color = AllThisColors.Ink)
                }
                if (out.length > 60_000) Text("(salida recortada)", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
        }
    }
}

// ---------------- Confirmaciones ----------------
@Composable
private fun ConfirmDialog(c: Confirm, state: DevState, actions: DevActions) {
    val (title, body, ok) = when (c) {
        is Confirm.ForceStop -> Triple("¿Forzar la detención?", "Se cerrará ${c.pkg} en el TV. Puede perder lo que no haya guardado.", "Detener")
        is Confirm.Uninstall -> Triple("¿Desinstalar?", "${c.pkg} se desinstalará del TV con sus datos. Es una app de usuario: podrás volver a instalarla.", "Desinstalar")
        is Confirm.Install -> Triple(
            "¿Instalar en el TV?",
            listOfNotNull(
                "Paquete: ${c.apk.pkg}", "Versión: ${c.apk.versionName ?: "?"} (${c.apk.versionCode})", "Tamaño: ${bytes(c.apk.sizeBytes)}",
                "Firma (SHA-256 del certificado): ${c.apk.certSha256 ?: "No disponible"}",
                c.apk.minSdk?.let { min -> val sdk = state.info?.sdk; if (sdk != null && sdk < min) "Atención: necesita Android API $min y el TV tiene API $sdk" else null },
                "Instala solo APK de fuentes en las que confíes.",
            ).joinToString("\n"),
            "Instalar",
        )
        Confirm.Reboot -> Triple("¿Reiniciar el TV?", "El TV se reiniciará ahora y la conexión se cortará.", "Reiniciar")
        is Confirm.ApplyPlan -> Triple("¿Aplicar el plan?", "Se desactivarán ${c.plan.steps.size} apps, una a una, comprobando cada cambio y parando al primer error. Todo se puede restaurar desde el historial.", "Aplicar")
        is Confirm.Restore -> Triple("¿Restaurar?", "Se volverán a activar ${c.packages.size} apps con «pm enable».", "Restaurar")
        is Confirm.Forget -> Triple(
            "¿Olvidar «${c.device.alias}»?",
            "Se borra del móvil la clave de AllThis para este equipo, así que su autorización deja de servir. El historial de optimización se conserva. " +
                "Para revocarlo también en el TV: Opciones de desarrollador › Revocar autorizaciones de depuración.",
            "Olvidar",
        )
    }
    AlertDialog(
        onDismissRequest = actions.dismissConfirm,
        title = { Text(title) },
        text = { Text(body, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = { TextButton(onClick = actions.confirm) { Text(ok, color = AllThisColors.SageDark) } },
        dismissButton = { TextButton(onClick = actions.dismissConfirm) { Text("Cancelar", color = AllThisColors.InkSoft) } },
    )
}

// ---------------- Utilidades ----------------
@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 4.dp))

@Composable
private fun Mono(text: String) = Text(text, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp), color = AllThisColors.SageDeep)

private fun bytes(b: Long): String = when {
    b >= 1L shl 30 -> String.format(Locale("es", "ES"), "%.1f GB", b / (1L shl 30).toDouble())
    b >= 1L shl 20 -> String.format(Locale("es", "ES"), "%.1f MB", b / (1L shl 20).toDouble())
    b >= 1L shl 10 -> "${b shr 10} KB"
    else -> "$b B"
}

private val dateFmt = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale("es", "ES"))
private fun dateTime(ms: Long) = dateFmt.format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))
