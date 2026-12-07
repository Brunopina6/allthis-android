package com.allthis.core.data

import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.model.CycleDay
import com.allthis.core.data.model.CycleSymptom
import com.allthis.core.data.model.DebtDirection
import com.allthis.core.data.model.GiftStatus
import com.allthis.core.data.model.LifeRecord
import com.allthis.core.data.model.PantryEnd
import com.allthis.core.data.model.PantrySpot
import com.allthis.core.data.model.PetEventKind
import com.allthis.core.data.model.RecordKind
import com.allthis.core.data.model.StorageSpot
import com.allthis.core.data.model.toRecord
import com.allthis.core.data.repository.CycleRepository
import com.allthis.core.data.repository.RecordRepository
import com.allthis.core.organize.CycleFlow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Datos de EJEMPLO de los registros personales (0.9.18). Todo es ficticio, lleva isDemo y se elimina desde Ajustes.
 * Los ejemplos no crean avisos (notify = false), así que no suena nada.
 */
class RecordsDemo(
    private val records: RecordRepository,
    private val cycle: CycleRepository,
    private val clock: Clock,
) {
    private fun today(): LocalDate = Instant.ofEpochMilli(clock.now()).atZone(ZoneId.systemDefault()).toLocalDate()

    suspend fun seed() {
        val t = today()
        if (records.byModule(ModuleIds.LENT).none { it.isDemo }) {
            records.save(LifeRecord(kind = RecordKind.LENT, title = "Taladro (ejemplo)", person = "Vecino del 2.º", date = t.minusDays(12), endDate = t.plusDays(2), isDemo = true))
            records.save(LifeRecord(kind = RecordKind.LENT, title = "Novela «El camino» (ejemplo)", person = "Lucía", date = t.minusDays(40), endDate = t.minusDays(5), isDemo = true))
        }
        if (records.byModule(ModuleIds.WHEREIS).none { it.isDemo }) {
            records.save(LifeRecord(kind = RecordKind.STORED, title = "Pasaportes (ejemplo)", place = "Dormitorio", status = StorageSpot.DRAWER.name, tags = listOf("papeles", "viaje"), isDemo = true))
            records.save(LifeRecord(kind = RecordKind.STORED, title = "Adornos de Navidad (ejemplo)", place = "Trastero", status = StorageSpot.BOX.name, tags = listOf("navidad"), isDemo = true))
        }
        if (records.byModule(ModuleIds.PLANTS).none { it.isDemo }) {
            val p = records.save(LifeRecord(kind = RecordKind.PLANT, title = "Potus (ejemplo)", place = "Salón", everyDays = 7, isDemo = true))
            records.water(p, t.minusDays(8))
            val b = records.save(LifeRecord(kind = RecordKind.PLANT, title = "Albahaca (ejemplo)", place = "Balcón", everyDays = 2, isDemo = true))
            records.water(b, t.minusDays(1))
        }
        if (records.byModule(ModuleIds.PETS).none { it.isDemo }) {
            val pet = records.save(LifeRecord(kind = RecordKind.PET, title = "Luna (ejemplo)", note = "Gata · chip ficticio", isDemo = true))
            records.save(LifeRecord(kind = RecordKind.PET_EVENT, parentId = pet, title = "Vacuna trivalente", status = PetEventKind.VACCINE.name, date = t.plusDays(9), isDemo = true))
            val past = records.save(LifeRecord(kind = RecordKind.PET_EVENT, parentId = pet, title = "Revisión anual", status = PetEventKind.VET.name, date = t.minusDays(60), isDemo = true))
            records.setDone(past, true, t.minusDays(60))
        }
        if (records.byModule(ModuleIds.GIFTS).none { it.isDemo }) {
            val ana = records.save(LifeRecord(kind = RecordKind.GIFT_PERSON, title = "Ana (ejemplo)", date = t.minusDays(45), endDate = t.plusDays(20), note = "Cumpleaños", isDemo = true))
            records.save(LifeRecord(kind = RecordKind.GIFT_IDEA, parentId = ana, title = "Libro de fotografía", amountCents = 3500, status = GiftStatus.IDEA.name, isDemo = true))
            records.save(LifeRecord(kind = RecordKind.GIFT_IDEA, parentId = ana, title = "Entradas de teatro", amountCents = 6000, status = GiftStatus.BOUGHT.name, isDemo = true))
        }
        if (records.byModule(ModuleIds.DEBTS).none { it.isDemo && it.kind == RecordKind.DEBT }) {
            records.save(LifeRecord(kind = RecordKind.DEBT, title = "Cena del viernes (ejemplo)", person = "Marta", amountCents = 2350, direction = DebtDirection.OWED_TO_ME, date = t.minusDays(3), isDemo = true))
            records.save(LifeRecord(kind = RecordKind.DEBT, title = "Entradas del concierto (ejemplo)", person = "Pablo", amountCents = 4500, direction = DebtDirection.I_OWE, date = t.minusDays(10), isDemo = true))
            records.save(LifeRecord(kind = RecordKind.DEBT, title = "Taxi (ejemplo)", person = "Marta", amountCents = 800, direction = DebtDirection.I_OWE, date = t.minusDays(1), isDemo = true))
        }
        // 0.9.19: un reparto entre varios con sus gastos.
        if (records.byModule(ModuleIds.DEBTS).none { it.isDemo && it.kind == RecordKind.SPLIT_GROUP }) {
            val g = records.save(LifeRecord(kind = RecordKind.SPLIT_GROUP, title = "Casa rural (ejemplo)", tags = listOf("Yo", "Marta", "Pablo", "Lucía"), date = t.minusDays(6), isDemo = true))
            records.save(LifeRecord(kind = RecordKind.SPLIT_EXPENSE, parentId = g, title = "Alojamiento", person = "Yo", amountCents = 36000, date = t.minusDays(6), isDemo = true))
            records.save(LifeRecord(kind = RecordKind.SPLIT_EXPENSE, parentId = g, title = "Compra del súper", person = "Marta", amountCents = 8450, date = t.minusDays(5), isDemo = true))
            records.save(LifeRecord(kind = RecordKind.SPLIT_EXPENSE, parentId = g, title = "Gasolina", person = "Pablo", amountCents = 6000, tags = listOf("Yo", "Pablo"), date = t.minusDays(5), isDemo = true))
            records.save(LifeRecord(kind = RecordKind.SPLIT_EXPENSE, parentId = g, title = "Cena en el pueblo", person = "Lucía", amountCents = 5400, tags = listOf("Marta", "Lucía", "Yo"), date = t.minusDays(4), isDemo = true))
        }
        if (records.byModule(ModuleIds.TRIPS).none { it.isDemo }) {
            val trip = records.save(LifeRecord(kind = RecordKind.TRIP, title = "Lisboa (ejemplo)", date = t.plusDays(30), endDate = t.plusDays(33), amountCents = 60000,
                note = "Hotel: localizador ficticio ABC123 · Vuelo de ida a las 8:15", isDemo = true))
            listOf("Pasaporte", "Cargador", "Adaptador", "Chubasquero").forEachIndexed { i, s ->
                val id = records.save(LifeRecord(kind = RecordKind.PACK_ITEM, parentId = trip, title = s, isDemo = true))
                if (i < 2) records.setDone(id, true)
            }
            // 0.9.19: itinerario por días.
            records.save(LifeRecord(kind = RecordKind.ITINERARY, parentId = trip, title = "Vuelo de ida", date = t.plusDays(30), unit = "08:15", place = "Aeropuerto", isDemo = true))
            records.save(LifeRecord(kind = RecordKind.ITINERARY, parentId = trip, title = "Paseo por Alfama", date = t.plusDays(30), unit = "17:00", place = "Alfama", isDemo = true))
            records.save(LifeRecord(kind = RecordKind.ITINERARY, parentId = trip, title = "Tranvía 28 y miradores", date = t.plusDays(31), unit = "10:00", isDemo = true))
        }
        // 0.9.19: despensa y lista de deseos. Sin avisos (notify = false).
        if (records.byModule(ModuleIds.PANTRY).none { it.isDemo }) {
            records.save(LifeRecord(kind = RecordKind.PANTRY, title = "Yogures naturales (ejemplo)", status = PantrySpot.FRIDGE.name, progress = 2, unit = "uds.", date = t.minusDays(1), isDemo = true))
            records.save(LifeRecord(kind = RecordKind.PANTRY, title = "Leche (ejemplo)", status = PantrySpot.FRIDGE.name, progress = 1, unit = "l", date = t.plusDays(2), isDemo = true))
            records.save(LifeRecord(kind = RecordKind.PANTRY, title = "Pan de molde (ejemplo)", status = PantrySpot.PANTRY.name, progress = 1, unit = "paquete", date = t.plusDays(5), isDemo = true))
            records.save(LifeRecord(kind = RecordKind.PANTRY, title = "Guisantes (ejemplo)", status = PantrySpot.FREEZER.name, progress = 500, unit = "g", date = t.plusDays(120), isDemo = true))
            records.save(LifeRecord(kind = RecordKind.PANTRY, title = "Arroz (ejemplo)", status = PantrySpot.PANTRY.name, progress = 2, unit = "kg", isDemo = true))
            val gone = records.save(LifeRecord(kind = RecordKind.PANTRY, title = "Fresas (ejemplo)", status = PantrySpot.FRIDGE.name, progress = 1, unit = "bandeja", date = t.minusDays(3), isDemo = true))
            records.finishPantry(gone, PantryEnd.WASTED, t.minusDays(2))
        }
        if (records.byModule(ModuleIds.WISHLIST).none { it.isDemo }) {
            val a = records.save(LifeRecord(kind = RecordKind.WISH, title = "Auriculares inalámbricos (ejemplo)", note = "Tienda de electrónica del centro", amountCents = 9999, target = 7000, isDemo = true))
            records.updatePrice(a, 8999)
            records.save(LifeRecord(kind = RecordKind.WISH, title = "Cafetera (ejemplo)", note = "Tienda online", amountCents = 4500, target = 5000, isDemo = true))
            records.save(LifeRecord(kind = RecordKind.WISH, title = "Botas de montaña (ejemplo)", amountCents = 12000, target = 9000, isDemo = true))
        }
        // 0.9.20: recetas y menú de esta semana (algunos ingredientes coinciden con la despensa de ejemplo).
        if (records.byModule(ModuleIds.RECIPES).none { it.isDemo && it.kind == RecordKind.RECIPE }) {
            val rice = records.save(LifeRecord(kind = RecordKind.RECIPE, title = "Arroz con leche (ejemplo)", progress = 4, target = 50,
                place = "150 g de arroz\n1 l de leche\n120 g de azúcar\n1 rama de canela\nPiel de limón",
                note = "1. Cuece el arroz en la leche con la canela y la piel de limón a fuego suave.\n2. Remueve a menudo durante 40 minutos.\n3. Añade el azúcar, deja 5 minutos más y sirve frío.",
                tags = listOf("postre", "dulce"), isDemo = true))
            val omelette = records.save(LifeRecord(kind = RecordKind.RECIPE, title = "Tortilla de patatas (ejemplo)", progress = 4, target = 40,
                place = "6 huevos\n4 patatas\n1 cebolla\nAceite de oliva\nSal",
                note = "1. Pela y corta las patatas y la cebolla.\n2. Fríelas a fuego medio hasta que estén tiernas.\n3. Mézclalas con los huevos batidos y cuaja la tortilla por los dos lados.",
                tags = listOf("cena", "clásico"), isDemo = true))
            val peas = records.save(LifeRecord(kind = RecordKind.RECIPE, title = "Guisantes con jamón (ejemplo)", progress = 2, target = 20,
                place = "500 g de guisantes\n100 g de jamón en taquitos\n1 cebolla\nAceite de oliva",
                note = "1. Sofríe la cebolla picada.\n2. Añade el jamón y después los guisantes.\n3. Rehoga 10 minutos.", tags = listOf("rápido"), isDemo = true))
            val week = com.allthis.core.organize.WeekPlan.days(t)
            records.setMeal(week[0], com.allthis.core.organize.MealSlot.LUNCH, omelette, "", isDemo = true)
            records.setMeal(week[1], com.allthis.core.organize.MealSlot.DINNER, peas, "", isDemo = true)
            records.setMeal(week[2], com.allthis.core.organize.MealSlot.LUNCH, null, "Comer fuera (ejemplo)", isDemo = true)
            records.setMeal(week[3], com.allthis.core.organize.MealSlot.DINNER, rice, "", isDemo = true)
        }
        // 0.9.20: suministros con lecturas (precios ficticios escritos a mano; no se consulta ninguna web).
        if (records.byModule(ModuleIds.SUPPLIES).none { it.isDemo }) {
            val power = records.save(LifeRecord(kind = RecordKind.SUPPLY, title = "Luz de casa (ejemplo)", person = "Compañía eléctrica", status = com.allthis.core.organize.SupplyType.POWER.name,
                target = 153_200, amountCents = 950, isDemo = true))
            listOf(90L to 10_250_000L, 60L to 10_530_000L, 30L to 10_790_000L, 0L to 11_082_500L).forEach { (d, v) ->
                records.save(LifeRecord(kind = RecordKind.SUPPLY_READING, parentId = power, title = "Lectura", date = t.minusDays(d), progress = v, isDemo = true))
            }
            val water = records.save(LifeRecord(kind = RecordKind.SUPPLY, title = "Agua (ejemplo)", person = "Aguas municipales", status = com.allthis.core.organize.SupplyType.WATER.name,
                target = 1_650_000, amountCents = 400, isDemo = true))
            listOf(61L to 412_350L, 1L to 430_120L).forEach { (d, v) ->
                records.save(LifeRecord(kind = RecordKind.SUPPLY_READING, parentId = water, title = "Lectura", date = t.minusDays(d), progress = v, isDemo = true))
            }
        }
        // 0.9.20: fichajes de los últimos 14 días laborables (8:00–16:30 con media hora de pausa). Nunca pisan los del usuario.
        if (records.byModule(ModuleIds.CLOCK).none { it.isDemo }) {
            (1L..14L).map { t.minusDays(it) }.filter { it.dayOfWeek.value <= 5 }.forEach { d ->
                val end = if (d.dayOfWeek == java.time.DayOfWeek.FRIDAY) 15 * 60 else 16 * 60 + 30
                val shift = com.allthis.core.organize.WorkClock.resolve(d, 8 * 60, end, listOf(11 * 60 to 11 * 60 + 30))
                runCatching { records.saveShift(0, shift, if (d.dayOfWeek == java.time.DayOfWeek.WEDNESDAY) "Reunión con el equipo (ejemplo)" else "", isDemo = true) }
            }
        }
        seedGarage(t)
        if (records.byModule(ModuleIds.JOURNAL).none { it.isDemo }) {
            records.save(LifeRecord(kind = RecordKind.JOURNAL, title = "Paseo por la playa", note = "Hizo un día estupendo y comimos al sol (ejemplo).", date = t, tags = listOf("familia"), isDemo = true))
            records.save(LifeRecord(kind = RecordKind.JOURNAL, title = "Primer día en el trabajo nuevo", note = "Nervios, pero buen equipo (ejemplo).", date = t.minusYears(1), isDemo = true))
            records.save(LifeRecord(kind = RecordKind.JOURNAL, title = "Excursión a la montaña", note = "Subimos hasta el refugio (ejemplo).", date = t.minusDays(9), isDemo = true))
        }
        if (records.byModule(ModuleIds.GOALS).none { it.isDemo }) {
            val h = records.save(LifeRecord(kind = RecordKind.HABIT, title = "Leer 20 minutos (ejemplo)", isDemo = true))
            (1..4).forEach { records.toggleDay(h, t.minusDays(it.toLong())) }
            records.save(LifeRecord(kind = RecordKind.HABIT, title = "Beber agua (ejemplo)", isDemo = true))
            val g = records.save(LifeRecord(kind = RecordKind.GOAL, title = "Ahorrar para la bici (ejemplo)", target = 600, unit = "€", progress = 0, isDemo = true))
            records.addProgress(g, 240)
        }
        if (cycle.days().none { it.isDemo }) {
            // Tres ciclos ficticios de 29–30 días.
            listOf(t.minusDays(75), t.minusDays(46), t.minusDays(16)).forEach { start ->
                (0 until 5).forEach { i ->
                    val f = when (i) { 0 -> CycleFlow.MEDIUM; 1 -> CycleFlow.HEAVY; 4 -> CycleFlow.LIGHT; else -> CycleFlow.MEDIUM }
                    // Nunca se pisa un día que ya haya anotado el usuario.
                    if (cycle.day(start.plusDays(i.toLong())) == null) cycle.save(CycleDay(start.plusDays(i.toLong()), f, if (i == 0) setOf(CycleSymptom.CRAMPS) else emptySet(), isDemo = true))
                }
            }
            if (cycle.day(t.minusDays(3)) == null) cycle.save(CycleDay(t.minusDays(3), sex = true, isDemo = true))
        }
    }

    /**
     * 0.9.21: aparcamiento y trayectos de ejemplo. Coordenadas y dirección ficticias; el parquímetro de ejemplo no crea aviso.
     * Nunca toca los aparcamientos ni los trayectos del usuario.
     */
    private suspend fun seedGarage(t: LocalDate) {
        val zone = ZoneId.systemDefault()
        val now = clock.now()
        fun at(d: LocalDate, h: Int, m: Int) = java.time.LocalDateTime.of(d, java.time.LocalTime.of(h, m))
        if (records.byModule(ModuleIds.PARKING).none { it.isDemo }) {
            val base = com.allthis.core.mobility.LatLon(43.2610, -2.9390)
            listOf(3L to "Garaje del trabajo, planta −1 (ejemplo)", 1L to "").forEach { (days, note) ->
                val ms = at(t.minusDays(days), 18, 10).atZone(zone).toInstant().toEpochMilli()
                val id = records.save(com.allthis.core.data.model.Parking(at = ms, position = com.allthis.core.mobility.LatLon(base.lat + days * 0.004, base.lon - days * 0.003),
                    accuracyMeters = 12, address = "Calle de los Ejemplos ${days * 7} (ejemplo)", note = note,
                    source = com.allthis.core.data.model.ParkingSource.BLUETOOTH, isDemo = true).toRecord())
                records.setDone(id, true, t.minusDays(days - 1))
            }
            records.save(com.allthis.core.data.model.Parking(at = now - 35 * 60_000L, position = base, accuracyMeters = 9,
                address = "Plaza del Ejemplo 4 (ejemplo)", note = "Planta −2, plaza 47 (ejemplo)", meterEndsAt = now + 50 * 60_000L,
                source = com.allthis.core.data.model.ParkingSource.BLUETOOTH, isDemo = true).toRecord())
            // El aviso del parquímetro de los ejemplos no se programa (RecordRepository.sync ignora isDemo).
        }
        if (records.byModule(ModuleIds.DRIVES).none { it.isDemo }) {
            val work = com.allthis.core.organize.DrivePurpose.WORK
            val personal = com.allthis.core.organize.DrivePurpose.PERSONAL
            val samples = listOf(
                com.allthis.core.organize.Drive(at(t.minusDays(1), 8, 5), at(t.minusDays(1), 8, 41), work, 24_300, com.allthis.core.organize.DistanceSource.ODOMETER,
                    "Coche (ejemplo)", odoStartMeters = 48_210_000, odoEndMeters = 48_234_300, note = "Visita a un cliente (ejemplo)"),
                com.allthis.core.organize.Drive(at(t.minusDays(1), 17, 30), at(t.minusDays(1), 18, 9), work, 23_900, com.allthis.core.organize.DistanceSource.ODOMETER,
                    "Coche (ejemplo)", odoStartMeters = 48_234_300, odoEndMeters = 48_258_200),
                com.allthis.core.organize.Drive(at(t.minusDays(2), 11, 0), at(t.minusDays(2), 11, 52), personal, 31_800, com.allthis.core.organize.DistanceSource.STRAIGHT_LINE,
                    "Coche (ejemplo)", auto = true, note = "Compra semanal (ejemplo)"),
                com.allthis.core.organize.Drive(at(t.minusDays(4), 9, 15), at(t.minusDays(4), 10, 40), work, 86_000, com.allthis.core.organize.DistanceSource.TYPED, "Coche (ejemplo)"),
                com.allthis.core.organize.Drive(at(t.minusDays(6), 19, 0), at(t.minusDays(6), 19, 25), personal, null, com.allthis.core.organize.DistanceSource.NONE,
                    "Coche (ejemplo)", auto = true),
            )
            samples.forEach { records.save(com.allthis.core.data.model.DriveEntry(0, it, null, isDemo = true).toRecord()) }
            if (records.byModule(ModuleIds.DRIVES).none { it.kind == RecordKind.DRIVE_SETTINGS }) {
                records.save(LifeRecord(kind = RecordKind.DRIVE_SETTINGS, title = "Coste por km", target = 260, isDemo = true))
            }
        }
    }

    suspend fun removeDemo() {
        records.removeDemo()
        cycle.removeDemo()
    }
}
