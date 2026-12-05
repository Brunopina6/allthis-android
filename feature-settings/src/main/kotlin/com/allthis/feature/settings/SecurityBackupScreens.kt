package com.allthis.feature.settings

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.backup.AutoBackup
import com.allthis.core.backup.BackupManifest
import com.allthis.core.common.modules.ModuleCatalog
import com.allthis.core.common.modules.ModuleStatus
import com.allthis.core.common.time.DateText
import com.allthis.core.data.AllThisData
import com.allthis.core.data.prefs.SecurityPrefs
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.formatBytes
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.security.AuthAvailability
import com.allthis.core.security.AuthResult
import com.allthis.core.security.DeviceAuth
import com.allthis.core.security.PasswordPolicy
import com.allthis.core.security.UnlockSession
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateTime = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.forLanguageTag("es"))
internal fun formatWhen(ms: Long): String = dateTime.format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

@Composable
private fun InfoRow(icon: ImageVector, container: Color, accent: Color, title: String, body: String) {
    Row(verticalAlignment = Alignment.Top) {
        IconBadge(icon, container, accent, size = 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
    }
}

// ------------------------------------------------------------------------------------------- copias

@Composable
fun BackupScreen(onBack: () -> Unit, restoreLocal: Boolean = false, vm: BackupViewModel = viewModel { BackupViewModel() }) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val hasPassword by vm.hasPassword.collectAsStateWithLifecycle()
    val local by vm.local.collectAsStateWithLifecycle()
    val canUndo by vm.canUndo.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val restore by vm.restore.collectAsStateWithLifecycle()
    var editPassword by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { vm.exportTo(it) }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.startRestore(RestoreSource.Picked(it)) } }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let(vm::setFolder) }

    LaunchedEffect(restoreLocal, local) {
        if (restoreLocal) local?.let { vm.startRestore(RestoreSource.Local(it.file)) }
    }

    SettingsScaffold("Copias de seguridad", onBack, AllThisIcons.Backup) {
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                val ok = s.lastSuccessAt
                InfoRow(
                    if (ok != null) AllThisIcons.CloudDone else AllThisIcons.Backup,
                    if (ok != null) AllThisColors.SageContainer else AllThisColors.PeachContainer,
                    if (ok != null) AllThisColors.SageDark else AllThisColors.Peach,
                    if (ok != null) "Última copia: ${formatWhen(ok)}" else "Todavía no hay ninguna copia",
                    if (ok != null) "Tamaño ${formatBytes(s.lastSizeBytes ?: 0)} · cifrada con tu contraseña de recuperación" +
                        (s.folderName?.let { " · también en «$it»" } ?: "")
                    else "Tus datos solo están en este teléfono. Si lo pierdes o desinstalas AllThis, se perderán.",
                )
                s.lastError?.let { e ->
                    Spacer(Modifier.height(10.dp))
                    Text("Último intento fallido${s.lastErrorAt?.let { " (${formatWhen(it)})" } ?: ""}: $e", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger)
                }
                if ((s.lastSizeBytes ?: 0) > AutoBackup.GOOGLE_BACKUP_LIMIT) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "La copia supera 25 MB: la copia de Google de Android no la guardará. Usa una carpeta adicional o exporta la copia.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.Peach,
                    )
                }
                busy?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.SageDark)
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp), color = AllThisColors.Sage, trackColor = AllThisColors.SageContainer)
                }
                msg?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.SageDeep)
                }
                Spacer(Modifier.height(12.dp))
                PrimaryButton("Hacer copia ahora", { vm.consumeMessage(); vm.backupNow() }, Modifier.fillMaxWidth(), enabled = hasPassword && busy == null, icon = AllThisIcons.Backup)
            }
        }
        item {
            FormSection("Contraseña de recuperación") {
                AllThisCard(Modifier.fillMaxWidth()) {
                    InfoRow(
                        AllThisIcons.Key, AllThisColors.LavenderContainer, AllThisColors.Lavender,
                        if (hasPassword) "Contraseña creada" else "Crea tu contraseña de recuperación",
                        "Cifra todas tus copias. Sirve en cualquier teléfono. Si la olvidas, nadie —tampoco AllThis— podrá abrir tus copias. Apúntala en un lugar seguro.",
                    )
                    if (editPassword || !hasPassword) {
                        PasswordForm(onSave = { p, c -> vm.setPassword(p, c).also { if (it == null) editPassword = false } }, onCancel = if (hasPassword) ({ editPassword = false }) else null)
                    } else {
                        SubtleButton("Cambiar contraseña", { editPassword = true }, icon = AllThisIcons.Edit)
                        Text("Las copias anteriores seguirán necesitando la contraseña con la que se hicieron.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    }
                }
            }
        }
        item {
            FormSection("Copia automática") {
                SwitchRow("Copia automática", s.autoEnabled, vm::setAuto, subtitle = if (hasPassword) "Se hace sola con batería suficiente" else "Necesita la contraseña de recuperación", enabled = hasPassword)
                if (s.autoEnabled) {
                    Text("Frecuencia", style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(6.dp))
                    ChoiceChips(listOf(1, 7), s.frequencyDays, { if (it == 1) "Diaria" else "Semanal" }, vm::setFrequency)
                    SwitchRow("Solo con Wi-Fi", s.wifiOnly, vm::setWifiOnly, subtitle = "Útil si la carpeta adicional se sincroniza con la nube")
                }
                HorizontalDivider(color = AllThisColors.Outline)
                NavRow(
                    AllThisIcons.FolderOpen, if (s.folderName != null) "Carpeta adicional: ${s.folderName}" else "Carpeta adicional (opcional)",
                    if (s.folderName != null) "Guarda las ${s.keep} copias más recientes" else "Tarjeta SD, Descargas o una carpeta sincronizada",
                    AllThisColors.BlueContainer, AllThisColors.Blue,
                ) { folderLauncher.launch(null) }
                if (s.folderName != null) {
                    Text("Copias que se conservan", style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(6.dp))
                    ChoiceChips(listOf(3, 5, 10), s.keep, { "$it" }, vm::setKeep)
                    SubtleButton("Dejar de usar esta carpeta", vm::removeFolder, color = AllThisColors.Danger, icon = AllThisIcons.Close)
                }
            }
        }
        item {
            FormSection("Exportar y restaurar") {
                NavRow(AllThisIcons.Export, "Exportar copia…", "Elige dónde guardarla: Google Drive, el ordenador, un USB…", AllThisColors.SageContainer, AllThisColors.SageDark) {
                    if (!hasPassword) vm.consumeMessage().also { editPassword = true } else exportLauncher.launch(AutoBackup.fileName(System.currentTimeMillis()))
                }
                HorizontalDivider(color = AllThisColors.Outline)
                NavRow(AllThisIcons.Restore, "Restaurar desde un archivo…", "Copia .allthis de este u otro teléfono", AllThisColors.PeachContainer, AllThisColors.Peach) { openLauncher.launch(arrayOf("*/*")) }
                local?.let { l ->
                    HorizontalDivider(color = AllThisColors.Outline)
                    NavRow(AllThisIcons.Restore, "Restaurar la última copia de este móvil", "Hecha el ${formatWhen(l.createdAt)} · ${formatBytes(l.sizeBytes)}", AllThisColors.TealContainer, AllThisColors.Teal) {
                        vm.startRestore(RestoreSource.Local(l.file))
                    }
                }
                if (canUndo) {
                    HorizontalDivider(color = AllThisColors.Outline)
                    NavRow(AllThisIcons.Undo, "Deshacer la última restauración", "Vuelve a los datos que tenías justo antes", AllThisColors.YellowContainer, AllThisColors.Yellow, vm::undo)
                }
            }
        }
        item {
            FormSection("Google") {
                AllThisCard(Modifier.fillMaxWidth()) {
                    InfoRow(
                        AllThisIcons.CloudDone, AllThisColors.BlueContainer, AllThisColors.Blue, "Copia de Google de Android",
                        "Si la copia de seguridad de Google está activada en el teléfono, Android guarda la última copia cifrada de AllThis (hasta 25 MB) " +
                            "y la devuelve al reinstalar o al estrenar teléfono con la misma cuenta. AllThis te ofrecerá restaurarla con tu contraseña. " +
                            "Google solo recibe el archivo cifrado.",
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Conexión directa con tu Google Drive (iniciar sesión dentro de AllThis): pendiente. Mientras tanto, «Exportar copia…» permite elegir Google Drive como destino.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted,
                    )
                }
            }
        }
    }

    RestoreDialogs(restore, vm)
}

