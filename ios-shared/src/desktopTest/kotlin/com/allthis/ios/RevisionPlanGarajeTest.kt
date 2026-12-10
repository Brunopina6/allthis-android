package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.data.AppTrigger
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.AppleReminders
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.CarDrop
import com.allthis.ios.data.CarEvent
import com.allthis.ios.data.CarEventKind
import com.allthis.ios.data.CarLog
import com.allthis.ios.data.CarOutcome
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.ExpenseDrop
import com.allthis.ios.data.Geo
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.Inboxes
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Location
import com.allthis.ios.data.ParkingMeter
import com.allthis.ios.data.Store
import com.allthis.ios.data.TechLog
import com.allthis.ios.data.TechLogDisk
import com.allthis.ios.data.Time
import com.allthis.ios.data.Trips
import com.allthis.ios.data.applyCarEvent
import com.allthis.ios.ui.CarLinks
import kotlinx.datetime.LocalDateTime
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
 * Revisión del Garaje (10-dic, dos revisores): aparcar y trayectos automáticos. Cada prueba falla con el código anterior y pasa
 * con el arreglo. Coordenadas y horas ficticias.
 */
class RevisionPlanGarajeTest {
    @get:Rule val rule = createComposeRule()

    private val bilbao = LatLon(43.2630, -2.9350)
    private val vitoria = LatLon(42.8467, -2.6716)
    private val corte = LatLon(43.1000, -2.8000)
    private val t0 = Time.millis(LocalDateTime(2026, 12, 7, 8, 0))
    private fun min(n: Int) = t0 + n * 60_000L
    private fun sec(n: Int) = n * 1_000L

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-revision-garaje").toFile().path)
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

    // 1) La ubicación del «fin» de un corte que llega cuando el trayecto ya se ha reanudado no se queda como llegada.
    @Test fun ubicacionDeUnCorteNoSeQuedaEnElTrayectoReanudado() {
        val store = Store()
        store.applyCarEvent(ev(CarEventKind.START, min(0), bilbao))
        val cut = min(120)
        store.applyCarEvent(ev(CarEventKind.END, cut))                                            // fin 10:00:00
        assertEquals(CarOutcome.RESUMED, store.applyCarEvent(ev(CarEventKind.START, cut + sec(40))).code)   // inicio 10:00:40
        store.applyCarEvent(ev(CarEventKind.LOCATION, cut + sec(45), corte))                       // ubicación del fin
        store.applyCarEvent(ev(CarEventKind.LOCATION, cut + sec(55), corte))                       // ubicación del inicio
        val open = store.drives().single()
        assertTrue(CarLog.isOpen(open))
        assertNull(CarLog.to(open), "un trayecto en curso no tiene llegada")
        // El aparcamiento del corte (ya recogido) sí se queda con su ubicación.
        assertEquals(corte.lat, store.parkings().first { it.createdAt == cut }.lat)
        // El fin de verdad, sin ubicación, y su ubicación en otro recordatorio.
        store.applyCarEvent(ev(CarEventKind.END, min(150)))
        assertEquals(CarOutcome.LOC_JOINED, store.applyCarEvent(ev(CarEventKind.LOCATION, min(150) + sec(15), vitoria)).code)
        val d = store.drives().single()
        assertEquals(vitoria, CarLog.to(d))
        assertEquals(km(bilbao, vitoria), d.number)
    }

    @Test fun laUbicacionDeUnInicioQueNoAbrioElTrayectoNoCambiaLaSalida() {
        val store = Store()
        store.applyCarEvent(ev(CarEventKind.START, min(0)))
        // Un segundo «inicio» (CarPlay y Bluetooth a la vez) no abre otro trayecto: su ubicación no es la salida.
        assertEquals(CarOutcome.ALREADY_OPEN, store.applyCarEvent(ev(CarEventKind.START, min(30))).code)
        store.applyCarEvent(ev(CarEventKind.LOCATION, min(30) + sec(10), corte))
        assertNull(CarLog.from(store.drives().single()))
    }

