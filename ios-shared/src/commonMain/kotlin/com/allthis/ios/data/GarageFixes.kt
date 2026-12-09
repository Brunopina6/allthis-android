package com.allthis.ios.data

import kotlin.math.roundToLong

/*
 * Mejoras del garaje del 9-dic-2026 (docs/IOS_GARAGE_REVIEW.md): lectura de números como la escribe la gente, precio por
 * litro (o kWh) de los repostajes como `VehicleLog.unitPriceMilli` de Android y edición de un mantenimiento sin perder su
 * historial. Lógica pura, probada en escritorio (MejorasGarajeTest).
 */

/**
 * Números de la ficha, los repostajes y los mantenimientos. Antes se quitaban todos los puntos, así que «6.5» L/100 km se
 * guardaba como 65 y «45.32» L como 4.532; y se aceptaban negativos. Ahora un punto con tres cifras detrás es de miles
 * («12.345» km), cualquier otro punto o la coma son decimales, y lo negativo no vale (como `num` de Android).
 */
object GarageNum {
    fun parse(text: String): Double? = DriveKm.parseMeters(text)?.let { it / 1000.0 }

    /** Para volver a enseñar un número guardado: «6,5», «45000». */
    fun text(d: Double?): String = d?.let { if (it % 1.0 == 0.0) it.toLong().toString() else Calc.show(it, 3) }.orEmpty()
}

/**
 * Precio por litro o por kWh de un repostaje, como el campo «Precio (€/L)» de Android: si no se escribe el importe, sale de
 * cantidad × precio. Se guarda en milésimas de euro en `Rec.extra["priceMilli"]` (también el de la copia de Android).
 */
object RefuelPrice {
    internal const val KEY = "priceMilli"

    fun of(r: Rec): Long? = r.extra[KEY]?.toLongOrNull()?.takeIf { it > 0 }

    /** Importe en céntimos de [qty] unidades a [priceMilli] milésimas de euro cada una (null si falta algo o no es positivo). */
    fun amountCents(qty: Double?, priceMilli: Long?): Long? =
        if (qty == null || priceMilli == null || qty <= 0 || priceMilli <= 0) null else (qty * priceMilli / 10.0).roundToLong()

    /** «1,559» → 1559 (entre 0 y 10 € por unidad, como la calculadora). */
    fun parse(text: String): Long? = CarMath.parsePriceMilli(text)

    /** Para el campo: 1559 → «1,559». */
    fun input(milli: Long?): String = milli?.let { "${it / 1000},${(it % 1000).toString().padStart(3, '0')}" }.orEmpty()

    /** Precio por unidad para la lista: el apuntado o, si no, importe ÷ cantidad. «1,559 €/L». */
    fun text(r: Rec, unit: String): String? {
        val milli = of(r) ?: r.amountCents?.let { c -> r.number?.takeIf { it > 0 }?.let { (c * 10 / it).roundToLong() } } ?: return null
        return "${input(milli)} €/$unit"
    }
}

/**
 * Cambiar cada cuánto toca un mantenimiento, cuándo se hizo por última vez o su nombre sin borrarlo (antes había que borrarlo
 * y crearlo de nuevo, y se perdía el historial de veces hechas). El historial no se toca.
 */
fun Store.editMaintenance(id: String, type: String, lastDate: String?, lastKm: Double?, everyMonths: Int?, everyKm: Double?): Boolean {
    val m = data.value.maintenance.firstOrNull { it.id == id } ?: return false
    if ((everyMonths ?: 0) <= 0 && (everyKm ?: 0.0) <= 0.0) return false
    saveMaintenance(m.copy(type = type.trim().ifBlank { m.type }, lastDate = lastDate, lastKm = lastKm?.takeIf { it >= 0 },
        everyMonths = everyMonths?.takeIf { it > 0 }, everyKm = everyKm?.takeIf { it > 0 }))
    return true
}

/**
 * Deshace «Ya he recogido el coche» pulsado sin querer: vuelve a dejar el aparcamiento [before] como estaba (con su
 * parquímetro y su aviso). Solo si sigue existiendo y está recogido; si se borró, no se recrea.
 */
fun Store.undoPickUpParking(before: Rec): Boolean {
    val now = data.value.records.firstOrNull { it.id == before.id && it.kind == "parking" } ?: return false
    if (!now.done || before.done) return false
    saveRec(now.copy(done = false, doneAt = before.doneAt, extra = before.extra + now.extra.filterKeys { it !in before.extra && it != ParkingMeter.KEY_END && it != ParkingMeter.KEY_WARN }))
    return true
}

/** Repostajes traídos de Android antes del 9-dic: se les añade el precio por litro que entonces no se guardaba (sin tocar lo demás). */
internal object RefuelImportFix {
    fun repair(mine: List<Rec>, theirs: List<Rec>): List<Rec> {
        val byId = theirs.filter { it.kind == "refuel" && it.id.startsWith("a-vehicle_logs-") && RefuelPrice.of(it) != null }.associateBy { it.id }
        if (byId.isEmpty()) return mine
        return mine.map { m ->
            val t = byId[m.id]?.takeIf { m.kind == "refuel" && RefuelPrice.of(m) == null } ?: return@map m
            m.copy(extra = m.extra + (RefuelPrice.KEY to t.extra.getValue(RefuelPrice.KEY)))
        }
    }
}

/**
 * Campos de un mantenimiento (añadir o editar) antes de guardarlo (9-dic, segunda ronda). Antes, un texto que no se podía leer
 * en «Km la última vez» o «Cada (meses)» se guardaba como vacío y se perdía el dato sin avisar; ahora no se deja guardar hasta
 * corregirlo. Vacío sí vale (es «sin dato»).
 */
object MaintInput {
    /** Km escritos: vacío (sin dato) o un número válido. */
    fun kmOk(text: String): Boolean = text.isBlank() || GarageNum.parse(text) != null

    /** Meses escritos: vacío o un entero positivo («12»; «12 meses» o «0» no valen). */
    fun monthsOk(text: String): Boolean = text.isBlank() || (text.trim().toIntOrNull() ?: 0) > 0

    /** Null si se puede guardar; si no, qué hay que corregir. */
    fun problem(lastKm: String, months: String, everyKm: String): String? = when {
        !kmOk(lastKm) -> "Revisa «Km la última vez»: escribe solo el número (p. ej. 45000)."
        !monthsOk(months) -> "Revisa «Cada (meses)»: escribe solo el número de meses (p. ej. 12)."
        everyKm.isNotBlank() && (GarageNum.parse(everyKm) ?: 0.0) <= 0.0 -> "Revisa «Cada (km)»: escribe solo el número (p. ej. 15000)."
        months.isBlank() && everyKm.isBlank() -> "Pon cada cuántos meses o cada cuántos km."
        else -> null
    }
}
