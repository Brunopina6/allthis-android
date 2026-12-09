package com.allthis.ios

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppleCalendar
import com.allthis.ios.data.AppleEvent
import com.allthis.ios.data.AppleMerge
import com.allthis.ios.data.AppleReminder
import com.allthis.ios.data.AppleReminders
import com.allthis.ios.data.AppleRemindersFeed
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.IPhoneBackup
import com.allthis.ios.data.Movement
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.OwnCalendar
import com.allthis.ios.data.OwnCalendarSync
import com.allthis.ios.data.ReminderFeed
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskHint
import com.allthis.ios.data.TaskHintKind
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.Tasks
import com.allthis.ios.data.WeekReview
import com.allthis.ios.data.applyTaskHint
import com.allthis.ios.data.moveTask
import com.allthis.ios.data.removeOwnCalendar
import com.allthis.ios.data.setAppleReminderList
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Arreglos de la revisión de las funciones nuevas de la agenda (9-dic): el calendario «AllThis» se comprueba contra lo que de
 * verdad hay en el Calendario de Apple (copias, «Deshacer la última restauración», otro iPhone, identificadores perdidos), las
 * repeticiones a fin de mes, «Al lunes» y la hora habitual sin mover la serie, las listas de Recordatorios, el permiso de avisos
 * del repaso y la media de gasto del repaso.
 */
class RevisionFuncionesAgendaTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-revision-agenda").toFile().path)
        AppleCalendar.reset()
        AppleReminders.reset()
        AppleRemindersFeed.clear()
        Notifier.granted = true
    }

    private val today get() = com.allthis.ios.data.Format.today()
    private fun d(s: String) = LocalDate.parse(s)
    private fun day(n: Int) = today.plus(n, DateTimeUnit.DAY).toString()
    private fun scrollTo(tag: String) = rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))
    private fun toggle(tag: String) { scrollTo(tag); rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag(tag))).performClick(); rule.waitForIdle() }

    /** Títulos de los eventos que hay en los calendarios llamados «AllThis». */
    private fun ownTitles(): List<String> = AppleCalendar.ownEvents.values.filter { AppleCalendar.calendars[it.first] == OwnCalendar.TITLE }.map { it.second.title }.sorted()

    private fun calendarStore(vararg events: CountdownEvent): Store {
        AppleCalendar.access = CalAccess.GRANTED
        val store = Store()
        store.update { it.copy(ownCalOn = true, ownCalKinds = listOf(OwnCalendar.COUNTDOWN), events = events.toList()) }
        return store
    }

    // ---------- Calendario «AllThis»: lo apuntado se comprueba contra el calendario de verdad ----------

    @Test fun restaurarUnaCopiaVuelveAPonerLaCuentaAtrasEnElCalendario() {
        val x = CountdownEvent("x", "Viaje", today.toString(), day(5))
        val store = calendarStore(x)
        OwnCalendarSync.run(store)
        // (1) Copia con X ya en el calendario «AllThis».
        val backup = IPhoneBackup.dataJson(store.data.value)
        // (2) Se borra X: la sincronización quita su evento.
        store.update { it.copy(events = emptyList()) }
        OwnCalendarSync.run(store)
        assertEquals(emptyList(), ownTitles())
        // (3) Se restaura la copia: vuelve X y también el enlace viejo cd.x con su huella.
        store.restoreIPhone(backup)
        assertTrue(store.data.value.events.any { it.id == "x" })
        // (4) Al sincronizar, el enlace no lleva a ningún evento: se vuelve a crear.
        OwnCalendarSync.run(store)
        assertEquals(listOf("Viaje"), ownTitles())
        val link = store.data.value.ownCalLinks.getValue("cd.x")
        assertTrue(link in AppleCalendar.ownEvents)
    }

    @Test fun deshacerLaRestauracionNoDejaEventosHuerfanos() {
        val store = calendarStore()
        OwnCalendarSync.run(store)
        val y = CountdownEvent("y", "Concierto", today.toString(), day(9))
        val backup = IPhoneBackup.dataJson(store.data.value.copy(events = listOf(y)))
        store.restoreIPhone(backup)
        OwnCalendarSync.run(store)
        assertEquals(listOf("Concierto"), ownTitles())
        // «Deshacer la última restauración»: Y y su enlace desaparecen de los datos, pero su evento sigue en el calendario.
        store.undoRestore()
        assertTrue(store.data.value.events.isEmpty())
        OwnCalendarSync.run(store)
        assertEquals(emptyList(), ownTitles(), "el evento de Y no puede quedarse para siempre en el calendario «AllThis»")
    }

    @Test fun siLaPersonaBorraUnEventoEnCalendarioSeVuelveAPoner() {
        val store = calendarStore(CountdownEvent("x", "Viaje", today.toString(), day(5)))
        OwnCalendarSync.run(store)
        AppleCalendar.ownEvents.remove(store.data.value.ownCalLinks.getValue("cd.x"))
        OwnCalendarSync.run(store)
        assertEquals(listOf("Viaje"), ownTitles())
    }

    @Test fun otroIphoneOIdentificadorPerdidoNoCreaOtroCalendario() {
        val store = calendarStore(CountdownEvent("x", "Viaje", today.toString(), day(5)))
        OwnCalendarSync.run(store)
        val first = store.data.value.ownCalId
        // iCloud hace una sincronización completa (o se restaura en otro iPhone): el identificador guardado ya no vale.
        store.update { it.copy(ownCalId = "perdido") }
        OwnCalendarSync.run(store)
        assertEquals(1, AppleCalendar.calendars.values.count { it == OwnCalendar.TITLE })
        assertEquals(first, store.data.value.ownCalId)
        assertEquals(listOf("Viaje"), ownTitles())
        // Se reinstala sin la copia: ni identificador ni enlaces. Se usa el mismo calendario y su evento, sin duplicar.
        store.update { it.copy(ownCalId = "", ownCalLinks = emptyMap(), ownCalSigs = emptyMap()) }
        OwnCalendarSync.run(store)
        assertEquals(1, AppleCalendar.calendars.values.count { it == OwnCalendar.TITLE })
        assertEquals(listOf("Viaje"), ownTitles())
        // Un evento que la persona apuntó a mano en el calendario «AllThis» no se toca.
        AppleCalendar.ownEvents["mio"] = first to com.allthis.ios.data.OwnCalItem("", "Lo mío", today.toString())
        OwnCalendarSync.run(store)
        assertTrue("mio" in AppleCalendar.ownEvents)
    }

    @Test fun quitarElCalendarioSinEncontrarloNoDiceQueSeHaQuitado() {
        val store = calendarStore(CountdownEvent("x", "Viaje", today.toString(), day(5)))
        OwnCalendarSync.run(store)
        // Identificador perdido, pero el calendario sigue: se encuentra por su nombre y se quita.
        store.update { it.copy(ownCalId = "perdido") }
        val msg = store.removeOwnCalendar()
        assertTrue(msg?.contains("quitado") == true, msg)
        assertTrue(AppleCalendar.calendars.isEmpty())
        // No hay ningún calendario «AllThis»: se dice, y no que se ha quitado.
        store.update { it.copy(ownCalId = "perdido", ownCalOn = true) }
        val msg2 = store.removeOwnCalendar()
        assertTrue(msg2?.contains("No estaba") == true, msg2)
        assertEquals("", store.data.value.ownCalId)
    }

    @Test fun antesDePedirElPermisoSeExplicaQueSeCreaYSeEscribeElCalendario() {
        // Permiso sin pedir: antes de que iOS lo pida, la tarjeta dice qué hará AllThis con él; cancelar no pide nada.
        val store = Store()
        store.update { it.copy(events = listOf(CountdownEvent("c1", "Viaje", today.toString(), day(3)))) }
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        toggle("calendario-allthis-on")
        rule.onNodeWithTag("calendario-allthis-explicacion").assertExists()
        assertEquals(0, AppleCalendar.requests)
        assertFalse(store.data.value.ownCalOn)
        rule.onNodeWithTag("confirmar-calendario-allthis").performClick()
        rule.waitForIdle()
        assertEquals(1, AppleCalendar.requests)
        assertTrue(store.data.value.ownCalOn)
        assertEquals(listOf("Viaje"), ownTitles())
    }

    @Test fun losEventosDeOtroCalendarioAllThisTampocoSalenDosVeces() {
        val d = AppData(ownCalId = "cal-2")
        val apple = listOf(AppleEvent("e1", "Viaje", "2026-12-12", calendar = OwnCalendar.TITLE, calendarId = "cal-viejo"), AppleEvent("e2", "Cena", "2026-12-12", calendar = "Casa", calendarId = "casa"))
        assertEquals(listOf("e2"), AppleMerge.visible(apple, d).map { it.id })
    }

    // ---------- Repeticiones a fin de mes como en AllThis ----------

    @Test fun lasCuentasAtrasDelDia31Y29DeFebreroSalenEnLasMismasFechasQueEnAllThis() {
        val data = AppData(ownCalOn = true, ownCalKinds = listOf(OwnCalendar.COUNTDOWN), events = listOf(
            CountdownEvent("m", "Pagar el alquiler", "2026-01-01", "2026-01-31", repeat = Repeat.MONTHLY),
            CountdownEvent("b", "Cumpleaños de Leo", "2024-01-01", "2024-02-29", repeat = Repeat.YEARLY),
            CountdownEvent("ok", "Riego", "2026-01-01", "2026-01-15", repeat = Repeat.MONTHLY),
        ))
        val items = OwnCalendar.items(data, d("2027-02-20"))
        // Ni una regla mensual desde un día 29-31 ni una anual desde el 29-feb: EventKit se saltaría los meses cortos.
        assertTrue(items.none { it.repeat == Repeat.MONTHLY && it.date.substring(8).toInt() > 28 }, items.toString())
        assertTrue(items.none { it.repeat == Repeat.YEARLY && it.date.endsWith("-02-29") }, items.toString())
        val rent = items.filter { it.title == "Pagar el alquiler" }.map { it.date }
        assertTrue("2027-02-28" in rent && "2027-03-31" in rent && "2027-04-30" in rent, rent.toString())
        assertTrue(items.single { it.title == "Cumpleaños de Leo" }.date == "2027-02-28")
        // Lo que no se recorta sigue con su regla de siempre.
        assertEquals(Repeat.MONTHLY, items.single { it.title == "Riego" }.repeat)
    }

    // ---------- «Al lunes» y la hora habitual no mueven la serie ----------

    @Test fun alLunesEnUnaTareaQueSeRepiteSoloMueveEstaVez() {
        val store = Store()
        store.update { it.copy(tasks = listOf(TaskItem("c", "Sacar el contenedor", due = "2026-12-10", createdAt = 0, repeat = Repeat.WEEKLY, anchor = "2026-12-03"))) }
        store.moveTask("c", "2026-12-14")
        val t = store.data.value.tasks.single()
        assertEquals("2026-12-14", t.due)
        assertEquals("2026-12-03", t.anchor, "la serie sigue siendo de los jueves")
        // Al completarla el lunes, la siguiente vuelve a ser jueves.
        val next = Tasks.toggle(t, d("2026-12-14"), 1).single { it.id == "c" }
        assertEquals("2026-12-17", next.due)
    }

    @Test fun ponerLaHoraHabitualNoMueveLaSerie() {
        val store = Store()
        store.update { it.copy(tasks = listOf(TaskItem("a", "Pagar alquiler", due = "2026-02-28", createdAt = 0, repeat = Repeat.MONTHLY, anchor = "2026-01-31"))) }
        store.applyTaskHint(TaskHint("hour.pagar alquiler", TaskHintKind.HOUR, "", "a", "Pagar alquiler", time = "09:00"))
        val t = store.data.value.tasks.single()
        assertEquals("09:00", t.time)
        assertEquals("2026-01-31", t.anchor)
        assertEquals("2026-03-31", Tasks.toggle(t, d("2026-02-28"), 1).single { it.id == "a" }.due)
    }

    // ---------- Recordatorios ----------

    @Test fun noSePuedeQuitarLaUltimaListaDeRecordatorios() {
        val store = Store()
        val all = listOf("A", "B")
        store.setAppleReminderList("A", false, all)
        assertEquals(listOf("B"), store.data.value.appleReminderLists)
        // Quitar la última dejaría la lista vacía, que significa «todas»: no se quita.
        store.setAppleReminderList("B", false, all)
        assertEquals(listOf("B"), store.data.value.appleReminderLists)
    }

    @Test fun elRecordatorioDeUnaTareaBorradaVuelveASalir() {
        val r = AppleReminder("r1", "Comprar pilas")
        val d = AppData(appleReminderLinks = mapOf("borrada" to "r1"))
        assertEquals(listOf("r1"), ReminderFeed.visible(listOf(r), d).map { it.id })
        // Mientras la tarea siga en AllThis, no sale dos veces.
        val d2 = d.copy(tasks = listOf(TaskItem("borrada", "Comprar pilas", createdAt = 0)))
        assertTrue(ReminderFeed.visible(listOf(r), d2).isEmpty())
    }

    // ---------- Repaso semanal ----------

    @Test fun elRepasoPidePermisoDeAvisosYSinElNoSeEnciende() {
        Notifier.granted = false
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        toggle("repaso-on")
        assertFalse(store.data.value.weekReviewOn)
        rule.onNodeWithTag("repaso-permiso").assertExists()
        Notifier.granted = true
        toggle("repaso-on")
        assertTrue(store.data.value.weekReviewOn)
    }

    @Test fun laMediaDelRepasoNoCuentaLaPrimeraSemanaAMedias() {
        val ms = listOf(
            Movement("a", 3000, false, "Comida", date = "2026-11-29", createdAt = 0), // domingo: única cosa de su semana
            Movement("b", 15000, false, "Comida", date = "2026-12-02", createdAt = 0),
            Movement("c", 15000, false, "Comida", date = "2026-12-09", createdAt = 0),
        )
        val r = WeekReview.build(AppData(movements = ms), d("2026-12-13")) { com.allthis.ios.data.Format.dayOf(it) }
        assertEquals(15000, r.avgWeekCents)
        assertEquals("Has gastado 150,00 € esta semana; tu media es de 150,00 € (más o menos lo mismo).", WeekReview.spendingLine(r))
    }

    @Test fun elRepasoAbiertoEntreSemanaComparaLosMismosDias() {
        val ms = listOf(
            Movement("a", 1000, false, "Comida", date = "2026-11-30", createdAt = 0), // lunes
            Movement("b", 9000, false, "Comida", date = "2026-12-05", createdAt = 0), // sábado
            Movement("c", 3000, false, "Comida", date = "2026-12-08", createdAt = 0), // martes
            Movement("d", 7000, false, "Comida", date = "2026-12-12", createdAt = 0), // sábado
            Movement("e", 2000, false, "Comida", date = "2026-12-15", createdAt = 0), // martes de esta semana
        )
        val r = WeekReview.build(AppData(movements = ms), d("2026-12-15")) { com.allthis.ios.data.Format.dayOf(it) }
        assertEquals(2000, r.spentCents)
        // De lunes a martes se suele llevar (10 + 30) / 2 = 20 €, no la media de semanas enteras (100 €).
        assertEquals(2000, r.avgWeekCents)
        assertEquals("Has gastado 20,00 € esta semana; a estas alturas sueles llevar 20,00 € (más o menos lo mismo).", WeekReview.spendingLine(r))
    }
}
