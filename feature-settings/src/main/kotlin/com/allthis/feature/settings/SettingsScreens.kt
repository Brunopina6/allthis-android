package com.allthis.feature.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.alarms.Alarms
import com.allthis.core.common.modules.HomeTiles
import com.allthis.core.common.modules.ModuleCatalog
import com.allthis.core.common.modules.NodeIds
import com.allthis.core.common.modules.NodeKind
import com.allthis.core.common.modules.NodePermission
import com.allthis.core.data.repository.DiagnosticEntry
import com.allthis.core.common.modules.NodeTree
import com.allthis.core.common.modules.ModuleStatus
import com.allthis.core.common.time.DateText
import com.allthis.core.data.prefs.HomeSection
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisMark
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.TimePill
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.notifications.AllThisNotifications

@Composable
internal fun SettingsScaffold(title: String, onBack: (() -> Unit)?, icon: ImageVector? = null, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize().background(AllThisColors.Background).statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item { ScreenTopBar(title, onBack, icon = icon) }
        content()
    }
}

@Composable
internal fun NavRow(icon: ImageVector, title: String, subtitle: String, container: Color, accent: Color, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).pressable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBadge(icon, container, accent, size = 42.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
        Icon(AllThisIcons.Arrow, null, tint = AllThisColors.InkMuted)
    }
}

data class SettingsActions(
    val openCustomize: () -> Unit = {},
    val openModules: () -> Unit = {},
    val openPermissions: () -> Unit = {},
    val openDiagnostics: () -> Unit = {},
    val openBackup: () -> Unit = {},
    val openSecurity: () -> Unit = {},
    val openPlaces: () -> Unit = {},
)

