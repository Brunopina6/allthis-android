package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.CyberReport
import com.allthis.ios.data.Format
import com.allthis.ios.data.Links
import com.allthis.ios.data.SafetyCheck
import com.allthis.ios.data.SecurityProbe
import com.allthis.ios.data.Store
import com.allthis.ios.data.resetFailedUnlocks
import com.allthis.ios.data.stripDocLocations

/**
 * Ajustes › Chequeo de seguridad (9-dic): repasa si todo está a salvo y da una nota («7 de 9 en orden»). Cada punto que no está en
 * orden tiene «Arreglar», que lleva al sitio exacto (o lo arregla aquí, con confirmación, en el caso de la ubicación de las fotos).
 * El informe se puede compartir (sin títulos ni datos personales).
 */
@Composable
fun SafetyCheckScreen(data: AppData, store: Store, go: (Screen) -> Unit, onBack: () -> Unit) {
    var previews by remember { mutableStateOf<String?>(null) }
    var gps by remember { mutableStateOf<Int?>(null) }
    var askGps by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { SecurityProbe.previews { previews = it } }
    // Las fotos se miran una a una (solo sus metadatos); se vuelve a mirar si cambian los documentos.
    LaunchedEffect(data.docs) { gps = SafetyCheck.photoDocs(data).count { SecurityProbe.photoHasLocation(it.path) == true } }
    val checks = SafetyCheck.run(data, SafetyCheck.Probe(Biometrics.kind() != null, previews, gps), Store.now(), Format.today())
    val (ok, total) = SafetyCheck.score(checks)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Chequeo de seguridad", onBack, icon = AllThisIcons.Lock)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("chequeo-nota")) {
                    Text(SafetyCheck.scoreText(checks), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (ok == total) AllThisColors.Sage else AllThisColors.Ink, modifier = Modifier.semantics { heading() })
                    Text(if (ok == total) "Todo en orden." else "Toca «Arreglar» en lo que falta: te lleva al sitio exacto.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    SubtleButton("Compartir el informe", {
                        val at = Store.now()
                        runCatching { BackupFiles.share(CyberReport.fileName("Chequeo de seguridad", at), SafetyCheck.report(checks, at)) }
                            .onFailure { message = "No se pudo preparar el informe." }
                    }, Modifier.testTag("chequeo-compartir"), icon = AllThisIcons.Share)
                }
            }
            message?.let { m -> item { Text(m, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("chequeo-mensaje")) } }
            items(checks, key = { it.key }) { c ->
                AllThisCard(Modifier.fillMaxWidth().testTag("chequeo-${c.key}")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            when (c.ok) { true -> AllThisIcons.Check; false -> AllThisIcons.Warning; null -> AllThisIcons.Info },
                            when (c.ok) { true -> "En orden"; false -> "Por arreglar"; null -> "Información" },
                            tint = when (c.ok) { true -> AllThisColors.Sage; false -> AllThisColors.Danger; null -> AllThisColors.InkMuted },
                            modifier = Modifier.size(22.dp),
                        )
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(c.title, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                            Text(c.detail, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                    }
                    val fix = c.fix
                    if (fix != null) SubtleButton(c.fixLabel ?: "Arreglar", {
                        when (fix) {
                            SafetyCheck.Fix.SECURITY -> { SettingsAnchor.target = SettingsAnchor.SECURITY; go(Screen.Settings) }
                            SafetyCheck.Fix.BACKUP -> { SettingsAnchor.target = SettingsAnchor.BACKUP; go(Screen.Settings) }
                            SafetyCheck.Fix.DOCS -> go(Screen.Documents(SafetyCheck.expiredIds(data, Format.today()).firstOrNull()?.id))
                            SafetyCheck.Fix.GPS -> askGps = true
                            SafetyCheck.Fix.NOTIFY -> Links.open("app-settings:")
                            SafetyCheck.Fix.RESET_FAILS -> store.resetFailedUnlocks()
                            SafetyCheck.Fix.IPHONE -> message = "En Ajustes del iPhone › Face ID y código › Activar código. AllThis no puede abrir esa pantalla directamente."
                        }
                    }, Modifier.testTag("arreglar-${c.key}"), icon = AllThisIcons.Arrow)
                }
            }
            item {
                Text("Se mira en el propio iPhone: nada sale de él. Con LiveContainer, «Abrir Ajustes del iPhone» abre los de LiveContainer.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
        }
    }
    if (askGps) {
        AlertDialog(
            onDismissRequest = { askGps = false },
            containerColor = AllThisColors.Surface,
            text = { Text("Se guardará una copia sin ubicación de ${gps ?: 0} foto${if (gps == 1) "" else "s"} de Documentos, en su mismo formato y sin volver a " +
                "comprimirla, y se quitará la copia anterior de AllThis. Si iOS no puede hacerlo así, las JPEG y HEIC se guardan como JPEG (algo menos de " +
                "calidad); las PNG, TIFF y RAW se dejan como están, para no perder transparencia, páginas ni datos RAW. Los originales de Fotos o Archivos no se tocan.",
                color = AllThisColors.Ink, modifier = Modifier.testTag("aviso-quitar-ubicacion")) },
            confirmButton = { TextButton({
                askGps = false
                val (fixed, failed) = store.stripDocLocations()
                message = "Ubicación quitada de $fixed foto${if (fixed == 1) "" else "s"}." + if (failed > 0) " $failed no se pudo arreglar (se ha dejado como estaba)." else ""
                gps = SafetyCheck.photoDocs(store.data.value).count { SecurityProbe.photoHasLocation(it.path) == true }
            }, Modifier.testTag("confirmar-quitar-ubicacion")) { Text("Quitar la ubicación", color = AllThisColors.Danger) } },
            dismissButton = { TextButton({ askGps = false }) { Text("Cancelar", color = AllThisColors.Ink) } },
        )
    }
}
