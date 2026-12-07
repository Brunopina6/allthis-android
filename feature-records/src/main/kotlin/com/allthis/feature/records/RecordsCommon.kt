package com.allthis.feature.records

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.allthis.core.data.model.DebtDirection
import com.allthis.core.data.model.LifeRecord
import com.allthis.core.data.model.RecordKind
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.finance.Money
import com.allthis.core.organize.Itinerary
import com.allthis.core.organize.Supplies
import com.allthis.core.organize.SupplyType
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

// =====================================================================================================
// Piezas compartidas por todas las pantallas de registros (0.9.18).
// =====================================================================================================

internal val es: Locale = Locale.forLanguageTag("es-ES")
private val shortFmt = DateTimeFormatter.ofPattern("d MMM", es)
private val longFmt = DateTimeFormatter.ofPattern("d MMM yyyy", es)
private val dayFmt = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM 'de' yyyy", es)

/** «6 dic» este año; «6 dic 2025» si es de otro año. */
internal fun dateShort(d: LocalDate, today: LocalDate) = (if (d.year == today.year) shortFmt else longFmt).format(d).replace(".", "")
internal fun dateLong(d: LocalDate) = dayFmt.format(d).replaceFirstChar { it.uppercase() }
internal fun money(cents: Long) = Money.format(cents)

/** «hoy», «mañana», «en 5 días», «hace 3 días». */
internal fun relDays(d: LocalDate, today: LocalDate): String {
    val n = java.time.temporal.ChronoUnit.DAYS.between(today, d)
    return when {
        n == 0L -> "hoy"; n == 1L -> "mañana"; n == -1L -> "ayer"
        n > 1 -> "en $n días"; else -> "hace ${-n} días"
    }
}

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, modifier = modifier.padding(top = 4.dp))
}

@Composable
internal fun IconAction(icon: ImageVector, description: String, tint: Color = AllThisColors.InkMuted, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).semantics { role = Role.Button }.pressable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(20.dp))
    }
}

/** Mensaje breve que desaparece solo. */
@Composable
internal fun MessagePill(message: MutableStateFlow<String?>, text: String?) {
    LaunchedEffect(text) { if (text != null) { kotlinx.coroutines.delay(3500); message.value = null } }
    text?.let { Pill(it, Modifier.padding(horizontal = 18.dp, vertical = 6.dp), container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, icon = AllThisIcons.Info) }
}

@Composable
internal fun NoteCard(text: String, container: Color = AllThisColors.BlueContainer, tint: Color = AllThisColors.Blue, icon: ImageVector = AllThisIcons.Info) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(container).padding(14.dp)) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink)
    }
}

/** Cabecera de una tarjeta: icono pastel, título, subtítulo y algo a la derecha. */
@Composable
internal fun CardHeader(icon: ImageVector, container: Color, tint: Color, title: String, subtitle: String?, trailing: (@Composable () -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconBadge(icon, container, tint, size = 42.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

/** Fila de botones de una tarjeta: acciones a la izquierda; editar y eliminar a la derecha. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CardActions(name: String, edit: (() -> Unit)?, delete: () -> Unit, content: @Composable () -> Unit = {}) {
    // Los botones de texto se reparten en varias líneas si no caben; editar y eliminar quedan siempre a la derecha.
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) { content() }
        if (edit != null) IconAction(AllThisIcons.Edit, "Editar $name", onClick = edit)
        IconAction(AllThisIcons.Delete, "Eliminar $name", onClick = delete)
    }
}

/** Confirmación antes de borrar (nunca se borra nada sin preguntar). */
@Composable
internal fun ConfirmDelete(title: String, text: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton({ onConfirm(); onDismiss() }) { Text("Eliminar", color = AllThisColors.Danger) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
}

@Composable
internal fun Progress(fraction: Float, color: Color = AllThisColors.Sage) {
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
        color = color, trackColor = AllThisColors.SurfaceSubtle, drawStopIndicator = {},
    )
}

/** Fecha opcional con «Añadir fecha» / «Quitar». */
@Composable
internal fun OptionalDate(label: String, value: LocalDate?, today: LocalDate, onChange: (LocalDate?) -> Unit, removable: Boolean = true) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
        Spacer(Modifier.size(4.dp))
        if (value == null) SubtleButton("Añadir fecha", { onChange(today) }, icon = AllThisIcons.CalendarToday)
        else Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { DateTimeRow(value, null, { onChange(it) }, null) }
            if (removable) SubtleButton("Quitar", { onChange(null) }, color = AllThisColors.InkSoft)
        }
    }
}

