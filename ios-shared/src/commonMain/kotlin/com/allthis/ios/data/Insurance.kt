package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

/**
 * Seguros (9-dic): una ficha por póliza (hogar, salud, vida, decesos, móvil, mascota…) con compañía, número, vencimiento, prima de
 * cada año, forma de pago y teléfono de asistencia. Es un registro `insurance` ([RecordSpecs.insurance]); lo que no tiene campo fijo
 * va en [Rec.extra] y las primas, en [Rec.entries] (como los cobros de las suscripciones). El del coche no se pide otra vez: se lee de
 * la ficha del vehículo (Garaje).
 *
 * El «último día para decir que no renuevas» es orientativo: un mes antes del vencimiento, que es el plazo habitual en España para
 * comunicarlo por escrito (artículo 22 de la Ley de Contrato de Seguro). Cada póliza puede tener otro: lo dice la pantalla.
 */
object Insurance {
    const val KIND = "insurance"
    const val COMPANY = "aseguradora"
    const val POLICY = "poliza"
    const val PAY = "pago"
    const val PHONE = "asistencia"
    /** Documento de Documentos con la póliza (id de [DocItem]). */
    const val DOC = "docPoliza"

    val types = listOf("Hogar", "Salud", "Vida", "Decesos", "Móvil", "Mascota", "Viaje", "Coche", "Moto", "Otro")
    val payments = listOf("Anual", "Semestral", "Trimestral", "Mensual")
    /** Días antes del vencimiento del plazo orientativo para no renovar. */
    const val NOTICE_DAYS = 30
    /** Avisos: a 45 días (quedan 15 para decidir) y a 30 (último día orientativo). */
    val stages = listOf(45, 30)

    fun company(r: Rec) = r.x(COMPANY)
    fun policy(r: Rec) = r.x(POLICY)
    fun phone(r: Rec): String? = Phone.dialable(r.x(PHONE))
    fun docId(r: Rec): String? = r.x(DOC).takeIf { it.isNotBlank() }

    /** Último día (orientativo) para comunicar que no quieres renovar: un mes antes del vencimiento. */
    fun noticeDay(expires: String?): LocalDate? = Days.parse(expires)?.plus(-NOTICE_DAYS, DateTimeUnit.DAY)

    /** Primas apuntadas, de la más antigua a la más reciente. */
    fun premiums(r: Rec): List<RecEntry> = r.entries.filter { (it.cents ?: 0) > 0 }.sortedBy { it.date }

    /** Prima actual (la última apuntada). */
    fun current(r: Rec): Long? = premiums(r).lastOrNull()?.cents

    /** Subida (o bajada) de la última prima respecto a la anterior: (céntimos de diferencia, porcentaje). null con menos de dos. */
    fun rise(r: Rec): Pair<Long, Int>? {
        val p = premiums(r)
        if (p.size < 2) return null
        val last = p.last().cents!!; val prev = p[p.size - 2].cents!!
        if (prev <= 0) return null
        val diff = last - prev
        return diff to kotlin.math.round(diff * 100.0 / prev).toInt()
    }

    /** «312,00 € al año (+8 % que el año pasado, +23,00 €)». */
    fun premiumText(r: Rec): String? {
        val c = current(r) ?: return null
        val rise = rise(r)
        return "${Format.money(c)} al año" + when {
            rise == null -> ""
            rise.first > 0 -> " (+${rise.second} % que la anterior, +${Format.money(rise.first)})"
            rise.first < 0 -> " (${rise.second} % que la anterior, −${Format.money(-rise.first)})"
            else -> " (igual que la anterior)"
        }
    }

    /** Estado del vencimiento: rojo si ya pasó el plazo para no renovar, ámbar si quedan 15 días o menos para ese plazo. */
    fun badge(r: Rec, today: LocalDate): Badge? {
        if (r.done) return Badge("De baja", Tone.INFO)
        val exp = Days.parse(r.endDate) ?: return Badge("Sin vencimiento", Tone.INFO)
        val notice = noticeDay(r.endDate)!!
        val toNotice = today.daysUntilSafe(notice)
        val toExp = today.daysUntilSafe(exp)
        return when {
            toExp < 0 -> Badge("Venció ${Days.inDays(toExp)}", Tone.BAD)
            toNotice < 0 -> Badge("Vence ${Days.inDays(toExp)} · ya pasó el plazo para no renovar", Tone.WARN)
            toNotice <= 15 -> Badge("Para no renovar: hasta el ${Format.date(notice.toString())}", Tone.WARN)
            else -> Badge("Vence el ${Format.date(exp.toString())}", Tone.INFO)
        }
    }

    private fun LocalDate.daysUntilSafe(other: LocalDate): Int = Days.until(other.toString(), this) ?: 0

    /** Texto del plazo para la ficha: «Si no quieres renovarlo, dilo antes del 1 feb 2027 (orientativo: un mes antes del vencimiento).» */
    fun noticeText(expires: String?, today: LocalDate): String? {
        val n = noticeDay(expires) ?: return null
        val left = Days.until(n.toString(), today) ?: return null
        return when {
            left < 0 -> "El plazo orientativo para decir que no renuevas acabó el ${Format.date(n.toString())}. Pregunta a la compañía si aún estás a tiempo."
            left == 0 -> "Hoy es el último día (orientativo) para decir que no quieres renovarlo."
            else -> "Si no quieres renovarlo, dilo por escrito antes del ${Format.date(n.toString())} (quedan $left días; orientativo: un mes antes del vencimiento)."
        }
    }