    // 2) Un trayecto abierto no dura para siempre: si se perdió el «fin», el siguiente «inicio» empieza otro.
    @Test fun sinElFinElSiguienteInicioEmpiezaOtroTrayecto() {
        val store = Store()
        store.applyCarEvent(ev(CarEventKind.START, min(0), bilbao))                  // lunes 08:00, en casa
        // El fin de las 08:30 no salta.
        val r = store.applyCarEvent(ev(CarEventKind.START, min(600), vitoria))       // lunes 18:00
        assertEquals(CarOutcome.STARTED_LOST_END, r.code)
        store.applyCarEvent(ev(CarEventKind.END, min(630), bilbao))                  // lunes 18:30, en casa
        val drives = store.drives().sortedBy { CarLog.startOf(it) }
        assertEquals(2, drives.size)
        val lost = drives[0]
        assertFalse(CarLog.isOpen(lost))
        assertNull(CarLog.endOf(lost), "no se inventa la llegada")
        assertNull(Trips.minutesOf(lost), "no suma 630 minutos al volante")
        assertNull(lost.number)
        assertEquals("1", lost.extra[CarLog.KEY_LOST_END])
        assertEquals(30L, Trips.minutesOf(drives[1]))
        assertEquals(km(vitoria, bilbao), drives[1].number)
        assertTrue(CarLog.describe(store.data.value, store.data.value.carLog.first { it.at == min(600) }).contains("sin llegada"))
    }

    @Test fun unFinMuyPosteriorNoCierraUnTrayectoDeHaceMuchasHoras() {
        val store = Store()
        store.applyCarEvent(ev(CarEventKind.START, min(0), bilbao))
        // Se pierden el fin y el siguiente inicio: el fin del día siguiente no cierra el trayecto de ayer.
        val r = store.applyCarEvent(ev(CarEventKind.END, min(24 * 60 + 30), vitoria))
        assertEquals(CarOutcome.LOST_END, r.code)
        val d = store.drives().single()
        assertFalse(CarLog.isOpen(d)); assertNull(CarLog.endOf(d)); assertNull(Trips.minutesOf(d))
        // El aparcamiento sí se guarda.
        assertEquals(vitoria.lat, ParkingMeter.current(store.data.value.records)!!.lat)
    }

    @Test fun unInicioRepetidoDuranteUnTrayectoLargoNoLoParte() {
        val store = Store()
        store.applyCarEvent(ev(CarEventKind.START, min(0), bilbao))
        // Un corte del Bluetooth a las 2 h sin «fin»: sigue el mismo trayecto.
        assertEquals(CarOutcome.ALREADY_OPEN, store.applyCarEvent(ev(CarEventKind.START, min(120))).code)
        assertEquals(CarOutcome.ENDED, store.applyCarEvent(ev(CarEventKind.END, min(150), vitoria)).code)
        assertEquals(150L, Trips.minutesOf(store.drives().single()))
    }

    // 3) Un aparcamiento ya recogido no cuenta como «el mismo» si el coche arrancó entre medias.
    @Test fun finDespuesDeReanudarGuardaOtroAparcamiento() {
        val store = Store()
        store.applyCarEvent(ev(CarEventKind.START, min(0), bilbao))
        val t = min(60)
        store.applyCarEvent(ev(CarEventKind.END, t))                          // 18:00:00, P1
        assertEquals(CarOutcome.RESUMED, store.applyCarEvent(ev(CarEventKind.START, t + sec(20))).code)   // P1 recogido
        val r = store.applyCarEvent(ev(CarEventKind.END, t + sec(50), vitoria))
        assertEquals(CarOutcome.ENDED, r.code)
        val cur = ParkingMeter.current(store.data.value.records)
        assertNotNull(cur, "el coche está aparcado")
        assertEquals(r.parkingId, cur.id)
        assertEquals(vitoria.lat, cur.lat)
        assertEquals(2, store.parkings().size)
        // Dos avisos seguidos sin arrancar entre medias siguen siendo el mismo.
        assertEquals(CarOutcome.PARKED_AGAIN, store.applyCarEvent(ev(CarEventKind.END, t + sec(70))).code)
        assertEquals(2, store.parkings().size)
    }

