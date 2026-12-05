package com.allthis.core.organize

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.PI
import kotlin.math.E
import kotlin.math.abs
import kotlin.math.pow

// =====================================================================================================
// NODE-CNV · Calculadoras y conversores (A2). Lógica pura, sin red: se prueba en la JVM.
// Las cantidades de dinero van en céntimos (Long) y se redondean al céntimo «a la mitad hacia arriba».
// =====================================================================================================

/** Calculadora con paréntesis, potencias y funciones. No usa eval ni scripts: un analizador propio y cerrado. */
object Calc {
    class CalcError(message: String) : IllegalArgumentException(message)

    /**
     * Evalúa una expresión. Admite + − × ÷ ^ %, paréntesis, coma o punto decimal, π, e
     * y las funciones sqrt/√, sin, cos, tan, ln, log, abs. [degrees]: ángulos en grados.
     */
    fun eval(expr: String, degrees: Boolean = true): Double {
        val src = expr.replace('×', '*').replace('÷', '/').replace('−', '-').replace(',', '.').replace("π", "pi").replace("√", "sqrt")
        val p = Parser(src, degrees)
        val v = p.parseExpression()
        p.skipSpaces()
        if (!p.atEnd()) throw CalcError("Expresión incompleta")
        if (v.isNaN() || v.isInfinite()) throw CalcError(if (v.isNaN()) "Operación no válida" else "No se puede dividir entre cero")
        return v
    }

    /** Resultado legible en español: coma decimal, sin ceros sobrantes y hasta [significant] cifras significativas. */
    fun format(v: Double, significant: Int = 10): String {
        if (v == 0.0) return "0"
        val bd = BigDecimal(v).round(java.math.MathContext(significant, RoundingMode.HALF_UP)).stripTrailingZeros()
        if (abs(v) >= 1e15 || abs(v) < 1e-6) {
            // Notación que la propia calculadora entiende al seguir operando: 1,5×10^15.
            val (m, e) = bd.toString().uppercase().split('E').let { it[0] to (it.getOrNull(1) ?: "0") }
            return m.replace('.', ',') + "×10^" + e.removePrefix("+")
        }
        return bd.toPlainString().replace('.', ',')
    }

    private class Parser(val s: String, val degrees: Boolean) {
        var i = 0
        fun atEnd() = i >= s.length
        fun skipSpaces() { while (i < s.length && s[i] == ' ') i++ }
        private fun peek(): Char? { skipSpaces(); return s.getOrNull(i) }
        private fun eat(c: Char): Boolean { if (peek() == c) { i++; return true }; return false }

        fun parseExpression(): Double {
            var v = parseTerm()
            while (true) v = when {
                eat('+') -> v + parseTerm()
                eat('-') -> v - parseTerm()
                else -> return v
            }
        }

        private fun parseTerm(): Double {
            var v = parseFactor()
            while (true) v = when {
                eat('*') -> v * parseFactor()
                eat('/') -> parseFactor().let { d -> if (d == 0.0) throw CalcError("No se puede dividir entre cero"); v / d }
                // Multiplicación implícita: 2π, 3(1+2), 2sqrt(9).
                peek()?.let { it.isLetter() || it == '(' } == true -> v * parseFactor()
                else -> return v
            }
        }

        /** Signo, potencia (asociativa por la derecha) y % postfijo (x% = x/100). */
        private fun parseFactor(): Double {
            if (eat('-')) return -parseFactor()
            if (eat('+')) return parseFactor()
            var base = parsePrimary()
            while (eat('%')) base /= 100.0
            if (eat('^')) return base.pow(parseFactor())
            return base
        }

        private fun parsePrimary(): Double {
            val c = peek() ?: throw CalcError("Falta un número")
            if (eat('(')) {
                val v = parseExpression()
                if (!eat(')')) throw CalcError("Falta cerrar un paréntesis")
                return v
            }
            if (c.isDigit() || c == '.') {
                val start = i
                while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                val t = s.substring(start, i)
                if (t.count { it == '.' } > 1) throw CalcError("Número mal escrito")
                return t.toDoubleOrNull() ?: throw CalcError("Número mal escrito")
            }
            if (c.isLetter()) {
                val start = i
                while (i < s.length && s[i].isLetter()) i++
                val name = s.substring(start, i).lowercase()
                return when (name) {
                    "pi" -> PI
                    "e" -> E
                    else -> {
                        val arg = if (peek() == '(') parsePrimary() else parseFactor()
                        val rad = if (degrees) Math.toRadians(arg) else arg
                        when (name) {
                            "sqrt" -> if (arg < 0) throw CalcError("Raíz de un número negativo") else kotlin.math.sqrt(arg)
                            "sin" -> clean(kotlin.math.sin(rad))
                            "cos" -> clean(kotlin.math.cos(rad))
                            "tan" -> if (degrees && ((arg - 90) % 180 == 0.0)) throw CalcError("La tangente no existe en ese ángulo") else clean(kotlin.math.tan(rad))
                            "ln" -> if (arg <= 0) throw CalcError("Logaritmo de un número no positivo") else kotlin.math.ln(arg)
                            "log" -> if (arg <= 0) throw CalcError("Logaritmo de un número no positivo") else kotlin.math.log10(arg)
                            "abs" -> abs(arg)
                            else -> throw CalcError("Función desconocida: $name")
                        }
                    }
                }
            }
            throw CalcError("Símbolo no válido: $c")
        }

