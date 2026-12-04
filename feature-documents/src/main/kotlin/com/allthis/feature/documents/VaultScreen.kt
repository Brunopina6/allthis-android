package com.allthis.feature.documents

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import com.allthis.core.designsystem.component.pressable
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.LockedPanel
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.security.AuthAvailability
import com.allthis.core.security.AuthResult
import com.allthis.core.security.DeviceAuth
import com.allthis.core.security.UnlockSession
import kotlinx.coroutines.launch

/**
 * Muestra [content] solo si la bóveda está desbloqueada en esta sesión. Pide huella/bloqueo del teléfono
 * automáticamente la primera vez. Sin bloqueo de pantalla en el teléfono la bóveda no se puede usar.
 */
@Composable
fun VaultGate(onBack: () -> Unit, content: @Composable () -> Unit) {
    val unlocked by UnlockSession.unlocked.collectAsStateWithLifecycle()
    if (UnlockSession.VAULT in unlocked) { content(); return }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var autoAsked by rememberSaveable { mutableStateOf(false) }
    val secure = remember { DeviceAuth.availability(context) != AuthAvailability.NOT_SECURE }
    val ask: () -> Unit = {
        DeviceAuth.findActivity(context)?.let { a ->
            scope.launch {
                when (val r = DeviceAuth.unlock(a, UnlockSession.VAULT, "Abrir la bóveda", "Confirma que eres tú")) {
                    is AuthResult.Error -> error = r.message
                    else -> Unit
                }
            }
        }
    }
    LaunchedEffect(Unit) { if (secure && !autoAsked) { autoAsked = true; ask() } }
    Box(Modifier.fillMaxSize().background(AllThisColors.Background)) {
        if (secure) {
            LockedPanel("Bóveda privada", "Tus documentos sensibles están cifrados en este teléfono. Confirma que eres tú para verlos.", ask, error = error)
        } else {
            Column(Modifier.fillMaxSize()) {
                LockedPanel(
                    "Configura un bloqueo de pantalla",
                    "La bóveda necesita que el teléfono tenga PIN, patrón, contraseña o huella para proteger tus documentos.",
                    { runCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
                    modifier = Modifier.weight(1f),
                    buttonLabel = "Abrir ajustes",
                )
                // Nunca dejar al usuario fuera de sus propios documentos si quitó el bloqueo del teléfono.
                androidx.compose.material3.TextButton(
                    { UnlockSession.unlock(UnlockSession.VAULT) },
                    Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally).padding(bottom = 40.dp),
                ) { Text("Abrir sin protección esta vez", color = AllThisColors.InkSoft) }
            }
        }
        Column(Modifier.statusBarsPadding().padding(horizontal = 16.dp)) { ScreenTopBar("", onBack) }
    }
}

@Composable
fun VaultScreen(onBack: () -> Unit, onOpen: (Long) -> Unit) = VaultGate(onBack) {
    val vm: VaultViewModel = viewModel { VaultViewModel() }
    val docs by vm.docs.collectAsStateWithLifecycle()
    LazyColumn(
        Modifier.fillMaxSize().background(AllThisColors.Background).statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            ScreenTopBar("Bóveda", onBack, icon = AllThisIcons.Vault) {
                androidx.compose.material3.Icon(
                    AllThisIcons.Lock, "Bloquear ahora", tint = AllThisColors.InkSoft,
                    modifier = Modifier.size(44.dp).clip(CircleShape).pressable { UnlockSession.lock(UnlockSession.VAULT) }.padding(10.dp),
                )
            }
        }
        item {
            AllThisCard(contentPadding = PaddingValues(14.dp)) {
                Text("Cifrado con una clave guardada en el chip de seguridad del teléfono. No aparece en el buscador, en Inicio ni en las listas de Archivos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                androidx.compose.foundation.layout.Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("AES-256", container = AllThisColors.SageContainer, content = AllThisColors.SageDeep)
                    Pill("Huella", container = AllThisColors.LavenderContainer, content = AllThisColors.Lavender)
                }
            }
        }
        val list = docs
        if (list != null && list.isEmpty()) item {
            EmptyState(AllThisIcons.Vault, "La bóveda está vacía", "Abre un documento (DNI, nómina, informe médico…) y pulsa «Mover a la bóveda».")
        }
        items(list.orEmpty(), key = { it.id }) { d -> DocumentRow(d) { onOpen(d.id) } }
    }
}
