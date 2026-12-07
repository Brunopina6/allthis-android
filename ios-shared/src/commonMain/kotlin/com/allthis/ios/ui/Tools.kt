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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Calc
import com.allthis.ios.data.ClockEntry
import com.allthis.ios.data.ClockMath
import com.allthis.ios.data.Daily
import com.allthis.ios.data.EcbRates
import com.allthis.ios.data.Format
import com.allthis.ios.data.Money
import com.allthis.ios.data.Net
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.Store
import com.allthis.ios.data.Time
import com.allthis.ios.data.TripCost
import com.allthis.ios.data.Units
import kotlinx.coroutines.delay
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)

@Composable
private fun Soft(text: String, modifier: Modifier = Modifier) = Text(text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = modifier)

@Composable
private fun Big(text: String, modifier: Modifier = Modifier) = Text(text, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = modifier)

/** Reloj que avanza solo mientras la pantalla está abierta. */
@Composable
private fun rememberNow(stepMs: Long = 1000): Long {
    var now by remember { mutableLongStateOf(Store.now()) }
    LaunchedEffect(stepMs) { while (true) { delay(stepMs); now = Store.now() } }
    return now
}

// ───────────────────────────── Fichaje ─────────────────────────────

@Composable
fun ClockScreen(data: AppData, store: Store, onBack: () -> Unit) {
    val now = rememberNow(15_000)
    val today = Time.local(now).date
    val open = data.clock.firstOrNull { it.end == null }
    var editing by remember { mutableStateOf<ClockEntry?>(null) }
    var hoursText by remember { mutableStateOf(Calc.show(data.weeklyHours)) }
    editing?.let { e -> ClockEditScreen(e, { store.saveClock(it); editing = null }, { store.deleteClock(e.id); editing = null }, { editing = null }); return }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Fichaje y horas", onBack, icon = nodeStyle("work.clock").icon) {
            IconButton({ BackupFiles.share("fichajes-${Format.today()}.csv", ClockMath.csv(data.clock, now)) }) { Icon(AllThisIcons.Share, "Exportar CSV", tint = AllThisColors.SageDark) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    if (open != null) {
                        Soft("Dentro desde las ${Time.hhmm(open.start)}")
                        Big(Time.hours(ClockMath.worked(open, now)), Modifier.testTag("trabajando"))
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton("Fichar salida", store::clockOut, Modifier.fillMaxWidth().testTag("fichar"))
                        SubtleButton("Añadir 15 min de pausa", { store.saveClock(open.copy(pauseMinutes = open.pauseMinutes + 15)) }, Modifier.fillMaxWidth())
                        if (open.pauseMinutes > 0) Soft("Pausa: ${open.pauseMinutes} min")
                    } else {
                        Soft("Fuera")
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton("Fichar entrada", store::clockIn, Modifier.fillMaxWidth().testTag("fichar"))
                    }
                }
            }
            item {
                val week = ClockMath.weekMinutes(data.clock, today, now)
                val bal = ClockMath.weekBalance(data.clock, today, data.weeklyHours, now)
                AllThisCard(Modifier.fillMaxWidth().testTag("semana")) {
                    Title("Esta semana")
                    Text("Hoy: ${Time.hours(ClockMath.minutesOn(data.clock, today, now))} · Semana: ${Time.hours(week)}", color = AllThisColors.Ink)
                    Text(if (bal >= 0) "De más: ${Time.hours(bal)}" else "Faltan: ${Time.hours(-bal)}", color = if (bal >= 0) AllThisColors.SageDeep else AllThisColors.Danger)
                    Spacer(Modifier.height(8.dp))
                    AllThisTextField(hoursText, { v -> hoursText = v; Calc.parse(v)?.takeIf { it in 0.0..168.0 }?.let(store::setWeeklyHours) }, "Jornada semanal (horas)", Modifier.fillMaxWidth().testTag("jornada"), number = true)
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Title("Fichajes")
                    Spacer(Modifier.weight(1f))
                    SubtleButton("Añadir a mano", {
                        val start = Time.millis(LocalDateTime(today, LocalTime(9, 0)))
                        editing = ClockEntry("", start, start + 8 * 3_600_000L)
                    })
                }
            }
            val days = data.clock.sortedByDescending { it.start }.groupBy { ClockMath.day(it) }
            if (days.isEmpty()) item { EmptyState(AllThisIcons.Work, "Sin fichajes", "Pulsa «Fichar entrada» al empezar y «Fichar salida» al acabar.") }
            days.entries.take(60).forEach { (day, list) ->
                item(key = day.toString()) {
                    AllThisCard(Modifier.fillMaxWidth()) {
                        Row { Text(Format.longDate(day), color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); Text(Time.hours(list.sumOf { ClockMath.worked(it, now) }), color = AllThisColors.Ink) }
                        list.forEach { e ->
                            SubtleButton("${Time.hhmm(e.start)} – ${e.end?.let(Time::hhmm) ?: "ahora"}" + (if (e.pauseMinutes > 0) " · pausa ${e.pauseMinutes} min" else "") + (if (e.note.isNotBlank()) " · ${e.note}" else ""),
                                { editing = e }, color = AllThisColors.InkSoft)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClockEditScreen(e: ClockEntry, onSave: (ClockEntry) -> Unit, onDelete: () -> Unit, onBack: () -> Unit) {
    val s = Time.local(e.start)
    var day by remember { mutableStateOf<String?>(s.date.toString()) }
    var start by remember { mutableStateOf(Time.hhmm(e.start)) }
    var end by remember { mutableStateOf(e.end?.let(Time::hhmm).orEmpty()) }
    var pause by remember { mutableStateOf(if (e.pauseMinutes > 0) e.pauseMinutes.toString() else "") }
    var note by remember { mutableStateOf(e.note) }
    var confirm by remember { mutableStateOf(false) }
    fun time(t: String) = Regex("""^(\d{1,2})[:.,h ]?(\d{2})$""").find(t.trim())?.let { m -> m.groupValues[1].toInt().takeIf { it < 24 }?.let { h -> m.groupValues[2].toInt().takeIf { it < 60 }?.let { LocalTime(h, it) } } }
    val d = day?.let { kotlinx.datetime.LocalDate.parse(it) }
    val st = time(start)
    val en = if (end.isBlank()) null else time(end)
    val startMs = if (d != null && st != null) Time.millis(LocalDateTime(d, st)) else null
    val endMs = if (d != null && en != null) Time.millis(LocalDateTime(if (en < st!!) d.plus(1, DateTimeUnit.DAY) else d, en)) else null
    val valid = startMs != null && (end.isBlank() || endMs != null)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (e.id.isBlank()) "Nuevo fichaje" else "Corregir fichaje", onBack) {
            if (e.id.isNotBlank()) IconButton({ confirm = true }) { Icon(AllThisIcons.Delete, "Borrar", tint = AllThisColors.Danger) }
        }
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DateField("Día", day, { day = it })
            AllThisTextField(start, { start = it }, "Entrada (HH:MM)", Modifier.fillMaxWidth().testTag("entrada"), isError = st == null)
            AllThisTextField(end, { end = it }, "Salida (HH:MM, vacío si sigues dentro)", Modifier.fillMaxWidth().testTag("salida"), isError = end.isNotBlank() && en == null)
            AllThisTextField(pause, { pause = it.filter(Char::isDigit) }, "Pausa (minutos)", Modifier.fillMaxWidth(), number = true)
            AllThisTextField(note, { note = it }, "Nota", Modifier.fillMaxWidth())
            PrimaryButton("Guardar", { onSave(e.copy(start = startMs!!, end = endMs, pauseMinutes = pause.toIntOrNull() ?: 0, note = note.trim())) },
                Modifier.fillMaxWidth().testTag("guardar-fichaje"), enabled = valid)
        }
    }
    if (confirm) ConfirmDelete("¿Borrar este fichaje? No se puede deshacer.", { confirm = false; onDelete() }, { confirm = false })
}


// ───────────────────────────── Temporizadores ─────────────────────────────

@Composable
fun TimersScreen(data: AppData, store: Store, onBack: () -> Unit) {
    val now = rememberNow(250)
    var min by remember { mutableStateOf("5") }
    var label by remember { mutableStateOf("") }
    var warn by remember { mutableStateOf<String?>(null) }
    fun add(name: String, seconds: Int) {
        Notifier.requestPermission { ok -> if (!ok) warn = "Sin permiso de avisos: el temporizador funciona, pero no sonará con la app cerrada." }
        store.addTimer(name, seconds)
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Temporizadores", onBack, icon = nodeStyle("tools.timers").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Title("Nuevo")
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AllThisTextField(min, { min = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }, "Minutos", Modifier.weight(1f).testTag("minutos"), number = true)
                        AllThisTextField(label, { label = it }, "Nombre (opcional)", Modifier.weight(1.4f).testTag("nombre-temporizador"))
                    }
                    Spacer(Modifier.height(8.dp))
                    val secs = Calc.parse(min)?.let { (it * 60).toInt() }?.takeIf { it in 1..(24 * 3600) }
                    PrimaryButton("Empezar", { add(label, secs!!); label = "" }, Modifier.fillMaxWidth().testTag("empezar"), enabled = secs != null, icon = AllThisIcons.Play)
                    Spacer(Modifier.height(6.dp))
                    ChoiceChips(listOf(1, 3, 5, 10, 15, 30, 60), -1, { "$it min" }, { add("", it * 60) })
                    Spacer(Modifier.height(6.dp))
                    Row {
                        SubtleButton("Pomodoro 25 min", { add("Pomodoro", 25 * 60) })
                        SubtleButton("Descanso 5 min", { add("Descanso", 5 * 60) })
                    }
                }
            }
            warn?.let { item { AllThisCard(Modifier.fillMaxWidth()) { Text(it, color = AllThisColors.Ink) } } }
            if (data.timers.isEmpty()) item { EmptyState(AllThisIcons.Timer, "Sin temporizadores", "Puedes tener varios a la vez. Avisan aunque cierres la app.") }
            items(data.timers.sortedWith(compareBy({ !it.running }, { it.left(now) })), key = { it.id }) { t ->
                val left = t.left(now)
                AllThisCard(Modifier.fillMaxWidth().testTag("temporizador")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Soft(t.label)
                            Text(if (t.running && left == 0L) "¡Tiempo!" else Time.clock(left), fontSize = 34.sp, fontWeight = FontWeight.Bold,
                                color = if (t.running && left == 0L) AllThisColors.Danger else AllThisColors.Ink, modifier = Modifier.testTag("restante"))
                        }
                        IconButton({ store.deleteTimer(t.id) }) { Icon(AllThisIcons.Delete, "Quitar temporizador", tint = AllThisColors.InkSoft) }
                    }
                    Row {
                        if (t.running && left > 0) SubtleButton("Pausar", { store.pauseTimer(t.id) }, icon = AllThisIcons.Pause)
                        else if (!t.running) SubtleButton("Seguir", { store.startTimer(t.id) }, icon = AllThisIcons.Play)
                        SubtleButton("+1 min", { store.plusMinute(t.id) })
                        SubtleButton("Reiniciar", { store.resetTimer(t.id) })
                    }
                }
            }
        }
    }
}

