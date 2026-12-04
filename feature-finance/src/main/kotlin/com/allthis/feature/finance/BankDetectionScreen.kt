package com.allthis.feature.finance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.allthis.core.bank.BankDetectionPrefs
import com.allthis.core.bank.BankNotificationSettings
import com.allthis.core.bank.InstalledApp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SectionHeader
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.finance.BankProfiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Detección automática de gastos con los avisos del banco. Requiere:
 * 1) consentimiento explícito dentro de AllThis, 2) el «acceso a notificaciones» de Android y
 * 3) elegir una a una las apps cuyos avisos se leen.
 */
@Composable
fun BankDetectionScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { BankNotificationSettings(context.applicationContext) }
    val prefs by settings.prefs.collectAsStateWithLifecycle(BankDetectionPrefs())
    val scope = rememberCoroutineScope()
    var access by remember { mutableStateOf(settings.systemAccessGranted()) }
    var apps by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
    var askConsent by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Al volver de los ajustes del sistema se comprueba de nuevo el permiso.
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { access = settings.systemAccessGranted() } }
    LaunchedEffect(prefs.enabled) { if (prefs.enabled && apps.isEmpty()) apps = withContext(Dispatchers.Default) { settings.installedApps() } }

    Column(Modifier.fillMaxSize().background(AllThisColors.Background).statusBarsPadding()) {
        ScreenTopBar("Detección automática", onBack, icon = AllThisIcons.Bank)
        LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    SectionHeader(AllThisIcons.Info, "Cómo funciona")
                    Text(
                        "Cuando tu banco o tu cartera digital te avisa de un pago, AllThis puede leer ese aviso en el teléfono y anotar el gasto. " +
                            "Solo se leen las apps que elijas. Nada sale del teléfono.",
                        Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft,
                    )
                    listOf(
                        "Los avisos con códigos, claves o contraseñas se descartan sin procesar.",
                        "El texto del aviso no se guarda: solo el importe, el comercio, la fecha y, si venían ocultos, los 4 últimos dígitos de la tarjeta.",
                        "Si el banco y la cartera avisan de la misma compra, la segunda queda como «posible duplicado» para que decidas.",
                        "Si el aviso no dice el comercio, el gasto queda «por revisar»: no se inventa.",
                    ).forEach { Text("• $it", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    SwitchRow("Detectar gastos con los avisos", prefs.enabled, { on ->
                        if (on) askConsent = true else scope.launch { settings.setEnabled(false) }
                    }, subtitle = if (prefs.enabled) "Activado con tu consentimiento" else "Desactivado")
                    if (prefs.enabled) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(if (access) AllThisIcons.Check else AllThisIcons.Warning, if (access) AllThisColors.SageContainer else AllThisColors.PeachContainer, if (access) AllThisColors.SageDeep else AllThisColors.Peach, size = 36.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(if (access) "Android ha concedido el acceso a notificaciones." else "Falta concederlo en Android: «Acceso a notificaciones» → AllThis.",
                                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        }
                        if (!access) PrimaryButton("Abrir ajustes de Android", {
                            runCatching { context.startActivity(settings.systemSettingsIntent()) }.recoverCatching { context.startActivity(settings.fallbackSettingsIntent()) }
                        }, Modifier.padding(top = 8.dp), icon = AllThisIcons.OpenExternal)
                        Text("Capturados ${prefs.captured} · ignorados ${prefs.ignored} · descartados por seguridad ${prefs.discardedSensitive}",
                            Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
                    }
                }
            }
            if (prefs.enabled) {
                item {
                    Text("Apps cuyos avisos se leen", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                    Text("Kutxabank y Google Wallet tienen lectura específica; el formato exacto de sus avisos aún no se ha verificado con avisos reales. Otras apps usan la lectura genérica.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
                if (apps.isEmpty()) item { Text("Buscando apps instaladas…", color = AllThisColors.InkMuted) }
                items(apps, key = { it.packageName }) { app ->
                    val checked = app.packageName in prefs.packages
                    AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp), onClick = { scope.launch { settings.setPackage(app.packageName, !checked) } }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.titleSmall)
                                Text(app.knownProfile?.let { "Perfil específico: $it" } ?: "Lectura genérica", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            }
                            Checkbox(checked, { scope.launch { settings.setPackage(app.packageName, it) } }, colors = CheckboxDefaults.colors(checkedColor = AllThisColors.Sage))
                        }
                    }
                }
                // Apps elegidas que ya no están instaladas: se muestran para poder quitarlas.
                val missing = prefs.packages.filter { p -> apps.isNotEmpty() && apps.none { it.packageName == p } }
                items(missing, key = { "missing-$it" }) { p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${BankProfiles.forPackage(p).name} ($p) · no instalada", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                        SubtleButton("Quitar", { scope.launch { settings.setPackage(p, false) } })
                    }
                }
            }
        }
    }
    if (askConsent) AlertDialog(
        onDismissRequest = { askConsent = false },
        title = { Text("¿Permitir que AllThis lea los avisos que elijas?") },
        text = {
            Text(
                "AllThis leerá en este teléfono las notificaciones de las apps que marques para anotar tus gastos. " +
                    "No se envían a ningún sitio y puedes desactivarlo cuando quieras (también retirando el permiso en Android).",
            )
        },
        confirmButton = { TextButton({ askConsent = false; scope.launch { settings.setEnabled(true) } }) { Text("Acepto") } },
        dismissButton = { TextButton({ askConsent = false }) { Text("Ahora no") } },
        containerColor = AllThisColors.Background,
    )
}
