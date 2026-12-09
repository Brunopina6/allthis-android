package com.allthis.ios

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.ClockMath
import com.allthis.ios.data.Days
import com.allthis.ios.data.Time
import com.allthis.ios.data.ClockAction
import com.allthis.ios.data.ExpectedCharges
import com.allthis.ios.data.FlowKind
import com.allthis.ios.data.Forecast
import com.allthis.ios.data.Format
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.Movement
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Rec
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.SpendAnomaly
import com.allthis.ios.data.Store
import com.allthis.ios.data.applySpendFlagPrice
import com.allthis.ios.data.checkFinanceNotices
import com.allthis.ios.data.setForecastBalance
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Revisión de las funciones nuevas de Finanzas y Trabajo (9-dic): cada prueba reproduce un fallo encontrado por los revisores
 * (fallaba antes del arreglo). Datos ficticios.
 */
class FinanzasRevisionTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-fin-revision").toFile().path)
        Biometrics.available = "Face ID"; Biometrics.succeed = true; Biometrics.asked = 0
        NodeLock.lockAll()
    }

    @After fun limpiar() { Biometrics.succeed = true; NodeLock.lockAll() }

    private var n = 0
    private fun mv(cents: Long, date: String, merchant: String = "", income: Boolean = false, category: String = if (income) "Otros" else "Comida",
                   source: String = "", createdAt: Long = n.toLong()) =
        Movement("r${n++}", cents, income, category, "", date, createdAt, source = source, merchant = merchant)

    // ── La cuota del préstamo no se cuenta dos veces ──

    @Test fun laCuotaDelPrestamoNoSeCuentaDosVecesEnLaPrevision() {
        val dic1 = LocalDate(2026, 12, 1)
        // Hipoteca: 12 cuotas de 600 € (sin intereses) el día 5, y el extracto con el cargo del banco esos mismos días.
        val loan = Rec("h", "loan", "Hipoteca", amountCents = 720_000, target = 12.0, date = "2026-09-05", number = 0.0)
        val bank = listOf("2026-09-05", "2026-10-05", "2026-11-05").map { mv(60_000, it, "PRESTAMO HIPOTECARIO 1234", category = "Casa", source = "csv:$it") }
        // Un alquiler parecido (620 € el día 1) no se toma también por la cuota: cada préstamo se queda con el que más se parece.
        val rent = listOf("2026-09-01", "2026-10-01", "2026-11-01").map { mv(62_000, it, "ALQUILER PISO", category = "Casa", source = "csv:a$it") }
        val d = AppData(movements = bank + rent, records = listOf(loan))
        // El recibo se sigue aprendiendo (avisa si falta), pero en la previsión solo cuenta la cuota del préstamo.
        assertTrue(ExpectedCharges.active(d, dic1).any { it.key == "g:prestamo hipotecario" })
        val r = Forecast.build(d, dic1)
        val dia5 = r.items.filter { it.date == LocalDate(2026, 12, 5) }
        assertEquals(listOf(FlowKind.LOAN), dia5.map { it.kind }, dia5.toString())
        assertEquals(-60_000, dia5.sumOf { it.cents })
        assertEquals(listOf(FlowKind.BILL to -62_000L), r.items.filter { it.date == dic1 }.map { it.kind to it.cents })
        val p = assertNotNull(r.pace)
        assertEquals(122_000, p.fixedPending)
        assertEquals(0, p.variableDaily) // los cargos del banco tampoco entran en el día a día
        // Si el banco ya ha cargado la cuota de diciembre (el día 3), no se resta otra vez.
        val early = Forecast.build(d.copy(movements = d.movements + mv(60_000, "2026-12-03", "PRESTAMO HIPOTECARIO 1234", category = "Casa", source = "csv:d")),
            LocalDate(2026, 12, 4))
        assertTrue(early.items.none { it.date == LocalDate(2026, 12, 5) }, early.items.toString())
        assertTrue(early.items.any { it.kind == FlowKind.LOAN && it.date == LocalDate(2027, 1, 5) })
    }

    // ── Una subida de precio se marca una sola vez ──

    @Test fun unaSubidaDePrecioNoSeVuelveAMarcarConLosCobrosSiguientes() {
        val sub = Rec("mov", "subscription", "Movistar", amountCents = 5_000, status = "Mes", date = "2026-12-20")
        val charges = listOf("2026-08-20" to 5_000L, "2026-09-20" to 5_000L, "2026-10-20" to 5_000L, "2026-11-20" to 5_450L)
            .map { (d, c) -> mv(c, d, "MOVISTAR", category = "Casa", source = "csv:$d") }
        val store = Store().apply { update { AppData(movements = charges, records = listOf(sub)) } }
        val f = SpendAnomaly.priceRises(store.data.value, LocalDate(2026, 12, 9)).single()
        store.applySpendFlagPrice(f)
        // Diciembre, enero y febrero cobran el precio nuevo: no es otra subida.
        listOf("2026-12-20", "2027-01-20", "2027-02-20").forEach { day ->
            store.update { it.copy(movements = it.movements + mv(5_450, day, "MOVISTAR", category = "Casa", source = "csv:$day")) }
            val today = Days.parse(day)!!.plus(1, DateTimeUnit.DAY)
            assertTrue(SpendAnomaly.priceRises(store.data.value, today).isEmpty(), "$day: " + SpendAnomaly.priceRises(store.data.value, today).map { it.text })
        }
        // Sin suscripción guardada (recibo habitual) tampoco.
        val sinSub = AppData(movements = store.data.value.movements)
        assertTrue(SpendAnomaly.priceRises(sinSub, LocalDate(2027, 2, 21)).isEmpty())
        // Una subida nueva sí se marca.
        store.update { it.copy(movements = it.movements + mv(5_900, "2027-03-20", "MOVISTAR", category = "Casa", source = "csv:m")) }
        assertEquals(1, SpendAnomaly.priceRises(store.data.value, LocalDate(2027, 3, 21)).size)
    }

    // ── Semana rara: hacen falta 5 semanas con gasto ──

    @Test fun semanaRaraNecesitaCincoSemanasConGasto() {
        val today = LocalDate(2026, 12, 9)
        val ws = ClockMath.weekStart(today)
        // Ropa: 50 € en semanas alternas (la −1 en dos compras de 25 €): 5 movimientos, solo 4 semanas con gasto.
        val ropa = listOf(3, 5, 7).map { mv(5_000, ws.plus(-7 * it + 1, DateTimeUnit.DAY).toString(), "TIENDA $it", category = "Ropa") } +
            listOf(mv(2_500, ws.plus(-6, DateTimeUnit.DAY).toString(), "TIENDA A", category = "Ropa"), mv(2_500, ws.plus(-5, DateTimeUnit.DAY).toString(), "TIENDA B", category = "Ropa"))
        val ahora = mv(5_000, today.toString(), "TIENDA C", category = "Ropa")
        assertTrue(SpendAnomaly.categoryWeek(AppData(movements = ropa + ahora), today).isEmpty())
    }

    // ── El aviso del informe del día 1 no se pierde si se abre AllThis antes de la hora ──

    @Test fun elAvisoDelInformeDelDiaUnoSigueSiSeAbreAntesDeLaHora() {
        val d = AppData(monthReportNotice = true, reminderHour = 9, remindersOn = true)
        val r = Forecast.reminders(d, LocalDateTime(2026, 12, 1, 8, 0)).filter { it.title.endsWith("en AllThis") }
        assertEquals(listOf(LocalDateTime(2026, 12, 1, 9, 0) to "Tu noviembre en AllThis", LocalDateTime(2027, 1, 1, 9, 0) to "Tu diciembre en AllThis"),
            r.map { it.at to it.title })
        assertTrue(ReminderPlan.plan(d, LocalDateTime(2026, 12, 1, 8, 0)).any { it.title == "Tu noviembre en AllThis" })
        // Pasada la hora, solo el del mes que viene.
        assertEquals(listOf("Tu diciembre en AllThis"), ReminderPlan.plan(d, LocalDateTime(2026, 12, 1, 10, 0)).filter { it.title.endsWith("en AllThis") }.map { it.title })
    }

    // ── Con Finanzas protegida, el título del aviso tampoco enseña el comercio ──

    @Test fun conFinanzasProtegidaLosAvisosNoEnsenanElComercio() {
        val dic9 = LocalDate(2026, 12, 9)
        val luz = listOf("2026-09-05" to 5_500L, "2026-10-06" to 6_400L, "2026-11-04" to 6_000L).map { (d, c) -> mv(c, d, "IBERDROLA CLIENTES", category = "Casa") }
        val alquiler = listOf("2026-09-01", "2026-10-01", "2026-11-02", "2026-12-01").map { mv(70_000, it, "ALQUILER PISO", category = "Casa") }
        val store = Store().apply { update { AppData(movements = luz + alquiler + mv(2_000, "2026-12-07", "FARMACIA", source = "csv:x"), remindersOn = true, reminderHour = 9) } }
        val now = LocalDateTime(dic9, LocalTime(8, 0))
        assertTrue(store.checkFinanceNotices(dic9, Time.millis(now)).any { it.title.contains("Iberdrola") })
        val open = ReminderPlan.plan(store.data.value, now).filter { it.id.contains(".fin.") }
        assertTrue(open.any { it.title.contains("Iberdrola") } && open.any { it.title.contains("Alquiler") }, open.map { it.title }.toString())
        val locked = ReminderPlan.plan(store.data.value.copy(lockedNodes = listOf("finance.main")), now).filter { it.id.contains(".fin.") }
        assertEquals(open.size, locked.size)
        assertTrue(locked.none { it.title.contains("Iberdrola") || it.title.contains("Alquiler") || it.body.contains("Iberdrola") || it.body.contains("Alquiler") },
            locked.map { it.title + " | " + it.body }.toString())
        assertTrue(locked.all { it.title == "Finanzas" })
    }

    // ── Suscripciones cobradas por el banco: no cuentan en el día a día ni dos veces este mes ──

    @Test fun laSuscripcionCobradaPorElBancoNoCuentaDosVeces() {
        val dic9 = LocalDate(2026, 12, 9)
        val sub = Rec("mov", "subscription", "Movistar", amountCents = 5_000, status = "Mes", date = "2026-08-10")
        val bank = listOf("2026-09-10", "2026-10-10", "2026-11-10").map { mv(5_000, it, "MOVISTAR", category = "Casa", source = "csv:$it") } +
            mv(5_000, "2026-12-08", "MOVISTAR", category = "Casa", source = "csv:dic")
        val cafe = (0 until 100).map { mv(1_000, dic9.plus(-it, DateTimeUnit.DAY).toString()) }
        val r = Forecast.build(AppData(movements = bank + cafe, records = listOf(sub)), dic9)
        assertEquals(1_000, r.pace!!.variableDaily)
        // El cobro de diciembre ya llegó por el banco (el 8): el del día 10 no se resta otra vez; el de enero, sí.
        val subs = r.items.filter { it.kind == FlowKind.SUBSCRIPTION }.map { it.date }
        assertEquals(listOf(LocalDate(2027, 1, 10)), subs)
    }

    // ── Saldo de 0 € o en números rojos ──

    @Test fun elSaldoPuedeSerCeroONegativo() {
        assertEquals(-12_000, Forecast.parseBalance("-120"))
        assertEquals(-12_050, Forecast.parseBalance("−120,50"))
        assertEquals(0, Forecast.parseBalance("0"))
        assertEquals(0, Forecast.parseBalance("0,00"))
        assertEquals(50_000, Forecast.parseBalance("500"))
        assertNull(Forecast.parseBalance("-")); assertNull(Forecast.parseBalance("abc")); assertNull(Forecast.parseBalance(""))
        val today = LocalDate(2026, 12, 15)
        val r = Forecast.build(AppData(forecastBalanceCents = -12_000, forecastBalanceDate = today.toString()), today)
        assertEquals(-12_000, r.balanceToday)
    }

    @Test fun pantallaGuardaUnSaldoEnNumerosRojos() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Forecast) }
        rule.waitForIdle()
        rule.onNodeWithTag("prevision-saldo").performTextInput("120")
        rule.onNodeWithTag("prevision-saldo-negativo").performClick()
        rule.onNodeWithTag("prevision-guardar-saldo").performClick()
        rule.waitForIdle()
        assertEquals(-12_000, store.data.value.forecastBalanceCents)
        rule.onNode(hasText("Saldo estimado hoy: −120,00 €") and hasAnyAncestor(hasTestTag("prevision-saldo-tarjeta"))).assertExists()
        // Y uno de 0 €.
        rule.onNodeWithTag("prevision-saldo-negativo").performClick()
        rule.onNodeWithTag("prevision-saldo").performTextClearance()
        rule.onNodeWithTag("prevision-saldo").performTextInput("0")
        rule.onNodeWithTag("prevision-guardar-saldo").performClick()
        rule.waitForIdle()
        assertEquals(0, store.data.value.forecastBalanceCents)
    }

    // ── Lo apuntado el mismo día después de escribir el saldo se resta ──

    @Test fun elGastoDelMismoDiaDespuesDelSaldoSeResta() {
        val store = Store()
        val dic15 = LocalDate(2026, 12, 15)
        store.update { it.copy(movements = listOf(mv(3_000, "2026-12-15", createdAt = 1L))) } // antes del saldo: ya estaba en el banco
        store.setForecastBalance(50_000, dic15)
        val at = store.data.value.forecastBalanceAt
        assertTrue(at > 0)
        store.update { it.copy(movements = it.movements + mv(5_000, "2026-12-15", createdAt = at + 1)) }
        assertEquals(45_000, Forecast.balanceToday(store.data.value, dic15))
        assertEquals(45_000, Forecast.balanceToday(store.data.value, dic15.plus(1, DateTimeUnit.DAY)))
        // Un saldo de antes de esta versión (sin hora) se comporta como antes.
        assertEquals(50_000, Forecast.balanceToday(store.data.value.copy(forecastBalanceAt = 0), dic15))
    }

    // ── El enlace de fichar respeta Face ID de Fichaje ──

    @Test fun elEnlaceDeFicharPideFaceIdSiFichajeEstaProtegido() {
        Biometrics.succeed = false
        val store = Store().apply { update { it.copy(lockedNodes = listOf("work.clock")) } }
        rule.setContent { AllThisIosApp(store, Screen.Incoming(Incoming.Clock(ClockAction.IN, System.nanoTime()))) }
        rule.waitForIdle()
        rule.onNodeWithTag("nodo-bloqueado").assertExists()
        assertTrue(store.data.value.clock.isEmpty())
        assertTrue(Biometrics.asked > 0)
        // Con Face ID correcto, ficha.
        Biometrics.succeed = true
        rule.onNodeWithTag("desbloquear-nodo").performClick()
        rule.waitUntil(5_000) { store.data.value.clock.isNotEmpty() }
        rule.waitForIdle()
        rule.onNodeWithTag("fichar-hecho").assertExists()
    }
}
