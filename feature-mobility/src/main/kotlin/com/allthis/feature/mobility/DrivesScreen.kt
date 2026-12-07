package com.allthis.feature.mobility

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.data.model.DriveEntry
import com.allthis.core.data.model.Vehicle
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.TimePill
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.organize.DistanceSource
import com.allthis.core.organize.Drive
import com.allthis.core.organize.DrivePurpose
import com.allthis.core.organize.Drives
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val es = Locale.forLanguageTag("es-ES")
private val monthFmt = DateTimeFormatter.ofPattern("LLLL 'de' yyyy", es)
private val dayFmt = DateTimeFormatter.ofPattern("EEE d", es)
private fun hm(t: LocalDateTime) = "%02d:%02d".format(t.hour, t.minute)

/** «24,3 km», «≈ 31,8 km (aprox.)» o «sin km». */
private fun kmText(d: Drive) = when {
    d.meters == null -> "sin km"
    d.source.approximate -> "≈ ${Drives.formatKm(d.meters!!)} aprox."
    else -> Drives.formatKm(d.meters!!)
}

/**
 * 0.9.21 · NODE-TRY · Trayectos: automáticos con el Bluetooth del coche (hora y puntos de salida y llegada) y a mano
 * (cuentakilómetros o km escritos); laborales o personales, vehículo del garaje, resumen por mes, coste por km y CSV.
 */
