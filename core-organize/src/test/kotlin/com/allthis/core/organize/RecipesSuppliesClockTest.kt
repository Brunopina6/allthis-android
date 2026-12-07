package com.allthis.core.organize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime

/** 0.9.20 · Recetas y menú, suministros y fichaje: lógica pura con datos ficticios. */
class RecipesSuppliesClockTest {
    private val today = LocalDate.of(2026, 12, 7) // lunes

    // =========================================================== Recetas
    @Test fun `nombre normalizado sin cantidades unidades tildes ni plural`() {
        assertEquals("arroz bomba", Ingredients.normalize("200 g de Arroz bomba"))
        assertEquals("huevo", Ingredients.normalize("2 huevos"))
        assertEquals("huevo", Ingredients.normalize("Huevos (ejemplo)"))
        assertEquals("tomate", Ingredients.normalize("Tomates, maduros"))
        assertEquals("aceite oliva", Ingredients.normalize("2 cucharadas de aceite de oliva"))
        assertEquals("ajo", Ingredients.normalize("3 dientes de ajo"))
        assertEquals("harina", Ingredients.normalize("1,5 kg de harina"))
        assertEquals("cebolla", Ingredients.normalize("una cebolla"))
        assertEquals("limon", Ingredients.normalize("Limones"))
        assertEquals("nuez", Ingredients.normalize("100g de nueces"))
        assertEquals("yogur", Ingredients.normalize("2 uds. de yogures"))
        assertEquals("sal", Ingredients.normalize("Sal al gusto"))
        assertEquals("platano", Ingredients.normalize("Plátanos"))
        assertEquals(listOf("Arroz", "Pollo"), Ingredients.lines("- Arroz\n\n• Pollo\n   "))
    }

    @Test fun `coincidencias con la despensa`() {
        assertTrue(Ingredients.matches("300 g de arroz", "Arroz bomba"))
        assertTrue(Ingredients.matches("aceite de oliva", "Aceite"))
        assertTrue(Ingredients.matches("Huevos", "huevo"))
        assertTrue(Ingredients.matches("Leche", "Leche (ejemplo)"))
        assertFalse(Ingredients.matches("pan rallado", "Pan de molde"))
        assertFalse(Ingredients.matches("arroz", "harina"))
        assertFalse(Ingredients.matches("", "harina"))
    }

    @Test fun `que puedo cocinar ordena por porcentaje y dice lo que falta`() {
        data class R(val name: String, val ing: List<String>)
        val tortilla = R("Tortilla", listOf("4 huevos", "3 patatas", "1 cebolla", "aceite"))
        val arroz = R("Arroz con leche", listOf("100 g de arroz", "1 l de leche", "azúcar", "canela en rama"))
        val nada = R("Sin ingredientes", emptyList())
        val ensalada = R("Ensalada", listOf("lechuga", "tomate"))
        val pantry = listOf("Huevos", "Patatas", "Aceite de oliva", "Arroz (ejemplo)", "Leche")
        val res = Recipes.whatCanICook(listOf(nada, ensalada, arroz, tortilla), { it.ing }, { it.name }, pantry)
        assertEquals(listOf("Tortilla", "Arroz con leche", "Ensalada", "Sin ingredientes"), res.map { it.recipe.name })
        assertEquals(75, res[0].percent)
        assertEquals(listOf("1 cebolla"), res[0].missing)
        assertEquals(50, res[1].percent)
        assertEquals(listOf("azúcar", "canela en rama"), res[1].missing)
        assertEquals(0, res[2].percent)
        assertEquals(0, res[3].percent)
        assertEquals(100, Recipes.coverage("x", listOf("leche"), pantry).percent)
    }

    @Test fun `lo que falta del menu sin repetir`() {
        val pantry = listOf("Arroz", "Leche")
        val menu = listOf(
            listOf("200 g de arroz", "2 tomates", "Cebolla"),
            listOf("1 tomate", "Pollo"),            // el tomate ya está en la lista
            listOf("200 g de arroz", "2 tomates", "Cebolla"), // receta repetida
        )
        val missing = Recipes.missingForMenu(menu, pantry)
        assertEquals(listOf("2 tomates", "Cebolla", "Pollo"), missing)
        assertEquals("Falta para el menú de la semana:\n- 2 tomates\n- Cebolla\n- Pollo", Recipes.shoppingText(missing))
        assertEquals("", Recipes.shoppingText(emptyList()))
        assertTrue(Recipes.missingForMenu(emptyList(), pantry).isEmpty())
    }

