package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.LlmFormat
import com.allthis.ios.data.LlmPhase
import com.allthis.ios.data.LlmStatus
import com.allthis.ios.data.LocalAiModel
import com.allthis.ios.data.NetPath
import com.allthis.core.designsystem.component.SwitchRow

/**
 * «IA en el iPhone»: estado del modelo local, descarga (tamaño a la vista y confirmación antes), progreso, cancelación,
 * liberar memoria y borrar. Sin motor (ordenador, iPhone simulado) solo lo explica.
 */
@Composable
fun LocalAiCard(st: LlmStatus, wifiOnly: Boolean = true, onWifiOnly: ((Boolean) -> Unit)? = null) {
    val spec = LocalAiModel.spec
    // Pone en marcha el monitor de red antes de que se pulse «Descargar» (la primera respuesta llega enseguida).
    androidx.compose.runtime.LaunchedEffect(Unit) { NetPath.current() }
    var confirmDownload by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    AllThisCard(Modifier.fillMaxWidth().testTag("tarjeta-ia")) {
        Text("IA en el iPhone", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        when {
            !st.engine -> Text(
                "Este dispositivo no tiene el motor de IA local (solo funciona en el iPhone real). El Asistente usa reglas: organiza, busca y resume igual, sin modelo.",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("estado-ia"),
            )
            st.phase == LlmPhase.DOWNLOADING || st.phase == LlmPhase.VERIFYING -> {
                val label = if (st.phase == LlmPhase.VERIFYING) "Comprobando la integridad (SHA-256) de «${st.file}»…" else "Descargando ${spec.name}…"
                Text(label, color = AllThisColors.Ink, modifier = Modifier.testTag("estado-ia"))
                LinearProgressIndicator(
                    progress = { if (st.total > 0) (st.received.toFloat() / st.total).coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                )
                Text(LlmFormat.progress(st.received, st.total, st.bytesPerSecond), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("progreso-ia"))
                SubtleButton("Cancelar", { LocalAiModel.cancelDownload() }, Modifier.testTag("cancelar-descarga-ia"), icon = AllThisIcons.Close)
            }
            !st.installed -> {
                Text(
                    "${spec.name} · ${LlmFormat.mb(spec.totalBytes)} · ${spec.license}. Se descarga una sola vez de Hugging Face (mejor con Wi-Fi) y se comprueba con SHA-256. Después el texto se procesa en el iPhone: no se envía nada a la nube.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("estado-ia"),
                )
                // Como Android: «Descargar solo con Wi-Fi», activado por defecto. La descarga no usa los datos móviles aunque se pierda la Wi-Fi.
                if (onWifiOnly != null) SwitchRow("Descargar solo con Wi-Fi", wifiOnly, onWifiOnly, Modifier.testTag("ia-wifi"),
                    subtitle = "Recomendado: el modelo ocupa mucho. Con datos móviles no empieza y, si se pierde la Wi-Fi, se para (lo ya comprobado se conserva).")
                if (!confirmDownload) {
                    PrimaryButton("Descargar el modelo (${LlmFormat.mb(spec.totalBytes)})", { LocalAiModel.clearMessage(); confirmDownload = true }, Modifier.fillMaxWidth().testTag("descargar-ia"), icon = AllThisIcons.Download)
                } else {
                    Text("¿Descargar ${LlmFormat.mb(spec.totalBytes)} ahora? " + if (wifiOnly) "Solo se usará la Wi-Fi." else "Si no estás con Wi-Fi, gastará datos móviles.", color = AllThisColors.Ink)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        PrimaryButton("Sí, descargar", { confirmDownload = false; LocalAiModel.download(wifiOnly = wifiOnly) }, Modifier.testTag("confirmar-descarga-ia"))
                        SubtleButton("Ahora no", { confirmDownload = false })
                    }
                }
            }
            else -> {
                val mem = when (st.phase) {
                    LlmPhase.LOADING -> "cargando en memoria…"
                    LlmPhase.GENERATING -> "pensando…"
                    else -> if (st.loaded) "cargado en memoria" else "se carga al usarlo"
                }
                Text("Listo: ${spec.name} · $mem. Organizar, Preguntar y Mi día pueden usarlo; todo se procesa en el iPhone.", color = AllThisColors.Ink, modifier = Modifier.testTag("estado-ia"))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (st.loaded && !st.busy) SubtleButton("Liberar memoria", { LocalAiModel.release() }, Modifier.testTag("liberar-ia"), icon = AllThisIcons.Compress)
                    if (!st.busy && !confirmDelete) SubtleButton("Borrar modelo", { confirmDelete = true }, Modifier.testTag("borrar-ia"), color = AllThisColors.Danger, icon = AllThisIcons.Delete)
                }
                if (confirmDelete) {
                    Text("¿Borrar el modelo (${LlmFormat.mb(spec.totalBytes)})? Tendrías que volver a descargarlo para usar la IA.", color = AllThisColors.Ink)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubtleButton("Sí, borrar", { confirmDelete = false; LocalAiModel.delete() }, Modifier.testTag("confirmar-borrar-ia"), color = AllThisColors.Danger)
                        SubtleButton("No", { confirmDelete = false })
                    }
                }
            }
        }
        st.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("mensaje-ia")) }
    }
}

