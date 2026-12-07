package com.allthis.core.organize

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// =====================================================================================================
// 0.9.20 · NODE-SUM · Suministros (luz, gas y agua) con lecturas del contador. Lógica pura, sin red.
// Unidades enteras para no arrastrar errores de redondeo:
//  · lecturas y consumos en milésimas de la unidad (kWh o m³): 1234,567 m³ = 1_234_567;
//  · precio por unidad en millonésimas de euro (µ€): 0,154321 €/kWh = 154_321;
//  · importes en céntimos. Las cuentas se hacen con BigDecimal y se redondean una sola vez, al final (mitad hacia arriba).
// =====================================================================================================

enum class SupplyType(val label: String, val unit: String) {
    POWER("Luz", "kWh"), GAS_M3("Gas (m³)", "m³"), GAS_KWH("Gas (kWh)", "kWh"), WATER("Agua", "m³");

    companion object {
        fun parse(key: String?): SupplyType = entries.firstOrNull { it.name == key } ?: POWER
    }
}

/** Una lectura del contador. [meterChanged]: el contador se cambió y esta lectura empieza de cero. */
data class MeterReading(val date: LocalDate, val milli: Long, val meterChanged: Boolean = false)

/** Consumo entre dos lecturas seguidas. [costCents] = consumo × precio + la parte de la cuota fija de esos días. */
data class SupplyPeriod(val from: LocalDate, val to: LocalDate, val days: Long, val milli: Long, val energyCents: Long, val feeCents: Long) {
    val costCents get() = energyCents + feeCents
}

/** Previsión de un mes (365/12 días) con el consumo medio diario. */
data class SupplyForecast(val dailyMilli: BigDecimal, val monthMilli: Long, val monthCents: Long)

object Supplies {
    private val THOUSAND = BigDecimal(1000)
    private val MILLION = BigDecimal(1_000_000)
    private val MONTH_DAYS = BigDecimal(365).divide(BigDecimal(12), 10, RoundingMode.HALF_UP)

    private fun parseDecimal(text: String, maxDecimals: Int): BigDecimal? {
        val t = text.trim().replace(" ", "")
        if (t.isEmpty() || !Regex("""^\d+([.,]\d+)?$""").matches(t)) return null
        val v = t.replace(',', '.').toBigDecimal()
        return if (v.scale() > maxDecimals) null else v
    }

    /** «1234,567» → 1_234_567 milésimas. Hasta 3 decimales; sin separador de miles. */
    fun parseReading(text: String): Long? = parseDecimal(text, 3)?.multiply(THOUSAND)?.toLong()

    /** «0,154321» → 154_321 µ€. Hasta 6 decimales; tiene que ser mayor que cero. */
    fun parsePrice(text: String): Long? = parseDecimal(text, 6)?.multiply(MILLION)?.toLong()?.takeIf { it > 0 }

    private fun plain(v: BigDecimal, minDecimals: Int): String {
        val s = v.stripTrailingZeros().let { if (it.scale() < minDecimals) it.setScale(minDecimals) else it }
        return s.toPlainString().replace('.', ',')
    }

    /** 1_234_567 → «1234,567»; 1_000_000 → «1000». */
    fun formatReading(milli: Long): String = plain(BigDecimal(milli).divide(THOUSAND), 0)

    /** 154_321 → «0,154321»; 150_000 → «0,15». */
    fun formatPrice(micro: Long): String = plain(BigDecimal(micro).divide(MILLION), 2)

    /** Orden de las lecturas: por fecha; a igualdad de fecha se respeta el orden en que se apuntaron. */
    fun sorted(readings: List<MeterReading>): List<MeterReading> = readings.sortedBy { it.date }

    /** Coste de la energía o el agua: consumo × precio, en céntimos (redondeado al final). */
    fun energyCents(milli: Long, priceMicro: Long): Long =
        BigDecimal(milli).multiply(BigDecimal(priceMicro)).divide(BigDecimal(10_000_000), 0, RoundingMode.HALF_UP).toLong()

    /** Parte proporcional de la cuota fija mensual para [days] días (12 cuotas al año repartidas entre 365 días). */
    fun feeCents(monthlyFeeCents: Long?, days: Long): Long {
        if (monthlyFeeCents == null || monthlyFeeCents <= 0 || days <= 0) return 0
        return BigDecimal(monthlyFeeCents).multiply(BigDecimal(days * 12)).divide(BigDecimal(365), 0, RoundingMode.HALF_UP).toLong()
    }

