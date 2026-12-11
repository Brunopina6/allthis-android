package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.BankCsv
import com.allthis.ios.data.ChargeState
import com.allthis.ios.data.ClockAction
import com.allthis.ios.data.ClockEntry
import com.allthis.ios.data.ClockMath
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.ExpectedCharges
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.FinMath
import com.allthis.ios.data.FlagKind
import com.allthis.ios.data.FlowKind
import com.allthis.ios.data.Forecast
import com.allthis.ios.data.Format
import com.allthis.ios.data.HomeLogic
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.Job
import com.allthis.ios.data.MonthReports
import com.allthis.ios.data.MoveKind
import com.allthis.ios.data.Movement
import com.allthis.ios.data.PdfRender
import com.allthis.ios.data.Rec
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.SpendAnomaly
import com.allthis.ios.data.Store
import com.allthis.ios.data.SubMath
import com.allthis.ios.data.Subs
import com.allthis.ios.data.Time
import com.allthis.ios.data.WorkShift
import com.allthis.ios.data.applySpendFlagPrice
import com.allthis.ios.data.checkFinanceNotices
import com.allthis.ios.data.clockByLink
import com.allthis.ios.data.setExpectedMuted
import com.allthis.ios.data.setForecastBalance
import com.allthis.ios.data.undoClockLink
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Funciones nuevas de Finanzas y Trabajo (9-dic): recibos habituales y los que faltan, previsión del mes y de 60 días, gastos fuera
 * de lo normal y subidas de precio, fichar con un enlace de Atajos y el informe del mes con su CSV y su PDF. Datos ficticios.
 */
class FuncionesFinanzasTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-funciones-fin").toFile().path)
        PdfRender.fail = false; PdfRender.last = null; BackupFiles.lastShared = null; FileIo.sharedBytes = null; Clipboard.text = null
    }

    private fun abrir(store: Store, start: Screen): Store {
        rule.setContent { AllThisIosApp(store, start) }
        rule.waitForIdle()
        return store
    }

    private fun go(tag: String): SemanticsNodeInteraction {
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag(tag))
        return rule.onNodeWithTag(tag)
    }

    /** En las pantallas con Column desplazable (sin lista perezosa). */
    private fun to(tag: String): SemanticsNodeInteraction = rule.onNodeWithTag(tag).performScrollTo()

    private fun text(tag: String): String =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""

    private var n = 0
    private fun mv(cents: Long, date: String, merchant: String = "", income: Boolean = false, category: String = if (income) "Otros" else "Comida",
                   note: String = "", source: String = "", demo: Boolean = false, kind: String = "") =
        Movement("m${n++}", cents, income, category, note, date, n.toLong(), source = source, merchant = merchant, isDemo = demo, kind = kind)

    private fun nomina(date: String, cents: Long = 150_000) = mv(cents, date, income = true, category = "Nómina", note = "Nómina")

    // ───────────── Recibos y nómina que todavía no aparecen ─────────────

    private val dic9 = LocalDate(2026, 12, 9)

    private fun recibos(): List<Movement> = listOf(
        nomina("2026-09-28"), nomina("2026-10-28"), nomina("2026-11-27"),
        mv(5_500, "2026-09-05", "IBERDROLA CLIENTES", category = "Casa"), mv(6_400, "2026-10-06", "IBERDROLA CLIENTES", category = "Casa"),
        mv(6_000, "2026-11-04", "IBERDROLA CLIENTES", category = "Casa"),
        // Endesa: un mes casi el triple (fuera del ±40 %): no es un recibo fijo.
        mv(3_000, "2026-09-10", "ENDESA", category = "Casa"), mv(9_000, "2026-10-10", "ENDESA", category = "Casa"), mv(3_000, "2026-11-10", "ENDESA", category = "Casa"),
        // Mercadona: varias veces al mes, no es un recibo.
        mv(4_000, "2026-10-02", "MERCADONA"), mv(3_000, "2026-10-09", "MERCADONA"), mv(5_000, "2026-11-02", "MERCADONA"), mv(4_500, "2026-11-12", "MERCADONA"),
        mv(4_100, "2026-09-03", "MERCADONA"), mv(4_400, "2026-09-20", "MERCADONA"),
        // De ejemplo: nunca cuentan.
        mv(1_299, "2026-09-15", "NETFLIX", demo = true), mv(1_299, "2026-10-15", "NETFLIX", demo = true), mv(1_299, "2026-11-15", "NETFLIX", demo = true),
    )

    @Test fun detectaLaNominaYLosRecibosFijosConSuDiaEImporte() {
        val d = AppData(movements = recibos())
        val found = ExpectedCharges.detect(d, dic9)
        assertEquals(listOf(ExpectedCharges.PAYROLL, "g:iberdrola clientes"), found.map { it.key })
        val nom = found[0]
        assertEquals(28, nom.day); assertEquals(150_000, nom.typicalCents); assertTrue(nom.income); assertEquals("la nómina", nom.what)
        val luz = found[1]
        assertEquals(5, luz.day); assertEquals(6_000, luz.typicalCents); assertEquals("Iberdrola Clientes", luz.label)
        // Con una nómina guardada en Trabajo, manda su neto.
        val conNomina = d.copy(records = listOf(Rec("p", "payslip", "Noviembre 2026", amountCents = 152_340, date = "2026-11-27")))
        assertEquals(152_340, ExpectedCharges.detect(conNomina, dic9).first().typicalCents)
        // Una suscripción ya guardada no sale como recibo (la previsión la cuenta aparte).
        val conSub = d.copy(records = listOf(Rec("s", "subscription", "Iberdrola clientes", amountCents = 6_000, status = "Mes", date = "2026-12-05")))
        assertEquals(listOf(ExpectedCharges.PAYROLL), ExpectedCharges.detect(conSub, dic9).map { it.key })
    }

    @Test fun faltaSoloSiHayExtractoPosteriorYSeAvisaUnaVez() {
        val store = Store().apply { update { AppData(movements = recibos(), remindersOn = true) } }
        val luz = ExpectedCharges.active(store.data.value, dic9).first { !it.income }
        // Sin extracto importado después del día 5 no se puede saber.
        val sinExtracto = ExpectedCharges.status(store.data.value, luz, dic9)
        assertEquals(ChargeState.UNCHECKED, sinExtracto.state)
        assertTrue(sinExtracto.text.contains("importa el extracto para comprobarlo"), sinExtracto.text)
        assertTrue(store.checkFinanceNotices(dic9).isEmpty())
        // Con un movimiento del extracto del día 7, sí falta.
        store.update { it.copy(movements = it.movements + mv(2_000, "2026-12-07", "FARMACIA", source = "csv:x")) }
        val falta = ExpectedCharges.status(store.data.value, luz, dic9)
        assertEquals(ChargeState.MISSING, falta.state)
        assertEquals("Aún no aparece el recibo de Iberdrola Clientes de diciembre; suele cargarse el 5.", falta.text)
        // La nómina del 28 aún no toca.
        assertEquals(ChargeState.UPCOMING, ExpectedCharges.status(store.data.value, ExpectedCharges.active(store.data.value, dic9).first(), dic9).state)
        // Se avisa una sola vez y el aviso llega a iOS (con la sección protegida, sin el texto).
        val fresh = store.checkFinanceNotices(dic9)
        assertEquals(listOf("Falta el recibo de Iberdrola Clientes"), fresh.map { it.title })
        assertTrue(store.checkFinanceNotices(dic9).isEmpty())
        val plan = ReminderPlan.plan(store.data.value, Format.nowLocal())
        assertTrue(plan.any { it.title == "Falta el recibo de Iberdrola Clientes" && it.body == falta.text }, plan.map { it.title }.toString())
        val locked = ReminderPlan.plan(store.data.value.copy(lockedNodes = listOf("finance.main")), Format.nowLocal())
        assertFalse(locked.any { it.body == falta.text })
        // Cuando llega, ya no falta.
        store.update { it.copy(movements = it.movements + mv(6_100, "2026-12-08", "IBERDROLA CLIENTES", category = "Casa", source = "csv:y")) }
        assertEquals(ChargeState.ARRIVED, ExpectedCharges.status(store.data.value, luz, dic9).state)
    }

    @Test fun silenciarUnReciboQuitaSusAvisosYNoBorraNada() {
        val store = Store().apply { update { AppData(movements = recibos() + mv(2_000, "2026-12-07", "FARMACIA", source = "csv:x")) } }
        val before = store.data.value.movements
        store.setExpectedMuted("g:iberdrola clientes", true)
        assertEquals(listOf(ExpectedCharges.PAYROLL), ExpectedCharges.active(store.data.value, dic9).map { it.key })
        assertTrue(store.checkFinanceNotices(dic9).isEmpty())
        assertEquals(before, store.data.value.movements)
        store.setExpectedMuted("g:iberdrola clientes", false)
        assertEquals(2, ExpectedCharges.active(store.data.value, dic9).size)
    }

    @Test fun avisaElDiaAntesDeUnCargoGrande() {
        val alquiler = listOf("2026-09-01", "2026-10-01", "2026-11-02", "2026-12-01").map { mv(70_000, it, "ALQUILER PISO", category = "Casa") }
        val d = AppData(movements = alquiler, reminderHour = 9)
        val r = Forecast.reminders(d, LocalDateTime(dic9, LocalTime(8, 0)))
        // El de diciembre ya llegó: el próximo es el 1 de enero; se avisa el 31 a las 9.
        val pre = r.single { it.title.startsWith("Mañana se cargará") }
        assertEquals("Mañana se cargará Alquiler Piso", pre.title)
        assertEquals(LocalDateTime(2026, 12, 31, 9, 0), pre.at)
        // Un recibo pequeño (60 €) no avisa el día antes.
        assertTrue(Forecast.reminders(AppData(movements = recibos()), LocalDateTime(dic9, LocalTime(8, 0))).none { it.title.startsWith("Mañana") })
    }

    // ───────────── Previsión del mes y de 60 días ─────────────

    private val dic15 = LocalDate(2026, 12, 15)

    /** 100 días con 10 € de café, la nómina de 1.500 € el 28, una suscripción de 10 € el 20, un préstamo y una paga extra en diciembre. */
    private fun prevision(extra: List<Movement> = emptyList()): AppData {
        val cafe = (0 until 100).map { mv(1_000, dic15.plus(-it, DateTimeUnit.DAY).toString(), note = "Café") }
        return AppData(
            movements = cafe + listOf(nomina("2026-09-28"), nomina("2026-10-28"), nomina("2026-11-28")) + extra +
                mv(99_900, dic15.toString(), "CAPRICHO", demo = true),
            records = listOf(
                Rec("s", "subscription", "Gimnasio", amountCents = 1_000, status = "Mes", date = "2026-11-20"),
                Rec("L", "loan", "Coche", amountCents = 1_200_000, target = 12.0, date = "2027-01-05", number = 0.0),
            ),
            jobs = listOf(Job("j", "Taller", extraPayMonths = listOf(12))),
        )
    }

    @Test fun previsionDelMesYCuantoQuedaAlDia() {
        val r = Forecast.build(prevision(), dic15)
        val p = assertNotNull(r.pace)
        assertEquals(15_000, p.spentSoFar) // el de ejemplo no cuenta
        assertEquals(1_000, p.variableDaily)
        assertEquals(1_000, p.fixedPending) // el gimnasio del 20
        assertEquals(32_000, p.projected)
        assertEquals(30_500, p.average) // octubre y noviembre (septiembre empezó el día 7: incompleto)
        assertFalse(p.over)
        assertEquals(LocalDate(2026, 12, 28), r.payday)
        assertEquals(10_077, r.perDay) // (1.500 − 180 − 10) / 13 días
        // 0.16: primero, con cuánto acaba el mes (sin saldo: la nómina y la paga extra previstas menos lo que se gastará).
        assertEquals(listOf("Sin saldo escrito: este mes entrarán unos 3.000 € y saldrán unos 320 €, así que previsiblemente acabarás el mes con unos " +
            "2.680 € más de lo que tenías al empezarlo. Es una estimación.",
            "Si sigues así acabarás el mes gastando 320 € (tu media: 305 €).", "Te quedan unos 101 € al día hasta la nómina del 28."), Forecast.sentences(r))
        // Línea de tiempo: suscripción, nómina, paga extra (estimada) y cuotas del préstamo.
        assertTrue(r.items.any { it.kind == FlowKind.SUBSCRIPTION && it.date == LocalDate(2026, 12, 20) && it.cents == -1_000L })
        assertTrue(r.items.any { it.kind == FlowKind.INCOME && it.date == LocalDate(2026, 12, 28) && it.cents == 150_000L })
        assertTrue(r.items.any { it.kind == FlowKind.EXTRA_PAY && it.estimated && it.label == "Paga extra · Taller" })
        assertEquals(listOf(LocalDate(2027, 1, 5), LocalDate(2027, 2, 5)), r.items.filter { it.kind == FlowKind.LOAN }.map { it.date })
        assertEquals(-100_000, r.items.first { it.kind == FlowKind.LOAN }.cents)
        assertTrue(r.items.all { it.date >= dic15 && it.date <= dic15.plus(59, DateTimeUnit.DAY) })
        // Sin saldo no hay curva ni día más justo.
        assertNull(r.balanceToday); assertNull(r.lowest)
        // En el Inicio, la tarjeta de finanzas lleva la previsión.
        assertEquals(Forecast.sentences(r), HomeLogic.finance(prevision(), dic15)!!.forecast)
    }

    @Test fun conElSaldoDiceQueDiaVasMasJusta() {
        val store = Store().apply { update { prevision() } }
        store.setForecastBalance(50_000, dic15)
        val r = Forecast.build(store.data.value, dic15)
        assertEquals(50_000, r.balanceToday)
        assertEquals(LocalDate(2026, 12, 27) to 37_000L, r.lowest)
        assertEquals(3_769, r.perDay) // (500 − 10) / 13
        assertEquals(Forecast.DAYS, r.curve.size)
        // Un saldo de días atrás se pone al día con lo apuntado desde entonces.
        store.setForecastBalance(50_000, dic15.plus(-2, DateTimeUnit.DAY))
        assertEquals(48_000, Forecast.balanceToday(store.data.value, dic15))
        store.setForecastBalance(null, dic15)
        assertNull(store.data.value.forecastBalanceCents)
    }

    @Test fun avisaUnaVezSiVasCaminoDePasarte() {
        val store = Store().apply { update { prevision(listOf(mv(20_000, "2026-12-10", "VIAJE", category = "Ocio"))) } }
        assertTrue(Forecast.build(store.data.value, dic15).pace!!.over)
        val fresh = store.checkFinanceNotices(dic15)
        assertEquals(listOf("Previsión del mes"), fresh.map { it.title })
        assertTrue(fresh.single().body.startsWith("Vas camino de pasarte"))
        assertTrue(store.checkFinanceNotices(dic15).isEmpty())
        // A principio de mes todavía no se avisa.
        val s2 = Store().apply { update { prevision(listOf(mv(20_000, "2026-12-02", "VIAJE", category = "Ocio"))) } }
        assertTrue(s2.checkFinanceNotices(LocalDate(2026, 12, 5)).none { it.title == "Previsión del mes" })
    }

    @Test fun sinHistorialNoHayPrevisionNiFrases() {
        val r = Forecast.build(AppData(movements = listOf(mv(1_000, dic15.toString()))), dic15)
        assertNull(r.pace); assertNull(r.perDay)
        assertTrue(Forecast.sentences(r).isEmpty())
    }

    // ───────────── Gastos fuera de lo normal y subidas de precio ─────────────

    @Test fun gastoRaroEnUnComercioYSemanaRaraEnUnaCategoria() {
        val prev = listOf("2026-10-20", "2026-10-27", "2026-11-03", "2026-11-10", "2026-11-17", "2026-11-24").map { mv(4_500, it, "MERCADONA") }
        val big = mv(14_200, "2026-12-08", "MERCADONA")
        val d = AppData(movements = prev + big)
        val f = assertNotNull(SpendAnomaly.forMovement(d, big))
        assertEquals("Mercadona 142,00 €: el triple de lo que sueles gastar allí (unos 45 €).", f.text)
        assertEquals("m:${big.id}", f.key)
        // Con 4 compras anteriores no se sabe qué es lo normal; las de ejemplo no cuentan.
        assertNull(SpendAnomaly.forMovement(AppData(movements = prev.drop(2) + big), big))
        assertNull(SpendAnomaly.forMovement(AppData(movements = prev.map { it.copy(isDemo = true) } + big), big))
        // Vista previa del extracto: el mismo cargo aún sin importar.
        assertEquals(f.text, SpendAnomaly.forCandidate(AppData(movements = prev), "COMPRA TARJ. MERCADONA 2345", -14_200, "2026-12-08")!!.replace("Compra Tarj. Mercadona", "Mercadona"))
        assertNull(SpendAnomaly.forCandidate(AppData(movements = prev), "MERCADONA", -4_800, "2026-12-08"))
        // Semana: 8 semanas con 40 € en ocio y esta con 95 €.
        val ws = ClockMath.weekStart(dic9)
        val ocio = (1..8).map { mv(4_000, ws.plus(-7 * it + 2, DateTimeUnit.DAY).toString(), "CINES $it", category = "Ocio") }
        val ahora = listOf(mv(5_000, ws.toString(), "BOLERA", category = "Ocio"), mv(4_500, dic9.toString(), "CONCIERTO", category = "Ocio"))
        val w = SpendAnomaly.categoryWeek(AppData(movements = ocio + ahora), dic9)
        assertEquals(listOf("Esta semana llevas 95 € en ocio; lo normal son 40 €."), w.map { it.text })
        assertEquals(FlagKind.CATEGORY_WEEK, w.single().kind)
    }

    @Test fun subidaDePrecioDeUnaSuscripcionSeActualizaConUnToque() {
        val sub = Rec("mov", "subscription", "Movistar", amountCents = 5_000, status = "Mes", date = "2026-12-20")
        val charges = listOf("2026-08-20" to 5_000L, "2026-09-20" to 5_000L, "2026-10-20" to 5_000L, "2026-11-20" to 5_450L)
            .map { (d, c) -> mv(c, d, "MOVISTAR", category = "Casa", source = "csv:$d") }
        val store = Store().apply { update { AppData(movements = charges, records = listOf(sub)) } }
        val rises = SpendAnomaly.priceRises(store.data.value, dic9)
        val f = rises.single()
        assertEquals("Movistar te cobra 4,50 € más que antes (+9 %): 54,50 € frente a 50,00 €.", f.text)
        assertEquals("mov", f.subId); assertEquals(5_450, f.newPriceCents)
        // Sale en las marcas de noviembre (y no como «gasto raro»).
        assertEquals(listOf(f.key), SpendAnomaly.ofMonth(store.data.value, 2026, 11, dic9).map { it.key })
        store.applySpendFlagPrice(f)
        val r = store.data.value.records.single()
        assertEquals(5_450, r.amountCents)
        assertEquals(5_450, Subs.priceAt(r, "2026-11-20")); assertEquals(5_000, Subs.priceAt(r, "2026-10-20"))
        assertTrue(SpendAnomaly.ofMonth(store.data.value, 2026, 11, dic9).isEmpty())
        // Sin historial, frente al precio guardado.
        val solo = AppData(movements = listOf(mv(1_199, "2026-12-01", "SPOTIFY", category = "Suscripciones", source = "csv:s")),
            records = listOf(Rec("sp", "subscription", "Spotify", amountCents = 1_099, status = "Mes", date = "2027-01-01")))
        val s = SpendAnomaly.priceRises(solo, dic9).single()
        assertTrue(s.text.startsWith("Spotify te cobra 1,00 € más que el precio que tienes apuntado (+9 %)"), s.text)
        // En pausa no se mira.
        assertTrue(SpendAnomaly.priceRises(solo.copy(records = solo.records.map { it.copy(extra = mapOf("paused" to "1")) }), dic9).isEmpty())
        assertFalse(SubMath.counts(solo.records.single().copy(extra = mapOf("paused" to "1"))))
    }

    // ───────────── Fichar con Atajos ─────────────

    @Test fun enlaceDeFichar() {
        assertEquals(Incoming.Clock(ClockAction.IN), IncomingLinks.parse("allthis://fichar?accion=entrada"))
        assertEquals(Incoming.Clock(ClockAction.OUT), IncomingLinks.parse("allthis://clock?action=out"))
        assertEquals(Incoming.Clock(ClockAction.PAUSE), IncomingLinks.parse("allthis://fichar?accion=pausa"))
        assertEquals(Incoming.Clock(ClockAction.TOGGLE), IncomingLinks.parse("allthis://fichar"))
        assertIs<Incoming.Invalid>(IncomingLinks.parse("allthis://fichar?accion=borrar"))
        // El que llega de iOS lleva la hora a la que llegó (dos enlaces iguales no se confunden).
        assertTrue(IncomingLinks.handle("allthis://fichar?accion=salida"))
        val p = IncomingLinks.pending.value as Incoming.Clock
        assertEquals(ClockAction.OUT, p.action); assertTrue(p.receivedAt > 0)
        IncomingLinks.consume()
        // Enlace para LiveContainer: lleva dentro el de AllThis.
        assertTrue(IncomingLinks.viaLiveContainer("allthis://fichar?accion=entrada").startsWith("livecontainer://open-url?url="))
    }

    @Test fun ficharEntradaSalidaYPausaConLasReglas() {
        val store = Store()
        val t0 = 1_797_000_000_000L
        val e = store.clockByLink(ClockAction.IN, t0)
        assertTrue(e.done); assertTrue(e.text.startsWith("Entrada fichada a las ${Time.hhmm(t0)}"))
        // Una entrada repetida no hace nada.
        val again = store.clockByLink(ClockAction.IN, t0 + 60_000)
        assertFalse(again.done); assertTrue(again.text.startsWith("Ya estabas dentro"))
        assertEquals(1, store.data.value.clock.size)
        // Una salida a menos de 2 minutos se ignora.
        assertFalse(store.clockByLink(ClockAction.OUT, t0 + 90_000).done)
        // Pausa de 30 minutos: mientras dura no cuenta como trabajado.
        assertTrue(store.clockByLink(ClockAction.PAUSE, t0 + 4 * 3_600_000).done)
        assertEquals(4 * 60L, ClockMath.worked(store.data.value.clock.single(), t0 + 4 * 3_600_000 + 40 * 60_000))
        val end = store.clockByLink(ClockAction.PAUSE, t0 + 4 * 3_600_000 + 30 * 60_000)
        assertEquals("Pausa terminada a las ${Time.hhmm(t0 + 4 * 3_600_000 + 30 * 60_000)} (30 min).", end.text)
        assertEquals(30, store.data.value.clock.single().pauseMinutes)
        // Alternar con la entrada abierta ficha la salida.
        val out = store.clockByLink(ClockAction.TOGGLE, t0 + 8 * 3_600_000)
        assertTrue(out.done); assertTrue(out.text.contains("7 h 30 min trabajadas"), out.text)
        assertEquals(t0 + 8 * 3_600_000, store.data.value.clock.single().end)
        // Deshacer la salida la deja abierta otra vez; deshacer una entrada la quita.
        assertTrue(store.undoClockLink(out))
        assertNull(store.data.value.clock.single().end)
        // Salir con una pausa abierta la cierra.
        store.clockByLink(ClockAction.PAUSE, t0 + 9 * 3_600_000)
        val out2 = store.clockByLink(ClockAction.OUT, t0 + 9 * 3_600_000 + 15 * 60_000)
        assertTrue(out2.text.contains("La pausa abierta se ha cerrado (15 min)"), out2.text)
        assertEquals(45, store.data.value.clock.single().pauseMinutes)
        // Sin entrada abierta, ni salida ni pausa.
        assertFalse(store.clockByLink(ClockAction.OUT, t0 + 10 * 3_600_000).done)
        assertFalse(store.clockByLink(ClockAction.PAUSE, t0 + 10 * 3_600_000).done)
        // Corregido a mano después: «Deshacer» lo respeta.
        val e2 = store.clockByLink(ClockAction.IN, t0 + 20 * 3_600_000)
        store.saveClock(e2.after!!.copy(note = "corregido"))
        assertFalse(store.undoClockLink(e2))
        assertEquals(2, store.data.value.clock.size)
        // «Fichar salida» de la pantalla también cierra la pausa abierta.
        store.clockByLink(ClockAction.PAUSE, Store.now() - 10 * 60_000)
        store.clockOut()
        assertNull(store.data.value.clock.last().pauseFrom)
        assertTrue(store.data.value.clock.last().pauseMinutes >= 9)
    }

    @Test fun pantallaDelEnlaceFichaYDeshace() {
        val store = abrir(Store(), Screen.Incoming(Incoming.Clock(ClockAction.IN, System.nanoTime())))
        rule.waitUntil(5_000) { store.data.value.clock.isNotEmpty() }
        rule.waitForIdle()
        rule.onNodeWithTag("fichar-hecho").assertExists()
        rule.onNodeWithText("Entrada fichada a las", substring = true).assertExists()
        rule.onNodeWithTag("fichar-deshacer").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.clock.isEmpty())
        rule.onNodeWithTag("fichar-deshecho").assertExists()
    }

    @Test fun pantallaDeFichajeCopiaElEnlaceYHacePausas() {
        val store = Store().apply { clockIn() }
        abrir(store, Screen.Clock)
        go("fichaje-copiar-entrada").performClick()
        rule.waitForIdle()
        assertTrue(Clipboard.text!!.startsWith("livecontainer://open-url?url="))
        assertTrue(text("fichaje-atajos-mensaje").contains("allthis://fichar?accion=entrada"))
        go("fichaje-pausa-boton").performClick()
        rule.waitForIdle()
        assertNotNull(store.data.value.clock.single().pauseFrom)
        go("fichaje-pausa-boton").performClick()
        rule.waitForIdle()
        assertNull(store.data.value.clock.single().pauseFrom)
    }

    // ───────────── Exportar movimientos (CSV) e informe del mes ─────────────

    @Test fun csvDeMovimientosSeVuelveALeerYNoLlevaFormulas() {
        val ms = listOf(
            mv(4_250, "2026-11-03", "MERCADONA"),
            nomina("2026-11-28"),
            mv(1_999, "2026-11-10", note = "=SUMA(A1)", category = "Ocio"),
            mv(9_999, "2026-11-11", "DEMO", demo = true),
            mv(500, "2026-12-01", "FUERA"),
        )
        val held = listOf(mv(10_000, "2026-11-15", note = "A la cuenta de ahorro", category = "Transferencias propias", kind = MoveKind.TRANSFER))
        val csv = FinMath.csv(ms, held, LocalDate(2026, 11, 1), LocalDate(2026, 11, 30))
        val lines = csv.trim().lines()
        assertEquals("fecha;importe;tipo;categoria;concepto;nota;estado;cuenta;moneda;tarjeta", lines[0])
        assertEquals(5, lines.size)
        assertTrue(lines.any { it.contains("'=SUMA(A1)") }, csv)
        assertTrue(lines.single { it.startsWith("2026-11-15") }.contains(";-100,00;Transferencia propia;") && lines.single { it.startsWith("2026-11-15") }.contains(";no;"))
        assertTrue(lines.single { it.startsWith("2026-11-03") }.startsWith("2026-11-03;-42,50;Gasto;Comida;Mercadona;;Confirmado;sí;"))
        // Ida y vuelta: el importador del extracto lo lee igual.
        val back = BankCsv.parse(csv)
        assertNull(back.error)
        assertEquals(listOf("2026-11-03" to -4_250L, "2026-11-10" to -1_999L, "2026-11-15" to -10_000L, "2026-11-28" to 150_000L), back.rows.map { it.date to it.cents })
        assertEquals("Mercadona", back.rows.first().concept)
        // El importador pone el concepto bonito, pero sigue protegido con el apóstrofo.
        assertEquals("'=suma(a1)", back.rows[1].concept.lowercase())
    }

    private fun noviembre(): AppData = AppData(
        movements = listOf(mv(30_000, "2026-11-05", "MERCADONA"), mv(5_000, "2026-11-06", "FARMACIA", category = "Salud"), nomina("2026-11-28"),
            mv(10_000, "2026-10-05", "MERCADONA"), mv(77_700, "2026-11-07", "DEMO", demo = true)),
        records = listOf(
            Rec("n", "subscription", "Netflix", amountCents = 1_299, status = "Mes", date = "2026-12-15"),
            Rec("p", "subscription", "Revista", amountCents = 500, status = "Mes", date = "2026-12-15", extra = mapOf("paused" to "1")),
            Rec("r", "refuel", "Repostaje", amountCents = 6_000, date = "2026-11-12"),
        ),
        jobs = listOf(Job("j", "Taller", rates = listOf(com.allthis.ios.data.WorkRate("Normal", 1_000), com.allthis.ios.data.WorkRate("Extra", 1_500)))),
        workShifts = listOf(WorkShift("w", "j", "2026-11-20", minutes = 120, overtime = true)),
    )

    @Test fun informeDelMesSinSaludNiSeccionesProtegidas() {
        val r = MonthReports.build(noviembre(), 2026, 11)
        assertEquals(35_000, r.spent); assertEquals(150_000, r.income); assertEquals(10_000, r.prevSpent); assertEquals(250, r.change)
        assertTrue(r.topCategories.none { it.key == "Salud" }, r.topCategories.toString())
        assertTrue(r.topCategories.any { it.key == "Otras categorías" && it.cents == 5_000L })
        assertEquals("Comida", r.rises.first().first)
        assertEquals(listOf("Netflix" to 1_299L), r.subscriptions)
        assertTrue(r.work!!.single().startsWith("Taller: horas extra 2 h (unos 30 €)"), r.work.toString())
        assertEquals(listOf("Combustible y recargas" to "60,00 €"), r.car)
        val text = MonthReports.text(r)
        assertTrue(text.startsWith("Tu noviembre 2026 en AllThis"))
        assertFalse(text.contains("77"), text) // nada de ejemplo
        // Trabajo protegido con Face ID: no entra en el informe.
        val locked = MonthReports.build(noviembre().copy(lockedNodes = listOf("work.main", "garage.vehicles")), 2026, 11)
        assertNull(locked.work); assertNull(locked.car)
        // PDF (en el ordenador, el doble de prueba con el mismo texto por renglones).
        val pdf = PdfRender.render(MonthReports.doc(r))!!
        assertTrue(pdf.decodeToString().startsWith("%PDF"))
        assertTrue(pdf.decodeToString().contains("Gastado (con devoluciones restadas) | 350,00 €"))
    }

    @Test fun pantallaDelInformeGuardaElPdfYExportaElCsv() {
        val prev = LocalDate(Format.today().year, Format.today().month, 1).plus(-1, DateTimeUnit.MONTH)
        val day = prev.plus(4, DateTimeUnit.DAY).toString()
        val store = Store().apply { update { AppData(movements = listOf(mv(2_500, day, "LIBRERIA", category = "Ocio"))) } }
        abrir(store, Screen.FinanceReport)
        assertEquals(Format.month(prev.year, prev.month.ordinal + 1), text("informe-periodo"))
        to("exportar-csv").performClick()
        rule.waitForIdle()
        val (name, csv) = BackupFiles.lastShared!!
        assertTrue(name.startsWith("AllThis-movimientos-${prev.year}-"), name)
        assertTrue(csv.contains("$day;-25,00;Gasto;Ocio;Libreria"), csv)
        to("informe-pdf").performClick()
        rule.waitForIdle()
        to("informe-guardar").performClick()
        // Se importa y luego se le pone la categoría y el título: se espera a lo segundo (con la suite completa va más lento).
        rule.waitUntil(10_000) { store.data.value.docs.firstOrNull()?.category == "Banco" }
        val doc = store.data.value.docs.single()
        assertEquals("Banco", doc.category)
        assertTrue(doc.title.startsWith("Informe de "), doc.title)
        rule.waitForIdle()
        to("informe-compartir").performClick()
        assertTrue(FileIo.sharedBytes!!.first.endsWith(".pdf"))
        // Aviso del día 1 (apagado por defecto).
        assertFalse(store.data.value.monthReportNotice)
        to("informe-aviso")
        rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag("informe-aviso"))).performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.monthReportNotice)
        assertTrue(ReminderPlan.plan(store.data.value.copy(remindersOn = true), Format.nowLocal()).any { it.title.endsWith("en AllThis") })
    }

    @Test fun pantallaDePrevisionConSaldo() {
        val today = Format.today()
        val cafe = (0 until 60).map { mv(1_000, today.plus(-it, DateTimeUnit.DAY).toString(), note = "Café") }
        val store = Store().apply { update { AppData(movements = cafe) } }
        abrir(store, Screen.Forecast)
        // La tarjeta lleva la frase de la previsión (60 días de 10 € de café: hay ritmo).
        rule.onNode(androidx.compose.ui.test.hasText("Si sigues así acabarás el mes gastando", substring = true) and hasAnyAncestor(hasTestTag("prevision-mes"))).assertExists()
        rule.onNodeWithTag("prevision-saldo").performTextInput("500")
        rule.onNodeWithTag("prevision-guardar-saldo").performClick()
        rule.waitForIdle()
        assertEquals(50_000, store.data.value.forecastBalanceCents)
        assertEquals("Saldo estimado hoy: 500,00 €", text("prevision-saldo-hoy"))
        rule.onNodeWithTag("prevision-justa").assertExists()
        go("habituales").assertExists()
    }

    @Test fun marcasEnLaListaDeFinanzasYDescartar() {
        val today = Format.today()
        val prev = (1..6).map { mv(4_500, today.plus(-7 * it - 1, DateTimeUnit.DAY).toString(), "MERCADONA") }
        val big = mv(14_200, today.toString(), "MERCADONA")
        val store = Store().apply { update { AppData(movements = prev + big) } }
        val flags = SpendAnomaly.ofMonth(store.data.value, today.year, today.month.ordinal + 1, today)
        assertTrue(flags.any { it.key == "m:${big.id}" })
        abrir(store, Screen.Finance)
        go("movimiento-${big.id}")
        // La fila es un botón (une su texto): la marca se busca dentro.
        rule.onNodeWithTag("marca-mov-${big.id}", useUnmergedTree = true).assertExists()
        go("finanzas-marcas").assertExists()
        go("marca-descartar-0").performClick()
        rule.waitForIdle()
        assertEquals(listOf(flags.first().key), store.data.value.anomalyDismissed)
        // Descartar no cambia los movimientos.
        assertEquals(prev + big, store.data.value.movements)
    }
}
