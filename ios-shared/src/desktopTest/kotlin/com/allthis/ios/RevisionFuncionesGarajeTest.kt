package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Device
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.FineParser
import com.allthis.ios.data.Fines
import com.allthis.ios.data.Format
import com.allthis.ios.data.FuelTicket
import com.allthis.ios.data.GarageCalc
import com.allthis.ios.data.GarageMore
import com.allthis.ios.data.KmPace
import com.allthis.ios.data.Maintenance
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.Rec
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Store
import com.allthis.ios.data.payFine
import com.allthis.ios.data.saveFineForm
import com.allthis.ios.data.saveMaintenance
import com.allthis.ios.data.saveRefuel
import com.allthis.ios.data.setVehicleArchived
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Revisión de las funciones nuevas del garaje (9-dic): los fallos que encontraron los dos revisores. Cada prueba falla con
 * el código de antes y pasa con el arreglo. Todos los textos de tiques y notificaciones son ficticios.
 */
class RevisionFuncionesGarajeTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-revision-garaje").toFile().path)
        Ocr.answer = null; Ocr.calls.clear(); Device.photo = null; Device.deleted.clear(); FileIo.picked = emptyList(); FileIo.fake.clear()
    }

    @After fun recoger() {
        rule.waitForIdle()
        Ocr.answer = null; Ocr.calls.clear(); Device.photo = null; FileIo.picked = emptyList(); FileIo.fake.clear()
    }

    private fun go(tag: String): SemanticsNodeInteraction {
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag(tag))
        return rule.onNodeWithTag(tag)
    }

    private fun textOf(tag: String): String =
        go(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()

    private fun vehicle(store: Store, km: Double = 50_000.0) =
        store.saveRec(Rec("", "vehicle", "Coche", place = "1234BCD", number = km, extra = mapOf("fuel" to "Diésel")))

    private fun refuel(id: String, date: String, km: Double) = Rec(id, "refuel", "Coche", date = date, number = 40.0, target = km, extra = mapOf("vehicle" to "v1"))

    private val today = LocalDate(2026, 12, 9)

    // ═════════════ Graves y medios ═════════════

    @Test fun tiqueConUnImporteAlFinalDeLineaYLosLitrosEnLaSiguiente() {
        // Antes: «49,47\nlitros» encajaba como 49,47 L y el precio salía 1,000 €/L.
        FuelTicket.parse("BALLENOIL\nSP95\nTOTAL 49,47\nLITROS 30,00").let { p ->
            assertEquals(30.0, p.litres); assertEquals(4_947L, p.totalCents); assertEquals(1_649L, p.priceMilli)
            assertEquals(setOf("precio"), p.derived)
        }
        // Lo mismo con «IMPORTE: 61,50» o «PRECIO 1,459» justo antes de la línea de los litros.
        FuelTicket.parse("REPSOL\nIMPORTE: 61,50\nLITROS 42,15").let { p -> assertEquals(42.15, p.litres); assertEquals(1_459L, p.priceMilli) }
        FuelTicket.parse("CEPSA\nPRECIO 1,459\nLITROS 42,15\nTOTAL 61,50").let { p ->
            assertEquals(42.15, p.litres); assertEquals(6_150L, p.totalCents); assertEquals(1_459L, p.priceMilli)
        }
        // En la misma línea sigue valiendo.
        assertEquals(45.32, FuelTicket.parse("CEPSA\n45,32 L x 1,389 €/L\nTOTAL EUR 62,95").litres)
    }

    @Test fun unaLecturaConUnaCifraDeMenosNoDisparaElRitmo() {
        val v = Rec("v1", "vehicle", "Coche")
        val ok = listOf("2026-06-01" to 40_000.0, "2026-06-15" to 40_400.0, "2026-06-29" to 40_800.0, "2026-07-13" to 41_200.0, "2026-07-27" to 41_600.0,
            "2026-08-18" to 42_000.0, "2026-09-15" to 42_500.0, "2026-09-29" to 43_000.0, "2026-10-13" to 43_500.0, "2026-10-27" to 44_000.0,
            "2026-11-10" to 44_500.0, "2026-11-24" to 45_000.0, "2026-11-30" to 45_500.0)
        val records = listOf(v) + ok.mapIndexed { i, (d, k) -> refuel("r$i", d, k) } + refuel("typo", "2026-09-01", 4_200.0) // 42.000 con una cifra de menos
        val p = KmPace.of(v, records, emptyList(), today)!!
        // Antes: (45.500 − 4.200) / 90 = 459 km/día («13.970 km/mes»).
        assertEquals(LocalDate(2026, 6, 1), p.fromDate)
        assertEquals(5_500.0 / 182, p.kmPerDay, 0.0001)
        // El aceite a los 60.000 km queda a más de un año: ningún aviso de 30 o 7 días este mes.
        val m = Maintenance("m1", "v1", "Aceite", "2026-01-01", 45_000.0, null, 15_000.0)
        assertTrue(KmPace.projectedDate(m, p, today)!! > LocalDate(2027, 12, 1))
        val d = AppData(records = records, maintenance = listOf(m), garageStages = listOf(30, 7, 0))
        assertTrue(GarageCalc.reminders(d, 9, today).none { it.at.date < LocalDate(2027, 6, 1) })
        // Un cambio de cuadro de verdad (lo confirma la lectura siguiente) sigue contando desde el cambio.
        val reset = listOf(v, refuel("a", "2026-06-10", 80_000.0), refuel("b", "2026-07-10", 81_000.0), refuel("c", "2026-08-10", 500.0),
            refuel("d", "2026-09-10", 1_500.0), refuel("e", "2026-11-28", 4_000.0))
        assertEquals(LocalDate(2026, 8, 10), KmPace.of(v, reset, emptyList(), today)!!.fromDate)
        // La última lectura baja y sin confirmar: no cuenta (antes el ritmo desaparecía).
        val lastLow = listOf(v) + ok.dropLast(1).mapIndexed { i, (dd, k) -> refuel("r$i", dd, k) } + refuel("z", "2026-11-30", 4_550.0)
        assertEquals(45_000.0, KmPace.of(v, lastLow, emptyList(), today)!!.lastKm)
    }

    @Test fun unaFechaPrevistaYaPasadaNoAvisaCadaDia() {
        val v = Rec("v1", "vehicle", "Coche")
        // 50 km al día; última lectura el 1-oct (55.000 km). Aceite a los 56.000: previsto el 21-oct.
        val records = listOf(v, refuel("a", "2026-07-03", 50_500.0), refuel("b", "2026-10-01", 55_000.0))
        val m = Maintenance("m1", "v1", "Aceite", "2026-01-01", 41_000.0, null, 15_000.0)
        val pace = KmPace.of(v, records, emptyList(), today)!!
        assertEquals(LocalDate(2026, 10, 21), KmPace.projectedDate(m, pace, today)) // antes: hoy
        assertTrue("ya habrás pasado los 56.000 km de Aceite" in KmPace.text(m, pace, today)!!, KmPace.text(m, pace, today))
        // Cada día que se planifica antes de la hora del aviso, antes salía «Aceite (previsto por km) de Coche: es hoy».
        val d = AppData(records = records, maintenance = listOf(m), remindersOn = true, garageStages = listOf(180, 30, 7, 0))
        for (day in listOf(today, today.plus(1, DateTimeUnit.DAY), today.plus(20, DateTimeUnit.DAY))) {
            val plan = ReminderPlan.plan(d, LocalDateTime(day, LocalTime(8, 0)))
            assertTrue(plan.none { ".m1." in it.id }, plan.map { it.id }.toString())
        }
        // Como una ITV vencida: la fecha ya pasada queda en las fechas a vigilar, sin avisos.
        assertEquals("2026-10-21", GarageCalc.dueDates(v, listOf(m), records, today).single { it.key == "m1" }.date)
    }

    @Test fun dosMultasIgualesPagadasElMismoDiaVanLasDosAFinanzas() {
        val store = Store()
        val vid = vehicle(store)
        fun fine() = store.saveRec(Rec("", Fines.KIND, "Aparcamiento", amountCents = 9_000, date = Format.today().toString(), status = Fines.PENDING,
            extra = mapOf(Fines.KEY_VEHICLE to vid)))
        val a = fine(); val b = fine()
        assertTrue(store.payFine(a, 4_500, true)); assertTrue(store.payFine(b, 4_500, true))
        assertEquals(2, store.data.value.records.single { it.id == vid }.entries.size)
        // Antes: un solo movimiento de 45 € (la misma clave «vcost:…» para las dos).
        assertEquals(listOf(4_500L, 4_500L), store.data.value.movements.map { it.cents })
        assertTrue(store.data.value.movements.all { it.note == "Multa: Aparcamiento · Coche" })
        // Pulsar otra vez no duplica.
        assertFalse(store.payFine(a, 4_500, true)); assertEquals(2, store.data.value.movements.size)
        // Sin vehículo, también una vez.
        val loose = store.saveRec(Rec("", Fines.KIND, "Sin coche", amountCents = 2_000, date = Format.today().toString(), status = Fines.PENDING))
        assertTrue(store.payFine(loose, 1_000, true)); assertEquals(3, store.data.value.movements.size)
    }

    // ═════════════ Menores ═════════════

    @Test fun alEditarElUltimoRepostajeSePuedeCorregirLaLecturaDesdeLaFoto() {
        val store = Store()
        val vid = vehicle(store, km = 49_000.0)
        // Si es el único repostaje, al editarlo no queda ninguna lectura anterior: la foto se acepta y se pide revisarla.
        val only = store.saveRefuel(Rec("", "refuel", "Coche", date = Format.today().plus(-20, DateTimeUnit.DAY).toString(), number = 40.0, target = 49_800.0,
            extra = mapOf("vehicle" to vid)), false, "Coche")
        store.data.value.let { d ->
            val last = FuelTicket.lastReading(d.records.single { it.id == vid }, d.records, d.maintenance, exceptId = only)
            assertNull(last) // antes: 49.800 (sus propios km)
            assertEquals(49_800.0, FuelTicket.odometer("49.800 km", last).km)
        }
        // Se escribió 50.420 cuando eran 50.240: los km del vehículo suben a 50.420.
        val rid = store.saveRefuel(Rec("", "refuel", "Coche", date = Format.today().toString(), number = 40.0, target = 50_420.0, extra = mapOf("vehicle" to vid)), false, "Coche")
        val d = store.data.value
        val v = d.records.single { it.id == vid }
        assertEquals(50_420.0, v.number)
        val last = FuelTicket.lastReading(v, d.records, d.maintenance, exceptId = rid)
        assertEquals(49_800.0, last) // antes: 50.420 (sus propios km) y la foto se rechazaba
        assertEquals(50_240.0, FuelTicket.odometer("50.240 km", last).km)
        // Sin editar, la última lectura sigue siendo la mayor.
        assertEquals(50_420.0, FuelTicket.lastReading(v, d.records, d.maintenance))
    }

    @Test fun importesEnterosEnMayusculasEnLaNotificacion() {
        FineParser.parse("AYUNTAMIENTO DE VILLAFICTICIA\nSANCIÓN: 200 EUROS\nPRONTO PAGO (REDUCCIÓN 50%): 100 EUROS").let { p ->
            assertEquals(20_000L, p.amountCents); assertEquals(10_000L, p.reducedCents) // antes: null y null
        }
        assertEquals(15_000L, FineParser.parse("IMPORTE DE LA MULTA: 150 EUR").amountCents)
    }

    @Test fun guardarLaEdicionNoDeshaceElPagoHechoConElFormularioAbierto() {
        val store = Store()
        val vid = vehicle(store)
        val fid = store.saveRec(Rec("", Fines.KIND, "Exceso de velocidad", amountCents = 20_000, date = Format.today().toString(), place = "281",
            status = Fines.PENDING, extra = mapOf(Fines.KEY_VEHICLE to vid)))
        rule.setContent { AllThisIosApp(store, Screen.Vehicle(vid)) }
        rule.onNodeWithText("Multas").performClick()
        go("multa-editar-$fid").performClick()
        // Con el formulario abierto, se paga desde la tarjeta.
        go("multa-pagada-$fid").performClick()
        go("multa-pagar-$fid").performClick()
        rule.waitForIdle()
        assertEquals(Fines.PAID, store.data.value.records.single { it.id == fid }.status)
        go("multa-guardar").performClick()
        rule.waitForIdle()
        val f = store.data.value.records.single { it.id == fid }
        assertEquals(Fines.PAID, f.status) // antes: «Pendiente», sin los datos del pago
        assertEquals("10000", f.extra[Fines.KEY_PAID_CENTS])
        assertEquals(1, store.data.value.records.single { it.id == vid }.entries.size)
        assertTrue(Fines.reminders(store.data.value, 9).isEmpty())
        // La lógica: editar una multa que ya no existe no la crea de nuevo.
        store.deleteRec(fid)
        assertNull(store.saveFineForm(fid, vid, "X", Format.today().toString(), null, "", "", "", null, null))
        assertTrue(store.data.value.records.none { it.kind == Fines.KIND })
    }

    @Test fun laTarjetaDelMantenimientoSoloPrometeElAvisoSiSeVaAProgramar() {
        val store = Store()
        val day0 = Format.today()
        val id = vehicle(store, km = 46_536.0)
        val refuels = (0..12).map { i ->
            val dd = day0.plus(-180 + i * 14, DateTimeUnit.DAY)
            Rec("r$i", "refuel", "Coche", date = dd.toString(), number = 40.0, target = 40_000.0 + 38.0 * i * 14, extra = mapOf("vehicle" to id))
        }
        store.update { it.copy(records = it.records + refuels) }
        store.saveMaintenance(Maintenance("", id, "Aceite", day0.plus(-200, DateTimeUnit.DAY).toString(), 45_000.0, 24, 15_000.0))
        store.setVehicleArchived(id, true)
        store.update { it.copy(remindersOn = true) }
        rule.setContent { AllThisIosApp(store, Screen.Vehicle(id)) }
        rule.onNodeWithText("Mantenimiento").performClick()
        rule.waitForIdle()
        // Archivado: GarageCalc.reminders se lo salta, así que no se promete nada (antes: «Te aviso con las etapas de la ITV.»).
        assertTrue(GarageCalc.reminders(store.data.value, 9, day0).isEmpty())
        textOf("mant-prevision-Aceite").let { assertFalse("Te aviso" in it, it); assertTrue("archivado" in it, it) }
        // Sin archivar pero con los avisos apagados.
        store.setVehicleArchived(id, false); store.update { it.copy(remindersOn = false) }
        rule.waitForIdle()
        textOf("mant-prevision-Aceite").let { assertFalse("Te aviso con" in it, it); assertTrue("apagados en Ajustes" in it, it) }
        // Sin ninguna etapa marcada.
        store.update { it.copy(remindersOn = true, garageStages = emptyList()) }
        rule.waitForIdle()
        textOf("mant-prevision-Aceite").let { assertTrue("ninguna etapa" in it, it) }
        // Con todo: sí, y de verdad se programa.
        store.update { it.copy(garageStages = listOf(7, 0)) }
        rule.waitForIdle()
        textOf("mant-prevision-Aceite").let { assertTrue("Te aviso con las etapas de la ITV." in it, it) }
        assertTrue(GarageCalc.reminders(store.data.value, 9, day0).any { it.body.startsWith("Aceite (previsto por km) de Coche") })
        assertEquals("", KmPace.reminderNote(AppData(), Rec("x", "vehicle", "X", extra = mapOf(GarageMore.KEY_ARCHIVED to "1")),
            Maintenance("m", "x", "Aceite", null, null, null, null), KmPace.Pace(10.0, day0, day0, 1.0), day0)) // sin km: nada que decir
    }

    @Test fun laCopiaDelArchivoElegidoSeBorraAlLeerElTique() {
        val store = Store()
        val id = vehicle(store)
        val first = "/tmp/com.allthis.ios-Inbox/tique-ficticio.pdf"
        val other = "/tmp/com.allthis.ios-Inbox/otra-ficticia.jpg"
        FileIo.picked = listOf(first, other)
        Ocr.answer = { "REPSOL\nLITROS: 42,15\nPRECIO/L: 1,459 €\nTOTAL: 61,50 €" }
        rule.setContent { AllThisIosApp(store, Screen.Vehicle(id)) }
        rule.onNodeWithText("Repostajes").performClick()
        go("repostaje-leer-tique").performClick()
        go("repostaje-tique-archivo").performClick()
        rule.waitForIdle()
        go("repostaje-litros").assertExists()
        // Antes: ninguna de las dos copias temporales se borraba (el origen era «archivo»).
        assertTrue(first in Device.deleted, Device.deleted.toString())
        assertTrue(other in Device.deleted, Device.deleted.toString())
        assertTrue(store.data.value.docs.isEmpty()) // no se guarda en Documentos
    }
}