// ───────────────────────────── Calculadora de trayecto ─────────────────────────────

@Composable
fun TripCalcScreen(data: AppData, onBack: () -> Unit) {
    // Consumo propuesto: el de los repostajes guardados, si hay.
    val fuel = data.records.filter { it.kind == "fuel" }
    var km by remember { mutableStateOf("") }
    var per100 by remember { mutableStateOf("6,5") }
    var price by remember { mutableStateOf("1,55") }
    var people by remember { mutableStateOf("1") }
    var tolls by remember { mutableStateOf("") }
    var round by remember { mutableStateOf(false) }
    val r = TripCost.calc(Calc.parse(km) ?: 0.0, Calc.parse(per100) ?: 0.0, Calc.parse(price) ?: 0.0, people.toIntOrNull() ?: 0, round, Calc.parse(tolls) ?: 0.0)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Calculadora de trayecto", onBack, icon = nodeStyle("garage.calculator").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { AllThisTextField(km, { km = it }, "Distancia (km, solo ida)", Modifier.fillMaxWidth().testTag("km"), number = true) }
            item { AllThisTextField(per100, { per100 = it }, "Consumo (l/100 km o kWh/100 km)", Modifier.fillMaxWidth().testTag("consumo"), number = true) }
            item { AllThisTextField(price, { price = it }, "Precio (€/l o €/kWh)", Modifier.fillMaxWidth().testTag("precio"), number = true) }
            item {
                val last = fuel.mapNotNull { f -> f.amountCents?.let { c -> f.number?.takeIf { it > 0 }?.let { c / 100.0 / it } } }.lastOrNull()
                if (last != null) SubtleButton("Usar el precio del último repostaje (${Calc.show(last, 3)} €/l)", { price = Calc.show(last, 3) })
            }
            item { AllThisTextField(people, { people = it.filter(Char::isDigit) }, "Personas que pagan", Modifier.fillMaxWidth(), number = true) }
            item { AllThisTextField(tolls, { tolls = it }, "Peajes y aparcamiento (€)", Modifier.fillMaxWidth(), number = true) }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Ida y vuelta", color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                    Switch(round, { round = it }, colors = SwitchDefaults.colors(checkedTrackColor = ThemeState.current.accent), modifier = Modifier.testTag("ida-vuelta"))
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("coste")) {
                    if (r == null) Soft("Escribe la distancia, el consumo y el precio.")
                    else {
                        Big("${Calc.show(r.total, 2)} €")
                        Soft("${Calc.show(r.liters, 2)} l o kWh · ${Calc.show(r.perKm * 100, 1)} céntimos por km")
                        if ((people.toIntOrNull() ?: 1) > 1) Text("Por persona: ${Calc.show(r.perPerson, 2)} €", color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

// ───────────────────────────── Calculadoras y conversores ─────────────────────────────

@Composable
fun CalcScreen(onBack: () -> Unit) {
    val tabs = listOf("Calculadora", "Porcentajes", "IVA", "Cuenta", "Unidades", "Monedas")
    var tab by remember { mutableStateOf(tabs.first()) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Calculadoras", onBack, icon = nodeStyle("tools.calc").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { ChoiceChips(tabs, tab, { it }, { tab = it }) }
            item {
                when (tab) {
                    "Calculadora" -> BasicCalc()
                    "Porcentajes" -> Percent()
                    "IVA" -> Vat()
                    "Cuenta" -> Split()
                    "Unidades" -> UnitsCalc()
                    else -> Currency()
                }
            }
        }
    }
}

@Composable
private fun BasicCalc() {
    var expr by remember { mutableStateOf("") }
    val result = if (expr.isBlank()) null else runCatching { Calc.eval(expr) }
    AllThisCard(Modifier.fillMaxWidth()) {
        AllThisTextField(expr, { expr = it }, "Operación", Modifier.fillMaxWidth().testTag("operacion"),
            supporting = "Ejemplos: 12,5*3 · (20+5)/2 · 2^10 · 15% · raiz(81) · sen(30)")
        Spacer(Modifier.height(8.dp))
        val keys = listOf("7", "8", "9", "÷", "4", "5", "6", "×", "1", "2", "3", "−", "0", ",", "%", "+", "(", ")", "^", "√")
        keys.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth()) { row.forEach { k -> SubtleButton(k, { expr += k }, Modifier.weight(1f), color = AllThisColors.Ink) } }
        }
        Row(Modifier.fillMaxWidth()) {
            SubtleButton("Borrar", { expr = expr.dropLast(1) }, Modifier.weight(1f))
            SubtleButton("C", { expr = "" }, Modifier.weight(1f))
            SubtleButton("=", { result?.getOrNull()?.let { expr = Calc.show(it) } }, Modifier.weight(2f).testTag("igual"))
        }
        Spacer(Modifier.height(8.dp))
        when {
            result == null -> {}
            result.isSuccess -> Big("= ${Calc.show(result.getOrThrow())}", Modifier.testTag("resultado"))
            else -> Text(result.exceptionOrNull()?.message ?: "No se puede calcular", color = AllThisColors.Danger)
        }
    }
}