    // 4) y 7) Con las coordenadas en el título, al completar también se cambia el título.
    @Test fun lasCoordenadasDelTituloNoSeQuedanEnRecordatorios() {
        val store = Store()
        AppleReminders.access = CalAccess.GRANTED
        Inboxes.prepare(store, CarLog.INBOX_KEY) { }
        val list = store.data.value.reminderListIds.getValue(CarLog.INBOX_KEY)
        val a = AppleReminders.putInbox(list, "AT|coche|fin|43,263|-2,935", "", min(0))
        val b = AppleReminders.putInbox(list, "allthis://trayecto?evento=fin&lat=42.8467&lon=-2.6716", "", min(300))
        val c = AppleReminders.putInbox(list, "AT|coche", """{"v":1,"tipo":"coche","evento":"fin","lat":"43,263","lon":"-2,935"}""", min(600))
        val d = AppleReminders.putInbox(list, "AT|coche|inicio", "", min(900))
        Inboxes.sync(store, AppTrigger.OPEN)
        assertTrue(listOf(a, b, c, d).all { it in AppleReminders.completed })
        assertEquals("AT|coche", AppleReminders.titleOf(a))
        assertEquals("AT|trayecto", AppleReminders.titleOf(b))
        assertEquals("AT|coche", AppleReminders.titleOf(c))
        assertEquals("AT|coche|inicio", AppleReminders.titleOf(d), "sin coordenadas no se toca")
        assertEquals(3, store.parkings().size)
    }

    @Test fun tituloNeutro() {
        fun t(title: String, notes: String = "") = Inboxes.scrubbedTitle(com.allthis.ios.data.InboxItem("x", title, notes, min(0), "l"))
        assertEquals("AT|coche", t("AT|coche|ubicacion|43,2|-2,9"))
        assertNull(t("AT|coche", """{"v":1,"tipo":"coche","evento":"fin"}"""))
        assertNull(t(""))
        assertEquals("AT|trayecto", t("allthis://trayecto?evento=fin&lat=43.2&lon=-2.9"))
    }

    // 6) La receta de la acción manda el evento antes de pedir la ubicación (si «Obtener ubicación actual» falla, el atajo se para).
    @Test fun recetaDeLaAccionGuardaElEventoAntesDeLaUbicacion() {
        for (g in listOf(CarLog.GUIDE_CARPLAY, CarLog.GUIDE_BLUETOOTH, CarLog.GUIDE_FOCUS)) {
            val steps = CarLog.steps(g, action = true)
            val event = steps.indexOfFirst { it.contains(CarLog.ACTION_NAME) && it.contains("Empieza el trayecto") }
            val location = steps.indexOfFirst { it.contains("Obtener ubicación actual") }
            assertTrue(event >= 0 && location > event, steps.joinToString("\n"))
            assertTrue(steps[location].contains("Solo la ubicación"), steps[location])
            assertFalse(steps.joinToString("\n").contains("la acción guarda igual el evento"))
        }
    }

    // 8) El asistente no se contradice sobre compartir automatizaciones.
    @Test fun asistenteSinContradiccionSobreCompartir() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.CarAuto) }
        rule.waitForIdle()
        val all = textOf("coche-asistente")
        assertFalse(all.contains("no se pueden compartir"), all)
        assertTrue(all.contains("llegan desactivadas"), all)
    }

    // 9) La acción del coche solo se da por disponible si sus metadatos están en la app.
    @Test fun sinLosMetadatosDeLaAccionDelCocheNoSeDaPorDisponible() {
        CarDrop.metadata = false
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.CarAuto) }
        rule.waitForIdle()
        assertTrue(textOf("coche-accion").startsWith("No disponible"), textOf("coche-accion"))
        assertFalse(textOf("coche-pasos").contains(CarLog.ACTION_NAME))
    }

    // 5) El botón del resumen de trayectos lleva a la pantalla.
    @Test fun desdeElResumenDeTrayectos() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.GarageTrips) }
        rule.waitForIdle()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("trayectos-ir-coche"))
        rule.onNodeWithTag("trayectos-ir-coche").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("coche-pantalla").assertExists()
        assertTrue(textOf("coche-ultimo").contains("Todavía no ha llegado ningún evento"), textOf("coche-ultimo"))
    }
}