    @Test fun `semana de lunes a domingo`() {
        assertEquals(LocalDate.of(2026, 12, 7), WeekPlan.monday(LocalDate.of(2026, 12, 13)))
        assertEquals(LocalDate.of(2026, 12, 7), WeekPlan.monday(today))
        assertEquals(7, WeekPlan.days(today).size)
        assertEquals(LocalDate.of(2026, 12, 13), WeekPlan.days(today).last())
    }

    // =========================================================== Suministros
    @Test fun `lecturas y precios sin errores de redondeo`() {
        assertEquals(1_234_567L, Supplies.parseReading("1234,567"))
        assertEquals(1_234_500L, Supplies.parseReading("1234.5"))
        assertEquals(1_000_000L, Supplies.parseReading("1000"))
        assertNull(Supplies.parseReading("12,3456"))
        assertNull(Supplies.parseReading("1.234,5"))
        assertNull(Supplies.parseReading("abc"))
        assertEquals(154_321L, Supplies.parsePrice("0,154321"))
        assertEquals(100_000L, Supplies.parsePrice("0.1"))
        assertNull(Supplies.parsePrice("0"))
        assertNull(Supplies.parsePrice("0,1234567"))
        assertEquals("1234,567", Supplies.formatReading(1_234_567))
        assertEquals("1000", Supplies.formatReading(1_000_000))
        assertEquals("0,15", Supplies.formatPrice(150_000))
        assertEquals("0,154321", Supplies.formatPrice(154_321))
        // 0,1 × 3 sería 0,30000000000000004 con Double; aquí es exacto.
        assertEquals(30L, Supplies.energyCents(3_000, 100_000))
        // 123,4 kWh × 0,154321 €/kWh = 19,0432114 € → 1904 céntimos.
        assertEquals(1904L, Supplies.energyCents(123_400, 154_321))
        // Medio céntimo exacto: redondeo hacia arriba.
        assertEquals(1L, Supplies.energyCents(50, 100_000))
    }

    @Test fun `periodos consumo medio coste y prevision`() {
        val r = listOf(
            MeterReading(today.plusDays(30), 1_300_000),
            MeterReading(today, 1_000_000),
            MeterReading(today.plusDays(60), 1_660_000),
        )
        // 0,15 €/kWh y 6 € de cuota al mes.
        val p = Supplies.periods(r, 150_000, 600)
        assertEquals(2, p.size)
        assertEquals(30L, p[0].days)
        assertEquals(300_000L, p[0].milli)
        assertEquals(4500L, p[0].energyCents)       // 300 kWh × 0,15 €
        assertEquals(592L, p[0].feeCents)           // 6 € × 30 × 12 / 365 = 5,9178 €
        assertEquals(5092L, p[0].costCents)
        assertEquals(360_000L, p[1].milli)
        assertEquals(5400L + 592L, p[1].costCents)
        // 660 kWh en 60 días = 11 kWh/día.
        assertEquals(0, BigDecimal("11000").compareTo(Supplies.dailyAverage(p)))
        val f = Supplies.monthlyForecast(p, 150_000, 600)!!
        assertEquals(334_583L, f.monthMilli)        // 11 × 365/12 = 334,583 kWh
        assertEquals(5619L, f.monthCents)           // 50,1875 € + 6 € = 56,1875 → 56,19 €
        assertNull(Supplies.monthlyForecast(emptyList(), 150_000, 600))
        assertEquals(0L, Supplies.feeCents(null, 30))
    }

    @Test fun `contador cambiado empieza de nuevo y el tramo se salta`() {
        val r = listOf(
            MeterReading(today, 5_000_000),
            MeterReading(today.plusDays(10), 5_100_000),
            MeterReading(today.plusDays(20), 20_000, meterChanged = true),
            MeterReading(today.plusDays(30), 120_000),
        )
        val p = Supplies.periods(r, 1_000_000, null)
        assertEquals(listOf(100_000L, 100_000L), p.map { it.milli })
        assertEquals(listOf(today, today.plusDays(20)), p.map { it.from })
        assertEquals(listOf(10000L, 10000L), p.map { it.costCents })
    }