@Composable
fun SettingsScreen(onBack: (() -> Unit)?, actions: SettingsActions, versionName: String, vm: SettingsViewModel = viewModel { SettingsViewModel() }) {
    val p by vm.prefs.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    SettingsScaffold("Perfil y ajustes", onBack, AllThisIcons.Profile) {
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                val classic = com.allthis.core.designsystem.theme.ThemeState.current.layout == com.allthis.core.designsystem.theme.HomeLayout.CLASSIC
                if (classic) Row(verticalAlignment = Alignment.CenterVertically) {
                    AllThisMark(size = 48.dp)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        com.allthis.core.designsystem.component.AllThisName(fontSize = 40.sp)
                        Text("Menos en tu mente, más en tu vida.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                        Text("Versión $versionName · datos solo en este dispositivo", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
                    }
                } else Column {
                    // En los temas nuevos, el mismo logotipo que en Inicio.
                    com.allthis.core.designsystem.component.AllThisThemeBrand(markSize = 32.dp, fontSize = 26.sp)
                    Spacer(Modifier.size(6.dp))
                    Text("Menos en tu mente, más en tu vida.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                    Text("Versión $versionName · datos solo en este móvil", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted, maxLines = 1)
                }
            }
        }
        item {
            ProfileSection(p, vm)
        }
        item {
            ThemeSection(p, vm)
        }
        item {
            FormSection("Organización") {
                NavRow(AllThisIcons.Tune, "Personalizar inicio", "Ordena, oculta tarjetas y accesos", AllThisColors.SageContainer, AllThisColors.SageDark, actions.openCustomize)
                HorizontalDivider(color = AllThisColors.Outline)
                NavRow(AllThisIcons.Star, "Módulos", "Activa solo lo que necesitas", AllThisColors.LavenderContainer, AllThisColors.Lavender, actions.openModules)
                HorizontalDivider(color = AllThisColors.Outline)
                NavRow(AllThisIcons.Lock, "Centro de permisos", "Qué usa AllThis y para qué", AllThisColors.BlueContainer, AllThisColors.Blue, actions.openPermissions)
                HorizontalDivider(color = AllThisColors.Outline)
                NavRow(AllThisIcons.Place, "Lugares y domicilio", "Casa, aviso al salir y recordatorios por ubicación", AllThisColors.PinkContainer, AllThisColors.Pink, actions.openPlaces)
            }
        }
        item {
            FormSection("Seguridad y copias") {
                NavRow(AllThisIcons.Backup, "Copias de seguridad", "Cifradas, automáticas y restaurables", AllThisColors.SageContainer, AllThisColors.SageDark, actions.openBackup)
                HorizontalDivider(color = AllThisColors.Outline)
                NavRow(AllThisIcons.Fingerprint, "Seguridad y privacidad", "Bloqueo con huella, módulos protegidos, bóveda", AllThisColors.LavenderContainer, AllThisColors.Lavender, actions.openSecurity)
            }
        }
        item {
            FormSection("Apariencia y movimiento") {
                SwitchRow("Animaciones", p.animationsEnabled, vm::setAnimations, subtitle = "Líquido, brillos y transiciones. Desactívalas para reducir el movimiento")
                SwitchRow("Burbujas en las cápsulas", p.bubblesEnabled, vm::setBubbles, enabled = p.animationsEnabled)
                SwitchRow("Respuesta háptica", p.hapticsEnabled, vm::setHaptics)
                SwitchRow("Mostrar segundos en las cuentas atrás", p.showSeconds, vm::setSeconds)
            }
        }
        item {
            FormSection("Avisos") {
                Text("Duración de «Posponer»", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.size(8.dp))
                ChoiceChips(listOf(5, 10, 15, 30, 60), p.snoozeMinutes, { "$it min" }, vm::setSnooze)
                Spacer(Modifier.size(8.dp))
                SwitchRow("Ocultar contenido en pantalla bloqueada", p.hideSensitiveOnLockScreen, vm::setHideSensitive, subtitle = "Las notificaciones muestran solo «AllThis» hasta desbloquear")
                SwitchRow("Horas de descanso", p.quietEnabled, { vm.setQuietHours(it, p.quietStart, p.quietEnd) },
                    subtitle = "Los recordatorios que insisten no repiten en esta franja. El primer aviso de cada tarea sí suena a su hora")
                if (p.quietEnabled) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("De", style = MaterialTheme.typography.bodyLarge)
                    TimePill(p.quietStart, { vm.setQuietHours(true, it, p.quietEnd) }, title = "Empieza el descanso")
                    Text("a", style = MaterialTheme.typography.bodyLarge)
                    TimePill(p.quietEnd, { vm.setQuietHours(true, p.quietStart, it) }, title = "Acaba el descanso")
                }
            }
        }
        item {
            FormSection("Datos") {
                Text("Los datos de ejemplo se marcan como tales y nunca se mezclan con los tuyos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                Row {
                    SubtleButton("Añadir ejemplos", vm::loadDemo, icon = AllThisIcons.Add)
                    SubtleButton("Eliminar ejemplos", vm::removeDemo, color = AllThisColors.Danger, icon = AllThisIcons.Delete)
                }
                NavRow(AllThisIcons.Diagnostics, "Diagnóstico", "Estado de nodos, alarmas y registros técnicos", AllThisColors.PeachContainer, AllThisColors.Peach, actions.openDiagnostics)
                msg?.let { Text(it, color = AllThisColors.SageDark, style = MaterialTheme.typography.bodyMedium) }
            }
        }
        item {
            FormSection("Privacidad") {
                Text(
                    "AllThis funciona sin conexión, sin publicidad y sin rastreadores. Tus datos se guardan en este teléfono. " +
                        "Ninguna información se envía a servidores de AllThis. Las copias se cifran en el teléfono con tu contraseña antes de guardarse en cualquier sitio.",
                    style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft,
                )
            }
        }
    }
}