@Composable
private fun NumField(v: String, set: (String) -> Unit, label: String, tag: String) =
    AllThisTextField(v, set, label, Modifier.fillMaxWidth().testTag(tag), number = true, isError = v.isNotBlank() && Calc.parse(v) == null)

@Composable
private fun Percent() {
    var p by remember { mutableStateOf("") }
    var of by remember { mutableStateOf("") }
    val pv = Calc.parse(p); val ov = Calc.parse(of)
    AllThisCard(Modifier.fillMaxWidth()) {
        NumField(p, { p = it }, "Porcentaje (%)", "porcentaje")
        Spacer(Modifier.height(8.dp))
        NumField(of, { of = it }, "Cantidad", "cantidad")
        Spacer(Modifier.height(8.dp))
        if (pv != null && ov != null) {
            Text("El ${Calc.show(pv)} % de ${Calc.show(ov)} es ${Calc.show(Money.percentOf(pv, ov), 2)}", color = AllThisColors.Ink, modifier = Modifier.testTag("resultado"))
            Text("Con descuento del ${Calc.show(pv)} %: ${Calc.show(Money.discount(ov, pv), 2)}", color = AllThisColors.Ink)
            Text("Con subida del ${Calc.show(pv)} %: ${Calc.show(ov * (1 + pv / 100), 2)}", color = AllThisColors.Ink)
            Money.whatPercent(pv, ov)?.let { Text("${Calc.show(pv)} es el ${Calc.show(it, 2)} % de ${Calc.show(ov)}", color = AllThisColors.InkSoft) }
        } else Soft("Escribe un porcentaje y una cantidad.")
    }
}

