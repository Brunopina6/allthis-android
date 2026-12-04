package com.allthis.core.location

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.Place
import com.allthis.core.data.prefs.MobilitySettings
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.maps.MapCircle
import com.allthis.core.maps.MapMarker
import com.allthis.core.maps.OsmMap
import com.allthis.core.maps.SPAIN_CENTER
import com.allthis.core.mobility.FencePlanner
import com.allthis.core.mobility.PlaceKind
import kotlinx.coroutines.launch

/** NODE-LOC · Domicilio, lugares guardados y aviso al salir de casa. */
@Composable
fun PlacesScreen(onBack: () -> Unit, data: AllThisData = AllThisData.get) {
    val places by data.places.observePlaces().collectAsStateWithLifecycle(null)
    val settings by data.mobilityPrefs.settings.collectAsStateWithLifecycle(MobilitySettings())
    val placeTasks by data.places.observePlaceTasks().collectAsStateWithLifecycle(emptyList())
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<Place?>(null) }
    var status by remember { mutableStateOf(PlaceGeofences.lastStatus) }
    var fg by remember { mutableStateOf(LocationPermissions.hasForeground(context)) }
    var bg by remember { mutableStateOf(LocationPermissions.hasBackground(context)) }
    var explainBackground by remember { mutableStateOf(false) }
    val resync: () -> Unit = { scope.launch { status = runCatching { PlaceGeofences.sync(context) }.getOrDefault(FenceStatus.ERROR) } }
    LifecycleResumeEffect(Unit) {
        fg = LocationPermissions.hasForeground(context); bg = LocationPermissions.hasBackground(context); resync()
        onPauseOrDispose { }
    }
    val askFg = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { fg = LocationPermissions.hasForeground(context); resync() }
    val askBg = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { bg = LocationPermissions.hasBackground(context); resync() }

    editing?.let { p -> PlaceEditor(p, data, onDone = { editing = null; resync() }); return }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        ScreenTopBar("Lugares y domicilio", onBack, icon = AllThisIcons.Place)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    SwitchRow("Avisarme al salir de casa", settings.leaveHomeAlert, { on ->
                        scope.launch { data.mobilityPrefs.setLeaveHomeAlert(on) }
                        if (on && !fg) askFg.launch(LocationPermissions.FOREGROUND)
                        else if (on && !bg) explainBackground = true
                    }, subtitle = "Si tienes productos pendientes en la lista de la compra. Solo informa: no marca ni borra nada.")
                    Pill(status.label, container = if (status == FenceStatus.ACTIVE || status == FenceStatus.NONE) AllThisColors.SageContainer else AllThisColors.YellowContainer,
                        content = if (status == FenceStatus.ACTIVE || status == FenceStatus.NONE) AllThisColors.SageDeep else AllThisColors.Yellow, icon = AllThisIcons.Info)
                    if (!fg && (settings.leaveHomeAlert || placeTasks.isNotEmpty())) SubtleButton("Conceder ubicación", { askFg.launch(LocationPermissions.FOREGROUND) }, icon = AllThisIcons.MyLocation)
                    else if (fg && !bg && (settings.leaveHomeAlert || placeTasks.isNotEmpty())) SubtleButton("Permitir ubicación «todo el tiempo»", { explainBackground = true }, icon = AllThisIcons.MyLocation)
                    Text("La ubicación no sale del teléfono: Android solo avisa a AllThis al cruzar el límite de un lugar guardado. No se guarda historial de recorridos.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
                }
            }
            val home = places?.firstOrNull { it.kind == PlaceKind.HOME }
            if (places != null && home == null) item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    EmptyState(AllThisIcons.Home, "Indica tu domicilio", "Con tu ubicación actual o tocando en el mapa. Sirve para avisarte al salir y para buscar gasolineras desde casa.")
                    PrimaryButton("Configurar domicilio", { editing = Place(name = "Casa", kind = PlaceKind.HOME, position = SPAIN_CENTER) }, Modifier.fillMaxWidth(), icon = AllThisIcons.Home)
                }
            }
            items(places.orEmpty(), key = { it.id }) { p ->
                val reminders = placeTasks.count { it.placeId == p.id }
                AllThisCard(Modifier.fillMaxWidth(), onClick = { editing = p }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(if (p.kind == PlaceKind.HOME) AllThisIcons.Home else if (p.kind == PlaceKind.WORK) AllThisIcons.Work else if (p.kind == PlaceKind.SHOP) AllThisIcons.Cart else AllThisIcons.Place,
                            AllThisColors.BlueContainer, AllThisColors.Blue)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                            Text(listOfNotNull(p.kind.label, "radio ${p.radiusMeters} m", if (reminders > 0) "$reminders ${if (reminders == 1) "recordatorio" else "recordatorios"}" else null).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                    }
                }
            }
            item { SubtleButton("Añadir otro lugar", { editing = Place(name = "", kind = PlaceKind.OTHER, position = home?.position ?: SPAIN_CENTER) }, icon = AllThisIcons.Add) }
            item {
                Text("Los recordatorios por ubicación se crean desde Recordatorios › nuevo › «Al llegar / al salir de un lugar».", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
        }
    }

    if (explainBackground) AlertDialog(
        onDismissRequest = { explainBackground = false },
        title = { Text("Ubicación «todo el tiempo»") },
        text = { Text("Para avisarte al salir de casa con AllThis cerrada, Android necesita que permitas la ubicación «Todo el tiempo». En la siguiente pantalla elige esa opción. Puedes retirarlo cuando quieras.") },
        confirmButton = { TextButton({
            explainBackground = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) context.startActivity(LocationPermissions.appSettings(context))
            else askBg.launch(LocationPermissions.BACKGROUND)
        }) { Text("Continuar") } },
        dismissButton = { TextButton({ explainBackground = false }) { Text("Ahora no") } },
    )
}

