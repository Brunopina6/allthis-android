package com.allthis.feature.records

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.data.model.LifeRecord
import com.allthis.core.data.model.METER_CHANGED
import com.allthis.core.data.model.RecordKind
import com.allthis.core.data.model.toMeterReading
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.organize.MeterReading
import com.allthis.core.organize.Supplies
import com.allthis.core.organize.SupplyType
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

// =====================================================================================================
// 0.9.20 · NODE-SUM · Suministros: luz, gas y agua con lecturas del contador. Los precios los escribe el usuario
// (los de su factura); no se hace ninguna llamada de red. El precio oficial de la luz por horas y el OCR, pronto.
// =====================================================================================================

private fun typeStyle(t: SupplyType): Triple<ImageVector, Color, Color> = when (t) {
    SupplyType.POWER -> Triple(AllThisIcons.Bolt, AllThisColors.YellowContainer, AllThisColors.Yellow)
    SupplyType.GAS_M3, SupplyType.GAS_KWH -> Triple(AllThisIcons.Flame, AllThisColors.PeachContainer, AllThisColors.Peach)
    SupplyType.WATER -> Triple(AllThisIcons.Water, AllThisColors.BlueContainer, AllThisColors.Blue)
}

/** Milésimas (o milésimas por día) a unidades con [decimals] decimales: 9_750 → «9,75». */
private fun units(milli: BigDecimal, decimals: Int = 2): String =
    milli.divide(BigDecimal(1000), decimals, RoundingMode.HALF_UP).stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }
        .toPlainString().replace('.', ',')

private fun units(milli: Long, decimals: Int = 2) = units(BigDecimal(milli), decimals)

@Composable
internal fun SuppliesList(vm: RecordsViewModel, open: OpenEditor) {
    val records by vm.records.collectAsStateWithLifecycle()
    val today = remember { vm.today() }
    var expanded by rememberSaveable { mutableStateOf(setOf<Long>()) }
    var toDelete by remember { mutableStateOf<LifeRecord?>(null) }
    var reading by remember { mutableStateOf<Pair<LifeRecord, LifeRecord?>?>(null) } // suministro y lectura (null = nueva)
    val all = records.orEmpty()
    val supplies = all.filter { it.kind == RecordKind.SUPPLY }
    val readingsOf = all.filter { it.kind == RecordKind.SUPPLY_READING }.groupBy { it.parentId }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        addButton("Añadir suministro") { open(Specs.supply, null, null) }
        if (records != null && supplies.isEmpty()) item {
            EmptyState(AllThisIcons.Bolt, "Aún no hay suministros", "Añade la luz, el gas o el agua con el precio de tu factura y apunta las lecturas del contador: verás el consumo, el coste de cada periodo y una previsión del mes.")
        }
        items(supplies, key = { it.id }) { s ->
            val type = SupplyType.parse(s.status)
            val (icon, bg, fg) = typeStyle(type)
            val price = s.target ?: 0
            val list = readingsOf[s.id].orEmpty().sortedWith(compareBy<LifeRecord> { it.date }.thenBy { it.id })
            val meter = list.mapNotNull { it.toMeterReading() }
            val periods = Supplies.periods(meter, price, s.amountCents)
            val last = periods.lastOrNull()
            val daily = Supplies.dailyAverage(periods)
            val forecast = Supplies.monthlyForecast(periods, price, s.amountCents)
            val isOpen = s.id in expanded
            AllThisCard(Modifier.fillMaxWidth()) {
                CardHeader(icon, bg, fg, s.title, listOfNotNull(type.label, s.person.ifBlank { null }, if (s.isDemo) "Ejemplo" else null).joinToString(" · "))
                Pills {
                    Pill("${Supplies.formatPrice(price)} €/${type.unit}", icon = AllThisIcons.Wallet)
                    s.amountCents?.takeIf { it > 0 }?.let { Pill("Cuota ${money(it)}/mes", icon = AllThisIcons.Repeat) }
                    list.lastOrNull()?.let { r -> Pill("Última lectura ${Supplies.formatReading(r.progress ?: 0)} ${type.unit} · ${dateShort(r.date ?: today, today)}", icon = AllThisIcons.History) }
                }
                if (last != null) {
                    Column(Modifier.padding(top = 10.dp)) {
                        Text("Último periodo (${last.days} días, del ${dateShort(last.from, today)} al ${dateShort(last.to, today)})",
                            style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("${units(last.milli)} ${type.unit}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                            Text(money(last.costCents), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = fg)
                        }
                        if (last.feeCents > 0) Text("${money(last.energyCents)} de consumo + ${money(last.feeCents)} de cuota fija", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    Pills {
                        daily?.let { Pill("Media ${units(it)} ${type.unit}/día", container = bg, content = fg, icon = AllThisIcons.Trend) }
                        forecast?.let { Pill("Previsión del mes ${units(it.monthMilli, 1)} ${type.unit} · ${money(it.monthCents)}", container = bg, content = fg, icon = AllThisIcons.CalendarToday) }
                    }
                } else Text(
                    if (list.isEmpty()) "Apunta la primera lectura del contador." else "Con otra lectura verás el consumo y el coste del periodo.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp),
                )
                if (isOpen) {
                    SectionTitle("Lecturas", Modifier.padding(top = 10.dp))
                    list.asReversed().forEach { r ->
                        val idx = list.indexOf(r)
                        val prev = list.getOrNull(idx - 1)
                        val changed = r.status == METER_CHANGED
                        val diff = if (prev != null && !changed && r.date != null && prev.date != null) (r.progress ?: 0) - (prev.progress ?: 0) else null
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${Supplies.formatReading(r.progress ?: 0)} ${type.unit}", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
                                Text(listOfNotNull(r.date?.let { dateShort(it, today) }, diff?.let { "+${units(it)} ${type.unit}" },
                                    if (changed) "contador cambiado" else null, r.note.ifBlank { null }).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall, color = if (changed) AllThisColors.Peach else AllThisColors.InkSoft)
                            }
                            IconAction(AllThisIcons.Edit, "Corregir la lectura") { reading = s to r }
                            IconAction(AllThisIcons.Delete, "Eliminar la lectura") { toDelete = r }
                        }
                    }
                }
                CardActions(s.title, { open(Specs.supply, s, null) }, { toDelete = s }) {
                    SubtleButton("Añadir lectura", { reading = s to null }, icon = AllThisIcons.Add)
                    if (list.isNotEmpty()) SubtleButton(if (isOpen) "Ocultar lecturas" else "Lecturas · ${list.size}",
                        { expanded = if (isOpen) expanded - s.id else expanded + s.id }, icon = AllThisIcons.History)
                }
            }
        }
        if (supplies.isNotEmpty()) item {
            NoteCard("Los precios los escribes tú, con los de tu factura: AllThis no consulta ninguna web. El coste es una estimación (consumo × precio + la parte de la cuota fija), sin impuestos ni alquiler del contador si no los incluyes en el precio. Pronto: precio oficial de la luz por horas y lecturas con la cámara.")
        }
    }
    reading?.let { (s, r) ->
        val others = readingsOf[s.id].orEmpty().filter { it.id != r?.id }.mapNotNull { it.toMeterReading() }
        ReadingDialog(s, r, others, today, onSave = { vm.saveReading(it) { reading = null } }, onDismiss = { reading = null })
    }
    toDelete?.let { r ->
        if (r.kind == RecordKind.SUPPLY) ConfirmDelete("¿Eliminar «${r.title}»?", "Se borran el suministro y todas sus lecturas.", { vm.delete(r) }, { toDelete = null })
        else ConfirmDelete("¿Eliminar esta lectura?", "Se recalculan el consumo y el coste sin ella.", { vm.delete(r) }, { toDelete = null })
    }
}

