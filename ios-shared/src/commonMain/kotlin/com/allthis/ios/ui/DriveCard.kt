package com.allthis.ios.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.Alignment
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
import com.allthis.ios.data.DriveSync
import com.allthis.ios.data.GoogleDrive
import com.allthis.ios.data.OpenedBackup
import com.allthis.ios.data.BackupPassword
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.IPhoneBackup
import com.allthis.ios.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Copias en Google Drive (carpeta privada de la app). Se suben cifradas con la contraseña de recuperación y se pueden recuperar
 * las del iPhone y las que subió AllThis para Android. Al restaurar solo se añade lo que falta.
 */
@Composable
fun DriveCard(store: Store, drive: DriveSync = remember { DriveSync.shared() }, onMessage: (String) -> Unit) {
    var connected by remember { mutableStateOf(drive.connected) }
    var busy by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var files by remember { mutableStateOf<List<GoogleDrive.DriveFile>?>(null) }
    var chosen by remember { mutableStateOf<GoogleDrive.DriveFile?>(null) }
    var opened by remember { mutableStateOf<OpenedBackup?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    AllThisCard(Modifier.fillMaxWidth().testTag("drive")) {
        Text("Google Drive", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        if (!drive.configured) {
            Text(
                "Pendiente: falta crear el cliente de Google para iPhone. Mientras tanto, usa «Exportar copia» y guárdala en la app de Google Drive.",
                style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.testTag("drive-sin-configurar"),
            )
            return@AllThisCard
        }
        Text(
            "Las copias van cifradas con tu contraseña de recuperación a una carpeta privada de AllThis en tu Drive (no se ve en Drive ni la ven otras apps). " +
                "Desde aquí también puedes recuperar las que subió el Android.",
            style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft,
        )
        Spacer(Modifier.height(10.dp))
        if (!connected) {
            PrimaryButton(if (busy != null) "Conectando…" else "Conectar con Google", {
                if (busy != null) return@PrimaryButton
                busy = "conectar"
                drive.connect { err -> busy = null; connected = drive.connected; err?.let(onMessage) }
            }, Modifier.fillMaxWidth().testTag("drive-conectar"))
            return@AllThisCard
        }
        AllThisTextField(password, { password = it; error = null }, "Contraseña de recuperación", Modifier.fillMaxWidth().testTag("drive-clave"),
            password = true, isError = error != null, supporting = error ?: "La misma que en Android. Sin ella nadie puede abrir las copias, ni AllThis.")
        Spacer(Modifier.height(8.dp))
        val o = opened
        val c = chosen
        when {
            o != null -> {
                val what = when (o) { is OpenedBackup.Android -> "Copia de Android: ${o.result.summary}."; is OpenedBackup.IPhone -> "Copia del iPhone." }
                Text(what, color = AllThisColors.Ink, modifier = Modifier.testTag("drive-resumen"))
                PrimaryButton("Añadir a este iPhone", {
                    onMessage(when (o) { is OpenedBackup.Android -> store.importAndroid(o.result); is OpenedBackup.IPhone -> store.restoreIPhone(o.json, o.files) })
                    opened = null; chosen = null; password = ""
                }, Modifier.fillMaxWidth().testTag("drive-confirmar"))
                SubtleButton("Cancelar", { opened = null; chosen = null }, modifier = Modifier.fillMaxWidth())
            }
            c != null -> {
                Text("Restaurar la copia del ${c.label}${if (c.fromAndroid) " (Android)" else ""}", color = AllThisColors.Ink)
                PrimaryButton(if (busy == "abrir") "Abriendo…" else "Abrir con la contraseña", {
                    if (busy != null || password.isEmpty()) { if (password.isEmpty()) error = "Escribe la contraseña de recuperación."; return@PrimaryButton }
                    busy = "abrir"
                    val pw = password
                    drive.download(c) { bytes, err ->
                        if (bytes == null) { busy = null; onMessage(err ?: "No se pudo descargar."); return@download }
                        scope.launch {
                            val r = withContext(Dispatchers.Default) {
                                try { Result.success(AndroidImport.open(bytes, pw)) } catch (e: AndroidImportException) { Result.failure(e) } catch (e: Throwable) { Result.failure(AndroidImportException("No se pudo leer la copia.")) }
                            }
                            busy = null
                            r.onSuccess { opened = it }.onFailure { error = it.message }
                        }
                    }
                }, Modifier.fillMaxWidth().testTag("drive-abrir"))
                SubtleButton("Volver a la lista", { chosen = null }, modifier = Modifier.fillMaxWidth())
            }
            else -> {
                // Al subir hay que repetir la contraseña: con una errata, la copia no la podría abrir nadie.
                AllThisTextField(confirm, { confirm = it; error = null }, "Repite la contraseña (para subir)", Modifier.fillMaxWidth().testTag("drive-clave2"), password = true)
                PrimaryButton(if (busy == "subir") "Subiendo…" else "Subir copia ahora", {
                    if (busy != null) return@PrimaryButton
                    // Las mismas reglas que la contraseña de recuperación de Android (10 caracteres como mínimo).
                    BackupPassword.problem(password, confirm)?.let { error = it; return@PrimaryButton }
                    val pw = password
                    guarded(store.data.value, "Subir la copia", onMessage) {
                        busy = "subir"
                        val snapshot = store.data.value
                        val at = com.allthis.ios.data.Store.now()
                        scope.launch {
                            // Copia completa (datos y archivos, sin la bóveda), la misma que «Exportar copia cifrada».
                            val enc = withContext(Dispatchers.Default) { runCatching { IPhoneBackup.encrypt(snapshot, pw, at, FileIo::readBytes) } }
                            val e = enc.getOrNull() ?: run { busy = null; onMessage("No se pudo preparar la copia. Comprueba el espacio libre."); return@launch }
                            drive.upload(e.bytes, snapshot.autoBackup.driveKeep) { err ->
                                busy = null
                                if (err == null) { store.markBackup(at); confirm = "" }
                                onMessage(err ?: "Copia subida a Google Drive (cifrada, con ${e.built.files} archivo${if (e.built.files == 1) "" else "s"}). Se guardan las ${snapshot.autoBackup.driveKeep} más recientes del iPhone.")
                            }
                        }
                    }
                }, Modifier.fillMaxWidth().testTag("drive-subir"))
                SubtleButton(if (busy == "lista") "Buscando…" else "Ver copias en Drive", {
                    busy = "lista"
                    drive.list { l, err -> busy = null; files = l; err?.let(onMessage) }
                }, modifier = Modifier.fillMaxWidth().testTag("drive-lista"))
                files?.let { l ->
                    if (l.isEmpty()) Text("No hay copias en tu Drive todavía.", color = AllThisColors.InkSoft)
                    l.forEach { f ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(f.label, color = AllThisColors.Ink)
                                Text((if (f.fromAndroid) "Android" else "iPhone") + " · ${com.allthis.core.designsystem.component.formatBytes(f.size)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            }
                            SubtleButton("Restaurar", { chosen = f; error = null }, Modifier.testTag("drive-restaurar-${f.id}"))
                        }
                    }
                }
                SubtleButton("Desconectar de Google", { drive.disconnect(); connected = false; files = null }, modifier = Modifier.fillMaxWidth().testTag("drive-desconectar"))
            }
        }
    }
}
