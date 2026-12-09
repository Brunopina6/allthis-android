package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/*
 * Multas de tráfico (9-dic, funciones nuevas del garaje; docs/IOS_GARAGE_REVIEW.md). Un registro «fine» ligado al vehículo:
 * fecha de notificación ([Rec.date]), importe en céntimos ([Rec.amountCents]), expediente ([Rec.place]), estado ([Rec.status])
 * y en [Rec.extra] el vehículo, el organismo, la matrícula, el día de la infracción, el documento y el pago.
 * El plazo es ORIENTATIVO: 20 días naturales desde el día siguiente a la notificación (art. 94 y 95 de la Ley de Tráfico) y, si
 * el último cae en sábado, domingo o festivo nacional, pasa al siguiente hábil (art. 30.5 de la Ley 39/2015). No se conocen los
 * festivos de cada comunidad ni de cada municipio, y no hay conexión con la DGT: la pantalla pide comprobarlo en la notificación
 * o en miDGT. Lógica pura, probada en escritorio (FuncionesGarajeTest).
 */
object Fines {
    internal const val KIND = "fine"
    internal const val KEY_VEHICLE = "vehicle"
    internal const val KEY_AUTHORITY = "authority"
    internal const val KEY_PLATE = "plate"
    internal const val KEY_INFRACTION = "infraction"
    internal const val KEY_DOC = "doc"
    internal const val KEY_PAID_ON = "paidOn"
    internal const val KEY_PAID_CENTS = "paidCents"
    /** Días naturales para pagar con el 50 % o presentar alegaciones. */
    internal const val DAYS = 20

    internal const val PENDING = "Pendiente"
    internal const val PAID = "Pagada"
    internal const val APPEALED = "Recurrida"
    val statuses = listOf(PENDING, PAID, APPEALED)

    /** Domingo de Pascua (algoritmo anónimo gregoriano). */
    internal fun easter(year: Int): LocalDate {
        val a = year % 19; val b = year / 100; val c = year % 100; val d = b / 4; val e = b % 4
        val f = (b + 8) / 25; val g = (b - f + 1) / 3; val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4; val k = c % 4; val l = (32 + 2 * e + 2 * i - h - k) % 7; val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31; val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate(year, month, day)
    }

    /** Festivos nacionales de España (los comunes a todas las comunidades), con el Viernes Santo. */
    fun nationalHolidays(year: Int): Set<LocalDate> = setOf(
        LocalDate(year, Month.JANUARY, 1), LocalDate(year, Month.JANUARY, 6), LocalDate(year, Month.MAY, 1), LocalDate(year, Month.AUGUST, 15),
        LocalDate(year, Month.OCTOBER, 12), LocalDate(year, Month.NOVEMBER, 1), LocalDate(year, Month.DECEMBER, 6), LocalDate(year, Month.DECEMBER, 8),
        LocalDate(year, Month.DECEMBER, 25), easter(year).plus(-2, DateTimeUnit.DAY),
    )

    fun isWorkday(d: LocalDate): Boolean = d.dayOfWeek != DayOfWeek.SATURDAY && d.dayOfWeek != DayOfWeek.SUNDAY && d !in nationalHolidays(d.year)

    /** Último día para pagar con el 50 % o presentar alegaciones, para una notificación del día [notified]. */
    fun deadline(notified: LocalDate): LocalDate {
        var d = notified.plus(DAYS, DateTimeUnit.DAY)
        while (!isWorkday(d)) d = d.plus(1, DateTimeUnit.DAY)
        return d
    }

    fun deadline(r: Rec): LocalDate? = Days.parse(r.date)?.let(::deadline)

    /** La mitad, redondeando el céntimo a favor de la Administración (100,01 € → 50,01 €). */
    fun reducedCents(cents: Long): Long = (cents + 1) / 2

    fun isOpen(r: Rec): Boolean = r.kind == KIND && !r.done && r.status != PAID && r.status != APPEALED
    fun vehicleId(r: Rec): String? = r.extra[KEY_VEHICLE]?.takeIf { it.isNotBlank() }
    fun forVehicle(records: List<Rec>, v: Rec): List<Rec> = records.filter { it.kind == KIND && vehicleId(it) == v.id }