        /** sin(180°) da 1e-16 por la precisión de Double: se redondea a 0. */
        private fun clean(v: Double) = if (abs(v) < 1e-12) 0.0 else v
    }
}

private fun cents(bd: BigDecimal): Long = bd.setScale(0, RoundingMode.HALF_UP).longValueExact()

/** Porcentajes de uso diario. */
object Percent {
    /** p % de una cantidad. */
    fun of(percent: Double, base: Double): Double = base * percent / 100.0
    /** ¿Qué porcentaje es [part] de [total]? null si el total es 0. */
    fun share(part: Double, total: Double): Double? = if (total == 0.0) null else part / total * 100.0
    /** Variación porcentual de [from] a [to] (subida positiva, bajada negativa). null si [from] es 0. */
    fun change(from: Double, to: Double): Double? = if (from == 0.0) null else (to - from) / abs(from) * 100.0
    /** Precio con descuento. */
    fun discount(price: Double, percent: Double): Double = price * (1 - percent / 100.0)
}

/** IVA de España. Tipos: general 21 %, reducido 10 %, superreducido 4 %. */
object Vat {
    val RATES = listOf(21, 10, 4, 0)
    data class Breakdown(val baseCents: Long, val vatCents: Long, val totalCents: Long)

    /** Desde la base imponible: añade el IVA. */
    fun fromBase(baseCents: Long, rate: Int): Breakdown {
        val vat = cents(BigDecimal(baseCents).multiply(BigDecimal(rate)).divide(BigDecimal(100)))
        return Breakdown(baseCents, vat, baseCents + vat)
    }

    /** Desde el total con IVA: separa la base y la cuota. */
    fun fromTotal(totalCents: Long, rate: Int): Breakdown {
        val base = cents(BigDecimal(totalCents).multiply(BigDecimal(100)).divide(BigDecimal(100 + rate), 6, RoundingMode.HALF_UP))
        return Breakdown(base, totalCents - base, totalCents)
    }
}

/** Repartir una cuenta. Los céntimos sobrantes se reparten de uno en uno para que la suma cuadre exacta. */
object SplitBill {
    data class Result(val totalCents: Long, val tipCents: Long, val shares: List<Long>)

    fun split(billCents: Long, people: Int, tipPercent: Int = 0): Result {
        require(people in 1..100) { "Entre 1 y 100 personas" }
        require(billCents >= 0 && tipPercent in 0..100)
        val tip = cents(BigDecimal(billCents).multiply(BigDecimal(tipPercent)).divide(BigDecimal(100)))
        val total = billCents + tip
        val each = total / people
        val rest = (total % people).toInt()
        return Result(total, tip, List(people) { if (it < rest) each + 1 else each })
    }
}

enum class UnitGroup(val label: String) { LENGTH("Longitud"), MASS("Peso"), VOLUME("Volumen"), AREA("Superficie"), SPEED("Velocidad"), TEMPERATURE("Temperatura"), DATA("Datos"), TIME("Tiempo"), CONSUMPTION("Consumo") }

/** Unidad con su factor a la unidad base del grupo (metro, kilo, litro, m², m/s, byte, segundo). */
enum class MeasureUnit(val group: UnitGroup, val label: String, val symbol: String, val factor: Double) {
    MM(UnitGroup.LENGTH, "milímetros", "mm", 0.001), CM(UnitGroup.LENGTH, "centímetros", "cm", 0.01), M(UnitGroup.LENGTH, "metros", "m", 1.0),
    KM(UnitGroup.LENGTH, "kilómetros", "km", 1000.0), INCH(UnitGroup.LENGTH, "pulgadas", "in", 0.0254), FOOT(UnitGroup.LENGTH, "pies", "ft", 0.3048),
    YARD(UnitGroup.LENGTH, "yardas", "yd", 0.9144), MILE(UnitGroup.LENGTH, "millas", "mi", 1609.344), NMILE(UnitGroup.LENGTH, "millas náuticas", "nmi", 1852.0),

    G(UnitGroup.MASS, "gramos", "g", 0.001), KG(UnitGroup.MASS, "kilos", "kg", 1.0), TONNE(UnitGroup.MASS, "toneladas", "t", 1000.0),
    OZ(UnitGroup.MASS, "onzas", "oz", 0.028349523125), LB(UnitGroup.MASS, "libras", "lb", 0.45359237),

