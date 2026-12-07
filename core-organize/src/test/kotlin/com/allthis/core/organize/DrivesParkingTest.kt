package com.allthis.core.organize

import com.allthis.core.mobility.LatLon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.YearMonth

/** 0.9.21 · Mi garaje: trayectos (km, coste, resumen, CSV, línea recta) y aparcamiento (parquímetro). Datos ficticios. */
class DrivesParkingTest {
    private fun at(d: Int, h: Int, m: Int = 0, month: Int = 12) = LocalDateTime.of(2026, month, d, h, m)

    // =========================================================== Distancia
    @Test fun `linea recta entre dos puntos conocidos`() {
        // Bilbao (Plaza Moyúa) → Getxo: unos 11 km en línea recta.
        val bilbao = LatLon(43.2630, -2.9350)
        val getxo = LatLon(43.3569, -3.0110)
        val m = Drives.straightLineMeters(bilbao, getxo)!!
        assertTrue("$m", m in 11_000L..12_500L)
        assertEquals(0L, Drives.straightLineMeters(bilbao, bilbao))
        // Un grado de latitud ≈ 111,2 km.
        assertEquals(111_195.0, Drives.straightLineMeters(LatLon(10.0, 5.0), LatLon(11.0, 5.0))!!.toDouble(), 50.0)
    }

    @Test fun `sin uno de los puntos o con un punto invalido no hay distancia`() {
        assertNull(Drives.straightLineMeters(null, LatLon(43.0, -3.0)))
        assertNull(Drives.straightLineMeters(LatLon(43.0, -3.0), null))
        assertNull(Drives.straightLineMeters(LatLon(0.0, 0.0), LatLon(43.0, -3.0)))
        assertNull(Drives.straightLineMeters(LatLon(95.0, 0.5), LatLon(43.0, -3.0)))
    }

    @Test fun `prioridad de la distancia cuentakilometros escritos linea recta`() {
        val a = LatLon(43.2630, -2.9350); val b = LatLon(43.3569, -3.0110)
        assertEquals(15_400L to DistanceSource.ODOMETER, Drives.resolve(100_000, 115_400, 9_000, a, b))
        assertEquals(9_000L to DistanceSource.TYPED, Drives.resolve(null, null, 9_000, a, b))
        assertEquals(DistanceSource.STRAIGHT_LINE, Drives.resolve(null, null, null, a, b).second)
        assertTrue(DistanceSource.STRAIGHT_LINE.approximate)
        assertFalse(DistanceSource.ODOMETER.approximate)
        assertEquals(null to DistanceSource.NONE, Drives.resolve(null, null, null, a, null))
        // Un cuentakilómetros al revés no cuenta: se usa lo siguiente.
        assertEquals(9_000L to DistanceSource.TYPED, Drives.resolve(115_400, 100_000, 9_000, a, b))
    }

    // =========================================================== Km
    @Test fun `km escritos en formato espanol e internacional`() {
        assertEquals(12_345_000L, Drives.parseKm("12345"))
        assertEquals(12_345_600L, Drives.parseKm("12345,6"))
        assertEquals(12_345_600L, Drives.parseKm("12.345,6"))
        assertEquals(12_345_600L, Drives.parseKm("12 345.6"))
        assertEquals(12_345_670L, Drives.parseKm("12345.67"))
        assertEquals(12_345_000L, Drives.parseKm("12.345")) // punto de miles
        assertEquals(12_500L, Drives.parseKm("12.5"))
        assertEquals(7_000L, Drives.parseKm("7 km"))
        assertEquals(0L, Drives.parseKm("0"))
        assertNull(Drives.parseKm(""))
        assertNull(Drives.parseKm("-5"))
        assertNull(Drives.parseKm("doce"))
        assertNull(Drives.parseKm("1,2,3"))
    }

    @Test fun `cuentakilometros validado`() {
        assertNull(Drives.checkOdometer(100_000, 100_000))
        assertNull(Drives.checkOdometer(100_000, 145_200))
        assertEquals("Escribe los km iniciales", Drives.checkOdometer(null, 5))
        assertEquals("Escribe los km finales", Drives.checkOdometer(5, null))
        assertEquals("Los km finales no pueden ser menores que los iniciales", Drives.checkOdometer(145_200, 100_000))
        assertNotNull(Drives.checkOdometer(0, Drives.MAX_TRIP_METERS + 1))
        // El trayecto entero.
        assertNotNull(Drives.check(Drive(at(5, 10), at(5, 9))))
        assertNull(Drives.check(Drive(at(5, 9), at(5, 10), meters = 12_000, source = DistanceSource.TYPED)))
        assertNotNull(Drives.check(Drive(at(5, 9), at(5, 10), source = DistanceSource.ODOMETER, odoStartMeters = 2_000, odoEndMeters = 1_000)))
        assertNull("un trayecto en curso no tiene llegada", Drives.check(Drive(at(5, 9), null)))
    }