@Composable
fun CustomizeHomeScreen(onBack: () -> Unit, vm: SettingsViewModel = viewModel { SettingsViewModel() }) {
    val p by vm.prefs.collectAsStateWithLifecycle()
    SettingsScaffold("Personalizar inicio", onBack, AllThisIcons.Tune) {
        item {
            FormSection("Modo sencillo") {
                SwitchRow("Modo sencillo", p.simpleMode, vm::setSimpleMode,
                    subtitle = "Inicio muestra solo los apartados básicos que elijas, cada uno a un toque. Todo lo demás sigue en su sitio y no se borra nada")
                if (p.simpleMode) {
                    Text("Apartados en Inicio", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
                    HomeTiles.simpleChoices(p.disabledModules).forEach { n ->
                        SwitchRow(n.name, n.id in p.simpleNodes, { on -> vm.setSimpleNode(p.simpleNodes, n.id, on) })
                    }
                }
            }
        }
        item {
            FormSection("Tarjetas de la pantalla principal") {
                p.homeOrder.forEachIndexed { i, s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            SwitchRow(s.label, s !in p.hiddenSections, { v -> vm.setSectionHidden(s, !v) })
                        }
                        ArrowButtons(i > 0, i < p.homeOrder.lastIndex, { vm.moveSection(s, -1) }, { vm.moveSection(s, 1) })
                    }
                }
                Text("«Cuentas atrás destacadas» muestra los acontecimientos que fijes.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
        }
        item {
            val tiles = HomeTiles.build(p.disabledModules, p.pinnedNodes, p.tileOrder)
            if (p.simpleMode) return@item
            val ids = tiles.map { it.id }
            FormSection("Orden de los accesos") {
                tiles.forEachIndexed { i, t ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(t.node.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        if (t.pinned) {
                            Box(Modifier.size(36.dp).clip(CircleShape).pressable { vm.setPinned(t.id, false) }, contentAlignment = Alignment.Center) {
                                Icon(AllThisIcons.Close, "Quitar de Inicio", tint = AllThisColors.InkSoft)
                            }
                        }
                        ArrowButtons(i > 0, i < tiles.lastIndex, { vm.moveTile(ids, t.id, -1) }, { vm.moveTile(ids, t.id, 1) })
                    }
                }
                Text("Inicio muestra las áreas principales. Dentro de cada una puedes fijar un apartado (p. ej. Gasolineras) con la chincheta. " +
                    "Para ocultar un área, desactiva sus módulos en «Módulos».", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
        }
    }
}

@Composable
private fun ArrowButtons(up: Boolean, down: Boolean, onUp: () -> Unit, onDown: () -> Unit) {
    Row {
        Box(Modifier.size(36.dp).clip(CircleShape).pressable(enabled = up, onClick = onUp), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.KeyboardArrowUp, "Subir", tint = if (up) AllThisColors.Ink else AllThisColors.Outline) }
        Box(Modifier.size(36.dp).clip(CircleShape).pressable(enabled = down, onClick = onDown), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.KeyboardArrowDown, "Bajar", tint = if (down) AllThisColors.Ink else AllThisColors.Outline) }
    }
}

@Composable
fun ModulesScreen(onBack: () -> Unit, vm: SettingsViewModel = viewModel { SettingsViewModel() }) {
    val p by vm.prefs.collectAsStateWithLifecycle()
    SettingsScaffold("Módulos", onBack, AllThisIcons.Star) {
        item {
            Text("Desactivar un módulo lo oculta, pero nunca borra su información.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
        }
        // Agrupados por nodo principal (área). Un módulo puede dar servicio a varios apartados (p. ej. Movilidad → Gasolineras, Garaje…).
        val areas = NodeTree.homeAreas + listOfNotNull(NodeTree.byId(NodeIds.AREA_SYSTEM))
        areas.forEach { area ->
            val mods = ModuleCatalog.all.filter { (NodeTree.areaOfModule(it.id) ?: NodeIds.AREA_SYSTEM) == area.id }
            val planned = NodeTree.children(area.id).filter { it.status == ModuleStatus.PLANNED }
            if (mods.isEmpty() && planned.isEmpty()) return@forEach
            item(key = "area-${area.id}") {
                Text(area.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp))
            }
            items(mods, key = { it.id }) { m ->
                val parts = NodeTree.nodesOfModule(m.id).filter { it.kind == NodeKind.SUBNODE }.map { it.name }
                AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                    SwitchRow(
                        m.name, m.id !in p.disabledModules, { v -> vm.setModule(m.id, v) },
                        subtitle = (if (parts.size > 1) "Incluye: " + parts.joinToString(", ") + "\n" else "") +
                            "${m.status.label} · fase ${m.phase} · ${m.diagnosticId}" + if (!m.canDisable) " · esencial" else "",
                        enabled = m.canDisable,
                    )
                }
            }
            if (planned.isNotEmpty()) item(key = "planned-${area.id}") {
                Text("Próximamente: " + planned.joinToString(", ") { it.name }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
        }
    }
}

/** Re-evalúa al volver de los ajustes del sistema. */
@Composable
internal fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return tick
}

private data class PermissionInfo(val title: String, val purpose: String, val granted: Boolean, val action: (() -> Unit)?)

@Composable
fun PermissionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val tick = rememberResumeTick()
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val items = remember(tick) { permissionInfos(context) { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) } }
    SettingsScaffold("Centro de permisos", onBack, AllThisIcons.Lock) {
        item { Text("AllThis pide cada permiso solo cuando activas la función que lo necesita. Denegar uno no impide usar el resto.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft) }
        items(items) { pi ->
            AllThisCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(pi.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Pill(if (pi.granted) "Concedido" else "Pendiente", container = if (pi.granted) AllThisColors.SageContainer else AllThisColors.PeachContainer, content = if (pi.granted) AllThisColors.SageDeep else AllThisColors.Peach)
                }
                Text(pi.purpose, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
                if (!pi.granted && pi.action != null) SubtleButton("Conceder", pi.action, icon = AllThisIcons.Arrow)
            }
        }
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("Lo que AllThis no necesita", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Cámara: el escáner y el lector QR son de Google Play Services y no requieren permiso. " +
                        "Fotos y archivos: se usa el selector del sistema, solo ves y compartes lo que eliges. " +
                        "Micrófono: el dictado usa el reconocedor de voz del sistema. " +
                        "Contactos y calendario del sistema: no se usan en esta versión. " +
                        "Internet: solo para descargar precios oficiales de gasolineras, puntos de recarga y mapas de OpenStreetMap; tus datos no se envían a ningún servidor.",
                    style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("Xiaomi, Redmi y otros fabricantes", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Algunas capas (MIUI/HyperOS, EMUI, One UI…) restringen apps en segundo plano. Si un aviso no llega, en Ajustes del sistema → Apps → AllThis: " +
                        "activa «Inicio automático» y en «Ahorro de batería» elige «Sin restricciones». No desactives protecciones que no sean necesarias.",
                    style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp),
                )
                SubtleButton("Abrir ajustes de la app", {
                    runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }, icon = AllThisIcons.Settings)
            }
        }
    }
}

