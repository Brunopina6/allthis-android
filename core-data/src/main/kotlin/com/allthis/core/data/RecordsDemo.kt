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

    suspend fun removeDemo() {
        records.removeDemo()
        cycle.removeDemo()
    }
}
