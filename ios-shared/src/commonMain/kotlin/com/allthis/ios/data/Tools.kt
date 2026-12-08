package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sqrt
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Temporizador: si está en marcha, [endsAt] es cuándo acaba; si está parado, [leftMs] lo que le queda. */
@Serializable
data class TimerItem(val id: String, val label: String, val totalSec: Int, val endsAt: Long? = null, val leftMs: Long = totalSec * 1000L) {
    fun left(now: Long): Long = if (endsAt != null) (endsAt - now).coerceAtLeast(0) else leftMs
    val running get() = endsAt != null
}

@OptIn(ExperimentalTime::class)
object Time {
    private val tz get() = TimeZone.currentSystemDefault()
    fun local(ms: Long): LocalDateTime = Instant.fromEpochMilliseconds(ms).toLocalDateTime(tz)
    fun millis(t: LocalDateTime): Long = t.toInstant(tz).toEpochMilliseconds()
    fun hhmm(ms: Long): String = local(ms).let { "${it.hour.toString().padStart(2, '0')}:${it.minute.toString().padStart(2, '0')}" }
    /** «7 h 30 min», «45 min», «−1 h 05 min». */
    fun hours(minutes: Long): String {
        val m = abs(minutes)
        val s = if (minutes < 0) "−" else ""
        return if (m < 60) "$s$m min" else "$s${m / 60} h ${(m % 60).toString().padStart(2, '0')} min"
    }
    /** «04:59» o «1:02:03». */
    fun clock(ms: Long): String {
        val s = (ms + 999) / 1000
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        fun p(n: Long) = n.toString().padStart(2, '0')
        return if (h > 0) "$h:${p(m)}:${p(sec)}" else "${p(m)}:${p(sec)}"
    }
}

/** Cuentas del fichaje. */
object ClockMath {
    fun worked(e: ClockEntry, now: Long): Long = (((e.end ?: now) - e.start) / 60_000 - e.pauseMinutes).coerceAtLeast(0)
    fun day(e: ClockEntry): LocalDate = Time.local(e.start).date
    fun weekStart(d: LocalDate): LocalDate = d.minus(d.dayOfWeek.ordinal - DayOfWeek.MONDAY.ordinal, DateTimeUnit.DAY)
    fun minutesOn(l: List<ClockEntry>, d: LocalDate, now: Long) = l.filter { day(it) == d }.sumOf { worked(it, now) }
    fun weekMinutes(l: List<ClockEntry>, anyDay: LocalDate, now: Long): Long {
        val from = weekStart(anyDay); val to = from.plus(7, DateTimeUnit.DAY)
        return l.filter { day(it) >= from && day(it) < to }.sumOf { worked(it, now) }
    }
    /** Horas de más (+) o que faltan (−) en la semana respecto a la jornada. */
    fun weekBalance(l: List<ClockEntry>, anyDay: LocalDate, weeklyHours: Double, now: Long) = weekMinutes(l, anyDay, now) - (weeklyHours * 60).roundToLong()

    fun csv(l: List<ClockEntry>, now: Long): String = buildString {
        append("fecha;entrada;salida;pausa_min;trabajado_min;nota\n")
        l.sortedBy { it.start }.forEach { e ->
            append("${day(e)};${Time.hhmm(e.start)};${e.end?.let(Time::hhmm).orEmpty()};${e.pauseMinutes};${worked(e, now)};${e.note.replace(";", ",").replace("\n", " ")}\n")
        }
    }
}

/** Coste de un trayecto en coche. */
object TripCost {
    data class Result(val liters: Double, val total: Double, val perPerson: Double, val perKm: Double)
    fun calc(km: Double, per100: Double, price: Double, people: Int = 1, roundTrip: Boolean = false, tolls: Double = 0.0): Result? {
        if (km <= 0 || per100 <= 0 || price <= 0 || people < 1) return null
        val dist = if (roundTrip) km * 2 else km
        val liters = dist * per100 / 100
        val total = liters * price + tolls * (if (roundTrip) 2 else 1)
        return Result(liters, total, total / people, total / dist)
    }
}

/** Calculadora: + − × ÷ ^ %, paréntesis, √ y funciones científicas. */
object Calc {
    class Error(msg: String) : Exception(msg)

    fun eval(text: String): Double {
        val p = Parser(text.replace('×', '*').replace('÷', '/').replace('−', '-').replace(',', '.').replace(" ", ""))
        val v = p.expr()
        if (p.i < p.s.length) throw Error("Sobra «${p.s.substring(p.i)}»")
        if (v.isNaN() || v.isInfinite()) throw Error("No se puede calcular")
        return v
    }

