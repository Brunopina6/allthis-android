package com.allthis.ios

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import com.allthis.ios.data.DetectedTrip
import com.allthis.ios.data.Format
import com.allthis.ios.data.LocalFiles
import com.allthis.ios.data.MotionAccess
import com.allthis.ios.data.MotionActivity
import com.allthis.ios.data.MotionSample
import com.allthis.ios.data.MotionTrips
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.Time
import com.allthis.ios.data.dismissMotionTrip
import com.allthis.ios.data.saveMotionTrip
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Trayectos detectados con Movimiento (Core Motion): tramos en coche, descartes, guardar y la pantalla con el doble. */
class MotionTripsTest {
    @get:Rule val rule = createComposeRule()

    private val min = 60_000L
    /** Un lunes a las 8:00 (hora local) como origen de las muestras de las pruebas de lógica. */
    private val t0 = Time.millis(LocalDateTime(LocalDate(2026, 11, 30), LocalTime(8, 0)))

    private fun car(at: Long, conf: Int = 2, stationary: Boolean = false) = MotionSample(t0 + at * min, automotive = true, stationary = stationary, confidence = conf)
    private fun still(at: Long) = MotionSample(t0 + at * min, automotive = false, stationary = true)
    private fun walk(at: Long) = MotionSample(t0 + at * min, automotive = false, walking = true)
    private fun trip(a: Long, b: Long) = DetectedTrip(t0 + a * min, t0 + b * min)

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-movimiento").toFile().path)
        MotionActivity.reset()
    }

    @After fun recoger() {
        rule.waitForIdle()
        MotionActivity.reset()
    }

    // ───────────── Lógica ─────────────

    @Test fun unenSemaforosYDescartanCortosDudososYEnCurso() {
        val samples = listOf(
            car(0), still(10), car(12), car(20, stationary = true), walk(30), // semáforo de 2 min y parado en coche: un solo tramo 0–30
            car(60), still(62), // 2 min: demasiado corto
            car(120, conf = 0), still(140), // confianza baja: no se propone
            car(200, conf = 1), walk(210), car(216), still(230), // parada de 6 min: dos tramos
            car(300), // sigue en coche: en curso, aún no se propone
        )
        assertEquals(listOf(trip(0, 30), trip(200, 210), trip(216, 230)), MotionTrips.segments(samples.shuffled(), t0 + 320 * min))
        // Mitad o más con confianza media o alta: sí vale.
        assertEquals(listOf(trip(0, 20)), MotionTrips.segments(listOf(car(0, conf = 0), car(10, conf = 1), still(20)), t0 + 60 * min))
        assertEquals(emptyList(), MotionTrips.segments(emptyList(), t0))
        assertEquals(emptyList(), MotionTrips.segments(listOf(still(0), walk(5)), t0 + 60 * min))
        assertEquals(24L, trip(0, 24).minutes)
    }

    @Test fun noProponeLoYaGuardadoNiLoDescartado() {
        val trips = listOf(trip(0, 30), trip(200, 210), trip(300, 340), trip(400, 420))
        val records = listOf(
            // Guardado desde Movimiento (con sus ms).
            Rec("a", "drive", "Ida", extra = mapOf("motionStart" to "${t0 + 5 * min}", "motionEnd" to "${t0 + 25 * min}")),
            // Escrito a mano con salida y llegada: 8:00 + 300 min = 13:00 → 13:10–13:30.
            Rec("b", "drive", "Comida", date = "2026-11-30", extra = mapOf("start" to "13:10", "end" to "13:30")),
            // Sin horas: no se puede saber si se solapa.
            Rec("c", "drive", "Sin horas", date = "2026-11-30"),
            Rec("d", "vehicle", "Coche"),
        )
        val pending = MotionTrips.pending(trips, records, dismissed = listOf(trip(200, 210).key, "basura"))
        assertEquals(listOf(trip(400, 420)), pending)
        assertEquals(listOf(trip(400, 420), trip(300, 340)), MotionTrips.pending(trips.drop(2), emptyList(), emptyList()))
        // Llegada antes que la salida: es del día siguiente.
        val night = MotionTrips.interval(Rec("n", "drive", "Noche", date = "2026-11-30", extra = mapOf("start" to "23:50", "end" to "00:20")))!!
        assertEquals(30 * min, night.second - night.first)
        assertNull(MotionTrips.interval(Rec("x", "drive", "Mal", date = "2026-11-30", extra = mapOf("start" to "25:00", "end" to "10:00"))))
    }

    @Test fun guardarCreaElTrayectoConSusHorasYElVehiculoPorDefecto() {
        val store = Store()
        val coche = store.saveRec(Rec("", "vehicle", "Coche"))
        val moto = store.saveRec(Rec("", "vehicle", "Moto"))
        store.saveRec(Rec("", "drive", "Ayer", date = "2026-11-29", number = 5.0, person = "Moto", extra = mapOf("vehicle" to moto)))
        assertEquals(moto, MotionTrips.defaultVehicle(store.data.value.records)?.id)
        assertEquals(coche, MotionTrips.defaultVehicle(store.data.value.records.filter { it.kind == "vehicle" })?.id)
        assertNull(MotionTrips.defaultVehicle(emptyList()))
        val t = trip(0, 32)
        val id = store.saveMotionTrip(t)
        val r = store.data.value.records.first { it.id == id }
        assertEquals("drive", r.kind); assertEquals("2026-11-30", r.date); assertNull(r.number)
        assertEquals("Moto", r.person); assertEquals(moto, r.extra["vehicle"])
        assertEquals("08:00", r.extra["start"]); assertEquals("08:32", r.extra["end"]); assertEquals("motion", r.extra["source"])
        assertEquals("Trayecto de las 08:00", r.title)
        // Ya guardado: no se vuelve a proponer.
        assertEquals(emptyList(), MotionTrips.pending(listOf(t), store.data.value.records, emptyList()))
        assertEquals("${Format.date("2026-11-30")} · 08:00 – 08:32 · 32 min", MotionTrips.label(t))
    }

    @Test fun losDescartesSeGuardanYLosDatosAntiguosSeLeen() {
        // Datos de antes de esta versión: sin los campos nuevos.
        LocalFiles.write(Store.FILE, """{"version":1,"records":[{"id":"v","kind":"vehicle","title":"Coche"}]}""")
        val store = Store()
        assertFalse(store.data.value.motionTripsOn)
        assertEquals(emptyList(), store.data.value.motionDismissed)
        assertEquals(1, store.data.value.records.size)
        store.dismissMotionTrip(trip(0, 30)); store.dismissMotionTrip(trip(0, 30))
        assertEquals(listOf(trip(0, 30).key), Store().data.value.motionDismissed)
        assertEquals(1, Store().data.value.records.size)
    }

    // ───────────── Pantalla con el doble ─────────────

    /** Muestras de anteayer (dentro de los 7 días): un trayecto de 25 min y otro de 40 min. */
    private fun recientes(): Pair<DetectedTrip, DetectedTrip> {
        val base = Store.now() - 2 * 24 * 60 * min
        MotionActivity.samples = mutableListOf(
            MotionSample(base, automotive = true), MotionSample(base + 25 * min, automotive = false, walking = true),
            MotionSample(base + 300 * min, automotive = true), MotionSample(base + 340 * min, automotive = false, stationary = true),
            // Fuera de los 7 días: no se pide.
            MotionSample(Store.now() - 9 * 24 * 60 * min, automotive = true),
        )
        return DetectedTrip(base, base + 25 * min) to DetectedTrip(base + 300 * min, base + 340 * min)
    }

    @Test fun activarPidePermisoYEnsenaLosTramos() {
        val store = Store()
        store.saveRec(Rec("", "vehicle", "Coche"))
        val (first, second) = recientes()
        rule.setContent { AllThisIosApp(store, Screen.GarageTrips) }
        see("movimiento-explicacion").assertTextContains("Bluetooth", substring = true)
        rule.onNodeWithTag("movimiento-explicacion").assertTextContains("7 días", substring = true)
        // Apagado por defecto: no se consulta nada.
        rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag("movimiento-activar"))).assertIsOff()
        assertTrue(MotionActivity.queries.isEmpty())
        rule.onNodeWithTag("trayectos-detectados").assertDoesNotExist()
        toggle()
        rule.waitForIdle()
        assertEquals(1, MotionActivity.requests)
        assertTrue(store.data.value.motionTripsOn)
        val (from, to) = MotionActivity.queries.single()
        assertEquals(MotionTrips.WINDOW_MS, to - from)
        see("detectado-0").assertTextContains(MotionTrips.label(second))
        see("detectado-1").assertTextContains(MotionTrips.label(first))
        rule.onNodeWithTag("detectado-2").assertDoesNotExist()
        // «No era yo»: desaparece y queda guardado.
        rule.onNodeWithTag("detectado-descartar-0").performClick()
        rule.waitForIdle()
        assertEquals(listOf(second.key), store.data.value.motionDismissed)
        see("detectado-0").assertTextContains(MotionTrips.label(first))
        rule.onNodeWithTag("detectado-1").assertDoesNotExist()
        // «Guardar»: crea el trayecto con sus horas y el coche, y abre su ficha para poner los km.
        rule.onNodeWithTag("detectado-guardar-0").performClick()
        rule.waitForIdle()
        val saved = store.data.value.records.single { it.kind == "drive" }
        assertEquals(first.start.toString(), saved.extra["motionStart"]); assertEquals("Coche", saved.person); assertNull(saved.number)
        rule.onNodeWithTag("campo-number").assertExists()
    }

    @Test fun alAbrirConsultaYSinNadaLoDice() {
        val store = Store()
        store.setMotionTripsOn()
        MotionActivity.access = MotionAccess.GRANTED
        val (first, second) = recientes()
        store.dismissMotionTrip(first); store.dismissMotionTrip(second)
        rule.setContent { AllThisIosApp(store, Screen.GarageTrips) }
        rule.waitForIdle()
        assertEquals(1, MotionActivity.queries.size)
        see("movimiento-vacio").assertExists()
        assertEquals(0, MotionActivity.requests)
    }

    @Test fun sinPermisoNoSeActivaYExplicaComoDarlo() {
        val store = Store()
        MotionActivity.grantOnRequest = false
        rule.setContent { AllThisIosApp(store, Screen.GarageTrips) }
        toggle()
        rule.waitForIdle()
        assertFalse(store.data.value.motionTripsOn)
        rule.onNodeWithTag("movimiento-permiso").assertTextContains("Movimiento y forma física", substring = true)
        rule.onNodeWithTag("trayectos-detectados").assertDoesNotExist()
        assertTrue(MotionActivity.queries.isEmpty())
    }

    @Test fun sinCoprocesadorLoDice() {
        val store = Store()
        MotionActivity.isAvailable = false
        rule.setContent { AllThisIosApp(store, Screen.GarageTrips) }
        toggle()
        rule.waitForIdle()
        assertFalse(store.data.value.motionTripsOn)
        rule.onNodeWithTag("movimiento-permiso").assertTextContains(MotionAccess.explain(MotionAccess.UNAVAILABLE))
    }

    private fun see(tag: String) = rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(tag)).let { rule.onNodeWithTag(tag) }
    private fun toggle() { see("movimiento-activar"); rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag("movimiento-activar"))).performClick() }

    private fun Store.setMotionTripsOn() = update { it.copy(motionTripsOn = true) }
}