    ML(UnitGroup.VOLUME, "mililitros", "ml", 0.001), CL(UnitGroup.VOLUME, "centilitros", "cl", 0.01), L(UnitGroup.VOLUME, "litros", "l", 1.0),
    M3(UnitGroup.VOLUME, "metros cúbicos", "m³", 1000.0), CUP(UnitGroup.VOLUME, "tazas (EE. UU.)", "taza", 0.2365882365),
    TBSP(UnitGroup.VOLUME, "cucharadas", "cda", 0.015), TSP(UnitGroup.VOLUME, "cucharaditas", "cdta", 0.005), GALLON(UnitGroup.VOLUME, "galones (EE. UU.)", "gal", 3.785411784),

    M2(UnitGroup.AREA, "metros cuadrados", "m²", 1.0), KM2(UnitGroup.AREA, "kilómetros cuadrados", "km²", 1e6), HA(UnitGroup.AREA, "hectáreas", "ha", 1e4),
    FT2(UnitGroup.AREA, "pies cuadrados", "ft²", 0.09290304), ACRE(UnitGroup.AREA, "acres", "ac", 4046.8564224),

    KMH(UnitGroup.SPEED, "km/h", "km/h", 1 / 3.6), MS(UnitGroup.SPEED, "m/s", "m/s", 1.0), MPH(UnitGroup.SPEED, "millas/h", "mph", 0.44704), KNOT(UnitGroup.SPEED, "nudos", "kn", 1852.0 / 3600),

    CELSIUS(UnitGroup.TEMPERATURE, "grados Celsius", "°C", 1.0), FAHRENHEIT(UnitGroup.TEMPERATURE, "grados Fahrenheit", "°F", 1.0), KELVIN(UnitGroup.TEMPERATURE, "kelvin", "K", 1.0),

    BYTE(UnitGroup.DATA, "bytes", "B", 1.0), KB(UnitGroup.DATA, "kilobytes", "KB", 1e3), MB(UnitGroup.DATA, "megabytes", "MB", 1e6),
    GB(UnitGroup.DATA, "gigabytes", "GB", 1e9), TB(UnitGroup.DATA, "terabytes", "TB", 1e12), GIB(UnitGroup.DATA, "gibibytes", "GiB", 1073741824.0),

    SEC(UnitGroup.TIME, "segundos", "s", 1.0), MIN(UnitGroup.TIME, "minutos", "min", 60.0), HOUR(UnitGroup.TIME, "horas", "h", 3600.0),
    DAY(UnitGroup.TIME, "días", "d", 86400.0), WEEK(UnitGroup.TIME, "semanas", "sem", 604800.0),

    // Consumo: base = litros por 100 km. «km por litro» y «millas por galón» son inversos (se tratan aparte).
    L100(UnitGroup.CONSUMPTION, "litros/100 km", "l/100 km", 1.0), KML(UnitGroup.CONSUMPTION, "km por litro", "km/l", 1.0), MPG(UnitGroup.CONSUMPTION, "millas por galón (EE. UU.)", "mpg", 1.0);

    companion object { fun of(g: UnitGroup) = entries.filter { it.group == g } }
}

object Units {
    /** Convierte entre unidades del mismo grupo. null si son de grupos distintos o no tiene sentido (consumo 0). */
    fun convert(value: Double, from: MeasureUnit, to: MeasureUnit): Double? {
        if (from.group != to.group) return null
        return when (from.group) {
            UnitGroup.TEMPERATURE -> fromCelsius(toCelsius(value, from), to)
            UnitGroup.CONSUMPTION -> toL100(value, from)?.let { fromL100(it, to) }
            else -> value * from.factor / to.factor
        }
    }

    private fun toCelsius(v: Double, u: MeasureUnit) = when (u) { MeasureUnit.FAHRENHEIT -> (v - 32) * 5 / 9; MeasureUnit.KELVIN -> v - 273.15; else -> v }
    private fun fromCelsius(c: Double, u: MeasureUnit) = when (u) { MeasureUnit.FAHRENHEIT -> c * 9 / 5 + 32; MeasureUnit.KELVIN -> c + 273.15; else -> c }

    private const val KM_PER_MILE = 1.609344
    private const val L_PER_GALLON = 3.785411784
    private fun toL100(v: Double, u: MeasureUnit): Double? = when (u) {
        MeasureUnit.L100 -> v
        MeasureUnit.KML -> if (v == 0.0) null else 100.0 / v
        MeasureUnit.MPG -> if (v == 0.0) null else 100.0 * L_PER_GALLON / (v * KM_PER_MILE)
        else -> null
    }
    private fun fromL100(l: Double, u: MeasureUnit): Double? = when (u) {
        MeasureUnit.L100 -> l
        MeasureUnit.KML -> if (l == 0.0) null else 100.0 / l
        MeasureUnit.MPG -> if (l == 0.0) null else 100.0 * L_PER_GALLON / (l * KM_PER_MILE)
        else -> null
    }
}