    /** «Quedan 12 días · pagas 100,00 € en vez de 200,00 €», «Hoy es el último día…» o «Plazo del 50 % vencido el …». */
    fun line(r: Rec, today: LocalDate): String? {
        if (r.status == PAID) return "Pagada" + (r.extra[KEY_PAID_ON]?.let { " el ${Format.date(it)}" } ?: "") +
            (r.extra[KEY_PAID_CENTS]?.toLongOrNull()?.let { " · ${Format.money(it)}" } ?: "")
        if (r.status == APPEALED) return "Recurrida: espera la resolución"
        val end = deadline(r) ?: return "Pon la fecha de notificación para calcular el plazo"
        val left = today.daysUntil(end)
        val pay = r.amountCents?.takeIf { it > 0 }?.let { " · pagas ${Format.money(reducedCents(it))} en vez de ${Format.money(it)}" }.orEmpty()
        return when {
            left < 0 -> "Plazo del 50 % y de alegaciones vencido el ${Format.date(end.toString())}"
            left == 0 -> "Hoy es el último día$pay"
            left == 1 -> "Queda 1 día (hasta mañana)$pay"
            else -> "Quedan $left días (hasta el ${Format.date(end.toString())})$pay"
        }
    }

    fun badge(r: Rec, today: LocalDate): Badge? {
        val text = line(r, today) ?: return null
        val tone = when {
            r.status == PAID -> Tone.GOOD
            r.status == APPEALED -> Tone.INFO
            else -> deadline(r)?.let { today.daysUntil(it) }?.let { if (it < 0) Tone.BAD else if (it <= 3) Tone.WARN else Tone.GOOD } ?: Tone.INFO
        }
        return Badge(text, tone)
    }

    /** Avisos: 3 días antes del final del plazo y el último día, mientras esté pendiente. */
    fun reminders(d: AppData, hour: Int): List<PlannedReminder> {
        val time = LocalTime(hour.coerceIn(0, 23), 0)
        return d.records.filter(::isOpen).flatMap { r ->
            val end = deadline(r) ?: return@flatMap emptyList()
            val what = "la multa" + (r.title.takeIf { it.isNotBlank() }?.let { " «$it»" } ?: "") +
                (vehicleId(r)?.let { id -> d.records.firstOrNull { it.id == id }?.title }?.let { " de $it" } ?: "")
            val pay = r.amountCents?.takeIf { it > 0 }?.let { " con el 50 % (${Format.money(reducedCents(it))})" }.orEmpty()
            listOf(
                PlannedReminder("${ReminderPlan.PREFIX}garage.fine.${r.id}.3", "Multa", "Quedan 3 días para pagar $what$pay o presentar alegaciones. Compruébalo en la notificación o en miDGT.",
                    LocalDateTime(end.plus(-3, DateTimeUnit.DAY), time)),
                PlannedReminder("${ReminderPlan.PREFIX}garage.fine.${r.id}.0", "Multa", "Hoy es el último día para pagar $what$pay o presentar alegaciones. Compruébalo en la notificación o en miDGT.",
                    LocalDateTime(end, time)),
            )
        }
    }
}

/** Lo leído de la notificación de una multa (foto o PDF). Todo se revisa antes de guardar. */
data class ParsedFine(
    val notified: String? = null,
    val infraction: String? = null,
    val amountCents: Long? = null,
    val reducedCents: Long? = null,
    val plate: String? = null,
    val authority: String? = null,
    val file: String? = null,
    val concept: String? = null,
) {
    val foundAnything get() = listOf(notified, infraction, amountCents, plate, authority, file, concept).any { it != null }
}

