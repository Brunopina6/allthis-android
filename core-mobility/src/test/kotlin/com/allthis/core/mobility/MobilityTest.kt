package com.allthis.core.mobility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Datos FICTICIOS con el formato documentado de cada servicio. */
class MobilityTest {
    private fun res(name: String) = javaClass.classLoader!!.getResourceAsStream(name)!!.reader(Charsets.UTF_8)
    private val center = LatLon(43.263, -2.935)

    @Test fun `lector JSON en flujo con escapes, anidados y nulos`() {
        val j = JsonCursor(StringReader("""{"a":"x\"yé","b":[1,2,{"c":null}],"d":{"e":true},"f":-1.5e2}"""))
        j.beginObject()
        assertEquals("a", j.nextName()); assertEquals("x\"yé", j.nextString())
        assertEquals("b", j.nextName()); j.skipValue()
        assertEquals("d", j.nextName()); assertEquals(mapOf("e" to "true"), j.nextFlatObject())
        assertEquals("f", j.nextName()); assertEquals(-150.0, j.nextDoubleOrNull()!!, 0.0)
        assertFalse(j.hasNext()); j.endObject()
    }

    @Test fun `listado oficial de gasolineras con coma decimal, productos nuevos y estaciones sin coordenadas`() {
        val snap = MineturParser.parse(res("minetur_ficticio.json"))
        assertTrue(snap.ok)
        assertEquals("04/12/2026 9:15:32", snap.dateText)
        assertEquals(4, snap.stations.size) // la que no tiene coordenadas se descarta
        val s = snap.stations.first { it.id == "90001" }
        assertEquals(1599L, s.price(FuelProduct.G95E5)); assertEquals(1459L, s.price(FuelProduct.DIESEL)); assertEquals(1729L, s.price(FuelProduct.G98E5))
        assertNull(s.price(FuelProduct.LPG))
        assertEquals("ESTACIÓN EJEMPLO NORTE", s.brand)
        assertEquals(43.263, s.position.lat, 1e-9)
        // Un producto que la app aún no conoce se conserva con su nombre.
        assertEquals(2100L, snap.stations.first { it.id == "90002" }.prices["Producto Nuevo"])
        assertFalse(snap.stations.first { it.id == "90003" }.publicSale)
    }

    @Test fun `busqueda por distancia, precio y venta al publico`() {
        val st = MineturParser.parse(res("minetur_ficticio.json")).stations
        val near = FuelSearch.search(st, StationQuery(center, radiusKm = 5.0, sort = StationSort.PRICE))
        assertEquals(listOf("90002", "90001"), near.map { it.station.id }) // la cooperativa (R) y la de Madrid quedan fuera
        assertEquals(listOf("90001", "90002"), FuelSearch.search(st, StationQuery(center, 5.0, sort = StationSort.DISTANCE)).map { it.station.id })
        assertEquals(listOf("90002"), FuelSearch.search(st, StationQuery(center, 5.0, maxPriceMilli = 1560)).map { it.station.id })
        assertEquals(3, FuelSearch.search(st, StationQuery(center, 5.0, includeRestricted = true)).size)
        assertEquals(Triple(1549L, 1574L, 1599L), FuelSearch.stats(near))
        assertTrue(near.first().distanceMeters in 1000.0..2000.0)
    }

    @Test fun `horarios del listado`() {
        val friday10 = LocalDateTime.of(2026, 12, 4, 10, 0)
        val sunday10 = LocalDateTime.of(2026, 12, 6, 10, 0)
        val saturday16 = LocalDateTime.of(2026, 12, 5, 16, 0)
        val h = "L-V: 06:00-22:00; S: 07:00-15:00"
        assertEquals(true, Schedule.isOpen(h, friday10))
        assertEquals(false, Schedule.isOpen(h, sunday10))
        assertEquals(false, Schedule.isOpen(h, saturday16))
        assertEquals(true, Schedule.isOpen("L-D: 24H", sunday10))
        assertEquals(true, Schedule.isOpen("L-D: 22:00-06:00", LocalDateTime.of(2026, 12, 4, 2, 0)))
        assertEquals(true, Schedule.isOpen("L-S: 07:00-14:00 y 16:00-21:00", saturday16))
        assertNull(Schedule.isOpen("Consultar", friday10))
    }

