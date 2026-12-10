package com.allthis.ios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Daily
import com.allthis.ios.data.DailySummary
import com.allthis.ios.data.DaySummary
import com.allthis.ios.data.DocExpiry
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.Format
import com.allthis.ios.data.Movement
import com.allthis.ios.data.NotificationActions
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.Rec
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.ShoppingItem
import com.allthis.ios.data.Store
import com.allthis.ios.data.SummaryKind
import com.allthis.ios.data.SummarySection
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.Time
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.plus
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Resumen de la mañana y de la noche, documentos que caducan en el resumen y «Posponer» desde el aviso. */
class ResumenAvisosTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-resumen").toFile().path)
        Notifier.granted = true
        Notifier.scheduled = emptyList()
    }

    private val day = LocalDate(2026, 12, 8)
    private fun doc(id: String, title: String, expires: String?) = DocItem(id, title, "$title.pdf", "docs/$id.pdf", expires = expires)

    // ---------- Documentos que caducan ----------

    @Test fun documentosQueCaducanEnElResumenDiario() {
        val d = AppData(docs = listOf(
            doc("1", "DNI", "2026-12-20"),        // en 12 días
            doc("2", "Seguro coche", "2026-11-30"), // ya caducado
            doc("3", "Pasaporte", "2027-03-01"),  // lejos: no sale
            doc("4", "Contrato", null),           // sin caducidad
            doc("5", "Carné", "2026-12-08"),      // hoy
        ))
        assertEquals(
            listOf("Documento caducado: «Seguro coche» (el 30 nov 2026)", "Documento caduca hoy: «Carné»", "Documento caduca en 12 días: «DNI»"),
            Daily.lines(d, day),
        )
        // Justo en el límite de 30 días sí; a los 31, no.
        assertEquals(1, DocExpiry.lines(AppData(docs = listOf(doc("a", "A", "2027-01-07"))), day).size)
        assertEquals(0, DocExpiry.lines(AppData(docs = listOf(doc("a", "A", "2027-01-08"))), day).size)
        // Muchos: los 5 primeros y «y N más».
        val many = AppData(docs = (1..7).map { doc("$it", "Doc $it", "2026-12-1$it") })
        val l = DocExpiry.lines(many, day)
        assertEquals(6, l.size)
        assertEquals("Documentos: y 2 más", l.last())
        // En el resumen del Asistente, mañana no repite los documentos (ya salen hoy).
        val s = DaySummary.of(d, day)
        assertTrue(s.todayLines.any { it.contains("DNI") })
        assertTrue(s.tomorrowLines.none { it.startsWith("Documento") })
    }

    // ---------- Resumen de la mañana y de la noche ----------

    private fun datos() = AppData(
        tasks = listOf(
            TaskItem("t1", "Llamar al banco", "2026-12-08", createdAt = 0, time = "10:00"),
            TaskItem("t2", "Devolver libro", "2026-12-05", createdAt = 0),
            TaskItem("t3", "Pagar la luz", "2026-12-08", done = true, doneAt = Time.millis(LocalDateTime(2026, 12, 8, 11, 0)), createdAt = 0),
            TaskItem("t4", "Revisar coche", "2026-12-09", createdAt = 0),
        ),
        shopping = listOf(ShoppingItem("s1", "Leche"), ShoppingItem("s2", "Pan"), ShoppingItem("s3", "Café", done = true)),
        movements = listOf(
            Movement("m1", 1250, false, "Comida", date = "2026-12-08", createdAt = 0),
            Movement("m2", 500, false, "Ocio", date = "2026-12-08", createdAt = 0),
            Movement("m3", 200000, true, "Nómina", date = "2026-12-08", createdAt = 0),
            Movement("m4", 999, false, "Ocio", date = "2026-12-07", createdAt = 0),
        ),
        records = listOf(
            Rec("r1", "routine", "Estirar", note = "Cuello\nEspalda", history = listOf("2026-12-08")),
            Rec("r2", "routine", "Leer"),
            Rec("r3", "errand", "Renovar padrón", date = "2026-12-10"),
            Rec("r4", "lasttime", "Limpiar filtro", date = "2026-11-01", everyDays = 30),
            // Datos de salud: nunca deben salir.
            Rec("h1", "med", "Ibuprofeno", date = "2026-12-08"),
            Rec("h2", "appointment", "Cardiólogo", date = "2026-12-09"),
            Rec("h3", "period", "Regla", date = "2026-12-08"),
            Rec("h4", "emergency", "Alergia a la penicilina"),
        ),
        docs = listOf(doc("d1", "DNI", "2026-12-20")),
    )

    @Test fun apartadosDeLaMananaYDeLaNoche() {
        val m = DailySummary.build(datos(), SummaryKind.MORNING, day).associate { it.section to it.lines }
        assertEquals(listOf("Pendiente desde el 5 dic 2026: Devolver libro", "10:00 · Llamar al banco"), m[SummarySection.TASKS])
        assertEquals(listOf("Estirar (2 pasos)", "Leer"), m[SummarySection.ROUTINES])
        assertEquals(listOf("Plazo en 2 días: Renovar padrón"), m[SummarySection.ERRANDS])
        assertEquals(listOf("Limpiar filtro (última: 1 nov 2026)"), m[SummarySection.LASTTIME])
        assertEquals(listOf("2 cosas en la lista de la compra"), m[SummarySection.SHOPPING])
        assertEquals(listOf("Documento caduca en 12 días: «DNI»"), m[SummarySection.DOCS])
        assertNull(m[SummarySection.DONE], "lo hecho hoy es de la noche")

        val e = DailySummary.build(datos(), SummaryKind.EVENING, day).associate { it.section to it.lines }
        assertEquals(listOf("✓ Estirar", "Sin completar: Leer"), e[SummarySection.ROUTINES])
        assertEquals(listOf("1 completada", "✓ Pagar la luz"), e[SummarySection.DONE])
        assertEquals(listOf("${Format.money(1750)} en 2 movimientos"), e[SummarySection.SPENT])
        assertEquals(listOf("Revisar coche"), e[SummarySection.TOMORROW])
        assertNull(e[SummarySection.TASKS])
    }

    @Test fun nuncaIncluyeDatosDeSalud() {
        val d = datos().copy(dailyOn = true, eveningOn = true)
        val text = SummaryKind.entries.joinToString("\n") { DailySummary.long(DailySummary.build(d, it, day)) } +
            ReminderPlan.plan(d, LocalDateTime(2026, 12, 8, 0, 0)).filter { it.id.startsWith("allthis.daily.") }.joinToString("\n") { it.body }
        listOf("Ibuprofeno", "Cardiólogo", "Regla", "penicilina").forEach { assertFalse(text.contains(it), "no debe salir «$it»") }
    }

    @Test fun apartadosApagados() {
        val d = datos().copy(summaryOff = listOf("TASKS", "DOCS", "SPENT"))
        val m = DailySummary.build(d, SummaryKind.MORNING, day).map { it.section }
        assertFalse(SummarySection.TASKS in m)
        assertFalse(SummarySection.DOCS in m)
        assertTrue(SummarySection.SHOPPING in m)
        assertFalse(SummarySection.SPENT in DailySummary.build(d, SummaryKind.EVENING, day).map { it.section })
        // Todo apagado: no hay nada y no se avisa.
        val off = datos().copy(summaryOff = SummarySection.entries.map { it.name }, dailyOn = true, eveningOn = true)
        assertTrue(ReminderPlan.plan(off, LocalDateTime(2026, 12, 8, 0, 0)).none { it.id.startsWith("allthis.daily.") })
    }

    @Test fun avisosDeLaMananaYDeLaNocheASuHora() {
        val d = datos().copy(dailyOn = true, dailyHour = 7, dailyMinute = 30, eveningOn = true, eveningHour = 21, eveningMinute = 15)
        val plan = ReminderPlan.plan(d, LocalDateTime(2026, 12, 8, 6, 0)).filter { it.id.startsWith("allthis.daily.") }
        val am = plan.first { it.id == "allthis.daily.2026-12-08" }
        assertEquals(LocalDateTime(2026, 12, 8, 7, 30), am.at)
        assertEquals("Resumen de la mañana", am.title)
        assertTrue(am.body.startsWith("Pendiente desde el 5 dic 2026: Devolver libro (+1) · "), am.body)
        val pm = plan.first { it.id == "allthis.daily.pm.2026-12-08" }
        assertEquals(LocalDateTime(2026, 12, 8, 21, 15), pm.at)
        assertEquals("Resumen de la noche", pm.title)
        assertTrue(pm.body.contains("1 completada (+1)"), pm.body)
        // Sin la noche activada solo queda la mañana.
        val onlyAm = ReminderPlan.plan(d.copy(eveningOn = false), LocalDateTime(2026, 12, 8, 6, 0))
        assertTrue(onlyAm.none { it.id.startsWith("allthis.daily.pm.") })
        assertTrue(onlyAm.any { it.id == "allthis.daily.2026-12-08" })
    }

    @Test fun datosAntiguosSinCamposNuevos() {
        val json = Json { ignoreUnknownKeys = true }
        val d = json.decodeFromString(AppData.serializer(), """{"version":1,"dailyOn":true,"dailyHour":7}""")
        assertTrue(d.dailyOn)
        assertEquals(7, d.dailyHour)
        assertEquals(0, d.dailyMinute)
        assertFalse(d.eveningOn)
        assertEquals(21, d.eveningHour)
        assertEquals(emptyList(), d.summaryOff)
    }

    @Test fun ajustesDelResumenEnElStore() {
        val store = Store()
        store.setMorningTime(7, 45)
        store.setEvening(true)
        store.setEveningTime(22, 5)
        store.setSummarySection("DOCS", false)
        store.setSummarySection("DOCS", false)
        assertEquals(listOf("DOCS"), store.data.value.summaryOff)
        store.setSummarySection("DOCS", true)
        val d = store.data.value
        assertEquals(listOf(7, 45, 22, 5), listOf(d.dailyHour, d.dailyMinute, d.eveningHour, d.eveningMinute))
        assertTrue(d.eveningOn)
        assertEquals(emptyList(), d.summaryOff)
        // Se guarda en el archivo.
        assertEquals(d, Store().data.value)
    }

    // ---------- Posponer desde el aviso ----------

    @Test fun avisosDeTareasLlevanLosBotones() {
        val d = AppData(remindersOn = true, tasks = listOf(TaskItem("abc", "Llamar", "2026-12-08", createdAt = 0, time = "10:00", nagMinutes = 15, nagMax = 2)))
        val plan = ReminderPlan.plan(d, LocalDateTime(2026, 12, 8, 8, 0))
        val tasks = plan.filter { it.id.startsWith("allthis.task.") }
        assertEquals(listOf("allthis.task.abc", "allthis.task.abc.n1", "allthis.task.abc.n2"), tasks.map { it.id })
        // 10-dic (plan 3.2 c): la tarea insiste, así que va con la categoría que trae el cuarto botón «Dejar de insistir».
        assertTrue(tasks.all { it.category == NotificationActions.taskNagCategory })
        assertEquals(listOf("Posponer 10 min", "Posponer 1 h", "Hecho"), NotificationActions.taskButtons.map { it.second })
        assertEquals(listOf("Posponer 10 min", "Posponer 1 h", "Hecho", "Dejar de insistir"), NotificationActions.nagButtons(10).map { it.second })
        assertEquals("abc", NotificationActions.taskId("allthis.task.abc"))
        assertEquals("abc", NotificationActions.taskId("allthis.task.abc.n2"))
        assertNull(NotificationActions.taskId("allthis.daily.2026-12-08"))
        assertNull(NotificationActions.taskId("allthis.task."))
    }

    @Test fun posponerYMarcarHechoDesdeElAviso() {
        val now = LocalDateTime(2026, 12, 8, 10, 0)
        val d = AppData(remindersOn = true, tasks = listOf(
            TaskItem("a", "Llamar", "2026-12-08", createdAt = 0, time = "10:00"),
            TaskItem("r", "Regar", "2026-12-08", createdAt = 0, repeat = Repeat.WEEKLY),
        ))
        val s10 = NotificationActions.apply(d, "allthis.task.a", NotificationActions.snooze10, now, 0)!!
        assertEquals("2026-12-08T10:10", s10.tasks.first { it.id == "a" }.snoozeUntil)
        assertEquals("2026-12-08", s10.tasks.first { it.id == "a" }.due, "posponer no cambia la fecha")
        val s60 = NotificationActions.apply(d, "allthis.task.a.n1", NotificationActions.snooze60, now, 0)!!
        assertEquals("2026-12-08T11:00", s60.tasks.first { it.id == "a" }.snoozeUntil)
        // El aviso se reprograma a la hora pospuesta.
        assertEquals(LocalDateTime(2026, 12, 8, 11, 0), ReminderPlan.plan(s60, now).first { it.id == "allthis.task.a" }.at)

        val done = NotificationActions.apply(d, "allthis.task.a", NotificationActions.done, now, 123)!!
        assertTrue(done.tasks.first { it.id == "a" }.done)
        assertEquals(123L, done.tasks.first { it.id == "a" }.doneAt)
        // Si se repite, avanza a la semana siguiente y deja una copia hecha.
        val rep = NotificationActions.apply(d, "allthis.task.r", NotificationActions.done, now, 5)!!
        assertEquals("2026-12-15", rep.tasks.first { it.id == "r" }.due)
        assertTrue(rep.tasks.first { it.id == "r-2026-12-08" }.done)

        // Nada que hacer: tarea borrada, ya hecha, botón desconocido u otro aviso.
        assertNull(NotificationActions.apply(d, "allthis.task.zzz", NotificationActions.done, now, 0))
        assertNull(NotificationActions.apply(done, "allthis.task.a", NotificationActions.snooze10, now, 0))
        assertNull(NotificationActions.apply(d, "allthis.task.a", "com.apple.UNNotificationDefaultActionIdentifier", now, 0))
        assertNull(NotificationActions.apply(d, "allthis.event.x.0", NotificationActions.done, now, 0))
    }

    @Test fun elBotonGuardaYReprograma() {
        val store = Store()
        store.update { AppData(remindersOn = true, tasks = listOf(TaskItem("a", "Llamar", "2026-12-08", createdAt = 0, time = "10:00"))) }
        val now = LocalDateTime(2026, 12, 8, 10, 0)
        assertTrue(NotificationActions.handle(store, "allthis.task.a", NotificationActions.snooze10, now, 0))
        assertEquals("2026-12-08T10:10", Store().data.value.tasks.single().snoozeUntil, "queda guardado en el archivo")
        assertEquals(LocalDateTime(2026, 12, 8, 10, 10), Notifier.scheduled.first { it.id == "allthis.task.a" }.at)
        assertEquals("Tarea pospuesta", Notifier.scheduled.first { it.id == "allthis.task.a" }.title)
        assertTrue(NotificationActions.handle(store, "allthis.task.a", NotificationActions.done, now, 0))
        assertTrue(store.data.value.tasks.single().done)
        assertTrue(Notifier.scheduled.none { it.id.startsWith("allthis.task.a") }, "una tarea hecha ya no avisa")
        assertFalse(NotificationActions.handle(store, "allthis.task.a", NotificationActions.done, now, 0), "dos veces no hace nada")
    }

    // ---------- Pantalla ----------

    @Test fun pantallaDelResumenComoUnaPersona() {
        val store = Store()
        val today = Format.today()
        store.update {
            AppData(
                tasks = listOf(TaskItem("t", "Comprar sellos", today.toString(), createdAt = 0)),
                docs = listOf(doc("d", "Pasaporte", today.plus(10, DateTimeUnit.DAY).toString())),
                records = listOf(Rec("h", "med", "Omeprazol", date = today.toString())),
            )
        }
        rule.setContent { AllThisIosApp(store, Screen.Daily) }
        rule.waitForIdle()
        // Activar la mañana y la noche (pide permiso de avisos).
        rule.onNodeWithTag("resumen-diario").assertIsOff().performClick()
        rule.onNodeWithTag("resumen-noche").assertIsOff().performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.dailyOn)
        assertTrue(store.data.value.eveningOn)
        rule.onNodeWithText("08:00").assertExists()
        rule.onNodeWithText("21:00").assertExists()
        // La vista previa de la mañana enseña la tarea y el documento, nunca la medicación.
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("vista-MORNING"))
        rule.onNodeWithText("• Comprar sellos").assertExists()
        rule.onNodeWithText("• Documento caduca en 10 días: «Pasaporte»").assertExists()
        rule.onNodeWithText("Omeprazol", substring = true).assertDoesNotExist()
        // Apagar el apartado de documentos: desaparece de la vista previa y del aviso.
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("apartado-DOCS"))
        rule.onNodeWithTag("apartado-DOCS").assertIsOn().performClick()
        rule.waitForIdle()
        assertEquals(listOf("DOCS"), store.data.value.summaryOff)
        rule.onNodeWithText("• Documento caduca en 10 días: «Pasaporte»").assertDoesNotExist()
        // Mañana hay aviso de la mañana a las 8:00 (la tarea sigue pendiente), sin el documento ni la medicación.
        val tomorrow = today.plus(1, DateTimeUnit.DAY)
        rule.waitUntil(5_000) { Notifier.scheduled.any { it.id == "allthis.daily.$tomorrow" } }
        val am = Notifier.scheduled.first { it.id == "allthis.daily.$tomorrow" }
        assertEquals(LocalDateTime(tomorrow, kotlinx.datetime.LocalTime(8, 0)), am.at)
        assertTrue(am.body.contains("Comprar sellos"), am.body)
        Notifier.scheduled.filter { it.id.startsWith("allthis.daily.") }.forEach {
            assertFalse(it.body.contains("Pasaporte"), it.body)
            assertFalse(it.body.contains("Omeprazol"), it.body)
        }
    }
}
