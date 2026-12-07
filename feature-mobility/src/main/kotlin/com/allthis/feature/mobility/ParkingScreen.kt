package com.allthis.feature.mobility

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.data.model.Parking
import com.allthis.core.data.model.ParkingSource
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.location.CarMaps
import com.allthis.core.location.LocationPermissions
import com.allthis.core.organize.Coords
import com.allthis.core.organize.ParkingMeter
import kotlinx.coroutines.delay
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val es = Locale.forLanguageTag("es-ES")
private val dayFmt = DateTimeFormatter.ofPattern("EEE d 'de' MMM", es)

private fun Long.ldt(): LocalDateTime = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDateTime()
private fun hm(t: LocalDateTime) = "%02d:%02d".format(t.hour, t.minute)

/** «hoy a las 18:32», «ayer a las 9:05» o «lun 3 de dic a las 18:32». */
internal fun whenText(ms: Long, today: LocalDate): String {
    val t = ms.ldt()
    val day = when (t.toLocalDate()) {
        today -> "hoy"
        today.minusDays(1) -> "ayer"
        else -> dayFmt.format(t)
    }
    return "$day a las ${hm(t)}"
}

private fun open(context: Context, intent: Intent, onFail: () -> Unit) {
    try { context.startActivity(intent) } catch (_: ActivityNotFoundException) { onFail() } catch (_: SecurityException) { onFail() }
}

/**
 * 0.9.21 · NODE-APC · Aparcamiento: dónde está el coche (guardado al desconectar el Bluetooth o a mano), mapa y cómo
 * llegar a pie, foto y nota, parquímetro con aviso e historial. Lo que Android no permite en segundo plano se dice aquí.
 */