    // =========================================================== Coste
    @Test fun `coste por km en centimos sin coma flotante`() {
        assertEquals(2_600L, Drives.costCents(100_000, 260)) // 100 km × 0,26 €
        assertEquals(1L, Drives.costCents(50, 190)) // 0,05 km × 0,19 € = 0,0095 € → 1 céntimo
        assertEquals(0L, Drives.costCents(10, 190))
        assertEquals(3_458L, Drives.costCents(182_000, 190)) // 182 km × 0,19 € = 34,58 €
        assertEquals(0L, Drives.costCents(0, 260))
    }

    @Test fun `precio por km escrito`() {
        assertEquals(260L, Drives.parsePrice("0,26"))
        assertEquals(190L, Drives.parsePrice("0.19 €/km"))
        assertEquals(1_000L, Drives.parsePrice("1"))
        assertEquals(255L, Drives.parsePrice("0,255"))
        assertNull(Drives.parsePrice("0,2555"))
        assertNull(Drives.parsePrice("0"))
        assertNull(Drives.parsePrice("-0,2"))
        assertNull(Drives.parsePrice("11"))
        assertNull(Drives.parsePrice("abc"))
        assertEquals("0,26 €/km", Drives.formatPrice(260))
        assertEquals("0,255 €/km", Drives.formatPrice(255))
        assertEquals("1,00 €/km", Drives.formatPrice(1_000))
    }

    // =========================================================== Resumen mensual
    private val month = listOf(
        Drive(at(1, 8), at(1, 8, 40), DrivePurpose.WORK, 24_000, DistanceSource.ODOMETER, odoStartMeters = 1_000_000, odoEndMeters = 1_024_000),
        Drive(at(1, 17), at(1, 17, 35), DrivePurpose.WORK, 23_500, DistanceSource.TYPED),
        Drive(at(6, 11), at(6, 12, 5), DrivePurpose.PERSONAL, 41_000, DistanceSource.STRAIGHT_LINE, auto = true),
        Drive(at(9, 19), at(9, 19, 10), DrivePurpose.PERSONAL, null, DistanceSource.NONE, auto = true),
        // Otro mes y uno en curso: no cuentan.
        Drive(at(30, 9, month = 11), at(30, 10, month = 11), DrivePurpose.WORK, 99_000, DistanceSource.TYPED),
        Drive(at(10, 9), null, DrivePurpose.WORK, null, DistanceSource.NONE, auto = true),
    )

    @Test fun `resumen del mes por tipo con duracion y aproximados`() {
        val s = Drives.month(month, YearMonth.of(2026, 12), null)
        assertEquals(4, s.count)
        assertEquals(2, s.workCount)
        assertEquals(2, s.personalCount)
        assertEquals(47_500L, s.workMeters)
        assertEquals(41_000L, s.personalMeters)
        assertEquals(88_500L, s.totalMeters)
        assertEquals(41_000L, s.approxMeters)
        assertEquals(1, s.withoutDistance)
        assertEquals(40L + 35 + 65 + 10, s.minutes)
        assertNull(s.workCostCents)
        assertNull(s.totalCostCents)
    }

    @Test fun `resumen con coste por km`() {
        val s = Drives.month(month, YearMonth.of(2026, 12), 260)
        assertEquals(1_235L, s.workCostCents) // 47,5 km × 0,26 = 12,35 €
        assertEquals(1_066L, s.personalCostCents) // 41 km × 0,26 = 10,66 €
        assertEquals(2_301L, s.totalCostCents)
        assertEquals(0, Drives.month(month, YearMonth.of(2027, 1), 260).count)
    }

    @Test fun `duracion de un trayecto abierto cuenta hasta ahora`() {
        assertEquals(25L, Drives.minutes(Drive(at(10, 9), null), at(10, 9, 25)))
        assertEquals(40L, Drives.minutes(month[0], at(20, 0)))
        // Medianoche
        assertEquals(50L, Drives.minutes(Drive(at(10, 23, 40), at(11, 0, 30)), at(20, 0)))
    }

    @Test fun `reconexion rapida continua el trayecto`() {
        assertTrue(Drives.shouldResume(at(5, 10), at(5, 10, 2)))
        assertFalse(Drives.shouldResume(at(5, 10), at(5, 10, 3)))
        assertFalse(Drives.shouldResume(null, at(5, 10)))
        assertFalse("hora anterior (cambio de hora)", Drives.shouldResume(at(5, 10), at(5, 9, 59)))
    }

