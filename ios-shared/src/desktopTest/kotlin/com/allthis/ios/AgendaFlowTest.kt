package com.allthis.ios

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Format
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Agenda del iPhone usada como una persona: tareas, cuentas atrás, calendario, diario y horas de descanso. */
class AgendaFlowTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-agenda-flujo").toFile().path)
        BackupFiles.toPick = null
        BackupFiles.lastShared = null
    }

    private val today get() = Format.today().toString()

    private fun abrir(store: Store, start: Screen) {
        rule.setContent { AllThisIosApp(store, start) }
        rule.waitForIdle()
    }

    @Test fun tareasPorVistasYEdicionCompleta() {
        val store = Store()
        store.addTask("Vieja", "2020-01-01")
        store.addTask("Hoy mismo", today)
        abrir(store, Screen.Tasks)
        rule.onNodeWithText("Vencidas (1)").assertExists()
        rule.onNodeWithText("Hoy (1)").assertExists()
        rule.onNodeWithText("Vencidas").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Vieja").assertExists()
        rule.onNodeWithText("Hoy mismo").assertDoesNotExist()
        rule.onNodeWithText("Todas").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Hoy mismo").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("tarea-editar-titulo").assertExists()
        rule.onNodeWithText("Urgente").performScrollTo().performClick()
        rule.onNodeWithText("Cada 10 min").performScrollTo().performClick()
        rule.onNodeWithText("Hasta 2 veces").performScrollTo().performClick()
        rule.onNodeWithTag("guardar-tarea").performScrollTo().performClick()
        rule.waitForIdle()
        val t = store.data.value.tasks.first { it.title == "Hoy mismo" }
        assertEquals(2, t.priority)
        assertEquals(10, t.nagMinutes)
        assertEquals(2, t.nagMax)
        rule.onNodeWithText("Urgente").assertExists() // la etiqueta en la lista
    }

    @Test fun posponerDesdeLaListaNoCambiaLaFecha() {
        val store = Store()
        store.addTask("Llamar", today)
        abrir(store, Screen.Tasks)
        rule.onNodeWithContentDescription("Posponer tarea").performClick()
        rule.onNodeWithText("1 h").performClick()
        rule.waitForIdle()
        val t = store.data.value.tasks.single()
        assertNotNull(t.snoozeUntil)
        assertEquals(today, t.due)
        assertTrue(rule.onAllNodesWithText("pospuesta a las", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun completarUnaRecurrenteDesdeLaLista() {
        val store = Store()
        store.saveTask(TaskItem("", "Regar", today, createdAt = 0, repeat = Repeat.DAILY))
        abrir(store, Screen.Tasks)
        rule.onNodeWithContentDescription("Marcar como hecha: Regar").performClick()
        rule.waitForIdle()
        val pending = store.data.value.tasks.single { !it.done }
        assertEquals(Format.today().plus(1, DateTimeUnit.DAY).toString(), pending.due)
        rule.onNodeWithText("Hechas (1)").assertExists()
        rule.onNodeWithText("Próximas (1)").assertExists()
    }

    @Test fun cuentaAtrasEditarSinVaciarYDestacar() {
        val store = Store()
        val id = store.saveCountdown(CountdownEvent("", "Boda", "", "2099-06-01"))
        store.update { d -> d.copy(events = d.events.map { it.copy(start = "2026-01-01") }) }
        abrir(store, Screen.Countdown)
        rule.onNodeWithContentDescription("Destacar en Inicio: Boda").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.events.single().pinned)
        rule.onNodeWithText("Boda").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("evento-titulo").assertExists()
        rule.onNodeWithContentDescription("Icono Viaje").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Color Azul").performScrollTo().performClick()
        rule.onNodeWithText("1 semana antes").performScrollTo().performClick()
        rule.onNodeWithTag("guardar-evento").performScrollTo().performClick()
        rule.waitForIdle()
        val e = store.data.value.events.single { it.id == id }
        assertEquals("flight", e.icon)
        assertEquals("blue", e.color)
        assertEquals(setOf("0", "1d", "1w"), e.alerts!!.toSet())
        assertEquals("2026-01-01", e.start) // editar no vacía la cápsula
        assertTrue(e.pinned)
    }

    @Test fun destacadaSaleEnElInicio() {
        val store = Store()
        store.saveCountdown(CountdownEvent("", "Cercana", "", Format.today().plus(3, DateTimeUnit.DAY).toString()))
        store.saveCountdown(CountdownEvent("", "Mi viaje", "", Format.today().plus(90, DateTimeUnit.DAY).toString(), pinned = true))
        abrir(store, Screen.Home)
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("inicio-evento"))
        rule.onNodeWithText("Mi viaje").assertExists()
        rule.onNodeWithText("Cercana").assertDoesNotExist()
    }

    @Test fun calendarioImportaExportaYAbreLaCita() {
        val store = Store()
        val day = Format.today().toString().replace("-", "")
        BackupFiles.toPick = "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nUID:x1\r\nDTSTART;VALUE=DATE:$day\r\nSUMMARY:Cena con Marta\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"
        abrir(store, Screen.Calendar)
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("importar-ics"))
        rule.onNodeWithTag("importar-ics").performClick()
        rule.waitForIdle()
        assertEquals(1, store.data.value.calendar.size)
        rule.onNodeWithTag("mensaje-ics").assertExists()
        rule.onNodeWithTag("exportar-ics").performClick()
        assertEquals("allthis-calendario.ics", BackupFiles.lastShared?.first)
        assertTrue(BackupFiles.lastShared!!.second.contains("SUMMARY:Cena con Marta"))
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Agenda"))
        rule.onNodeWithText("Agenda").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Cena con Marta").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("cita-titulo").assertExists()
    }

    @Test fun diarioRecuerdaHaceUnAno() {
        val store = Store()
        store.saveRec(Rec("", "journal", "Nevó en Madrid", date = Format.today().plus(-1, DateTimeUnit.YEAR).toString()))
        abrir(store, Screen.Journal)
        rule.onNodeWithText("Hace 1 año: Nevó en Madrid").assertExists()
        rule.onNodeWithTag("escribir-diario").assertExists()
    }

    @Test fun agendaYaNoEsParcial() {
        abrir(Store(), Screen.Area("area.agenda"))
        assertTrue(rule.onAllNodesWithText("Parcial").fetchSemanticsNodes().isEmpty())
    }

    @Test fun horasDeDescansoEnAjustes() {
        val store = Store()
        store.update { it.copy(remindersOn = true) }
        abrir(store, Screen.Settings)
        rule.onAllNodes(isToggleable() and hasAnyAncestor(hasTestTag("descanso"))).onFirst().performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.quietOn)
        rule.onNodeWithText("De 22:00 a 08:00", substring = true).assertExists()
        assertEquals(AppData().quietFrom, store.data.value.quietFrom)
    }
}