@Composable
fun ParkingScreen(onBack: () -> Unit, vm: CarLogViewModel = viewModel { CarLogViewModel() }) {
    val context = LocalContext.current
    val parkings by vm.parkings.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val locating by vm.locating.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(vm.now()) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); now = vm.now() } }
    LaunchedEffect(message) { if (message != null) { delay(3500); vm.message.value = null } }
    val today = now.ldt().toLocalDate()
    val current = parkings?.firstOrNull { !it.done }
    val history = parkings.orEmpty().filter { it.done || it.id != current?.id }
    var explainLocation by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Parking?>(null) }
    var openHistory by remember { mutableStateOf<Parking?>(null) }

    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (LocationPermissions.hasForeground(context)) vm.parkHere(context)
        else vm.message.value = "Sin permiso de ubicación no se puede guardar dónde estás"
    }
    val parkHere: () -> Unit = { if (LocationPermissions.hasForeground(context)) vm.parkHere(context) else explainLocation = true }
    current?.let { LaunchedEffect(it.id, it.address) { vm.fillAddress(context, it) } }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        ScreenTopBar("Aparcamiento", onBack, icon = AllThisIcons.Parking)
        message?.let { Pill(it, Modifier.padding(horizontal = 18.dp, vertical = 6.dp), container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, icon = AllThisIcons.Info) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                if (current == null) AllThisCard(Modifier.fillMaxWidth()) {
                    EmptyState(AllThisIcons.Parking, "Sin aparcamiento guardado",
                        "Toca «Guardar aquí ahora» al aparcar, o elige el Bluetooth del coche para que se guarde solo al desconectarlo.")
                } else CurrentParking(current, vm, today, now)
            }
            item {
                PrimaryButton(if (locating) "Localizando…" else "Guardar aquí ahora", parkHere, Modifier.fillMaxWidth().height(60.dp),
                    enabled = !locating, icon = AllThisIcons.MyLocation)
            }
            current?.let { p -> item { MeterCard(p, vm, now) } }
            item { CarBluetoothCard(showParking = true, showTrips = false) }
            if (history.isNotEmpty()) {
                item { Text("Historial", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp)) }
                items(history, key = { it.id }) { p ->
                    AllThisCard(Modifier.fillMaxWidth(), onClick = { openHistory = p }) {
                        Text(p.address.ifBlank { p.position?.let { Coords.display(it) } ?: "Sin ubicación" },
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = AllThisColors.Ink)
                        Text(listOfNotNull(whenText(p.at, today).replaceFirstChar { it.uppercase() }, p.note.ifBlank { null }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                }
            }
        }
    }

    if (explainLocation) AlertDialog(
        onDismissRequest = { explainLocation = false },
        title = { Text("Ubicación") },
        text = { Text("Para guardar dónde está el coche, AllThis lee tu ubicación una sola vez, ahora. No sigue tu recorrido y no sale del móvil.") },
        confirmButton = { TextButton({ explainLocation = false; askLocation.launch(LocationPermissions.FOREGROUND) }) { Text("Continuar") } },
        dismissButton = { TextButton({ explainLocation = false }) { Text("Ahora no") } },
    )
    openHistory?.let { p ->
        AlertDialog(
            onDismissRequest = { openHistory = null },
            title = { Text(whenText(p.at, today).replaceFirstChar { it.uppercase() }) },
            text = { Text(listOfNotNull(p.address.ifBlank { null }, p.position?.let { Coords.display(it) } ?: "Sin ubicación", p.note.ifBlank { null }).joinToString("\n")) },
            confirmButton = {
                if (p.position != null) TextButton({ openHistory = null; open(context, CarMaps.view(p.position!!)) { vm.message.value = "No hay ninguna app de mapas" } }) { Text("Ver en el mapa") }
            },
            dismissButton = { TextButton({ openHistory = null; toDelete = p }) { Text("Borrar", color = AllThisColors.Danger) } },
        )
    }
    toDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("¿Borrar este aparcamiento?") },
            text = { Text("Se borran la ubicación, la nota y la foto. No se puede deshacer.") },
            confirmButton = { TextButton({ toDelete = null; vm.deleteParking(context, p) }) { Text("Borrar", color = AllThisColors.Danger) } },
            dismissButton = { TextButton({ toDelete = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun CurrentParking(p: Parking, vm: CarLogViewModel, today: LocalDate, now: Long) {
    val context = LocalContext.current
    var editingNote by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { vm.setPhoto(context, p, it) } }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) cameraUri?.let { vm.setPhoto(context, p, it) } }
    val noMaps = { vm.message.value = "No hay ninguna app de mapas instalada" }

    AllThisCard(Modifier.fillMaxWidth()) {
        Text("Tu coche está en", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
        Text(p.address.ifBlank { p.position?.let { Coords.display(it) } ?: "Ubicación desconocida" },
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        val minutes = ((now - p.at) / 60_000).coerceAtLeast(0)
        Text("Aparcado ${whenText(p.at, today)}" + (if (minutes in 1..(24 * 60)) " · hace ${com.allthis.core.organize.Drives.formatMinutes(minutes)}" else "") +
            " · " + p.source.label.lowercase(), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
        p.position?.let { pos ->
            Text(Coords.display(pos) + (p.accuracyMeters?.let { " · ±$it m" } ?: ""), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        } ?: Notice(
            if (p.source == ParkingSource.BLUETOOTH) "Sin ubicación: con AllThis cerrada Android no la dio. Si estás junto al coche, toca «Guardar aquí ahora»."
            else "Sin ubicación", false, Modifier.padding(top = 6.dp),
        )
        if (p.note.isNotBlank()) Text(p.note, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp))
        p.photo?.let { rel ->
            val bmp = remember(rel) { runCatching { BitmapFactory.decodeFile(File(context.filesDir, rel).absolutePath) }.getOrNull() }
            bmp?.let { Image(it.asImageBitmap(), "Foto del aparcamiento", Modifier.fillMaxWidth().height(180.dp).padding(top = 10.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop) }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            p.position?.let { pos ->
                SubtleButton("Ver en el mapa", { open(context, CarMaps.view(pos), noMaps) }, icon = AllThisIcons.Map)
                SubtleButton("Cómo llegar", { open(context, CarMaps.walkTo(pos), noMaps) }, icon = AllThisIcons.Walk)
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SubtleButton(if (p.note.isBlank()) "Añadir nota" else "Editar nota", { editingNote = true }, icon = AllThisIcons.Edit)
            SubtleButton("Hacer foto", {
                runCatching { cameraTarget(context) }.onSuccess { cameraUri = it; runCatching { takePhoto.launch(it) }.onFailure { vm.message.value = "No hay cámara disponible" } }
            }, icon = AllThisIcons.Photo)
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SubtleButton("Foto de la galería", { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, icon = AllThisIcons.Image)
            if (p.photo != null) SubtleButton("Quitar foto", { vm.removePhoto(context, p) }, color = AllThisColors.Danger)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SubtleButton("Ya he recogido el coche", { vm.pickUp(p) }, icon = AllThisIcons.Check)
            SubtleButton("Borrar", { confirmDelete = true }, color = AllThisColors.Danger, icon = AllThisIcons.Delete)
        }
    }

    if (editingNote) {
        var text by remember { mutableStateOf(p.note) }
        AlertDialog(
            onDismissRequest = { editingNote = false },
            title = { Text("Nota") },
            text = { AllThisTextField(text, { text = it }, "Planta, plaza, color de la columna…", singleLine = false, minLines = 2) },
            confirmButton = { TextButton({ editingNote = false; vm.saveNote(p, text) }) { Text("Guardar") } },
            dismissButton = { TextButton({ editingNote = false }) { Text("Cancelar") } },
        )
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("¿Borrar este aparcamiento?") },
        text = { Text("Se borran la ubicación, la nota, la foto y el aviso del parquímetro. No se puede deshacer.") },
        confirmButton = { TextButton({ confirmDelete = false; vm.deleteParking(context, p) }) { Text("Borrar", color = AllThisColors.Danger) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancelar") } },
    )
}

private val DURATIONS = listOf(30, 60, 90, 120, 180)
private val WARNINGS = listOf(5, 10, 15)

@Composable
private fun MeterCard(p: Parking, vm: CarLogViewModel, now: Long) {
    AllThisCard(Modifier.fillMaxWidth()) {
        Text("Parquímetro", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
        val ends = p.meterEndsAt
        if (ends != null) {
            val left = ParkingMeter.remainingMinutes(ends.ldt(), now.ldt())
            Text(ParkingMeter.label(ends.ldt(), now.ldt()), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = if (left in 1..p.warnMinutes.toLong()) AllThisColors.Danger else if (left > 0) AllThisColors.SageDeep else AllThisColors.InkSoft)
            Text("Hasta las ${hm(ends.ldt())}" + (if (left > 0) " · aviso ${p.warnMinutes} min antes" else ""),
                style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
            if (p.isDemo) Text("Ejemplo: no programa ningún aviso.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            SubtleButton("Quitar el parquímetro", { vm.clearMeter(p) }, color = AllThisColors.Danger, icon = AllThisIcons.Close)
        } else {
            var minutes by remember { mutableIntStateOf(60) }
            var warn by remember { mutableIntStateOf(10) }
            var custom by remember { mutableStateOf("") }
            Text("Cuánto has pagado", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
            ChoiceChips(DURATIONS, minutes.takeIf { custom.isBlank() } ?: -1, { com.allthis.core.organize.Drives.formatMinutes(it.toLong()) }, { minutes = it; custom = "" })
            AllThisTextField(custom, { custom = it.filter(Char::isDigit).take(4) }, "Otro (minutos)", number = true)
            Text("Avisarme antes", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
            ChoiceChips(WARNINGS, warn, { "$it min" }, { warn = it })
            PrimaryButton("Poner parquímetro", {
                val m = custom.toIntOrNull() ?: minutes
                ParkingMeter.check(m, warn)?.let { vm.message.value = it } ?: vm.setMeter(p, m, warn)
            }, Modifier.fillMaxWidth().padding(top = 8.dp), icon = AllThisIcons.Timer)
        }
    }
}