@Composable
fun DrivesScreen(onBack: () -> Unit, vm: CarLogViewModel = viewModel { CarLogViewModel() }) {
    val context = LocalContext.current
    val drives by vm.drives.collectAsStateWithLifecycle()
    val price by vm.price.collectAsStateWithLifecycle()
    val vehicles by vm.vehicles.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) { if (message != null) { delay(3500); vm.message.value = null } }
    var now by remember { mutableStateOf(vm.nowDateTime()) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); now = vm.nowDateTime() } }
    var monthText by rememberSaveable { mutableStateOf(YearMonth.from(now).toString()) }
    val month = YearMonth.parse(monthText)
    var editing by remember { mutableStateOf<DriveEntry?>(null) }
    var editingPrice by remember { mutableStateOf(false) }

    editing?.let { e ->
        DriveEditor(e, vehicles.orEmpty(), now, vm, onClose = { editing = null })
        return
    }

    val all = drives.orEmpty()
    val open = all.filter { it.drive.isOpen }
    val ofMonth = all.filter { !it.drive.isOpen && YearMonth.from(it.drive.start) == month }
    val summary = Drives.month(all.map { it.drive }, month, price)

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        ScreenTopBar("Trayectos", onBack, icon = AllThisIcons.Route)
        message?.let { Pill(it, Modifier.padding(horizontal = 18.dp, vertical = 6.dp), container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, icon = AllThisIcons.Info) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(open, key = { "open-${it.id}" }) { e ->
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Trayecto en curso", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.SageDeep)
                    Text("Salida a las ${hm(e.drive.start)} · ${Drives.formatMinutes(Drives.minutes(e.drive, now))}", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
                    Text("Termina solo al desconectar el coche. Si no llegó el aviso, termínalo a mano.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    SubtleButton("Terminar ahora", { vm.finishNow(e) }, icon = AllThisIcons.Check)
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(AllThisIcons.ChevronLeft, "Mes anterior", Modifier.pressable { monthText = month.minusMonths(1).toString() }.padding(12.dp), tint = AllThisColors.SageDark)
                    Text(monthFmt.format(month).replaceFirstChar { it.uppercase() }, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = AllThisColors.Ink, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Icon(AllThisIcons.ChevronRight, "Mes siguiente", Modifier.pressable { monthText = month.plusMonths(1).toString() }.padding(12.dp), tint = AllThisColors.SageDark)
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth()) {
                        SummaryCell("Laborales", Drives.formatKm(summary.workMeters), "${summary.workCount} ${if (summary.workCount == 1) "trayecto" else "trayectos"}",
                            summary.workCostCents?.let { Drives.formatEuros(it) }, Modifier.weight(1f))
                        SummaryCell("Personales", Drives.formatKm(summary.personalMeters), "${summary.personalCount} ${if (summary.personalCount == 1) "trayecto" else "trayectos"}",
                            summary.personalCostCents?.let { Drives.formatEuros(it) }, Modifier.weight(1f))
                    }
                    Text("Total ${Drives.formatKm(summary.totalMeters)} · ${summary.count} ${if (summary.count == 1) "trayecto" else "trayectos"} · ${Drives.formatMinutes(summary.minutes)} al volante" +
                        (summary.totalCostCents?.let { " · ${Drives.formatEuros(it)}" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 10.dp))
                    if (summary.approxMeters > 0) Text("Incluye ${Drives.formatKm(summary.approxMeters)} aproximados en línea recta.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    if (summary.withoutDistance > 0) Text("${summary.withoutDistance} ${if (summary.withoutDistance == 1) "trayecto sin km" else "trayectos sin km"}: complétalos para la declaración.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.Peach)
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtleButton(price?.let { "Coste: ${Drives.formatPrice(it)}" } ?: "Coste por km", { editingPrice = true }, icon = AllThisIcons.Wallet)
                        SubtleButton("Exportar CSV", {
                            val csv = Drives.csv(ofMonth.map { it.drive }, price)
                            if (ofMonth.isEmpty()) vm.message.value = "No hay trayectos en este mes"
                            else if (!shareCsv(context, csv, "trayectos-$month.csv")) vm.message.value = "No se pudo compartir"
                        }, icon = AllThisIcons.Export)
                    }
                }
            }
            item {
                PrimaryButton("Añadir trayecto", {
                    val start = now.withSecond(0).withNano(0)
                    editing = DriveEntry(0, Drive(start.minusMinutes(30), start, DrivePurpose.WORK, source = DistanceSource.ODOMETER,
                        vehicle = vehicles.orEmpty().singleOrNull()?.name.orEmpty()), vehicles.orEmpty().singleOrNull()?.id)
                }, Modifier.fillMaxWidth(), icon = AllThisIcons.Add)
            }
            if (ofMonth.isEmpty()) item {
                AllThisCard(Modifier.fillMaxWidth()) { EmptyState(AllThisIcons.Route, "Sin trayectos este mes", "Añádelos a mano o elige el Bluetooth del coche para registrarlos solos.") }
            }
            items(ofMonth, key = { it.id }) { e -> DriveRow(e, onOpen = { editing = e }, onToggle = { vm.togglePurpose(e) }) }
            item { CarBluetoothCard(showParking = false, showTrips = true) }
            item {
                Text("La distancia automática es la línea recta entre el punto de salida y el de llegada: es aproximada y suele quedarse corta. " +
                    "AllThis no graba la ruta para no gastar batería. Para la declaración de km usa el cuentakilómetros o escribe los km.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
        }
    }

    if (editingPrice) {
        var text by remember { mutableStateOf(price?.let { Drives.formatPrice(it).removeSuffix(" €/km") }.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editingPrice = false },
            title = { Text("Coste por km") },
            text = {
                Column {
                    Text("El precio que tú quieras usar (p. ej. el que te paga la empresa por km). Déjalo vacío para no calcular costes.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    AllThisTextField(text, { text = it }, "€ por km", number = true, placeholder = "0,26")
                }
            },
            confirmButton = { TextButton({ vm.setPrice(text) { editingPrice = false } }) { Text("Guardar") } },
            dismissButton = { TextButton({ editingPrice = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun SummaryCell(title: String, km: String, count: String, cost: String?, modifier: Modifier) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
        Text(km, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Text(listOfNotNull(count, cost).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
    }
}

@Composable
private fun DriveRow(e: DriveEntry, onOpen: () -> Unit, onToggle: () -> Unit) {
    val d = e.drive
    AllThisCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(dayFmt.format(d.start).replaceFirstChar { it.uppercase() } + " · ${hm(d.start)}–${d.end?.let { hm(it) } ?: "…"}" +
                    " · ${Drives.formatMinutes(Drives.minutes(d, d.end ?: d.start))}",
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = AllThisColors.Ink)
                Text(listOfNotNull(kmText(d), d.source.label.takeIf { d.source == DistanceSource.ODOMETER || d.source == DistanceSource.TYPED },
                    d.vehicle.ifBlank { null }, if (d.auto) "Bluetooth" else null).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = if (d.meters == null) AllThisColors.Peach else AllThisColors.InkSoft)
                if (d.note.isNotBlank()) Text(d.note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            Spacer(Modifier.width(8.dp))
            val work = d.purpose == DrivePurpose.WORK
            Pill(d.purpose.label, Modifier.pressable(onClick = onToggle), container = if (work) AllThisColors.BlueContainer else AllThisColors.PeachContainer,
                content = if (work) AllThisColors.Blue else AllThisColors.Peach)
        }
    }
}

private enum class KmMode(val label: String) { ODOMETER("Cuentakilómetros"), TYPED("Km escritos"), AUTO("Aprox. (Bluetooth)") }

@Composable
private fun DriveEditor(initial: DriveEntry, vehicles: List<Vehicle>, now: LocalDateTime, vm: CarLogViewModel, onClose: () -> Unit) {
    val d0 = initial.drive
    var date by remember { mutableStateOf(d0.day) }
    var startMin by remember { mutableIntStateOf(d0.start.hour * 60 + d0.start.minute) }
    var endMin by remember { mutableIntStateOf((d0.end ?: now).let { it.hour * 60 + it.minute }) }
    var purpose by remember { mutableStateOf(d0.purpose) }
    var vehicleId by remember { mutableStateOf(initial.vehicleId) }
    val modes = KmMode.entries.filter { it != KmMode.AUTO || d0.source == DistanceSource.STRAIGHT_LINE || (d0.auto && d0.source == DistanceSource.NONE) }
    var mode by remember {
        mutableStateOf(when (d0.source) {
            DistanceSource.ODOMETER -> KmMode.ODOMETER
            DistanceSource.TYPED -> KmMode.TYPED
            else -> if (KmMode.AUTO in modes) KmMode.AUTO else KmMode.ODOMETER
        })
    }
    fun km(m: Long?) = m?.let { Drives.kmDecimal(it).trimEnd('0').trimEnd(',') }.orEmpty()
    var odo0 by remember { mutableStateOf(km(d0.odoStartMeters)) }
    var odo1 by remember { mutableStateOf(km(d0.odoEndMeters)) }
    var typed by remember { mutableStateOf(if (d0.source == DistanceSource.TYPED) km(d0.meters) else "") }
    var note by remember { mutableStateOf(d0.note) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        ScreenTopBar(if (initial.id == 0L) "Nuevo trayecto" else "Trayecto", onClose, icon = AllThisIcons.Route)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FormSection("Cuándo") {
                DateTimeRow(date, null, { date = it }, null)
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Salida", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                    TimePill(startMin, { startMin = it }, title = "Salida")
                    Text("Llegada", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                    TimePill(endMin, { endMin = it }, title = "Llegada")
                }
                if (endMin < startMin) Text("La llegada es del día siguiente.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            FormSection("Tipo") { ChoiceChips(DrivePurpose.entries, purpose, { it.label }, { purpose = it }) }
            if (vehicles.isNotEmpty()) FormSection("Vehículo") {
                val options = listOf<Vehicle?>(null) + vehicles
                ChoiceChips(options, options.firstOrNull { it?.id == vehicleId }, { it?.name ?: "Ninguno" }, { vehicleId = it?.id })
            }
            FormSection("Kilómetros") {
                ChoiceChips(modes, mode, { it.label }, { mode = it })
                when (mode) {
                    KmMode.ODOMETER -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AllThisTextField(odo0, { odo0 = it }, "Km iniciales", Modifier.weight(1f), number = true)
                        AllThisTextField(odo1, { odo1 = it }, "Km finales", Modifier.weight(1f), number = true)
                    }
                    KmMode.TYPED -> AllThisTextField(typed, { typed = it }, "Km recorridos", number = true)
                    KmMode.AUTO -> Text(
                        (d0.meters?.let { "≈ ${Drives.formatKm(it)} en línea recta entre la salida y la llegada. " } ?: "Sin los dos puntos no hay distancia. ") +
                            "Es aproximado: para la declaración, mejor el cuentakilómetros o los km escritos.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                    )
                }
            }
            FormSection("Nota") { AllThisTextField(note, { note = it }, "Cliente, motivo…", singleLine = false) }
            error?.let { Pill(it, container = AllThisColors.YellowContainer, content = AllThisColors.Ink, icon = AllThisIcons.Warning) }
            PrimaryButton("Guardar", {
                val start = LocalDateTime.of(date, LocalTime.of(startMin / 60, startMin % 60))
                val endDay = if (endMin < startMin) date.plusDays(1) else date
                val end = if (d0.isOpen && initial.id != 0L && endMin == startMin) null else LocalDateTime.of(endDay, LocalTime.of(endMin / 60, endMin % 60))
                val o0 = Drives.parseKm(odo0); val o1 = Drives.parseKm(odo1); val t = Drives.parseKm(typed)
                val vehicle = vehicles.firstOrNull { it.id == vehicleId }
                val drive = when (mode) {
                    KmMode.ODOMETER -> {
                        Drives.checkOdometer(o0, o1)?.let { error = it; return@PrimaryButton }
                        d0.copy(meters = o1!! - o0!!, source = DistanceSource.ODOMETER, odoStartMeters = o0, odoEndMeters = o1)
                    }
                    KmMode.TYPED -> {
                        if (t == null) { error = "Escribe los km recorridos"; return@PrimaryButton }
                        d0.copy(meters = t, source = DistanceSource.TYPED, odoStartMeters = null, odoEndMeters = null)
                    }
                    KmMode.AUTO -> d0
                }.copy(start = start, end = end, purpose = purpose, vehicle = vehicle?.name ?: if (vehicleId == null) "" else d0.vehicle, note = note.trim())
                Drives.check(drive)?.let { error = it; return@PrimaryButton }
                vm.saveDrive(initial.copy(drive = drive, vehicleId = vehicle?.id), onClose)
            }, Modifier.fillMaxWidth(), icon = AllThisIcons.Check)
            if (initial.id != 0L) SubtleButton("Borrar trayecto", { confirmDelete = true }, color = AllThisColors.Danger, icon = AllThisIcons.Delete)
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("¿Borrar este trayecto?") },
        text = { Text("No se puede deshacer.") },
        confirmButton = { TextButton({ confirmDelete = false; vm.deleteDrive(initial.id, onClose) }) { Text("Borrar", color = AllThisColors.Danger) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancelar") } },
    )
}
