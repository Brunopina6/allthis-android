package com.allthis.ios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.assertTextContains
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Calc
import com.allthis.ios.data.ClockEntry
import com.allthis.ios.data.ClockMath
import com.allthis.ios.data.Daily
import com.allthis.ios.data.EcbRates
import com.allthis.ios.data.Net
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.Time
import com.allthis.ios.data.TimerItem
import com.allthis.ios.data.TripCost
import com.allthis.ios.data.Units
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Fichaje, temporizadores, calculadoras, trayecto y resumen diario. */
class ToolsTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-herramientas").toFile().path)
        Notifier.granted = true
        Notifier.scheduled = emptyList()
        BackupFiles.lastShared = null
        Net.fake = null
    }

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0) = Time.millis(LocalDateTime(y, m, d, h, min))

    @Test fun calculadora() {
        assertEquals(14.0, Calc.eval("2+3*4"))
        assertEquals(20.0, Calc.eval("(2+3)×4"))
        assertEquals(37.5, Calc.eval("12,5*3"))
        assertEquals(1024.0, Calc.eval("2^10"))
        assertEquals(9.0, Calc.eval("raiz(81)"))
        assertEquals(0.15, Calc.eval("15%"))
        assertEquals(-4.0, Calc.eval("−(2+2)"))
        assertEquals(0.5, Calc.eval("sen(30)"), 1e-9)
        assertFailsWith<Calc.Error> { Calc.eval("5/0") }
        assertFailsWith<Calc.Error> { Calc.eval("(1+2") }
        assertEquals("1.234,5", Calc.show(1234.5))
        assertEquals("−0,25", Calc.show(-0.25))
        assertEquals(1234.5, Calc.parse("1.234,5"))
        assertEquals(12.5, Calc.parse("12.5"))
    }

    @Test fun unidadesYTrayecto() {
        assertEquals(212.0, Units.convert("Temperatura", 100.0, "°C", "°F")!!, 1e-9)
        assertEquals(1.609344, Units.convert("Longitud", 1.0, "milla", "km")!!, 1e-9)
        assertEquals(20.0, Units.convert("Consumo", 5.0, "l/100 km", "km/l")!!, 1e-9)
        val r = TripCost.calc(km = 100.0, per100 = 6.0, price = 1.5, people = 2, roundTrip = true, tolls = 5.0)!!
        assertEquals(12.0, r.liters, 1e-9)
        assertEquals(28.0, r.total, 1e-9)
        assertEquals(14.0, r.perPerson, 1e-9)
    }

    @Test fun fichajeCuentaHorasYPausas() {
        val l = listOf(
            ClockEntry("a", at(2026, 12, 7, 9), at(2026, 12, 7, 17), pauseMinutes = 30), // lunes 7,5 h
            ClockEntry("b", at(2026, 12, 8, 8), at(2026, 12, 8, 15)), // martes 7 h
            ClockEntry("c", at(2026, 12, 4, 9), at(2026, 12, 4, 14)), // viernes anterior: otra semana
        )
        val now = at(2026, 12, 9, 12)
        val day = LocalDate(2026, 12, 9)
        assertEquals(870, ClockMath.weekMinutes(l, day, now))
        assertEquals(870L - 40 * 60, ClockMath.weekBalance(l, day, 40.0, now))
        assertTrue(ClockMath.csv(l, now).lines()[1].startsWith("2026-12-04;09:00;14:00;0;300"))
        assertEquals("7 h 30 min", Time.hours(450))
    }

    @Test fun ficharEntradaYSalidaDesdeLaPantalla() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Clock) }
        rule.onNodeWithText("Fichar entrada").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.clock.single().end == null)
        rule.onNodeWithText("Fichar salida").performClick()
        rule.waitForIdle()
        assertTrue(Store().data.value.clock.single().end != null)
        rule.onNodeWithTag("jornada").performTextReplacement("37,5")
        rule.waitForIdle()
        assertEquals(37.5, Store().data.value.weeklyHours)
        rule.onNodeWithContentDescription("Exportar CSV").assertExists()
    }

    @Test fun temporizadorAvisaYSePausa() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Timers) }
        rule.onNodeWithTag("minutos").performTextReplacement("2")
        rule.onNodeWithTag("nombre-temporizador").performTextInput("Pasta")
        rule.onNodeWithTag("empezar").performClick()
        rule.waitForIdle()
        val t = store.data.value.timers.single()
        assertEquals("Pasta", t.label)
        assertTrue(t.running)
        rule.waitUntil(3000) { Notifier.scheduled.any { it.id == "allthis.timer.${t.id}" } }
        assertEquals("Pasta: se acabó el tiempo", Notifier.scheduled.single().body)
        rule.onNodeWithText("Pausar").performClick()
        rule.waitForIdle()
        val p = Store().data.value.timers.single()
        assertTrue(!p.running && p.leftMs in 115_000..120_000)
        rule.waitUntil(3000) { Notifier.scheduled.isEmpty() }
        rule.onNodeWithText("+1 min").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.timers.single().leftMs > 170_000)
    }

    @Test fun temporizadoresAvisanAunqueLosAvisosGeneralesEstenApagados() {
        val now = LocalDateTime(2026, 12, 7, 10, 0)
        val d = AppData(remindersOn = false, timers = listOf(TimerItem("t", "Huevos", 600, endsAt = Time.millis(LocalDateTime(2026, 12, 7, 10, 10)))))
        assertEquals(listOf("allthis.timer.t"), ReminderPlan.plan(d, now).map { it.id })
    }

    @Test fun resumenDiario() {
        val d = AppData(dailyOn = true, dailyHour = 7, tasks = listOf(TaskItem("1", "Llamar al banco", "2026-12-08", createdAt = 0)))
        assertEquals(listOf("1 tarea: Llamar al banco"), Daily.lines(d, LocalDate(2026, 12, 8)))
        val plan = ReminderPlan.plan(d, LocalDateTime(2026, 12, 7, 20, 0))
        assertEquals(LocalDateTime(2026, 12, 8, 7, 0), plan.first().at)
        assertTrue(plan.all { it.id.startsWith("allthis.daily.") })
    }

    @Test fun monedasConTiposDelBce() {
        val xml = """<Cube time='2026-12-04'><Cube currency='USD' rate='1.0500'/><Cube currency='GBP' rate='0.8400'/></Cube>"""
        val t = EcbRates.parse(xml)!!
        assertEquals(105.0, t.convert(100.0, "EUR", "USD")!!, 1e-9)
        assertEquals(100.0, t.convert(84.0, "GBP", "EUR")!!, 1e-9)
        Net.fake = { if (it == EcbRates.URL) xml else null }
        rule.setContent { AllThisIosApp(Store(), Screen.Calc) }
        rule.onNodeWithText("Monedas").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("resultado").assertTextContains("105 USD")
    }

    @Test fun calculadoraDesdeLaPantalla() {
        rule.setContent { AllThisIosApp(Store(), Screen.Calc) }
        rule.onNodeWithTag("operacion").performTextInput("(20+5)/2")
        rule.waitForIdle()
        rule.onNodeWithTag("resultado").assertTextContains("= 12,5")
        rule.onNodeWithText("IVA").performClick()
        rule.onNodeWithTag("importe-iva").performTextInput("100")
        rule.waitForIdle()
        rule.onNodeWithTag("resultado").assertTextContains("121 €", substring = true)
    }

    @Test fun trayectoDesdeLaPantalla() {
        rule.setContent { AllThisIosApp(Store(), Screen.TripCalc) }
        rule.onNodeWithTag("km").performTextInput("200")
        rule.onNodeWithTag("consumo").performTextReplacement("5")
        rule.onNodeWithTag("precio").performTextReplacement("1,60")
        rule.waitForIdle()
        rule.onNodeWithText("16 €").assertExists()
    }
}
