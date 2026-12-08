package com.allthis.ios

import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppleEvent
import com.allthis.ios.data.AppleMerge
import com.allthis.ios.data.CalKind
import com.allthis.ios.data.AgendaCalendar
import com.allthis.ios.data.CalendarEntry
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.InboxTarget
import com.allthis.ios.data.Movement
import com.allthis.ios.data.PayslipDraft
import com.allthis.ios.data.PayslipParser
import com.allthis.ios.data.PriceHistory
import com.allthis.ios.data.PriceMath
import com.allthis.ios.data.QtyUnit
import com.allthis.ios.data.ReceiptDraft
import com.allthis.ios.data.ReceiptParser
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.SubDetect
import com.allthis.ios.data.acceptSubSuggestion
import com.allthis.ios.data.addQuickExpense
import com.allthis.ios.data.captureInbox
import com.allthis.ios.data.dismissSubSuggestion
import com.allthis.ios.data.inboxTo
import com.allthis.ios.data.savePayslip
import com.allthis.ios.data.saveReceipt
import kotlinx.datetime.LocalDate
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Textos de tique y nómina FICTICIOS escritos para las pruebas (no son documentos reales ni datos de nadie). */
internal object Ficticios {
    val tique = """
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

    val nomina = """
        RECIBO INDIVIDUAL JUSTIFICATIVO DEL PAGO DE SALARIOS
        EMPRESA: EMPRESA FICTICIA S.L.
        CIF: B00000000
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
}

