package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.MotionAccess
import com.allthis.ios.data.MotionActivity
import com.allthis.ios.data.MotionScan
import com.allthis.ios.data.MotionTrips
import com.allthis.ios.data.Store
import com.allthis.ios.data.dismissMotionTrip
import com.allthis.ios.data.saveMotionTrip
import com.allthis.ios.data.setMotionTrips
import kotlinx.coroutines.flow.MutableStateFlow

/** Texto que explica por qué en el iPhone los trayectos no empiezan ni acaban solos. */
internal const val motionExplain =
    "iOS no deja a ninguna app saber cuándo se conecta el Bluetooth del coche ni apuntar trayectos en segundo plano, así que en el iPhone no empiezan ni acaban solos como en Android. " +
        "Lo que sí hace el iPhone es anotar en «Movimiento y forma física» cuándo vas en coche y guardarlo unos 7 días, aunque AllThis esté cerrada. " +
        "Al abrir esta pantalla, AllThis mira esos 7 días y te propone los tramos en coche para que los guardes. Nada sale del iPhone."

/**
 * Trayectos detectados con Movimiento (Core Motion): interruptor, permiso y tramos de los últimos 7 días con «Guardar» y
 * «No era yo». La consulta se hace al abrir la pantalla; el resultado llega por un `MutableStateFlow`.
 */
@Composable
internal fun MotionTripsCard(data: AppData, store: Store, go: (Screen) -> Unit) {
    val scanFlow = remember { MutableStateFlow<MotionScan?>(null) }
    val scan by scanFlow.collectAsState()
    val statusFlow = remember { MutableStateFlow(MotionActivity.status()) }
    val status by statusFlow.collectAsState()
    var msg by remember { mutableStateOf<String?>(null) }
    val scanNow = {
        val now = Store.now()
        MotionActivity.query(now - MotionTrips.WINDOW_MS, now) { list, err -> scanFlow.value = MotionScan(list, err, now) }
    }
    LaunchedEffect(data.motionTripsOn, status) {
        if (data.motionTripsOn && status == MotionAccess.GRANTED) scanNow()
    }
    AllThisCard(Modifier.fillMaxWidth().testTag("movimiento")) {
        SwitchRow("Detectar trayectos con Movimiento", data.motionTripsOn, { on ->
            msg = null
            if (!on) store.setMotionTrips(false)
            else if (MotionActivity.status() == MotionAccess.GRANTED) { store.setMotionTrips(true); statusFlow.value = MotionAccess.GRANTED }
            else MotionActivity.requestAccess { ok, why ->
                statusFlow.value = MotionActivity.status()
                if (ok) store.setMotionTrips(true) else msg = why
            }
        }, Modifier.testTag("movimiento-activar"), subtitle = "Usa «Movimiento y forma física» del iPhone. Solo se mira si ibas en coche: ni la ruta ni los lugares.")
        Hint(motionExplain, Modifier.testTag("movimiento-explicacion"))
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.padding(top = 4.dp).testTag("movimiento-permiso")) }
        if (data.motionTripsOn && status != MotionAccess.GRANTED) Text(MotionAccess.explain(status), style = MaterialTheme.typography.bodySmall,
            color = AllThisColors.Danger, modifier = Modifier.padding(top = 4.dp).testTag("movimiento-permiso"))
    }
    if (!data.motionTripsOn || status != MotionAccess.GRANTED) return
    val current = scan
    val pending = if (current?.samples == null) emptyList()
    else MotionTrips.pending(MotionTrips.segments(current.samples, current.at), data.records, data.motionDismissed)
    AllThisCard(Modifier.fillMaxWidth().padding(top = 10.dp).testTag("trayectos-detectados")) {
        Text("Trayectos detectados", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Hint("Últimos 7 días. Core Motion no da la distancia: al guardar, el trayecto se abre con sus horas y el vehículo por defecto para que pongas los km.")
        when {
            current == null -> Hint("Mirando la actividad…", Modifier.padding(top = 6.dp))
            current.error != null -> Text(current.error, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger,
                modifier = Modifier.padding(top = 6.dp).testTag("movimiento-error"))
            pending.isEmpty() -> Text("Ningún trayecto en coche por guardar en los últimos 7 días.", style = MaterialTheme.typography.bodyMedium,
                color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp).testTag("movimiento-vacio"))
        }
        pending.forEachIndexed { i, t ->
            Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(MotionTrips.label(t), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("detectado-$i"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SubtleButton("Guardar", { go(Screen.RecordEdit("drive", store.saveMotionTrip(t))) }, Modifier.testTag("detectado-guardar-$i"), icon = AllThisIcons.Add)
                    SubtleButton("No era yo / Descartar", { store.dismissMotionTrip(t) }, Modifier.testTag("detectado-descartar-$i"), color = AllThisColors.InkSoft)
                }
            }
        }
        SubtleButton("Volver a mirar", { scanNow() }, Modifier.padding(top = 4.dp).testTag("movimiento-mirar"))
    }
}