/** Selector de fecha suelto. No deja elegir días futuros si [notAfter] no es null. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PickDateDialog(initial: LocalDate, title: String, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit, notAfter: LocalDate? = null) {
    val limit = notAfter?.plusDays(1)?.atStartOfDay()?.toInstant(ZoneOffset.UTC)?.toEpochMilli()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
        selectableDates = object : androidx.compose.material3.SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = limit == null || utcTimeMillis < limit
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton({ state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }; onDismiss() }) { Text("Aceptar") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    ) { DatePicker(state, title = { Text(title, Modifier.padding(start = 24.dp, top = 16.dp)) }) }
}

/** Devuelve una función que pide el permiso de notificaciones si hace falta (Android 13+). */
@Composable
internal fun rememberNotificationAsk(): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    return {
        val granted = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!granted) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

internal val listPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 40.dp)

// =====================================================================================================
// Editor genérico: cada tipo de registro dice qué campos usa ([EditorSpec]). Así todos los formularios se
// parecen y se comportan igual (obligatorios, importes, fechas, aviso).
// =====================================================================================================

internal data class EditorSpec(
    val kind: RecordKind,
    val newTitle: String,
    val editTitle: String,
    val titleLabel: String,
    val titlePlaceholder: String = "",
    val personLabel: String? = null,
    val personPlaceholder: String = "",
    val placeLabel: String? = null,
    val placePlaceholder: String = "",
    /** Opciones de [LifeRecord.status] (clave → texto). */
    val statusLabel: String? = null,
    val statusOptions: List<Pair<String, String>> = emptyList(),
    val tags: Boolean = false,
    val dateLabel: String? = null,
    /** La fecha empieza puesta (hoy) y no se puede quitar. */
    val dateRequired: Boolean = false,
    val endDateLabel: String? = null,
    val amountLabel: String? = null,
    val amountRequired: Boolean = false,
    val direction: Boolean = false,
    val everyDays: Boolean = false,
    val goal: Boolean = false,
    val noteLabel: String = "Nota",
    val notePlaceholder: String = "",
    val noteLines: Int = 2,
    val notifyLabel: String? = null,
    val notifySubtitle: String? = null,
    // ---- 0.9.19
    /** [LifeRecord.status] fijo para los nuevos (p. ej. el apartado de la ficha de emergencia) cuando no hay opciones. */
    val fixedStatus: String? = null,
    val tagsLabel: String = "Etiquetas",
    val tagsPlaceholder: String = "papeles, viaje, invierno",
    val tagsSupporting: String = "Separadas por comas",
    /** Si no está vacío, las etiquetas se eligen de esta lista (varias a la vez) en lugar de escribirlas. */
    val tagOptions: List<String> = emptyList(),
    /** Si no está vacío, [LifeRecord.person] se elige de esta lista (p. ej. quién pagó). */
    val personOptions: List<String> = emptyList(),
    /** Cantidad ([LifeRecord.progress]) y unidad. */
    val quantity: Boolean = false,
    /** Segundo importe en euros guardado en [LifeRecord.target] (céntimos), p. ej. el precio objetivo. */
    val targetMoneyLabel: String? = null,
    /** Hora opcional «HH:mm» guardada en [LifeRecord.unit]. */
    val time: Boolean = false,
    /** Título del apartado de importes (por defecto «Importe»). */
    val amountSection: String? = null,
    // ---- 0.9.20
    /** Receta: raciones ([LifeRecord.progress]), tiempo en minutos ([LifeRecord.target]) e ingredientes, uno por línea ([LifeRecord.place]). */
    val recipe: Boolean = false,
    /** Suministro: precio por unidad en millonésimas de euro ([LifeRecord.target]); la unidad sale del tipo elegido. */
    val unitPrice: Boolean = false,
)

private fun moneyText(cents: Long) = Money.format(cents, decimals = true).filter { it.isDigit() || it == ',' || it == '.' || it == '-' }

