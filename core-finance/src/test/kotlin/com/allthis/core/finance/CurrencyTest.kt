package com.allthis.core.finance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class CurrencyTest {
    // Fragmento con el formato real del XML diario del BCE (valores inventados para la prueba).
    private val xml = """<?xml version="1.0" encoding="UTF-8"?>
<gesmes:Envelope xmlns:gesmes="http://www.gesmes.org/xml/2002-08-01" xmlns="http://www.ecb.int/vocabulary/2002-08-01/eurofxref">
  <gesmes:subject>Reference rates</gesmes:subject>
  <Cube>
    <Cube time='2026-12-04'>
      <Cube currency='USD' rate='1.1000'/>
      <Cube currency='JPY' rate='160.00'/>
      <Cube currency='GBP' rate='0.8500'/>
    </Cube>
  </Cube>
</gesmes:Envelope>"""

    @Test fun parsesDateAndRates() {
        val t = EcbRates.parse(xml)!!
        assertEquals(LocalDate.of(2026, 12, 4), t.date)
        assertEquals(3, t.perEuro.size)
        assertEquals(listOf("EUR", "GBP", "JPY", "USD"), t.currencies)
    }

    @Test fun convertsThroughEuro() {
        val t = EcbRates.parse(xml)!!
        assertEquals(BigDecimal("110.00"), EcbRates.display(t.convert(BigDecimal("100"), "EUR", "USD")!!))
        assertEquals(BigDecimal("100.00"), EcbRates.display(t.convert(BigDecimal("110"), "USD", "EUR")!!))
        // 1 USD → GBP = 0.85 / 1.10
        assertEquals(BigDecimal("0.7727"), EcbRates.display(t.unit("USD", "GBP")!!))
        // Cantidades pequeñas con más decimales: 1 JPY → EUR = 0.00625
        assertEquals(BigDecimal("0.006250"), EcbRates.display(t.unit("JPY", "EUR")!!))
        assertEquals(BigDecimal("5"), t.convert(BigDecimal("5"), "USD", "USD"))
    }

    @Test fun unknownCurrencyIsNull() {
        val t = EcbRates.parse(xml)!!
        assertNull(t.convert(BigDecimal.ONE, "EUR", "XYZ"))
    }

    @Test fun rejectsBrokenXml() {
        assertNull(EcbRates.parse("<html>error</html>"))
        assertNull(EcbRates.parse("<Cube time='2026-12-04'></Cube>"))
        assertNotNull(EcbRates.parse("<Cube time=\"2026-12-04\"><Cube currency=\"USD\" rate=\"1.1\"/></Cube>"))
    }

    @Test fun spanishNames() {
        assertEquals("Dólar estadounidense", CurrencyNames.name("USD"))
        assertEquals("XYZ", CurrencyNames.name("XYZ"))
    }
}