@Composable
private fun PasswordForm(onSave: (String, String) -> String?, onCancel: (() -> Unit)?) {
    var p by remember { mutableStateOf("") }
    var c by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AllThisTextField(p, { p = it; error = null }, "Contraseña", password = true, supporting = "Mínimo ${PasswordPolicy.MIN_LENGTH} caracteres. Mejor una frase que recuerdes")
        AllThisTextField(c, { c = it; error = null }, "Repite la contraseña", password = true, isError = error != null, supporting = error)
        Row {
            PrimaryButton("Guardar contraseña", { error = onSave(p, c); if (error == null) { p = ""; c = "" } }, icon = AllThisIcons.Key)
            onCancel?.let { SubtleButton("Cancelar", it) }
        }
    }
}

@Composable
private fun ManifestSummary(m: BackupManifest) {
    val parts = listOf(
        "events" to "acontecimientos", "tasks" to "tareas", "notes" to "notas", "documents" to "documentos", "inbox_items" to "ideas en la bandeja",
        "family_members" to "personas de la familia", "family_event_links" to "fechas familiares", "fin_transactions" to "movimientos",
        "work_days" to "días de trabajo", "vehicles" to "vehículos", "shopping_items" to "productos de la compra", "health_meds" to "medicamentos",
        "home_items" to "cosas del hogar", "orders" to "pedidos", "routines" to "rutinas", "qr_history" to "códigos QR",
    ).mapNotNull { (t, label) -> m.count(t).takeIf { it > 0 }?.let { "$it $label" } }
    Text("Copia del ${formatWhen(m.createdAt)}", style = MaterialTheme.typography.titleMedium)
    Text(
        (parts.ifEmpty { listOf("Sin datos") } + listOf("${m.fileCount} archivos (${formatBytes(m.totalBytes)})")).joinToString(" · "),
        style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft,
    )
    if (m.missingFiles > 0) Text("${m.missingFiles} archivos ya faltaban cuando se hizo la copia.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Peach)
}

@Composable
private fun RestoreDialogs(state: RestoreState, vm: BackupViewModel) {
    when (state) {
        RestoreState.Idle -> Unit
        is RestoreState.AskPassword -> {
            var p by remember(state) { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = vm::cancelRestore,
                icon = { Icon(AllThisIcons.Key, null, tint = AllThisColors.SageDark) },
                title = { Text("Contraseña de la copia") },
                text = {
                    Column {
                        Text("Escribe la contraseña de recuperación con la que se hizo la copia. Primero se comprobará entera; no se cambiará nada todavía.", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(10.dp))
                        AllThisTextField(p, { p = it }, "Contraseña", password = true, isError = state.error != null, supporting = state.error)
                    }
                },
                confirmButton = { TextButton({ vm.verify(state.source, p) }, enabled = p.isNotEmpty()) { Text("Comprobar copia") } },
                dismissButton = { TextButton(vm::cancelRestore) { Text("Cancelar") } },
            )
        }
        RestoreState.Verifying -> ProgressDialog("Comprobando la copia…", null)
        is RestoreState.Confirm -> AlertDialog(
            onDismissRequest = vm::cancelRestore,
            icon = { Icon(AllThisIcons.Restore, null, tint = AllThisColors.SageDark) },
            title = { Text("Copia correcta") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ManifestSummary(state.manifest)
                    Text(
                        if (state.replacesData) "Tus datos actuales se sustituirán por los de la copia. Antes se guardará automáticamente una copia de lo que tienes ahora para poder deshacerlo."
                        else "AllThis está vacío en este teléfono: se recuperará todo el contenido de la copia.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text("Los permisos (avisos, alarmas exactas, huella) se vuelven a pedir en este teléfono.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            },
            confirmButton = { TextButton({ vm.confirmRestore(state) }) { Text(if (state.replacesData) "Sustituir y restaurar" else "Restaurar") } },
            dismissButton = { TextButton(vm::cancelRestore) { Text("Cancelar") } },
        )
        is RestoreState.Running -> ProgressDialog(state.progress.step, state.progress.fraction)
        is RestoreState.Done -> AlertDialog(
            onDismissRequest = vm::cancelRestore,
            icon = { Icon(AllThisIcons.CloudDone, null, tint = AllThisColors.SageDark) },
            title = { Text("Datos restaurados") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ManifestSummary(state.manifest)
                    Text("Las alarmas se han vuelto a programar." + if (state.safetyCopy) " Si algo no es como esperabas, usa «Deshacer la última restauración»." else "", style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = { TextButton(vm::cancelRestore) { Text("Hecho") } },
        )
        is RestoreState.Failed -> AlertDialog(
            onDismissRequest = vm::cancelRestore,
            icon = { Icon(AllThisIcons.Warning, null, tint = AllThisColors.Danger) },
            title = { Text("No se ha restaurado") },
            text = { Text(state.message + "\n\nTus datos actuales no han cambiado.") },
            confirmButton = { TextButton(vm::cancelRestore) { Text("Entendido") } },
        )
    }
}

@Composable
private fun ProgressDialog(text: String, fraction: Float?) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(text) },
        text = {
            if (fraction == null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = AllThisColors.Sage, trackColor = AllThisColors.SageContainer)
            else LinearProgressIndicator({ fraction }, Modifier.fillMaxWidth(), color = AllThisColors.Sage, trackColor = AllThisColors.SageContainer)
        },
        confirmButton = {},
    )
}

// ------------------------------------------------------------------------------------------- seguridad

class SecurityViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    val prefs: StateFlow<SecurityPrefs> = data.security.prefs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SecurityPrefs())
    fun setAppLock(v: Boolean) = viewModelScope.launch { data.security.setAppLock(v); if (v) UnlockSession.unlock(UnlockSession.APP) }
    fun setLockAfter(s: Int) = viewModelScope.launch { data.security.setLockAfter(s) }
    fun setSecureWindow(v: Boolean) = viewModelScope.launch { data.security.setSecureWindow(v) }
    fun setModule(id: String, v: Boolean) = viewModelScope.launch { data.security.setModuleProtected(id, v); if (v) UnlockSession.lock(id) }
}