    @Test fun `una lectura menor que la anterior avisa salvo contador cambiado`() {
        val r = listOf(MeterReading(today, 1_000_000), MeterReading(today.plusDays(30), 1_200_000))
        val low = Supplies.check(r, MeterReading(today.plusDays(40), 1_100_000), "kWh")
        assertNotNull(low)
        assertTrue(low!!, low.contains("menor que la anterior") && low.contains("1200 kWh") && low.contains("Contador cambiado"))
        assertNull(Supplies.check(r, MeterReading(today.plusDays(40), 1_100_000, meterChanged = true), "kWh"))
        assertNull(Supplies.check(r, MeterReading(today.plusDays(40), 1_200_000), "kWh"))
        // Entre dos lecturas: no puede pasar de la siguiente.
        val high = Supplies.check(r, MeterReading(today.plusDays(10), 1_250_000), "kWh")
        assertTrue(high!!, high.contains("mayor que la siguiente"))
        assertNull(Supplies.check(r, MeterReading(today.plusDays(10), 1_100_000), "kWh"))
        assertNull(Supplies.check(emptyList(), MeterReading(today, 0), "m³"))
    }

    // =========================================================== Fichaje
    private fun t(day: LocalDate, h: Int, m: Int = 0) = day.atTime(h, m)

    @Test fun `horas con pausas`() {
        val s = ClockShift(t(today, 8), t(today, 16, 30), listOf(ClockPause(t(today, 11), t(today, 11, 20)), ClockPause(t(today, 14), t(today, 14, 40))))
        assertEquals(60L, WorkClock.pauseMinutes(s, t(today, 20)))
        assertEquals(7 * 60 + 30L, WorkClock.workedMinutes(s, t(today, 20)))
        // Una pausa que se sale del fichaje se recorta.
        val c = ClockShift(t(today, 8), t(today, 9), listOf(ClockPause(t(today, 8, 50), t(today, 9, 30))))
        assertEquals(50L, WorkClock.workedMinutes(c, t(today, 20)))
    }

    @Test fun `fichaje abierto y pausa abierta cuentan hasta ahora`() {
        val now = t(today, 12, 15)
        val open = ClockShift(t(today, 8), null)
        assertTrue(open.isOpen)
        assertEquals(4 * 60 + 15L, WorkClock.workedMinutes(open, now))
        val paused = ClockShift(t(today, 8), null, listOf(ClockPause(t(today, 12), null)))
        assertTrue(paused.onPause)
        assertEquals(4 * 60L, WorkClock.workedMinutes(paused, now))
        assertEquals(15L, WorkClock.pauseMinutes(paused, now))
    }

    @Test fun `el fichaje que cruza la medianoche cuenta en el dia de entrada`() {
        val night = WorkClock.resolve(today, 22 * 60, 6 * 60, listOf(2 * 60 to 2 * 60 + 30))
        assertEquals(t(today.plusDays(1), 6), night.end)
        assertEquals(t(today.plusDays(1), 2), night.pauses.single().start)
        assertEquals(7 * 60 + 30L, WorkClock.workedMinutes(night, t(today.plusDays(2), 0)))
        val w = WorkClock.week(listOf(night), today, t(today.plusDays(2), 0))
        assertEquals(450L, w.days[0].minutes)
        assertEquals(0L, w.days[1].minutes)
        // Domingo por la noche: cuenta en esa semana aunque termine el lunes siguiente.
        val sunday = WorkClock.resolve(today.plusDays(6), 23 * 60, 3 * 60)
        val w2 = WorkClock.week(listOf(sunday), today, t(today.plusDays(8), 0))
        assertEquals(240L, w2.days[6].minutes)
        assertEquals(0L, WorkClock.week(listOf(sunday), today.plusDays(7), t(today.plusDays(8), 0)).totalMinutes)
    }

