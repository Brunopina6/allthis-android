package com.allthis.feature.settings

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.cloud.CloudFile
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.formatBytes
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors

/**
 * Copias en Google Drive (NODE-NUB): conectar la cuenta, subir y restaurar.
 * Al conectar en un móvil vacío se ofrecen directamente las copias de la cuenta para recuperarlo todo.
 */
@Composable
internal fun GoogleDriveSection(vm: BackupViewModel, hasPassword: Boolean, onNeedPassword: () -> Unit) {
    val c by vm.cloud.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val files by vm.cloudFiles.collectAsStateWithLifecycle()
    val authIntent by vm.authIntent.collectAsStateWithLifecycle()
    val authLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.onAuthResult(it.resultCode == Activity.RESULT_OK, it.data)
    }
    LaunchedEffect(authIntent) {
        authIntent?.let { authLauncher.launch(IntentSenderRequest.Builder(it).build()); vm.authIntentLaunched() }
    }

    FormSection("Google Drive") {
        AllThisCard(Modifier.fillMaxWidth()) {
            if (!c.connected) {
                InfoRow(
                    AllThisIcons.Cloud, AllThisColors.BlueContainer, AllThisColors.Blue, "Guarda tus copias en tu Google Drive",
                    "Cada copia se sube sola a una carpeta privada de tu Drive que solo AllThis puede ver. En un móvil nuevo, " +
                        "conecta la misma cuenta y recupera todo con tu contraseña de recuperación. Google solo recibe el archivo cifrado.",
                )
                Spacer(Modifier.height(12.dp))
                PrimaryButton("Conectar con Google", vm::cloudConnect, Modifier.fillMaxWidth(), enabled = busy == null, icon = AllThisIcons.Cloud)
            } else {
                val up = c.lastUploadAt
                InfoRow(
                    if (c.needsReconnect) AllThisIcons.Cloud else AllThisIcons.CloudDone,
                    if (c.needsReconnect) AllThisColors.PeachContainer else AllThisColors.SageContainer,
                    if (c.needsReconnect) AllThisColors.Peach else AllThisColors.SageDark,
                    "Conectado" + (c.email?.let { " · $it" } ?: ""),
                    when {
                        c.needsReconnect -> "Google ha cerrado la sesión. Vuelve a conectar para seguir guardando copias."
                        up != null -> "Última subida: ${formatWhen(up)}. Se conservan las ${c.keep} copias más recientes."
                        else -> "Todavía no se ha subido ninguna copia."
                    },
                )
                c.lastError?.takeIf { !c.needsReconnect }?.let { e ->
                    Spacer(Modifier.height(8.dp))
                    Text("Último intento fallido${c.lastErrorAt?.let { " (${formatWhen(it)})" } ?: ""}: $e", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger)
                }
                Spacer(Modifier.height(12.dp))
                if (c.needsReconnect) {
                    PrimaryButton("Volver a conectar", vm::cloudConnect, Modifier.fillMaxWidth(), enabled = busy == null, icon = AllThisIcons.Cloud)
                } else {
                    PrimaryButton(
                        "Subir copia ahora", { if (hasPassword) vm.cloudUploadNow() else onNeedPassword() },
                        Modifier.fillMaxWidth(), enabled = busy == null, icon = AllThisIcons.Upload,
                    )
                }
                Spacer(Modifier.height(4.dp))
                SubtleButton("Restaurar desde Google Drive…", vm::cloudShowCopies, icon = AllThisIcons.Restore)
                HorizontalDivider(color = AllThisColors.Outline)
                Spacer(Modifier.height(8.dp))
                Text("Copias que se conservan en Drive", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(6.dp))
                ChoiceChips(listOf(3, 5, 10), c.keep, { "$it" }, vm::setCloudKeep)
                SubtleButton("Desconectar Google Drive", vm::cloudDisconnect, color = AllThisColors.Danger, icon = AllThisIcons.Close)
            }
        }
    }

    files?.let { list -> CloudFilesDialog(list, onPick = vm::restoreFromCloud, onDismiss = vm::dismissCloudFiles) }
}

@Composable
private fun CloudFilesDialog(files: List<CloudFile>, onPick: (CloudFile) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { IconBadge(AllThisIcons.Cloud, AllThisColors.BlueContainer, AllThisColors.Blue, size = 44.dp) },
        title = { Text(if (files.isEmpty()) "No hay copias en esta cuenta" else "Copias en tu Google Drive") },
        text = {
            if (files.isEmpty()) {
                Text("Todavía no hay copias de AllThis en esta cuenta de Google. Pulsa «Subir copia ahora» para guardar la primera.")
            } else {
                Column {
                    Text("Elige cuál recuperar. Después te pediremos la contraseña de recuperación y verás qué contiene antes de aplicar nada.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    Spacer(Modifier.height(10.dp))
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(files, key = { it.id }) { f ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onPick(f) }.padding(vertical = 10.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconBadge(AllThisIcons.Restore, AllThisColors.SageContainer, AllThisColors.SageDark, size = 36.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(formatWhen(f.createdAt), style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        formatBytes(f.sizeBytes) + (f.appVersion.takeIf { it.isNotEmpty() }?.let { " · AllThis $it" } ?: ""),
                                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}