    private class Parser(val s: String) {
        var i = 0
        fun peek() = s.getOrNull(i)
        fun eat(c: Char): Boolean = if (peek() == c) { i++; true } else false
        fun expr(): Double {
            var v = term()
            while (true) v = when { eat('+') -> v + term(); eat('-') -> v - term(); else -> return v }
        }
        fun term(): Double {
            var v = factor()
            while (true) v = when {
                eat('*') -> v * factor()
                eat('/') -> factor().let { d -> if (d == 0.0) throw Error("No se puede dividir entre cero") else v / d }
                else -> return v
            }
        }
        fun factor(): Double {
            var v = unary()
            if (eat('^')) v = v.pow(factor())
            return v
        }
        fun unary(): Double = when {
            eat('-') -> -unary()
            eat('+') -> unary()
            else -> postfix(primary())
        }
        fun postfix(v0: Double): Double { var v = v0; while (eat('%')) v /= 100; return v }
        fun primary(): Double {
            if (eat('(')) { val v = expr(); if (!eat(')')) throw Error("Falta cerrar un paréntesis"); return v }
            if (eat('√')) return sqrt(unary())
            val start = i
            if (peek()?.isLetter() == true) {
                while (peek()?.isLetter() == true) i++
                val name = s.substring(start, i).lowercase()
                if (name == "pi") return kotlin.math.PI
                if (name == "e") return kotlin.math.E
                val arg = if (peek() == '(') primary() else unary()
                return when (name) {
                    "sqrt", "raiz" -> sqrt(arg)
                    "sin", "sen" -> kotlin.math.sin(Math2.rad(arg))
                    "cos" -> kotlin.math.cos(Math2.rad(arg))
                    "tan" -> kotlin.math.tan(Math2.rad(arg))
                    "log" -> kotlin.math.log10(arg)
                    "ln" -> kotlin.math.ln(arg)
                    else -> throw Error("No conozco «$name»")
                }
            }
            while (peek()?.let { it.isDigit() || it == '.' } == true) i++
            if (start == i) throw Error(if (i >= s.length) "Falta un número" else "No entiendo «${s[i]}»")
            return s.substring(start, i).toDoubleOrNull() ?: throw Error("Número mal escrito")
        }
    }

    private object Math2 { fun rad(deg: Double) = deg * kotlin.math.PI / 180 }

    /** Número para mostrar: «1.234,5», sin ceros de más. */
    fun show(v: Double, decimals: Int = 10): String {
        if (v.isNaN() || v.isInfinite()) return "—"
        val factor = 10.0.pow(decimals)
        val r = kotlin.math.round(v * factor) / factor
        val neg = r < 0
        val a = abs(r)
        val int = a.toLong()
        var frac = ((a - int) * factor).roundToLong().toString().padStart(decimals, '0').trimEnd('0')
        val intTxt = int.toString().reversed().chunked(3).joinToString(".").reversed()
        if (decimals == 0) frac = ""
        return (if (neg && (int != 0L || frac.isNotEmpty())) "−" else "") + intTxt + (if (frac.isNotEmpty()) ",$frac" else "")
    }

    /** Lee «12,5», «1.234,5» o «12.5». */
    fun parse(text: String): Double? {
        val t = text.trim().replace(" ", "").replace("€", "")
        if (t.isEmpty()) return null
        val norm = if (t.contains(',')) t.replace(".", "").replace(',', '.') else t
        return norm.toDoubleOrNull()
    }
}

/** Conversión de unidades. Todas pasan por una unidad base; la temperatura tiene su fórmula. */
object Units {
    data class U(val name: String, val toBase: Double)
    val groups: Map<String, List<U>> = linkedMapOf(
        "Longitud" to listOf(U("mm", 0.001), U("cm", 0.01), U("m", 1.0), U("km", 1000.0), U("pulgada", 0.0254), U("pie", 0.3048), U("yarda", 0.9144), U("milla", 1609.344)),
        "Peso" to listOf(U("g", 1.0), U("kg", 1000.0), U("t", 1_000_000.0), U("onza", 28.349523125), U("libra", 453.59237)),
        "Volumen" to listOf(U("ml", 1.0), U("cl", 10.0), U("l", 1000.0), U("m³", 1_000_000.0), U("taza", 240.0), U("galón (EE. UU.)", 3785.411784), U("onza líquida", 29.5735295625)),
        "Superficie" to listOf(U("m²", 1.0), U("km²", 1_000_000.0), U("hectárea", 10_000.0), U("pie²", 0.09290304), U("acre", 4046.8564224)),
        "Velocidad" to listOf(U("km/h", 1.0), U("m/s", 3.6), U("mph", 1.609344), U("nudo", 1.852)),
        "Datos" to listOf(U("KB", 1.0), U("MB", 1024.0), U("GB", 1024.0 * 1024), U("TB", 1024.0 * 1024 * 1024)),
        "Temperatura" to listOf(U("°C", 0.0), U("°F", 0.0), U("K", 0.0)),
        "Consumo" to listOf(U("l/100 km", 0.0), U("km/l", 0.0), U("mpg (EE. UU.)", 0.0)),
    )