/** Lectura nueva o corregida. Avisa en el momento si es menor que la anterior; con «Contador cambiado» se admite. */
@Composable
private fun ReadingDialog(supply: LifeRecord, initial: LifeRecord?, others: List<MeterReading>, today: LocalDate, onSave: (LifeRecord) -> Unit, onDismiss: () -> Unit) {
    val unit = SupplyType.parse(supply.status).unit
    var date by rememberSaveable { mutableStateOf(initial?.date ?: today) }
    var value by rememberSaveable { mutableStateOf(initial?.progress?.let { Supplies.formatReading(it) } ?: "") }
    var changed by rememberSaveable { mutableStateOf(initial?.status == METER_CHANGED) }
    var note by rememberSaveable { mutableStateOf(initial?.note ?: "") }
    val milli = Supplies.parseReading(value)
    val warning = milli?.let { Supplies.check(others, MeterReading(date, it, changed), unit) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Nueva lectura" else "Corregir lectura") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DateTimeRow(date, null, { date = it }, null)
                AllThisTextField(value, { value = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(12) }, "Lectura ($unit)", number = true,
                    placeholder = others.maxByOrNull { it.date }?.let { Supplies.formatReading(it.milli) } ?: "0",
                    isError = value.isNotBlank() && (milli == null || warning != null),
                    supporting = if (value.isNotBlank() && milli == null) "Escribe el número del contador (hasta 3 decimales)" else null)
                if (warning != null) Text(warning, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger)
                SwitchRow("Contador cambiado", changed, { changed = it }, subtitle = "La lectura empieza de nuevo; el tramo anterior no se cuenta")
                AllThisTextField(note, { note = it.take(80) }, "Nota (opcional)")
            }
        },
        confirmButton = {
            TextButton({
                val base = initial ?: LifeRecord(kind = RecordKind.SUPPLY_READING, parentId = supply.id, title = "Lectura", isDemo = supply.isDemo)
                onSave(base.copy(date = date, progress = milli, status = if (changed) METER_CHANGED else "", note = note.trim()))
            }, enabled = milli != null && warning == null) { Text("Guardar") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
}
