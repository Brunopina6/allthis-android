package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BankCsv
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.CsvBalance
import com.allthis.ios.data.ExpectedCharge
import com.allthis.ios.data.ExpectedCharges
import com.allthis.ios.data.FlowKind
import com.allthis.ios.data.Forecast
import com.allthis.ios.data.Format
import com.allthis.ios.data.Movement
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.OwnActions
import com.allthis.ios.data.Store
import com.allthis.ios.data.acceptCsvBalance
import com.allthis.ios.data.dismissCsvBalance
import com.allthis.ios.data.saveCsvBalance
import com.allthis.ios.data.setForecastBalance
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Previsión 0.16 (hoja de ruta, puntos 3 y 4): la cifra de fin de mes con su horquilla y la antigüedad del saldo, ingresos menos
 * gastos sin saldo, el saldo final del extracto propuesto (siempre con confirmación) y la nómina que se adelanta si cae en fin de
 * semana o festivo nacional. Datos ficticios.
 */
class PrevisionFinDeMesTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-prevision-0-16").toFile().path)
        Biometrics.available = "Face ID"; Biometrics.succeed = true; Biometrics.asked = 0
        NodeLock.lockAll()
    }

    @After fun limpiar() { Biometrics.succeed = true; NodeLock.lockAll() }

    private val dic15 = LocalDate(2026, 12, 15)
    private var n = 0
    private fun mv(cents: Long, date: String, merchant: String = "", income: Boolean = false, category: String = if (income) "Otros" else "Comida",
                   note: String = "", source: String = "") =
        Movement("p${n++}", cents, income, category, note, date, n.toLong(), source = source, merchant = merchant)

    private fun nomina(date: String, cents: Long = 150_000) = mv(cents, date, income = true, category = "Nómina", note = "Nómina")

    /** 35 días: semanas alternas de 20 € al día y de nada (para que el gasto varíe de una semana a otra). */
    private fun semanasDesiguales(today: LocalDate = dic15): List<Movement> = (0 until 35).filter { (it / 7) % 2 == 0 }
        .map { mv(2_000, today.plus(-it, DateTimeUnit.DAY).toString(), note = "Café") }

    // ── Cifra de fin de mes y horquilla ──

    @Test fun conSaldoDiceConCuantoAcabaElMesConHorquillaYAntiguedad() {
        val d = AppData(movements = semanasDesiguales(), forecastBalanceCents = 100_000, forecastBalanceDate = dic15.toString())
        val r = Forecast.build(d, dic15)
        val p = assertNotNull(r.pace)
        assertEquals(1_200, p.variableDaily) // 420 € en 35 días
        // Semanas: 140, 0, 140, 0, 140 € → desviación típica 76,68 €.
        assertEquals(7_668, p.weeklySpread)
        val e = assertNotNull(r.monthEnd)
        assertEquals(LocalDate(2026, 12, 31), e.day)
        assertEquals(80_800, e.central) // 1.000 € − 12 € × 16 días
        // Horquilla: 76,68 € × √(16/7) = 115,93 € arriba y abajo.
        assertEquals(69_207, e.low); assertEquals(92_393, e.high)
        assertEquals(0, e.balanceAgeDays)
        assertEquals("Previsiblemente acabarás el mes con unos 808 € en la cuenta (entre 692 € y 924 €, según lo que gastes en el día a día), " +
            "a partir de tu saldo de hoy. Es una estimación.", Forecast.monthEndSentence(r))
        // Va la primera de las frases (también en la tarjeta del Inicio).
        assertEquals(Forecast.monthEndSentence(r), Forecast.sentences(r).first())
    }

    @Test fun elOptimistaNoSuponeGastarMenosDeNada() {
        // Una sola semana carísima: la desviación supera lo que queda por gastar al ritmo medio; por arriba no se pasa de «nada más».
        val cafe = (0 until 7).map { mv(10_000, dic15.plus(-it, DateTimeUnit.DAY).toString(), note = "Café") } +
            mv(100, dic15.plus(-34, DateTimeUnit.DAY).toString(), note = "Café")
        val d = AppData(movements = cafe, forecastBalanceCents = 100_000, forecastBalanceDate = dic15.toString())
        val r = Forecast.build(d, dic15)
        val p = assertNotNull(r.pace)
        val e = assertNotNull(r.monthEnd)
        assertEquals(e.central + p.variableDaily * p.daysLeft, e.high)
        assertTrue(e.central - e.low > e.high - e.central)
    }

    @Test fun conUnSaldoAntiguoLoDiceYPideActualizarlo() {
        val d = AppData(movements = semanasDesiguales(), forecastBalanceCents = 100_000, forecastBalanceDate = "2026-11-25")
        val r = Forecast.build(d, dic15)
        assertEquals(20, r.monthEnd!!.balanceAgeDays)
        assertTrue("a partir de tu saldo de hace 20 días" in Forecast.monthEndSentence(r)!!)
        val age = Forecast.balanceAge(d, dic15)!!
        assertTrue(age.startsWith("Tu saldo es de hace 20 días (del 25 nov 2026)"), age)
        assertTrue("escribe el de hoy" in age, age)
        assertEquals("Tu saldo es de ayer, más lo apuntado desde entonces.", Forecast.balanceAge(d.copy(forecastBalanceDate = "2026-12-14"), dic15))
        assertEquals("Tu saldo es de hoy.", Forecast.balanceAge(d.copy(forecastBalanceDate = "2026-12-15"), dic15))
        assertNull(Forecast.balanceAge(d.copy(forecastBalanceCents = null), dic15))
    }

    @Test fun sinSaldoDaIngresosMenosGastosPrevistos() {
        // 100 días con 10 € de café y la nómina de 1.500 € el 28 (3 meses): este mes entrará la nómina y se gastarán unos 310 €.
        val cafe = (0 until 100).map { mv(1_000, dic15.plus(-it, DateTimeUnit.DAY).toString(), note = "Café") }
        val d = AppData(movements = cafe + listOf(nomina("2026-09-28"), nomina("2026-10-28"), nomina("2026-11-28")) + mv(5_000, "2026-12-02", income = true, note = "Venta"))
        val r = Forecast.build(d, dic15)
        val e = assertNotNull(r.monthEnd)
        assertEquals(false, e.fromBalance)
        // Ingresos: los 50 € ya cobrados + la nómina prevista del 28; gastos: 150 € hasta hoy + 10 € × 16 días.
        assertEquals(155_000, e.income)
        assertEquals(31_000, e.spend)
        assertEquals(124_000, e.central)
        assertEquals(e.central, e.low); assertEquals(e.central, e.high) // el café no varía: sin horquilla
        assertEquals("Sin saldo escrito: este mes entrarán unos 1.550 € y saldrán unos 310 €, así que previsiblemente acabarás el mes con unos " +
            "1.240 € más de lo que tenías al empezarlo. Es una estimación.", Forecast.monthEndSentence(r))
        // Sin ingresos apuntados ni previstos no se inventa nada.
        assertNull(Forecast.build(AppData(movements = semanasDesiguales()), dic15).monthEnd)
        // Con menos de un mes de movimientos, tampoco.
        assertNull(Forecast.build(AppData(movements = cafe.take(10)), dic15).monthEnd)
    }

    @Test fun sinSaldoYGastandoMasDeLoQueEntraLoDiceEnMenos() {
        val cafe = (0 until 40).map { mv(10_000, dic15.plus(-it, DateTimeUnit.DAY).toString(), note = "Café") }
        val r = Forecast.build(AppData(movements = cafe + nomina("2026-12-01", 100_000)), dic15)
        val s = Forecast.monthEndSentence(r)!!
        assertTrue("menos de lo que tenías al empezarlo" in s, s)
    }

    @Test fun losMovimientosDeEjemploNoCuentan() {
        val demo = (0 until 40).map { mv(5_000, dic15.plus(-it, DateTimeUnit.DAY).toString(), note = "Ejemplo").copy(isDemo = true) }
        val r = Forecast.build(AppData(movements = demo, forecastBalanceCents = 10_000, forecastBalanceDate = dic15.toString()), dic15)
        assertNull(r.pace); assertNull(r.monthEnd)
    }

    // ── La acción «saldo» (Siri y Atajos) lo dice ──

    @Test fun laAccionSaldoDiceLaPrevisionDeFinDeMes() {
        val d = AppData(movements = semanasDesiguales(), forecastBalanceCents = 100_000, forecastBalanceDate = dic15.toString())
        val msg = OwnActions.balance(d, dic15).message
        assertTrue("Previsiblemente acabarás el mes con unos 808 € en la cuenta" in msg, msg)
        assertTrue("Es una estimación." in msg, msg)
        // Sin un mes de movimientos no dice previsión (pero sí lo demás).
        val corto = OwnActions.balance(AppData(movements = semanasDesiguales().take(3)), dic15).message
        assertTrue("Previsiblemente" !in corto && "gastos" in corto, corto)
    }

    // ── Nómina en fin de semana o festivo ──

    private fun payroll(day: Int) = ExpectedCharge(ExpectedCharges.PAYROLL, "Nómina", true, 150_000, day, 3, "2026-11-28", "Nómina")

    @Test fun laNominaQueCaeEnFinDeSemanaOFestivoSeAdelanta() {
        // 28 nov 2026 es sábado → viernes 27.
        assertEquals(LocalDate(2026, 11, 27), payroll(28).dateIn(2026, 11))
        assertEquals("el 28 cae en sábado", payroll(28).movedReason(2026, 11))
        // 28 dic 2026 es lunes: no se mueve.
        assertEquals(LocalDate(2026, 12, 28), payroll(28).dateIn(2026, 12))
        assertNull(payroll(28).movedReason(2026, 12))
        // 8 dic (Inmaculada, martes) → lunes 7; 6 dic 2026 (domingo y festivo) → viernes 4.
        assertEquals(LocalDate(2026, 12, 7), payroll(8).dateIn(2026, 12))
        assertEquals("el 8 cae en festivo", payroll(8).movedReason(2026, 12))
        assertEquals(LocalDate(2026, 12, 4), payroll(6).dateIn(2026, 12))
        assertEquals("el 6 cae en domingo", payroll(6).movedReason(2026, 12))
        // Viernes Santo 2027 (26 de marzo) → jueves 25 (el Jueves Santo no es festivo en toda España).
        assertEquals(LocalDate(2027, 3, 25), payroll(26).dateIn(2027, 3))
        // El 1 de enero no tiene un laborable antes en el mes: se deja como está (no se supone nada).
        assertEquals(LocalDate(2027, 1, 1), payroll(1).dateIn(2027, 1))
        assertNull(payroll(1).movedReason(2027, 1))
        // Los recibos no se mueven (solo la nómina).
        val luz = ExpectedCharge("g:iberdrola", "Iberdrola", false, 5_000, 28, 3, "2026-11-28", "Casa")
        assertEquals(LocalDate(2026, 11, 28), luz.dateIn(2026, 11))
        assertNull(luz.movedReason(2026, 11))
    }

    @Test fun enLaPrevisionLaNominaAdelantadaVaElDiaAnteriorYDiceElMotivo() {
        // Nómina hacia el 30: el 30 ene 2027 es sábado → viernes 29.
        val cafe = (0 until 100).map { mv(1_000, dic15.plus(-it, DateTimeUnit.DAY).toString(), note = "Café") }
        val d = AppData(movements = cafe + listOf(nomina("2026-09-30"), nomina("2026-10-30"), nomina("2026-11-30")))
        val r = Forecast.build(d, dic15)
        val ene = r.items.single { it.kind == FlowKind.INCOME && it.date.month.ordinal == 0 }
        assertEquals(LocalDate(2027, 1, 29), ene.date)
        assertEquals("Nómina (se adelanta: el 30 cae en sábado)", ene.label)
        assertEquals("Nómina", r.items.single { it.kind == FlowKind.INCOME && it.date.month.ordinal == 11 }.label)
        // El estado de este mes también lo explica cuando toca.
        val st = ExpectedCharges.status(d, ExpectedCharges.active(d, LocalDate(2027, 1, 20)).first { it.isPayroll }, LocalDate(2027, 1, 20))
        assertTrue("se adelanta al 29 (el 30 cae en sábado)" in st.text, st.text)
    }

    // ── Saldo final del extracto ──

    @Test fun elExtractoDaSuSaldoFinalEnCualquierOrden() {
        val desc = BankCsv.parse("Fecha;Concepto;Importe;Saldo\n15/12/2026;MERCADONA;-20,00;980,00\n14/12/2026;NOMINA;1.000,00;1.000,00\n")
        assertEquals(listOf(98_000L, 100_000L), desc.rows.map { it.balance })
        assertEquals("MERCADONA", desc.rows.first().concept); assertEquals(-2_000, desc.rows.first().cents)
        assertEquals("2026-12-15" to 98_000L, BankCsv.finalBalance(desc.rows))
        // Del más antiguo al más nuevo, con dos filas el último día: la última.
        val asc = BankCsv.parse("Fecha;Concepto;Importe;Saldo\n14/12/2026;A;-10,00;990,00\n15/12/2026;B;-20,00;970,00\n15/12/2026;C;-30,00;940,00\n")
        assertEquals("2026-12-15" to 94_000L, BankCsv.finalBalance(asc.rows))
        // Del más nuevo al más antiguo, con dos filas el último día: la primera.
        val desc2 = BankCsv.parse("Fecha;Concepto;Importe;Saldo\n15/12/2026;C;-30,00;940,00\n15/12/2026;B;-20,00;970,00\n14/12/2026;A;-10,00;990,00\n")
        assertEquals("2026-12-15" to 94_000L, BankCsv.finalBalance(desc2.rows))
        // Con cargo y abono separados y «Saldo disponible».
        val dos = BankCsv.parse("Fecha;Descripción;Cargo;Abono;Saldo disponible\n15/12/2026;LUZ;45,10;;1.204,90\n")
        assertEquals("LUZ", dos.rows.single().concept); assertEquals(-4_510, dos.rows.single().cents)
        assertEquals("2026-12-15" to 120_490L, BankCsv.finalBalance(dos.rows))
        // Saldos negativos también.
        assertEquals("2026-12-15" to -5_000L, BankCsv.finalBalance(BankCsv.parse("Fecha;Concepto;Importe;Saldo\n15/12/2026;X;-60,00;-50,00\n").rows))
        // Si no se puede saber cuál es el último, no se propone nada.
        assertNull(BankCsv.finalBalance(BankCsv.parse("Fecha;Concepto;Importe;Saldo\n15/12/2026;X;-10,00;500,00\n15/12/2026;Y;-10,00;300,00\n").rows))
        // Sin columna de saldo, tampoco.
        assertNull(BankCsv.finalBalance(BankCsv.parse("Fecha;Concepto;Importe\n15/12/2026;X;-10,00\n").rows))
    }

    @Test fun elSaldoDelExtractoSeProponeYSoloSeUsaSiSeConfirma() {
        val store = Store().apply { update { AppData(movements = semanasDesiguales()) } }
        store.saveCsvBalance("2026-12-14", 75_000)
        // Guardarlo no cambia el saldo de la Previsión.
        assertNull(store.data.value.forecastBalanceCents)
        assertEquals(CsvBalance("2026-12-14", 75_000, store.data.value.csvBalance!!.at), Forecast.csvProposal(store.data.value, dic15))
        // Un extracto más antiguo importado después no lo pisa.
        store.saveCsvBalance("2026-12-01", 10_000)
        assertEquals(75_000, store.data.value.csvBalance!!.cents)
        // «No, gracias»: no se vuelve a proponer (ni al volver a importar el mismo extracto)…
        store.dismissCsvBalance()
        assertNull(Forecast.csvProposal(store.data.value, dic15))
        store.saveCsvBalance("2026-12-14", 75_000)
        assertNull(Forecast.csvProposal(store.data.value, dic15))
        // …pero sí el de un extracto más reciente.
        store.saveCsvBalance("2026-12-15", 73_000)
        assertNotNull(Forecast.csvProposal(store.data.value, dic15))
        // Confirmado: pasa a ser el saldo de partida, con su fecha, y deja de proponerse.
        store.acceptCsvBalance()
        assertEquals(73_000, store.data.value.forecastBalanceCents)
        assertEquals("2026-12-15", store.data.value.forecastBalanceDate)
        assertNull(Forecast.csvProposal(store.data.value, dic15))
        // Lo importado antes de confirmarlo ya estaba en el saldo del banco: no se resta otra vez.
        assertEquals(73_000, Forecast.balanceToday(store.data.value, dic15))
        // Es el saldo al acabar ese día: una fila del mismo día importada o apuntada después tampoco se cuenta; la del día siguiente, sí.
        store.update { it.copy(movements = it.movements + mv(1_500, "2026-12-15", note = "Otra importación").copy(createdAt = Long.MAX_VALUE / 2)) }
        assertEquals(73_000, Forecast.balanceToday(store.data.value, dic15))
        store.update { it.copy(movements = it.movements + mv(2_000, "2026-12-16", note = "Pan")) }
        assertEquals(71_000, Forecast.balanceToday(store.data.value, LocalDate(2026, 12, 16)))
        // Un saldo escrito a mano más reciente que el del extracto manda: no se propone.
        store.setForecastBalance(80_000, LocalDate(2026, 12, 16))
        store.saveCsvBalance("2026-12-15", 70_000)
        assertNull(Forecast.csvProposal(store.data.value, LocalDate(2026, 12, 16)))
        // Ni uno del futuro.
        assertNull(Forecast.csvProposal(AppData(csvBalance = CsvBalance("2026-12-20", 1_000)), dic15))
    }

    @Test fun alImportarSeDiceSiElSaldoSePropondraOPorQueNo() {
        val store = Store().apply { update { AppData(movements = semanasDesiguales()) } }
        store.saveCsvBalance("2026-12-14", 75_000)
        assertEquals("En Finanzas › Previsión podrás usar 750,00 € (saldo del ${Format.date("2026-12-14")}) como saldo de partida.",
            Forecast.csvNote(store.data.value, dic15, "2026-12-14", 75_000))
        // Un extracto más antiguo no pisa al guardado: no se promete una propuesta que no va a salir.
        store.saveCsvBalance("2026-12-01", 10_000)
        assertTrue("más reciente" in Forecast.csvNote(store.data.value, dic15, "2026-12-01", 10_000))
        // Rechazado: al volver a importarlo se dice por qué no sale…
        store.dismissCsvBalance()
        store.saveCsvBalance("2026-12-14", 75_000)
        assertTrue("No, gracias" in Forecast.csvNote(store.data.value, dic15, "2026-12-14", 75_000))
        // …pero «Proponer su saldo final en la Previsión» lo vuelve a proponer porque la persona lo pide.
        store.saveCsvBalance("2026-12-14", 75_000, again = true)
        assertNotNull(Forecast.csvProposal(store.data.value, dic15))
        assertTrue(Forecast.csvNote(store.data.value, dic15, "2026-12-14", 75_000).startsWith("En Finanzas › Previsión podrás usar"))
        // Ya confirmado.
        store.acceptCsvBalance()
        assertTrue(Forecast.csvNote(store.data.value, dic15, "2026-12-14", 75_000).startsWith("La Previsión ya usa"))
        // Con un saldo escrito a mano más reciente, tampoco se promete nada.
        store.setForecastBalance(80_000, dic15)
        assertTrue("escribiste" in Forecast.csvNote(store.data.value, dic15, "2026-12-14", 75_000))
        // Antigüedad del saldo del extracto (la propuesta avisa a partir de 15 días).
        assertEquals(20, Forecast.csvAgeDays(CsvBalance("2026-11-25", 1), dic15))
    }

    // ── Pantalla ──

    private fun text(tag: String): String =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""

    @Test fun pantallaEnseñaElFinDeMesYProponeElSaldoDelExtracto() {
        val today = Format.today()
        val ayer = today.plus(-1, DateTimeUnit.DAY)
        val store = Store().apply {
            update { AppData(movements = semanasDesiguales(today), forecastBalanceCents = 50_000, forecastBalanceDate = today.toString()) }
        }
        store.saveCsvBalance(today.toString(), 61_000)
        rule.setContent { AllThisIosApp(store, Screen.Forecast) }
        rule.waitForIdle()
        assertTrue(text("prevision-fin-de-mes").startsWith("Previsiblemente acabarás el mes con unos"), text("prevision-fin-de-mes"))
        assertTrue("Es una estimación" in text("prevision-fin-de-mes"))
        assertEquals("Tu saldo es de hoy.", text("prevision-antiguedad"))
        // La propuesta del extracto no cambia nada hasta confirmarla.
        rule.onNodeWithTag("prevision-propuesta-extracto").assertExists()
        assertEquals(50_000, store.data.value.forecastBalanceCents)
        rule.onNodeWithTag("prevision-usar-extracto").performClick()
        rule.waitForIdle()
        assertEquals(61_000, store.data.value.forecastBalanceCents)
        rule.onNodeWithTag("prevision-propuesta-extracto").assertDoesNotExist()
        // El campo «Saldo de hoy» queda vacío: «Guardar saldo» no puede volver a fechar hoy el saldo del extracto por error.
        rule.onNodeWithTag("prevision-guardar-saldo").assertIsNotEnabled()
        // Uno más reciente se puede rechazar.
        store.setForecastBalance(50_000, ayer)
        store.saveCsvBalance(today.toString(), 62_000)
        rule.waitForIdle()
        rule.onNodeWithTag("prevision-rechazar-extracto").performClick()
        rule.waitForIdle()
        assertEquals(50_000, store.data.value.forecastBalanceCents)
        assertTrue(store.data.value.csvBalance!!.dismissed)
        rule.onNodeWithTag("prevision-propuesta-extracto").assertDoesNotExist()
    }
}