@Composable
private fun Vat() {
    var amount by remember { mutableStateOf("") }
    var rate by remember { mutableStateOf(21.0) }
    val a = Calc.parse(amount)
    AllThisCard(Modifier.fillMaxWidth()) {
        NumField(amount, { amount = it }, "Importe (€)", "importe-iva")
        Spacer(Modifier.height(8.dp))
        ChoiceChips(listOf(21.0, 10.0, 4.0, 0.0), rate, { "${Calc.show(it)} %" }, { rate = it })
        Spacer(Modifier.height(8.dp))
        if (a != null) {
            val gross = Money.addVat(a, rate); val net = Money.removeVat(a, rate)
            Text("Sumando IVA: ${Calc.show(gross, 2)} € (IVA ${Calc.show(gross - a, 2)} €)", color = AllThisColors.Ink, modifier = Modifier.testTag("resultado"))
            Text("Quitando IVA: ${Calc.show(net, 2)} € (IVA ${Calc.show(a - net, 2)} €)", color = AllThisColors.Ink)
        } else Soft("Escribe un importe.")
    }
}

@Composable
private fun Split() {
    var total by remember { mutableStateOf("") }
    var people by remember { mutableStateOf("2") }
    var tip by remember { mutableStateOf(0.0) }
    val each = Calc.parse(total)?.let { Money.split(it, people.toIntOrNull() ?: 0, tip) }
    AllThisCard(Modifier.fillMaxWidth()) {
        NumField(total, { total = it }, "Total de la cuenta (€)", "total-cuenta")
        Spacer(Modifier.height(8.dp))
        AllThisTextField(people, { people = it.filter(Char::isDigit) }, "Personas", Modifier.fillMaxWidth().testTag("personas"), number = true)
        Spacer(Modifier.height(8.dp))
        Soft("Propina")
        ChoiceChips(listOf(0.0, 5.0, 10.0, 15.0), tip, { if (it == 0.0) "Sin propina" else "${Calc.show(it)} %" }, { tip = it })
        Spacer(Modifier.height(8.dp))
        if (each != null) Big("${Calc.show(each, 2)} € cada uno", Modifier.testTag("resultado")) else Soft("Escribe el total y cuántas personas sois.")
    }
}