    /** Seguros activos (sin los dados de baja), del vencimiento más cercano al más lejano. */
    fun active(records: List<Rec>): List<Rec> = records.filter { it.kind == KIND && !it.done }.sortedBy { it.endDate ?: "9999" }

    /** Coste al año de los seguros activos (última prima de cada uno) más el del coche que esté en Garaje. */
    fun yearlyTotal(d: AppData): Long = active(d.records).sumOf { current(it) ?: 0 } + cars(d).sumOf { it.cents ?: 0 }

    /** Seguro del coche tal como está en la ficha del vehículo (Garaje): no se pide dos veces. */
    data class CarPolicy(val vehicleId: String, val vehicle: String, val company: String, val policy: String, val expires: String?, val cents: Long?)

    fun cars(d: AppData): List<CarPolicy> = GarageMore.active(d.records)
        .filter { it.endDate != null || it.extra["insurer"].orEmpty().isNotBlank() || it.extra["policy"].orEmpty().isNotBlank() }
        .map { v -> CarPolicy(v.id, v.title, v.extra["insurer"].orEmpty(), v.extra["policy"].orEmpty(), v.endDate, v.extra["insuranceCents"]?.toLongOrNull()) }

    /** Categoría de Finanzas para la prima: la propia «Seguros» si la persona la creó; si no, la más parecida. */
    fun financeCategory(r: Rec, d: AppData): String {
        d.userCategories.firstOrNull { !it.income && Norm.text(it.name) == "seguros" }?.let { return it.name }
        return when (r.status) { "Hogar" -> "Casa"; "Salud" -> "Salud"; "Coche", "Moto" -> "Transporte"; "Viaje" -> "Ocio"; else -> "Otros" }
    }

    /** Origen del movimiento de Finanzas de una prima: así no se duplica aunque se pulse dos veces. */
    fun source(r: Rec, e: RecEntry) = "rec:${r.id}:${e.date}"

    /**
     * Avisos por etapas del plazo para no renovar (como los de la ITV en Garaje): a 45 días del vencimiento («quedan 15 días para
     * decidir») y a 30 («hoy es el último día orientativo»). Los dados de baja no avisan.
     */
    fun reminders(d: AppData, today: LocalDate, hour: Int): List<PlannedReminder> = active(d.records).flatMap { r ->
        val exp = Days.parse(r.endDate) ?: return@flatMap emptyList()
        stages.mapNotNull { s ->
            val day = exp.plus(-s, DateTimeUnit.DAY)
            if (day < today) return@mapNotNull null
            val text = if (s == NOTICE_DAYS) "Hoy es el último día (orientativo) para decir que no renuevas «${r.title}». Vence el ${Format.date(exp.toString())}."
            else "«${r.title}» vence el ${Format.date(exp.toString())}. Si no quieres renovarlo, avísalo antes del ${Format.date(noticeDay(r.endDate).toString())} (orientativo)."
            PlannedReminder("${ReminderPlan.PREFIX}insurance.${r.id}.$s", "Seguro", text, LocalDateTime(day, LocalTime(hour.coerceIn(0, 23), 0)))
        }
    }

    /** Documentos que se pueden enlazar como póliza: primero los de «Seguros», luego los demás (como el justificante de una ausencia). */
    fun policyCandidates(docs: List<DocItem>, query: String): List<DocItem> =
        WorkMore.proofCandidates(docs, query, limit = 40).sortedByDescending { it.category == "Seguros" }.take(20)
}

/**
 * Apunta la prima de un periodo (fecha de inicio y céntimos). Si ya había una ese día, la cambia y, si esa ya estaba en Finanzas,
 * pone al día el importe de su movimiento (antes la ficha seguía diciendo «En Finanzas» con el importe viejo en Finanzas).
 */
fun Store.addInsurancePremium(id: String, date: String, cents: Long) {
    val r = data.value.records.firstOrNull { it.id == id && it.kind == Insurance.KIND } ?: return
    if (cents <= 0 || Days.parse(date) == null) return
    val e = RecEntry(date, cents, note = "Prima")
    saveRec(r.copy(entries = r.entries.filterNot { it.date == date && (it.cents ?: 0) > 0 } + e))
    if (data.value.movements.any { it.source == Insurance.source(r, e) && it.cents != cents }) insurancePremiumToFinance(id, e)
}

/** Quita una prima del historial (el movimiento que ya estuviera en Finanzas se queda allí). */
fun Store.removeInsurancePremium(id: String, e: RecEntry) {
    val r = data.value.records.firstOrNull { it.id == id } ?: return
    saveRec(r.copy(entries = r.entries.filterNot { it == e }))
}

/** Pasa una prima a Finanzas como gasto, sin duplicarla (origen `rec:<id>:<fecha>`). Devuelve el id del movimiento. */
fun Store.insurancePremiumToFinance(id: String, e: RecEntry): String? {
    val r = data.value.records.firstOrNull { it.id == id } ?: return null
    val cents = e.cents?.takeIf { it > 0 } ?: return null
    return linkMovement(Insurance.source(r, e), cents, false, Insurance.financeCategory(r, data.value), "Seguro: ${r.title}", e.date)
}

/** Enlaza (o quita, con null) el documento de la póliza. */
fun Store.setInsuranceDoc(id: String, docId: String?) {
    val r = data.value.records.firstOrNull { it.id == id } ?: return
    saveRec(r.copy(extra = if (docId.isNullOrBlank()) r.extra - Insurance.DOC else r.extra + (Insurance.DOC to docId)))
}
