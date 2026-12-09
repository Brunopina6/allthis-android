package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlin.math.ceil
import kotlin.math.roundToLong

/*
 * Mantenimiento por km con fecha prevista (9-dic, funciones nuevas del garaje; docs/IOS_GARAGE_REVIEW.md).
 * iOS no puede despertar la app cuando cambian los km (Android avisa al actualizar el cuentakilómetros), así que se calcula
 * el ritmo de km al mes con las lecturas que ya hay (repostajes, trayectos con cuentakilómetros, gastos y mantenimientos con
 * km) y el mantenimiento por km se convierte en una fecha. Esa fecha entra en [GarageCalc.dueDates] y se avisa con las
 * mismas etapas que la ITV. Lógica pura, probada en escritorio (FuncionesGarajeTest).
 */
object KmPace {
    /** Solo se miran las lecturas del último año. */
    internal const val WINDOW_DAYS = 365
    /** Entre la primera y la última lectura tiene que haber al menos 2 meses: con menos, el ritmo no es fiable. */
    internal const val MIN_SPAN_DAYS = 60
    /** Si la última lectura tiene más de 3 meses, el ritmo puede haber cambiado: no se calcula. */
    internal const val MAX_AGE_DAYS = 90
    /** Un salto de más de 1.000 km al día es un error al escribir el cuentakilómetros: esa lectura no cuenta. */
    internal const val MAX_KM_PER_DAY = 1_000.0
    /** Más allá de 5 años la previsión no tiene sentido. */
    private const val MAX_DAYS_AHEAD = 5 * 365

    data class Reading(val date: LocalDate, val km: Double)

    /** Ritmo de un vehículo: km al día entre [fromDate] y [lastDate], con la última lectura [lastKm]. */
    data class Pace(val kmPerDay: Double, val fromDate: LocalDate, val lastDate: LocalDate, val lastKm: Double) {
        /** Km al mes (30,44 días), redondeados a decenas: «1.150». */
        val kmPerMonth: Long get() = (kmPerDay * 30.44 / 10).roundToLong() * 10
    }

    /** ¿Este trayecto es de este vehículo? (por id; los escritos a mano, por el nombre del campo «Vehículo»). */
    private fun driveOf(r: Rec, v: Rec): Boolean =
        r.extra["vehicle"]?.let { it == v.id } ?: (r.person.isNotBlank() && r.person.trim().equals(v.title.trim(), ignoreCase = true))

    /** Lecturas del cuentakilómetros con su día: repostajes, trayectos (inicio y fin), gastos del vehículo y mantenimientos hechos. */
    fun readings(v: Rec, records: List<Rec>, maintenance: List<Maintenance> = emptyList()): List<Reading> {
        val out = mutableListOf<Reading>()
        GarageCalc.refuels(records, v).forEach { r -> val d = Days.parse(r.date); val k = r.target; if (d != null && k != null && k > 0) out += Reading(d, k) }
        records.filter { it.kind == "drive" && driveOf(it, v) }.forEach { r ->
            val d = Days.parse(r.date) ?: return@forEach
            listOf(DriveKm.KEY_ODO_START, DriveKm.KEY_ODO_END).mapNotNull { r.extra[it]?.let(DriveKm::parseMeters) }.forEach { m -> if (m > 0) out += Reading(d, m / 1000.0) }
        }
        v.entries.forEach { e -> val d = Days.parse(e.date); val k = e.number; if (d != null && k != null && k > 0) out += Reading(d, k) }
        maintenance.filter { it.vehicleId == v.id }.flatMap { it.history }.forEach { e -> val d = Days.parse(e.date); val k = e.number; if (d != null && k != null && k > 0) out += Reading(d, k) }
        return out.sortedWith(compareBy({ it.date }, { it.km }))
    }

    /** ¿[r] puede ir detrás de [prev]? No baja y no sube más de [MAX_KM_PER_DAY] al día. */
    private fun follows(prev: Reading, r: Reading): Boolean =
        r.km >= prev.km && (r.km - prev.km) / prev.date.daysUntil(r.date).coerceAtLeast(1) <= MAX_KM_PER_DAY

