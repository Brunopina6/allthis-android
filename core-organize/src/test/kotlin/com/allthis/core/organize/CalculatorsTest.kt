package com.allthis.core.organize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class CalculatorsTest {
    private fun e(s: String, deg: Boolean = true) = Calc.eval(s, deg)

    @Test fun `prioridad de operaciones, paréntesis y signos`() {
        assertEquals(14.0, e("2+3*4"), 0.0)
        assertEquals(20.0, e("(2+3)×4"), 0.0)
        assertEquals(-1.0, e("−3+2"), 0.0)
        assertEquals(2.5, e("5÷2"), 0.0)
        assertEquals(3.75, e("1,5 + 2,25"), 0.0)
        assertEquals(512.0, e("2^3^2"), 0.0) // potencia asociativa por la derecha
        assertEquals(-4.0, e("-2^2"), 0.0)
        assertEquals(6.0, e("2(1+2)"), 0.0) // multiplicación implícita
    }

    @Test fun `porcentaje postfijo y funciones`() {
        assertEquals(0.2, e("20%"), 1e-12)
        assertEquals(30.0, e("200*15%"), 1e-9)
        assertEquals(3.0, e("√9"), 0.0)
        assertEquals(1.0, e("sin(90)"), 1e-12)
        assertEquals(0.0, e("sin(180)"), 0.0)
        assertEquals(0.0, e("sin(pi)", deg = false), 0.0)
        assertEquals(2.0, e("log(100)"), 1e-12)
        assertEquals(1.0, e("ln(e)"), 1e-12)
        assertEquals(Math.PI * 2, e("2π"), 1e-12)
    }

    @Test fun `errores claros en vez de resultados raros`() {
        assertThrows(Calc.CalcError::class.java) { e("1/0") }
        assertThrows(Calc.CalcError::class.java) { e("(2+3") }
        assertThrows(Calc.CalcError::class.java) { e("2+") }
        assertThrows(Calc.CalcError::class.java) { e("sqrt(-1)") }
        assertThrows(Calc.CalcError::class.java) { e("tan(90)") }
        assertThrows(Calc.CalcError::class.java) { e("hola(2)") }
        assertThrows(Calc.CalcError::class.java) { e("1.2.3") }
        assertThrows(Calc.CalcError::class.java) { e("2;3") }
    }

    @Test fun `formato español sin ceros sobrantes`() {
        assertEquals("0,3", Calc.format(e("0.1+0.2")))
        assertEquals("1234567", Calc.format(1234567.0))
        assertEquals("0,3333333333", Calc.format(1.0 / 3))
        assertEquals("0", Calc.format(0.0))
        assertEquals("235,215", Calc.format(235.2145833, significant = 6))
        assertEquals("1,5×10^15", Calc.format(1.5e15))
        assertEquals("2×10^-7", Calc.format(2e-7))
        // El resultado se puede seguir usando en otra operación.
        assertEquals(3e15, e(Calc.format(1.5e15) + "×2"), 1.0)
        assertEquals(4e-7, e(Calc.format(2e-7) + "×2"), 1e-20)
    }

    @Test fun `porcentajes`() {
        assertEquals(30.0, Percent.of(15.0, 200.0), 1e-9)
        assertEquals(25.0, Percent.share(50.0, 200.0)!!, 1e-9)
        assertNull(Percent.share(1.0, 0.0))
        assertEquals(-20.0, Percent.change(50.0, 40.0)!!, 1e-9)
        assertEquals(80.0, Percent.discount(100.0, 20.0), 1e-9)
    }

    @Test fun `IVA desde la base y desde el total`() {
        assertEquals(Vat.Breakdown(10000, 2100, 12100), Vat.fromBase(10000, 21))
        assertEquals(Vat.Breakdown(10000, 2100, 12100), Vat.fromTotal(12100, 21))
        // 9,99 € con IVA del 10 %: base 9,08 y cuota 0,91, que suman exactamente el total.
        val b = Vat.fromTotal(999, 10)
        assertEquals(908, b.baseCents); assertEquals(91, b.vatCents); assertEquals(999, b.baseCents + b.vatCents)
        assertEquals(Vat.Breakdown(500, 0, 500), Vat.fromBase(500, 0))
    }

    @Test fun `repartir la cuenta cuadra al céntimo`() {
        val r = SplitBill.split(10000, 3)
        assertEquals(listOf(3334L, 3333L, 3333L), r.shares); assertEquals(10000, r.shares.sum())
        val t = SplitBill.split(4550, 4, tipPercent = 10)
        assertEquals(455, t.tipCents); assertEquals(5005, t.totalCents); assertEquals(5005, t.shares.sum())
        assertThrows(IllegalArgumentException::class.java) { SplitBill.split(100, 0) }
    }

    @Test fun `conversores de unidades`() {
        assertEquals(1.609344, Units.convert(1.0, MeasureUnit.MILE, MeasureUnit.KM)!!, 1e-9)
        assertEquals(212.0, Units.convert(100.0, MeasureUnit.CELSIUS, MeasureUnit.FAHRENHEIT)!!, 1e-9)
        assertEquals(0.0, Units.convert(273.15, MeasureUnit.KELVIN, MeasureUnit.CELSIUS)!!, 1e-9)
        assertEquals(100.0, Units.convert(27.7777777778, MeasureUnit.MS, MeasureUnit.KMH)!!, 1e-6)
        assertEquals(20.0, Units.convert(5.0, MeasureUnit.L100, MeasureUnit.KML)!!, 1e-9)
        assertEquals(47.04, Units.convert(5.0, MeasureUnit.L100, MeasureUnit.MPG)!!, 0.01)
        assertEquals(1.073741824, Units.convert(1.0, MeasureUnit.GIB, MeasureUnit.GB)!!, 1e-9)
        assertNull(Units.convert(1.0, MeasureUnit.KG, MeasureUnit.M))
        assertNull(Units.convert(0.0, MeasureUnit.KML, MeasureUnit.L100))
        // Cada grupo tiene al menos dos unidades y todas convierten ida y vuelta.
        for (g in UnitGroup.entries) {
            val us = MeasureUnit.of(g)
            assert(us.size >= 2)
            for (a in us) for (b in us) assertEquals("$a→$b→$a", 7.5, Units.convert(Units.convert(7.5, a, b)!!, b, a)!!, 1e-9)
        }
    }
}
