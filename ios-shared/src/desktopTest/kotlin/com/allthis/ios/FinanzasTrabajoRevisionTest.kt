package com.allthis.ios

import com.allthis.ios.data.AndroidImport
import com.allthis.ios.data.BudgetThresholds
import com.allthis.ios.data.Budgets
import com.allthis.ios.data.FinMath
import com.allthis.ios.data.Job
import com.allthis.ios.data.LoanCalc
import com.allthis.ios.data.LoanEvents
import com.allthis.ios.data.LoanMath
import com.allthis.ios.data.MoveKind
import com.allthis.ios.data.Movement
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecEntry
import com.allthis.ios.data.ShiftType
import com.allthis.ios.data.Store
import com.allthis.ios.data.SubMath
import com.allthis.ios.data.Subs
import com.allthis.ios.data.WorkCalc
import com.allthis.ios.data.WorkMore
import com.allthis.ios.data.WorkRate
import com.allthis.ios.data.WorkShift
import com.allthis.ios.data.addUserCategory
import com.allthis.ios.data.applyShiftType
import com.allthis.ios.data.deleteHeldMovement
import com.allthis.ios.data.expenseCategories
import com.allthis.ios.data.keepHeldMovement
import com.allthis.ios.data.saveShiftType
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Revisión de Finanzas y Trabajo frente a Android (8-dic). DATOS FICTICIOS: son los mismos casos y resultados que
 * `CalculationsTest` de `core-finance`, para que el iPhone calcule igual.
 */
