package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppTrigger
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.AppleReminders
import com.allthis.ios.data.BackupMerge
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.CarAutoSettings
import com.allthis.ios.data.CarDrop
import com.allthis.ios.data.CarEvent
import com.allthis.ios.data.CarEventKind
import com.allthis.ios.data.CarLog
import com.allthis.ios.data.CarLogEntry
import com.allthis.ios.data.CarOutcome
import com.allthis.ios.data.CarVia
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.DetectedTrip
import com.allthis.ios.data.ExpenseDrop
import com.allthis.ios.data.Format
import com.allthis.ios.data.Geo
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.InboxFormat
import com.allthis.ios.data.InboxItem
import com.allthis.ios.data.InboxParse
import com.allthis.ios.data.InboxParser
import com.allthis.ios.data.Inboxes
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.InstallModes
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Location
import com.allthis.ios.data.MotionTrips
import com.allthis.ios.data.ParkingMeter
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.TechLog
import com.allthis.ios.data.TechLogDisk
import com.allthis.ios.data.Time
import com.allthis.ios.data.Trips
import com.allthis.ios.data.applyCarEvent
import com.allthis.ios.data.setCarAutoParking
import com.allthis.ios.data.setCarAutoTrips
import com.allthis.ios.ui.CarLinks
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Garaje: aparcar y trayectos automáticos (10-dic, plan 3.5). El `CarLogRepository` de Android portado (reanudar con menos de 3 min,
 * km en línea recta, sin duplicar el aparcamiento en 2 min), el buzón «AllThis · Coche», la acción «Evento del coche en AllThis»
 * (modo directo), los enlaces `allthis://trayecto`, la copia y las pantallas. Coordenadas y horas ficticias.
 */
class PlanGarajeTest {
    @get:Rule val rule = createComposeRule()

