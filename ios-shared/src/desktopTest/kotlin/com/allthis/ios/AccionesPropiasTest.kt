package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.AutomationNet
import com.allthis.ios.data.AutomationSearch
import com.allthis.ios.data.AutomationSync
import com.allthis.ios.data.BackupDisk
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.HttpReply
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.Job
import com.allthis.ios.data.Movement
import com.allthis.ios.data.OwnActions
import com.allthis.ios.data.OwnAutomations
import com.allthis.ios.data.OwnKind
import com.allthis.ios.data.OwnParsed
import com.allthis.ios.data.OwnRequest
import com.allthis.ios.data.ShoppingItem
import com.allthis.ios.data.Store
import com.allthis.ios.data.UserCategory
import com.allthis.ios.data.WorkMore
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Acciones propias de AllThis (Centro de automatizaciones, apartado 10, 10-dic): cada acción contra el almacén de verdad (los datos
 * de siempre de cada módulo), la validación de lo que llega, los enlaces allthis://accion/…, la entrada desde Atajos (iPhone
 * bloqueado, datos sin abrir, secciones protegidas) y que el Swift tenga las acciones y los atajos de app que dice el Centro.
 */
class AccionesPropiasTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private val now = LocalDateTime(2026, 12, 10, 12, 0)
    private val today = LocalDate(2026, 12, 10)

    @Before fun preparar() {
        dir = kotlin.io.path.createTempDirectory("allthis-acciones").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        HostEnv.reset(); AppTriggers.reset(); AutomationSync.reset(); IncomingLinks.consume()
        AutomationSync.net = object : AutomationNet { override fun get(url: String, onResult: (HttpReply) -> Unit) = onResult(HttpReply(0, null)) }
        AutomationSync.pause = { }
        BackupDisk.protected = true
    }

    @After fun recoger() { rule.waitForIdle(); HostEnv.reset(); AppTriggers.reset(); AutomationSync.reset(); IncomingLinks.consume(); BackupDisk.protected = true }

    private fun store(d: AppData = AppData()) = Store("acciones-${System.nanoTime()}.json").apply { update { d } }
    private fun run(s: Store, code: String, vararg p: Pair<String, String>) = OwnActions.run(s, code, mapOf(*p), now)

    // ───────────── Cada acción contra el almacén ─────────────

    @Test fun gastoEIngresoEnCentimosEnFinanzas() {
        val s = store(AppData(userCategories = listOf(UserCategory("Mascotas"))))
        val g = run(s, "movimiento", "importe" to "12,50", "categoria" to "comida", "nota" to "Menú")
        assertTrue(g.ok, g.message)
        val m = s.data.value.movements.single()
        assertEquals(1250L, m.cents); assertFalse(m.income); assertEquals("Comida", m.category); assertEquals("Menú", m.note); assertEquals("2026-12-10", m.date)
        assertTrue(g.message.startsWith("Gasto de 12,50 €"), g.message)
        val i = run(s, "movimiento", "tipo" to "ingreso", "importe" to "1.234,56", "categoria" to "Nómina", "fecha" to "ayer")
        assertTrue(i.ok, i.message)
        val inc = s.data.value.movements.last()
        assertEquals(123456L, inc.cents); assertTrue(inc.income); assertEquals("Nómina", inc.category); assertEquals("2026-12-09", inc.date)
        // Categoría propia y categoría que no existe (va a «Otros» y se dice).
        assertEquals("Mascotas", run(s, "gasto", "importe" to "5", "categoria" to "mascotas").let { s.data.value.movements.last().category })
        val otros = run(s, "movimiento", "importe" to "3", "categoria" to "Cosas raras")
        assertEquals("Otros", s.data.value.movements.last().category); assertTrue("no existe" in otros.message)
        // El alias «ingreso» en el código hace ingreso aunque no venga tipo.
        run(s, "ingreso", "importe" to "20")
        assertTrue(s.data.value.movements.last().income)
        // Fecha que da Atajos (milisegundos): cuenta su día local.
        val ms = com.allthis.ios.data.Time.millis(LocalDateTime(2026, 12, 1, 9, 30))
        run(s, "movimiento", "importe" to "1", "momento" to ms.toString())
        assertEquals("2026-12-01", s.data.value.movements.last().date)
    }

    @Test fun losImportesYTiposMalosNoGuardanNada() {
        val s = store()
        listOf(mapOf<String, String>(), mapOf("importe" to "abc"), mapOf("importe" to "0"), mapOf("importe" to "-"), mapOf("importe" to "200000"),
            mapOf("importe" to "5", "tipo" to "transferencia"), mapOf("importe" to "5", "fecha" to "31/02/2026"), mapOf("importe" to "5", "fecha" to "2028-01-01"))
            .forEach { p -> val r = OwnActions.run(s, "movimiento", p, now); assertFalse(r.ok, p.toString()); assertTrue(r.message.isNotBlank()) }
        assertTrue(s.data.value.movements.isEmpty())
    }

    @Test fun saldoYGastosDelMesSinEjemplosNiOtrosMeses() {
        val d = AppData(
            movements = listOf(
                Movement("a", 3000, false, "Comida", date = "2026-12-02", createdAt = 1),
                Movement("b", 1000, false, "Ocio", date = "2026-12-05", createdAt = 2),
                Movement("c", 200000, true, "Nómina", date = "2026-12-01", createdAt = 3),
                Movement("d", 99999, false, "Ocio", date = "2026-11-30", createdAt = 4),
                Movement("e", 5000, false, "Ocio", date = "2026-12-03", createdAt = 5, isDemo = true),
            ),
            forecastBalanceCents = 100000, forecastBalanceDate = "2026-12-01",
        )
        val r = run(store(d), "saldo")
        assertTrue(r.ok)
        assertTrue("gastos 40,00 €" in r.message && "ingresos 2.000,00 €" in r.message, r.message)
        assertTrue("Comida (30,00 €)" in r.message, r.message)
        // Saldo estimado: 1.000 € del día 1 + lo de después (−30 −10).
        assertTrue("Saldo estimado de la cuenta: 960,00 €" in r.message, r.message)
        assertEquals("960,00 €", r.value)
        // Sin saldo escrito, se dice cómo tenerlo.
        assertTrue("Previsión" in run(store(d.copy(forecastBalanceCents = null)), "saldo").message)
    }

    @Test fun recordatorioEnTareasConFechaHoraYAvisos() {
        val s = store(AppData(remindersOn = true))
        val r = run(s, "recordatorio", "texto" to "Llamar al dentista", "fecha" to "mañana", "hora" to "10:00")
        assertTrue(r.ok, r.message)
        val t = s.data.value.tasks.single()
        assertEquals("Llamar al dentista", t.title); assertEquals("2026-12-11", t.due); assertEquals("10:00", t.time); assertTrue(t.remind)
        // Solo hora: hoy si no ha pasado, mañana si ya pasó.
        run(s, "recordatorio", "texto" to "Luego", "hora" to "18:30")
        assertEquals("2026-12-10", s.data.value.tasks.last().due)
        run(s, "recordatorio", "texto" to "Temprano", "hora" to "08:00")
        assertEquals("2026-12-11", s.data.value.tasks.last().due)
        // Sin fecha: en Tareas, sin aviso, y se dice.
        assertTrue("sin fecha" in run(s, "recordatorio", "texto" to "Algún día").message)
        // Con los avisos apagados se avisa de que no sonará.
        val off = store()
        assertTrue("apagados" in run(off, "recordatorio", "texto" to "X", "fecha" to "2026-12-24").message)
        // Lo pasado y lo vacío no se guarda.
        assertFalse(run(s, "recordatorio", "texto" to "Tarde", "fecha" to "hoy", "hora" to "09:00").ok)
        assertFalse(run(s, "recordatorio", "texto" to "  ").ok)
        assertFalse(run(s, "recordatorio", "texto" to "X", "hora" to "25:99").ok)
        assertEquals(4, s.data.value.tasks.size)
    }

    @Test fun cuentaAtrasConDiasQueFaltan() {
        val s = store()
        val r = run(s, "cuenta-atras", "titulo" to "Vacaciones", "fecha" to "24/12")
        assertTrue(r.ok, r.message)
        val e = s.data.value.events.single()
        assertEquals("Vacaciones", e.title); assertEquals("2026-12-24", e.date); assertEquals("2026-12-10", e.start)
        assertTrue("faltan 14 días" in r.message, r.message); assertEquals("14", r.value)
        // «5/1» ya pasó este año: es el del año que viene.
        run(s, "cuenta-atras", "titulo" to "Reyes", "fecha" to "6/1")
        assertEquals("2027-01-06", s.data.value.events.last().date)
        // Con hora de Atajos.
        run(s, "cuenta-atras", "titulo" to "Cena", "momento" to com.allthis.ios.data.Time.millis(LocalDateTime(2026, 12, 31, 21, 0)).toString())
        assertEquals("21:00", s.data.value.events.last().time)
        assertFalse(run(s, "cuenta-atras", "titulo" to "Pasado", "fecha" to "2026-01-01").ok)
        assertFalse(run(s, "cuenta-atras", "titulo" to "Sin fecha").ok)
        assertFalse(run(s, "cuenta-atras", "fecha" to "2027-01-01").ok)
        assertEquals(3, s.data.value.events.size)
    }

    @Test fun horasExtraEnElCalendarioLaboral() {
        assertFalse(run(store(), "horas-extra", "horas" to "2").ok)
        val jobs = listOf(Job("j1", "Oficina", createdAt = 1), Job("j2", "Bar", createdAt = 2))
        val s = store(AppData(jobs = jobs))
        val r = run(s, "horas-extra", "horas" to "1,5")
        assertTrue(r.ok, r.message)
        val w = s.data.value.workShifts.single()
        assertEquals("j1", w.jobId); assertEquals(90, w.minutes); assertTrue(w.overtime); assertEquals("2026-12-10", w.date)
        assertTrue(WorkMore.isOvertime(w))
        assertTrue("Oficina" in r.message, r.message)
        run(s, "horas-extra", "horas" to "1:30", "empleo" to "bar", "compensar" to "si", "fecha" to "ayer")
        val b = s.data.value.workShifts.last()
        assertEquals("j2", b.jobId); assertEquals("time", b.comp); assertEquals("2026-12-09", b.date)
        listOf("90 min" to 90, "2 h" to 120, "1h30" to 90, "2" to 120, "0.25" to 15, "1.50" to 90).forEach { (t, m) -> assertEquals(m, OwnActions.parseMinutes(t), t) }
        listOf("abc", "1:75", "", "100000").forEach { assertNull(OwnActions.parseMinutes(it)?.takeIf { m -> m in 1..OwnActions.MAX_OVERTIME_MIN }, it) }
        assertFalse(run(s, "horas-extra", "horas" to "20").ok)
        assertFalse(run(s, "horas-extra", "horas" to "1", "empleo" to "Hospital").ok)
        // Con Trabajo protegido no se dice el nombre del empleo.
        val hidden = OwnActions.run(s, "horas-extra", mapOf("horas" to "1"), now, hidden = setOf("work.main"))
        assertFalse("Oficina" in hidden.message, hidden.message)
    }

    @Test fun aparcamientoConUbicacionYDeshacer() {
        val s = store()
        assertFalse(run(s, "aparcar").ok)
        assertFalse(run(s, "aparcar", "lat" to "0", "lon" to "0").ok)
        assertFalse(run(s, "aparcar", "lat" to "95", "lon" to "3").ok)
        val first = run(s, "aparcar", "lat" to "40.4168", "lon" to "-3.7038", "nota" to "Planta -2")
        assertTrue(first.ok, first.message)
        val p = s.data.value.records.single { it.kind == "parking" }
        assertEquals(40.4168, p.lat); assertEquals("Planta -2", p.note); assertEquals("accion", p.extra["source"])
        // Coma decimal (como la escribe un atajo en español) y el anterior queda recogido.
        val second = run(s, "aparcar", "lat" to "43,2630", "lon" to "-2,9350")
        assertTrue(second.ok, second.message)
        assertTrue(s.data.value.records.single { it.id == p.id }.done)
        OwnActions.undo(s, second.undo!!)
        assertFalse(s.data.value.records.single { it.id == p.id }.done)
        assertEquals(1, s.data.value.records.count { it.kind == "parking" })
    }

    @Test fun listaDeLaCompraAnadirSinRepetirYConsultar() {
        val s = store(AppData(shopping = listOf(ShoppingItem("x", "Leche"), ShoppingItem("demo", "Ejemplo", isDemo = true), ShoppingItem("y", "Pan", done = true))))
        val add = run(s, "compra", "texto" to "leche, 2 kg de manzanas y huevos")
        assertTrue(add.ok, add.message)
        val pending = s.data.value.shopping.filter { !it.done && !it.isDemo }.map { it.title }
        assertEquals(listOf("Leche", "Manzanas", "Huevos"), pending)
        assertEquals("2 kg", s.data.value.shopping.single { it.title == "Manzanas" }.quantity)
        assertTrue("Ya estaba: Leche" in add.message && "Añadido a la lista de la compra: Manzanas, Huevos" in add.message, add.message)
        assertTrue("Ya estaba todo" in run(s, "compra", "texto" to "huevo").message)
        val list = run(s, "compras")
        assertTrue(list.ok)
        assertEquals("Te faltan 3: Leche, Manzanas (2 kg), Huevos.", list.message)
        assertEquals("Leche\nManzanas (2 kg)\nHuevos", list.value)
        assertFalse("Ejemplo" in list.message || "Pan" in list.message)
        assertEquals("La lista de la compra está vacía.", run(store(), "compras").message)
        assertFalse(run(s, "compra", "texto" to " , ").ok)
        // Deshacer lo añadido (va a la papelera).
        OwnActions.undo(s, add.undo!!)
        assertEquals(listOf("Leche"), s.data.value.shopping.filter { !it.done && !it.isDemo }.map { it.title })
    }

    @Test fun notaEnNotas() {
        val s = store()
        val r = run(s, "nota", "texto" to "Probar la receta nueva\ncon más ajo")
        assertTrue(r.ok, r.message)
        val n = s.data.value.notes.single()
        assertEquals("Probar la receta nueva", n.title); assertEquals("Probar la receta nueva\ncon más ajo", n.body)
        run(s, "nota", "titulo" to "Idea", "texto" to "Algo")
        assertEquals("Idea", s.data.value.notes.last().title)
        assertFalse(run(s, "nota", "texto" to "   ").ok)
        OwnActions.undo(s, r.undo!!)
        assertEquals(listOf("Idea"), s.data.value.notes.map { it.title })
        assertTrue(s.data.value.trash.any { it.kind == "nota" })
    }

    @Test fun proximasAlarmasDeAllThis() {
        val e = CountdownEvent("e", "Viaje", start = "2026-12-01", date = "2026-12-20", time = "07:00", alerts = listOf("0"), alarmAlerts = listOf("0"))
        val normal = CountdownEvent("n", "Cumple", start = "2026-12-01", date = "2026-12-15", alerts = listOf("0"))
        val r = run(store(AppData(remindersOn = true, events = listOf(e, normal))), "alarmas")
        assertTrue(r.ok)
        assertTrue(r.message.startsWith("Próximas alarmas de AllThis: «"), r.message)
        assertTrue("Viaje" in r.message && "a las 07:00" in r.message, r.message)
        assertFalse("Cumple" in r.message)
        assertTrue("aviso urgente" in r.message, r.message)
        // Sin alarmas: se dice, con el próximo aviso, y que las del Reloj no se ven.
        val none = run(store(AppData(remindersOn = true, events = listOf(normal))), "alarmas")
        assertTrue("No hay alarmas" in none.message && "Cumple" in none.message && "Reloj" in none.message, none.message)
        // Con las cuentas atrás protegidas, desde fuera no se dice nada.
        val locked = OwnActions.run(store(AppData(remindersOn = true, events = listOf(e))), "alarmas", emptyMap(), now, hidden = setOf("agenda.countdown"))
        assertFalse(locked.ok); assertFalse("Viaje" in locked.message)
    }

    @Test fun copiaAbreAllThisConElEnlaceDeSiempre() {
        val r = run(store(), "copia", "destino" to "carpeta")
        assertTrue(r.ok)
        assertEquals("allthis://copia?forzar=1&destino=carpeta", r.openUrl)
        assertIs<Incoming.Backup>(IncomingLinks.parse(r.openUrl!!))
        assertEquals("allthis://copia?forzar=1", run(store(), "copia").openUrl)
        assertFalse(run(store(), "copia", "destino" to "nube").ok)
    }

    @Test fun deshacerMandaLoNuevoAEliminadosRecientemente() {
        val s = store(AppData(jobs = listOf(Job("j", "Oficina"))))
        listOf(
            run(s, "movimiento", "importe" to "4"), run(s, "recordatorio", "texto" to "A", "fecha" to "mañana"),
            run(s, "cuenta-atras", "titulo" to "B", "fecha" to "2027-02-02"), run(s, "horas-extra", "horas" to "1"),
        ).forEach { assertNotNull(OwnActions.undo(s, it.undo!!)) }
        val d = s.data.value
        assertTrue(d.movements.isEmpty() && d.tasks.isEmpty() && d.events.isEmpty() && d.workShifts.isEmpty())
        // Las horas extra no van a la papelera (los turnos no tienen): se quitan y la pantalla lo dice (revisión 10-dic).
        assertEquals(3, d.trash.size)
    }

    // ───────────── Validación ─────────────

    @Test fun fechasHorasYCodigos() {
        assertEquals(today, OwnActions.parseDay("Hoy", today))
        assertEquals(LocalDate(2026, 12, 11), OwnActions.parseDay("mañana", today))
        assertEquals(LocalDate(2026, 12, 12), OwnActions.parseDay("pasado mañana", today))
        assertEquals(LocalDate(2026, 12, 24), OwnActions.parseDay("24/12/2026", today))
        assertEquals(LocalDate(2026, 12, 24), OwnActions.parseDay("24-12-26", today))
        assertEquals(LocalDate(2027, 1, 6), OwnActions.parseDay("6/1", today, future = true))
        assertEquals(LocalDate(2026, 1, 6), OwnActions.parseDay("6/1", today))
        assertNull(OwnActions.parseDay("30/02/2027", today)); assertNull(OwnActions.parseDay("el martes", today))
        assertEquals("18:30", OwnActions.parseTime("18.30")); assertEquals("09:00", OwnActions.parseTime("9")); assertEquals("18:00", OwnActions.parseTime("18h"))
        assertNull(OwnActions.parseTime("25:00")); assertNull(OwnActions.parseTime("tarde"))
        assertEquals("cuenta-atras", OwnActions.codeOf("Cuenta atrás")); assertEquals("movimiento", OwnActions.codeOf("gasto"))
        assertEquals("horas-extra", OwnActions.codeOf("horas_extra")); assertNull(OwnActions.codeOf("borrar-todo"))
        assertIs<OwnParsed.Bad>(OwnActions.parse("borrar-todo", emptyMap(), AppData(), now))
        // Los textos ajenos se limpian (caracteres de control y de dirección) y se recortan.
        val p = OwnActions.parse("nota", mapOf("texto" to "Hola\u0000‮mundo" + "x".repeat(10_000)), AppData(), now)
        val note = assertIs<OwnRequest.AddNote>(assertIs<OwnParsed.Ok>(p).request)
        assertTrue(note.body.startsWith("Holamundo") && note.body.length <= OwnActions.MAX_NOTE_TEXT)
    }

    @Test fun laVistaPreviaDiceLoQueSeVaAHacer() {
        val d = AppData(jobs = listOf(Job("j", "Oficina")))
        fun desc(code: String, vararg p: Pair<String, String>) = OwnActions.describe(assertIs<OwnParsed.Ok>(OwnActions.parse(code, mapOf(*p), d, now)).request, today)
        assertEquals("Gasto de 12,50 € en «Comida», hoy · Menú.", desc("movimiento", "importe" to "12,50", "categoria" to "Comida", "nota" to "Menú"))
        assertEquals("Recordatorio «Pan» para mañana a las 10:00.", desc("recordatorio", "texto" to "Pan", "fecha" to "mañana", "hora" to "10:00"))
        assertEquals("1 h 30 min de horas extra en «Oficina», hoy.", desc("horas-extra", "horas" to "1:30"))
        assertEquals("Añadir a la lista de la compra: Leche, Pan.", desc("compra", "texto" to "leche y pan"))
    }

    // ───────────── Desde Atajos ─────────────

    @Test fun desdeAtajosConElIphoneBloqueadoNoSeTocaNada() {
        var opened = false
        val r = OwnActions.runExternal("nota", mapOf("texto" to "Hola"), readable = false, store = { opened = true; store() }, now = now)
        assertFalse(r.ok); assertFalse(opened)
        assertTrue("Desbloquea" in r.message)
        // Y con los datos sin abrir (archivo ilegible), tampoco.
        val name = "roto-${System.nanoTime()}.json"
        File(dir, name).writeText("{esto no es json")
        File(dir, name).setReadable(false)
        val broken = Store(name)
        if (broken.loadProblem != null) {
            val r2 = OwnActions.runExternal("nota", mapOf("texto" to "Hola"), readable = true, store = { broken }, now = now)
            assertFalse(r2.ok); assertTrue(broken.data.value.notes.isEmpty())
        }
    }

    @Test fun desdeAtajosUsaElMismoAlmacenYRespetaLoProtegido() {
        val s = store(AppData(movements = listOf(Movement("a", 1000, false, "Ocio", date = "2026-12-02", createdAt = 1)), lockedNodes = listOf("finance.main")))
        // Escribir se puede (no enseña nada guardado)…
        val w = OwnActions.runExternal("movimiento", mapOf("importe" to "5"), readable = true, store = { s }, now = now)
        assertTrue(w.ok, w.message)
        assertEquals(2, s.data.value.movements.size)
        // …pero consultar Finanzas protegida no dice cifras.
        val q = OwnActions.runExternal("saldo", emptyMap(), readable = true, store = { s }, now = now)
        assertFalse(q.ok); assertFalse("€" in q.message); assertTrue("protegida" in q.message)
        // Con el bloqueo general de AllThis, ninguna consulta dice nada.
        val all = store(AppData(lockOn = true, shopping = listOf(ShoppingItem("x", "Leche"))))
        assertFalse(OwnActions.runExternal("compras", emptyMap(), readable = true, store = { all }, now = now).let { it.ok || "Leche" in it.message })
        // La copia deja el enlace para que lo abra la app.
        OwnActions.runExternal("copia", emptyMap(), readable = true, store = { s }, now = now)
        assertIs<Incoming.Backup>(IncomingLinks.pending.value)
    }

    // ───────────── Enlaces allthis:// ─────────────

    @Test fun enlacesAllthisAccion() {
        val n = assertIs<Incoming.Action>(IncomingLinks.parse("allthis://accion/nota?texto=Hola%20mundo"))
        assertEquals("nota", n.code); assertEquals(mapOf("texto" to "Hola mundo"), n.params)
        val q = assertIs<Incoming.Action>(IncomingLinks.parse("allthis://accion?tipo=saldo"))
        assertEquals("saldo", q.code); assertTrue(q.params.isEmpty())
        val inc = assertIs<Incoming.Action>(IncomingLinks.parse("allthis://accion/ingreso?importe=50"))
        assertEquals("movimiento", inc.code); assertEquals("ingreso", inc.params["tipo"])
        assertEquals("ingreso", assertIs<Incoming.Action>(IncomingLinks.parse("allthis://accion/gasto?tipo=ingreso&importe=5")).params["tipo"])
        assertEquals("cuenta-atras", assertIs<Incoming.Action>(IncomingLinks.parse("allthis://accion/cuenta-atras?titulo=X&fecha=2027-01-01")).code)
        assertIs<Incoming.Invalid>(IncomingLinks.parse("allthis://accion/borrar"))
        assertIs<Incoming.Invalid>(IncomingLinks.parse("allthis://accion"))
        // El enlace que genera el Centro se lee igual (también con «&» y tildes en el texto).
        val link = OwnActions.link("compra", mapOf("texto" to "pan & leche, café"))
        assertEquals(mapOf("texto" to "pan & leche, café"), assertIs<Incoming.Action>(IncomingLinks.parse(link)).params)
        // Dentro de LiveContainer va por livecontainer-launch y llega el mismo enlace.
        val lc = IncomingLinks.viaLiveContainerLaunch(link, "AllThis.app", "ABC")
        assertEquals(link, IncomingLinks.parseLaunchUrl(lc)?.openUrl)
        // Al recibirlo queda pendiente con la hora (la pantalla lo confirma).
        assertTrue(IncomingLinks.handle(link))
        assertTrue(assertIs<Incoming.Action>(IncomingLinks.pending.value).receivedAt > 0)
        // Todos los ejemplos del Centro son enlaces válidos de su acción.
        OwnAutomations.actions.forEach { a ->
            a.links.forEach { l -> assertEquals(a.action, assertIs<Incoming.Action>(IncomingLinks.parse(l.url), l.url).code) }
        }
    }

    // ───────────── Centro y Swift ─────────────

    @Test fun elCentroTieneLasOnceAccionesConSusModos() {
        assertEquals(OwnActions.codes.toSet(), OwnAutomations.actions.map { it.action }.toSet())
        OwnAutomations.actions.forEach { a ->
            assertEquals(OwnKind.INTENT, a.kind)
            assertTrue(a.intentName!!.endsWith("AllThis"), a.intentName)
            a.phrase?.let { assertTrue("AllThis" in it, it) }
            assertTrue(a.steps.any { "LiveContainer" in it }, a.id)
        }
        val lc = HostInfo(InstallMode.LIVECONTAINER)
        val gasto = OwnAutomations.byId("accion-movimiento")!!
        assertFalse(OwnAutomations.available(gasto, lc))
        assertTrue(OwnAutomations.modeNote(gasto, lc).contains("allthis://"))
        assertTrue(OwnAutomations.modeNote(gasto, lc).contains("AllThis · Gastos"))
        assertTrue(OwnAutomations.available(gasto, HostInfo(InstallMode.DIRECT)))
        assertEquals("receta-gastos-apple-pay", OwnAutomations.recipeFor(gasto)?.id)
        assertEquals("receta-horario-laboral", OwnAutomations.recipeFor(OwnAutomations.byId("accion-horas-extra")!!)?.id)
        // El buscador del Centro las encuentra.
        assertTrue("accion-movimiento" in AutomationSearch.searchOwn("Quiero registrar gastos").map { it.id })
        assertEquals("accion-saldo", AutomationSearch.searchOwn("consultar saldo").first().id)
        assertTrue("accion-horas-extra" in AutomationSearch.searchOwn("registrar horas extraordinarias").map { it.id })
        assertTrue(AutomationSearch.searchOwn("lista de la compra").take(2).all { it.action in setOf("compra", "compras") })
    }

    private fun swiftDir(): File {
        var d: File? = File(System.getProperty("user.dir")).absoluteFile
        while (d != null && !File(d, "iosApp/AllThis").isDirectory) d = d.parentFile
        return File(assertNotNull(d), "iosApp/AllThis")
    }

    @Test fun elSwiftTieneLasAccionesYComoMuchoDiezAtajosDeApp() {
        val files = swiftDir().listFiles { f -> f.name.endsWith(".swift") }!!.associate { it.name to it.readText() }
        val all = files.values.joinToString("\n")
        // Un solo AppShortcutsProvider en el target (iOS solo admite uno).
        assertEquals(1, Regex(":\\s*AppShortcutsProvider").findAll(all).count())
        val provider = files.getValue("ExpenseIntent.swift").substringAfter("struct AllThisAtajos").substringBefore("enum BuzonGastos")
        val shortcuts = Regex("AppShortcut\\(\\s*intent:").findAll(provider).count()
        assertTrue(shortcuts <= 10, "Hay $shortcuts atajos de app; iOS admite 10")
        assertEquals(OwnAutomations.appShortcutIds.size, shortcuts)
        // Cada frase lleva el nombre de la app.
        val phrases = Regex("\"([^\"]*)\"").findAll(Regex("phrases:\\s*\\[([^\\]]*)]").findAll(provider).joinToString(" ") { it.groupValues[1] }).map { it.groupValues[1] }.toList()
        assertTrue(phrases.isNotEmpty())
        phrases.forEach { assertTrue("\\(.applicationName)" in it, it) }
        assertEquals(phrases.size, phrases.toSet().size, "Frases repetidas")
        // Cada acción del Centro existe en Swift con su nombre y llama a Kotlin con su código; las frases coinciden.
        val actions = files.getValue("AllThisActionsIntents.swift")
        OwnAutomations.actions.forEach { a ->
            assertTrue("static let title: LocalizedStringResource = \"${a.intentName}\"" in actions, a.intentName)
            assertTrue("AccionesAllThis.hacer(\"${a.action}\"" in actions, a.action)
            a.phrase?.let { p -> assertTrue(p.replace("AllThis", "\\(.applicationName)") in provider, p) }
        }
        // Las consultas devuelven valor y diálogo; todas piden el iPhone desbloqueado.
        assertEquals(OwnAutomations.actions.size, Regex("IntentResult & ReturnsValue<String> & ProvidesDialog").findAll(actions).count())
        assertEquals(OwnAutomations.actions.size, Regex("authenticationPolicy: IntentAuthenticationPolicy = \\.requiresLocalDeviceAuthentication").findAll(actions).count())
        // Sin extensiones: nada de AppIntentsExtension ni de un segundo @main.
        assertFalse("AppIntentsExtension" in all)
    }

    // ───────────── Pantallas ─────────────

    private fun textOf(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

    @Test fun elEnlacePideConfirmacionYLuegoSePuedeDeshacer() {
        val s = store()
        rule.setContent { AllThisIosApp(s, Screen.Incoming(Incoming.Action("nota", mapOf("texto" to "Comprar sellos")))) }
        rule.waitForIdle()
        rule.onNodeWithTag("auto_accion_vista_previa").assertExists()
        assertTrue(s.data.value.notes.isEmpty())
        rule.onNodeWithTag("auto_accion_hacer").performClick()
        rule.waitForIdle()
        assertEquals("Comprar sellos", s.data.value.notes.single().title)
        assertTrue(textOf("auto_accion_mensaje").startsWith("Nota «Comprar sellos» guardada"), textOf("auto_accion_mensaje"))
        rule.onNodeWithTag("auto_accion_deshacer").performClick()
        rule.waitForIdle()
        assertTrue(s.data.value.notes.isEmpty())
    }

    @Test fun elEnlaceDeConsultaEnsenaLaRespuestaYElMaloNoHaceNada() {
        val s = store(AppData(shopping = listOf(ShoppingItem("x", "Leche"))))
        rule.setContent { AllThisIosApp(s, Screen.Incoming(Incoming.Action("compras", emptyMap()))) }
        rule.waitForIdle()
        assertEquals("Te falta 1: Leche.", textOf("auto_accion_mensaje"))
    }

    @Test fun elEnlaceNoValidoLoExplica() {
        val s = store()
        rule.setContent { AllThisIosApp(s, Screen.Incoming(Incoming.Action("movimiento", mapOf("importe" to "mucho")))) }
        rule.waitForIdle()
        rule.onNodeWithTag("auto_accion_no_valida").assertExists()
        rule.onNodeWithTag("auto_accion_hacer").assertDoesNotExist()
        assertTrue(s.data.value.movements.isEmpty())
    }

    @Test fun probarEnAllThisDesdeLaFichaDelCentro() {
        val s = store()
        HostEnv.current = HostInfo(InstallMode.LIVECONTAINER)
        rule.setContent { AllThisIosApp(s, Screen.Automations) }
        rule.onNodeWithTag("auto_lista").performScrollToNode(hasTestTag("auto_propio_accion-compra"))
        rule.onNodeWithTag("auto_propio_accion-compra").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("auto_como_usarla").assertExists()
        assertTrue(textOf("auto_frase").contains("Añadir a la lista de la compra de AllThis"), textOf("auto_frase"))
        assertTrue(textOf("auto_modo").startsWith("Dentro de LiveContainer"), textOf("auto_modo"))
        rule.onNodeWithTag("auto_prueba_texto").performScrollTo().performTextInput("pan y leche")
        rule.onNodeWithTag("auto_probar").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(textOf("auto_prueba_vista_previa").contains("Pan, Leche"), textOf("auto_prueba_vista_previa"))
        assertTrue(s.data.value.shopping.isEmpty())
        rule.onNodeWithTag("auto_prueba_hacer").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf("Pan", "Leche"), s.data.value.shopping.map { it.title })
        rule.onNodeWithTag("auto_accion_mensaje").assertExists()
    }
}