class FinanzasTrabajoRevisionTest {
    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-fin-rev").toFile().path)
    }

    private var n = 0
    private fun m(cents: Long, cat: String, date: String, income: Boolean = false, kind: String = "", status: String = "", merchant: String = "Comercio Ficticio") =
        Movement("m${n++}", cents, income, cat, date = date, createdAt = 0, merchant = merchant, kind = kind, status = status)

    // ---------- FinanceStats ----------

    @Test fun totalesSinTransferenciasDuplicadosNiAnulados() {
        val d = "2027-03-10"
        val ms = listOf(
            m(10000, "Supermercados", d), m(5000, "Transferencias propias", d, kind = MoveKind.TRANSFER),
            m(2000, "Supermercados", d, status = MoveKind.DUPLICATE), m(3000, "Ropa", d, status = MoveKind.CANCELLED),
            m(1000, "Devoluciones", d, income = true, kind = MoveKind.REFUND), m(200000, "Nómina", d, income = true),
        )
        val t = FinMath.totals(ms, LocalDate(2027, 3, 1), LocalDate(2027, 3, 10))
        assertEquals(10000, t.expenses)
        assertEquals(9000, t.netExpenses)
        assertEquals(200000, t.income)
        assertEquals(191000, t.savings)
        assertEquals(listOf("Supermercados"), FinMath.byCategory(ms, LocalDate(2027, 3, 1), LocalDate(2027, 3, 10)).map { it.key })
        assertFalse(MoveKind.counts(ms[1])); assertFalse(MoveKind.counts(ms[2])); assertFalse(MoveKind.counts(ms[3]))
    }

    @Test fun resumenComparaLosMismosDiasDelMesAnterior() {
        val ms = listOf(
            m(10000, "Gasolineras", "2027-03-05"), m(5000, "Restaurantes", "2027-03-06"),
            m(99999, "Gasolineras", "2027-03-25"), // fuera de los mismos días: no cuenta
            m(8200, "Gasolineras", "2027-04-03"), m(5600, "Restaurantes", "2027-04-04"),
        )
        val s = FinMath.summary(ms, LocalDate(2027, 4, 15))
        assertTrue(s.any { "18% menos en gasolineras" in it }, s.joinToString())
        assertTrue(s.any { "12% más en restaurantes" in it }, s.joinToString())
        assertTrue(FinMath.summary(emptyList(), LocalDate(2027, 4, 15)).isEmpty())
    }

    @Test fun comerciosYPrevisionAnual() {
        val ms = listOf(m(3000, "Supermercados", "2027-03-01", merchant = "MERCADONA 1234 BILBAO"), m(2000, "Supermercados", "2027-03-02", merchant = "Mercadona 1234 Bilbao"),
            m(900, "Ocio", "2027-03-02", merchant = "Cine"))
        val top = FinMath.byMerchant(ms, LocalDate(2027, 3, 1), LocalDate(2027, 3, 31))
        assertEquals(5000, top.first().cents)
        assertEquals(2, top.first().count)
        // Menos de 30 días de historial: no hay previsión (no se inventa).
        assertNull(FinMath.annualForecast(ms, LocalDate(2027, 3, 10)))
        // 90 € en 90 días → 1 € al día → 365 € en un año de 365 días.
        val year = listOf(m(4500, "Ocio", "2027-01-10"), m(4500, "Ocio", "2027-03-01"))
        assertEquals(36500, FinMath.annualForecast(year, LocalDate(2027, 4, 9)))
    }

    // ---------- Presupuestos ----------

    @Test fun presupuestosConDevolucionesYUmbralesDeAndroid() {
        val b = Rec("b", "budget", "Gasolineras", amountCents = 25000, extra = mapOf(BudgetThresholds.KEY to "50, 75,90,100"))
        val ms = listOf(m(12000, "Gasolineras", "2027-05-02"), m(7000, "Gasolineras", "2027-05-09"),
            m(1000, "Gasolineras", "2027-05-10", income = true, kind = MoveKind.REFUND), m(50000, "Ocio", "2027-05-03"))
        val st = Budgets.states(listOf(b), ms, 2027, 5).single()
        assertEquals(18000, st.spentCents)
        assertEquals(72, st.percent)
        assertEquals(50, st.level)
        val over = Budgets.states(listOf(b), ms + m(10000, "Gasolineras", "2027-05-11"), 2027, 5).single()
        assertEquals(100, over.level)
        assertEquals(listOf(50, 75, 90, 100), BudgetThresholds.parse("50,75,90,100"))
        assertEquals(BudgetThresholds.default, BudgetThresholds.parse("basura"))
        // Presupuesto global: todo el gasto del mes.
        val all = Budgets.states(listOf(Rec("g", "budget", Budgets.ALL, amountCents = 100000)), ms, 2027, 5).single()
        assertEquals(68000, all.spentCents)
    }

    // ---------- Suscripciones ----------

    @Test fun suscripcionesComoAndroid() {
        assertEquals(15588, SubMath.yearly(Rec("s", "subscription", "Música", amountCents = 1299, status = "Mes")))
        assertEquals(1299 * 52L, SubMath.yearly(Rec("s", "subscription", "Música", amountCents = 1299, status = "Semana")))
        // Subida de precio en marzo: 2 cobros a 10 € + 3 a 12 €.
        val sub = Rec("s", "subscription", "Vídeo", amountCents = 1200, status = "Mes", extra = mapOf(SubMath.SINCE to "2027-01-01"),
            entries = listOf(RecEntry("2027-01-01", 1000, note = Subs.PRICE), RecEntry("2027-03-01", 1200, note = Subs.PRICE)))
        assertEquals(5600, SubMath.accumulated(sub, LocalDate(2027, 5, 15)))
        // Prueba gratis hasta febrero.
        val trial = Rec("t", "subscription", "Vídeo", amountCents = 1200, status = "Mes", extra = mapOf(SubMath.SINCE to "2027-01-01", SubMath.TRIAL to "2027-02-01"))
        assertEquals(4800, SubMath.accumulated(trial, LocalDate(2027, 5, 15)))
        assertNull(SubMath.accumulated(Rec("x", "subscription", "Sin fecha", amountCents = 500), LocalDate(2027, 5, 15)))
        assertEquals("Suscripciones", SubMath.category(sub))
    }

    // ---------- Préstamos ----------

    @Test fun cuadroFrancesComoAndroid() {
        assertEquals(71132L, LoanCalc.payment(15_000_000, 30_000, 300))
        val s = LoanMath.schedule(15_000_000, 30_000, 300, LocalDate(2027, 2, 1))
        assertEquals(300, s.rows.size)
        assertEquals(0L, s.rows.last().balance)
        assertEquals(15_000_000L, s.rows.sumOf { it.principal })
        assertEquals(37500L, s.rows.first().interest)
    }

    @Test fun amortizacionesCambiosDeTipoYSaldoDelBanco() {
        val first = LocalDate(2027, 1, 1)
        val term = LoanMath.simulate(10_000_000, 25_000, 240, first, emptyList(), LocalDate(2028, 6, 15), 1_000_000, false, LocalDate(2028, 6, 1))
        val pay = LoanMath.simulate(10_000_000, 25_000, 240, first, emptyList(), LocalDate(2028, 6, 15), 1_000_000, true, LocalDate(2028, 6, 1))
        assertTrue(term.monthsSaved > 0)
        assertEquals(0, pay.monthsSaved)
        assertNotNull(pay.newPayment)
        assertTrue(pay.newPayment!! < LoanCalc.payment(10_000_000, 25_000, 240))
        assertTrue(term.interestSaved > pay.interestSaved && pay.interestSaved > 0)
        val withRate = LoanMath.schedule(10_000_000, 25_000, 240, first, listOf(LoanMath.Event(LocalDate(2028, 1, 1), LoanMath.Kind.RATE, ratePpm = 40_000)))
        assertTrue(withRate.rows[13].payment > withRate.rows[11].payment)
        val withCheck = LoanMath.schedule(10_000_000, 25_000, 240, first, listOf(LoanMath.Event(LocalDate(2027, 12, 1), LoanMath.Kind.CHECK, 9_000_000)))
        assertTrue(withCheck.rows[11].balance < 9_000_000 && withCheck.rows[11].balance > 8_900_000)
        assertEquals(0.5f, LoanMath.progress(100, 50), 0.001f)
        // Comisiones: suman al total pagado.
        val fee = LoanMath.schedule(10_000_000, 25_000, 240, first, listOf(LoanMath.Event(LocalDate(2027, 6, 1), LoanMath.Kind.FEE, 15_000)))
        assertEquals(15_000, fee.fees)
        // Los apuntes del registro se leen con su tipo.
        val r = Rec("l", "loan", "Casa", amountCents = 10_000_000, number = 2.5, target = 240.0, date = "2027-01-01",
            entries = listOf(RecEntry("2028-01-01", number = 4.0, note = LoanEvents.RATE), RecEntry("2028-06-15", 1_000_000, note = LoanEvents.EXTRA_PAYMENT)))
        val ev = LoanEvents.of(r)
        assertEquals(LoanMath.Kind.RATE, ev[0].kind); assertEquals(40_000L, ev[0].ratePpm)
        assertTrue(ev[1].reducePayment)
    }

    // ---------- Trabajo ----------

    private val job = Job("j", "Hospital", rates = listOf(WorkRate("Normal", 1200), WorkRate("Extra", 1800), WorkRate("Nocturna", 2200), WorkRate("Festiva", null)))
    private fun ot(date: String, min: Int, rate: String, time: Boolean = false, settled: Boolean = false) =
        WorkShift("o$date", "j", date, minutes = min, rate = rate, overtime = true, comp = if (time) "time" else "", settled = settled)

    @Test fun horasExtraComoAndroid() {
        val e = listOf(ot("2027-07-01", 120, "Extra", settled = true), ot("2027-07-02", 90, "Nocturna"), ot("2027-07-03", 60, "Extra", time = true))
        val s = WorkMore.overtime(job, e)
        assertEquals(270, s.totalMinutes)
        assertEquals(3600 + 3300L, s.estimatedCents)
        assertEquals(3300L, s.pendingPayCents)
        assertEquals(60, s.pendingTimeOffMinutes)
        // Festiva sin tarifa propia → la de las horas extra; sin ninguna tarifa no se estima.
        assertEquals(1800L, WorkMore.overtime(job, listOf(ot("2027-07-04", 60, "Festiva"))).estimatedCents)
        assertNull(WorkMore.overtime(job.copy(rates = WorkCalc.defaultRates.map { it.copy(cents = null) }), e).estimatedCents)
        // Precio propio del apunte.
        assertEquals(2500L, WorkMore.overtime(job, listOf(ot("2027-07-05", 60, "Extra").copy(rateCents = 2500))).estimatedCents)
    }

    @Test fun ausenciasYPagasExtra() {
        val baja = WorkShift("a", "j", "2027-06-28", "Baja", endDate = "2027-07-02", reason = "Baja médica")
        assertEquals(mapOf("Baja médica" to 2), WorkMore.absenceDays(listOf(baja), "j", LocalDate(2027, 7, 1), LocalDate(2027, 7, 31)))
        // Las protegidas se cuentan juntas, sin enseñar el motivo.
        assertEquals(mapOf("Protegidas" to 2), WorkMore.absenceDays(listOf(baja.copy(sensitive = true)), "j", LocalDate(2027, 7, 1), LocalDate(2027, 7, 31)))
        assertEquals("Ausencia protegida", WorkMore.reasonLabel(baja.copy(sensitive = true)))
        assertEquals(listOf(2027 to 12, 2028 to 6), WorkMore.nextExtraPays(LocalDate(2027, 7, 10), listOf(6, 12)))
        assertEquals(listOf(6, 12), WorkMore.parseMonths("12, 6, 13"))
    }

    @Test fun turnoTipoSeAplicaDeLunesAViernes() {
        val store = Store()
        val id = store.saveShiftType(ShiftType("", "j", "Mañana", 8 * 60, 15 * 60, 30))
        val t = store.data.value.shiftTypes.single { it.id == id }
        val week = WorkMore.weekdays(LocalDate(2027, 7, 7))
        assertEquals(LocalDate(2027, 7, 5), week.first()); assertEquals(5, week.size)
        store.applyShiftType("j", week, t, WorkCalc.WORK)
        store.applyShiftType("j", week.take(1), t, WorkCalc.WORK)
        val shifts = store.data.value.workShifts
        assertEquals(5, shifts.size)
        assertTrue(shifts.all { it.typeId == id && WorkCalc.minutes(it) == 390 })
    }

    @Test fun nominaConDesglose() {
        val r = Rec("p", "payslip", "Julio 2027", amountCents = 150000, target = 2000.0, extra = mapOf("deductions" to "45000"))
        assertEquals(200000L, WorkMore.payslipGross(r))
        assertEquals(155000L, WorkMore.payslipMismatch(r))
        assertNull(WorkMore.payslipMismatch(r.copy(amountCents = 155000)))
    }

    // ---------- Comparador de precios ----------

    @Test fun cestaSoloConProductosComparables() {
        fun p(k: String, s: String, c: Long, d: String = "2027-03-01") = com.allthis.ios.data.PricePoint(k, k, s, d, c)
        val pts = listOf(p("leche", "Super A", 100), p("leche", "Super B", 90), p("leche", "Super A", 110, "2027-04-01"),
            p("pan", "Super A", 95), p("pan", "Super B", 99), p("aceite", "Super A", 895), p("aceite", "Super B", 850), p("solo-en-a", "Super A", 1))
        val basket = com.allthis.ios.data.PriceHistory.cheapestBasket(pts)
        assertEquals("Super B", basket.first().store)
        assertEquals(90 + 99 + 850L, basket.first().totalCents)
        assertEquals(110L + 95 + 895, basket.last().totalCents) // el precio más reciente de A
        assertTrue(com.allthis.ios.data.PriceHistory.cheapestBasket(pts.filter { it.key == "leche" }).isEmpty())
    }

    // ---------- Movimientos que no cuentan y categorías propias ----------

    @Test fun movimientosQueNoCuentanYCategoriasPropias() {
        val store = Store()
        val dup = m(2000, "Supermercados", "2027-03-10", status = MoveKind.DUPLICATE, merchant = "")
        store.mergeIn(store.data.value.copy(heldMovements = listOf(dup, dup.copy(id = "otro"))))
        store.keepHeldMovement(dup.id)
        assertEquals(MoveKind.REVIEW, store.data.value.movements.single().status)
        store.deleteHeldMovement("otro")
        assertTrue(store.data.value.heldMovements.isEmpty())
        store.addUserCategory("Mascotas", false)
        store.addUserCategory("mascotas", false)
        assertEquals(1, store.data.value.userCategories.size)
        assertTrue("Mascotas" in store.data.value.expenseCategories())
    }

    // ---------- Copia de Android ----------

    private fun js(v: Any?): JsonElement = when (v) { null -> JsonNull; is JsonElement -> v; is Number -> JsonPrimitive(v); is String -> JsonPrimitive(v); is Boolean -> JsonPrimitive(v); else -> error("$v") }
    private fun table(name: String, cols: List<String>, vararg rows: List<Any?>) =
        JsonObject(mapOf("name" to js(name), "columns" to JsonArray(cols.map(::js)), "rows" to JsonArray(rows.map { JsonArray(it.map(::js)) })))

    @Test fun copiaDeAndroidSinPerderFinanzasNiTrabajo() {
        val tables = JsonArray(listOf(
            table("fin_categories", listOf("id", "key", "name", "income", "builtin", "archived"),
                listOf(1, "gasolineras", "Gasolineras", 0, 1, 0), listOf(2, "mascotas", "Mascotas", 0, 0, 0), listOf(3, "streaming", "Streaming", 0, 0, 0)),
            table("fin_transactions", listOf("id", "amountCents", "currency", "type", "status", "merchant", "categoryKey", "note", "occurredAt", "cardLast4", "isDemo", "createdAt"),
                listOf(1, -6000, "EUR", "EXPENSE", "CONFIRMED", "Repsol", "gasolineras", "", 1_796_000_000_000L, "1234", 0, 1),
                listOf(2, 1500, "EUR", "REFUND", "CONFIRMED", "Repsol", "gasolineras", "", 1_796_000_000_000L, null, 0, 1),
                listOf(3, -6000, "EUR", "EXPENSE", "DUPLICATE", "Repsol", "gasolineras", "", 1_796_000_000_000L, null, 0, 1),
                listOf(4, -10000, "EUR", "TRANSFER", "CONFIRMED", "", null, "", 1_796_000_000_000L, null, 0, 1)),
            table("fin_budgets", listOf("id", "categoryKey", "limitCents", "thresholds", "active", "createdAt"),
                listOf(1, null, 150000, "50,75,90,100", 1, 1), listOf(2, "gasolineras", 20000, "80,100", 1, 1), listOf(3, "gasolineras", 1, "", 0, 1)),
            table("fin_subscriptions", listOf("id", "name", "amountCents", "currency", "period", "nextCharge", "trialEnds", "status", "categoryKey", "remindDaysBefore", "startedOn", "note", "isDemo", "createdAt"),
                listOf(1, "Vídeo", 1299, "EUR", "MONTHLY", "2026-12-20", "2026-02-01", "ACTIVE", "streaming", 2, "2026-01-01", "", 0, 1),
                listOf(2, "Antigua", 500, "EUR", "MONTHLY", null, null, "CANCELLED", null, null, "2024-01-01", "", 0, 1)),
            table("fin_loans", listOf("id", "name", "kind", "lender", "principalCents", "ratePpm", "rateType", "termMonths", "firstPayment", "openingFeeCents", "note", "active", "isDemo", "createdAt"),
                listOf(1, "Casa", "MORTGAGE", "Banco", 10_000_000, 25_000, "VARIABLE", 240, "2027-01-01", 30000, "", 1, 0, 1),
                listOf(2, "Coche", "LOAN", "Banco", 1_000_000, 50_000, "FIXED", 60, "2020-01-01", null, "", 0, 0, 1)),
            table("fin_loan_events", listOf("id", "loanId", "date", "kind", "amountCents", "newRatePpm", "strategy", "note"),
                listOf(1, 1, "2028-01-01", "RATE_CHANGE", null, 40_000, null, ""), listOf(2, 1, "2028-06-15", "EXTRA_PAYMENT", 1_000_000, null, "REDUCE_PAYMENT", ""),
                listOf(3, 1, "2027-06-01", "FEE", 15_000, null, null, ""), listOf(4, 1, "2027-12-01", "BALANCE_CHECK", 9_000_000, null, null, "")),
            table("fin_receipts", listOf("id", "merchant", "occurredAt", "totalCents", "transactionId", "createdAt"), listOf(1, "Mercadona", 1_796_000_000_000L, 350, 1, 1)),
            table("fin_receipt_items", listOf("id", "receiptId", "name", "quantityMilli", "unit", "unitPriceCents", "totalCents", "discountCents"),
                listOf(1, 1, "Leche entera", 2000, "UNIT", 100, 200, 0), listOf(2, 1, "Plátanos", 500, "KG", 300, 150, 0)),
            table("work_jobs", listOf("id", "company", "position", "weeklyMinutes", "hourlyRateCents", "overtimeRateCents", "nightRateCents", "holidayRateCents", "extraPayMonths", "active", "isDemo", "createdAt"),
                listOf(1, "Hospital", "Enfermera", 2250, 1200, 1800, null, null, "6,12", 1, 0, 1)),
            table("work_shift_types", listOf("id", "jobId", "name", "startMinute", "endMinute", "breakMinutes", "colorKey"), listOf(1, 1, "Noche", 1320, 360, 30, "amethyst")),
            table("work_days", listOf("id", "jobId", "date", "kind", "shiftTypeId", "startMinute", "endMinute", "breakMinutes", "note"), listOf(1, 1, "2026-12-02", "WORK", 1, null, null, 0, "")),
            table("work_overtime", listOf("id", "jobId", "date", "minutes", "kind", "rateCentsOverride", "compensation", "settled", "note", "isDemo", "createdAt"),
                listOf(1, 1, "2026-12-04", 90, "NIGHT", 2500, "TIME", 1, "", 0, 1)),
            table("work_absences", listOf("id", "jobId", "startDate", "endDate", "reason", "customReason", "notes", "documentId", "justification", "sensitive", "isDemo", "createdAt"),
                listOf(1, 1, "2026-12-10", "2026-12-12", "SICK_LEAVE", "", "", 7, "PENDING", 0, 0, 1),
                listOf(2, 1, "2026-12-15", null, "CUSTOM", "Mudanza", "", null, "SUBMITTED", 0, 0, 1)),
            table("work_payslips", listOf("id", "jobId", "year", "month", "kind", "company", "grossCents", "netCents", "baseCents", "complementsCents", "overtimeCents", "deductionsCents", "irpfCents", "socialSecurityCents", "documentId", "note", "createdAt"),
                listOf(1, 1, 2026, 6, "EXTRA", "Hospital", 200000, 160000, 150000, 40000, 10000, 40000, 30000, 10000, 8, "", 1)),
        ))
        val zip = ByteArrayOutputStream().also { bos ->
            ZipOutputStream(bos).use { z -> z.putNextEntry(ZipEntry("data.json")); z.write(JsonObject(mapOf("tables" to tables)).toString().encodeToByteArray()); z.closeEntry() }
        }.toByteArray()
        val res = AndroidImport.readZip(zip) { "android/$it" }
        val d = res.data

        // Movimientos: devolución con su tipo; duplicado y transferencia aparte, sin perderse.
        assertEquals(2, d.movements.size)
        assertEquals("1234", d.movements.single { it.id == "a-fin_transactions-1" }.card)
        assertEquals(MoveKind.REFUND, d.movements.single { it.id == "a-fin_transactions-2" }.kind)
        assertEquals(setOf("a-fin_transactions-3", "a-fin_transactions-4"), d.heldMovements.map { it.id }.toSet())
        assertEquals(listOf("Mascotas", "Streaming"), d.userCategories.map { it.name })
        // Presupuestos: el global y el de categoría con sus umbrales; el inactivo no.
        val budgets = d.records.filter { it.kind == "budget" }
        assertEquals(2, budgets.size)
        assertEquals(listOf(50, 75, 90, 100), BudgetThresholds.of(budgets.single { it.title == Budgets.ALL }))
        assertEquals(listOf(80, 100), BudgetThresholds.of(budgets.single { it.title == "Gasolineras" }))
        // Suscripciones: la cancelada llega terminada; prueba, alta, categoría y aviso.
        val sub = d.records.single { it.id == "a-fin_subscriptions-1" }
        assertEquals("2026-02-01", sub.extra[SubMath.TRIAL]); assertEquals("2026-01-01", sub.extra[SubMath.SINCE])
        assertEquals("Streaming", SubMath.category(sub)); assertEquals("2 días antes", sub.extra[SubMath.REMIND])
        assertTrue(d.records.single { it.id == "a-fin_subscriptions-2" }.done)
        // Préstamos: todos los eventos con su tipo y el cerrado como terminado.
        val loan = d.records.single { it.id == "a-fin_loans-1" }
        assertEquals(listOf(LoanEvents.FEE, LoanEvents.CHECK, LoanEvents.RATE, LoanEvents.EXTRA_PAYMENT), loan.entries.map { it.note })
        assertEquals(4.0, loan.entries.single { it.note == LoanEvents.RATE }.number)
        assertEquals("Variable", loan.extra[LoanEvents.RATE_TYPE])
        assertEquals(15_000, LoanCalc.of(loan)!!.fees)
        assertTrue(d.records.single { it.id == "a-fin_loans-2" }.done)
        // Tique: precios para el comparador, enlazados a su movimiento.
        assertEquals(2, d.prices.size)
        assertTrue(d.prices.all { it.store == "Mercadona" && it.movementId == "a-fin_transactions-1" })

        // Trabajo.
        assertEquals(listOf(6, 12), d.jobs.single().extraPayMonths)
        val type = d.shiftTypes.single()
        assertEquals("Noche", type.name); assertEquals("a-work_jobs-1", type.jobId); assertEquals("amethyst", type.color)
        assertEquals(type.id, d.workShifts.single { it.id == "a-work_days-1" }.typeId)
        val ot = d.workShifts.single { it.id == "a-work_overtime-1" }
        assertTrue(ot.overtime); assertEquals("time", ot.comp); assertTrue(ot.settled); assertEquals(2500L, ot.rateCents)
        val baja = d.workShifts.single { it.id == "a-work_absences-1" }
        assertEquals("Baja médica", baja.reason); assertTrue(baja.sensitive); assertEquals(WorkMore.PENDING_PROOF, baja.proof); assertEquals("a-documents-7", baja.docId)
        val otra = d.workShifts.single { it.id == "a-work_absences-2" }
        assertEquals("Mudanza", otra.reason); assertFalse(otra.sensitive); assertEquals("Justificante entregado", otra.proof)
        val pay = d.records.single { it.kind == "payslip" }
        assertEquals("150000", pay.extra["base"]); assertEquals("40000", pay.extra["complements"]); assertEquals("1", pay.extra["extraPay"])
        assertEquals("a-documents-8", pay.extra["doc"]); assertNull(WorkMore.payslipMismatch(pay))

        // Importar otra vez no duplica nada de lo nuevo.
        val store = Store()
        store.mergeIn(d)
        assertEquals(0, store.mergeIn(d))
        assertEquals(2, store.data.value.heldMovements.size)
        assertEquals(2, store.data.value.prices.size)
        assertEquals(1, store.data.value.shiftTypes.size)
    }
}