@Composable
private fun PlaceEditor(initial: Place, data: AllThisData, onDone: () -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var kind by remember { mutableStateOf(initial.kind) }
    var pos by remember { mutableStateOf(initial.position) }
    var radius by remember { mutableIntStateOf(initial.radiusMeters) }
    var chosen by remember { mutableStateOf(initial.id != 0L) }
    var locating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val locate: () -> Unit = {
        scope.launch {
            locating = true
            val p = CurrentLocation.get(context)
            locating = false
            if (p != null) { pos = p; chosen = true; error = null } else error = "No se pudo obtener la ubicación. Comprueba que está activada o toca en el mapa."
        }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (LocationPermissions.hasForeground(context)) locate() else error = "Sin permiso de ubicación: toca en el mapa para elegir el punto." }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        ScreenTopBar(if (initial.id == 0L) "Nuevo lugar" else initial.name, onDone, icon = AllThisIcons.Place)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { AllThisTextField(name, { name = it }, "Nombre", placeholder = kind.label) }
            item { ChoiceChips(PlaceKind.entries, kind, { it.label }, { kind = it }) }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SubtleButton(if (locating) "Localizando…" else "Usar mi ubicación actual", { if (LocationPermissions.hasForeground(context)) locate() else ask.launch(LocationPermissions.FOREGROUND) }, icon = AllThisIcons.MyLocation)
                }
            }
            error?.let { item { Pill(it, container = AllThisColors.YellowContainer, content = AllThisColors.Yellow, icon = AllThisIcons.Warning) } }
            item {
                OsmMap(pos, if (chosen) 16.0 else 6.0, if (chosen) listOf(MapMarker("p", pos, name, AllThisColors.Sage, big = true)) else emptyList(),
                    Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(22.dp)),
                    circles = if (chosen) listOf(MapCircle(pos, radius, AllThisColors.Sage)) else emptyList(),
                    onTap = { pos = it; chosen = true; error = null })
                Text("Toca el mapa para colocar el punto exacto.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
            }
            item {
                Text("Radio: $radius m", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                Slider(radius.toFloat(), { radius = (it / 25).toInt() * 25 }, valueRange = FencePlanner.MIN_RADIUS.toFloat()..600f,
                    colors = SliderDefaults.colors(thumbColor = AllThisColors.SageDark, activeTrackColor = AllThisColors.Sage))
                Text("Un radio de 150–250 m evita avisos falsos por imprecisión del GPS.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubtleButton("Cancelar", onDone)
                    PrimaryButton("Guardar", { scope.launch { data.places.save(initial.copy(name = name.ifBlank { kind.label }, kind = kind, position = pos, radiusMeters = radius)); onDone() } },
                        Modifier.weight(1f), enabled = chosen)
                }
            }
            if (initial.id != 0L) item { SubtleButton("Eliminar lugar", { confirmDelete = true }, color = AllThisColors.Danger, icon = AllThisIcons.Delete) }
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("¿Eliminar ${initial.name}?") },
        text = { Text("Sus recordatorios por ubicación se conservan como recordatorios normales.") },
        confirmButton = { TextButton({ confirmDelete = false; scope.launch { data.places.delete(initial.id); onDone() } }) { Text("Eliminar", color = AllThisColors.Danger) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancelar") } },
    )
}

