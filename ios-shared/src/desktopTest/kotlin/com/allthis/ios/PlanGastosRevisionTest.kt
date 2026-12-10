package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppTrigger
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.AppleReminders
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.CaptureInput
import com.allthis.ios.data.CaptureOutcome
import com.allthis.ios.data.CaptureParse
import com.allthis.ios.data.CaptureSettings
import com.allthis.ios.data.CaptureSource
import com.allthis.ios.data.CaptureTemplates
import com.allthis.ios.data.CaptureVia
import com.allthis.ios.data.CutKind
import com.allthis.ios.data.ExpenseCapture
import com.allthis.ios.data.ExpenseDrop
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.Inboxes
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.MoveKind
import com.allthis.ios.data.Movement
import com.allthis.ios.data.SpendCuts
import com.allthis.ios.data.Store
import com.allthis.ios.data.TechLog
import com.allthis.ios.data.TechLogDisk
import com.allthis.ios.data.setCaptureNotify
import com.allthis.ios.data.setCapturePaused
import com.allthis.ios.data.setCaptureSource
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Revisión de la captura de gastos (10-dic, dos revisores): cada prueba reproduce un fallo encontrado y falla sin la corrección.
 * Datos ficticios.
 */
class PlanGastosRevisionTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-gastos-revision").toFile().path)
        AppleReminders.reset(); Inboxes.reset(); AppTriggers.reset(); TechLogDisk.reset(); TechLog.resetSession(); HostEnv.reset(); ExpenseDrop.reset()
    }

    @After fun despues() { Inboxes.reset(); AppTriggers.reset(); HostEnv.reset(); AppleReminders.reset(); ExpenseDrop.reset() }

    private fun textOf(tag: String): String {
        fun all(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            (if (n.config.contains(SemanticsProperties.Text)) n.config[SemanticsProperties.Text].map { it.text } else emptyList()) + n.children.flatMap { all(it) }
        return all(rule.onNodeWithTag(tag).fetchSemanticsNode()).joinToString(" ")
    }

    private fun input(source: String, at: Long, title: String = "", subtitle: String = "", body: String = "", amount: String = "", merchant: String = "") =
        CaptureInput(source, CaptureVia.REMINDER, title, subtitle, body, amount, merchant, at = at, msgId = "m$at")

    private fun parse(source: String, body: String, title: String = "", subtitle: String = "") = CaptureTemplates.parse(input(source, 1, title, subtitle, body))

    private fun preparado(store: Store): String {
        AppleReminders.access = CalAccess.GRANTED
        Inboxes.prepare(store, ExpenseCapture.INBOX_KEY) { }
        return store.data.value.reminderListIds.getValue(ExpenseCapture.INBOX_KEY)
    }

    // ───────────── 1. Saldos, promociones, ingresos y traspasos no son gastos (aunque nombren la tarjeta) ─────────────

    @Test fun saldosPromocionesEIngresosNoSonGastos() {
        assertEquals(CaptureParse.Skip("no-es-un-pago"), parse(CaptureSource.KUTXABANK, "Tu saldo disponible en la tarjeta ****1234 es 1.234,00 €"))
        assertEquals(CaptureParse.Skip("no-es-un-pago"), parse(CaptureSource.BANK, "Financia tus compras con tu tarjeta hasta 3.000 €"))
        assertEquals(CaptureParse.Skip("no-es-un-gasto"), parse(CaptureSource.KUTXABANK, "Bizum de 20,00 € recibido de Ana"))
        assertEquals(CaptureParse.Skip("no-es-un-gasto"), parse(CaptureSource.KUTXABANK, "Ingreso de 500,00 € en tu cuenta"))
        assertEquals(CaptureParse.Skip("no-es-un-gasto"), parse(CaptureSource.BANK, "Traspaso entre cuentas propias de 100,00 €"))
        // El aviso de Cartera también se filtra (sin mirar el subtítulo, que es el comercio).
        assertEquals(CaptureParse.Skip("no-es-un-pago"), parse(CaptureSource.WALLET, "Tu saldo disponible es 50,00 €", title = "Kutxabank"))
        assertEquals(CaptureParse.Skip("no-es-un-gasto"), parse(CaptureSource.WALLET, "Has recibido 20,00 €", title = "Cartera"))
        // Lo que sí es un pago sigue entrando.
        assertIs<CaptureParse.Payment>(parse(CaptureSource.WALLET, "12,34 €", title = "Kutxabank", subtitle = "Oferta Bar, Bilbao")).let { assertEquals("Oferta Bar", it.merchant) }
        assertEquals("", assertIs<CaptureParse.Payment>(parse(CaptureSource.KUTXABANK, "Operación con tarjeta ****1234 en ZARA por 20,00 €")).status)
        assertTrue(assertIs<CaptureParse.Payment>(parse(CaptureSource.KUTXABANK, "Devolución recibida de ZARA por 30,00 €")).refund)
        // Y no se guarda nada ni cuenta en el mes.
        val store = Store()
        ExpenseCapture.ingest(store, input(CaptureSource.KUTXABANK, Store.now() - 1_000, body = "Tu saldo disponible en la tarjeta ****1234 es 1.234,00 €"))
        assertTrue(store.data.value.movements.isEmpty())
    }

    // ───────────── 2. La nota de relleno no es un comercio al conciliar ─────────────

    @Test fun gastoSinComercioSeCompletaConElSiguienteAviso() {
        val store = Store()
        val t = Store.now() - 600_000
        assertEquals(CaptureOutcome.DETECTED, ExpenseCapture.ingest(store, input(CaptureSource.TRANSACTION, t, amount = "12,34 €")).code)
        assertEquals(CaptureOutcome.MERGED, ExpenseCapture.ingest(store, input(CaptureSource.WALLET, t + 60_000, title = "Kutxabank", subtitle = "Mercadona", body = "12,34 €")).code)
        val m = store.data.value.movements.single()
        assertEquals("Mercadona", m.merchant); assertEquals("", m.status); assertEquals("Comida", m.category); assertEquals("Mercadona", m.note)
        assertTrue(store.data.value.heldMovements.isEmpty())
        // Al revés: Wallet sin subtítulo y después Kutxabank con comercio.
        val t2 = t + 3_600_000
        assertEquals(CaptureOutcome.REVIEW, ExpenseCapture.ingest(store, input(CaptureSource.WALLET, t2, title = "Kutxabank", body = "7,00 €")).code)
        assertEquals(CaptureOutcome.MERGED, ExpenseCapture.ingest(store, input(CaptureSource.KUTXABANK, t2 + 30_000, body = "Compra con tarjeta ****1234 en FARMACIA SOL por 7,00 €")).code)
        assertEquals(2, store.data.value.movements.size)
        assertTrue(store.data.value.heldMovements.isEmpty())
    }

    // ───────────── 3. «Podrías ahorrar» no cuenta dos veces el mismo gasto ─────────────

    private var n = 0
    private fun mv(cents: Long, date: String, merchant: String, category: String = "Comida") =
        Movement("x${n++}", cents, false, category, merchant, date, n.toLong(), merchant = merchant)

    @Test fun elAhorroTotalNoCuentaDosVecesElMismoGasto() {
        val today = LocalDate(2026, 12, 20)
        val ms = mutableListOf<Movement>()
        listOf("2026-09", "2026-10", "2026-11").forEach { m -> ms += mv(2_000, "$m-05", "CAFETERIA LUNA") }
        (0 until 10).forEach { ms += mv(400, "2026-12-${(10 + it).toString().padStart(2, '0')}", "CAFETERIA LUNA") }
        val r = SpendCuts.build(AppData(movements = ms), today)
        val tips = r.tips.associateBy { it.kind }
        assertEquals(2_000, tips.getValue(CutKind.MERCHANT_UP).savingCents)
        assertEquals(2_000, tips.getValue(CutKind.SMALL_REPEATED).savingCents)
        assertEquals(2_000, r.totalSaving, "el exceso de la cafetería es de 20 €, no de 40 € ni de 60 €")
    }

    // ───────────── 6. La marca del aviso se pone al día al abrir (copia restaurada) ─────────────

    @Test fun laMarcaDelAvisoSeRecuperaTrasRestaurarUnaCopia() {
        val store = Store()
        // Lo que deja BackupMerge al importar una copia hecha en LiveContainer: el ajuste, pero no el archivo de marca.
        store.update { it.copy(capture = CaptureSettings(notify = true)) }
        assertTrue(!ExpenseDrop.notifyFlag)
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        assertTrue(ExpenseDrop.notifyFlag)
    }

    // ───────────── 8. El enlace de un aviso respeta devoluciones, rechazos y monedas ─────────────

    @Test fun enlaceDeAvisoConDevolucionRechazoOMoneda() {
        assertIs<Incoming.Invalid>(IncomingLinks.parse("allthis://aviso?cuerpo=Operaci%C3%B3n%20denegada%20en%20ZARA%20por%2020,00%20%E2%82%AC"))
        val usd = assertIs<Incoming.Expense>(IncomingLinks.parse("allthis://gasto?importe=%249.99&comercio=Steam"))
        assertNull(usd.cents, "9,99 dólares no son 9,99 €")
        val usd2 = assertIs<Incoming.Expense>(IncomingLinks.parse("allthis://aviso?origen=wallet&subtitulo=Steam&cuerpo=%249.99"))
        assertNull(usd2.cents)
        assertIs<Incoming.Invalid>(IncomingLinks.parse("allthis://aviso?cuerpo=Tu%20saldo%20disponible%20en%20la%20tarjeta%20es%201.234,00%20%E2%82%AC"))
        assertEquals("USD", usd.currency)
        val refund = assertIs<Incoming.Expense>(IncomingLinks.parse("allthis://aviso?origen=wallet&subtitulo=Zara&cuerpo=%2B30,00%20%E2%82%AC"))
        assertTrue(refund.refund); assertEquals(3_000, refund.cents)
        // Un gasto normal sigue igual.
        val g = assertIs<Incoming.Expense>(IncomingLinks.parse("allthis://gasto?importe=4,80&comercio=Bar"))
        assertEquals(480, g.cents); assertEquals("", g.currency); assertTrue(!g.refund)
    }

    @Test fun laDevolucionDelEnlaceSeGuardaComoDevolucion() {
        val store = Store()
        val item = assertIs<Incoming.Expense>(IncomingLinks.parse("allthis://aviso?origen=wallet&subtitulo=Zara&cuerpo=%2B30,00%20%E2%82%AC"))
        rule.setContent { com.allthis.ios.ui.QuickExpenseScreen(item, store.data.value, store) { } }
        rule.waitForIdle()
        rule.onNodeWithTag("gasto-devolucion").assertExists()
        rule.onNodeWithTag("gasto-guardar").performScrollTo().performClick()
        rule.waitForIdle()
        val m = store.data.value.movements.single()
        assertEquals(MoveKind.REFUND, m.kind); assertTrue(m.income); assertEquals(3_000, m.cents)
    }

    @Test fun enlaceEnDolaresPideElImporteEnEuros() {
        val store = Store()
        val item = assertIs<Incoming.Expense>(IncomingLinks.parse("allthis://gasto?importe=%249.99&comercio=Steam"))
        rule.setContent { com.allthis.ios.ui.QuickExpenseScreen(item, store.data.value, store) { } }
        rule.waitForIdle()
        assertTrue(textOf("gasto-moneda").contains("USD"))
        rule.onNodeWithTag("gasto-guardar").assertIsNotEnabled()
    }

    // ───────────── 4 y 10. La acción solo avisa de lo que se va a guardar ─────────────

    private val wallet = mapOf("fuente" to "wallet-aviso", "titulo" to "Kutxabank", "subtitulo" to "Mercadona, Bilbao", "cuerpo" to "12,34 €")

    @Test fun laAccionSoloAvisaDeUnPagoQueSeVaAGuardar() {
        val store = Store()
        store.setCaptureNotify(true)
        val flag = ExpenseDrop.flagText!!
        assertEquals("Gasto recibido\n12,34 € · Mercadona. Entrará en Finanzas al abrir AllThis.", ExpenseCapture.actionNotice(wallet, flag))
        // Códigos, saldos, ingresos, rechazados y sin importe: sin aviso.
        assertNull(ExpenseCapture.actionNotice(mapOf("fuente" to "kutxabank", "cuerpo" to "Tu código de verificación es 482913"), flag))
        assertNull(ExpenseCapture.actionNotice(mapOf("fuente" to "kutxabank", "cuerpo" to "Tu saldo disponible en la tarjeta ****1234 es 1.234,00 €"), flag))
        assertNull(ExpenseCapture.actionNotice(mapOf("fuente" to "kutxabank", "cuerpo" to "Bizum de 20,00 € recibido de Ana"), flag))
        assertNull(ExpenseCapture.actionNotice(mapOf("fuente" to "kutxabank", "cuerpo" to "Operación denegada con tarjeta ****1234 en ZARA por 20,00 €"), flag))
        // Devolución: lo dice.
        assertTrue(ExpenseCapture.actionNotice(wallet + ("cuerpo" to "+5,00 €"), flag)!!.startsWith("Devolución recibida"))
        // En pausa o con la fuente apagada: la marca lo sabe y no avisa.
        store.setCapturePaused(true)
        assertNull(ExpenseCapture.actionNotice(wallet, ExpenseDrop.flagText!!))
        store.setCapturePaused(false)
        store.setCaptureSource(CaptureSource.WALLET, false)
        assertNull(ExpenseCapture.actionNotice(wallet, ExpenseDrop.flagText!!))
        store.setCaptureSource(CaptureSource.WALLET, true)
        // Con Finanzas protegida, sin importe ni comercio.
        store.update { it.copy(lockedNodes = it.lockedNodes + "finance.main") }
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        val hidden = ExpenseCapture.actionNotice(wallet, ExpenseDrop.flagText!!)!!
        assertTrue(!hidden.contains("12,34") && !hidden.contains("Mercadona"), hidden)
        // Aviso apagado: no hay marca.
        store.setCaptureNotify(false)
        assertNull(ExpenseDrop.flagText)
        // Una marca rara o vacía no avisa (y una sin «oculto» no enseña nada).
        assertNull(ExpenseCapture.actionNotice(wallet, ""))
        assertTrue(!ExpenseCapture.actionNotice(wallet, "v=1\npausa=0")!!.contains("Mercadona"))
    }

    // ───────────── 5 y 9. Ni códigos ni avisos tratados se quedan en el disco ─────────────

    @Test fun laAccionNoGuardaElTextoDeLoQueNoEsUnPago() {
        assertEquals("sensible", ExpenseCapture.actionCheck(mapOf("fuente" to "kutxabank", "cuerpo" to "Tu código de verificación es 482913")))
        assertEquals("no-es-un-pago", ExpenseCapture.actionCheck(mapOf("fuente" to "kutxabank", "cuerpo" to "Tu saldo disponible es 1.234,00 €")))
        assertEquals("no-es-un-gasto", ExpenseCapture.actionCheck(mapOf("fuente" to "kutxabank", "cuerpo" to "Has recibido una transferencia de 500,00 €")))
        assertNull(ExpenseCapture.actionCheck(wallet))
        // Un rechazado sí se guarda (anula lo «detectado» por Transacción).
        assertNull(ExpenseCapture.actionCheck(mapOf("fuente" to "kutxabank", "cuerpo" to "Operación denegada con tarjeta ****1234 en ZARA por 20,00 €")))
        // Lo que deja la acción en ese caso (solo el código) entra en el historial y no guarda nada.
        val store = Store()
        val t = Store.now() - 10_000
        ExpenseDrop.put("gasto-1.json", """{"v":1,"tipo":"gasto","fuente":"kutxabank","descartado":"sensible","creado":"$t"}""", t)
        ExpenseDrop.put("gasto-2.json", """{"v":1,"tipo":"gasto","fuente":"kutxabank","descartado":"lo-que-sea","creado":"${t + 1}"}""", t + 1)
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        assertTrue(store.data.value.movements.isEmpty())
        assertEquals(listOf("sensible", CaptureOutcome.DISCARDED), store.data.value.captureLog.map { it.outcome })
    }

    @Test fun losArchivosTratadosSeVacianYNoSeAcumulan() {
        val store = Store()
        val t = Store.now() - 60_000
        // Un archivo de antes de esta revisión, con el código dentro, y un pago.
        ExpenseDrop.put("gasto-1.json", """{"v":1,"tipo":"gasto","fuente":"kutxabank","cuerpo":"Tu código de verificación es 482913","creado":"$t"}""", t)
        ExpenseDrop.put("gasto-2.json", """{"v":1,"tipo":"gasto","fuente":"wallet-aviso","subtitulo":"Mercadona","cuerpo":"12,34 €","creado":"${t + 1}"}""", t + 1)
        ExpenseDrop.put("gasto-3.json", """{"v":1,"tipo":"gasto","importe": 12,}""", t + 2)
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        assertEquals(1, store.data.value.movements.size)
        assertEquals(ExpenseDrop.SCRUBBED, ExpenseDrop.textOf("gasto-1.json"), "el código no se queda en el disco")
        assertEquals(ExpenseDrop.SCRUBBED, ExpenseDrop.textOf("gasto-2.json"), "el pago ya está en Finanzas")
        assertTrue(ExpenseDrop.textOf("gasto-3.json")!!.contains("importe"), "lo ilegible se deja como llegó, para verlo")
        // De los marcadores vacíos se guardan como mucho los últimos 200.
        (1..ExpenseCapture.MAX_DONE_FILES + 5).forEach { k ->
            ExpenseDrop.put("gasto-x$k.json", """{"v":1,"tipo":"gasto","fuente":"transaccion","importe":"${k},00 €","comercio":"BAR $k","creado":"${t + 10 + k}"}""", t + 10 + k)
        }
        // Se leen como mucho 200 por vez: dos vueltas.
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        assertEquals(ExpenseCapture.MAX_DONE_FILES, ExpenseDrop.done.size)
        assertTrue("gasto-1.json" in ExpenseDrop.pruned && "gasto-3.json" !in ExpenseDrop.pruned)
        assertEquals(ExpenseCapture.MAX_DONE_FILES + 6, store.data.value.movements.size, "quitar marcadores no quita ningún gasto")
    }

    // ───────────── 7. Fecha y moneda de la acción ─────────────

    @Test fun laAccionPasaLaFechaYLaMoneda() {
        val store = Store()
        val created = Store.now()
        val paid = created - 3 * 3_600_000L
        ExpenseDrop.put("gasto-1.json", """{"v":1,"tipo":"gasto","fuente":"transaccion","importe":"9.99","moneda":"USD","comercio":"STEAM","fecha":"2026-12-09","momento":"$paid","creado":"$created"}""", created)
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        val m = store.data.value.movements.single()
        assertEquals("USD", m.currency); assertEquals(999, m.cents); assertEquals("2026-12-09", m.date); assertEquals(paid, m.createdAt)
        // Con símbolo manda el del importe; una «momento» absurda no se cree.
        ExpenseDrop.put("gasto-2.json", """{"v":1,"tipo":"gasto","fuente":"transaccion","importe":"4,00 €","moneda":"USD","comercio":"BAR","momento":"1","creado":"$created"}""", created + 1)
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        val b = store.data.value.movements.single { it.merchant == "BAR" }
        assertEquals("", b.currency); assertEquals(created, b.createdAt)
    }

    // ───────────── 12 y 13. El interruptor del aviso y la acción no prometen lo que no hay ─────────────

    @Test fun elAvisoDiceSiNoPuedeSalirYPidePermiso() {
        val store = Store()
        com.allthis.ios.data.Notifier.permissionState = false
        com.allthis.ios.data.Notifier.granted = false
        try {
            rule.setContent { AllThisIosApp(store, Screen.BankCapture) }
            rule.waitForIdle()
            rule.onNodeWithTag("captura-avisar").performScrollTo().onChildren().filterToOne(isToggleable()).performClick()
            rule.waitForIdle()
            assertTrue(store.data.value.capture.notify)
            val t = textOf("captura-avisar-problema")
            assertTrue(t.contains("iOS no deja avisar") && t.contains("Ajustes › Avisos"), t)
        } finally { com.allthis.ios.data.Notifier.permissionState = true; com.allthis.ios.data.Notifier.granted = true }
    }

    @Test fun sinMetadatosLaAccionNoSeDaPorDisponible() {
        ExpenseDrop.metadata = false
        val direct = com.allthis.ios.data.HostInfo(com.allthis.ios.data.InstallMode.DIRECT, iosVersion = "27.0", declared = com.allthis.ios.data.InstallModes.keysOfInterest.toSet())
        assertEquals(com.allthis.ios.data.FeatureState.NOT_YET, com.allthis.ios.data.InstallModes.features(direct).first { it.key == "acciones" }.state)
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.BankCapture) }
        rule.waitForIdle()
        assertTrue(textOf("captura-accion").startsWith("No disponible"), textOf("captura-accion"))
        assertTrue(textOf("captura-pasos").contains("AllThis · Gastos"), "sin la acción, la receta usa el buzón")
    }

    // ───────────── 14. El buzón de gastos dice antes del permiso que copia a Finanzas ─────────────

    @Test fun elBuzonDeGastosDiceQueCopiaAFinanzas() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.BankCapture) }
        rule.waitForIdle()
        rule.onNodeWithTag("captura-buzon-preparar").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(textOf("captura-buzon-aviso-gastos").contains("se guardan como gasto en Finanzas"))
        assertEquals(0, AppleReminders.requests)
    }

    // ───────────── 11. «Probar» no escribe en otra lista si la del buzón ya no está ─────────────

    @Test fun probarConLaListaBorradaNoEnsuciaOtraLista() {
        val store = Store()
        val list = preparado(store)
        AppleReminders.listsStored.removeAll { it.id == list }
        val before = AppleReminders.stored.size
        var msg = ""
        ExpenseCapture.selfTest(store) { msg = it }
        assertEquals(before, AppleReminders.stored.size, "no se crea el recordatorio de prueba en la lista por defecto")
        assertTrue(msg.contains("Preparar otra vez"), msg)
    }

    // ───────────── 15. «Revisar ahora» cuenta también los gastos de la acción ─────────────

    @Test fun revisarAhoraNoPierdeLosGastosDeLaAccion() {
        val store = Store()
        preparado(store)
        val t = Store.now() - 30_000
        rule.setContent { AllThisIosApp(store, Screen.BankCapture) }
        rule.waitForIdle()
        // Llegan con la pantalla abierta (si no, los recoge ya la apertura de la app).
        ExpenseDrop.put("gasto-1.json", """{"v":1,"tipo":"gasto","fuente":"transaccion","importe":"8,90 €","comercio":"REPSOL","creado":"$t"}""", t)
        ExpenseDrop.put("gasto-2.json", """{"v":1,"tipo":"gasto","fuente":"transaccion","importe":"3,10 €","comercio":"BAR","creado":"${t + 1}"}""", t + 1)
        AppleReminders.holdPending = true
        rule.onNodeWithTag("captura-revisar").performScrollTo().performClick()
        rule.waitForIdle()
        AppleReminders.flushPending()
        rule.waitForIdle()
        val msg = textOf("captura-mensaje")
        assertTrue(msg.contains("2") && msg.contains("acción"), msg)
        assertEquals(2, store.data.value.movements.size)
    }
}
