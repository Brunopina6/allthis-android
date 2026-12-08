package com.allthis.ios

import com.allthis.ios.data.AndroidImport
import com.allthis.ios.data.AppData
import com.allthis.ios.data.ClockEntry
import com.allthis.ios.data.Cook
import com.allthis.ios.data.GarageCalc
import com.allthis.ios.data.Job
import com.allthis.ios.data.Maintenance
import com.allthis.ios.data.Rec
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Shop
import com.allthis.ios.data.ShoppingItem
import com.allthis.ios.data.Store
import com.allthis.ios.data.Subs
import com.allthis.ios.data.Supplies
import com.allthis.ios.data.Time
import com.allthis.ios.data.Tone
import com.allthis.ios.data.WorkCalc
import com.allthis.ios.data.WorkRate
import com.allthis.ios.data.WorkShift
import com.allthis.ios.data.addShop
import com.allthis.ios.data.addShopMany
import com.allthis.ios.data.importClock
import com.allthis.ios.data.maintenanceDone
import com.allthis.ios.data.recToFinance
import com.allthis.ios.data.saveMaintenance
import com.allthis.ios.data.saveRefuel
import com.allthis.ios.data.toggleShop
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Trabajo (medianoche, tarifas, informe y CSV), Garaje (consumo, mantenimiento, avisos, Finanzas sin duplicar), Compras y Hogar, y la copia de Android. */
class TrabajoGarajeHogarTest {
    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-tgh").toFile().path)
    }

    // ---------- Trabajo ----------

    private val job = Job("j", "Hospital", rates = listOf(WorkRate("Normal", 1_200), WorkRate("Nocturna", 1_500), WorkRate("Extra")))

    @Test fun turnoQueCruzaLaMedianoche() {
        val noche = WorkShift("1", "j", "2026-12-05", start = 22 * 60, end = 6 * 60, breakMin = 30, rate = "Nocturna")
        assertEquals(450, WorkCalc.minutes(noche))
        assertEquals(480, WorkCalc.minutes(noche.copy(breakMin = 0)))
        assertEquals(0, WorkCalc.minutes(noche.copy(kind = "Vacaciones")))
        assertEquals(22 * 60, WorkCalc.parseTime("22:00"))
        assertEquals(9 * 60 + 5, WorkCalc.parseTime("9.05"))
        assertNull(WorkCalc.parseTime("25:00"))
        assertNull(WorkCalc.parseTime("aa"))
        assertEquals("06:00", WorkCalc.clock(6 * 60))
    }

    @Test fun informeDelMesConTarifasDelUsuario() {
        val shifts = listOf(
            WorkShift("1", "j", "2026-12-01", start = 8 * 60, end = 15 * 60, rate = "Normal"), // 7 h
            WorkShift("2", "j", "2026-12-02", start = 22 * 60, end = 6 * 60, breakMin = 30, rate = "Nocturna"), // 7,5 h
            WorkShift("3", "j", "2026-12-20", kind = "Vacaciones", endDate = "2027-01-03"), // 12 días en diciembre
            WorkShift("4", "otro", "2026-12-03", start = 8 * 60, end = 9 * 60), // otro empleo
        )
        val r = WorkCalc.report(job, shifts, 2026, 12)
        assertEquals(2, r.workedDays)
        assertEquals(mapOf("Normal" to 420, "Nocturna" to 450), r.minutesByRate)
        assertEquals(420L * 1_200 / 60 + 450L * 1_500 / 60, r.estimateCents) // 84 € + 112,50 €
        assertEquals(mapOf("Vacaciones" to 12), r.daysByKind)
        assertEquals(6, WorkCalc.vacationUsed(shifts + WorkShift("5", "j", "2027-01-10", kind = "Vacaciones", endDate = "2027-01-12"), "j", 2027)) // 2027: 1-3 y 10-12 de enero
        // Una hora extra sin tarifa: no se inventa la estimación.
        val sin = WorkCalc.report(job, shifts + WorkShift("6", "j", "2026-12-04", minutes = 120, rate = "Extra"), 2026, 12)
        assertNull(sin.estimateCents)
        assertEquals(listOf("Extra"), sin.missingRates)
        // Con sueldo fijo se suma.
        assertEquals(r.estimateCents!! + 100_000, WorkCalc.report(job.copy(baseMonthlyCents = 100_000), shifts, 2026, 12).estimateCents)
    }

    @Test fun csvDelMes() {
        val shifts = listOf(WorkShift("2", "j", "2026-12-02", start = 22 * 60, end = 6 * 60, breakMin = 30, rate = "Nocturna", note = "urgencias; planta 3"))
        val lines = WorkCalc.csv(listOf(job), shifts, 2026, 12).trim().lines()
        assertEquals("fecha;empleo;tipo;entrada;salida;pausa_min;minutos;tarifa;importe_estimado;nota", lines[0])
        assertEquals("2026-12-02;Hospital;Trabajo;22:00;06:00;30;450;Nocturna;112,50;urgencias, planta 3", lines[1])
    }

    @Test fun fichajesPasanAlCalendarioUnaSolaVez() {
        val store = Store()
        fun at(d: Int, h: Int, m: Int = 0) = Time.millis(LocalDateTime(2026, 12, d, h, m))
        store.update { it.copy(clock = listOf(ClockEntry("c1", at(3, 22), at(4, 6), pauseMinutes = 20), ClockEntry("c2", at(5, 9), null))) }
        assertEquals(1, store.importClock("j", 2026, 12)) // el abierto no cuenta
        assertEquals(0, store.importClock("j", 2026, 12))
        val s = store.data.value.workShifts.single()
        assertEquals("2026-12-03", s.date)
        assertEquals(460, WorkCalc.minutes(s))
        assertEquals("clock:c1", s.source)
    }

    // ---------- Garaje ----------

    private fun refuel(id: String, km: Double, l: Double, cents: Long, full: Boolean = true, date: String = "2026-12-01") =
        Rec(id, "refuel", "Coche", date = date, number = l, amountCents = cents, target = km, extra = mapOf("vehicle" to "v", "full" to if (full) "1" else "0"))

    @Test fun consumoEntreLlenos() {
        val l = listOf(
            refuel("a", 10_000.0, 40.0, 6_000),
            refuel("b", 10_500.0, 20.0, 3_000, full = false),
            refuel("c", 11_000.0, 15.0, 2_250),
            refuel("d", 11_600.0, 39.0, 5_850),
            Rec("x", "refuel", "Coche", number = 10.0, amountCents = 1_500, extra = mapOf("vehicle" to "v")), // sin km: no cuenta en el consumo
        )
        val s = GarageCalc.fuel(l)
        assertEquals(2, s.spans.size)
        assertEquals(35, s.spans[0].per100x10) // 35 L en 1.000 km
        assertEquals(65, s.spans[1].per100x10) // 39 L en 600 km
        assertEquals(46, s.per100x10) // 74 L en 1.600 km
        assertEquals(694L, s.centsPerKmX100) // 111,00 € / 1.600 km = 6,94 cént/km
        assertEquals(18_600, s.totalCents)
        assertNull(GarageCalc.fuel(l.take(1)).per100x10)
    }

    @Test fun mantenimientoPorFechaOKmYAvisosPorEtapas() {
        val today = LocalDate(2026, 12, 7)
        val m = Maintenance("m", "v", "Aceite", lastDate = "2026-01-10", lastKm = 50_000.0, everyMonths = 12, everyKm = 15_000.0)
        assertEquals("2027-01-10", GarageCalc.nextDate(m))
        assertEquals(65_000.0, GarageCalc.nextKm(m))
        assertEquals(Tone.GOOD, GarageCalc.badge(m, 55_000.0, today)!!.tone) // faltan 34 días y 10.000 km
        assertEquals(Tone.BAD, GarageCalc.badge(m, 65_200.0, today)!!.tone) // pasado de km aunque no de fecha
        assertEquals(Tone.WARN, GarageCalc.badge(m.copy(lastDate = "2025-12-20"), 55_000.0, today)!!.tone) // toca el 20-dic: en 13 días
        val v = Rec("v", "vehicle", "Coche", date = "2027-07-01", endDate = "2027-01-15", extra = mapOf("tax" to "2027-04-01"))
        val d = AppData(remindersOn = true, records = listOf(v), maintenance = listOf(m))
        val plan = ReminderPlan.plan(d, LocalDateTime(2026, 12, 7, 7, 0))
        val ids = plan.map { it.id }.toSet()
        assertTrue("allthis.garage.v.itv.180" in ids) // ITV 1-jul: 6 meses antes = 2-ene
        assertTrue("allthis.garage.v.seguro.180" !in ids) // ya pasó
        assertTrue("allthis.garage.v.seguro.30" in ids) // 16-dic
        assertTrue(ids.any { it.startsWith("allthis.garage.v.seguro.") })
        assertTrue(ids.any { it.startsWith("allthis.garage.v.m.") }) // mantenimiento por su id
        assertTrue(ids.any { it.startsWith("allthis.garage.v.impuesto-de-circulacion.") })
        // Solo las etapas elegidas.
        val solo = ReminderPlan.plan(d.copy(garageStages = listOf(0)), LocalDateTime(2026, 12, 7, 7, 0)).filter { it.id.startsWith("allthis.garage.") }
        assertTrue(solo.all { it.id.endsWith(".0") })
        assertEquals(4, solo.size)
        // Sin avisos activados no se programa nada.
        assertTrue(ReminderPlan.plan(d.copy(remindersOn = false), LocalDateTime(2026, 12, 7, 7, 0)).none { it.id.startsWith("allthis.garage.") })
    }

    @Test fun repostajeAFinanzasSinDuplicar() {
        val store = Store()
        val vid = store.saveRec(Rec("", "vehicle", "Coche", number = 10_000.0))
        val id = store.saveRefuel(Rec("", "refuel", "Coche", date = "2026-12-01", number = 40.0, amountCents = 6_000, target = 10_400.0, extra = mapOf("vehicle" to vid, "full" to "1")), true, "Coche")
        assertEquals(1, store.data.value.movements.size)
        // Editar el repostaje actualiza el mismo movimiento.
        val r = store.data.value.records.first { it.id == id }
        store.saveRefuel(r.copy(amountCents = 6_500), true, "Coche")
        val m = store.data.value.movements.single()
        assertEquals(6_500, m.cents)
        assertEquals("rec:$id", m.source)
        assertEquals("Transporte", m.category)
        // Los km del coche suben con el repostaje.
        assertEquals(10_400.0, store.data.value.records.first { it.id == vid }.number)
        // Repostaje traído de Android con su movimiento: se enlaza al existente, no se crea otro.
        store.addMovement(4_000, false, "Gasolineras", "Repsol", "2026-11-01")
        val old = store.data.value.movements.last()
        store.saveRefuel(Rec("", "refuel", "Coche", date = "2026-11-01", number = 30.0, amountCents = 4_000, extra = mapOf("vehicle" to vid, "movement" to old.id)), true, "Coche")
        assertEquals(2, store.data.value.movements.size)
        assertEquals("Gasolineras", store.data.value.movements.first { it.id == old.id }.category)
    }

    @Test fun mantenimientoHechoYCostesDelAno() {
        val store = Store()
        val vid = store.saveRec(Rec("", "vehicle", "Coche", number = 60_000.0, extra = mapOf("insuranceCents" to "40000", "taxCents" to "9000")))
        val mid = store.saveMaintenance(Maintenance("", vid, "Aceite", "2026-01-01", 50_000.0, 12, 15_000.0))
        store.maintenanceDone(mid, "2026-12-01", 61_000.0, 12_000, true)
        store.maintenanceDone(mid, "2026-12-01", 61_000.0, 12_000, true) // dos veces el mismo día: un solo movimiento
        val m = store.data.value.maintenance.single()
        assertEquals("2026-12-01", m.lastDate)
        assertEquals(61_000.0, m.lastKm)
        assertEquals(1, store.data.value.movements.size)
        val v = store.data.value.records.first { it.id == vid }
        assertEquals(61_000.0, v.number)
        store.saveRefuel(Rec("", "refuel", "Coche", date = "2026-05-01", number = 40.0, amountCents = 6_000, extra = mapOf("vehicle" to vid)), false, "Coche")
        val costs = GarageCalc.yearCosts(v, GarageCalc.refuels(store.data.value.records, v), store.data.value.maintenance, 2026).toMap()
        assertEquals(mapOf("Combustible" to 6_000L, "Mantenimiento" to 12_000L, "Seguro" to 40_000L, "Impuesto" to 9_000L), costs)
    }

    @Test fun pedidoAFinanzasUnaVez() {
        val store = Store()
        val id = store.saveRec(Rec("", "order", "Auriculares", place = "Tienda", amountCents = 5_999, status = "Recibido", endDate = "2028-12-01"))
        store.recToFinance(id, "Ocio")
        store.recToFinance(id, "Ocio")
        assertEquals(1, store.data.value.movements.size)
        val plan = ReminderPlan.plan(store.data.value.copy(remindersOn = true), LocalDateTime(2026, 12, 7, 7, 0))
        assertTrue(plan.any { it.id == "allthis.warranty.$id.30" })
    }

    // ---------- Compras y Hogar ----------

    @Test fun listaDeLaCompraConPasillosEHistorial() {
        assertEquals("Lácteos y huevos", Shop.aisle("Leche entera"))
        assertEquals("Fruta y verdura", Shop.aisle("Tomates"))
        assertEquals("Limpieza", Shop.aisle("Detergente"))
        assertEquals("Otros", Shop.aisle("Pilas"))
        val store = Store()
        store.addShop("Pilas", "4", "Bebé y mascotas")
        val id = store.data.value.shopping.single().id
        store.toggleShop(id)
        assertEquals("Pilas", store.data.value.shopHistory.single().name)
        // El pasillo elegido se recuerda para la próxima vez.
        assertEquals("Bebé y mascotas", Shop.aisle("pilas", store.data.value.shopHistory))
        // Se sugiere lo comprado que no esté ya pendiente.
        assertEquals(listOf("Pilas"), Shop.suggest("pi", store.data.value))
        store.addShop("Pilas", "", "")
        assertTrue(Shop.suggest("pi", store.data.value).isEmpty())
        assertEquals(0, store.addShopMany(listOf("pilas", " ")))
    }

    @Test fun queCocinarConLaDespensaYMenu() {
        val records = listOf(
            Rec("p1", "pantry", "Huevos"), Rec("p2", "pantry", "Patatas"), Rec("p3", "pantry", "Cebolla", done = true),
            Rec("r1", "recipe", "Tortilla", place = "6 huevos\n4 patatas\n1 cebolla\nSal"),
            Rec("r2", "recipe", "Huevos fritos", place = "2 huevos\n- aceite de oliva"),
            Rec("m1", "meal", "Tortilla", date = "2026-12-08"), Rec("m2", "meal", "Huevos fritos", date = "2026-12-20"),
        )
        val ms = Cook.matches(records)
        assertEquals("Tortilla", ms.first { it.recipe.id == "r1" }.recipe.title)
        assertEquals(listOf("1 cebolla", "Sal"), ms.first { it.recipe.id == "r1" }.missing) // la cebolla está gastada
        assertEquals(listOf("aceite de oliva"), ms.first { it.recipe.id == "r2" }.missing)
        val d = AppData(records = records, shopping = listOf(ShoppingItem("s", "Sal")))
        assertEquals(listOf("1 cebolla"), Cook.missingForMenu(d, LocalDate(2026, 12, 7))) // la sal ya está en la lista; el día 20 queda fuera
        assertEquals("harina trigo", Cook.key("200 g de harina de trigo (fina)"))
    }

    @Test fun suministrosConsumoYPrevision() {
        val l = listOf(
            Rec("1", "supply", "Luz", status = "Luz", date = "2026-10-01", number = 1_000.0, target = 0.15, amountCents = 1_000),
            Rec("2", "supply", "Luz", status = "Luz", date = "2026-11-01", number = 1_310.0),
            Rec("3", "supply", "Luz", status = "Luz", date = "2026-12-01", number = 1_610.0, target = 0.15, amountCents = 1_000),
            Rec("4", "supply", "Agua", status = "Agua", date = "2026-12-01", number = 5.0),
        )
        val f = Supplies.forecast(l).single()
        assertEquals("Luz", f.type)
        assertEquals(10.0, f.perDay, 0.0001) // 610 kWh en 61 días
        // El mes es de 365/12 días (30,42), como `Supplies.monthlyForecast` de Android; antes se usaban 30 días (300 kWh y 55,00 €).
        assertEquals(10.0 * 365 / 12, f.monthlyUnits, 0.0001) // 304,17 kWh
        assertEquals(4_563L + 1_000L, f.monthlyCents) // 304,17 kWh × 0,15 € = 45,625 € → 45,63 € (mitad hacia arriba) + 10 € fijos
        // Contador cambiado: empieza a contar desde la lectura nueva.
        val cambio = l + Rec("5", "supply", "Luz", status = "Luz", date = "2026-12-11", number = 10.0) + Rec("6", "supply", "Luz", status = "Luz", date = "2026-12-21", number = 110.0)
        assertEquals(10.0, Supplies.forecast(cambio).single().perDay, 0.0001)
    }

    // ---------- Copia de Android ----------

    private fun js(v: Any?): JsonElement = when (v) { null -> JsonNull; is JsonElement -> v; is Number -> JsonPrimitive(v); is String -> JsonPrimitive(v); is Boolean -> JsonPrimitive(v); else -> error("$v") }
    private fun table(name: String, cols: List<String>, vararg rows: List<Any?>) =
        JsonObject(mapOf("name" to js(name), "columns" to JsonArray(cols.map(::js)), "rows" to JsonArray(rows.map { JsonArray(it.map(::js)) })))

    @Test fun copiaDeAndroidTraeLosCamposNuevos() {
        val tables = JsonArray(listOf(
            table("fin_categories", listOf("id", "key", "name"), listOf(1, "gasolineras", "Gasolineras"), listOf(2, "suscripciones", "Suscripciones")),
            table("fin_transactions", listOf("id", "amountCents", "type", "status", "merchant", "categoryKey", "note", "occurredAt", "isDemo", "createdAt"),
                listOf(5, -6000, "EXPENSE", "CONFIRMED", "Repsol", "gasolineras", "", 1_796_000_000_000L, 0, 1)),
            table("fin_merchant_rules", listOf("merchantKey", "categoryKey", "updatedAt"), listOf("repsol bilbao", "gasolineras", 1)),
            table("fin_subscriptions", listOf("id", "name", "amountCents", "period", "nextCharge", "status", "note", "isDemo", "createdAt"),
                listOf(1, "Música", 1099, "QUARTERLY", "2026-12-20", "ACTIVE", "", 0, 1)),
            table("fin_subscription_prices", listOf("id", "subscriptionId", "amountCents", "since"), listOf(1, 1, 999, "2025-01-01"), listOf(2, 1, 1099, "2026-06-01")),
            table("fin_loans", listOf("id", "name", "kind", "lender", "principalCents", "ratePpm", "termMonths", "firstPayment", "note", "active", "isDemo", "createdAt"),
                listOf(1, "Casa", "MORTGAGE", "Banco", 10_000_000, 30_000, 360, "2027-01-01", "", 1, 0, 1)),
            table("fin_loan_events", listOf("id", "loanId", "date", "kind", "amountCents", "newRatePpm"), listOf(1, 1, "2028-01-01", "EXTRA_PAYMENT", 500_000, null)),
            table("work_jobs", listOf("id", "company", "position", "weeklyMinutes", "hourlyRateCents", "overtimeRateCents", "nightRateCents", "holidayRateCents", "active", "isDemo", "createdAt"),
                listOf(1, "Hospital", "Enfermera", 2250, 1200, 1800, null, null, 1, 0, 1)),
            table("work_shift_types", listOf("id", "jobId", "name", "startMinute", "endMinute", "breakMinutes"), listOf(1, 1, "Noche", 1320, 360, 30)),
            table("work_days", listOf("id", "jobId", "date", "kind", "shiftTypeId", "startMinute", "endMinute", "breakMinutes", "note"),
                listOf(1, 1, "2026-12-02", "WORK", 1, null, null, 0, ""), listOf(2, 1, "2026-12-03", "VACATION", null, null, null, 0, "")),
            table("work_overtime", listOf("id", "jobId", "date", "minutes", "kind", "compensation", "note", "isDemo", "createdAt"), listOf(1, 1, "2026-12-04", 90, "NIGHT", "PAY", "", 0, 1)),
            table("work_absences", listOf("id", "jobId", "startDate", "endDate", "reason", "customReason", "notes", "isDemo", "createdAt"),
                listOf(1, 1, "2026-12-10", "2026-12-12", "SICK_LEAVE", "", "", 0, 1)),
            table("vehicles", listOf("id", "name", "make", "model", "plate", "energy", "odometerKm", "itvDue", "insurer", "policyNumber", "insuranceRenewal", "insuranceCents", "note", "archived", "isDemo", "createdAt"),
                listOf(1, "Coche", "Seat", "Ibiza", "1234ABC", "DIESEL", 80000, "2027-05-01", "Mutua", "P-1", "2027-02-01", 45000, "", 0, 0, 1)),
            table("vehicle_logs", listOf("id", "vehicleId", "kind", "title", "date", "odometerKm", "quantityMilli", "amountCents", "fullTank", "placeName", "transactionId", "nextDate", "nextKm", "note", "isDemo", "createdAt"),
                listOf(1, 1, "FUEL", "", "2026-12-01", 80000, 40000, 6000, 1, "Repsol", 5, null, null, "", 0, 1),
                listOf(2, 1, "MAINTENANCE", "Aceite", "2026-06-01", 75000, null, 9000, 0, "", null, "2027-06-01", 90000, "", 0, 1)),
            table("shopping_items", listOf("id", "name", "quantity", "category", "purchased", "archived", "isDemo"), listOf(1, "Manzanas", "1 kg", "FRUIT", 0, 0, 0)),
            table("life_records", listOf("id", "kind", "parentId", "title", "person", "tags", "amountCents", "date", "isDemo", "createdAt"),
                listOf(40, "SPLIT_GROUP", null, "Viaje", "", "Yo, Marta", null, "2026-11-01", 0, 1),
                listOf(41, "SPLIT_EXPENSE", 40, "Hotel", "Yo", "", 20000, "2026-11-01", 0, 1),
                listOf(42, "SPLIT_EXPENSE", 40, "Cena", "Marta", "Yo, Marta", 6000, "2026-11-02", 0, 1)),
        ))
        val zip = ByteArrayOutputStream().also { bos ->
            ZipOutputStream(bos).use { z -> z.putNextEntry(ZipEntry("data.json")); z.write(JsonObject(mapOf("tables" to tables)).toString().encodeToByteArray()); z.closeEntry() }
        }.toByteArray()
        val d = AndroidImport.readZip(zip) { "android/$it" }.data

        assertEquals("Repsol", d.movements.single().merchant)
        assertEquals("repsol bilbao", d.merchantRules.single().key)
        assertEquals("Gasolineras", d.merchantRules.single().category)
        val sub = d.records.single { it.kind == "subscription" }
        assertEquals("Trimestre", sub.status)
        assertEquals(999, Subs.priceAt(sub, "2026-01-01"))
        assertEquals(1099, Subs.priceAt(sub, "2026-07-01"))
        val loan = d.records.single { it.kind == "loan" }
        assertEquals("Hipoteca", loan.status)
        assertEquals(3.0, loan.number)
        assertEquals(360.0, loan.target)
        assertEquals(500_000L, loan.entries.single().cents)

        val job = d.jobs.single()
        assertEquals("Hospital · Enfermera", job.name)
        assertEquals(37.5, job.weeklyHours)
        assertEquals(1200L, job.rates.first { it.name == "Normal" }.cents)
        assertNull(job.rates.first { it.name == "Nocturna" }.cents)
        val night = d.workShifts.single { it.id == "a-work_days-1" }
        assertEquals(1320 to 360, night.start to night.end)
        assertEquals(450, WorkCalc.minutes(night))
        assertEquals("Vacaciones", d.workShifts.single { it.id == "a-work_days-2" }.kind)
        assertEquals("Nocturna", d.workShifts.single { it.id == "a-work_overtime-1" }.rate)
        assertEquals(90, WorkCalc.minutes(d.workShifts.single { it.id == "a-work_overtime-1" }))
        val baja = d.workShifts.single { it.id == "a-work_absences-1" }
        assertEquals("Baja" to "2026-12-12", baja.kind to baja.endDate)
        assertTrue(d.records.none { it.kind == "shift" })

        val v = d.records.single { it.kind == "vehicle" }
        assertEquals("Diésel", v.extra["fuel"])
        assertEquals("Mutua", v.extra["insurer"])
        assertEquals("45000", v.extra["insuranceCents"])
        val fuel = d.records.single { it.kind == "refuel" }
        assertEquals(v.id, fuel.extra["vehicle"])
        assertEquals("1", fuel.extra["full"])
        assertEquals("a-fin_transactions-5", fuel.extra["movement"])
        val m = d.maintenance.single()
        assertEquals(v.id, m.vehicleId)
        assertEquals(12, m.everyMonths)
        assertEquals(15_000.0, m.everyKm)

        assertEquals("Fruta y verdura", d.shopping.single().aisle)
        val g = d.splitGroups.single()
        assertEquals(listOf("Yo", "Marta"), g.people)
        assertEquals(2, g.expenses.size)
        assertEquals(listOf(com.allthis.ios.data.Transfer("Marta", "Yo", 7_000)), com.allthis.ios.data.Split.settle(com.allthis.ios.data.Split.balances(g)))

        // Importar dos veces no duplica nada, tampoco lo nuevo.
        val store = Store()
        val first = store.mergeIn(d)
        assertTrue(first > 0)
        assertEquals(0, store.mergeIn(d))
        assertEquals(d.workShifts.size, store.data.value.workShifts.size)
        // El repostaje traído enlaza con su movimiento: pasarlo a Finanzas no crea otro.
        store.saveRefuel(store.data.value.records.single { it.kind == "refuel" }, true, "Coche")
        assertEquals(1, store.data.value.movements.size)
    }
}