    @Test fun `puntos de recarga de OpenStreetMap con potencia y precio solo si constan`() {
        val pts = Overpass.parse(res("overpass_ficticio.json"))
        assertEquals(3, pts.size)
        val a = pts.first { it.id == "node/1001" }
        assertEquals(150.0, a.maxPowerKw!!, 0.0); assertEquals(490L, a.pricePerKwhMilli); assertTrue(a.fast)
        assertEquals(listOf("CCS (Combo 2)", "Tipo 2"), a.connectors.map { it.label })
        val b = pts.first { it.id == "way/2002" }
        assertEquals(43.27, b.position.lat, 1e-9); assertNull(b.pricePerKwhMilli); assertEquals(7.4, b.maxPowerKw!!, 1e-9)
        assertEquals("Otro Operador Ficticio", b.displayName)
        val c = pts.first { it.id == "node/1003" }
        assertEquals(11.0, c.maxPowerKw!!, 1e-9); assertEquals(250L, c.pricePerKwhMilli); assertTrue(c.isPrivate)
        // Filtros: los privados quedan fuera por defecto; potencia mínima; orden por precio.
        assertEquals(listOf("node/1001", "way/2002"), ChargerSearch.search(pts, ChargerQuery(center, 5.0)).map { it.point.id })
        assertEquals(listOf("node/1001"), ChargerSearch.search(pts, ChargerQuery(center, 5.0, minPowerKw = 50.0)).map { it.point.id })
        assertEquals("node/1003", ChargerSearch.search(pts, ChargerQuery(center, 5.0, includePrivate = true), sortByPrice = true).first().point.id)
        assertTrue(Overpass.chargersQuery(center, 3000).contains("around:3000,43.26300,-2.93500"))
        assertNull(Overpass.pricePerKwh("gratis")); assertEquals(390L, Overpass.pricePerKwh("0.39 €/kWh"))
    }

    /** Extractos de descargas REALES del 4-12-2026 (datos abiertos del Ministerio y de OpenStreetMap, ODbL). */
    @Test fun `extracto real del Ministerio en su direccion actual`() {
        assertTrue(MineturParser.URLS.first().startsWith("https://energia.serviciosmin.gob.es/"))
        val snap = MineturParser.parse(res("minetur_real_extracto.json"))
        assertTrue(snap.ok); assertTrue(snap.dateText.startsWith("04/12/2026"))
        assertEquals(listOf("3119", "15493", "3118"), snap.stations.map { it.id }) // la estación sin latitud se descarta
        val p = snap.stations.first { it.id == "15493" }
        assertEquals("PLENERGY", p.displayName); assertEquals(1399L, p.price(FuelProduct.G95E5)); assertEquals(1629L, p.price(FuelProduct.DIESEL))
        assertEquals(40.528778, p.position.lat, 1e-9); assertEquals(-3.481639, p.position.lon, 1e-9)
    }

    @Test fun `extracto real de Overpass y servidor saturado`() {
        val pts = Overpass.parse(res("overpass_real_extracto.json"))
        assertEquals(listOf("node/3255591988", "node/4159123218", "node/4429212790"), pts.map { it.id })
        assertTrue(pts.all { p -> p.connectors.map { it.label }.containsAll(listOf("CCS (Combo 2)", "CHAdeMO", "Tipo 2")) })
        assertTrue(pts.all { it.pricePerKwhMilli == null }) // no publican precio: no se inventa
        val busy = """{"version":0.6,"elements":[],"remark":"runtime error: Query timed out in \"query\" at line 1 after 26 seconds."}"""
        assertTrue(runCatching { Overpass.parse(StringReader(busy)) }.exceptionOrNull() is java.io.IOException)
        assertTrue(Overpass.parse(StringReader("""{"version":0.6,"elements":[]}""")).isEmpty())
    }

    @Test fun `calculadoras de trayecto, desvio y recarga`() {
        assertEquals(2400L, TripMath.tripCostCents(250.0, 6.0, 1600)) // 15 L × 1,60 €
        assertEquals(4000L, TripMath.fillCostCents(50.0, 0.5, 1600))
        // 40 L, 8 céntimos más barato, 6 km extra a 6 L/100: ahorra 3,20 € y gasta ≈ 0,55 € → compensa.
        assertEquals(265L, TripMath.detourSavingCents(40.0, 1600, 1520, 6.0, 6.0))
        assertTrue(TripMath.detourSavingCents(10.0, 1600, 1590, 20.0, 6.0) < 0)
        val c = TripMath.charge(60.0, 20, 80, 490, 150.0, 100.0)
        assertEquals(39.6, c.kwh, 1e-9); assertEquals(1940L, c.costCents); assertEquals(24, c.minutes)
        val slow = TripMath.charge(60.0, 20, 100, null, 7.4, null)
        assertNull(slow.costCents); assertEquals(429, slow.minutes) // 52,8 kWh a 7,4 kW (en AC no se ralentiza)
        assertEquals(0.0, TripMath.charge(60.0, 80, 20, 490, 50.0, null).kwh, 0.0)
    }