@Composable
private fun UnitsCalc() {
    var group by remember { mutableStateOf(Units.groups.keys.first()) }
    val units = Units.groups.getValue(group)
    var from by remember(group) { mutableStateOf(units[0].name) }
    var to by remember(group) { mutableStateOf(units[1].name) }
    var v by remember { mutableStateOf("1") }
    AllThisCard(Modifier.fillMaxWidth()) {
        ChoiceChips(Units.groups.keys.toList(), group, { it }, { group = it })
        Spacer(Modifier.height(10.dp))
        NumField(v, { v = it }, "Valor", "valor-unidad")
        Spacer(Modifier.height(6.dp)); Soft("De")
        ChoiceChips(units.map { it.name }, from, { it }, { from = it })
        Spacer(Modifier.height(6.dp)); Soft("A")
        ChoiceChips(units.map { it.name }, to, { it }, { to = it })
        Spacer(Modifier.height(10.dp))
        val r = Calc.parse(v)?.let { Units.convert(group, it, from, to) }
        if (r != null) Big("${Calc.show(r, 6)} $to", Modifier.testTag("resultado")) else Soft("Escribe un valor válido.")
    }
}

@Composable
private fun Currency() {
    var table by remember { mutableStateOf<EcbRates.Table?>(null) }
    var state by remember { mutableStateOf("Descargando los tipos del BCE…") }
    var amount by remember { mutableStateOf("100") }
    var from by remember { mutableStateOf("EUR") }
    var to by remember { mutableStateOf("USD") }
    LaunchedEffect(Unit) {
        Net.get(EcbRates.URL) { xml -> val t = xml?.let(EcbRates::parse); table = t; state = if (t == null) "No se pudieron descargar los tipos. Comprueba la conexión." else "" }
    }
    AllThisCard(Modifier.fillMaxWidth()) {
        val t = table
        if (t == null) { Soft(state, Modifier.testTag("estado-monedas")); return@AllThisCard }
        NumField(amount, { amount = it }, "Cantidad", "cantidad-moneda")
        val common = listOf("EUR", "USD", "GBP", "CHF", "JPY", "MXN", "CNY").filter { t.rate(it) != null }
        Spacer(Modifier.height(6.dp)); Soft("De")
        ChoiceChips(common, from, { it }, { from = it })
        Spacer(Modifier.height(6.dp)); Soft("A")
        ChoiceChips(common, to, { it }, { to = it })
        Spacer(Modifier.height(10.dp))
        val r = Calc.parse(amount)?.let { t.convert(it, from, to) }
        if (r != null) Big("${Calc.show(r, if (r < 1) 4 else 2)} $to", Modifier.testTag("resultado"))
        Soft("${EcbRates.names[from] ?: from} → ${EcbRates.names[to] ?: to}. Tipos oficiales del BCE del ${Format.date(t.date)}; tu banco aplicará su propio cambio.")
    }
}