    private val bilbao = LatLon(43.2630, -2.9350)
    private val vitoria = LatLon(42.8467, -2.6716)
    private val t0 = Time.millis(LocalDateTime(2026, 12, 7, 8, 0))
    private fun min(n: Int) = t0 + n * 60_000L

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-plan-garaje").toFile().path)
        AppleReminders.reset(); Inboxes.reset(); AppTriggers.reset(); TechLogDisk.reset(); TechLog.resetSession(); HostEnv.reset()
        CarDrop.reset(); ExpenseDrop.reset(); CarLog.reset(); CarLinks.clear(); Clipboard.text = null; Location.fake = null
    }

    @After fun despues() { Inboxes.reset(); AppTriggers.reset(); HostEnv.reset(); AppleReminders.reset(); CarDrop.reset(); CarLinks.clear(); Location.fake = null }

    private fun textOf(tag: String): String {
        fun all(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            (if (n.config.contains(SemanticsProperties.Text)) n.config[SemanticsProperties.Text].map { it.text } else emptyList()) + n.children.flatMap { all(it) }
        return all(rule.onNodeWithTag(tag).fetchSemanticsNode()).joinToString(" ")
    }

    private fun Store.drives() = data.value.records.filter { it.kind == "drive" }
    private fun Store.parkings() = data.value.records.filter { it.kind == "parking" }
    private fun ev(kind: CarEventKind, at: Long, pos: LatLon? = null) = CarEvent(kind, at, pos)
    private fun km(a: LatLon, b: LatLon) = kotlin.math.round(Geo.distanceMeters(a, b) / 100.0) / 10.0

    // ───────────── Lectura ─────────────

    @Test fun coordenadasConComaOPuntoYRangos() {
        assertEquals(43.263, CarLog.coord("43,2630", 90.0))
        assertEquals(43.263, CarLog.coord("43.2630", 90.0))
        assertEquals(-2.935, CarLog.coord(" -2,935 º", 180.0))
        assertEquals(-2.935, CarLog.coord("−2.935", 180.0))
        assertNull(CarLog.coord("95,1", 90.0), "latitud fuera de rango")
        assertNull(CarLog.coord("1.234,5", 180.0))
        assertNull(CarLog.coord("norte", 90.0))
        assertEquals(LatLon(43.263, -2.935), CarLog.position(mapOf("lat" to "43,263", "lon" to "-2,935")))
        assertEquals(LatLon(43.263, -2.935), CarLog.position(mapOf("latitud" to "43.263", "longitud" to "-2.935")))
        assertNull(CarLog.position(mapOf("lat" to "0", "lon" to "0")), "0,0 no es una posición")
        assertNull(CarLog.position(mapOf("lat" to "43,2")), "falta la longitud")
        assertEquals(LatLon(43.263, -2.935), CarLog.position(mapOf("coordenadas" to "43,263, -2,935")))
        assertEquals(LatLon(43.263, -2.935), CarLog.position(mapOf("ubicacion" to "43.263,-2.935")))
        assertEquals(12, CarLog.accuracy(mapOf("precision" to "12,4")))
        assertNull(CarLog.accuracy(mapOf("precision" to "-3")))
        assertEquals(CarEventKind.END, CarEventKind.of("Desconectado"))
        assertEquals(CarEventKind.START, CarEventKind.of("INICIO"))
        assertEquals(CarEventKind.LOCATION, CarEventKind.of("ubicación"))
        assertNull(CarEventKind.of("despegar"))
    }

    @Test fun mensajesDelBuzonEnLosCuatroFormatos() {
        fun msg(title: String, notes: String) = assertIs<InboxParse.Ok>(InboxParser.parse(InboxItem("r1", title, notes, t0, "l"))).msg
        val json = CarLog.eventOf(msg("AT|coche", """{"v":1,"tipo":"coche","evento":"fin","lat":"43,263","lon":"-2,935","precision":"8"}"""), CarVia.REMINDER)!!
        assertEquals(CarEventKind.END, json.kind); assertEquals(LatLon(43.263, -2.935), json.pos); assertEquals(8, json.accuracy); assertEquals(t0, json.at)
        val link = CarLog.eventOf(msg("", "allthis://trayecto?evento=inicio&lat=43.263&lon=-2.935"), CarVia.REMINDER)!!
        assertEquals(CarEventKind.START, link.kind); assertEquals(LatLon(43.263, -2.935), link.pos)
        val title = CarLog.eventOf(msg("AT|coche|ubicacion|43,263|-2,935", ""), CarVia.REMINDER)!!
        assertEquals(CarEventKind.LOCATION, title.kind); assertEquals(LatLon(43.263, -2.935), title.pos)
        val text = msg("fin", "")
        assertEquals(InboxFormat.TEXT, text.format)
        assertEquals(CarEventKind.END, CarLog.eventOf(text, CarVia.REMINDER)!!.kind)
        assertNull(CarLog.eventOf(msg("comprar pilas", ""), CarVia.REMINDER))
        // «momento» manda si cae en la semana anterior; si no, la creación.
        assertEquals(t0 - 60_000, CarLog.eventOf(msg("", """{"v":1,"tipo":"coche","evento":"fin","momento":"${t0 - 60_000}"}"""), CarVia.REMINDER)!!.at)
        assertEquals(t0, CarLog.eventOf(msg("", """{"v":1,"tipo":"coche","evento":"fin","momento":"1"}"""), CarVia.REMINDER)!!.at)
        // Enlaces abiertos directamente.
        assertEquals(Incoming.Car(CarEventKind.END), IncomingLinks.parse("allthis://trayecto?evento=fin"))
        assertEquals(Incoming.Car(CarEventKind.START, 43.263, -2.935, null), IncomingLinks.parse("allthis://coche?evento=conectado&lat=43,263&lon=-2,935"))
        assertEquals(Incoming.Car(CarEventKind.PICK_UP), IncomingLinks.parse("allthis://recoger"))
        assertIs<Incoming.Invalid>(IncomingLinks.parse("allthis://trayecto?evento=volar"))
        assertIs<Incoming.Invalid>(IncomingLinks.parse("allthis://trayecto?evento=ubicacion&lat=0&lon=0"))
        val park = assertIs<Incoming.Park>(IncomingLinks.parse("allthis://aparcar?lat=43,263&lon=-2,935"))
        assertEquals(43.263, park.lat)
    }

    // ───────────── CarLog (como Android) ─────────────

    @Test fun inicioYFinConKmEnLineaRectaYAparcamiento() {
        val store = Store()
        store.update { it.copy(records = listOf(Rec("v1", "vehicle", "Clio"))) }
        val a = store.applyCarEvent(ev(CarEventKind.START, min(0), bilbao))
        assertEquals(CarOutcome.STARTED, a.code)
        val open = store.drives().single()
        assertTrue(CarLog.isOpen(open))
        assertEquals("1", open.extra["auto"]); assertEquals("v1", open.extra["vehicle"]); assertEquals("Clio", open.person)
        assertEquals(min(0), open.createdAt, "con la hora del evento, no la de lectura")
        assertEquals(Format.dayOf(min(0)), open.date)
        val b = store.applyCarEvent(ev(CarEventKind.END, min(45), vitoria))
        assertEquals(CarOutcome.ENDED, b.code)
        val d = store.drives().single()
        assertFalse(CarLog.isOpen(d))
        assertEquals(km(bilbao, vitoria), d.number)
        assertEquals("line", d.extra["src"]); assertEquals("Aprox. en línea recta", Trips.source(d)); assertEquals("Atajos (coche)", Trips.detection(d))
        assertEquals(min(0) to min(45), MotionTrips.interval(d))
        assertEquals(45L, Trips.minutesOf(d))
        val p = store.parkings().single()
        assertEquals(b.parkingId, p.id)
        assertEquals(vitoria.lat, p.lat); assertEquals(min(45), p.createdAt); assertEquals(CarLog.SOURCE, p.extra["source"]); assertFalse(p.done)
        // Movimiento no propone el mismo tramo.
        assertTrue(MotionTrips.pending(listOf(DetectedTrip(min(2), min(40))), store.data.value.records, emptyList()).isEmpty())
        // Historial sin coordenadas.
        assertEquals(listOf("inicio", "fin"), store.data.value.carLog.map { it.evento })
        assertFalse(store.data.value.carLog.toString().contains("43.26"))
        assertFalse(TechLogDisk.read().contains("43.26"))
        // Dos vehículos: no se elige ninguno (como Android).
        store.update { it.copy(records = it.records + Rec("v2", "vehicle", "Moto")) }
        store.applyCarEvent(ev(CarEventKind.START, min(300)))
        assertEquals("", store.drives().first { CarLog.isOpen(it) }.person)
    }

    @Test fun reanudaSiVuelveAConectarEnMenosDe3Minutos() {
        val store = Store()
        store.applyCarEvent(ev(CarEventKind.START, min(0), bilbao))
        store.applyCarEvent(ev(CarEventKind.END, min(10), vitoria))
        val first = store.drives().single()
        val r = store.applyCarEvent(ev(CarEventKind.START, min(12)))
        assertEquals(CarOutcome.RESUMED, r.code); assertEquals(first.id, r.driveId)
        val again = store.drives().single()
        assertTrue(CarLog.isOpen(again)); assertNull(again.number); assertNull(CarLog.endOf(again))
        // El aparcamiento de ese corte queda recogido (el coche se movió).
        assertTrue(store.parkings().single().done)
        store.applyCarEvent(ev(CarEventKind.END, min(30), vitoria))
        // Más de 3 minutos después: trayecto nuevo.
        assertEquals(CarOutcome.STARTED, store.applyCarEvent(ev(CarEventKind.START, min(34))).code)
        assertEquals(2, store.drives().size)
        // Un segundo «inicio» con el trayecto ya abierto no crea otro.
        assertEquals(CarOutcome.ALREADY_OPEN, store.applyCarEvent(ev(CarEventKind.START, min(35))).code)
        assertEquals(2, store.drives().size)
    }

    @Test fun finSinUbicacionYUbicacionEnOtroRecordatorio() {
        val store = Store()
        store.applyCarEvent(ev(CarEventKind.START, min(0), bilbao))
        val end = store.applyCarEvent(ev(CarEventKind.END, min(30)))
        assertEquals(CarOutcome.ENDED, end.code)
        assertFalse(end.located)
        assertNull(store.parkings().single().lat, "sin ubicación se guarda igual, con la hora")
        assertNull(store.drives().single().number)
        assertTrue(CarLog.describe(store.data.value, store.data.value.carLog.last()).contains("sin ubicación"))
        val loc = store.applyCarEvent(CarEvent(CarEventKind.LOCATION, min(30) + 20_000, vitoria, 15))
        assertEquals(CarOutcome.LOC_JOINED, loc.code)
        assertEquals(vitoria.lat, store.parkings().single().lat)
        assertEquals("15", store.parkings().single().extra["accuracy"])
        assertEquals(km(bilbao, vitoria), store.drives().single().number)
        assertTrue(store.data.value.carLog.first { it.evento == "fin" }.located)
        // Una segunda ubicación no pisa la primera.
        store.applyCarEvent(ev(CarEventKind.LOCATION, min(31), bilbao))
        assertEquals(vitoria.lat, store.parkings().single().lat)
        // Ubicación sin coordenadas: no hace nada.
        assertEquals(CarOutcome.NO_LOC, store.applyCarEvent(ev(CarEventKind.LOCATION, min(32))).code)
    }

    @Test fun ubicacionQueLlegaAntesQueSuEvento() {
        val store = Store()
        assertEquals(CarOutcome.LOC_WAITING, store.applyCarEvent(ev(CarEventKind.LOCATION, min(0), bilbao)).code)
        assertEquals(min(0), store.data.value.carPendingLoc.at)
        // El «inicio» llega 30 s después: se queda con ella y la gasta.
        store.applyCarEvent(ev(CarEventKind.START, min(0) + 30_000))
        assertEquals(bilbao, CarLog.from(store.drives().single()))
        assertEquals(0, store.data.value.carPendingLoc.at)
        // Una ubicación vieja (más de 2 min) no se une.
        store.applyCarEvent(ev(CarEventKind.LOCATION, min(20), vitoria))
        store.applyCarEvent(ev(CarEventKind.END, min(25)))
        assertNull(store.parkings().single().lat)
    }

    @Test fun repetidosYDesordenados() {
        val store = Store()
        store.applyCarEvent(ev(CarEventKind.START, min(0), bilbao))
        store.applyCarEvent(ev(CarEventKind.END, min(30)))
        // Dos aparatos del coche se desconectan a la vez: un solo aparcamiento, y el segundo trae la ubicación.
        val dup = store.applyCarEvent(ev(CarEventKind.END, min(31), vitoria))
        assertEquals(CarOutcome.PARKED_AGAIN, dup.code)
        assertEquals(1, store.parkings().size)
        assertEquals(vitoria.lat, store.parkings().single().lat)
        // El «inicio» de otro trayecto llega tarde, después de su «fin».
        val store2 = Store("otro.json")
        store2.applyCarEvent(ev(CarEventKind.END, min(60), vitoria))
        val late = store2.applyCarEvent(ev(CarEventKind.START, min(20), bilbao))
        assertEquals(CarOutcome.LATE_START, late.code)
        val d = store2.drives().single()
        assertFalse(CarLog.isOpen(d)); assertEquals(min(20) to min(60), MotionTrips.interval(d)); assertEquals(km(bilbao, vitoria), d.number)
        assertFalse(store2.parkings().single().done, "el inicio tardío no recoge el coche aparcado después")
        // Un «fin» más antiguo que el trayecto en curso no lo cierra.
        store2.applyCarEvent(ev(CarEventKind.START, min(120)))
        val stale = store2.applyCarEvent(ev(CarEventKind.END, min(100)))
        assertEquals(CarOutcome.PARKED_PAST, stale.code)
        assertTrue(CarLog.isOpen(store2.drives().first { CarLog.startOf(it) == min(120) }))
        assertTrue(store2.data.value.records.first { it.id == stale.parkingId }.done, "aparcado antes de arrancar: ya recogido")
    }

    @Test fun noRecogeUnCocheAparcadoDespuesYQuitaElParquimetro() {
        val store = Store()
        store.update { it.copy(records = listOf(Rec("p1", "parking", "Aparcado a las 09:00", createdAt = min(60), date = Format.dayOf(min(60)),
            extra = mapOf(ParkingMeter.KEY_END to min(120).toString(), ParkingMeter.KEY_WARN to "10")))) }
        val early = store.applyCarEvent(ev(CarEventKind.START, min(30)))
        assertEquals("", early.pickedUpId)
        assertFalse(store.parkings().single().done)
        store.applyCarEvent(ev(CarEventKind.END, min(40)))
        val later = store.applyCarEvent(ev(CarEventKind.START, min(90)))
        assertEquals("p1", later.pickedUpId)
        val p1 = store.data.value.records.first { it.id == "p1" }
        assertTrue(p1.done); assertNull(ParkingMeter.endsAt(p1), "el aviso del parquímetro se cancela")
        assertEquals(Format.dayOf(min(90)), p1.doneAt)
        // Nada se ha borrado.
        assertEquals(2, store.parkings().size)
        // «recoger» sin coche aparcado.
        assertEquals(CarOutcome.NOTHING_TO_PICK, store.applyCarEvent(ev(CarEventKind.PICK_UP, min(200))).code)
    }

    @Test fun ajustesApagados() {
        val store = Store()
        store.setCarAutoParking(false); store.setCarAutoTrips(false)
        assertEquals(CarOutcome.OFF, store.applyCarEvent(ev(CarEventKind.START, min(0), bilbao)).code)
        assertEquals(CarOutcome.OFF, store.applyCarEvent(ev(CarEventKind.END, min(30), vitoria)).code)
        assertTrue(store.data.value.records.isEmpty())
        assertEquals(2, store.data.value.carLog.size)
        // Solo aparcamiento: el fin guarda dónde, sin trayectos.
        store.setCarAutoParking(true)
        assertEquals(CarOutcome.PARKED, store.applyCarEvent(ev(CarEventKind.END, min(90), vitoria)).code)
        assertTrue(store.drives().isEmpty()); assertEquals(1, store.parkings().size)
    }

    // ───────────── Buzón, acción y copia ─────────────

    @Test fun buzonDeRecordatoriosAplicaYVaciaLasNotas() {
        val store = Store()
        AppleReminders.access = CalAccess.GRANTED
        // Sin preparar, lo que llegue a la lista espera (no se pierde).
        var msg = ""
        Inboxes.prepare(store, CarLog.INBOX_KEY) { msg = it }
        assertTrue(msg.contains("AllThis · Coche"), msg)
        val list = store.data.value.reminderListIds.getValue(CarLog.INBOX_KEY)
        val r1 = AppleReminders.putInbox(list, "AT|coche", """{"v":1,"tipo":"coche","evento":"inicio"}""", min(0))
        val r2 = AppleReminders.putInbox(list, "AT|coche", """{"v":1,"tipo":"coche","evento":"ubicacion","lat":"43,263","lon":"-2,935"}""", min(0) + 15_000)
        val r3 = AppleReminders.putInbox(list, "AT|coche", """{"v":1,"tipo":"coche","evento":"fin"}""", min(40))
        val r4 = AppleReminders.putInbox(list, "AT|coche", """{"v":1,"tipo":"coche","evento":"ubicacion","lat":"42.8467","lon":"-2.6716"}""", min(40) + 20_000)
        Inboxes.sync(store, AppTrigger.OPEN)
        val d = store.drives().single()
        assertEquals(min(0) to min(40), MotionTrips.interval(d))
        assertEquals(LatLon(43.263, -2.935).let { km(it, vitoria) }, d.number)
        assertEquals(vitoria.lat, store.parkings().single().lat)
        assertTrue(listOf(r1, r2, r3, r4).all { it in AppleReminders.completed }, "se completan, no se borran")
        assertTrue(r2 in AppleReminders.clearedNotes && r4 in AppleReminders.clearedNotes, "la ubicación no se queda en Recordatorios")
        assertFalse(r1 in AppleReminders.clearedNotes)
        assertEquals(4, Inboxes.status.value.lists[CarLog.INBOX_KEY]!!.saved)
        // Volver a leer no repite nada.
        Inboxes.sync(store, AppTrigger.FOREGROUND)
        assertEquals(1, store.drives().size); assertEquals(4, store.data.value.carLog.size)
        // Un texto que no es un evento se descarta (se completa) y queda en el historial.
        AppleReminders.putInbox(list, "comprar pilas", "", min(90))
        Inboxes.sync(store, AppTrigger.MANUAL)
        assertEquals(CarOutcome.UNKNOWN, CarLog.last(store.data.value)!!.code)
        // Las listas-buzón no salen en Tareas.
        assertTrue(Inboxes.isInboxList(store.data.value, list, "AllThis · Coche"))
    }

    @Test fun sinPrepararElBuzonElEventoEspera() {
        val store = Store()
        AppleReminders.access = CalAccess.GRANTED
        Inboxes.prepare(store, "bandeja") { }
        val list = store.data.value.reminderListIds.getValue("bandeja")
        val r = AppleReminders.putInbox(list, "", """{"v":1,"tipo":"coche","evento":"fin"}""", min(0))
        Inboxes.sync(store, AppTrigger.OPEN)
        assertTrue(store.parkings().isEmpty())
        assertFalse(r in AppleReminders.completed, "se queda pendiente hasta preparar «AllThis · Coche»")
    }

    @Test fun accionInstaladaDirectamente() {
        val store = Store()
        CarDrop.put("coche-1-a.json", """{"v":1,"tipo":"coche","evento":"inicio","lat":"43.263000","lon":"-2.935000","creado":"${min(0)}"}""", min(0))
        CarDrop.put("coche-2-b.json", """{"v":1,"tipo":"coche","evento":"fin","lat":"42.846700","lon":"-2.671600","precision":"9","momento":"${min(50)}","creado":"${min(51)}"}""", min(51))
        CarDrop.put("coche-3-c.json", "esto no es json", min(52))
        AppTriggers.fire(store, AppTrigger.OPEN)
        val d = store.drives().single()
        assertEquals(min(0) to min(50), MotionTrips.interval(d), "con la fecha del evento que pasa la acción")
        assertEquals("9", store.parkings().single().extra["accuracy"])
        assertEquals(listOf("coche-1-a.json", "coche-2-b.json"), CarDrop.done)
        assertEquals(CarDrop.SCRUBBED, CarDrop.textOf("coche-2-b.json"), "el archivo tratado se vacía")
        assertEquals(listOf("coche-3-c.json"), CarDrop.failed)
        assertEquals("esto no es json", CarDrop.textOf("coche-3-c.json"), "lo ilegible se aparta sin tocar")
        assertEquals(CarVia.ACTION, store.data.value.carLog.first().via)
        assertTrue(CarLog.lastDrop.value!!.contains("3 archivos"))
        // Ya tratados: no se vuelven a aplicar.
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        assertEquals(1, store.drives().size)
    }

    @Test fun laCopiaLlevaLosAjustesYElHistorial() {
        val d = AppData(carAuto = CarAutoSettings(parking = false), carLog = listOf(CarLogEntry("e1", min(0), "fin", CarVia.REMINDER, CarOutcome.PARKED, true, parkingId = "p")))
        val r = BackupMerge.fill(AppData(), d)
        assertEquals(d.carAuto, r.data.carAuto)
        assertEquals(d.carLog, r.data.carLog)
        assertEquals(0, r.items, "el historial no cuenta como elementos nuevos")
        val many = AppData(carLog = (1..150).map { CarLogEntry("e$it", min(it), "fin", CarVia.REMINDER, CarOutcome.PARKED) })
        assertEquals(CarLog.MAX_LOG, BackupMerge.fill(AppData(), many).data.carLog.size)
    }

    @Test fun pasosDelAsistentePorModo() {
        val lc = CarLog.steps(CarLog.GUIDE_CARPLAY, action = false).joinToString("\n")
        assertTrue(lc.contains("AllThis · Coche") && lc.contains("\"evento\":\"fin\"") && lc.contains("Se desconecta"))
        assertFalse(lc.contains(CarLog.ACTION_NAME))
        val direct = CarLog.steps(CarLog.GUIDE_FOCUS, action = true).joinToString("\n")
        assertTrue(direct.contains(CarLog.ACTION_NAME) && direct.contains("Al desactivarse"))
        assertTrue(CarLog.steps(CarLog.GUIDE_BLUETOOTH, action = true).any { it.contains("hay que probarla") })
    }

    // ───────────── Pantallas ─────────────

    @Test fun pantallaPrepararAsistenteYEnlaces() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.CarAuto) }
        rule.waitForIdle()
        assertTrue(textOf("coche-modo").contains("Instalada directamente"))
        assertTrue(textOf("coche-accion").startsWith("Disponible"), textOf("coche-accion"))
        // Preparar: primero se explica y después se pide el permiso.
        rule.onNodeWithTag("coche-buzon-preparar").performScrollTo().performClick()
        rule.onNodeWithTag("coche-buzon-aviso").assertExists()
        assertEquals(0, AppleReminders.requests)
        rule.onNodeWithTag("coche-buzon-seguir").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(textOf("coche-buzon-estado").startsWith("Preparado"), textOf("coche-buzon-estado"))
        // Llega un fin con ubicación y se revisa.
        val list = store.data.value.reminderListIds.getValue(CarLog.INBOX_KEY)
        AppleReminders.putInbox(list, "AT|coche", """{"v":1,"tipo":"coche","evento":"fin","lat":"42,8467","lon":"-2,6716"}""", Store.now() - 60_000)
        rule.onNodeWithTag("coche-revisar").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, store.parkings().size)
        assertTrue(textOf("coche-ultimo").contains("Aparcamiento guardado"), textOf("coche-ultimo"))
        assertTrue(textOf("coche-historial").contains("Termina el trayecto"))
        // Probar el buzón: no guarda nada.
        rule.onNodeWithTag("coche-buzon-probar").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(textOf("coche-mensaje").contains("La prueba ha llegado"), textOf("coche-mensaje"))
        assertEquals(1, store.parkings().size)
        // Asistente: Bluetooth avisa de que la desconexión hay que probarla.
        rule.onNodeWithText("Bluetooth").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("coche-aviso-bluetooth").assertExists()
        assertTrue(textOf("coche-pasos").contains(CarLog.ACTION_NAME))
        // Interruptores.
        rule.onNodeWithTag("coche-trayectos").performScrollTo().onChildren().filterToOne(isToggleable()).performClick()
        rule.waitForIdle()
        assertFalse(store.data.value.carAuto.trips)
        // Enlace de respaldo: instalada directamente, allthis:// tal cual.
        rule.onNodeWithTag("coche-enlace-fin").performScrollTo().performClick()
        assertEquals("allthis://trayecto?evento=fin", Clipboard.text)
    }

    @Test fun pantallaDentroDeLiveContainer() {
        HostEnv.current = HostInfo(InstallMode.LIVECONTAINER, "LiveContainer", "3.8.0", "AllThis.app", "C1", "27.0", InstallModes.keysOfInterest.toSet() - InstallModes.ALARMS_KEY)
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.CarAuto) }
        rule.waitForIdle()
        assertTrue(textOf("coche-accion").contains("LiveContainer #1567"))
        assertTrue(textOf("coche-pasos").contains("AllThis · Coche"))
        assertFalse(textOf("coche-pasos").contains(CarLog.ACTION_NAME))
        rule.onNodeWithTag("coche-enlace-inicio").performScrollTo().performClick()
        assertTrue(Clipboard.text!!.startsWith("livecontainer://livecontainer-launch?bundle-name=AllThis.app"), Clipboard.text)
    }

    @Test fun enlaceDelCochePideLaUbicacionYAplica() {
        val store = Store()
        Location.fake = vitoria
        val now = Store.now()
        store.applyCarEvent(ev(CarEventKind.START, now - 20 * 60_000, bilbao))
        rule.setContent { AllThisIosApp(store, Screen.Incoming(Incoming.Car(CarEventKind.END, receivedAt = now))) }
        rule.waitForIdle()
        assertTrue(textOf("coche-enlace-hecho").contains("Trayecto terminado"), textOf("coche-enlace-hecho"))
        assertEquals(vitoria.lat, store.parkings().single().lat)
        assertEquals(CarVia.LINK, CarLog.last(store.data.value)!!.via)
        // Volver a la pantalla no lo aplica dos veces.
        CarLinks.apply(Incoming.Car(CarEventKind.END, receivedAt = now), store)
        assertEquals(1, store.parkings().size)
    }

    @Test fun enlaceSinUbicacionGuardaIgualYLoDice() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Incoming(Incoming.Car(CarEventKind.END, receivedAt = Store.now()))) }
        rule.waitForIdle()
        rule.onNodeWithTag("coche-enlace-sin-ubicacion").assertExists()
        assertNull(store.parkings().single().lat)
    }

    @Test fun desdeAparcamientoVacio() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Records("garage.parking")) }
        rule.waitForIdle()
        rule.onNodeWithTag("ir-coche-automatico").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("coche-pantalla").assertExists()
    }

    @Test fun aparcamientoDelCocheSinUbicacionLoDiceYSeLlegaDesdeElGaraje() {
        val store = Store()
        store.applyCarEvent(ev(CarEventKind.END, Store.now() - 60_000))
        rule.setContent { AllThisIosApp(store, Screen.Records("garage.parking")) }
        rule.waitForIdle()
        rule.onNodeWithTag("aparcamiento-sin-ubicacion").assertExists()
        // Con coche aparcado, la tarjeta y el mapa van primero: el acceso está en el Garaje y en Trayectos.
        rule.onNodeWithTag("ir-coche-automatico").assertDoesNotExist()
    }

    @Test fun desdeElGarajeYDesdeTrayectos() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Garage) }
        rule.waitForIdle()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("garaje-coche-automatico"))
        rule.onNodeWithTag("garaje-coche-automatico").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("coche-pantalla").assertExists()
        assertTrue(textOf("coche-ultimo").contains("Todavía no ha llegado ningún evento"), textOf("coche-ultimo"))
    }

    @Test fun desdeLaListaDeTrayectos() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Records("garage.trips")) }
        rule.waitForIdle()
        rule.onNodeWithTag("ir-coche-automatico").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("coche-pantalla").assertExists()
    }
}