    // =========================================================== CSV
    @Test fun `csv para la declaracion de km`() {
        val csv = Drives.csv(month.take(3) + Drive(at(12, 23, 30), at(13, 0, 15), DrivePurpose.WORK, 30_000, DistanceSource.TYPED, vehicle = "Coche; azul", note = "=Visita"), 260)
        val lines = csv.trimEnd().split("\r\n")
        assertEquals("Fecha;Salida;Llegada;Duración (min);Km;Cálculo;Tipo;Vehículo;Km iniciales;Km finales;Detección;Nota;Coste (€)", lines[0])
        assertEquals("2026-12-01;08:00;08:40;40;24,000;Cuentakilómetros;Laboral;;1000,000;1024,000;Manual;;6,24", lines[1])
        assertEquals("2026-12-06;11:00;12:05;65;41,000;Aprox. en línea recta;Personal;;;;Bluetooth;;10,66", lines[3])
        // Cruza la medianoche, celdas con «;» entre comillas y sin fórmulas.
        assertEquals("2026-12-12;23:30;00:15 (+1);45;30,000;Km escritos;Laboral;\"Coche; azul\";;;Manual;'=Visita;7,80", lines[4])
        assertEquals(5, lines.size)
        // Sin precio no hay columna de coste; los trayectos en curso no salen.
        val plain = Drives.csv(month, null).trimEnd().split("\r\n")
        assertFalse(plain[0].contains("Coste"))
        assertEquals(1 + 5, plain.size)
    }

    @Test fun `formatos de km y duracion`() {
        assertEquals("12,3 km", Drives.formatKm(12_345))
        assertEquals("0,1 km", Drives.formatKm(50))
        assertEquals("182 km", Drives.formatKm(182_400))
        assertEquals("25 min", Drives.formatMinutes(25))
        assertEquals("1 h 05 min", Drives.formatMinutes(65))
        assertEquals("12,35 €", Drives.formatEuros(1_235))
    }

    // =========================================================== Parquímetro
    @Test fun `aviso del parquimetro antes de que se acabe`() {
        val now = at(5, 10)
        assertEquals(at(5, 11, 50), ParkingMeter.warnAt(at(5, 12), 10, now))
        // El momento del aviso ya pasó, pero aún queda tiempo: se avisa al acabar.
        assertEquals(at(5, 10, 5), ParkingMeter.warnAt(at(5, 10, 5), 10, now))
        // Ya se acabó: no hay aviso.
        assertNull(ParkingMeter.warnAt(at(5, 9, 59), 10, now))
        assertEquals(at(5, 12), ParkingMeter.warnAt(at(5, 12), 0, now))
    }

    @Test fun `tiempo restante y etiqueta del parquimetro`() {
        val now = at(5, 10)
        assertEquals(42L, ParkingMeter.remainingMinutes(at(5, 10, 42), now))
        assertEquals(1L, ParkingMeter.remainingMinutes(now.plusSeconds(59), now))
        assertEquals(0L, ParkingMeter.remainingMinutes(at(5, 9), now))
        assertEquals("Quedan 42 min", ParkingMeter.label(at(5, 10, 42), now))
        assertEquals("Quedan 1 h 05 min", ParkingMeter.label(at(5, 11, 5), now))
        assertEquals("Se acabó a las 09:30", ParkingMeter.label(at(5, 9, 30), now))
    }

    @Test fun `datos del parquimetro validados`() {
        assertNull(ParkingMeter.check(60, 10))
        assertNull(ParkingMeter.check(30, 0))
        assertNotNull(ParkingMeter.check(0, 0))
        assertNotNull(ParkingMeter.check(25 * 60, 10))
        assertNotNull(ParkingMeter.check(10, 10))
        assertNotNull(ParkingMeter.check(30, -1))
    }

    // =========================================================== Coordenadas y datos auxiliares
    @Test fun `coordenadas con punto decimal siempre`() {
        val p = LatLon(43.262701, -2.935012)
        assertEquals("43.262701,-2.935012", Coords.format(p))
        assertEquals(p, Coords.parse("43.262701,-2.935012"))
        assertEquals("43.26270, -2.93501", Coords.display(p))
        assertNull(Coords.parse(""))
        assertNull(Coords.parse("43.26"))
        assertNull(Coords.parse("1,2,3"))
        assertNull(Coords.parse("0,0"))
        assertNull(Coords.parse("abc,def"))
    }

    @Test fun `pares clave valor con escapes`() {
        val text = KeyValues.encode(mapOf("m" to "1200", "src" to "line", "from" to "43.1,-2.9", "addr" to "C/ Mayor 1; 2=B 50%", "vacio" to "", "nulo" to null))
        assertEquals(mapOf("m" to "1200", "src" to "line", "from" to "43.1,-2.9", "addr" to "C/ Mayor 1; 2=B 50%"), KeyValues.decode(text))
        assertTrue(KeyValues.decode("").isEmpty())
        assertTrue(KeyValues.decode(null).isEmpty())
        assertEquals(mapOf("a" to "1"), KeyValues.decode("a=1;roto;=x"))
    }
}