    /**
     * Ritmo con las lecturas del último año. Se quitan los saltos imposibles (más de [MAX_KM_PER_DAY] al día: una cifra de más)
     * y las lecturas que bajan. Una lectura que baja solo cuenta como cambio de cuadro si la CONFIRMA la siguiente (que sigue
     * desde la baja y no desde las de antes): una sola lectura baja es una cifra de menos y no estropea el ritmo (revisión 9-dic;
     * antes cualquier bajada empezaba a contar de nuevo y la siguiente lectura buena disparaba el ritmo).
     * Null con pocos datos (menos de [MIN_SPAN_DAYS] entre lecturas) o viejos (última lectura de hace más de [MAX_AGE_DAYS]).
     */
    fun pace(readings: List<Reading>, today: LocalDate): Pace? {
        val from = today.plus(-WINDOW_DAYS, DateTimeUnit.DAY)
        val kept = mutableListOf<Reading>()
        // Lecturas que han bajado, a la espera de que otra las confirme como cuadro nuevo.
        val low = mutableListOf<Reading>()
        for (r in readings.filter { it.date in from..today }.sortedWith(compareBy({ it.date }, { it.km }))) {
            val prev = kept.lastOrNull()
            when {
                prev == null -> kept += r
                follows(prev, r) -> kept += r
                r.km >= prev.km -> Unit // salto imposible: una cifra de más
                // Baja, pero sigue bien a la anterior a la última: la que sobraba era la última (una cifra de más que pasó el filtro).
                kept.size >= 2 && follows(kept[kept.size - 2], r) -> { kept.removeAt(kept.size - 1); kept += r }
                low.isNotEmpty() && follows(low.last(), r) -> { kept.clear(); kept += low; kept += r; low.clear() } // cuadro cambiado
                else -> { low.clear(); low += r } // baja sola: no cuenta mientras no se confirme
            }
        }
        val first = kept.firstOrNull() ?: return null
        val last = kept.last()
        val span = first.date.daysUntil(last.date)
        if (span < MIN_SPAN_DAYS || last.date.daysUntil(today) > MAX_AGE_DAYS || last.km <= first.km) return null
        return Pace((last.km - first.km) / span, first.date, last.date, last.km)
    }

    fun of(v: Rec, records: List<Rec>, maintenance: List<Maintenance>, today: LocalDate): Pace? = pace(readings(v, records, maintenance), today)

    /** Día previsto para llegar a los km del próximo [m] a este ritmo (null si no va por km, ya se pasó o queda demasiado lejos). */
    fun projectedDate(m: Maintenance, pace: Pace, today: LocalDate): LocalDate? {
        val next = GarageCalc.nextKm(m) ?: return null
        val left = next - pace.lastKm
        if (left <= 0 || pace.kmPerDay <= 0) return null
        val days = ceil(left / pace.kmPerDay).toLong()
        if (days > MAX_DAYS_AHEAD) return null
        // Si por el ritmo ya habría llegado (la última lectura es de hace semanas), se deja ese día, ya pasado, como una ITV
        // vencida: no se avisa más. Antes se devolvía «hoy» y el aviso «es hoy» se programaba de nuevo cada día (revisión 9-dic).
        return pace.lastDate.plus(days.toInt(), DateTimeUnit.DAY)
    }

    /**
     * «Al ritmo actual (1.150 km/mes) llegarás a los 60.000 km de Aceite hacia el 20 feb 2027». Si ese día ya pasó: «… ya
     * habrás pasado los 60.000 km de Aceite (hacia el 21 oct 2026): mira el cuentakilómetros».
     */
    fun text(m: Maintenance, pace: Pace, today: LocalDate): String? {
        val day = projectedDate(m, pace, today) ?: return null
        val next = GarageCalc.nextKm(m) ?: return null
        val rate = "Al ritmo actual (${GarageCalc.fmtKm(pace.kmPerMonth.toDouble())} km/mes)"
        return if (day < today) "$rate ya habrás pasado los ${GarageCalc.fmtKm(next)} km de ${GarageMore.maintLabel(m.type)} " +
            "(hacia el ${Format.date(day.toString())}): mira el cuentakilómetros."
        else "$rate llegarás a los ${GarageCalc.fmtKm(next)} km de ${GarageMore.maintLabel(m.type)} hacia el ${Format.date(day.toString())}."
    }

    /**
     * Lo que se dice del aviso detrás de [text]: solo «Te aviso con las etapas de la ITV» si de verdad se va a programar (vehículo
     * sin archivar, avisos activados en Ajustes y alguna etapa marcada; como [GarageCalc.reminders] y [ReminderPlan]). Vacío si
     * la fecha prevista ya pasó (no hay nada que avisar).
     */
    fun reminderNote(d: AppData, v: Rec, m: Maintenance, pace: Pace, today: LocalDate): String {
        val (day, byKm) = due(m, pace, today) ?: return ""
        if (!byKm) return " Antes toca por fecha."
        if (day < today.toString()) return ""
        return when {
            v.done || GarageMore.archived(v) -> " Está archivado: no te aviso."
            !d.remindersOn -> " No te aviso: los avisos están apagados en Ajustes."
            d.garageStages.none { it >= 0 } -> " No te aviso: no hay ninguna etapa de aviso marcada en Mi garaje."
            else -> " Te aviso con las etapas de la ITV."
        }
    }

    /** Fecha que manda del mantenimiento: la de los meses o la prevista por km, la más cercana. (día, ¿por km?). */
    fun due(m: Maintenance, pace: Pace?, today: LocalDate?): Pair<String, Boolean>? {
        val byDate = GarageCalc.nextDate(m)
        val byKm = if (pace != null && today != null) projectedDate(m, pace, today)?.toString() else null
        return when {
            byKm != null && (byDate == null || byKm < byDate) -> byKm to true
            byDate != null -> byDate to false
            else -> null
        }
    }
}