    /** Coste de un periodo: consumo × precio + parte de la cuota fija. Calculado con BigDecimal y redondeado una vez. */
    fun periodCents(milli: Long, days: Long, priceMicro: Long, monthlyFeeCents: Long?): Long {
        val energy = BigDecimal(milli).multiply(BigDecimal(priceMicro)).divide(BigDecimal(10_000_000), 10, RoundingMode.HALF_UP)
        val fee = if (monthlyFeeCents == null || monthlyFeeCents <= 0 || days <= 0) BigDecimal.ZERO
        else BigDecimal(monthlyFeeCents).multiply(BigDecimal(days * 12)).divide(BigDecimal(365), 10, RoundingMode.HALF_UP)
        return energy.add(fee).setScale(0, RoundingMode.HALF_UP).toLong()
    }

    /**
     * Periodos entre lecturas seguidas. El tramo que termina en una lectura con «contador cambiado» no se puede
     * calcular (no se sabe cuánto marcó el contador viejo al final) y se salta; también los tramos de 0 días.
     */
    fun periods(readings: List<MeterReading>, priceMicro: Long, monthlyFeeCents: Long?): List<SupplyPeriod> =
        sorted(readings).zipWithNext().mapNotNull { (a, b) ->
            val days = ChronoUnit.DAYS.between(a.date, b.date)
            val milli = b.milli - a.milli
            if (b.meterChanged || days <= 0 || milli < 0) return@mapNotNull null
            val total = periodCents(milli, days, priceMicro, monthlyFeeCents)
            val fee = feeCents(monthlyFeeCents, days)
            SupplyPeriod(a.date, b.date, days, milli, total - fee, fee)
        }

    /** Consumo medio diario (milésimas por día) de todos los periodos válidos; null si no hay ninguno. */
    fun dailyAverage(periods: List<SupplyPeriod>): BigDecimal? {
        val days = periods.sumOf { it.days }
        if (days <= 0) return null
        return BigDecimal(periods.sumOf { it.milli }).divide(BigDecimal(days), 6, RoundingMode.HALF_UP)
    }

    /** Previsión de un mes con el consumo medio diario: consumo y coste (consumo × precio + cuota fija completa). */
    fun monthlyForecast(periods: List<SupplyPeriod>, priceMicro: Long, monthlyFeeCents: Long?): SupplyForecast? {
        val daily = dailyAverage(periods) ?: return null
        val month = daily.multiply(MONTH_DAYS)
        val energy = month.multiply(BigDecimal(priceMicro)).divide(BigDecimal(10_000_000), 10, RoundingMode.HALF_UP)
        val cents = energy.add(BigDecimal(monthlyFeeCents?.coerceAtLeast(0) ?: 0)).setScale(0, RoundingMode.HALF_UP).toLong()
        return SupplyForecast(daily, month.setScale(0, RoundingMode.HALF_UP).toLong(), cents)
    }

    /**
     * Comprueba una lectura nueva (o editada) frente a las demás. Devuelve el aviso, o null si está bien.
     * Una lectura menor que la anterior solo se admite si el usuario marca «contador cambiado».
     */
    fun check(others: List<MeterReading>, new: MeterReading, unit: String): String? {
        if (new.milli < 0) return "Escribe una lectura válida"
        val list = sorted(others)
        val prev = list.lastOrNull { !it.date.isAfter(new.date) }
        val next = list.firstOrNull { it.date.isAfter(new.date) }
        if (!new.meterChanged && prev != null && new.milli < prev.milli) {
            return "La lectura (${formatReading(new.milli)} $unit) es menor que la anterior (${formatReading(prev.milli)} $unit del ${day(prev.date)}). " +
                "Revisa el número o, si te han cambiado el contador, marca «Contador cambiado»."
        }
        if (next != null && !next.meterChanged && new.milli > next.milli) {
            return "La lectura (${formatReading(new.milli)} $unit) es mayor que la siguiente (${formatReading(next.milli)} $unit del ${day(next.date)}). Revisa el número o la fecha."
        }
        return null
    }

    private fun day(d: LocalDate) = "${d.dayOfMonth}/${d.monthValue}/${d.year}"
}
