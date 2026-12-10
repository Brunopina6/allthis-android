package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable

/**
 * Mantenimiento de un vehículo: toca cada [everyMonths] meses y/o cada [everyKm] km desde la última vez.
 * [history]: veces hechas (fecha, coste en [RecEntry.cents], km en [RecEntry.number]).
 */
@Serializable
data class Maintenance(
    val id: String,
    val vehicleId: String,
    val type: String,
    val lastDate: String? = null,
    val lastKm: Double? = null,
    val everyMonths: Int? = null,
    val everyKm: Double? = null,
    val note: String = "",
    val history: List<RecEntry> = emptyList(),
    /** «Próximo a los X km» con el que ya se mandó el aviso de los 500 km ([KmDue], 10-dic): no se repite con ese mismo «próximo». */
    val kmAlertFor: Double? = null,
    /** Cuándo se apuntó ese aviso (ms; 0 = nunca). El aviso sale un minuto después. */
    val kmAlertAt: Long = 0,
)

/** Tramo entre dos llenados completos: consumo real. [date]: día del lleno que cierra el tramo. */
data class FuelSpan(val fromKm: Double, val toKm: Double, val litres: Double, val cents: Long, val date: String? = null) {
    val km: Double get() = toKm - fromKm
    /** Litros a los 100 km (×10, entero, para no arrastrar decimales binarios: 65 = 6,5). */
    val per100x10: Long get() = if (km > 0) kotlin.math.round(litres * 1000 / km).toLong() else 0
}

data class FuelStats(val spans: List<FuelSpan>, val totalCents: Long, val totalLitres: Double) {
    val km: Double get() = spans.sumOf { it.km }
    /** Consumo medio en L/100 km ×10 (null si aún no hay dos llenados completos). */
    val per100x10: Long? get() = if (km > 0) kotlin.math.round(spans.sumOf { it.litres } * 1000 / km).toLong() else null
    /** Céntimos de combustible por km (×100 para tener décimas de céntimo: 1234 = 12,34 cént/km). */
    val centsPerKmX100: Long? get() = if (km > 0) kotlin.math.round(spans.sumOf { it.cents } * 100 / km).toLong() else null
}

data class DueItem(val vehicleId: String, val what: String, val date: String?, val key: String = what)

object GarageCalc {
    val fuels = listOf("Gasolina", "Diésel", "Híbrido", "Híbrido enchufable", "Eléctrico", "GLP", "Otro")
    val maintenanceTypes = listOf("Aceite", "Filtros", "Filtro de aire", "Filtro de habitáculo", "Distribución", "Neumáticos", "Frenos", "Líquido de frenos",
        "Anticongelante", "Batería", "Escobillas", "Revisión", "Otro")
    /** Intervalos orientativos que se proponen (la persona los cambia). Los añadidos el 8-dic, con los de Android. */
    val suggested = mapOf("Aceite" to (12 to 15_000.0), "Filtros" to (12 to 15_000.0), "Distribución" to (60 to 100_000.0), "Neumáticos" to (48 to 40_000.0),
        "Frenos" to (24 to 30_000.0), "Batería" to (48 to null), "Revisión" to (12 to null),
        "Filtro de aire" to (24 to 30_000.0), "Filtro de habitáculo" to (12 to 15_000.0), "Líquido de frenos" to (24 to null),
        "Anticongelante" to (48 to null), "Escobillas" to (12 to null))

    /** ¿Este repostaje es de este vehículo? (por id; los antiguos, por nombre). */
    fun isOf(refuel: Rec, vehicle: Rec): Boolean =
        refuel.extra["vehicle"]?.let { it == vehicle.id } ?: (refuel.person.isNotBlank() && refuel.person == vehicle.title || refuel.title == vehicle.title)

    fun refuels(records: List<Rec>, vehicle: Rec): List<Rec> = records.filter { it.kind == "refuel" && isOf(it, vehicle) }

    private fun full(r: Rec) = r.extra["full"] != "0"

    /**
     * Consumo entre llenados completos: desde un lleno, se suman los litros de todos los repostajes hasta el siguiente lleno
     * (incluido) y se dividen por los km recorridos. Los repostajes sin kilómetros no cuentan.
     */
    fun fuel(refuels: List<Rec>): FuelStats {
        val withKm = refuels.filter { it.target != null && it.number != null }.sortedWith(compareBy({ it.target }, { it.date }))
        val spans = mutableListOf<FuelSpan>()
        var from: Rec? = null
        var litres = 0.0; var cents = 0L
        for (r in withKm) {
            if (from == null) { if (full(r)) from = r; continue }
            litres += r.number!!; cents += r.amountCents ?: 0
            if (full(r)) {
                if (r.target!! > from.target!!) spans += FuelSpan(from.target!!, r.target!!, litres, cents, r.date)
                from = r; litres = 0.0; cents = 0
            }
        }
        return FuelStats(spans, refuels.sumOf { it.amountCents ?: 0 }, refuels.sumOf { it.number ?: 0.0 })
    }

    /** Gráfica de consumo: un punto por tramo entre llenos (día del lleno final y L/100 km ×10). */
    fun consumptionPoints(refuels: List<Rec>): List<Pair<String, Long>> = fuel(refuels).spans.map { (it.date ?: "") to it.per100x10 }

