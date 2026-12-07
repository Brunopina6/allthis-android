package com.allthis.feature.mobility

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.location.CarBluetooth
import com.allthis.core.location.CarDetection
import com.allthis.core.location.CarDevice
import com.allthis.core.location.LocationPermissions

/**
 * Tarjeta común de aparcamiento y trayectos: qué Bluetooth es el coche, qué se detecta y qué permisos faltan.
 * Cada permiso se pide justo al usarlo y con su explicación; nada se pide al abrir la pantalla.
 */
@Composable
internal fun CarBluetoothCard(showParking: Boolean, showTrips: Boolean) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    val detection = remember(tick) { CarBluetooth.detection(context) }
    val selected = remember(tick) { CarBluetooth.selected(context) }
    var autoParking by remember(tick) { mutableStateOf(CarBluetooth.autoParking(context)) }
    var autoTrips by remember(tick) { mutableStateOf(CarBluetooth.autoTrips(context)) }
    var explain by remember { mutableStateOf<Explain?>(null) }
    var picking by remember { mutableStateOf(false) }

    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val askBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        tick++
        if (ok) picking = true
    }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }
    val askBackground = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val chooseCar: () -> Unit = {
        if (CarBluetooth.hasPermission(context)) picking = true else explain = Explain.BLUETOOTH
    }
    val notificationsMissing = Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    AllThisCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Icon(AllThisIcons.Bluetooth, null, tint = AllThisColors.Blue)
            Text("  Bluetooth del coche", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
        }
        val ok = detection == CarDetection.READY
        Notice(detection.label, ok, Modifier.padding(top = 8.dp))
        if (selected.isNotEmpty()) Text("Coche: " + selected.joinToString(", ") { it.name }, style = MaterialTheme.typography.bodyMedium,
            color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp))
        if (detection != CarDetection.NO_BLUETOOTH) SubtleButton(if (selected.isEmpty()) "Elegir el Bluetooth del coche" else "Cambiar el Bluetooth del coche", chooseCar, icon = AllThisIcons.Bluetooth)
        if (selected.isNotEmpty()) {
            if (showParking) SwitchRow("Guardar dónde aparco al desconectar", autoParking, { autoParking = it; CarBluetooth.setAutoParking(context, it) })
            if (showTrips) SwitchRow("Registrar trayectos (de conectar a desconectar)", autoTrips, { autoTrips = it; CarBluetooth.setAutoTrips(context, it) },
                subtitle = "Solo la hora y los puntos de salida y llegada; nunca la ruta.")
            when (detection) {
                CarDetection.NO_LOCATION -> SubtleButton("Permitir la ubicación", { explain = Explain.LOCATION }, icon = AllThisIcons.MyLocation)
                CarDetection.FOREGROUND_ONLY -> SubtleButton("Permitir ubicación «todo el tiempo»", { explain = Explain.BACKGROUND }, icon = AllThisIcons.MyLocation)
                else -> Unit
            }
            if (notificationsMissing) SubtleButton("Permitir el aviso «Aparcado en…»", { askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) }, icon = AllThisIcons.Bell)
        }
        Text(
            "AllThis no busca dispositivos ni se conecta a ellos: solo Android le avisa cuando el coche elegido se conecta o se desconecta. " +
                "Con AllThis cerrada, Android solo da la ubicación si permites «Todo el tiempo»; si no, se guarda la hora y puedes tocar «Guardar aquí».",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 8.dp),
        )
    }

    explain?.let { e ->
        AlertDialog(
            onDismissRequest = { explain = null },
            title = { Text(e.title) },
            text = { Text(e.text) },
            confirmButton = {
                TextButton({
                    explain = null
                    when (e) {
                        Explain.BLUETOOTH -> if (CarBluetooth.needsRuntimePermission) askBluetooth.launch(CarBluetooth.CONNECT_PERMISSION) else picking = true
                        Explain.LOCATION -> askLocation.launch(LocationPermissions.FOREGROUND)
                        Explain.BACKGROUND ->
                            if (!LocationPermissions.hasForeground(context)) askLocation.launch(LocationPermissions.FOREGROUND)
                            else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) context.startActivity(LocationPermissions.appSettings(context))
                            else askBackground.launch(LocationPermissions.BACKGROUND)
                    }
                }) { Text("Continuar") }
            },
            dismissButton = { TextButton({ explain = null }) { Text("Ahora no") } },
        )
    }

    if (picking) DevicePicker(remember { CarBluetooth.bondedDevices(context) }, selected, onDismiss = { picking = false }) { chosen ->
        picking = false
        CarBluetooth.setSelected(context, chosen)
        tick++
    }
}

/** Aviso de varias líneas (las explicaciones de permisos no caben en una píldora). */
@Composable
internal fun Notice(text: String, ok: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .background(if (ok) AllThisColors.SageContainer else AllThisColors.YellowContainer).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Icon(AllThisIcons.Info, null, tint = if (ok) AllThisColors.SageDeep else AllThisColors.Ink, modifier = Modifier.size(18.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = if (ok) AllThisColors.SageDeep else AllThisColors.Ink, modifier = Modifier.padding(start = 8.dp))
    }
}

private enum class Explain(val title: String, val text: String) {
    BLUETOOTH("Dispositivos cercanos",
        "Para ver los dispositivos emparejados y saber cuándo se conecta o se desconecta el coche, Android pide el permiso «Dispositivos cercanos». " +
            "AllThis no busca ni se conecta a nada, y los nombres de los dispositivos no salen del móvil."),
    LOCATION("Ubicación",
        "Para guardar dónde aparcas y los puntos de salida y llegada de cada trayecto, AllThis necesita la ubicación. Se lee una sola vez en cada evento: no se sigue tu recorrido."),
    BACKGROUND("Ubicación «todo el tiempo»",
        "El coche se desconecta cuando AllThis está cerrada, y en ese momento Android solo da la ubicación si permites «Todo el tiempo». " +
            "En la siguiente pantalla, entra en Ubicación y elige esa opción. Sin ella se guarda la hora y te avisamos para que toques «Guardar aquí»."),
}

@Composable
private fun DevicePicker(devices: List<CarDevice>, selected: List<CarDevice>, onDismiss: () -> Unit, onSave: (List<CarDevice>) -> Unit) {
    var chosen by remember { mutableStateOf(selected.map { it.address }.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("¿Cuál es el coche?") },
        text = {
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (devices.isEmpty()) Text("No hay dispositivos emparejados o el Bluetooth está apagado. Empareja el coche en Ajustes › Bluetooth y vuelve aquí.")
                else {
                    Text("Puedes elegir varios (p. ej. el manos libres y la radio del coche).", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    devices.forEach { d ->
                        val on = d.address in chosen
                        Row(Modifier.fillMaxWidth().pressable { chosen = if (on) chosen - d.address else chosen + d.address }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(on, { chosen = if (on) chosen - d.address else chosen + d.address })
                            Text(d.name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton({ onSave(devices.filter { it.address in chosen } + selected.filter { it.address in chosen && devices.none { d -> d.address == it.address } }) }) {
                Text("Guardar")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
}