/** Varias opciones a la vez; ninguna marcada se interpreta según el contexto (p. ej. «entre todos»). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MultiChips(options: List<String>, selected: Set<String>, onToggle: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            val sel = o in selected
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(if (sel) AllThisColors.SageContainer else AllThisColors.SurfaceSubtle)
                    .semantics { role = Role.Checkbox }.pressable { onToggle(o) }.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (sel) { Icon(AllThisIcons.Check, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)) }
                Text(o, style = MaterialTheme.typography.labelLarge, color = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecordEditor(spec: EditorSpec, initial: LifeRecord?, parentId: Long?, today: LocalDate, onCancel: () -> Unit, onSave: (LifeRecord) -> Unit) {
    var title by rememberSaveable { mutableStateOf(initial?.title ?: "") }
    var person by rememberSaveable { mutableStateOf(initial?.person?.ifBlank { null } ?: spec.personOptions.firstOrNull() ?: "") }
    var place by rememberSaveable { mutableStateOf(initial?.place ?: "") }
    var status by rememberSaveable { mutableStateOf(initial?.status?.ifBlank { null } ?: spec.statusOptions.firstOrNull()?.first ?: "") }
    var tags by rememberSaveable { mutableStateOf(initial?.tags?.joinToString(", ") ?: "") }
    var date by rememberSaveable { mutableStateOf(initial?.date ?: if (spec.dateRequired) today else null) }
    var endDate by rememberSaveable { mutableStateOf(initial?.endDate) }
    var amount by rememberSaveable { mutableStateOf(initial?.amountCents?.let { Money.format(it, decimals = true).replace("€", "").replace(" ", "").trim() } ?: "") }
    var targetMoney by rememberSaveable { mutableStateOf(if (spec.targetMoneyLabel != null) initial?.target?.let { moneyText(it) } ?: "" else "") }
    var quantity by rememberSaveable { mutableStateOf(if (spec.quantity) initial?.progress?.toString() ?: "" else "") }
    var time by rememberSaveable { mutableStateOf(if (spec.time) initial?.unit ?: "" else "") }
    var direction by rememberSaveable { mutableStateOf(initial?.direction ?: DebtDirection.OWED_TO_ME) }
    var every by rememberSaveable { mutableStateOf((initial?.everyDays ?: 3).toString()) }
    var target by rememberSaveable { mutableStateOf(initial?.target?.toString() ?: "") }
    var unit by rememberSaveable { mutableStateOf(initial?.unit ?: "") }
    var note by rememberSaveable { mutableStateOf(initial?.note ?: "") }
    var notify by rememberSaveable { mutableStateOf(initial?.notify ?: (spec.notifyLabel != null)) }
    val ask = rememberNotificationAsk()

    val cents = amount.takeIf { it.isNotBlank() }?.let { Money.parse(it) }
    val amountError = (spec.amountRequired && (cents == null || cents <= 0)) || (amount.isNotBlank() && cents == null)
    val everyN = every.toIntOrNull()?.takeIf { it in 1..365 }
    val everyError = spec.everyDays && everyN == null
    val targetN = target.toLongOrNull()?.takeIf { it > 0 }
    val targetError = spec.goal && targetN == null
    val endError = date != null && endDate != null && endDate!!.isBefore(date)
    val targetCents = targetMoney.takeIf { it.isNotBlank() }?.let { Money.parse(it) }
    val targetMoneyError = targetMoney.isNotBlank() && (targetCents == null || targetCents <= 0)
    val quantityN = quantity.toLongOrNull()
    val quantityError = quantity.isNotBlank() && quantityN == null
    val parsedTime = Itinerary.parseTime(time)
    val timeError = time.isNotBlank() && parsedTime == null
    // 0.9.20: receta (raciones y minutos) y precio por unidad del suministro.
    var servings by rememberSaveable { mutableStateOf(if (spec.recipe) initial?.progress?.toString() ?: "" else "") }
    var minutes by rememberSaveable { mutableStateOf(if (spec.recipe) initial?.target?.toString() ?: "" else "") }
    var price by rememberSaveable { mutableStateOf(if (spec.unitPrice) initial?.target?.let { Supplies.formatPrice(it) } ?: "" else "") }
    val servingsN = servings.toLongOrNull()?.takeIf { it > 0 }
    val servingsError = servings.isNotBlank() && servingsN == null
    val minutesN = minutes.toLongOrNull()?.takeIf { it >= 0 }
    val minutesError = minutes.isNotBlank() && minutesN == null
    val priceMicro = Supplies.parsePrice(price)
    val priceError = spec.unitPrice && priceMicro == null
    val tagList = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    val valid = title.isNotBlank() && !amountError && !everyError && !targetError && !endError && !targetMoneyError && !quantityError && !timeError &&
        !servingsError && !minutesError && !priceError

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            FormSection(spec.titleLabel) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(title, { title = it }, spec.titleLabel, placeholder = spec.titlePlaceholder.ifBlank { null }, isError = title.isBlank(),
                        supporting = if (title.isBlank()) "Obligatorio" else null)
                    spec.personLabel?.let { label ->
                        if (spec.personOptions.isNotEmpty()) {
                            Text(label, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                            ChoiceChips((spec.personOptions + person).filter { it.isNotBlank() }.distinct(), person, { it }, { person = it })
                        } else AllThisTextField(person, { person = it }, label, placeholder = spec.personPlaceholder.ifBlank { null })
                    }
                    spec.placeLabel?.let { AllThisTextField(place, { place = it }, it, placeholder = spec.placePlaceholder.ifBlank { null }) }
                    if (spec.statusLabel != null && spec.statusOptions.isNotEmpty()) {
                        Text(spec.statusLabel, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                        ChoiceChips(spec.statusOptions.map { it.first }, status, { k -> spec.statusOptions.first { it.first == k }.second }, { status = it })
                    }
                    if (spec.tagOptions.isNotEmpty()) {
                        Text(spec.tagsLabel, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                        MultiChips((spec.tagOptions + tagList).distinct(), tagList.toSet()) { o ->
                            tags = (if (o in tagList) tagList - o else tagList + o).joinToString(", ")
                        }
                        Text(spec.tagsSupporting, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    } else if (spec.tags) AllThisTextField(tags, { tags = it }, spec.tagsLabel, placeholder = spec.tagsPlaceholder, supporting = spec.tagsSupporting)
                    if (spec.quantity) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AllThisTextField(quantity, { quantity = it.filter { c -> c.isDigit() }.take(6) }, "Cantidad", Modifier.weight(1f), number = true, placeholder = "1",
                            isError = quantityError)
                        AllThisTextField(unit, { unit = it.take(16) }, "Unidad", Modifier.weight(1f), placeholder = "uds., kg, l…")
                    }
                    if (spec.time) AllThisTextField(time, { time = it.take(5) }, "Hora (opcional)", placeholder = "09:30", isError = timeError,
                        supporting = if (timeError) "Escribe la hora como 09:30" else null)
                    if (spec.recipe) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AllThisTextField(servings, { servings = it.filter { c -> c.isDigit() }.take(3) }, "Raciones", Modifier.weight(1f), number = true, placeholder = "4",
                            isError = servingsError)
                        AllThisTextField(minutes, { minutes = it.filter { c -> c.isDigit() }.take(4) }, "Tiempo (min)", Modifier.weight(1f), number = true, placeholder = "30",
                            isError = minutesError)
                    }
                }
            }
        }
        if (spec.recipe) item {
            FormSection("Ingredientes") {
                AllThisTextField(place, { place = it }, "Ingredientes", singleLine = false, minLines = 5, placeholder = "200 g de arroz\n2 huevos",
                    supporting = "Uno por línea. Se comparan con tu despensa por el nombre")
            }
        }
        if (spec.amountLabel != null || spec.direction || spec.goal || spec.everyDays || spec.targetMoneyLabel != null || spec.unitPrice) item {
            FormSection(spec.amountSection ?: if (spec.everyDays) "Riego" else if (spec.goal) "Meta" else "Importe") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (spec.direction) ChoiceChips(DebtDirection.entries, direction, { it.label }, { direction = it })
                    if (spec.unitPrice) AllThisTextField(price, { price = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(12) },
                        "Precio por ${SupplyType.parse(status).unit} (€)", number = true, placeholder = "0,1543", isError = priceError,
                        supporting = if (priceError) "Escribe el precio de tu factura (hasta 6 decimales)" else "Míralo en tu factura o en tu contrato")
                    spec.amountLabel?.let {
                        AllThisTextField(amount, { amount = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(12) }, it, number = true, placeholder = "0,00",
                            isError = amountError, supporting = if (amountError) "Escribe un importe válido" else null)
                    }
                    spec.targetMoneyLabel?.let {
                        AllThisTextField(targetMoney, { targetMoney = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(12) }, it, number = true, placeholder = "0,00",
                            isError = targetMoneyError, supporting = if (targetMoneyError) "Escribe un importe válido" else null)
                    }
                    if (spec.everyDays) AllThisTextField(every, { every = it.filter { c -> c.isDigit() }.take(3) }, "Regar cada (días)", number = true, isError = everyError,
                        supporting = if (everyError) "Un número del 1 al 365" else null)
                    if (spec.goal) {
                        AllThisTextField(target, { target = it.filter { c -> c.isDigit() }.take(9) }, "Meta", number = true, placeholder = "600", isError = targetError,
                            supporting = if (targetError) "Escribe un número mayor que cero" else null)
                        AllThisTextField(unit, { unit = it.take(16) }, "Unidad", placeholder = "€, km, libros, horas…")
                    }
                }
            }
        }
        if (spec.dateLabel != null || spec.endDateLabel != null) item {
            FormSection("Fechas") {
                Column {
                    spec.dateLabel?.let { OptionalDate(it, date, today, { d -> date = d }, removable = !spec.dateRequired) }
                    spec.endDateLabel?.let { OptionalDate(it, endDate, date ?: today, { d -> endDate = d }) }
                    if (endError) Text("La segunda fecha no puede ser anterior a la primera", color = AllThisColors.Danger, style = MaterialTheme.typography.bodySmall)
                    if (spec.notifyLabel != null) SwitchRow(spec.notifyLabel, notify, { v -> notify = v; if (v) ask() }, subtitle = spec.notifySubtitle)
                }
            }
        } else if (spec.notifyLabel != null) item {
            FormSection("Aviso") { SwitchRow(spec.notifyLabel, notify, { v -> notify = v; if (v) ask() }, subtitle = spec.notifySubtitle) }
        }
        item {
            FormSection(spec.noteLabel) {
                AllThisTextField(note, { note = it }, spec.noteLabel, singleLine = spec.noteLines <= 1, minLines = spec.noteLines, placeholder = spec.notePlaceholder.ifBlank { null })
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SubtleButton("Cancelar", onCancel)
                PrimaryButton("Guardar", {
                    val base = initial ?: LifeRecord(kind = spec.kind, title = "", parentId = parentId)
                    onSave(base.copy(
                        title = title.trim(), person = person.trim(), place = place.trim(),
                        status = if (spec.statusOptions.isNotEmpty()) status else base.status.ifBlank { spec.fixedStatus ?: "" },
                        tags = if (spec.tags || spec.tagOptions.isNotEmpty()) tagList else base.tags,
                        date = date, endDate = endDate,
                        amountCents = if (spec.amountLabel != null) cents else base.amountCents,
                        direction = if (spec.direction) direction else base.direction,
                        everyDays = if (spec.everyDays) everyN else base.everyDays,
                        target = when { spec.goal -> targetN; spec.targetMoneyLabel != null -> targetCents; spec.recipe -> minutesN; spec.unitPrice -> priceMicro; else -> base.target },
                        unit = when {
                            spec.goal || spec.quantity -> unit.trim()
                            spec.time -> parsedTime?.let { "%02d:%02d".format(it.hour, it.minute) } ?: ""
                            else -> base.unit
                        },
                        progress = when { spec.goal -> base.progress ?: 0; spec.quantity -> quantityN; spec.recipe -> servingsN; else -> base.progress },
                        note = note.trim(), notify = spec.notifyLabel != null && notify,
                    ))
                }, Modifier.weight(1f), enabled = valid)
            }
        }
    }
}

/** Lista con botón de añadir arriba, estado vacío y nota final. */
internal fun LazyListScope.addButton(text: String, onClick: () -> Unit) {
    item { PrimaryButton(text, onClick, Modifier.fillMaxWidth(), icon = AllThisIcons.Add) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Pills(content: @Composable () -> Unit) {
    FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}