    /** Gráfica de gasto: céntimos de combustible de cada uno de los [months] meses que acaban en el de [last] («AAAA-MM» → céntimos). */
    fun monthlySpend(refuels: List<Rec>, last: LocalDate, months: Int = 12): List<Pair<String, Long>> {
        val first = LocalDate(last.year, last.month, 1)
        return (months - 1 downTo 0).map { back ->
            val key = first.plus(-back, DateTimeUnit.MONTH).toString().take(7)
            key to refuels.filter { it.date?.startsWith("$key-") == true }.sumOf { it.amountCents ?: 0 }
        }
    }

    fun nextDate(m: Maintenance): String? = m.everyMonths?.let { n -> Days.parse(m.lastDate)?.plus(n, DateTimeUnit.MONTH)?.toString() }
    fun nextKm(m: Maintenance): Double? = m.everyKm?.let { k -> m.lastKm?.plus(k) }

    /** Estado: rojo si toca ya (por fecha o por km), ámbar si falta ≤30 días o ≤1.000 km. */
    fun badge(m: Maintenance, vehicleKm: Double?, today: LocalDate): Badge? {
        val days = Days.until(nextDate(m), today)
        val kmLeft = nextKm(m)?.let { n -> vehicleKm?.let { n - it } }
        if (days == null && kmLeft == null) return if (m.lastDate == null && m.lastKm == null) Badge("Sin fecha ni km", Tone.INFO) else null
        val late = (days != null && days < 0) || (kmLeft != null && kmLeft <= 0)
        val soon = (days != null && days <= 30) || (kmLeft != null && kmLeft <= 1000)
        val parts = listOfNotNull(days?.let { Days.inDays(it) }, kmLeft?.let { if (it <= 0) "pasado ${fmtKm(-it)} km" else "faltan ${fmtKm(it)} km" })
        return Badge(parts.joinToString(" · "), if (late) Tone.BAD else if (soon) Tone.WARN else Tone.GOOD)
    }

    fun fmtKm(k: Double): String = k.toLong().toString().reversed().chunked(3).joinToString(".").reversed()

    /**
     * Fechas a vigilar de un vehículo: ITV, seguro, impuesto y mantenimientos con fecha. Con [records] y [today] (9-dic), los
     * mantenimientos por km también tienen fecha: la prevista al ritmo de km de [KmPace] («(previsto por km)»), si es más
     * cercana que la de los meses. La clave del aviso es la misma en los dos casos (el id del mantenimiento).
     */
    fun dueDates(v: Rec, ms: List<Maintenance>, records: List<Rec> = emptyList(), today: LocalDate? = null): List<DueItem> {
        val mine = ms.filter { it.vehicleId == v.id }
        val pace = if (today != null && mine.any { nextKm(it) != null }) KmPace.of(v, records, ms, today) else null
        return listOfNotNull(
            v.date?.let { DueItem(v.id, "ITV", it) },
            v.endDate?.let { DueItem(v.id, "Seguro", it) },
            v.extra["tax"]?.let { DueItem(v.id, "Impuesto de circulación", it) },
        ) + mine.mapNotNull { m ->
            KmPace.due(m, pace, today)?.let { (day, byKm) -> DueItem(v.id, GarageMore.maintLabel(m.type) + if (byKm) " (previsto por km)" else "", day, m.id) }
        }
    }

    /** Costes de un año: combustible, mantenimiento, seguro e impuesto (los dos últimos, si tienen importe). */
    fun yearCosts(v: Rec, refuels: List<Rec>, ms: List<Maintenance>, year: Int): List<Pair<String, Long>> {
        val y = "$year-"
        val fuel = refuels.filter { it.date?.startsWith(y) == true }.sumOf { it.amountCents ?: 0 }
        val maint = ms.filter { it.vehicleId == v.id }.flatMap { it.history }.filter { it.date.startsWith(y) }.sumOf { it.cents ?: 0 }
        val ins = v.extra["insuranceCents"]?.toLongOrNull() ?: 0
        val tax = v.extra["taxCents"]?.toLongOrNull() ?: 0
        return listOf("Combustible" to fuel, "Mantenimiento" to maint, "Seguro" to ins, "Impuesto" to tax).filter { it.second > 0 }
    }

    /** Avisos por etapas (p. ej. 180, 30, 7 y 0 días antes) de cada fecha a vigilar. */
    fun reminders(d: AppData, hour: Int, today: LocalDate? = null): List<PlannedReminder> {
        val stages = d.garageStages.filter { it >= 0 }.distinct()
        val out = mutableListOf<PlannedReminder>()
        // Los archivados no avisan (como `refreshStages` de Android, que se los salta).
        for (v in d.records.filter { it.kind == "vehicle" && !it.done && !GarageMore.archived(it) }) {
            for (item in dueDates(v, d.maintenance, d.records, today)) {
                val day = Days.parse(item.date) ?: continue
                for (s in stages) {
                    val at = day.plus(-s, DateTimeUnit.DAY)
                    val text = "${item.what} de ${v.title}: " + when (s) { 0 -> "es hoy"; 1 -> "es mañana"; 7 -> "en una semana"; 30 -> "en un mes"; 180 -> "en 6 meses"; else -> "en $s días" }
                    out += PlannedReminder("${ReminderPlan.PREFIX}garage.${v.id}.${Norm.text(item.key).replace(" ", "-")}.$s", "Garaje", text,
                        kotlinx.datetime.LocalDateTime(at, kotlinx.datetime.LocalTime(hour.coerceIn(0, 23), 0)))
                }
            }
        }
        return out
    }
}
