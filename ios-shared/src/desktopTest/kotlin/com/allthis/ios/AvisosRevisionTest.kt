package com.allthis.ios

import com.allthis.ios.data.AlarmAuth
import com.allthis.ios.data.AlarmPlan
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.Format
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.InstallModes
import com.allthis.ios.data.KmDue
import com.allthis.ios.data.Maintenance
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.Place
import com.allthis.ios.data.PlannedReminder
import com.allthis.ios.data.Rec
import com.allthis.ios.data.ReminderDelivery
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.ReminderTick
import com.allthis.ios.data.Store
import com.allthis.ios.data.SystemAlarms
import com.allthis.ios.data.TechLog
import com.allthis.ios.data.TechLogDisk
import com.allthis.ios.data.Time
import com.allthis.ios.data.TimerItem
import com.allthis.ios.data.Watchdog
import com.allthis.ios.data.checkKmDue
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Revisión de «Agenda: avisos fiables y alarmas» (10-dic): lo que encontraron los dos revisores. Cada prueba falla con el código
 * anterior y pasa con el arreglo (salvo la de la copia antigua, que antes no comprobaba lo que decía).
 */
class AvisosRevisionTest {
    private val direct = HostInfo(InstallMode.DIRECT, iosVersion = "27.0", declared = InstallModes.keysOfInterest.toSet())

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-avisos-revision").toFile().path)
        Notifier.granted = true; Notifier.permissionState = true; Notifier.scheduled = emptyList(); Notifier.schedules = 0
        Notifier.resetReliable(); SystemAlarms.reset(); HostEnv.reset(); ReminderTick.reset(); AppTriggers.reset()
        TechLogDisk.reset(); TechLog.resetSession()
    }

    @After fun despues() { Notifier.resetReliable(); SystemAlarms.reset(); HostEnv.reset(); ReminderTick.reset(); AppTriggers.reset() }

    private fun med(id: String, times: String, start: String? = null, end: String? = null) =
        Rec(id, "med", "Ibuprofeno", date = start, endDate = end, extra = mapOf("times" to times))
    private fun routine(id: String, days: String, time: String, history: List<String> = emptyList()) =
        Rec(id, "routine", "Estirar", history = history, extra = mapOf("days" to days, "time" to time))

    // 1) Rutina hecha hoy antes de su hora y que no vuelve a tocar en los 2 días siguientes.
    @Test fun rutinaHechaHoyQueNoTocaHastaDentroDeVariosDias() {
        // Viernes 11-dic, 10:00: «Lunes, miércoles y viernes» a las 18:00 ya hecha hoy.
        val viernes = LocalDateTime(2026, 12, 11, 10, 0)
        val d = AppData(remindersOn = true, records = listOf(routine("r1", "Lunes, miércoles y viernes", "18:00", listOf("2026-12-11"))))
        val built = ReminderTick.build(d, viernes, 0, false)
        val r = built.list.filter { it.id.startsWith("allthis.rec.r1.routine") }
        assertEquals(listOf("allthis.rec.r1.routine.2026-12-14"), r.map { it.id }, "el lunes a las 18:00, aunque caiga fuera de los 3 días")
        assertEquals(LocalDateTime(2026, 12, 14, 18, 0), r.single().at)
        assertEquals(LocalDateTime(2026, 12, 14, 18, 5), built.list.single { it.id == Watchdog.ID }.at, "y el de seguridad, después")
        // «Fines de semana» hecha el domingo por la mañana: el sábado siguiente.
        val domingo = LocalDateTime(2026, 12, 13, 9, 0)
        val finde = AppData(remindersOn = true, records = listOf(routine("r2", "Fines de semana", "18:00", listOf("2026-12-13"))))
        val b2 = ReminderTick.build(finde, domingo, 0, false)
        assertEquals(listOf("allthis.rec.r2.routine.2026-12-19"), b2.list.filter { it.id.startsWith("allthis.rec.r2.routine") }.map { it.id })
        assertNotNull(b2.list.firstOrNull { it.id == Watchdog.ID })
    }

    // 2) Toma cuyo tratamiento empieza después de mañana.
    @Test fun tomaQueEmpiezaDespuesDeManana() {
        val now = LocalDateTime(2026, 12, 7, 10, 0)
        val d = AppData(remindersOn = true, records = listOf(med("m1", "8, 20", start = "2026-12-10")))
        val built = ReminderTick.build(d, now, 0, false)
        val doses = built.list.filter { it.id.startsWith("allthis.rec.m1.dose") }
        assertEquals(listOf("2026-12-10T08:00", "2026-12-10T20:00", "2026-12-11T08:00", "2026-12-11T20:00"), doses.map { it.at.toString() },
            "las del día que empieza y el siguiente")
        assertTrue(doses.all { it.repeat == null }, "sueltas: un repetitivo avisaría antes de empezar")
        assertEquals(LocalDateTime(2026, 12, 11, 20, 5), built.list.single { it.id == Watchdog.ID }.at)
        // Con fecha de fin el mismo día que empieza: solo esas, sin aviso de seguridad.
        val corto = d.copy(records = listOf(med("m1", "8, 20", start = "2026-12-10", end = "2026-12-10")))
        val b2 = ReminderTick.build(corto, now, 0, false)
        assertEquals(2, b2.list.count { it.id.startsWith("allthis.rec.m1.dose") })
        assertTrue(b2.list.none { it.id == Watchdog.ID })
    }

    // 3) Un aviso por lugar que no cabe no debe programar «Abre AllThis» a +15 min en cada recálculo (abrirla no lo arregla).
    @Test fun lugaresQueNoCabenNoDisparanElAvisoDeSeguridad() {
        val now = LocalDateTime(2026, 12, 7, 10, 0)
        val d = AppData(remindersOn = true,
            records = listOf(med("m1", "8"), med("m2", "21")),
            places = listOf(Place("p1", "Casa", 43.26, -2.93, onArrive = true), Place("p2", "Trabajo", 43.3, -2.9, onArrive = true)))
        // 61 avisos de otras apps: caben 2 (las dos tomas que se repiten); los lugares no.
        val b = ReminderTick.build(d, now, 61, false)
        assertEquals(2, b.status.slots)
        assertEquals(2, b.status.cut)
        assertEquals(2, b.status.cutFixed, "no caben y abrir AllThis no lo arregla")
        assertTrue(b.list.none { it.id == Watchdog.ID }, "sin «Abre AllThis» a los 15 min")
        assertNull(b.status.watchdogAt)
        // La tarjeta lo dice aparte y no promete que entren al abrir AllThis.
        assertFalse(ReminderTick.quotaText(b.status).contains("entrarán"))
        assertTrue(ReminderTick.fixedCutText(b.status, true)!!.startsWith("2 avisos por lugar o que se repiten no caben"))
        assertTrue(ReminderTick.fixedCutText(b.status, true)!!.contains("LiveContainer"))
        assertNull(ReminderTick.fixedCutText(b.status.copy(cutFixed = 0), false))
        // Los sueltos que no caben sí llevan el aviso de seguridad (entran cuando pasan los primeros).
        val tasks = (1..5).map { com.allthis.ios.data.TaskItem("t$it", "Tarea $it", "2026-12-08", createdAt = 0, time = "09:0$it") }
        val b2 = ReminderTick.build(d.copy(places = emptyList(), tasks = tasks), now, 59, false)
        assertEquals(4, b2.status.slots)
        assertEquals(3, b2.status.cut)
        assertEquals(0, b2.status.cutFixed)
        assertEquals(LocalDateTime(2026, 12, 8, 9, 3), b2.status.watchdogAt)
        assertTrue(ReminderTick.quotaText(b2.status).contains("3 no caben ahora"))
    }

    // 4) El aviso de los 500 km no se apunta con los avisos apagados.
    @Test fun avisoDeKmNoSeApuntaConLosAvisosApagados() {
        val v = Rec("v1", "vehicle", "Clio", number = 14_700.0)
        val m = Maintenance("m1", "v1", "Aceite", lastKm = 0.0, everyKm = 15_000.0)
        val off = AppData(remindersOn = false, records = listOf(v), maintenance = listOf(m))
        val t = Time.millis(LocalDateTime(2026, 12, 7, 10, 0))
        assertNull(KmDue.mark(off, t), "apagados: ni se manda ni se marca como avisado")
        // Al activarlos, se apunta (y sale) con ese mismo «próximo».
        val on = KmDue.mark(off.copy(remindersOn = true), t)
        assertEquals(15_000.0, on!!.maintenance.single().kmAlertFor)
        val store = Store().apply { update { off } }
        store.checkKmDue(t)
        assertNull(store.data.value.maintenance.single().kmAlertFor)
    }

    // 5) El parquímetro (urgente) no va como alarma: lo dice Ajustes.
    @Test fun elParquimetroNoVaComoAlarma() {
        val now = LocalDateTime(2026, 12, 7, 10, 0)
        val parking = PlannedReminder("allthis.parking.p1", "Parquímetro", "Quedan 10 min", LocalDateTime(2026, 12, 7, 11, 0), urgent = true)
        val event = PlannedReminder("allthis.event.e.0", "Viaje", "Ahora", LocalDateTime(2026, 12, 8, 9, 0), urgent = true)
        val timer = PlannedReminder("allthis.timer.t", "Temporizador", "Pasta", LocalDateTime(2026, 12, 7, 10, 10))
        val marked = AlarmPlan.mark(listOf(parking, event, timer), now, true)
        assertEquals(listOf("allthis.event.e.0", "allthis.timer.t"), marked.filter { it.alarm }.map { it.id })
        assertTrue(marked.single { it.id == "allthis.parking.p1" }.urgent, "sigue siendo un aviso urgente")
    }

    // 6) Una copia anterior al 10-dic, sin los campos nuevos, se sigue leyendo.
    @Test fun copiaAntiguaSinLosCamposNuevos() {
        val old = """{"remindersOn":true,"maintenance":[{"id":"m1","vehicleId":"v1","type":"Aceite","lastKm":0.0,"everyKm":15000.0}]}"""
        assertFalse(old.contains("realAlarmsOn") || old.contains("kmAlertFor") || old.contains("kmAlertAt"))
        val store = Store("antigua.json")
        store.importJson(old)
        val m = store.data.value.maintenance.single()
        assertEquals("m1", m.id)
        assertEquals(15_000.0, m.everyKm)
        assertNull(m.kmAlertFor)
        assertEquals(0L, m.kmAlertAt)
        assertFalse(store.data.value.realAlarmsOn)
    }

    // 7) Dos recálculos seguidos no lanzan dos sincronizaciones de AlarmKit a la vez (alarmas duplicadas y huérfanas).
    @Test fun lasSincronizacionesDeAlarmasVanUnaTrasOtra() {
        HostEnv.current = direct
        SystemAlarms.auth = AlarmAuth.AUTHORIZED
        SystemAlarms.hold = true
        val d = AppData(realAlarmsOn = true, timers = listOf(TimerItem("t", "Pasta", 600, endsAt = Store.now() + 600_000)))
        val d2 = d.copy(timers = d.timers + TimerItem("u", "Arroz", 900, endsAt = Store.now() + 900_000))
        // Como al volver a primer plano: el gancho y el cambio de hora llegan casi a la vez.
        ReminderTick.run(d, Format.nowLocal(), null, force = true)
        ReminderTick.run(d2, Format.nowLocal(), null, force = true)
        assertEquals(1, SystemAlarms.maxInFlight, "la segunda espera a que acabe la primera")
        assertEquals(1, SystemAlarms.waitingCount)
        assertTrue(SystemAlarms.release())
        assertEquals(1, SystemAlarms.waitingCount, "ahora sale la segunda")
        assertTrue(SystemAlarms.release())
        assertEquals(1, SystemAlarms.maxInFlight)
        assertEquals(2, SystemAlarms.syncs)
        assertEquals(listOf("allthis.timer.t", "allthis.timer.u"), SystemAlarms.current.map { it.key }.sorted())
        // Los avisos se entregan en orden: el último plan es el que queda.
        assertEquals(setOf("allthis.timer.t", "allthis.timer.u"), Notifier.scheduled.filter { it.alarm }.map { it.id }.toSet())
    }

    // 7 b) Si AlarmKit no contesta, no se queda todo parado: pasado el margen, se sigue (y la respuesta tardía no pisa lo nuevo).
    @Test fun siAlarmKitNoContestaSeSigue() {
        HostEnv.current = direct
        SystemAlarms.auth = AlarmAuth.AUTHORIZED
        SystemAlarms.hold = true
        var clock = 1_000_000L
        ReminderDelivery.clock = { clock }
        val d = AppData(realAlarmsOn = true, timers = listOf(TimerItem("t", "Pasta", 600, endsAt = Store.now() + 600_000)))
        ReminderTick.run(d, Format.nowLocal(), null)
        assertEquals(0, Notifier.schedules, "espera a AlarmKit")
        clock += ReminderDelivery.STUCK_MS + 1
        val d2 = d.copy(timers = emptyList())
        ReminderTick.run(d2, Format.nowLocal(), null)
        assertEquals(1, Notifier.schedules, "la que no contestó se entrega sin alarma")
        assertEquals(2, SystemAlarms.syncs)
        // Contesta, tarde, la primera (ya no cuenta) y luego la segunda: lo que queda es el plan nuevo.
        SystemAlarms.release()
        assertEquals(1, Notifier.schedules)
        SystemAlarms.release()
        assertEquals(2, Notifier.schedules)
        assertTrue(Notifier.scheduled.none { it.id == "allthis.timer.t" })
    }

    // Lo que faltaba del encargo (hueco 14, sin depender de la prueba en el iPhone): más de 20 avisos por lugar ya no se pierden sin decir nada.
    @Test fun masDeVeinteAvisosPorLugarSeJuntanPorSitio() {
        val now = LocalDateTime(2026, 12, 7, 10, 0)
        val casa = Place("casa", "Casa", 43.26, -2.93, onArrive = true, onLeave = false)
        // Con 20 o menos, como antes: cada tarea con sus botones.
        val pocas = AppData(remindersOn = true, places = listOf(casa),
            tasks = (1..3).map { com.allthis.ios.data.TaskItem("t$it", "Tarea $it", placeId = "casa", placeLeave = true, createdAt = 0) })
        val p1 = ReminderPlan.plan(pocas, now).filter { it.place != null }
        assertEquals(4, p1.size)
        assertTrue(p1.filter { it.id.startsWith("allthis.task.") }.all { it.category != null })
        // 21 tareas al salir de casa + el aviso al llegar: 22 avisos, 2 zonas.
        val muchas = pocas.copy(tasks = (1..21).map { com.allthis.ios.data.TaskItem("t$it", "Tarea $it", placeId = "casa", placeLeave = true, createdAt = 0) })
        val p2 = ReminderPlan.plan(muchas, now).filter { it.place != null }
        assertEquals(listOf("allthis.place.casa.in", "allthis.task.t1.place.grupo"), p2.map { it.id })
        assertTrue(p2.last().body.startsWith("Tarea 1\nTarea 2"))
        assertEquals(null, p2.last().category, "un aviso para varias tareas no lleva «Hecho»")
        assertEquals("iOS vigila 2 de 20 zonas como mucho. Tienes 22 avisos por lugar: los de un mismo sitio van juntos en uno.",
            com.allthis.ios.data.PlaceGroups.watchingText(muchas, now))
        // 25 sitios distintos: caben 20 y lo dice.
        val sitios = AppData(places = (1..25).map { Place("p$it", "Sitio $it", 43.0 + it / 100.0, -2.9, onArrive = true, onLeave = false) })
        assertEquals(20, ReminderPlan.plan(sitios, now).count { it.place != null })
        assertTrue(com.allthis.ios.data.PlaceGroups.watchingText(sitios, now)!!.endsWith("5 zonas no caben y no avisarán: pausa algún lugar."))
        assertNull(com.allthis.ios.data.PlaceGroups.watchingText(AppData(), now))
    }
}
