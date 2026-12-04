package com.allthis.core.finance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** Textos de OCR FICTICIOS escritos para las pruebas (no son tickets ni nóminas reales). */
class OcrParsersTest {
    private val ticket = """
        SUPERMERCADO FICTICIO S.A.
        MERCADONA FICTICIA
        C/ Inventada 1, Bilbao  NIF A00000000
        12/03/2027 18:42  OP: 001234
        LECHE ENTERA 1,5L              1,25
        2 x 0,95 PAN DE BARRA          1,90
        PLATANO
        0,532 kg x 2,99 €/kg           1,59
        ACEITE OLIVA 1L                8,95
        DTO 2a UNIDAD                 -0,50
        YOGUR NATURAL 4X125G           1,10
        TOTAL (€)                     14,29
        TARJETA                       14,29
        IVA 10%  BASE 12,99  CUOTA 1,30
    """.trimIndent()

    @Test fun receiptLinesTotalsAndDiscounts() {
        val r = ReceiptParser.parse(ticket)
        assertEquals("Mercadona Ficticia", r.merchant)
        assertEquals(LocalDateTime.of(2027, 3, 12, 18, 42), r.dateTime)
        assertEquals(1429L, r.totalCents)
        assertEquals(listOf("LECHE ENTERA 1,5L", "PAN DE BARRA", "PLATANO", "ACEITE OLIVA 1L", "YOGUR NATURAL 4X125G"), r.lines.map { it.name })
        val pan = r.lines[1]
        assertEquals(2000L, pan.quantityMilli); assertEquals(95L, pan.unitPriceCents)
        val platano = r.lines[2]
        assertEquals(QtyUnit.KG, platano.unit); assertEquals(532L, platano.quantityMilli); assertEquals(299L, platano.unitPriceCents)
        assertEquals(50L, r.lines[3].discountCents)
        assertEquals(1429L, r.linesTotalCents)
        assertTrue(r.consistent)
    }

    @Test fun pricePerKgAndLitre() {
        val r = ReceiptParser.parse(ticket)
        assertEquals(83L to QtyUnit.L, PriceMath.perStandardUnit(r.lines[0])) // 1,25 € / 1,5 L
        assertEquals(299L to QtyUnit.KG, PriceMath.perStandardUnit(r.lines[2]))
        assertEquals(845L to QtyUnit.L, PriceMath.perStandardUnit(r.lines[3])) // con descuento
        assertEquals(220L to QtyUnit.KG, PriceMath.perStandardUnit(r.lines[4])) // 1,10 € / 500 g
        assertNull(PriceMath.perStandardUnit(r.lines[1]))
        assertEquals(PackSize(null, 9000), PriceMath.packSize("AGUA 6x1,5L"))
        assertEquals("leche entera", PriceMath.productKey("LECHE ENTERA 1,5L"))
    }

    @Test fun priceComparisonNeedsComparableData() {
        val d1 = LocalDate.of(2027, 3, 1); val d2 = LocalDate.of(2027, 4, 1)
        fun o(p: String, s: String, c: Long, d: LocalDate = d1) = PriceObservation(p, p, s, d, c, null)
        val byProduct = mapOf(
            "leche" to listOf(o("leche", "Super A", 100), o("leche", "Super B", 90), o("leche", "Super A", 110, d2)),
            "pan" to listOf(o("pan", "Super A", 95), o("pan", "Super B", 99)),
            "aceite" to listOf(o("aceite", "Super A", 895), o("aceite", "Super B", 850)),
            "solo-en-a" to listOf(o("solo-en-a", "Super A", 1)),
        )
        val basket = PriceComparator.cheapestBasket(byProduct)
        assertEquals("Super B", basket.first().store)
        assertEquals(90 + 99 + 850L, basket.first().totalCents)
        assertEquals(110L + 95 + 895, basket.last().totalCents) // usa el precio más reciente de A
        assertTrue(PriceComparator.cheapestBasket(byProduct.filterKeys { it == "leche" }).isEmpty())
        val latest = PriceComparator.latestByStore(byProduct.getValue("leche"))
        assertEquals(d2, latest.first { it.store == "Super A" }.date)
    }

    @Test fun payslipFields() {
        val text = """
            RECIBO INDIVIDUAL JUSTIFICATIVO DEL PAGO DE SALARIOS
            EMPRESA: EMPRESA FICTICIA S.L.
            TRABAJADOR: PERSONA DE PRUEBA
            PERIODO DE LIQUIDACIÓN: del 01/07/2027 al 31/07/2027
            SALARIO BASE                 1.500,00
            PLUS TRANSPORTE                100,00
            HORAS EXTRAORDINARIAS          120,00
            TOTAL DEVENGADO              1.720,00
            CONTINGENCIAS COMUNES 4,70%     80,84
            DESEMPLEO 1,55%                 26,66
            FORMACIÓN PROFESIONAL 0,10%      1,72
            IRPF 12,00%                    206,40
            TOTAL A DEDUCIR                315,62
            LÍQUIDO TOTAL A PERCIBIR     1.404,38
        """.trimIndent()
        val p = PayslipParser.parse(text)
        assertEquals(2027, p.year); assertEquals(7, p.month)
        assertEquals("EMPRESA FICTICIA S.L.", p.company)
        assertEquals(150000L, p.baseCents); assertEquals(12000L, p.overtimeCents)
        assertEquals(172000L, p.grossCents); assertEquals(10000L, p.complementsCents)
        assertEquals(31562L, p.deductionsCents); assertEquals(20640L, p.irpfCents)
        assertEquals(8084L + 2666 + 172, p.socialSecurityCents)
        assertEquals(140438L, p.netCents)
        assertFalse(p.isExtra)
        val extra = PayslipParser.parse("PAGA EXTRA DE NAVIDAD\nDICIEMBRE 2027\nLIQUIDO A PERCIBIR 1.200,00")
        assertTrue(extra.isExtra); assertEquals(12, extra.month); assertEquals(120000L, extra.netCents)
        assertFalse(PayslipParser.parse("texto sin datos").foundAnything)
    }
}