/** Tiques, nóminas, suscripciones detectadas, enlaces allthis:// y Calendario de Apple: la lógica sin pantalla. */
class CapturaTest {
    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-captura").toFile().path)
    }

    // ───────────── Tiques ─────────────

    @Test fun tiqueConLineasTotalYDescuentos() {
        val r = ReceiptParser.parse(Ficticios.tique)
        assertEquals("Mercadona Ficticia", r.merchant)
        assertEquals("2027-03-12", r.date)
        assertEquals("18:42", r.time)
        assertEquals(1429L, r.totalCents)
        assertEquals(listOf("LECHE ENTERA 1,5L", "PAN DE BARRA", "PLATANO", "ACEITE OLIVA 1L", "YOGUR NATURAL 4X125G"), r.lines.map { it.name })
        assertEquals(2000L, r.lines[1].quantityMilli); assertEquals(95L, r.lines[1].unitPriceCents)
        assertEquals(QtyUnit.KG, r.lines[2].unit); assertEquals(532L, r.lines[2].quantityMilli); assertEquals(299L, r.lines[2].unitPriceCents)
        assertEquals(50L, r.lines[3].discountCents)
        assertEquals(1429L, r.linesTotalCents)
        assertTrue(r.consistent)
        assertEquals("A00000000", r.nif)
    }

    @Test fun tiqueOtrosFormatosEspanoles() {
        val r = ReceiptParser.parse("""
            Panadería La Espiga Ficticia
            CIF: B-00000000
            Fecha: 2027-01-05  Hora 09:05
            Barra rústica 1,20
            Café con leche 1,60 A
            Electrodoméstico ficticio 1.234,56 €
            Total: 1.237,36 €
            Efectivo 1.240,00
            Cambio 2,64
        """.trimIndent())
        assertEquals("Panadería La Espiga Ficticia", r.merchant)
        assertEquals("2027-01-05", r.date)
        assertEquals("09:05", r.time)
        assertEquals(123_736L, r.totalCents)
        assertEquals(listOf(120L, 160L, 123_456L), r.lines.map { it.totalCents })
        assertEquals("B00000000", r.nif)
        // Fecha corta con año de dos cifras y «IMPORTE TOTAL» en la línea siguiente.
        val s = ReceiptParser.parse("BAR FICTICIO\n05-01-27 21:30\nMENU DEL DIA 12,50\nIMPORTE TOTAL\n12,50")
        assertEquals("2027-01-05", s.date); assertEquals(1250L, s.totalCents)
    }

    @Test fun tiqueIlegibleNoInventaNada() {
        val r = ReceiptParser.parse("~~ ## ..\n\n")
        assertFalse(r.foundAnything)
        assertNull(r.totalCents); assertNull(r.date); assertNull(r.merchant)
        // Un texto enorme no se cuelga ni falla.
        val big = ReceiptParser.parse("PRODUCTO 1,00\n".repeat(20_000))
        assertTrue(big.lines.size <= 600)
    }

    @Test fun precioPorKiloYLitro() {
        val r = ReceiptParser.parse(Ficticios.tique)
        assertEquals(83L to QtyUnit.L, PriceMath.perStandardUnit(r.lines[0]))
        assertEquals(299L to QtyUnit.KG, PriceMath.perStandardUnit(r.lines[2]))
        assertEquals(845L to QtyUnit.L, PriceMath.perStandardUnit(r.lines[3]))
        assertEquals(220L to QtyUnit.KG, PriceMath.perStandardUnit(r.lines[4]))
        assertNull(PriceMath.perStandardUnit(r.lines[1]))
        assertEquals(9000L, PriceMath.packSize("AGUA 6x1,5L")?.millilitres)
        assertEquals("leche entera", PriceMath.productKey("LECHE ENTERA 1,5L"))
    }

    @Test fun guardarTiqueCreaGastoEnlazadoYPrecios() {
        val store = Store()
        val p = ReceiptParser.parse(Ficticios.tique)
        val id = store.saveReceipt(ReceiptDraft(p.merchant!!, p.date!!, p.totalCents!!, "Comida", p.lines, docId = "doc1"))
        // Otra vez el mismo tique: el mismo gasto, no uno nuevo.
        assertEquals(id, store.saveReceipt(ReceiptDraft(p.merchant!!, p.date!!, p.totalCents!!, "Comida", p.lines, docId = "doc1")))
        val m = store.data.value.movements.single()
        assertEquals(1429L, m.cents); assertFalse(m.income); assertEquals("tique:doc1", m.source); assertEquals("Mercadona Ficticia", m.merchant)
        assertEquals(5, store.data.value.prices.size)
        assertEquals(listOf("Mercadona Ficticia"), PriceHistory.latestByStore(store.data.value.prices, "leche entera").map { it.store })
        store.saveReceipt(ReceiptDraft("Otro súper", "2027-03-20", 500, "Comida", listOf(p.lines[0].copy(totalCents = 99)), keepPrices = true))
        val quotes = PriceHistory.latestByStore(store.data.value.prices, "leche entera")
        assertEquals(listOf("Otro súper", "Mercadona Ficticia"), quotes.map { it.store })
    }

    // ───────────── Nóminas ─────────────

    @Test fun nominaCampos() {
        val p = PayslipParser.parse(Ficticios.nomina)
        assertEquals(2027, p.year); assertEquals(7, p.month)
        assertEquals("EMPRESA FICTICIA S.L.", p.company)
        assertEquals("B00000000", p.companyNif)
        assertEquals(172_000L, p.grossCents); assertEquals(140_438L, p.netCents)
        assertEquals(20_640L, p.irpfCents); assertEquals(8084L + 2666 + 172, p.socialSecurityCents)
        assertEquals(31_562L, p.deductionsCents)
        assertEquals("Julio 2027", PayslipParser.title(p))
        assertFalse(p.isExtra)
    }

    @Test fun nominaVariantesYSinInventar() {
        val p = PayslipParser.parse("Razón social: Ficticia Servicios SA\nPeriodo: 03/2027\nTotal bruto 2.000,00\nTotal deducciones 400,00")
        assertEquals(3, p.month); assertEquals(2027, p.year)
        assertEquals("Ficticia Servicios SA", p.company)
        assertEquals(200_000L, p.grossCents)
        // Sin «líquido» ni «neto» en el texto, el neto queda vacío (no se resta por su cuenta).
        assertNull(p.netCents)
        val extra = PayslipParser.parse("PAGA EXTRA DE NAVIDAD\nDICIEMBRE 2027\nLIQUIDO A PERCIBIR 1.200,00")
        assertTrue(extra.isExtra); assertEquals(12, extra.month); assertEquals(120_000L, extra.netCents)
        assertEquals("Diciembre 2027 (paga extra)", PayslipParser.title(extra))
        val nada = PayslipParser.parse("texto sin datos")
        assertFalse(nada.foundAnything); assertEquals("", PayslipParser.title(nada))
    }

    @Test fun guardarNominaComoRegistro() {
        val store = Store()
        val id = store.savePayslip(PayslipDraft("Julio 2027", "2027-07-01", "Empresa Ficticia", "B00000000", 172_000, 140_438, 20_640, 10_922, 31_562, docId = null))
        val r = store.data.value.records.single { it.id == id }
        assertEquals("payslip", r.kind); assertEquals(140_438L, r.amountCents); assertEquals(1720.0, r.target)
        assertEquals("2027-07-01", r.date); assertEquals("20640", r.extra["irpf"]); assertEquals("Empresa Ficticia", r.extra["company"])
        // Solo con lo leído: lo que falta queda vacío.
        val id2 = store.savePayslip(PayslipDraft("Agosto 2027", null, "", grossCents = null, netCents = null, irpfCents = null, socialSecurityCents = null, deductionsCents = null))
        val r2 = store.data.value.records.single { it.id == id2 }
        assertNull(r2.amountCents); assertNull(r2.target); assertNull(r2.date)
    }

    // ───────────── Suscripciones detectadas ─────────────

    private fun mov(id: String, date: String, cents: Long, merchant: String, note: String = "") = Movement(id, cents, false, "Ocio", note, date, 0, merchant = merchant)

    @Test fun detectaMensualesYAnuales() {
        val d = AppData(movements = listOf(
            mov("1", "2027-01-03", 1299, "NETFLIX.COM 1234"), mov("2", "2027-02-03", 1299, "NETFLIX.COM 1234"), mov("3", "2027-03-04", 1299, "NETFLIX.COM 1234"),
            mov("4", "2026-05-10", 4900, "", "Seguro ficticio hogar"), mov("5", "2027-05-11", 5100, "", "Seguro ficticio hogar"),
            // Irregular: no es una suscripción.
            mov("6", "2027-01-01", 2000, "MERCADONA"), mov("7", "2027-01-09", 3500, "MERCADONA"), mov("8", "2027-02-20", 1000, "MERCADONA"),
            // Mismo comercio cada mes pero el importe cambia mucho.
            mov("9", "2027-01-15", 3000, "LUZ FICTICIA"), mov("10", "2027-02-15", 6000, "LUZ FICTICIA"), mov("11", "2027-03-15", 4500, "LUZ FICTICIA"),
        ))
        val s = SubDetect.detect(d)
        assertEquals(setOf("netflix", "seguro ficticio"), s.map { it.key }.toSet())
        val netflix = s.first { it.key == "netflix" }
        assertEquals(1299L, netflix.typicalCents); assertEquals("Mes", netflix.status); assertEquals(3, netflix.occurrences); assertEquals("2027-04-04", netflix.nextCharge())
        val seguro = s.first { it.key == "seguro ficticio" }
        assertEquals("Año", seguro.status); assertEquals("2028-05-11", seguro.nextCharge())
    }

    @Test fun suscripcionNoSeCreaSinConfirmarYSeDescarta() {
        val store = Store()
        store.update { it.copy(movements = listOf(mov("1", "2027-01-03", 999, "SPOTIFY"), mov("2", "2027-02-03", 999, "SPOTIFY"), mov("3", "2027-03-03", 999, "SPOTIFY"),
            mov("4", "2027-01-05", 500, "GIMNASIO FICTICIO"), mov("5", "2027-02-05", 500, "GIMNASIO FICTICIO"), mov("6", "2027-03-05", 500, "GIMNASIO FICTICIO"))) }
        assertTrue(store.data.value.records.isEmpty())
        val s = SubDetect.detect(store.data.value)
        assertEquals(2, s.size)
        store.acceptSubSuggestion(s.first { it.key == "spotify" })
        val r = store.data.value.records.single()
        assertEquals("subscription", r.kind); assertEquals(999L, r.amountCents); assertEquals("Mes", r.status); assertEquals("2027-04-03", r.date)
        store.dismissSubSuggestion("gimnasio ficticio")
        // Ni la ya añadida ni la descartada se vuelven a proponer.
        assertTrue(SubDetect.detect(store.data.value).isEmpty())
    }

    // ───────────── Enlaces allthis:// ─────────────

    @Test fun enlaceDeCaptura() {
        assertEquals(Incoming.Capture("Llamar al dentista"), IncomingLinks.parse("allthis://capturar?texto=Llamar%20al%20dentista"))
        assertEquals(Incoming.Capture("café y más"), IncomingLinks.parse("ALLTHIS://capturar?texto=caf%C3%A9+y+m%C3%A1s"))
        assertEquals(Incoming.Capture("Ver esto\nhttps://ejemplo.es/a?b=1&c=2"), IncomingLinks.parse("allthis://capturar?texto=Ver%20esto&url=https%3A%2F%2Fejemplo.es%2Fa%3Fb%3D1%26c%3D2"))
        assertEquals(Incoming.Capture("línea 1\nlínea 2"), IncomingLinks.parse("allthis://capturar?texto=l%C3%ADnea%201%0D%0Al%C3%ADnea%202"))
        assertIs<Incoming.Invalid>(IncomingLinks.parse("allthis://capturar"))
        assertIs<Incoming.Invalid>(IncomingLinks.parse("allthis://capturar?texto=%20%20"))
        assertIs<Incoming.Invalid>(IncomingLinks.parse("allthis://borrar-todo?si=1"))
        // Otros esquemas no son de AllThis: se ignoran.
        assertNull(IncomingLinks.parse("https://allthis.es/capturar?texto=hola"))
        assertNull(IncomingLinks.parse("javascript:alert(1)"))
        assertNull(IncomingLinks.parse(""))
    }

    @Test fun enlacesMaliciososOEnormes() {
        // Caracteres de control e invisibles de dirección fuera; HTML se queda como texto (Compose no lo interpreta).
        val c = IncomingLinks.parse("allthis://capturar?texto=hola%00%07%1B%5B31m%E2%80%AEtxt.exe%3Cscript%3E") as Incoming.Capture
        assertEquals("hola[31mtxt.exe<script>", c.text)
        // Secuencias % rotas: se quedan tal cual; bytes no UTF-8: carácter de sustitución.
        assertEquals(Incoming.Capture("100% seguro %zz"), IncomingLinks.parse("allthis://capturar?texto=100%25%20seguro%20%zz"))
        assertEquals(Incoming.Capture("a�b"), IncomingLinks.parse("allthis://capturar?texto=a%FFb"))
        // Texto larguísimo: se recorta.
        val long = IncomingLinks.parse("allthis://capturar?texto=" + "a".repeat(10_000)) as Incoming.Capture
        assertEquals(IncomingLinks.MAX_TEXT, long.text.length)
        // URL desmesurada: no se procesa.
        assertIs<Incoming.Invalid>(IncomingLinks.parse("allthis://capturar?texto=" + "b".repeat(20_000)))
        // Muchos parámetros repetidos: vale el primero.
        assertEquals(Incoming.Capture("uno"), IncomingLinks.parse("allthis://capturar?texto=uno" + "&texto=otro".repeat(500)))
    }

    @Test fun enlaceDeGasto() {
        val e = IncomingLinks.parse("allthis://gasto?importe=12,50&comercio=Panader%C3%ADa%20Ficticia&nota=Desayuno") as Incoming.Expense
        assertEquals(1250L, e.cents); assertEquals("Panadería Ficticia", e.merchant); assertEquals("Desayuno", e.note); assertNull(e.date)
        assertEquals(1250L, (IncomingLinks.parse("allthis://gasto?importe=%E2%82%AC12.50") as Incoming.Expense).cents)
        assertEquals(123_456L, (IncomingLinks.parse("allthis://gasto?importe=1.234,56%20EUR") as Incoming.Expense).cents)
        assertEquals(310L, (IncomingLinks.parse("allthis://gasto?importe=-3,10") as Incoming.Expense).cents)
        assertEquals("2027-03-01", (IncomingLinks.parse("allthis://gasto?importe=5&fecha=01/03/2027") as Incoming.Expense).date)
        for (bad in listOf("abc", "0", "0,00", "99999999", "1e9", "12,5,5", "NaN", "")) {
            assertNull((IncomingLinks.parse("allthis://gasto?importe=$bad") as Incoming.Expense).cents, bad)
        }
        val big = IncomingLinks.parse("allthis://gasto?importe=1&comercio=" + "x".repeat(5000)) as Incoming.Expense
        assertEquals(IncomingLinks.MAX_MERCHANT, big.merchant.length)
    }

    @Test fun enlaceParaLiveContainer() {
        val link = IncomingLinks.viaLiveContainer("allthis://capturar?texto=hola")
        assertTrue(link.startsWith("livecontainer://open-url?url="))
        val b64 = java.net.URLDecoder.decode(link.substringAfter("url="), "UTF-8")
        assertEquals("allthis://capturar?texto=hola", String(java.util.Base64.getDecoder().decode(b64)))
    }

    @Test fun gastoRapidoYBandeja() {
        val store = Store()
        store.addQuickExpense(1250, "Panadería Ficticia", "", "Comida", "2027-03-01")
        val m = store.data.value.movements.single()
        assertEquals(1250L, m.cents); assertEquals("Panadería Ficticia", m.note); assertTrue(m.source.startsWith("atajo:"))
        val id = store.captureInbox("Comprar pilas mañana\nlas AA")
        val r = store.data.value.records.single { it.id == id }
        assertEquals("Comprar pilas mañana", r.title); assertEquals("las AA", r.note)
        assertEquals("Convertido en tarea.", store.inboxTo(id, InboxTarget.TASK, "Comprar pilas", "2027-03-02", "10:00"))
        val t = store.data.value.tasks.single()
        assertEquals("Comprar pilas", t.title); assertEquals("2027-03-02", t.due); assertEquals("10:00", t.time)
        assertTrue(store.data.value.records.single { it.id == id }.done) // procesado, no borrado
        val link = store.captureInbox("Receta ficticia https://ejemplo.es/receta")
        store.inboxTo(link, InboxTarget.LINK, "Receta ficticia", null, null)
        assertTrue(store.data.value.notes.single().body.startsWith("https://ejemplo.es/receta"))
        val sinEnlace = store.captureInbox("Idea sin enlace")
        assertEquals("No hay ningún enlace (http:// o www.) en este apunte.", store.inboxTo(sinEnlace, InboxTarget.LINK, "x", null, null))
        assertEquals("Elige el día de la cita.", store.inboxTo(sinEnlace, InboxTarget.EVENT, "x", null, null))
        store.inboxTo(sinEnlace, InboxTarget.EVENT, "Cita idea", "2027-04-01", null)
        assertEquals("Cita idea", store.data.value.calendar.single().title)
    }

    // ───────────── Calendario de Apple ─────────────

    @Test fun eventosDeAppleSinDuplicar() {
        val d = AppData(
            calendar = listOf(CalendarEntry("c1", "u1", "Dentista", "2027-03-10", time = "10:00")),
            appleLinks = mapOf("c2" to "ek-propio"),
        )
        val apple = listOf(
            AppleEvent("ek1", "Cumpleaños de Ficticio", "2027-03-11", allDay = true, calendar = "Familia"),
            AppleEvent("ek2", "dentista", "2027-03-10", "10:00"),          // igual que una cita de AllThis
            AppleEvent("ek-propio", "Añadida desde AllThis", "2027-03-12"), // la añadió AllThis
            AppleEvent("ek3", "Reunión", "2027-03-13", "09:00", endTime = "10:00"),
            AppleEvent("ek3", "Reunión", "2027-03-13", "09:00", endTime = "10:00"), // repetido por EventKit
        )
        assertEquals(listOf("ek1", "ek3"), AppleMerge.visible(apple, d).map { it.id })
        val items = AgendaCalendar.items(d, LocalDate(2027, 3, 1), LocalDate(2027, 3, 31), apple).filter { it.kind == CalKind.APPLE }
        assertEquals(listOf("Cumpleaños de Ficticio", "Reunión"), items.map { it.title })
        assertNull(items[0].time)
        assertEquals("09:00", items[1].time)
        assertTrue(items[1].detail.contains("hasta las 10:00"))
        val (a, b) = AppleMerge.window(LocalDate(2027, 3, 15), LocalDate(2027, 3, 20))
        assertEquals(LocalDate(2027, 2, 22), a)
        assertEquals(LocalDate(2027, 5, 20), b)
        // Sin eventos de Apple todo sigue igual que antes.
        assertTrue(AgendaCalendar.items(AppData(), LocalDate(2027, 3, 1), LocalDate(2027, 3, 31)).isEmpty())
    }

    @Test fun recUnico() {
        // Comprobación de que el registro de la bandeja guarda lo justo.
        val r = Rec("x", "inbox", "t")
        assertEquals("inbox", r.kind)
    }
}
