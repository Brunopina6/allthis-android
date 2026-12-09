package com.allthis.ios

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.allthis.ios.data.AndroidImport
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.CarMath
import com.allthis.ios.data.Chargers
import com.allthis.ios.data.DriveKm
import com.allthis.ios.data.Format
import com.allthis.ios.data.Fuel
import com.allthis.ios.data.FuelProduct
import com.allthis.ios.data.FuelStation
import com.allthis.ios.data.GarageCalc
import com.allthis.ios.data.GarageMore
import com.allthis.ios.data.ItvRules
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Location
import com.allthis.ios.data.Maintenance
import com.allthis.ios.data.MobilityFavs
import com.allthis.ios.data.ParkingAddress
import com.allthis.ios.data.ParkingMeter
import com.allthis.ios.data.Place
import com.allthis.ios.data.Places
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecEntry
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Store
import com.allthis.ios.data.Time
import com.allthis.ios.data.Trips
import com.allthis.ios.data.VehicleKind
import com.allthis.ios.data.addVehicleCost
import com.allthis.ios.data.clearParkingMeter
import com.allthis.ios.data.itvPassed
import com.allthis.ios.data.parkAt
import com.allthis.ios.data.pickUpParking
import com.allthis.ios.data.setParkingMeter
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Revisión función a función del garaje, la movilidad y los lugares frente a Android (8-dic): calculadoras, ITV, consumo,
 * parquímetro, cuentakilómetros, CSV detallado, gasolineras, importación de Android (y su arreglo) y los flujos de pantalla.
 */
class GarajeRevisionTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-garaje-rev").toFile().path)
        Location.fake = null
        BackupFiles.lastShared = null
    }

    private fun at(d: Int, h: Int, m: Int = 0) = Time.millis(LocalDateTime(2026, 12, d, h, m))

    /** Desplaza la lista de la pantalla hasta el nodo (aunque aún no esté compuesto) y lo devuelve. */
    private fun go(tag: String): SemanticsNodeInteraction {
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag(tag))
        return rule.onNodeWithTag(tag)
    }

    // ───────────── Calculadoras (como `MobilityTest` de Android) ─────────────

    @Test fun calculadorasDeTrayectoDesvioYRecargaComoAndroid() {
        assertEquals(2400L, CarMath.tripCostCents(250.0, 6.0, 1600)) // 15 L × 1,60 €
        assertEquals(4000L, CarMath.fillCostCents(50.0, 0.5, 1600))
        // 40 L, 8 céntimos más barato, 6 km extra a 6 L/100: ahorra 3,20 € y gasta ≈ 0,55 € → compensa.
        assertEquals(265L, CarMath.detourSavingCents(40.0, 1600, 1520, 6.0, 6.0))
        assertTrue(CarMath.detourSavingCents(10.0, 1600, 1590, 20.0, 6.0) < 0)
        val c = CarMath.charge(60.0, 20, 80, 490, 150.0, 100.0)
        assertEquals(39.6, c.kwh, 1e-9); assertEquals(1940L, c.costCents); assertEquals(24, c.minutes)
        val slow = CarMath.charge(60.0, 20, 100, null, 7.4, null)
        assertNull(slow.costCents); assertEquals(429, slow.minutes) // 52,8 kWh a 7,4 kW (en AC no se ralentiza)
        assertEquals(0.0, CarMath.charge(60.0, 80, 20, 490, 50.0, null).kwh, 0.0)
        assertEquals(1600L, CarMath.parsePriceMilli("1,60 €/L"))
        assertEquals(1549L, CarMath.parsePriceMilli("1.549"))
        assertNull(CarMath.parsePriceMilli("0")); assertNull(CarMath.parsePriceMilli("11")); assertNull(CarMath.parsePriceMilli("abc"))
        assertEquals("42 min", CarMath.minutesText(42)); assertEquals("1 h 05 min", CarMath.minutesText(65))
    }

    @Test fun itvEnEspanaComoAndroid() {
        val reg = LocalDate(2020, 3, 10)
        assertEquals(LocalDate(2024, 3, 10), ItvRules.next(VehicleKind.CAR, reg, null))
        assertEquals(LocalDate(2026, 3, 1), ItvRules.next(VehicleKind.CAR, reg, LocalDate(2024, 3, 1)))
        assertEquals(LocalDate(2026, 1, 15), ItvRules.next(VehicleKind.CAR, LocalDate(2014, 1, 1), LocalDate(2025, 1, 15))) // > 10 años: anual
        assertEquals(LocalDate(2022, 3, 10), ItvRules.next(VehicleKind.VAN, reg, null))
        assertNull(ItvRules.next(VehicleKind.OTHER, reg, null))
        // En la ficha: «ITV pasada hoy» apunta la ITV y pone la próxima según la antigüedad.
        val store = Store()
        val id = store.saveRec(Rec("", "vehicle", "Coche", date = "2024-03-10", extra = mapOf(GarageMore.KEY_REGISTERED to "2020-03-10")))
        assertEquals(LocalDate(2026, 12, 8), store.itvPassed(id, LocalDate(2024, 12, 8)))
        val v = store.data.value.records.single { it.id == id }
        assertEquals("2026-12-08", v.date)
        assertEquals(listOf(RecEntry("2024-12-08", null, null, GarageMore.ITV_ENTRY)), v.entries)
        // Sin matriculación no se inventa la próxima: se apunta la ITV y la fecha se queda.
        val sin = store.saveRec(Rec("", "vehicle", "Moto", date = "2027-01-01"))
        assertNull(store.itvPassed(sin, LocalDate(2026, 12, 8)))
        assertEquals("2027-01-01", store.data.value.records.single { it.id == sin }.date)
    }

    @Test fun consumoLlenoALlenoYGastoMedioMensual() {
        // Los mismos llenados que `FuelEconomy` en Android: (20 + 22) L / 600 km = 7,0 L/100 km y 11,2 céntimos/km.
        fun r(id: String, d: String, km: Double, l: Double, c: Long, full: Boolean) =
            Rec(id, "refuel", "Coche", date = d, number = l, amountCents = c, target = km, extra = mapOf("vehicle" to "v", "full" to if (full) "1" else "0"))
        val fills = listOf(r("a", "2026-10-01", 10_000.0, 40.0, 6400, true), r("b", "2026-10-20", 10_300.0, 20.0, 3200, false), r("c", "2026-11-05", 10_600.0, 22.0, 3520, true))
        val s = GarageCalc.fuel(fills)
        assertEquals(70L, s.per100x10); assertEquals(1120L, s.centsPerKmX100); assertEquals(13_120L, s.totalCents)
        assertNull(GarageCalc.fuel(fills.take(2)).per100x10) // sin dos llenos no se inventa
        // Gasto medio de los últimos 12 meses: 131,20 € en 3 meses (octubre a diciembre); lo de hace más de un año no cuenta.
        val today = LocalDate(2026, 12, 7)
        assertEquals(4_373L, GarageMore.monthlyAverageCents(fills + r("x", "2025-11-01", 0.0, 10.0, 9_999, true), today))
        assertEquals(0L, GarageMore.monthlyAverageCents(emptyList(), today))
        // Híbrido enchufable: repostajes y recargas van aparte; un eléctrico solo tiene recargas.
        val v = Rec("v", "vehicle", "Coche", extra = mapOf("fuel" to GarageMore.plugIn))
        val charge = Rec("k", "refuel", "Coche", date = "2026-11-06", number = 8.0, amountCents = 200, extra = mapOf("vehicle" to "v", GarageMore.KEY_CHARGE to "1"))
        val all = fills + charge
        assertEquals(listOf("a", "b", "c"), GarageMore.fuelRefuels(all, v).map { it.id })
        assertEquals(listOf("k"), GarageMore.chargeRefuels(all, v).map { it.id })
        val ev = v.copy(extra = mapOf("fuel" to GarageMore.electric))
        assertTrue(GarageMore.fuelRefuels(all, ev).isEmpty()); assertEquals(4, GarageMore.chargeRefuels(all, ev).size)
        assertTrue(GarageMore.chargeRefuels(all, v.copy(extra = mapOf("fuel" to "Diésel"))).isEmpty())
    }

    @Test fun fichaMantenimientosYOtrosGastos() {
        // Datos antiguos sin los campos nuevos: se siguen leyendo con los valores de siempre.
        val viejo = Rec("v", "vehicle", "Coche", extra = mapOf("fuel" to "Diésel"))
        assertEquals(VehicleKind.CAR, GarageMore.kind(viejo))
        assertEquals(FuelProduct.DIESEL, GarageMore.product(viejo))
        assertNull(GarageMore.registered(viejo)); assertNull(GarageMore.itvEstimate(viejo))
        assertNull(GarageMore.number(viejo, GarageMore.KEY_CONS))
        assertEquals(FuelProduct.G95E5, GarageMore.product(Rec("w", "vehicle", "Coche"))) // sin combustible: gasolina
        assertNull(GarageMore.product(viejo.copy(extra = mapOf("fuel" to GarageMore.electric))))
        // Claves de Android en español y sin los del motor en un eléctrico.
        assertEquals("Aceite", GarageMore.maintLabel("oil")); assertEquals("Líquido de frenos", GarageMore.maintLabel("brake_fluid"))
        assertEquals("Mi revisión", GarageMore.maintLabel("Mi revisión"))
        val ev = viejo.copy(extra = mapOf("fuel" to GarageMore.electric))
        assertFalse("Aceite" in GarageMore.maintenanceTypesFor(ev)); assertTrue("Aceite" in GarageMore.maintenanceTypesFor(viejo))
        assertTrue("Neumáticos" in GarageMore.maintenanceTypesFor(ev))
        val badge = com.allthis.ios.ui.vehicleBadge(viejo.copy(number = 30_000.0),
            listOf(Maintenance("m", "v", "oil", "2020-01-01", 10_000.0, everyMonths = 12, everyKm = 15_000.0)), LocalDate(2026, 12, 8))
        assertTrue(badge!!.text.startsWith("Aceite: "), badge.text) // la insignia del vehículo no enseña «oil»
        // Otros gastos: cuentan en los costes del año y se apuntan una sola vez en Finanzas.
        val store = Store()
        val id = store.saveRec(Rec("", "vehicle", "Coche", number = 10_000.0, extra = mapOf("insuranceCents" to "30000")))
        store.addVehicleCost(id, RecEntry("2026-05-02", 1_250, null, "Peaje"), toFinance = true)
        store.addVehicleCost(id, RecEntry("2026-06-10", 8_000, 12_000.0, "Reparación: embrague"), toFinance = false)
        val v = store.data.value.records.single { it.id == id }
        assertEquals(12_000.0, v.number) // los km del gasto suben el cuentakilómetros
        assertEquals(listOf("Seguro" to 30_000L, "Otros gastos" to 9_250L), GarageMore.yearCosts(v, emptyList(), emptyList(), 2026))
        assertTrue(GarageMore.otherCosts(v, 2025).isEmpty())
        val mov = store.data.value.movements.filter { it.note.contains("Peaje") }
        assertEquals(1, mov.size)
        assertEquals(1_250L, mov.single().cents)
        store.addVehicleCost(id, RecEntry("2026-05-02", 1_250, null, "Peaje"), toFinance = true)
        assertEquals(1, store.data.value.movements.count { it.note.contains("Peaje") }) // el mismo gasto no se duplica en Finanzas
    }

    // ───────────── Aparcamiento: parquímetro (como `DrivesParkingTest` de Android) ─────────────

    @Test fun parquimetroComoAndroid() {
        val now = at(5, 10)
        assertEquals(at(5, 11, 50), ParkingMeter.warnAt(at(5, 12), 10, now))
        assertEquals(at(5, 10, 5), ParkingMeter.warnAt(at(5, 10, 5), 10, now)) // el aviso ya pasó: al acabar
        assertNull(ParkingMeter.warnAt(at(5, 9, 59), 10, now))
        assertEquals(at(5, 12), ParkingMeter.warnAt(at(5, 12), 0, now))
        assertEquals(42L, ParkingMeter.remainingMinutes(at(5, 10, 42), now))
        assertEquals(1L, ParkingMeter.remainingMinutes(now + 59_000, now))
        assertEquals(0L, ParkingMeter.remainingMinutes(at(5, 9), now))
        assertEquals("Quedan 42 min", ParkingMeter.label(at(5, 10, 42), now))
        assertEquals("Quedan 1 h 05 min", ParkingMeter.label(at(5, 11, 5), now))
        assertEquals("Se acabó a las 09:30", ParkingMeter.label(at(5, 9, 30), now))
        assertNull(ParkingMeter.check(60, 10)); assertNull(ParkingMeter.check(30, 0))
        assertNotNull(ParkingMeter.check(0, 0)); assertNotNull(ParkingMeter.check(25 * 60, 10))
        assertNotNull(ParkingMeter.check(10, 10)); assertNotNull(ParkingMeter.check(30, -1))
    }

    @Test fun parquimetroGuardadoConAvisoYRecogida() {
        val store = Store()
        val (id, _) = store.parkAt(43.26, -2.93, "Planta -2", at = at(8, 9))
        assertEquals("Como mucho 24 horas", store.setParkingMeter(id, 25 * 60, 10, at(8, 9)))
        assertNull(store.setParkingMeter(id, 60, 10, at(8, 9)))
        val p = store.data.value.records.single { it.id == id }
        assertEquals(at(8, 10), ParkingMeter.endsAt(p)); assertEquals(10, ParkingMeter.warn(p))
        assertEquals(p, ParkingMeter.current(store.data.value.records))
        // El aviso del iPhone: 10 min antes, sin la ubicación en el texto.
        val r = ReminderPlan.plan(store.data.value, LocalDateTime(2026, 12, 8, 9, 0)).single { it.id == "${ReminderPlan.PREFIX}parking.$id" }
        assertEquals(LocalDateTime(2026, 12, 8, 9, 50), r.at)
        assertTrue(r.urgent); assertFalse(r.body.contains("43.26"))
        // Quitar el parquímetro o recoger el coche quita el aviso; no se borra el aparcamiento.
        store.clearParkingMeter(id)
        assertNull(ParkingMeter.endsAt(store.data.value.records.single { it.id == id }))
        assertNull(store.setParkingMeter(id, 30, 5, at(8, 9)))
        store.pickUpParking(id)
        assertTrue(store.data.value.records.single { it.id == id }.done)
        assertNull(ParkingMeter.current(store.data.value.records))
        assertTrue(ReminderPlan.plan(store.data.value, LocalDateTime(2026, 12, 8, 9, 0)).none { it.id.contains("parking") })
    }

    // ───────────── Trayectos: cuentakilómetros, minutos y CSV detallado ─────────────

    @Test fun cuentakilometrosComoAndroid() {
        assertEquals(12_345_000L, DriveKm.parseMeters("12345"))
        assertEquals(12_345_600L, DriveKm.parseMeters("12345,6"))
        assertEquals(12_345_600L, DriveKm.parseMeters("12.345,6"))
        assertEquals(12_345_600L, DriveKm.parseMeters("12 345.6"))
        assertEquals(12_345_670L, DriveKm.parseMeters("12345.67"))
        assertEquals(12_345_000L, DriveKm.parseMeters("12.345"))
        assertEquals(12_500L, DriveKm.parseMeters("12.5"))
        assertEquals(7_000L, DriveKm.parseMeters("7 km"))
        assertEquals(0L, DriveKm.parseMeters("0"))
        assertNull(DriveKm.parseMeters("")); assertNull(DriveKm.parseMeters("-5")); assertNull(DriveKm.parseMeters("doce")); assertNull(DriveKm.parseMeters("1,2,3"))
        assertNull(DriveKm.checkOdometer(100_000, 100_000)); assertNull(DriveKm.checkOdometer(100_000, 145_200))
        assertEquals("Escribe los km iniciales", DriveKm.checkOdometer(null, 5))
        assertEquals("Escribe los km finales", DriveKm.checkOdometer(5, null))
        assertEquals("Los km finales no pueden ser menores que los iniciales", DriveKm.checkOdometer(145_200, 100_000))
        assertNotNull(DriveKm.checkOdometer(0, 2_000_001))
        // Km del trayecto: los escritos o, si no hay, los del cuentakilómetros.
        val odo = Rec("d", "drive", "Obra", date = "2026-12-01", extra = mapOf(DriveKm.KEY_ODO_START to "100.000", DriveKm.KEY_ODO_END to "100.145,2"))
        assertEquals(145.2, Trips.kmOf(odo)!!, 1e-9)
        assertEquals(30.0, Trips.kmOf(odo.copy(number = 30.0)))
        assertNull(Trips.kmOf(odo.copy(extra = mapOf(DriveKm.KEY_ODO_START to "5", DriveKm.KEY_ODO_END to "1"))))
        assertEquals(145.2, Trips.month(listOf(odo), "2026-12", null).km, 1e-9)
    }

    @Test fun minutosYCsvDetalladoComoAndroid() {
        val recs = listOf(
            Rec("v1", "vehicle", "Coche"),
            Rec("a", "drive", "Casa - Obra", date = "2026-12-02", status = "Laboral", extra = mapOf("start" to "08:00", "end" to "08:45", "vehicle" to "v1",
                DriveKm.KEY_ODO_START to "100.000", DriveKm.KEY_ODO_END to "100.030,5", "src" to "odo", "auto" to "1")),
            Rec("b", "drive", "Cena", date = "2026-12-03", number = 12.0, status = "Personal", note = "con; amigos", extra = mapOf("start" to "23:40", "end" to "00:10")),
            Rec("c", "drive", "Sin horas", date = "2026-12-04", number = 5.0, status = "Personal"),
        )
        assertEquals(45L, Trips.minutesOf(recs[1])); assertEquals(30L, Trips.minutesOf(recs[2])); assertNull(Trips.minutesOf(recs[3]))
        assertEquals(75L, Trips.monthMinutes(recs, "2026-12"))
        val lines = Trips.csvDetail(recs, "2026-12", 260).split("\r\n").filter { it.isNotEmpty() }
        assertEquals("Fecha;Salida;Llegada;Duración (min);Km;Cálculo;Tipo;Vehículo;Km iniciales;Km finales;Detección;Nota;Coste (€)", lines[0])
        assertEquals(4, lines.size)
        assertEquals("2026-12-02;08:00;08:45;45;30,500;Cuentakilómetros;Laboral;Coche;100000,000;100030,500;Bluetooth;;7,93", lines[1]) // como el CSV de Android
        assertEquals("2026-12-03;23:40;00:10 (+1);30;12,000;Km escritos;Personal;;;;Manual;\"con; amigos\";3,12", lines[2]) // el «;» va entre comillas
        assertEquals("2026-12-04;;;;5,000;Km escritos;Personal;;;;Manual;;1,30", lines[3])
        assertFalse(Trips.csvDetail(recs, "2026-12", null).lineSequence().first().contains("Coste"))
    }

    // ───────────── Gasolineras y recarga ─────────────

    private fun st(id: String, brand: String, lat: Double, price: Long, schedule: String = "L-D: 24H") =
        FuelStation(id, brand, "Calle $id", "Vitoria", "Vitoria", "Álava", "01001", LatLon(lat, -2.67), schedule, mapOf(FuelProduct.G95E5 to price))

    @Test fun gasolinerasEquilibradoAbiertasYMarca() {
        val c = LatLon(42.85, -2.67)
        val all = listOf(st("1", "REPSOL", 42.85, 1_600), st("2", "Ballenoil", 42.95, 1_560), st("3", "Repsol", 42.851, 1_620, "L-V: 07:00-08:00"))
        val now = LocalDateTime(2026, 12, 8, 12, 0) // martes a mediodía
        // Por precio, la lejana (11 km) es la primera; el equilibrado cuenta lo que cuesta ir y volver y prefiere la cercana.
        assertEquals("2", Fuel.search(all, FuelProduct.G95E5, c, 25.0, "", Fuel.Sort.PRICE, now).first().station.id)
        assertEquals("1", Fuel.search(all, FuelProduct.G95E5, c, 25.0, "", Fuel.Sort.BALANCED, now).first().station.id)
        assertEquals(listOf("2", "1"), Fuel.search(all, FuelProduct.G95E5, c, 25.0, "", Fuel.Sort.PRICE, now, openOnly = true).map { it.station.id })
        assertEquals(listOf("1", "3"), Fuel.search(all, FuelProduct.G95E5, c, 25.0, "", Fuel.Sort.PRICE, now, brand = "repsol").map { it.station.id })
        // Marcas para el filtro: la más frecuente primero (a igualdad, por orden alfabético).
        assertEquals(listOf("Ballenoil", "REPSOL", "Repsol"), Fuel.brands(Fuel.search(all, FuelProduct.G95E5, c, 25.0, "", Fuel.Sort.PRICE, now)))
        // Productos nuevos del Ministerio (los de Android).
        for (p in listOf(FuelProduct.G95PREMIUM, FuelProduct.G98E10, FuelProduct.RENEWABLE_DIESEL, FuelProduct.DIESEL_B, FuelProduct.LNG, FuelProduct.HYDROGEN)) assertTrue(p.label.isNotBlank())
        // Conectores de Android con su nombre.
        val osm = """{"elements":[{"type":"node","id":1,"lat":42.85,"lon":-2.67,"tags":{"socket:type1_combo":"2","socket:type1_combo:output":"50 kW","socket:cee_blue":"1","socket:tesla_supercharger_ccs":"no"}}]}"""
        assertEquals(listOf("CCS (Combo 1)" to 50.0, "CEE azul" to null), Chargers.parse(osm)!!.single().connectors)
        // «Desde casa»: el lugar de tipo casa o, si no lo hay, el que se llama «Casa».
        assertEquals("h", Places.home(listOf(Place("x", "Casa", 1.0, 1.0), Place("h", "Piso", 42.8, -2.6, kind = "HOME")))?.id)
        assertEquals("x", Places.home(listOf(Place("x", "casa", 42.0, -2.0)))?.id)
        assertNull(Places.home(listOf(Place("x", "Trabajo", 42.0, -2.0, kind = "WORK"))))
    }

    // ───────────── Importación de Android ─────────────

    private fun js(v: Any?): JsonElement = when (v) { null -> JsonNull; is JsonElement -> v; is Number -> JsonPrimitive(v); is String -> JsonPrimitive(v); is Boolean -> JsonPrimitive(v); else -> error("$v") }
    private fun obj(vararg p: Pair<String, Any?>) = JsonObject(p.associate { it.first to js(it.second) })
    private fun table(name: String, cols: List<String>, vararg rows: List<Any?>) =
        obj("name" to name, "columns" to JsonArray(cols.map(::js)), "rows" to JsonArray(rows.map { JsonArray(it.map(::js)) }))
    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> entries.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return out.toByteArray()
    }

    private val parkedAt = 1_796_900_000_000L
    private val meterEnd = parkedAt + 90 * 60_000L
    private val driveStart = 1_796_890_000_000L

    /** Una copia de Android con vehículo, repostajes y recargas, mantenimientos, aparcamiento, trayecto, precio por km, lugares y favoritas. */
    private fun androidCopy(): AndroidImport.Result {
        val life = listOf("id", "kind", "parentId", "title", "person", "place", "status", "note", "tags", "amountCents", "direction", "date", "endDate", "everyDays", "target", "progress", "unit", "done", "doneAt", "isDemo", "createdAt")
        fun lr(id: Int, kind: String, title: String, place: String = "", status: String = "", note: String = "", date: String? = null, everyDays: Int? = null, target: Long? = null, progress: Long? = null, unit: String = "", person: String = "") =
            listOf(id, kind, null, title, person, place, status, note, "", null, "", date, null, everyDays, target, progress, unit, 0, null, 0, 1)
        val tables = JsonArray(listOf(
            table("vehicles", listOf("id", "name", "make", "model", "plate", "kind", "energy", "fuelProduct", "consumptionMilli", "electricConsumptionMilli", "tankMilli", "batteryMilli", "registeredOn", "odometerKm", "itvDue", "archived", "createdAt"),
                listOf(1, "Coche", "Toyota", "Corolla", "1234ABC", "CAR", "PHEV", "G95E5", 5_200, 16_500, 43_000, 13_600, "2020-03-10", 45_000, "2024-03-10", 0, 1)),
            table("vehicle_logs", listOf("id", "vehicleId", "kind", "title", "date", "odometerKm", "amountCents", "quantityMilli", "fullTank", "nextDate", "nextKm", "note", "createdAt"),
                listOf(1, 1, "FUEL", "", "2026-11-01", 44_000, 6_000, 40_000, 1, null, null, "", 1),
                listOf(2, 1, "CHARGE", "", "2026-11-03", 44_100, 300, 10_000, 1, null, null, "", 1),
                listOf(3, 1, "MAINTENANCE", "oil", "2025-11-01", 30_000, 9_000, null, null, null, null, "", 1),
                listOf(4, 1, "MAINTENANCE", "oil", "2026-10-01", 44_000, 9_500, null, null, "2027-10-01", 59_000, "Castrol", 1),
                listOf(5, 1, "REPAIR", "Embrague", "2026-06-01", 40_000, 80_000, null, null, null, null, "", 1),
                listOf(6, 1, "ITV", "", "2024-03-05", 30_000, 0, null, null, null, null, "", 1)),
            table("life_records", life,
                lr(10, "PARKING", "", place = "43.263,-2.935", status = "BLUETOOTH", note = "Planta -2, plaza 31", date = "2026-12-08",
                    everyDays = 15, target = parkedAt, progress = meterEnd, unit = "addr=Calle Mayor 5%3B Bilbao;acc=12"),
                lr(11, "DRIVE", "Casa - Obra", status = "WORK", note = "Visita", date = "2026-12-07", target = driveStart, progress = driveStart + 45 * 60_000L,
                    unit = "m=30500;src=odo;odo0=100000000;odo1=100030500;veh=1;auto=1", person = "Coche"),
                lr(12, "DRIVE_SETTINGS", "", target = 190)),
            table("places", listOf("id", "name", "kind", "latitude", "longitude", "radiusMeters"), listOf(1, "Piso", "HOME", 43.26, -2.93, 100), listOf(2, "Súper", "SHOP", 43.27, -2.94, 150)),
            table("mob_favorites", listOf("id", "kind", "externalId", "name", "address", "latitude", "longitude", "createdAt"),
                listOf(1, "FUEL", "4375", "Repsol", "Calle 1", 43.2, -2.9, 5), listOf(2, "EV", "node/99", "Iberdrola", "", 43.21, -2.91, 6)),
        ))
        val data = obj("tables" to tables).toString().encodeToByteArray()
        val manifest = obj("format" to 2, "app" to "AllThis", "appVersion" to "14.3.0").toString().encodeToByteArray()
        return AndroidImport.readZip(zip("data.json" to data, "prefs.json" to "{}".encodeToByteArray(), "manifest.json" to manifest)) { "android/$it" }
    }

    @Test fun importaGarajeAparcamientoTrayectosLugaresYFavoritas() {
        val d = androidCopy().data
        val v = d.records.single { it.kind == "vehicle" }
        assertEquals("a-vehicles-1", v.id)
        assertEquals(GarageMore.plugIn, v.extra["fuel"])
        assertEquals(VehicleKind.CAR, GarageMore.kind(v)); assertEquals(FuelProduct.G95E5, GarageMore.product(v))
        assertEquals(5.2, GarageMore.number(v, GarageMore.KEY_CONS)); assertEquals(16.5, GarageMore.number(v, GarageMore.KEY_ECONS))
        assertEquals(43.0, GarageMore.number(v, GarageMore.KEY_TANK)); assertEquals(13.6, GarageMore.number(v, GarageMore.KEY_BATTERY))
        assertEquals(LocalDate(2020, 3, 10), GarageMore.registered(v))
        // La reparación cuenta en «Otros gastos»; la ITV sin importe se apunta como ITV pasada.
        assertEquals(listOf(RecEntry("2024-03-05", null, 30_000.0, GarageMore.ITV_ENTRY), RecEntry("2026-06-01", 80_000, 40_000.0, "Embrague")), v.entries)
        assertEquals(listOf("Combustible" to 6_300L, "Mantenimiento" to 9_500L, "Otros gastos" to 80_000L), GarageMore.yearCosts(v, GarageCalc.refuels(d.records, v), d.maintenance, 2026))
        // Repostaje y recarga separados.
        assertEquals(listOf(40.0), GarageMore.fuelRefuels(d.records, v).map { it.number })
        assertEquals(listOf(10.0), GarageMore.chargeRefuels(d.records, v).map { it.number })
        // Un mantenimiento por tipo, en español, con todo su historial y los intervalos de la próxima.
        val m = d.maintenance.single()
        assertEquals("Aceite", m.type); assertEquals("2026-10-01", m.lastDate); assertEquals(12, m.everyMonths); assertEquals(15_000.0, m.everyKm)
        assertEquals(listOf("2025-11-01", "2026-10-01"), m.history.map { it.date })
        // Aparcamiento: dirección, nota, hora, parquímetro con su aviso, precisión y que fue por Bluetooth.
        val p = d.records.single { it.kind == "parking" }
        assertEquals("Calle Mayor 5; Bilbao", p.title)
        assertEquals("Planta -2, plaza 31", p.note); assertEquals("", p.place)
        assertEquals(43.263, p.lat); assertEquals(-2.935, p.lon)
        assertEquals(meterEnd, ParkingMeter.endsAt(p)); assertEquals(15, ParkingMeter.warn(p))
        assertEquals("12", p.extra["accuracy"]); assertEquals("bluetooth", p.extra["source"]); assertEquals(parkedAt, p.createdAt)
        assertEquals("Calle Mayor 5; Bilbao", ParkingAddress.of(p)) // 9-dic: también como dirección (no se vuelve a buscar)
        // Trayecto: km de verdad (no la hora de llegada), laboral, horas, cuentakilómetros, vehículo y detección.
        val t = d.records.single { it.kind == "drive" }
        assertEquals(30.5, t.number); assertEquals("Laboral", t.status)
        assertEquals(45L, Trips.minutesOf(t))
        assertEquals("100000", t.extra[DriveKm.KEY_ODO_START]); assertEquals("100030,5", t.extra[DriveKm.KEY_ODO_END])
        assertEquals("a-vehicles-1", t.extra["vehicle"]); assertEquals("Bluetooth", Trips.detection(t)); assertEquals("Cuentakilómetros", Trips.source(t))
        assertEquals(190L, d.drivePriceMilli)
        // Lugares con su tipo y favoritas de gasolineras y recarga.
        assertEquals(listOf("HOME", "SHOP"), d.places.sortedBy { it.id }.map { it.kind })
        assertEquals("a-places-1", Places.home(d.places)?.id)
        assertEquals(setOf(MobilityFavs.fuel to "4375", MobilityFavs.ev to "node/99"), d.mobilityFavs.map { it.kind to it.id }.toSet())
    }

    @Test fun importarDosVecesNoDuplicaYRespetaLoDelIPhone() {
        val store = Store()
        store.update { it.copy(drivePriceMilli = 260) }
        store.importAndroid(androidCopy())
        val first = store.data.value
        assertEquals(260L, first.drivePriceMilli) // el precio del iPhone no se pisa
        val msg = store.importAndroid(androidCopy())
        assertTrue(msg.startsWith("Ya estaba todo"), msg)
        val again = store.data.value
        assertEquals(first.records.size, again.records.size)
        assertEquals(first.maintenance.size, again.maintenance.size)
        assertEquals(first.places.size, again.places.size)
        assertEquals(first.mobilityFavs.size, again.mobilityFavs.size)
        // Sin precio en el iPhone, se trae el de Android.
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-garaje-rev2").toFile().path)
        val nuevo = Store()
        nuevo.importAndroid(androidCopy())
        assertEquals(190L, nuevo.data.value.drivePriceMilli)
    }

    @Test fun arreglaLoQueLaImportacionAnteriorTrajoMalSinBorrarNada() {
        val store = Store()
        // Como lo dejaba la importación anterior: km = hora de llegada / 1000 y el aparcamiento con la nota en «Planta y plaza».
        store.update { d ->
            d.copy(records = d.records + listOf(
                Rec("a-life_records-11", "drive", "Casa - Obra", date = "2026-12-07", number = (driveStart + 45 * 60_000L) / 1000.0, status = "WORK"),
                Rec("a-life_records-10", "parking", "Aparcamiento", place = "Planta -2, plaza 31", note = "addr=Calle Mayor 5%3B Bilbao;acc=12", date = "2026-12-08", done = true, doneAt = "2026-12-08"),
                Rec("mio", "drive", "Mío", date = "2026-12-01", number = 10.0),
            ))
        }
        store.importAndroid(androidCopy())
        val recs = store.data.value.records
        assertEquals(30.5, recs.single { it.id == "a-life_records-11" }.number)
        assertEquals("Laboral", recs.single { it.id == "a-life_records-11" }.status)
        val p = recs.single { it.id == "a-life_records-10" }
        assertEquals("Planta -2, plaza 31", p.note); assertEquals("Calle Mayor 5; Bilbao", p.title)
        assertTrue(p.done) // ya recogido: sigue recogido
        assertEquals(10.0, recs.single { it.id == "mio" }.number) // lo del iPhone no se toca
        assertEquals(1, recs.count { it.id == "a-life_records-11" })
        // Un trayecto importado que la persona corrigió a mano no se vuelve a cambiar.
        store.saveRec(recs.single { it.id == "a-life_records-11" }.copy(number = 31.0))
        store.importAndroid(androidCopy())
        assertEquals(31.0, store.data.value.records.single { it.id == "a-life_records-11" }.number)
    }

    // ───────────── Pantallas ─────────────

    @Test fun calculadoraDeDepositoDesvioYRecarga() {
        val store = Store()
        store.saveRec(Rec("", "vehicle", "Coche", extra = mapOf("fuel" to GarageMore.plugIn, GarageMore.KEY_CONS to "6.0", GarageMore.KEY_TANK to "50.0", GarageMore.KEY_BATTERY to "60.0")))
        rule.setContent { AllThisIosApp(store, Screen.TripCalc) }
        rule.onNodeWithText("Coche").performClick() // precarga consumo, depósito y batería
        rule.onNodeWithTag("km").performTextInput("250")
        rule.onNodeWithTag("precio").performTextReplacement("1,60")
        rule.waitForIdle()
        rule.onNodeWithText("24 €").assertExists() // 250 km a 6 L/100 y 1,60 €/L
        go("nivel").performTextReplacement("50")
        go("llenar-coste").assertTextContains("40", substring = true) // 25 L × 1,60 €
        go("desvio-litros").performTextReplacement("40")
        go("desvio-cerca").performTextReplacement("1,60")
        go("desvio-lejos").performTextReplacement("1,52")
        go("desvio-km").performTextReplacement("6")
        go("desvio-resultado").assertTextContains("2,65", substring = true)
        go("carga-desde").performTextReplacement("20")
        go("carga-hasta").performTextReplacement("80")
        go("precio-kwh").performTextReplacement("0,49")
        go("cargador-kw").performTextReplacement("150")
        go("coche-kw").performTextReplacement("100")
        go("recarga-kwh").assertTextContains("39,6", substring = true)
        go("recarga-coste").assertTextContains("19,40", substring = true)
        go("recarga-tiempo").assertTextContains("24 min", substring = true)
    }

    @Test fun parquimetroDesdeElAparcamiento() {
        val store = Store()
        val (id, _) = store.parkAt(43.26, -2.93, "Planta -2")
        rule.setContent { AllThisIosApp(store, Screen.Records("garage.parking")) }
        go("aparcamiento-actual")
        rule.onNode(hasText("Planta -2") and hasAnyAncestor(hasTestTag("aparcamiento-actual"))).assertExists()
        go("parquimetro-otro").performTextInput("5")
        go("poner-parquimetro").performClick()
        go("parquimetro-error").assertExists() // aviso de 10 min con solo 5 pagados
        go("parquimetro-otro").performTextReplacement("")
        go("parquimetro-tiempo"); rule.onNodeWithText("1 h 30 min").performClick()
        go("poner-parquimetro").performClick()
        rule.waitForIdle()
        go("parquimetro-queda").assertTextContains("Quedan", substring = true)
        assertNotNull(ParkingMeter.endsAt(store.data.value.records.single { it.id == id }))
        go("recoger-coche").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.records.single { it.id == id }.done)
        rule.onNodeWithTag("parquimetro").assertDoesNotExist()
    }

    @Test fun fichaConItvYOtroGasto() {
        val store = Store()
        val id = store.saveRec(Rec("", "vehicle", "Coche", extra = mapOf("fuel" to "Gasolina", GarageMore.KEY_REGISTERED to "2020-03-10")))
        rule.setContent { AllThisIosApp(store, Screen.Vehicle(id)) }
        // La estimación por antigüedad se ofrece y se usa con un toque.
        go("itv-estimacion").assertTextContains("10 mar 2024", substring = true)
        go("itv-usar-estimacion").performClick()
        go("vehiculo-consumo").performTextInput("6,5")
        go("vehiculo-guardar").performClick()
        rule.waitForIdle()
        val v = store.data.value.records.single { it.id == id }
        assertEquals("2024-03-10", v.date); assertEquals(6.5, GarageMore.number(v, GarageMore.KEY_CONS))
        assertNull(v.extra[GarageMore.KEY_KIND]) // coche por defecto: no se guarda nada nuevo
        // Otro gasto en la pestaña de costes.
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToIndex(0)
        rule.onNodeWithText("Costes").performClick()
        go("otro-gasto-guardar").assertIsNotEnabled()
        go("otro-gasto-concepto").performTextInput("AP-68")
        go("otro-gasto-importe").performTextInput("12,50")
        go("otro-gasto-guardar").assertIsEnabled().performClick()
        rule.waitForIdle()
        assertEquals(1_250L, store.data.value.records.single { it.id == id }.entries.single().cents)
        go("otros-gastos")
        rule.onNode(hasText("Reparación: AP-68") and hasAnyAncestor(hasTestTag("otros-gastos"))).assertExists()
        go("costes-total").assertTextContains("12,50", substring = true)
    }
}