    @Test fun `ITV en Espana, mantenimiento y consumo real lleno a lleno`() {
        val reg = LocalDate.of(2020, 3, 10)
        val today = LocalDate.of(2026, 12, 4)
        assertEquals(LocalDate.of(2024, 3, 10), ItvRules.next(VehicleKind.CAR, reg, null, today))
        assertEquals(LocalDate.of(2026, 3, 1), ItvRules.next(VehicleKind.CAR, reg, LocalDate.of(2024, 3, 1), today))
        assertEquals(LocalDate.of(2026, 1, 15), ItvRules.next(VehicleKind.CAR, LocalDate.of(2014, 1, 1), LocalDate.of(2025, 1, 15), today)) // > 10 años: anual
        assertEquals(LocalDate.of(2022, 3, 10), ItvRules.next(VehicleKind.VAN, reg, null, today))
        assertNull(ItvRules.next(VehicleKind.OTHER, reg, null, today))

        val oil = Maintenance.of("oil")!!
        val due = Maintenance.nextDue(oil, LocalDate.of(2026, 1, 10), 50_000)
        assertEquals(Maintenance.Due(LocalDate.of(2027, 1, 10), 65_000), due)
        assertEquals(DueStatus.OK, Maintenance.status(due, today, 60_000))
        assertEquals(DueStatus.SOON, Maintenance.status(due, today, 64_500))
        assertEquals(DueStatus.OVERDUE, Maintenance.status(due, LocalDate.of(2027, 2, 1), 60_000))

        val fills = listOf(
            FillUp(LocalDate.of(2026, 10, 1), 10_000, 40.0, 6400, true),
            FillUp(LocalDate.of(2026, 10, 20), 10_300, 20.0, 3200, false),
            FillUp(LocalDate.of(2026, 11, 5), 10_600, 22.0, 3520, true),
        )
        val e = FuelEconomy.compute(fills)
        assertEquals(7.0, e.per100!!, 1e-9) // (20 + 22) L / 600 km
        assertEquals(11.2, e.costPerKmCents!!, 1e-9)
        assertEquals(13120L, e.totalCents)
        assertNull(FuelEconomy.compute(fills.take(2)).per100) // sin dos llenados completos no se inventa
    }

    @Test fun `geovallas solo cuando hacen falta y aviso al salir de casa`() {
        val home = PlaceSpec(1, PlaceKind.HOME, center, 50)
        val shop = PlaceSpec(2, PlaceKind.SHOP, LatLon(43.27, -2.94), 150)
        assertTrue(FencePlanner.plan(listOf(home, shop), leaveHomeAlert = false, emptyMap()).isEmpty())
        val plan = FencePlanner.plan(listOf(home, shop), leaveHomeAlert = true, mapOf(2L to setOf("ARRIVE"), 1L to setOf("ARRIVE")))
        assertEquals(2, plan.size)
        val h = plan.first { it.placeId == 1L }
        assertTrue(h.exit && h.enter); assertEquals(100, h.radiusMeters)
        assertEquals(FenceSpec(2, shop.position, 150, enter = true, exit = false), plan.first { it.placeId == 2L })

        val zone = ZoneId.of("Europe/Madrid")
        val at = { hh: Int -> ZonedDateTime.of(LocalDate.of(2026, 12, 4), LocalTime.of(hh, 0), zone).toInstant().toEpochMilli() }
        assertTrue(LeaveHomeRule.shouldNotify(3, null, at(10), zone))
        assertFalse(LeaveHomeRule.shouldNotify(0, null, at(10), zone))
        assertFalse(LeaveHomeRule.shouldNotify(3, at(9), at(10), zone)) // ya avisado hace 1 h
        assertTrue(LeaveHomeRule.shouldNotify(3, at(6), at(10), zone))
        assertFalse(LeaveHomeRule.shouldNotify(3, null, at(2), zone)) // de madrugada no
        assertTrue(PlaceReminderRule.shouldFire("ARRIVE", true, null, 0))
        assertFalse(PlaceReminderRule.shouldFire("ARRIVE", false, null, 0))
        assertFalse(PlaceReminderRule.shouldFire("LEAVE", false, 0, 10_000))
        assertEquals("1,5 km", Geo.formatDistance(1500.0)); assertEquals("350 m", Geo.formatDistance(347.0))
    }

    @Test fun `niveles de precio verde amarillo rojo por tercios`() {
        val lv = PriceLevels.of(listOf(1449L, 1459L, 1489L, 1499L, 1529L, 1559L))
        assertEquals(PriceLevel.CHEAP, lv[1449]); assertEquals(PriceLevel.CHEAP, lv[1459])
        assertEquals(PriceLevel.MEDIUM, lv[1489]); assertEquals(PriceLevel.MEDIUM, lv[1499])
        assertEquals(PriceLevel.EXPENSIVE, lv[1529]); assertEquals(PriceLevel.EXPENSIVE, lv[1559])
        // Un precio extremo no deja a todas en el mismo color.
        val outlier = PriceLevels.of(listOf(1449L, 1450L, 1451L, 1452L, 1453L, 2999L))
        assertEquals(PriceLevel.EXPENSIVE, outlier[2999]); assertEquals(PriceLevel.CHEAP, outlier[1449])
        assertEquals(PriceLevel.CHEAP, PriceLevels.of(listOf(1500L, 1500L))[1500])
    }

    @Test fun `por defecto se ordena de mas barata a mas cara`() {
        assertEquals(StationSort.PRICE, StationSort.entries.first())
    }
}