/** Lector de notificaciones de multas (DGT, ayuntamientos, Servei Català de Trànsit…), al estilo de [PayslipParser]. */
object FineParser {
    /** «300,00 €», «200 euros», «200 EUROS», «100 EUR»: sin distinguir mayúsculas (las notificaciones suelen ir en mayúsculas). */
    private val money = Regex("(\\d{1,3}(?:\\.\\d{3})+(?:,\\d{2})?|\\d+(?:,\\d{2})?)\\s*(?:€|eur\\b|euros\\b)", RegexOption.IGNORE_CASE)
    private val moneyPlain = Regex("(\\d{1,3}(?:\\.\\d{3})+,\\d{2}|\\d+,\\d{2})(?!\\d)")
    private val dateRx = Regex("\\b(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2,4})\\b")
    /** Matrícula actual: 4 cifras y 3 consonantes (sin vocales, Ñ ni Q). */
    private val plateNew = Regex("\\b(\\d{4})[\\s-]?([BCDFGHJKLMNPRSTVWXYZ]{3})\\b")
    /** Matrícula provincial antigua («M-1234-AB»), solo si la línea dice «matrícula». */
    private val plateOld = Regex("\\b([A-Z]{1,2})[\\s-]?(\\d{4})[\\s-]?([A-Z]{1,2})\\b")
    private val fileRx = Regex("(?:expediente|exp\\.|boletin|boletín|n[.º°o]*\\s*de\\s*denuncia)\\s*(?:n[.º°o]*)?\\s*[:.]?\\s*([A-Z0-9][A-Z0-9/.\\-]{3,30})", RegexOption.IGNORE_CASE)

    private fun dateIn(s: String?): String? = s?.let { dateRx.find(it)?.value?.let(BankCsv::date) }
    private fun amountIn(s: String): Long? =
        (money.find(s)?.groupValues?.get(1) ?: moneyPlain.find(s)?.groupValues?.get(1))?.let { BankCsv.amount(it) }?.takeIf { it in 100..10_000_00 }

    private fun after(lines: List<String>, norms: List<String>, keys: List<String>, read: (String) -> String?): String? {
        for ((i, n) in norms.withIndex()) {
            if (keys.none { it in n }) continue
            (read(lines[i]) ?: lines.getOrNull(i + 1)?.let(read))?.let { return it }
        }
        return null
    }

    fun parse(ocr: String): ParsedFine {
        val lines = ocr.take(40_000).lines().map { it.trim() }.filter { it.isNotEmpty() }.take(600)
        val norms = lines.map(TextNorm::normalize)
        val notified = after(lines, norms, listOf("fecha de notificacion", "fecha notificacion", "notificado el", "fecha de la notificacion", "notificada el"), ::dateIn)
        val infraction = after(lines, norms, listOf("fecha de la denuncia", "fecha denuncia", "fecha de la infraccion", "fecha infraccion", "fecha y hora", "fecha del hecho"), ::dateIn)
        var amount: Long? = null
        var reduced: Long? = null
        for ((i, n) in norms.withIndex()) {
            val isReduced = "reduc" in n || "50 %" in n || "50%" in n || "pronto pago" in n
            if (listOf("importe", "cuantia", "multa", "sancion", "a ingresar", "a pagar").none { it in n } && !isReduced) continue
            val v = amountIn(lines[i]) ?: lines.getOrNull(i + 1)?.let(::amountIn) ?: continue
            if (isReduced) { if (reduced == null) reduced = v } else if (amount == null) amount = v
        }
        // Solo el importe con reducción: el total es el doble.
        if (amount == null && reduced != null) amount = reduced * 2
        if (amount == null) amount = lines.mapNotNull { l -> money.find(l)?.groupValues?.get(1)?.let { BankCsv.amount(it) }?.takeIf { it in 100..10_000_00 } }.maxOrNull()
        val upper = lines.map { it.uppercase() }
        fun newPlate(l: String) = plateNew.find(l)?.let { it.groupValues[1] + it.groupValues[2] }
        fun oldPlate(l: String) = plateOld.find(l)?.let { "${it.groupValues[1]}-${it.groupValues[2]}-${it.groupValues[3]}" }
        // Primero la línea que dice «Matrícula» (o la siguiente); si no, cualquier matrícula actual del texto.
        val plate = upper.withIndex().firstNotNullOfOrNull { (i, l) ->
            if ("MATR" !in l) null else l.substringAfter("MATR").let { rest -> newPlate(rest) ?: oldPlate(rest.substringAfter(':', rest)) }
                ?: upper.getOrNull(i + 1)?.let(::newPlate)
        } ?: upper.firstNotNullOfOrNull { l -> newPlate(l)?.takeIf { !it.endsWith("DGT") } }
        // El organismo más concreto que aparezca (la Jefatura antes que «Dirección General de Tráfico»).
        val authority = listOf("jefatura provincial de trafico", "ayuntamiento de", "servei catala de transit", "servicio catalan de trafico", "trafikoko",
            "direccion de trafico", "direccion general de trafico", "policia local", "policia municipal", "guardia urbana", "agrupacion de trafico")
            .firstNotNullOfOrNull { k -> norms.indexOfFirst { k in it }.takeIf { it >= 0 } }?.let { lines[it].take(80).trim() }
        val file = lines.firstNotNullOfOrNull { l -> fileRx.find(l)?.groupValues?.get(1)?.trimEnd('.', '-') }?.takeIf { it.any(Char::isDigit) }
        val concept = after(lines, norms, listOf("hecho denunciado", "hechos denunciados", "infraccion:", "hecho:", "precepto infringido")) { l ->
            l.substringAfter(':', "").trim().takeIf { it.length >= 4 && dateRx.find(it) == null }?.take(80)
        }
        return ParsedFine(notified, infraction, amount, reduced, plate, authority, file, concept)
    }
}

