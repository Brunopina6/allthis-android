package com.allthis.ios

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppleCalendar
import com.allthis.ios.data.AppleEvent
import com.allthis.ios.data.AutoBackupSettings
import com.allthis.ios.data.AutoBackupState
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.DailySummary
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.Movement
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.Rec
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.ShoppingItem
import com.allthis.ios.data.Store
import com.allthis.ios.data.SummaryApple
import com.allthis.ios.data.SummaryBlock
import com.allthis.ios.data.SummaryCar
import com.allthis.ios.data.SummaryExtras
import com.allthis.ios.data.SummaryHealth
import com.allthis.ios.data.SummaryKind
import com.allthis.ios.data.SummaryLevel
import com.allthis.ios.data.SummaryMoney
import com.allthis.ios.data.SummaryProblems
import com.allthis.ios.data.SummarySection
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.Time
import com.allthis.ios.ui.DailyScreen
import kotlinx.datetime.LocalDate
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
 * Resumen diario, 0.16 puntos 5 y 6 (11-dic): recibos (hoy, mañana y el próximo), Calendario del iPhone, ITV y seguros, orden por
 * importancia y «Posibles problemas», sin importes en la pantalla bloqueada si Finanzas está protegida.
 */
class ResumenDiarioMejorasTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-resumen-016").toFile().path)
        Notifier.granted = true
        Notifier.scheduled = emptyList()
        AppleCalendar.reset()
        NodeLock.lockAll()
    }

    @After fun limpiar() {
        AppleCalendar.reset()
        NodeLock.lockAll()
    }

    private var n = 0
    private fun mv(cents: Long, date: String, merchant: String = "", income: Boolean = false, category: String = if (income) "Otros" else "Comida", source: String = "") =
        Movement("m${n++}", cents, income, category, "", date, n.toLong(), source = source, merchant = merchant)

    /** Luz de Iberdrola hacia el día 5 (unos 60 €) y nómina hacia el 28, como en FuncionesFinanzasTest. */
    private fun recibos(): List<Movement> = listOf(
        mv(150_000, "2026-09-28", income = true, category = "Nómina"), mv(150_000, "2026-10-28", income = true, category = "Nómina"),
        mv(150_000, "2026-11-27", income = true, category = "Nómina"),
        mv(5_500, "2026-09-05", "IBERDROLA CLIENTES", category = "Casa"), mv(6_400, "2026-10-06", "IBERDROLA CLIENTES", category = "Casa"),
        mv(6_000, "2026-11-04", "IBERDROLA CLIENTES", category = "Casa"),
    )

    private val dic4 = LocalDate(2026, 12, 4)
    private val dic5 = LocalDate(2026, 12, 5)
    /** Copia de hoy: así «Posibles problemas» no habla de copias en las pruebas que no van de eso. */
    private fun conCopia(d: AppData, day: LocalDate) = d.copy(backupLastAt = Time.millis(LocalDateTime(day.year, day.month, day.day, 8, 0)))

    private fun block(blocks: List<SummaryBlock>, s: SummarySection): SummaryBlock? = blocks.firstOrNull { it.section == s }

    // ───────────── Recibos ─────────────

    @Test fun recibosDeHoyDeMananaYElProximo() {
        val d = conCopia(AppData(movements = recibos()), dic4)
        val manana = assertNotNull(block(DailySummary.build(d, SummaryKind.MORNING, dic4), SummarySection.Charges))
        assertEquals(listOf("Mañana se carga «Iberdrola Clientes» (unos 60 €)"), manana.lines)
        assertEquals(SummaryLevel.Soon, manana.level)

        val hoy = assertNotNull(block(DailySummary.build(conCopia(d, dic5), SummaryKind.MORNING, dic5), SummarySection.Charges))
        assertEquals(listOf("Hoy se carga «Iberdrola Clientes» (unos 60 €)"), hoy.lines)
        assertEquals(SummaryLevel.Urgent, hoy.level)

        // El 30 de noviembre: el próximo, el día 5 (dentro de la semana). La nómina es un ingreso: no sale como recibo.
        val nov30 = LocalDate(2026, 11, 30)
        val prox = assertNotNull(block(DailySummary.build(conCopia(d, nov30), SummaryKind.MORNING, nov30), SummarySection.Charges))
        assertEquals(listOf("Próximo: «Iberdrola Clientes» el 5 dic 2026 (unos 60 €)"), prox.lines)
        assertEquals(SummaryLevel.Normal, prox.level)

        // Un recibo a más de una semana no sale (así no hay aviso cada día solo por eso).
        val nov20 = LocalDate(2026, 11, 20)
        assertNull(block(DailySummary.build(conCopia(d, nov20), SummaryKind.MORNING, nov20), SummarySection.Charges))

        // Por la noche: el de mañana sí, el de hoy no (ya ha pasado la mañana).
        assertEquals(listOf("Mañana se carga «Iberdrola Clientes» (unos 60 €)"),
            block(DailySummary.build(d, SummaryKind.EVENING, dic4), SummarySection.Charges)?.lines)
        assertNull(block(DailySummary.build(conCopia(d, dic5), SummaryKind.EVENING, dic5), SummarySection.Charges))
    }

    @Test fun reciboQueFaltaYReciboYaCargado() {
        // Extracto del banco del día 8 sin el recibo del día 5: falta.
        val d = conCopia(AppData(movements = recibos() + mv(2_000, "2026-12-08", "FARMACIA", source = "csv:x")), LocalDate(2026, 12, 9))
        val dic9 = LocalDate(2026, 12, 9)
        val falta = assertNotNull(block(DailySummary.build(d, SummaryKind.MORNING, dic9), SummarySection.Charges))
        assertEquals(listOf("Aún no aparece el recibo de Iberdrola Clientes de diciembre; suele cargarse el 5"), falta.lines)
        assertEquals(SummaryLevel.Soon, falta.level)
        // Si ya se cargó antes del día, hoy no sale como «Hoy se carga».
        val cargado = conCopia(AppData(movements = recibos() + mv(6_100, "2026-12-03", "IBERDROLA CLIENTES", category = "Casa")), dic5)
        assertNull(block(DailySummary.build(cargado, SummaryKind.MORNING, dic5), SummarySection.Charges))
    }

    @Test fun conFinanzasProtegidaElAvisoVaSinImportesNiComercios() {
        val d = conCopia(AppData(movements = recibos(), dailyOn = true, dailyHour = 7, forecastBalanceCents = 3_000, forecastBalanceDate = "2026-12-04"), dic5)
        val now = LocalDateTime(2026, 12, 5, 6, 0)
        // Sin proteger: el aviso de la mañana empieza por lo urgente y lleva el importe.
        val open = ReminderPlan.plan(d, now).first { it.id == "allthis.daily.2026-12-05" }
        assertTrue(open.body.startsWith("Hoy se carga «Iberdrola Clientes» (unos 60 €)") || open.body.startsWith("Puede que no haya saldo"), open.body)
        assertTrue(open.body.contains("Iberdrola"), open.body)

        // Protegida: se sigue sabiendo que hay un recibo, pero sin importes ni comercios.
        val locked = d.copy(lockedNodes = listOf("finance.main"))
        val body = ReminderPlan.plan(locked, now).first { it.id == "allthis.daily.2026-12-05" }.body
        assertFalse(body.contains("€"), body)
        assertFalse(body.contains("Iberdrola", ignoreCase = true), body)
        assertTrue(body.contains("1 recibo previsto") || body.contains("recibo previsto el 5 dic 2026"), body)

        // Lo mismo con build: todas las líneas, no solo la primera.
        val extras = SummaryExtras(money = SummaryMoney.of(d, dic5), financeHidden = true)
        val all = DailySummary.build(NodeLock.mask(locked, setOf("finance.main")), SummaryKind.MORNING, dic5, extras).flatMap { it.lines }
        assertTrue("Hoy hay 1 recibo previsto" in all, all.toString())
        assertTrue("Finanzas está protegida: los detalles, al abrirla en AllThis" in all, all.toString())
        assertTrue(all.none { it.contains("€") || it.contains("Iberdrola", ignoreCase = true) }, all.toString())
    }

    // ───────────── Posibles problemas ─────────────

    @Test fun reciboSinSaldoSegunLaPrevision() {
        val d = conCopia(AppData(movements = recibos(), forecastBalanceCents = 3_000, forecastBalanceDate = "2026-12-04"), dic4)
        val p = assertNotNull(block(DailySummary.build(d, SummaryKind.MORNING, dic4), SummarySection.Problems))
        val line = p.lines.single()
        assertTrue(line.startsWith("Puede que no haya saldo suficiente para «Iberdrola Clientes» el 5 dic 2026: la previsión deja la cuenta en −"), line)
        assertTrue(line.endsWith("(estimación)"), line)
        assertEquals(SummaryLevel.Urgent, p.level)
        // Es lo primero del resumen (lo más urgente; a igual importancia, el orden de siempre).
        assertEquals(SummarySection.Problems, DailySummary.build(d, SummaryKind.MORNING, dic4).first { it.level == SummaryLevel.Urgent }.section)

        // Oculto: sin importe ni comercio.
        val hidden = SummaryProblems.list(d, dic4, SummaryMoney.of(d, dic4), true, SummaryHealth())
        assertEquals(listOf("Puede que no haya saldo suficiente para un recibo previsto el 5 dic 2026 (detalles en Finanzas)"), hidden.map { it.text })

        // Con saldo de sobra, o sin saldo escrito (no se puede saber), no hay problema que contar.
        assertNull(block(DailySummary.build(d.copy(forecastBalanceCents = 500_000), SummaryKind.MORNING, dic4), SummarySection.Problems))
        assertNull(block(DailySummary.build(d.copy(forecastBalanceCents = null, forecastBalanceDate = ""), SummaryKind.MORNING, dic4), SummarySection.Problems))
    }

    @Test fun copiasAntiguasSinCopiaYCopiaAutomaticaFallida() {
        val day = LocalDate(2026, 12, 11)
        fun at(y: Int, m: Int, dd: Int) = Time.millis(LocalDateTime(y, m, dd, 10, 0))
        val base = AppData(tasks = listOf(TaskItem("t", "Algo", null, createdAt = 0)))
        fun texts(d: AppData, h: SummaryHealth = SummaryHealth()) = SummaryProblems.list(d, day, null, false, h).map { it.text }

        assertEquals(listOf("Aún no hay ninguna copia de seguridad de AllThis. Hazla en Ajustes › Copia de seguridad"), texts(base))
        assertEquals(listOf("La última copia de seguridad es de hace 40 días (1 nov 2026). Haz una nueva en Ajustes › Copia de seguridad"),
            texts(base.copy(backupLastAt = at(2026, 11, 1))))
        assertEquals(emptyList(), texts(base.copy(backupLastAt = at(2026, 12, 1))))
        // Sin nada guardado, o si se eligió no recordar las copias y no hay copia automática, no se dice nada.
        assertEquals(emptyList(), texts(AppData()))
        assertEquals(emptyList(), texts(base.copy(backupRemindDays = 0)))

        // Copia automática diaria: la última hace 5 días ya es antigua (1 día y 2 de margen).
        val auto = base.copy(autoBackup = AutoBackupSettings(days = 1))
        val st = AutoBackupState(lastAt = at(2026, 12, 6), lastTryAt = at(2026, 12, 6), lastCode = "ok")
        assertEquals(listOf("La última copia de seguridad es de hace 5 días (6 dic 2026). Haz una nueva en Ajustes › Copia de seguridad"), texts(auto, SummaryHealth(st)))
        // Sin poder leer su estado (iPhone bloqueado), no se inventa nada.
        assertEquals(emptyList(), texts(auto, SummaryHealth(autoBackup = null)))
        // Falló el último intento: se dice por qué, con el mismo texto que Ajustes.
        val failed = st.copy(lastAt = at(2026, 12, 10), lastTryAt = at(2026, 12, 11), lastCode = "espacio")
        val f = SummaryProblems.list(auto, day, null, false, SummaryHealth(failed))
        assertEquals(listOf("La última copia automática no se pudo hacer: No hay espacio libre suficiente en el iPhone para la copia."), f.map { it.text })
        assertEquals(SummaryLevel.Soon, f.single().level)
        // «Bloqueado» se arregla solo al abrir AllThis: no es un problema.
        assertEquals(emptyList(), texts(auto, SummaryHealth(failed.copy(lastCode = "bloqueado"))))
    }

    @Test fun avisosQueFallaronSegunElRegistro() {
        val day = LocalDate(2026, 12, 11)
        val log = listOf(
            "2026-12-09 10:00:00 · avisos · permiso-error · algo",
            "2026-12-01 10:00:00 · avisos · permiso-error · viejo",
            "2026-12-10 09:00:00 · avisos · prueba · no-pendiente error=x",
            "2026-12-10 09:05:00 · avisos · prueba · pendiente",
            "2026-12-10 09:06:00 · avisos · programados · n=3",
            "2026-12-10 09:07:00 · copia · fallo · espacio",
        )
        val p = SummaryProblems.list(AppData(), day, null, false, SummaryHealth(techLog = log, cutFixed = 3))
        assertEquals(listOf(
            "Algún aviso no se pudo programar (2 veces esta semana). Míralo en Ajustes › Diagnóstico",
            "3 avisos por lugar o que se repiten no caben en el iPhone. Míralo en Ajustes › Diagnóstico",
        ), p.map { it.text })
        assertEquals(emptyList(), SummaryProblems.list(AppData(), day, null, false, SummaryHealth(techLog = log.drop(3))))
        // Una sola vez y un solo aviso: en singular.
        val one = SummaryProblems.list(AppData(), day, null, false, SummaryHealth(techLog = log.take(1), cutFixed = 1)).map { it.text }
        assertEquals(listOf(
            "Algún aviso no se pudo programar (1 vez esta semana). Míralo en Ajustes › Diagnóstico",
            "1 aviso por lugar o que se repite no cabe en el iPhone. Míralo en Ajustes › Diagnóstico",
        ), one)
    }

    // ───────────── ITV y seguros ─────────────

    @Test fun itvYSegurosProximos() {
        val day = LocalDate(2026, 12, 11)
        val d = AppData(records = listOf(
            Rec("v", "vehicle", "Seat Ibiza", date = "2026-12-16", endDate = "2026-12-31"),
            Rec("old", "vehicle", "Coche viejo", date = "2026-12-12", extra = mapOf("archived" to "1")),
            Rec("i1", "insurance", "Hogar", endDate = "2027-01-20"),   // plazo para no renovar: 21 dic
            Rec("i2", "insurance", "Móvil", endDate = "2026-12-21"),   // vence en 10 días
            Rec("i3", "insurance", "Vida", endDate = "2027-06-01"),    // lejos
            Rec("i4", "insurance", "Viaje", endDate = "2026-12-01"),   // venció hace 10 días
            Rec("i5", "insurance", "Mascota", endDate = "2027-01-10", done = true), // de baja
        ))
        val (lines, level) = SummaryCar.lines(d, day)
        assertEquals(listOf(
            "Seguro «Viaje»: venció hace 10 días",
            "ITV de Seat Ibiza: en 5 días (16 dic 2026)",
            // A igual número de días, el que vence antes.
            "Seguro «Móvil»: vence en 10 días",
            "Seguro «Hogar»: si no quieres renovarlo, avisa antes del 21 dic 2026 (orientativo)",
            "Seguro de Seat Ibiza: vence en 20 días",
        ), lines)
        assertEquals(SummaryLevel.Urgent, level)
        // Sale en el resumen de la mañana.
        assertTrue(DailySummary.build(d, SummaryKind.MORNING, day).any { it.section == SummarySection.CarInsurance })
        assertEquals(listOf("Seguro «Hogar»: hoy es el último día (orientativo) para decir que no lo renuevas"),
            SummaryCar.lines(AppData(records = listOf(Rec("i1", "insurance", "Hogar", endDate = "2027-01-10"))), day).first)
        // Lejos: nada, y sin urgencia.
        val far = SummaryCar.lines(AppData(records = listOf(Rec("v", "vehicle", "Seat", date = "2027-03-01"))), day)
        assertEquals(emptyList(), far.first)
    }

    // ───────────── Calendario del iPhone ─────────────

    private fun ev(id: String, title: String, date: String, time: String? = null, endDate: String? = null, allDay: Boolean = false) =
        AppleEvent(id, title, date, time, endDate = endDate, allDay = allDay, calendar = "Casa", calendarId = "casa")

    @Test fun eventosDelCalendarioDelIPhone() {
        val day = LocalDate(2026, 12, 11)
        val apple = listOf(
            ev("a", "Reunión", "2026-12-11", "10:00"),
            ev("b", "Desayuno", "2026-12-11", "08:30"),
            ev("c", "Festivo local", "2026-12-11", allDay = true),
            ev("d", "Vacaciones", "2026-12-10", endDate = "2026-12-14", allDay = true),
            ev("e", "Cena", "2026-12-12", "21:00"),
        )
        val (lines, level) = SummaryApple.lines(apple, day)
        assertEquals(listOf("Todo el día · Festivo local", "08:30 · Desayuno", "10:00 · Reunión", "Sigue: Vacaciones (hasta el 14 dic 2026)"), lines)
        assertEquals(SummaryLevel.Soon, level)
        // Por la noche, los de mañana.
        assertEquals(listOf("21:00 · Cena", "Sigue: Vacaciones (hasta el 14 dic 2026)"),
            block(DailySummary.build(AppData(), SummaryKind.EVENING, day, SummaryExtras(apple)), SummarySection.IPhoneCalendar)?.lines)
        // Una cena hasta medianoche ya terminó al día siguiente: no «sigue».
        val cena = AppleEvent("f", "Cena larga", "2026-12-10", "21:00", endDate = "2026-12-11", endTime = "00:00", calendar = "Casa", calendarId = "casa")
        assertEquals(emptyList(), SummaryApple.lines(listOf(cena), day).first)
        assertEquals(listOf("Sigue: Cena larga (hasta el 11 dic 2026)"), SummaryApple.lines(listOf(cena.copy(endTime = "01:30")), day).first)
    }

    @Test fun elCalendarioSoloSeLeeConPermisoYActivado() {
        val day = LocalDate(2026, 12, 11)
        AppleCalendar.stored = mutableListOf(ev("a", "Reunión del cole", "2026-12-11", "17:00"), ev("b", "Dentista", "2026-12-11", "09:00"))
        val d = AppData(appleCalendarOn = true, appleLinks = mapOf("cita-1" to "b"))
        // Sin permiso: nada, y nunca se pide desde el resumen.
        assertEquals(emptyList(), SummaryApple.read(d, day, day))
        assertEquals(0, AppleCalendar.requests)
        AppleCalendar.access = CalAccess.GRANTED
        // Sin activar «Ver aquí los eventos del iPhone»: nada.
        assertEquals(emptyList(), SummaryApple.read(d.copy(appleCalendarOn = false), day, day))
        // Activado: sin el que AllThis ya añadió como cita propia.
        assertEquals(listOf("Reunión del cole"), SummaryApple.read(d, day, day).map { it.title })

        // En el aviso de la mañana; con el Calendario protegido, no.
        val plan = d.copy(dailyOn = true, dailyHour = 7, backupLastAt = Time.millis(LocalDateTime(2026, 12, 11, 6, 0)))
        val now = LocalDateTime(2026, 12, 11, 6, 30)
        assertTrue(ReminderPlan.plan(plan, now).first { it.id == "allthis.daily.2026-12-11" }.body.contains("Reunión del cole"))
        assertTrue(ReminderPlan.plan(plan.copy(lockedNodes = listOf("agenda.calendar")), now).none { it.body.contains("Reunión del cole") })
        // Con el apartado apagado, tampoco.
        assertTrue(ReminderPlan.plan(plan.copy(summaryOff = listOf("IPhoneCalendar")), now).none { it.body.contains("Reunión del cole") })
    }

    // ───────────── Orden por importancia ─────────────

    @Test fun ordenPorImportancia() {
        val day = LocalDate(2026, 12, 8)
        val d = conCopia(AppData(
            shopping = listOf(ShoppingItem("s", "Leche")),
            docs = listOf(DocItem("doc", "DNI", "DNI.pdf", "docs/doc.pdf", expires = "2026-12-28")),
            tasks = listOf(TaskItem("t", "Llamar", "2026-12-08", createdAt = 0)),
            records = listOf(Rec("e", "errand", "Renovar padrón", date = "2026-12-01")),
        ), day)
        val blocks = DailySummary.build(d, SummaryKind.MORNING, day)
        assertEquals(listOf(SummarySection.ERRANDS, SummarySection.TASKS, SummarySection.DOCS, SummarySection.SHOPPING), blocks.map { it.section })
        assertEquals(listOf(SummaryLevel.Urgent, SummaryLevel.Soon, SummaryLevel.Normal, SummaryLevel.Info), blocks.map { it.level })
        // El aviso empieza por lo más urgente.
        assertTrue(DailySummary.short(blocks).startsWith("Plazo vencido: Renovar padrón"), DailySummary.short(blocks))
        // Una tarea atrasada pasa delante de lo que es solo de hoy (a igual importancia, el orden de siempre).
        val late = DailySummary.build(d.copy(tasks = listOf(TaskItem("t", "Llamar", "2026-12-01", createdAt = 0))), SummaryKind.MORNING, day)
        assertEquals(listOf(SummarySection.TASKS, SummarySection.ERRANDS), late.take(2).map { it.section })
    }

    @Test fun apartadosNuevosSeApaganComoLosDemas() {
        val day = LocalDate(2026, 12, 4)
        val d = AppData(movements = recibos(), forecastBalanceCents = 3_000, forecastBalanceDate = "2026-12-04",
            summaryOff = listOf("Charges", "Problems", "CarInsurance", "IPhoneCalendar"),
            records = listOf(Rec("v", "vehicle", "Seat", date = "2026-12-06")))
        val s = DailySummary.build(d, SummaryKind.MORNING, day, SummaryExtras(listOf(ev("a", "Reunión", "2026-12-04", "10:00")))).map { it.section }
        assertTrue(s.none { it in setOf(SummarySection.Charges, SummarySection.Problems, SummarySection.CarInsurance, SummarySection.IPhoneCalendar) }, s.toString())
        // Encendidos, salen.
        val on = DailySummary.build(d.copy(summaryOff = emptyList()), SummaryKind.MORNING, day, SummaryExtras(listOf(ev("a", "Reunión", "2026-12-04", "10:00")))).map { it.section }
        assertTrue(on.containsAll(listOf(SummarySection.Charges, SummarySection.Problems, SummarySection.CarInsurance, SummarySection.IPhoneCalendar)), on.toString())
        // El Store guarda los nombres nuevos igual que los de siempre.
        val store = Store()
        store.setSummarySection(SummarySection.Charges.name, false)
        assertEquals(listOf("Charges"), store.data.value.summaryOff)
    }

    // ───────────── Pantalla ─────────────

    @Test fun pantallaConApartadosNuevosYFinanzasProtegida() {
        Biometrics.available = "Face ID"
        val store = Store()
        val d = AppData(lockedNodes = listOf("finance.main"))
        rule.setContent { DailyScreen(d, store) {} }
        listOf("Charges", "IPhoneCalendar", "CarInsurance", "Problems").forEach { name ->
            rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("apartado-$name"))
            rule.onNodeWithTag("apartado-$name").assertExists()
        }
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("resumen-finanzas-protegida"))
        rule.onNodeWithTag("resumen-finanzas-protegida").assertExists()
    }

    /**
     * Con Finanzas cerrada, la máscara quita los movimientos pero no el saldo escrito ni las suscripciones: la vista previa no debe
     * enseñar el saldo previsto ni importes de recibos (como el aviso), solo cuántos y qué día.
     */
    @Test fun pantallaConFinanzasCerradaNoEnsenaSaldoNiImportes() {
        Biometrics.available = "Face ID"
        val today = com.allthis.ios.data.Format.today()
        val manana = com.allthis.ios.data.Days.plus(today.toString(), 1)!!
        val full = AppData(lockedNodes = listOf("finance.main"), forecastBalanceCents = 1_000, forecastBalanceDate = today.toString(),
            records = listOf(Rec("s", "subscription", "Netflix", amountCents = 5_000, status = "Mes", date = manana)))
        val store = Store()
        store.update { full }
        rule.setContent { DailyScreen(NodeLock.mask(full, setOf("finance.main")), store) {} }
        rule.onAllNodes(hasText("€", substring = true)).assertCountEquals(0)
        rule.onAllNodes(hasText("Netflix", substring = true)).assertCountEquals(0)
        rule.onAllNodes(hasText("Mañana hay 1 recibo previsto", substring = true)).onFirst().assertExists()
        rule.onAllNodes(hasText("Puede que no haya saldo suficiente para un recibo previsto", substring = true)).onFirst().assertExists()
    }
}