/** Si un permiso de [NodePermission] está concedido ahora mismo. */
internal fun nodePermissionGranted(context: Context, p: NodePermission): Boolean {
    fun has(perm: String) = context.checkSelfPermission(perm) == android.content.pm.PackageManager.PERMISSION_GRANTED
    return when (p) {
        NodePermission.NOTIFICATIONS -> AllThisNotifications.canPost(context)
        NodePermission.EXACT_ALARMS -> Alarms.canScheduleExact(context)
        NodePermission.LOCATION -> has(Manifest.permission.ACCESS_FINE_LOCATION) || has(Manifest.permission.ACCESS_COARSE_LOCATION)
        NodePermission.BACKGROUND_LOCATION -> Build.VERSION.SDK_INT < 29 || has(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        NodePermission.NOTIFICATION_LISTENER -> androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        NodePermission.DEVICE_LOCK -> com.allthis.core.security.DeviceAuth.availability(context) != com.allthis.core.security.AuthAvailability.NOT_SECURE
        NodePermission.MEDIA -> if (Build.VERSION.SDK_INT >= 33) has("android.permission.READ_MEDIA_IMAGES") || has("android.permission.READ_MEDIA_VIDEO") || has("android.permission.READ_MEDIA_AUDIO")
            else has(Manifest.permission.READ_EXTERNAL_STORAGE)
        NodePermission.USAGE_ACCESS -> runCatching {
            val ops = context.getSystemService(Context.APP_OPS_SERVICE) as android.app.AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName)
            else @Suppress("DEPRECATION") ops.checkOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName)
            mode == android.app.AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
        // Antes de Android 12 el Bluetooth no necesita permiso en tiempo de ejecución.
        NodePermission.BLUETOOTH -> Build.VERSION.SDK_INT < 31 || has(Manifest.permission.BLUETOOTH_CONNECT)
    }
}

