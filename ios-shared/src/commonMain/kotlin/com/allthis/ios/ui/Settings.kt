package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.AppThemes
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Format
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.Store

@Composable
fun SettingsScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var message by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Ajustes", onBack, icon = AllThisIcons.Settings)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Section("Avisos") }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Avisar de tareas y cuentas atrás", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
                            Text("Tareas: a su hora o a la hora general. Cuentas atrás y citas: los avisos que elijas en cada una.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                        Switch(
                            checked = data.remindersOn,
                            onCheckedChange = { on ->
                                if (!on) { store.setReminders(false); message = null }
                                else Notifier.requestPermission { ok ->
                                    if (ok) { store.setReminders(true); message = null }
                                    else message = "El iPhone no deja avisar. Actívalo en Ajustes del iPhone › Notificaciones (si usas LiveContainer, en LiveContainer)."
                                }
                            },
                            colors = SwitchDefaults.colors(checkedTrackColor = ThemeState.current.accent),
                            modifier = Modifier.testTag("avisos"),
                        )
                    }
                    if (data.remindersOn) {
                        Spacer(Modifier.height(10.dp))
                        Text("Hora del aviso", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                        Spacer(Modifier.height(6.dp))
                        ChoiceChips(listOf(8, 9, 12, 18, 21), data.reminderHour, { "$it:00" }, store::setReminderHour)
                        QuietHoursSetting(data, store)
                    }
                }
            }
            item { Section("Seguridad") }
            item {
                val method = com.allthis.ios.data.Biometrics.kind()
                AllThisCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Bloquear AllThis", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
                            Text(if (method == null) "Pon un código en el iPhone para poder bloquear la app." else "Pide $method al abrir la app y al volver a ella.",
                                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                        Switch(
                            checked = data.lockOn && method != null,
                            enabled = method != null,
                            // Para activarlo o quitarlo hay que pasar el Face ID: nadie con el móvil desbloqueado puede cambiarlo sin ti.
                            onCheckedChange = { on -> com.allthis.ios.data.Biometrics.authenticate(if (on) "Activar el bloqueo" else "Quitar el bloqueo") { ok -> if (ok) store.setLock(on) } },
                            colors = SwitchDefaults.colors(checkedTrackColor = ThemeState.current.accent),
                            modifier = Modifier.testTag("bloquear"),
                        )
                    }
                }
            }
            item { NodeLockSettings(data, store) }
            item { Section("Copia de seguridad") }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text(
                        "Guarda todo en un archivo (en Archivos, iCloud Drive, correo…) y recupéralo aquí cuando quieras. " +
                            "Al importar solo se añade lo que falta: nunca se borra nada. " +
                            "La bóveda no va en esta copia: tiene la suya, cifrada con contraseña, en Documentos › Bóveda.",
                        style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft,
                    )
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton("Exportar copia", {
                        message = try {
                            BackupFiles.share("AllThis-iPhone-${Format.today()}.json", store.exportJson()); null
                        } catch (e: Exception) { "No se pudo preparar la copia. Comprueba el espacio libre." }
                    }, Modifier.fillMaxWidth().testTag("exportar"), icon = AllThisIcons.Share)
                    Spacer(Modifier.height(8.dp))
                    SubtleButton("Importar copia", {
                        BackupFiles.pick { text -> if (text != null) message = store.importJson(text) }
                    }, modifier = Modifier.fillMaxWidth().testTag("importar"))
                }
            }
            message?.let { m -> item { AllThisCard(Modifier.fillMaxWidth().testTag("mensaje-ajustes")) { Text(m, color = AllThisColors.Ink) } } }
            item { DriveCard(store) { message = it } }
            item { AndroidImportCard(store) { message = it } }
            item { Section("Tema") }
            items(AppThemes.all, key = { it.key }) { t ->
                AllThisCard(Modifier.fillMaxWidth().testTag("tema-${t.key}"), onClick = { store.setTheme(t.key) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t.name + if (t.isDark) " (oscuro)" else "", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                        if (t.key == data.themeKey) Icon(AllThisIcons.Check, "Elegido", tint = ThemeState.current.accent)
                    }
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Tus datos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    Text(
                        "Se guardan solo en este iPhone, en la carpeta de AllThis, y iOS los cifra mientras el teléfono está bloqueado. " +
                            "Todavía no se sincronizan con la app de Android.",
                        style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            item { Text("AllThis para iPhone · versión de prueba 0.7", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) }
        }
    }
}

@Composable
private fun Section(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp))
