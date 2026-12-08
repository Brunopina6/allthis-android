package com.allthis.ios.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AndroidImport
import com.allthis.ios.data.AndroidImportException
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.SecureStreamReader
import com.allthis.ios.data.Store
import com.allthis.ios.data.saveVaultDocs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Traer los datos de AllThis para Android: se elige la copia `.allthis` (exportada desde Android a Archivos o Google Drive),
 * se escribe la contraseña de recuperación, se ve qué trae y solo entonces se añade. No se borra nada.
 */
@Composable
fun AndroidImportCard(store: Store, onMessage: (String) -> Unit) {
    var bytes by remember { mutableStateOf<ByteArray?>(null) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<AndroidImport.Result?>(null) }
    // Documentos de la bóveda de Android: solo en memoria hasta que se cifran en la bóveda del iPhone (nunca se guardan en claro).
    var pendingVault by remember { mutableStateOf<List<com.allthis.ios.data.AndroidVaultDoc>>(emptyList()) }
    var vaultMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    AllThisCard(Modifier.fillMaxWidth().testTag("traer-android")) {
        if (pendingVault.isNotEmpty()) {
            Text("${pendingVault.size} documento${if (pendingVault.size == 1) "" else "s"} de la bóveda de Android esperan a cifrarse aquí.", color = AllThisColors.Ink)
            PrimaryButton("Guardar en la bóveda", {
                com.allthis.ios.data.Vault.unlock(store) { e ->
                    if (e != null) { vaultMsg = e; return@unlock }
                    vaultMsg = AndroidImport.saveVaultDocs(store, pendingVault)
                    pendingVault = emptyList()
                    com.allthis.ios.data.Vault.lock()
                }
            }, Modifier.fillMaxWidth().testTag("android-boveda"))
            SubtleButton("Ahora no (vuelve a importar la copia cuando quieras)", { pendingVault = emptyList() }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
        }
        vaultMsg?.let { Text(it, color = AllThisColors.InkSoft, modifier = Modifier.testTag("android-boveda-mensaje")) }
        Text("Traer los datos de Android", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        Text(
            "En el Android: Ajustes › Copia de seguridad › «Exportar copia…» y guárdala en Google Drive o Archivos. " +
                "Aquí elige ese archivo .allthis y escribe tu contraseña de recuperación. Se añade todo lo que falte; no se borra nada.",
            style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft,
        )
        Spacer(Modifier.height(10.dp))
        val r = preview
        when {
            r != null -> {
                Text("La copia (AllThis ${r.appVersion.ifBlank { "para Android" }}) trae: ${r.summary}.", color = AllThisColors.Ink, modifier = Modifier.testTag("resumen-android"))
                Spacer(Modifier.height(8.dp))
                PrimaryButton("Añadir a este iPhone", {
                    onMessage(store.importAndroid(r))
                    pendingVault = r.vaultDocs; vaultMsg = null
                    preview = null; bytes = null; password = ""
                }, Modifier.fillMaxWidth().testTag("confirmar-android"))
                SubtleButton("Cancelar", { preview = null; bytes = null; password = "" }, modifier = Modifier.fillMaxWidth())
            }
            bytes != null -> {
                AllThisTextField(password, { password = it; error = null }, "Contraseña de recuperación", Modifier.fillMaxWidth().testTag("clave-android"),
                    password = true, isError = error != null, supporting = error)
                Spacer(Modifier.height(8.dp))
                PrimaryButton(if (busy) "Abriendo la copia…" else "Abrir la copia", {
                    if (busy || password.isEmpty()) return@PrimaryButton
                    val b = bytes ?: return@PrimaryButton
                    val pw = password
                    busy = true
                    scope.launch {
                        val res = withContext(Dispatchers.Default) {
                            try { Result.success(AndroidImport.read(b, pw)) }
                            catch (e: AndroidImportException) { Result.failure(e) }
                            catch (e: Throwable) { Result.failure(AndroidImportException("No se pudo leer la copia.")) }
                        }
                        busy = false
                        res.onSuccess { preview = it; password = "" }.onFailure { error = it.message }
                    }
                }, Modifier.fillMaxWidth().testTag("abrir-android"))
                SubtleButton("Elegir otro archivo", { bytes = null; password = ""; error = null }, modifier = Modifier.fillMaxWidth())
            }
            else -> {
                PrimaryButton("Elegir la copia de Android", {
                    BackupFiles.pickBytes { b ->
                        when {
                            b == null -> Unit
                            !SecureStreamReader.isAllThis(b) -> onMessage("Ese archivo no es una copia .allthis de AllThis para Android.")
                            else -> { bytes = b; error = null }
                        }
                    }
                }, Modifier.fillMaxWidth().testTag("elegir-android"))
            }
        }
    }
}