/**
 * «Pagada»: apunta el pago en la multa y, si tiene vehículo, lo suma a sus gastos («Multa: …») y lo pasa a Finanzas sin
 * duplicar. La clave en Finanzas es la de la multa («fine:<id>»), no la de [addVehicleCost] (vehículo, día, nota e importe):
 * dos multas iguales pagadas el mismo día daban la misma clave y en Finanzas quedaba un solo pago (revisión 9-dic).
 * Si ya estaba pagada no hace nada. Devuelve si la ha marcado.
 */
fun Store.payFine(id: String, cents: Long, toFinance: Boolean, day: LocalDate = Format.today()): Boolean {
    val r = data.value.records.firstOrNull { it.id == id && it.kind == Fines.KIND } ?: return false
    if (r.status == Fines.PAID || cents <= 0) return false
    saveRec(r.copy(status = Fines.PAID, extra = r.extra + mapOf(Fines.KEY_PAID_ON to day.toString(), Fines.KEY_PAID_CENTS to cents.toString())))
    val note = "Multa: " + listOf(r.title, r.place).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "tráfico" }
    val v = Fines.vehicleId(r)?.let { vid -> data.value.records.firstOrNull { it.id == vid && it.kind == "vehicle" } }
    if (v != null) addVehicleCost(v.id, RecEntry(day.toString(), cents, null, note), toFinance = false)
    if (toFinance) linkMovement("fine:${r.id}", cents, false, "Transporte", note + (v?.let { " · ${it.title}" } ?: ""), day.toString())
    return true
}

/**
 * Guarda el formulario de la multa. Al editar ([id]) parte del registro tal como está AHORA, no de la copia tomada al pulsar
 * «Editar»: si mientras tanto se marcó «Pagada» o «Recurrida», se conservan el estado y los datos del pago (revisión 9-dic;
 * antes volvía a «Pendiente» y pagarla otra vez duplicaba el gasto). Devuelve el id, o null si la multa ya no existe.
 */
fun Store.saveFineForm(
    id: String?, vehicleId: String, concept: String, notified: String?, cents: Long?, file: String,
    authority: String, plate: String, infraction: String?, docId: String?,
): String? {
    val base = if (id == null) Rec("", Fines.KIND, "", status = Fines.PENDING)
    else data.value.records.firstOrNull { it.id == id && it.kind == Fines.KIND } ?: return null
    fun put(m: Map<String, String>, k: String, value: String?) = if (value.isNullOrBlank()) m - k else m + (k to value.trim())
    var extra = base.extra + (Fines.KEY_VEHICLE to vehicleId)
    extra = put(extra, Fines.KEY_AUTHORITY, authority); extra = put(extra, Fines.KEY_PLATE, plate)
    extra = put(extra, Fines.KEY_INFRACTION, infraction); extra = put(extra, Fines.KEY_DOC, docId)
    return saveRec(base.copy(title = concept.trim().ifBlank { "Multa" }, date = notified, amountCents = cents, place = file.trim(), extra = extra))
}