/**
 * Centro de diagnóstico por nodos: árbol área → subnodo con estado, activación, versión, errores recientes y permisos que faltan.
 * Los errores se cuentan con el código del subnodo y con el del módulo que lo implementa (sin textos del usuario).
 */
@Composable
internal fun NodeDiagnostics(disabled: Set<String>, logs: List<DiagnosticEntry>, mono: androidx.compose.ui.text.TextStyle, granted: Map<NodePermission, Boolean>) {
    val errors = logs.filter { it.level == "ERROR" }.groupingBy { it.node }.eachCount()
    val subs = NodeTree.all.filter { it.kind == NodeKind.SUBNODE }
    FormSection("Nodos") {
        Text(
            "${NodeTree.all.count { it.kind == NodeKind.AREA }} áreas · ${subs.size} subnodos (${subs.count { it.usable }} disponibles, " +
                "${subs.count { it.status == ModuleStatus.PLANNED }} previstos) · ${NodeTree.all.count { it.kind == NodeKind.SERVICE }} servicios",
            style = mono,
        )
        (NodeTree.homeAreas + listOfNotNull(NodeTree.byId(NodeIds.AREA_SYSTEM))).forEach { area ->
            Text("${area.code} ${area.name}", style = mono.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(top = 6.dp))
            NodeTree.children(area.id).forEach { n ->
                val on = n.moduleId == null || n.moduleId !in disabled
                val state = when {
                    n.status == ModuleStatus.PLANNED -> "PREVISTO"
                    on -> "ON"
                    else -> "OFF"
                }
                val moduleCode = n.moduleId?.let { ModuleCatalog.byId(it)?.diagnosticId }
                val err = (errors[n.code] ?: 0) + (moduleCode?.takeIf { it != n.code }?.let { errors[it] } ?: 0)
                val missing = NodeTree.permissionsOf(n.id).filter { granted[it] == false }
                Text(
                    "  ${n.code.padEnd(9)} ${state.padEnd(8)} ${n.version.ifBlank { "-" }.padEnd(6)} ${n.name}" +
                        (if (err > 0) "  · $err error(es)" else "") +
                        (if (missing.isNotEmpty() && n.status != ModuleStatus.PLANNED) "  · falta: " + missing.joinToString { it.label } else ""),
                    style = mono,
                    color = if (err > 0) AllThisColors.Danger else if (n.status == ModuleStatus.PLANNED) AllThisColors.InkMuted else AllThisColors.Ink,
                )
            }
        }
    }
}

