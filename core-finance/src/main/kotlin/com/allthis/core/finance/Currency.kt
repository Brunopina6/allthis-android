package com.allthis.core.finance

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate

/**
 * Tipos de cambio de referencia del Banco Central Europeo (BCE): euros frente a ~30 monedas, publicados
 * los días laborables hacia las 16:00 CET. Gratuitos y sin clave. Son orientativos: los bancos y las
 * tarjetas aplican su propio cambio y comisiones.
 */
data class RateTable(val date: LocalDate, val perEuro: Map<String, BigDecimal>) {
    /** Monedas disponibles, con el euro primero. */
    val currencies: List<String> get() = listOf("EUR") + perEuro.keys.sorted()

    fun rate(code: String): BigDecimal? = if (code == "EUR") BigDecimal.ONE else perEuro[code]

    /** Convierte [amount] de [from] a [to] pasando por el euro. Null si alguna moneda no está en la tabla. */
    fun convert(amount: BigDecimal, from: String, to: String): BigDecimal? {
        val rf = rate(from) ?: return null
        val rt = rate(to) ?: return null
        if (from == to) return amount
        return amount.divide(rf, MathContext.DECIMAL64).multiply(rt, MathContext.DECIMAL64)
    }

    /** Cuántas unidades de [to] vale 1 de [from]. */
    fun unit(from: String, to: String): BigDecimal? = convert(BigDecimal.ONE, from, to)
}

object EcbRates {
    const val URL = "https://www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml"

    private val timeRx = Regex("""time\s*=\s*['"](\d{4}-\d{2}-\d{2})['"]""")
    private val rateRx = Regex("""currency\s*=\s*['"]([A-Z]{3})['"]\s+rate\s*=\s*['"]([0-9.]+)['"]""")

    /** Lee el XML diario del BCE. Null si no tiene fecha o no trae ningún tipo válido. */
    fun parse(xml: String): RateTable? {
        val date = timeRx.find(xml)?.groupValues?.get(1)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
        val rates = rateRx.findAll(xml).mapNotNull { m ->
            val r = m.groupValues[2].toBigDecimalOrNull()?.takeIf { it.signum() > 0 } ?: return@mapNotNull null
            m.groupValues[1] to r
        }.toMap()
        return if (rates.isEmpty()) null else RateTable(date, rates)
    }

    /** Redondeo para mostrar: 2 decimales normalmente, más si la cantidad es pequeña (p. ej. 0,0061 JPY→EUR). */
    fun display(v: BigDecimal): BigDecimal {
        val abs = v.abs()
        val scale = when {
            abs.signum() == 0 -> 2
            abs >= BigDecimal.ONE -> 2
            abs >= BigDecimal("0.01") -> 4
            else -> 6
        }
        return v.setScale(scale, RoundingMode.HALF_UP)
    }
}

/** Nombres en español de las monedas que publica el BCE. */
object CurrencyNames {
    private val names = mapOf(
        "EUR" to "Euro", "USD" to "Dólar estadounidense", "GBP" to "Libra esterlina", "CHF" to "Franco suizo",
        "JPY" to "Yen japonés", "CNY" to "Yuan chino", "AUD" to "Dólar australiano", "CAD" to "Dólar canadiense",
        "NZD" to "Dólar neozelandés", "HKD" to "Dólar de Hong Kong", "SGD" to "Dólar de Singapur", "KRW" to "Won surcoreano",
        "INR" to "Rupia india", "IDR" to "Rupia indonesia", "MYR" to "Ringgit malasio", "PHP" to "Peso filipino",
        "THB" to "Baht tailandés", "BRL" to "Real brasileño", "MXN" to "Peso mexicano", "ZAR" to "Rand sudafricano",
        "TRY" to "Lira turca", "ILS" to "Nuevo séquel israelí", "NOK" to "Corona noruega", "SEK" to "Corona sueca",
        "DKK" to "Corona danesa", "ISK" to "Corona islandesa", "PLN" to "Esloti polaco", "CZK" to "Corona checa",
        "HUF" to "Forinto húngaro", "RON" to "Leu rumano", "BGN" to "Lev búlgaro",
    )

    fun name(code: String): String = names[code] ?: code

    /** Las más usadas desde España, para ponerlas arriba. */
    val common = listOf("EUR", "USD", "GBP", "CHF", "JPY", "MXN", "CNY")
}