    fun convert(group: String, v: Double, from: String, to: String): Double? {
        if (from == to) return v
        return when (group) {
            "Temperatura" -> {
                val c = when (from) { "°C" -> v; "°F" -> (v - 32) * 5 / 9; else -> v - 273.15 }
                when (to) { "°C" -> c; "°F" -> c * 9 / 5 + 32; else -> c + 273.15 }
            }
            "Consumo" -> {
                if (v <= 0) return null
                val l100 = when (from) { "l/100 km" -> v; "km/l" -> 100 / v; else -> 235.214583 / v }
                when (to) { "l/100 km" -> l100; "km/l" -> 100 / l100; else -> 235.214583 / l100 }
            }
            else -> {
                val list = groups[group] ?: return null
                val f = list.firstOrNull { it.name == from } ?: return null
                val t = list.firstOrNull { it.name == to } ?: return null
                v * f.toBase / t.toBase
            }
        }
    }
}

/** IVA, porcentajes y repartir la cuenta. */
object Money {
    fun addVat(net: Double, rate: Double) = net * (1 + rate / 100)
    fun removeVat(gross: Double, rate: Double) = gross / (1 + rate / 100)
    fun percentOf(p: Double, of: Double) = of * p / 100
    fun discount(price: Double, p: Double) = price * (1 - p / 100)
    /** Qué % es [part] de [whole]. */
    fun whatPercent(part: Double, whole: Double): Double? = if (whole == 0.0) null else part / whole * 100
    fun split(total: Double, people: Int, tipPercent: Double = 0.0): Double? = if (people < 1) null else total * (1 + tipPercent / 100) / people
}

/** Tipos de cambio del Banco Central Europeo (gratis, sin clave). */
object EcbRates {
    const val URL = "https://www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml"
    data class Table(val date: String, val perEuro: Map<String, Double>) {
        val currencies get() = listOf("EUR") + perEuro.keys.sorted()
        fun rate(c: String) = if (c == "EUR") 1.0 else perEuro[c]
        fun convert(v: Double, from: String, to: String): Double? { val a = rate(from) ?: return null; val b = rate(to) ?: return null; return v / a * b }
    }
    private val timeRx = Regex("""time\s*=\s*['"](\d{4}-\d{2}-\d{2})['"]""")
    private val rateRx = Regex("""currency\s*=\s*['"]([A-Z]{3})['"]\s+rate\s*=\s*['"]([0-9.]+)['"]""")
    fun parse(xml: String): Table? {
        val date = timeRx.find(xml)?.groupValues?.get(1) ?: return null
        val rates = rateRx.findAll(xml).mapNotNull { m -> m.groupValues[2].toDoubleOrNull()?.takeIf { it > 0 }?.let { m.groupValues[1] to it } }.toMap()
        return if (rates.isEmpty()) null else Table(date, rates)
    }
    val names = mapOf(
        "EUR" to "Euro", "USD" to "Dólar estadounidense", "GBP" to "Libra esterlina", "CHF" to "Franco suizo", "JPY" to "Yen japonés",
        "CNY" to "Yuan chino", "AUD" to "Dólar australiano", "CAD" to "Dólar canadiense", "MXN" to "Peso mexicano", "BRL" to "Real brasileño",
        "SEK" to "Corona sueca", "NOK" to "Corona noruega", "DKK" to "Corona danesa", "PLN" to "Esloti polaco", "CZK" to "Corona checa",
        "HUF" to "Forinto húngaro", "RON" to "Leu rumano", "TRY" to "Lira turca", "INR" to "Rupia india", "KRW" to "Won surcoreano",
    )
}

/** Resumen del día: lo que toca hoy (o mañana) con los datos guardados. */
object Daily {
    fun lines(d: AppData, day: LocalDate): List<String> {
        val iso = day.toString()
        val out = mutableListOf<String>()
        val tasks = d.tasks.filter { !it.done && it.due != null && it.due <= iso }
        if (tasks.isNotEmpty()) out += "${tasks.size} tarea${if (tasks.size == 1) "" else "s"}: " + tasks.take(3).joinToString(", ") { it.title }
        // Las cuentas atrás que se repiten cuentan el día de cada ocurrencia.
        d.events.filter { Countdowns.next(it, LocalDateTime(day, kotlinx.datetime.LocalTime(0, 0))) == day }.forEach { out += "Hoy: ${it.title}" }
        AgendaCalendar.items(d.copy(tasks = emptyList(), events = emptyList(), records = emptyList()), day, day).forEach { out += "Cita: ${it.title}" + (it.time?.let { t -> " a las $t" } ?: "") }
        // Sin datos de salud (medicación, citas, ciclo ni ficha): este resumen se comparte o se puede enviar al servidor propio.
        d.records.filter { !it.done && it.kind !in DailySummary.sensitive }.forEach { r ->
            val (rIso, text) = RecordSpecs.kind(r.kind)?.reminder?.invoke(r, day) ?: return@forEach
            if (rIso <= iso && (Days.until(rIso, day) ?: -99) >= -7) out += text
        }
        val shopping = d.shopping.count { !it.done }
        if (shopping > 0) out += "Lista de la compra: $shopping producto${if (shopping == 1) "" else "s"}"
        // Documentos que caducan en 30 días o menos, o que ya caducaron.
        out += DocExpiry.lines(d, day)
        FinderUpdates.dailyLine(d)?.let { out += it }
        return out
    }
}