@Composable
fun SecurityScreen(onBack: () -> Unit, vm: SecurityViewModel = viewModel { SecurityViewModel() }) {
    val context = LocalContext.current
    val p by vm.prefs.collectAsStateWithLifecycle()
    val tick = rememberResumeTick()
    val availability = remember(tick) { DeviceAuth.availability(context) }
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }

    /** Cambiar una protección exige demostrar que eres el dueño del teléfono. */
    fun guarded(title: String, action: () -> Unit) {
        val activity = DeviceAuth.findActivity(context) ?: return
        scope.launch {
            when (val r = DeviceAuth.authenticate(activity, title)) {
                AuthResult.Success -> { error = null; action() }
                AuthResult.Cancelled -> Unit
                is AuthResult.Error -> error = r.message
            }
        }
    }

    SettingsScaffold("Seguridad y privacidad", onBack, AllThisIcons.Fingerprint) {
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                val secure = availability != AuthAvailability.NOT_SECURE
                InfoRow(
                    if (secure) AllThisIcons.Fingerprint else AllThisIcons.Warning,
                    if (secure) AllThisColors.SageContainer else AllThisColors.PeachContainer,
                    if (secure) AllThisColors.SageDark else AllThisColors.Peach,
                    availability.label,
                    if (secure) "AllThis usará este método para desbloquear la app, los módulos protegidos y la bóveda."
                    else "Configura un PIN, patrón o huella en el teléfono para poder proteger AllThis.",
                )
                if (!secure) SubtleButton("Abrir ajustes de seguridad", {
                    runCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }, icon = AllThisIcons.Settings)
                error?.let { Text(it, color = AllThisColors.Danger, style = MaterialTheme.typography.bodySmall) }
            }
        }
        item {
            FormSection("Bloqueo de AllThis") {
                val secure = availability != AuthAvailability.NOT_SECURE
                SwitchRow("Pedir huella al abrir", p.appLock, { v -> guarded(if (v) "Activar bloqueo" else "Desactivar bloqueo") { vm.setAppLock(v) } }, enabled = secure,
                    subtitle = "Huella, rostro o el bloqueo de pantalla del teléfono")
                if (p.appLock) {
                    Text("Volver a bloquear tras", style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(6.dp))
                    ChoiceChips(listOf(0, 60, 300, 900), p.lockAfterSeconds, { if (it == 0) "Al salir" else "${it / 60} min" }, vm::setLockAfter)
                }
                SwitchRow("Ocultar en apps recientes", p.secureWindow, vm::setSecureWindow, subtitle = "Oculta la vista previa y bloquea capturas de pantalla dentro de AllThis")
            }
        }
        item {
            FormSection("Proteger módulos con huella") {
                Text("Se pide al abrir el módulo, aunque AllThis esté desbloqueado.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                val secure = availability != AuthAvailability.NOT_SECURE
                ModuleCatalog.all.filter { it.showOnHome && it.status != ModuleStatus.PLANNED }.forEach { m ->
                    val on = m.id in p.protectedModules
                    SwitchRow(m.name, on, { v -> if (v) vm.setModule(m.id, true) else guarded("Quitar protección de ${m.name}") { vm.setModule(m.id, false) } }, enabled = secure || on)
                }
            }
        }
        item {
            FormSection("Bóveda") {
                AllThisCard(Modifier.fillMaxWidth()) {
                    InfoRow(
                        AllThisIcons.Vault, AllThisColors.LavenderContainer, AllThisColors.Lavender, "Bóveda privada",
                        "En Archivos → Bóveda. Los documentos se guardan cifrados con una clave del teléfono, no aparecen en el buscador ni en las listas y siempre piden huella.",
                    )
                    Spacer(Modifier.height(6.dp))
                    Row { Pill("AES-256", container = AllThisColors.SageContainer, content = AllThisColors.SageDeep); Spacer(Modifier.width(6.dp)); Pill("Android Keystore", container = AllThisColors.BlueContainer, content = AllThisColors.Blue) }
                }
            }
        }
    }
}
