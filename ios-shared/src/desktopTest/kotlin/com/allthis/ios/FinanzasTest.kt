package com.allthis.ios

import com.allthis.ios.data.AppData
import com.allthis.ios.data.BankCsv
import com.allthis.ios.data.Budgets
import com.allthis.ios.data.Classify
import com.allthis.ios.data.CsvPreview
import com.allthis.ios.data.Debts
import com.allthis.ios.data.LoanCalc
import com.allthis.ios.data.Movement
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecEntry
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Split
import com.allthis.ios.data.SplitExpense
import com.allthis.ios.data.SplitGroup
import com.allthis.ios.data.Store
import com.allthis.ios.data.Subs
import com.allthis.ios.data.addDebtPayment
import com.allthis.ios.data.addMerchantRule
import com.allthis.ios.data.changeSubPrice
import com.allthis.ios.data.checkBudgets
import com.allthis.ios.data.importCsv
import com.allthis.ios.data.registerSubCharge
import com.allthis.ios.data.updateMovement
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Finanzas: amortización, céntimos, gastos compartidos, extractos CSV, presupuestos y suscripciones. */
class FinanzasTest {
    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-finanzas").toFile().path)
    }

    // ---------- Préstamos ----------

    @Test fun hipotecaFrancesaCuadraAlCentimo() {
        // 100.000 € al 3 % en 30 años: cuota conocida de 421,60 €.
        val t = LoanCalc.table(10_000_000, LoanCalc.ppm(3.0), 360, LocalDate(2027, 1, 1))
        assertEquals(42_160, t.payment)
        assertEquals(360, t.rows.size)
        assertEquals(25_000, t.rows.first().interest) // 100.000 × 3 % / 12
        assertEquals(10_000_000, t.rows.sumOf { it.principal }) // se devuelve justo el capital
        assertEquals(0, t.rows.last().balance)
        assertEquals(LocalDate(2056, 12, 1), t.rows.last().date)
        assertEquals(t.totalPaid - 10_000_000, t.totalInterest)
        // Todas las cuotas iguales salvo la última, que salda lo que quede.
        assertTrue(t.rows.dropLast(1).all { it.payment == 42_160L })
    }

    @Test fun prestamoSinInteresesYAmortizacionAnticipada() {
        val sin = LoanCalc.table(100_000, 0, 3, LocalDate(2027, 1, 31))
        assertEquals(listOf(33_334L, 33_334L, 33_332L), sin.rows.map { it.payment })
        assertEquals(LocalDate(2027, 2, 28), sin.rows[1].date) // mes corto, sin arrastrar el día
        assertEquals(LocalDate(2027, 3, 31), sin.rows[2].date)
        val base = LoanCalc.table(1_200_000, LoanCalc.ppm(5.0), 24, LocalDate(2027, 1, 1))
        val con = LoanCalc.table(1_200_000, LoanCalc.ppm(5.0), 24, LocalDate(2027, 1, 1), listOf(LocalDate(2027, 6, 1) to 500_000L))
        assertTrue(con.rows.size < base.rows.size, "reduce el plazo")
        assertTrue(con.totalInterest < base.totalInterest)
        assertEquals(1_200_000, con.rows.sumOf { it.principal + it.extra })
    }

    @Test fun redondeoBancario() {
        assertEquals(2, LoanCalc.divRound(5, 2)) // 2,5 → 2 (par)
        assertEquals(4, LoanCalc.divRound(7, 2)) // 3,5 → 4
        assertEquals(3, LoanCalc.divRound(8, 3))
    }

    @Test fun prestamoDesdeRegistro() {
        val r = Rec("l", "loan", "Hipoteca", amountCents = 10_000_000, number = 3.0, target = 360.0, date = "2027-01-01")
        assertEquals(42_160, LoanCalc.of(r)!!.payment)
        assertNull(LoanCalc.of(r.copy(target = null)))
        val hoy = LocalDate(2027, 3, 15)
        assertEquals(LoanCalc.of(r)!!.rows[2].balance, LoanCalc.of(r)!!.pending(hoy, 10_000_000))
    }

    // ---------- Gastos compartidos y deudas ----------

    @Test fun repartoSinPerderCentimos() {
        assertEquals(listOf(334L, 333L, 333L), Split.shares(1000, 3))
        val g = SplitGroup("g", "Casa rural", listOf("Yo", "Marta", "Pablo"), listOf(
            SplitExpense("1", "2026-12-01", "Alojamiento", 36_000, "Yo"),
            SplitExpense("2", "2026-12-02", "Súper", 8_450, "Marta"),
            SplitExpense("3", "2026-12-02", "Gasolina", 6_001, "Pablo", listOf("Yo", "Pablo")),
        ))
        val b = Split.balances(g)
        assertEquals(0, b.values.sum())
        val pagos = Split.settle(b)
        assertTrue(pagos.size <= 2, "con 3 personas bastan 2 pagos: $pagos")
        // Tras los pagos todos quedan a cero.
        val after = b.toMutableMap()
        pagos.forEach { after[it.from] = after[it.from]!! + it.cents; after[it.to] = after[it.to]!! - it.cents }
        assertTrue(after.values.all { it == 0L }, "$after")
    }

    @Test fun parejasExactasEnUnSoloPago() {
        val pagos = Split.settle(mapOf("A" to 500L, "B" to -500L, "C" to 300L, "D" to -300L))
        assertEquals(2, pagos.size)
        assertTrue(pagos.any { it.from == "B" && it.to == "A" && it.cents == 500L })
    }

    @Test fun deudaConPagosParciales() {
        val store = Store()
        val id = store.saveRec(Rec("", "debt", "Cena", person = "Luis", status = "Me debe", amountCents = 3_000))
        store.addDebtPayment(id, 1_000, "2026-12-01")
        var r = store.data.value.records.single()
        assertEquals(2_000, Debts.left(r))
        assertTrue(!r.done)
        store.addDebtPayment(id, 2_000, "2026-12-05")
        r = store.data.value.records.single()
        assertEquals(0, Debts.left(r))
        assertTrue(r.done, "saldada")
    }

    // ---------- Extractos CSV ----------

    @Test fun csvEspanolConPuntoYComa() {
        val csv = "﻿Movimientos de la cuenta\r\n\r\nFecha operación;Fecha valor;Concepto;Importe;Saldo\r\n" +
            "03/12/2026;03/12/2026;COMPRA TARJ. MERCADONA S.A. 2345 BILBAO;-45,30;1.200,00\r\n" +
            "01/12/2026;01/12/2026;\"NOMINA; EMPRESA SL\";1.754,20;1.245,30\r\n" +
            "02/12/2026;02/12/2026;\"Recibo \"\"luz\"\" IBERDROLA\";-62,10 €;\r\n" +
            "basura sin fecha;;;;\r\n"
        val r = BankCsv.parse(csv)
        assertNull(r.error)
        assertEquals(3, r.rows.size)
        assertEquals(1, r.skipped)
        assertEquals(listOf("2026-12-03", "2026-12-01", "2026-12-02"), r.rows.map { it.date })
        assertEquals(listOf(-4530L, 175_420L, -6210L), r.rows.map { it.cents })
        assertEquals("NOMINA; EMPRESA SL", r.rows[1].concept)
        assertEquals("Recibo \"luz\" IBERDROLA", r.rows[2].concept)
    }

    @Test fun csvConComasYCargoAbono() {
        val csv = "Date,Description,Debit,Credit\n2026-12-05,\"AMAZON EU, SARL\",\"1,234.56\",\n2026-12-06,Transfer from Ana,,20.00\n"
        val r = BankCsv.parse(csv)
        assertEquals(listOf(-123_456L, 2_000L), r.rows.map { it.cents })
        assertEquals("AMAZON EU, SARL", r.rows[0].concept)
    }

    @Test fun csvSinCabeceraYFormatosRaros() {
        val csv = "1/2/26;Bar Pepe;−3,5\n15.02.2026;Farmacia Centro;(12,00)\n28-02-2026;Devolucion;+7\n"
        val r = BankCsv.parse(csv)
        assertNull(r.error, r.error)
        assertEquals(listOf("2026-02-01", "2026-02-15", "2026-02-28"), r.rows.map { it.date })
        assertEquals(listOf(-350L, -1200L, 700L), r.rows.map { it.cents })
    }

    @Test fun importesYFechasSueltos() {
        assertEquals(123_456L, BankCsv.amount("1.234,56"))
        assertEquals(123_456L, BankCsv.amount("1,234.56"))
        assertEquals(123_400L, BankCsv.amount("1.234"))
        assertEquals(-1_250L, BankCsv.amount("-12,5 EUR"))
        assertEquals(-99L, BankCsv.amount("0,99-"))
        assertNull(BankCsv.amount("abc"))
        assertNull(BankCsv.amount(""))
        assertNull(BankCsv.date("31/02/2026"))
        assertEquals("2026-12-31", BankCsv.date("31/12/2026 10:22"))
        assertNull(BankCsv.parse("hola\nadiós").rows.firstOrNull())
    }

    @Test fun importarNoDuplicaYDetectaLoApuntadoAMano() {
        val store = Store()
        store.addMovement(4_530, false, "Comida", "súper", "2026-12-03")
        val csv = "Fecha;Concepto;Importe\n03/12/2026;MERCADONA BILBAO;-45,30\n04/12/2026;Café;-1,50\n04/12/2026;Café;-1,50\n"
        val rows = BankCsv.parse(csv).rows
        val p = BankCsv.preview(rows, store.data.value)
        assertEquals(listOf(CsvPreview.Status.MAYBE_DUPLICATE, CsvPreview.Status.NEW, CsvPreview.Status.NEW), p.map { it.status })
        // Dos cafés iguales el mismo día son dos movimientos distintos.
        assertEquals(2, p.drop(1).map { it.source }.toSet().size)
        assertEquals(2, store.importCsv(p.filter { it.status == CsvPreview.Status.NEW }.map { it to it.category }))
        // Volver a importar el mismo extracto no añade nada.
        val again = BankCsv.preview(BankCsv.parse(csv).rows, store.data.value)
        assertEquals(2, again.count { it.status == CsvPreview.Status.ALREADY })
        assertEquals(0, store.importCsv(again.drop(1).map { it to it.category }))
        assertEquals(3, store.data.value.movements.size)
        assertTrue(store.data.value.movements.filter { it.source.isNotEmpty() }.all { it.cents == 150L && it.source.startsWith("csv:") })
    }

    @Test fun categoriaPorReglasDeComercio() {
        assertEquals("Comida", Classify.category("COMPRA TARJ. MERCADONA S.A. 2345 BILBAO", false, emptyList()))
        assertEquals("Transporte", Classify.category("REPSOL E.S. 1234", false, emptyList()))
        assertEquals("Suscripciones", Classify.category("NETFLIX.COM", false, emptyList()))
        assertEquals("Nómina", Classify.category("TRANSFERENCIA NOMINA DICIEMBRE", true, emptyList()))
        assertEquals("Otros", Classify.category("XYZ 123", false, emptyList()))
        val store = Store()
        store.addMerchantRule("COMPRA TARJ. MERCADONA S.A. 2345 BILBAO", "Casa")
        assertEquals("Casa", Classify.category("MERCADONA BILBAO 9999", false, store.data.value.merchantRules))
    }

    // ---------- Presupuestos ----------

    @Test fun avisosDePresupuestoUnaVezPorUmbral() {
        val store = Store()
        store.saveRec(Rec("", "budget", "Comida", amountCents = 10_000))
        store.addMovement(4_000, false, "Comida", "", "2026-12-02")
        assertTrue(store.checkBudgets(2026, 12).isEmpty())
        store.addMovement(1_500, false, "Comida", "", "2026-12-03") // 55 %
        assertEquals(listOf(50), store.checkBudgets(2026, 12).map { it.level })
        assertTrue(store.checkBudgets(2026, 12).isEmpty(), "no se repite")
        store.addMovement(5_000, false, "Comida", "", "2026-12-04") // 105 %: salta del 50 al 100
        assertEquals(listOf(100), store.checkBudgets(2026, 12).map { it.level })
        val s = Budgets.states(store.data.value.records, store.data.value.movements, 2026, 12).single()
        assertEquals(105, s.percent)
        assertEquals(-500, s.leftCents)
        // El aviso va al plan de avisos del iPhone (inmediato).
        val d = store.data.value.copy(remindersOn = true)
        val now = com.allthis.ios.data.Time.local(d.budgetAlerts.last().at - 1000)
        assertTrue(ReminderPlan.plan(d, now).any { it.id.startsWith("allthis.budget.") && it.body.contains("superado") })
        // Otro mes empieza de cero.
        assertTrue(Budgets.newAlerts(store.data.value, 2027, 1, 0).isEmpty())
    }

    // ---------- Suscripciones ----------

    @Test fun suscripcionProximoCobroYCambioDePrecio() {
        val r = Rec("s", "subscription", "Música", amountCents = 999, status = "Mes", date = "2026-01-31")
        assertEquals(LocalDate(2026, 2, 28), Subs.next(r, LocalDate(2026, 2, 1)))
        assertEquals(LocalDate(2026, 3, 31), Subs.next(r, LocalDate(2026, 3, 1)))
        assertEquals(LocalDate(2026, 12, 6), Subs.next(r.copy(status = "Semana", date = "2026-11-29"), LocalDate(2026, 12, 1)))
        val cambiado = Subs.changePrice(r, 1_199, "2026-06-01")
        assertEquals(999, Subs.priceAt(cambiado, "2026-05-31"))
        assertEquals(1_199, Subs.priceAt(cambiado, "2026-06-01"))
        assertEquals(1_199, cambiado.amountCents)
        assertEquals(1_199 * 12 / 12, Subs.monthly(cambiado))
        assertEquals(83, Subs.monthly(r.copy(status = "Año", amountCents = 999)))
    }

    @Test fun cobroDeSuscripcionVaUnaSolaVezAFinanzas() {
        val store = Store()
        val id = store.saveRec(Rec("", "subscription", "Música", amountCents = 999, status = "Mes", date = "2026-12-05"))
        store.changeSubPrice(id, 1_099, "2026-12-01")
        store.registerSubCharge(id, "2026-12-05")
        store.registerSubCharge(id, "2026-12-05")
        val m = store.data.value.movements.single()
        assertEquals(1_099, m.cents)
        assertEquals("sub:$id:2026-12-05", m.source)
        val r = store.data.value.records.single()
        assertEquals("2027-01-05", r.date)
        assertEquals(1, Subs.charges(r).size)
    }

    @Test fun editarUnMovimiento() {
        val store = Store()
        store.addMovement(1_000, false, "Comida", "", "2026-12-01")
        val m = store.data.value.movements.single()
        store.updateMovement(m.copy(cents = 1_234, category = "Ocio"))
        assertEquals(Movement(m.id, 1_234, false, "Ocio", "", "2026-12-01", m.createdAt), store.data.value.movements.single())
    }

    @Test fun datosNuevosSeLeenDeCopiasAntiguas() {
        // Un JSON de antes (sin los campos nuevos) se sigue leyendo con sus valores por defecto.
        val old = """{"version":1,"movements":[{"id":"1","cents":100,"income":false,"category":"Comida","date":"2026-12-01","createdAt":0}],
            "records":[{"id":"r","kind":"debt","title":"x"}],"shopping":[{"id":"s","title":"Pan"}]}"""
        val store = Store()
        assertTrue(store.importJson(old).startsWith("Importado"))
        val d: AppData = store.data.value
        assertEquals("", d.movements.single().source)
        assertTrue(d.records.single().entries.isEmpty())
        assertEquals("", d.shopping.single().aisle)
        assertEquals(listOf(180, 30, 7, 0), d.garageStages)
    }

}