private fun permissionInfos(context: Context, requestNotif: () -> Unit): List<PermissionInfo> {
    val start = { i: Intent? -> { i?.let { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }; Unit } }
    val pm = context.getSystemService(PowerManager::class.java)
    return listOf(
        PermissionInfo(
            "Notificaciones", "Para avisarte de tus acontecimientos, tareas y recordatorios.",
            AllThisNotifications.canPost(context),
            if (Build.VERSION.SDK_INT >= 33) requestNotif else start(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)),
        ),
        PermissionInfo(
            "Alarmas y recordatorios exactos", "Para que los avisos suenen a la hora exacta. Sin él Android puede retrasarlos unos minutos.",
            Alarms.canScheduleExact(context), start(Alarms.exactAlarmSettingsIntent(context)),
        ),
        PermissionInfo(
            "Alarma a pantalla completa", "Para mostrar la alarma sobre la pantalla bloqueada (Android 14+ lo limita).",
            Alarms.canUseFullScreen(context), start(Alarms.fullScreenSettingsIntent(context)),
        ),
        PermissionInfo(
            "Ubicación (opcional)", "Para buscar gasolineras y puntos de recarga cerca y fijar tu domicilio. Solo una lectura cuando lo pides; nunca se guarda tu recorrido.",
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
                context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED,
            start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))),
        ),
        PermissionInfo(
            "Ubicación «todo el tiempo» (opcional)", "Solo para el aviso al salir de casa y los recordatorios por ubicación con la app cerrada (geovallas de Android).",
            Build.VERSION.SDK_INT < 29 || context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED,
            start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))),
        ),
        PermissionInfo(
            "Huella o bloqueo de pantalla", "Para el bloqueo de AllThis, los módulos protegidos y la bóveda. Lo gestiona Android; AllThis nunca ve tu huella.",
            com.allthis.core.security.DeviceAuth.availability(context) != com.allthis.core.security.AuthAvailability.NOT_SECURE,
            start(Intent(Settings.ACTION_SECURITY_SETTINGS)),
        ),
        PermissionInfo(
            "Acceso a notificaciones (opcional)",
            "Solo para la detección automática de gastos con los avisos de tu banco. Primero actívala en Finanzas → Detección automática, " +
                "donde eliges qué apps se leen. Sin tu consentimiento AllThis ni siquiera aparece en esta lista de Android.",
            androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName),
            start(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)),
        ),
        PermissionInfo(
            "Sin restricciones de batería (opcional)", "Mejora la puntualidad en móviles con ahorro de batería agresivo. No es obligatorio.",
            pm.isIgnoringBatteryOptimizations(context.packageName), start(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)),
        ),
    )
}

@Composable
fun DiagnosticsScreen(onBack: () -> Unit, versionName: String, vm: SettingsViewModel = viewModel { SettingsViewModel() }) {
    val context = LocalContext.current
    val snap by vm.snapshot.collectAsStateWithLifecycle()
    val logs by vm.logs.collectAsStateWithLifecycle()
    val p by vm.prefs.collectAsStateWithLifecycle()
    val tick = rememberResumeTick()
    LaunchedEffect(tick) { vm.refreshDiagnostics() }
    val mono = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
    SettingsScaffold("Diagnóstico", onBack, AllThisIcons.Diagnostics) {
        item {
            FormSection("Sistema") {
                Text("Versión: $versionName · BD v${snap.dbVersion} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", style = mono)
                Text("Dispositivo: ${Build.MANUFACTURER} ${Build.MODEL}", style = mono)
                Text("Alarmas exactas: ${if (Alarms.canScheduleExact(context)) "sí" else "NO"} · Notificaciones: ${if (AllThisNotifications.canPost(context)) "sí" else "NO"}", style = mono)
                Text("Eventos: ${snap.events} (activos ${snap.activeEvents}) · Tareas: ${snap.tasks} · Notas: ${snap.notes}", style = mono)
            }
        }
        item {
            NodeDiagnostics(p.disabledModules, logs, mono, remember(tick) { NodePermission.entries.associateWith { nodePermissionGranted(context, it) } })
        }
        item {
            FormSection("Próximos avisos programados (${snap.planned.size})") {
                if (snap.planned.isEmpty()) Text("Ninguno", style = mono)
                snap.planned.take(15).forEach { t ->
                    val d = DateText.local(t.triggerAt)
                    Text("evento #${t.eventId} aviso #${t.alertId} ciclo ${t.cycleIndex} → ${d.toLocalDate()} ${DateText.time(d)} ${t.mode}", style = mono)
                }
                SubtleButton("Reprogramar todas las alarmas", vm::rescheduleAll, icon = AllThisIcons.Repeat)
            }
        }
        item {
            FormSection("Registro técnico (sin datos personales)") {
                if (logs.isEmpty()) Text("Vacío", style = mono)
                logs.take(40).forEach { l ->
                    val d = DateText.local(l.at)
                    Text("${d.toLocalDate()} ${DateText.time(d)} ${l.level.padEnd(5)} ${l.node} ${l.message}", style = mono, color = if (l.level == "ERROR") AllThisColors.Danger else AllThisColors.Ink)
                }
            }
        }
    }
}