// ───────────────────────────── Resumen diario ─────────────────────────────

@Composable
fun DailyScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var warn by remember { mutableStateOf<String?>(null) }
    val today = Format.today()
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Resumen diario", onBack, icon = nodeStyle("agenda.daily").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("Hoy" to today, "Mañana" to today.plus(1, DateTimeUnit.DAY)).forEach { (name, day) ->
                item {
                    AllThisCard(Modifier.fillMaxWidth().testTag("resumen-$name")) {
                        Title("$name · ${Format.longDate(day)}")
                        Spacer(Modifier.height(6.dp))
                        val lines = Daily.lines(data, day)
                        if (lines.isEmpty()) Soft("Nada pendiente.") else lines.forEach { Text("• $it", color = AllThisColors.Ink) }
                    }
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Recibir el resumen cada mañana", color = AllThisColors.Ink)
                            Soft("Un aviso con las tareas, eventos y lo que toca del día. Solo si hay algo.")
                        }
                        Switch(data.dailyOn, { on ->
                            if (!on) store.setDaily(false)
                            else Notifier.requestPermission { ok -> if (ok) { store.setDaily(true); warn = null } else warn = "El iPhone no deja avisar. Actívalo en Ajustes › Notificaciones." }
                        }, colors = SwitchDefaults.colors(checkedTrackColor = ThemeState.current.accent), modifier = Modifier.testTag("resumen-diario"))
                    }
                    if (data.dailyOn) {
                        Spacer(Modifier.height(8.dp))
                        ChoiceChips(listOf(6, 7, 8, 9, 10), data.dailyHour, { "$it:00" }, store::setDailyHour)
                    }
                    warn?.let { Text(it, color = AllThisColors.Danger) }
                }
            }
        }
    }
}