    @Test fun `semana jornada contratada y diferencia`() {
        val now = t(today.plusDays(7), 0)
        val shifts = (0L..4L).map { d -> WorkClock.resolve(today.plusDays(d), 8 * 60, 17 * 60, listOf(13 * 60 to 13 * 60 + 30)) } // 8 h 30 min × 5
        val w = WorkClock.week(shifts, today.plusDays(3), now)
        assertEquals(today, w.monday)
        assertEquals(7, w.days.size)
        assertEquals(5 * 510L, w.totalMinutes)
        assertEquals(150L, w.diffMinutes)
        assertEquals("+2 h 30 min de más", WorkClock.formatDiff(w.diffMinutes))
        val short = WorkClock.week(shifts.take(4), today, now, 37 * 60 + 30)
        assertEquals(4 * 510L - 2250, short.diffMinutes)
        assertEquals("faltan 3 h 30 min", WorkClock.formatDiff(short.diffMinutes))
        assertEquals("justo la jornada", WorkClock.formatDiff(0))
        assertEquals("7 h 05 min", WorkClock.format(425))
        assertEquals("45 min", WorkClock.format(45))
        assertEquals("8 h", WorkClock.format(480))
        assertEquals(mapOf(today to 510L), WorkClock.perDay(shifts.take(1), now))
    }

    @Test fun `comprobaciones del fichaje`() {
        val now = t(today, 18)
        assertNull(WorkClock.check(WorkClock.resolve(today, 8 * 60, 15 * 60), emptyList(), now))
        assertEquals("La entrada no puede ser en el futuro", WorkClock.check(ClockShift(t(today, 19), null), emptyList(), now))
        assertEquals("La salida no puede ser en el futuro", WorkClock.check(ClockShift(t(today, 8), t(today, 19)), emptyList(), now))
        assertEquals("Un fichaje no puede durar 24 horas o más", WorkClock.check(WorkClock.resolve(today.minusDays(2), 8 * 60, 8 * 60), emptyList(), now))
        assertEquals("Cada pausa tiene que estar dentro del fichaje",
            WorkClock.check(ClockShift(t(today, 8), t(today, 12), listOf(ClockPause(t(today, 7), t(today, 7, 30)))), emptyList(), now))
        assertEquals("Las pausas se solapan", WorkClock.check(ClockShift(t(today, 8), t(today, 12),
            listOf(ClockPause(t(today, 9), t(today, 10)), ClockPause(t(today, 9, 30), t(today, 10, 30)))), emptyList(), now))
        assertEquals("Termina la pausa antes de fichar la salida", WorkClock.check(ClockShift(t(today, 8), t(today, 12), listOf(ClockPause(t(today, 9), null))), emptyList(), now))
        val other = ClockShift(t(today, 8), t(today, 12))
        assertTrue(WorkClock.check(ClockShift(t(today, 11), t(today, 14)), listOf(other), now)!!.startsWith("Se solapa"))
        assertNull(WorkClock.check(ClockShift(t(today, 12), t(today, 14)), listOf(other), now))
        assertEquals("Ya hay un fichaje abierto: ficha la salida primero",
            WorkClock.check(ClockShift(t(today, 17), null), listOf(ClockShift(t(today.minusDays(1), 8), null)), now))
    }

    @Test fun `jornada escrita a mano y csv`() {
        assertEquals(2400L, WorkClock.parseHours("40"))
        assertEquals(2250L, WorkClock.parseHours("37,5"))
        assertEquals(2250L, WorkClock.parseHours("37:30"))
        assertNull(WorkClock.parseHours("0"))
        assertNull(WorkClock.parseHours("200"))
        assertNull(WorkClock.parseHours("muchas"))
        assertEquals("7,75", WorkClock.decimalHours(465))
        val night = WorkClock.resolve(today, 22 * 60, 6 * 60)
        val day = WorkClock.resolve(today.minusDays(1), 8 * 60, 15 * 60 + 45, listOf(11 * 60 to 11 * 60 + 15))
        val csv = WorkClock.csv(listOf(night to "Guardia; noche", day to "=SUMA()"), LocalDateTime.of(2026, 12, 9, 0, 0))
        val lines = csv.trimEnd().split("\r\n")
        assertEquals("Fecha;Entrada;Salida;Pausas (min);Horas;Horas (decimal);Nota", lines[0])
        assertEquals("2026-12-06;08:00;15:45;15;7:30;7,50;'=SUMA()", lines[1])
        assertEquals("2026-12-07;22:00;06:00 (+1);0;8:00;8,00;\"Guardia; noche\"", lines[2])
    }
}
