package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable
import kotlin.math.abs

// Funciones nuevas de Finanzas (9-dic): recibos e ingresos que suelen llegar cada mes y avisos de los que faltan.
// Todo es una ESTIMACIÓN a partir de los movimientos de la persona: nunca se crea un movimiento por su cuenta.

/**
 * Recibo o ingreso que llega cada mes más o menos el mismo día y por un importe parecido (la nómina hacia el 28, la luz hacia el
 * 5…). [key] empieza por «g:» (gasto) o «i:» (ingreso); la nómina es siempre «i:nomina». [typicalCents] es la mediana de los
 * meses vistos (o el neto de la última nómina guardada) y [day] la mediana del día del mes.
 */
data class ExpectedCharge(
    val key: String,
    val label: String,
    val income: Boolean,
    val typicalCents: Long,
    val day: Int,
    val months: Int,
    val lastDate: String,
    val category: String,
) {
    val isPayroll: Boolean get() = key == ExpectedCharges.PAYROLL

    /**
     * Día esperado en un mes (el 31 en un mes de 30 días pasa al 30). La nómina que cae en sábado, domingo o festivo nacional se
     * adelanta al día laborable anterior ([ExpectedCharges.workdayBefore]).
     */
    fun dateIn(year: Int, month: Int): LocalDate {
        val raw = LocalDate(year, month, minOf(day, ExpectedCharges.lastDay(year, month)))
        return if (isPayroll) ExpectedCharges.workdayBefore(raw) else raw
    }

    /** Por qué la nómina de ese mes llega antes de su día: «el 28 cae en sábado»; null si no se adelanta. */
    fun movedReason(year: Int, month: Int): String? {
        if (!isPayroll) return null
        val raw = LocalDate(year, month, minOf(day, ExpectedCharges.lastDay(year, month)))
        return if (dateIn(year, month) == raw) null else "el ${raw.day} cae en ${ExpectedCharges.nonWorkday(raw)}"
    }

    /** «la nómina», «el recibo de Iberdrola», «el ingreso de Alquiler piso». */
    val what: String get() = when {
        isPayroll -> "la nómina"
        income -> "el ingreso de $label"
        else -> "el recibo de $label"
    }
}

enum class ChargeState { ARRIVED, UPCOMING, MISSING, UNCHECKED }

/** Cómo va un recibo este mes, con el texto para la persona. [movementId]: el movimiento que lo cubre si ya llegó. */
data class ChargeStatus(val charge: ExpectedCharge, val expected: LocalDate, val state: ChargeState, val text: String, val movementId: String? = null)

/** Aviso de Finanzas ya decidido (se programa una sola vez por [id]): «Falta la nómina», «Vas camino de pasarte»… [at] en ms. */
@Serializable
data class FinanceNotice(val id: String, val title: String, val body: String, val at: Long)

/**
 * Detecta recibos fijos e ingresos de cada mes en los movimientos (aparte de [SubDetect], que propone suscripciones y no cambia):
 * mismo comercio (o la categoría «Nómina» en los ingresos), uno al mes en al menos 3 meses casi seguidos de los últimos 200 días,
 * importes dentro de un ±40 % y un día del mes parecido. Cuentan solo los movimientos que cuentan ([MoveKind.counts]), nunca los de
 * ejemplo, las devoluciones ni las transferencias. Las suscripciones ya guardadas se dejan para [SubMath] (no se cuentan dos veces).
 */
object ExpectedCharges {
    const val PAYROLL = "i:nomina"
    internal const val LOOKBACK_DAYS = 200
    /** Días de margen después del día esperado antes de decir que falta. */
    internal const val GRACE_DAYS = 2
    /** Cargo grande: avisa el día antes (100 €). */
    internal const val BIG_CENTS = 10_000L
    /** Variación de importe admitida: ±40 %. */
    internal const val TOLERANCE_PCT = 40

    fun lastDay(year: Int, month: Int): Int = LocalDate(year, month, 1).plus(1, DateTimeUnit.MONTH).plus(-1, DateTimeUnit.DAY).day

    /**
     * El mismo día si es laborable; si cae en sábado, domingo o festivo nacional ([Fines.nationalHolidays]), el laborable anterior
     * del mismo mes (así suelen adelantar la nómina las empresas y los bancos). Si no queda ninguno antes en ese mes, el mismo día:
     * no se supone nada. Los festivos de cada comunidad y de cada municipio no se tienen en cuenta: AllThis no los conoce.
     */
    fun workdayBefore(raw: LocalDate): LocalDate {
        var d = raw
        while (!Fines.isWorkday(d)) {
            if (d.day == 1) return raw
            d = d.plus(-1, DateTimeUnit.DAY)
        }
        return d
    }

    /** «sábado», «domingo» o «festivo» (para explicar por qué se adelanta la nómina). */
    internal fun nonWorkday(d: LocalDate): String = when (d.dayOfWeek) {
        kotlinx.datetime.DayOfWeek.SATURDAY -> "sábado"
        kotlinx.datetime.DayOfWeek.SUNDAY -> "domingo"
        else -> "festivo"
    }

    private fun eligible(m: Movement) = MoveKind.counts(m) && !m.isDemo && m.kind != MoveKind.REFUND && m.kind != MoveKind.TRANSFER

    /** Clave del patrón de un movimiento: «i:nomina» para la nómina; si no, el comercio con «g:» o «i:». Vacía si no hay comercio. */
    fun keyOf(m: Movement): String {
        if (m.income && m.category == "Nómina") return PAYROLL
        val k = SubDetect.keyOf(m)
        return if (k.isBlank()) "" else (if (m.income) "i:" else "g:") + k
    }

    /** ¿Viene del banco (extracto CSV o avisos del banco traídos de Android)? Solo esos dicen si algo ha llegado o no. */
    fun isBankImported(m: Movement): Boolean = m.source.startsWith("csv:") || m.id.startsWith("a-fin_transactions-")

    private fun within(a: Long, typical: Long) = typical > 0 && abs(a - typical) * 100 <= TOLERANCE_PCT * typical

    private fun median(l: List<Long>): Long = l.sorted().let { s -> if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2 }
    private fun medianInt(l: List<Int>): Int = l.sorted()[l.size / 2]

    private fun monthIndex(d: LocalDate) = d.year * 12 + d.month.ordinal

    /** Todos los patrones encontrados (también los silenciados: la pantalla deja volver a activarlos). */
    fun detect(d: AppData, today: LocalDate): List<ExpectedCharge> {
        val from = today.plus(-LOOKBACK_DAYS, DateTimeUnit.DAY)
        val subs = d.records.filter { it.kind == "subscription" }.map { Merchant.key(it.title) }.filter { it.isNotBlank() }.toSet()
        val payslips = d.records.filter { it.kind == "payslip" && it.extra["extraPay"] != "1" && (it.amountCents ?: 0) > 0 }
        return d.movements.asSequence()
            .filter { eligible(it) && !it.source.startsWith("sub:") }
            .mapNotNull { m -> Days.parse(m.date)?.takeIf { it in from..today }?.let { day -> Triple(keyOf(m), day, m) } }
            .filter { it.first.isNotEmpty() }
            .groupBy { it.first }
            .filterKeys { k -> k == PAYROLL || k.substring(2).let { mk -> subs.none { sameMerchant(it, mk) } } }
            .mapNotNull { (key, l) -> pattern(key, l.map { it.second to it.third }, today, payslips) }
            .sortedWith(compareBy({ !it.isPayroll }, { it.day }))
            .toList()
    }

    private fun pattern(key: String, l: List<Pair<LocalDate, Movement>>, today: LocalDate, payslips: List<Rec>): ExpectedCharge? {
        val byMonth = l.groupBy { monthIndex(it.first) }.entries.sortedBy { it.key }.associate { it.key to it.value }
        if (byMonth.size < 3) return null
        // Uno al mes (una paga extra o un cargo repetido de vez en cuando se admite: al menos 3 de cada 4 meses con uno solo).
        if (byMonth.values.count { it.size == 1 } * 4 < byMonth.size * 3) return null
        // Meses casi seguidos: como mucho un mes sin él entre dos.
        if (byMonth.keys.zipWithNext().any { (a, b) -> b - a > 2 }) return null
        val last = l.maxByOrNull { it.first }!!
        // Sigue vivo: visto en los últimos 62 días.
        if (last.first.daysUntil(today) > 62) return null
        val picked = byMonth.values.map { ms -> ms.maxByOrNull { it.second.cents }!! }
        val allowedOut = if (picked.size >= 5) 1 else 0
        val med = median(picked.map { it.second.cents })
        if (picked.count { !within(it.second.cents, med) } > allowedOut) return null
        val inBand = picked.filter { within(it.second.cents, med) }
        val day = medianInt(inBand.map { it.first.day })
        if (inBand.count { abs(it.first.day - day) > 6 } > allowedOut) return null
        val typical = if (key == PAYROLL) {
            // El neto de la última nómina guardada (de los últimos 75 días) manda sobre la mediana.
            payslips.mapNotNull { r -> Days.parse(r.date)?.let { it to r } }.filter { (dd, _) -> dd.daysUntil(today) in 0..75 }
                .maxByOrNull { it.first }?.second?.amountCents ?: median(inBand.map { it.second.cents })
        } else median(inBand.map { it.second.cents })
        val m = last.second
        val label = if (key == PAYROLL) "Nómina" else Merchant.display(FinMath.merchantOf(m)).take(40).ifBlank { key.substring(2) }
        return ExpectedCharge(key, label, m.income, typical, day, byMonth.size, last.first.toString(), m.category)
    }

    /** ¿Es el mismo comercio? «movistar» y «movistar fibra» lo son (uno empieza por el otro). */
    internal fun sameMerchant(a: String, b: String): Boolean = a.isNotBlank() && b.isNotBlank() && (a == b || a.startsWith("$b ") || b.startsWith("$a "))

    /**
     * ¿Es la cuota de un préstamo o hipoteca guardado? El banco la carga con su propio concepto («PRESTAMO HIPOTECARIO 1234»), que
     * no se parece al nombre de la ficha, así que se mira el cuadro: una cuota (de 200 días atrás a 60 días adelante) con el
     * importe dentro de un ±10 % y el día del mes a 6 días o menos, o el comercio igual que el nombre del préstamo. La previsión ya
     * cuenta esa cuota con el cuadro (no se suma dos veces). Cada préstamo se queda solo con el recibo que más se le parece (así
     * un alquiler parecido no se toma también por la cuota).
     */
    fun loanCharge(r: Rec, charges: List<ExpectedCharge>, today: LocalDate): ExpectedCharge? {
        val from = today.plus(-LOOKBACK_DAYS, DateTimeUnit.DAY)
        val to = today.plus(60, DateTimeUnit.DAY)
        val rows = LoanCalc.of(r)?.rows.orEmpty().filter { it.date in from..to && it.payment > 0 }
        val name = Merchant.key(r.title)
        val out = charges.filter { !it.income }
        out.firstOrNull { sameMerchant(name, it.key.substring(2)) }?.let { return it }
        return out.mapNotNull { c ->
            rows.filter { row ->
                val diff = abs(row.date.day - c.day).let { minOf(it, 31 - it) }
                abs(row.payment - c.typicalCents) * 100 <= 10 * row.payment && diff <= 6
            }.minOfOrNull { abs(it.payment - c.typicalCents) }?.let { c to it }
        }.minByOrNull { it.second }?.first
    }

    /** Los recibos que son la cuota de algún préstamo guardado (sin terminar), con su préstamo. */
    fun loanCharges(d: AppData, charges: List<ExpectedCharge>, today: LocalDate): Map<String, ExpectedCharge> =
        d.records.filter { it.kind == "loan" && !it.done }.mapNotNull { r -> loanCharge(r, charges, today)?.let { r.id to it } }.toMap()

    /** Los que no están silenciados. */
    fun active(d: AppData, today: LocalDate): List<ExpectedCharge> = detect(d, today).filter { it.key !in d.expectedDismissed }

    /** Movimiento que cubre el recibo cerca de [expected] (desde 10 días antes hasta hoy), si lo hay. */
    fun arrival(d: AppData, c: ExpectedCharge, expected: LocalDate, today: LocalDate): Movement? {
        val from = expected.plus(-10, DateTimeUnit.DAY).toString()
        val to = minOf(today, expected.plus(20, DateTimeUnit.DAY)).toString()
        return d.movements.filter { eligible(it) && it.date in from..to && keyOf(it) == c.key && (c.isPayroll || within(it.cents, c.typicalCents)) }
            .maxByOrNull { it.date }
    }

    /** Estado de este mes: ya llegó, aún no toca, falta (con extracto importado después del día) o sin comprobar. */
    fun status(d: AppData, c: ExpectedCharge, today: LocalDate): ChargeStatus {
        val expected = c.dateIn(today.year, today.month.ordinal + 1)
        val month = monthName(today.month.ordinal + 1)
        val verb = if (c.income) "llegar" else "cargarse"
        arrival(d, c, expected, today)?.let { m ->
            return ChargeStatus(c, expected, ChargeState.ARRIVED, "Ya ${if (c.income) "ha llegado" else "se ha cargado"} ${c.what} de $month: ${Format.money(m.cents)} el ${Format.date(m.date)}.", m.id)
        }
        if (today <= expected.plus(GRACE_DAYS, DateTimeUnit.DAY)) {
            val moved = c.movedReason(today.year, today.month.ordinal + 1)?.let { "; este mes se adelanta al ${expected.day} ($it)" }.orEmpty()
            return ChargeStatus(c, expected, ChargeState.UPCOMING,
                "${c.what.replaceFirstChar { it.uppercase() }} suele $verb el ${c.day}$moved · unos ${Format.moneyShort(c.typicalCents)}.")
        }
        val evidence = d.movements.any { isBankImported(it) && it.date > expected.toString() }
        return if (evidence) ChargeStatus(c, expected, ChargeState.MISSING, "Aún no aparece ${c.what} de $month; suele $verb el ${c.day}.")
        else ChargeStatus(c, expected, ChargeState.UNCHECKED,
            "No se puede saber si ${if (c.income) "ha llegado" else "se ha cargado"} ${c.what} de $month (suele $verb el ${c.day}): importa el extracto para comprobarlo.")
    }

    /**
     * Próxima fecha esperada desde hoy (incluido): la de este mes si aún no ha llegado y no ha pasado; si no, la del mes que viene.
     */
    fun nextDate(d: AppData, c: ExpectedCharge, today: LocalDate): LocalDate {
        val thisMonth = c.dateIn(today.year, today.month.ordinal + 1)
        if (thisMonth >= today && arrival(d, c, thisMonth, today) == null) return thisMonth
        val n = LocalDate(today.year, today.month, 1).plus(1, DateTimeUnit.MONTH)
        return c.dateIn(n.year, n.month.ordinal + 1)
    }

    private val months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    fun monthName(m: Int): String = months[m - 1]
}

/** Silencia (o vuelve a activar) un recibo habitual: deja de avisar y de contar en la previsión. No borra ningún movimiento. */
fun Store.setExpectedMuted(key: String, muted: Boolean) = update { d ->
    if (muted == (key in d.expectedDismissed)) d
    else d.copy(expectedDismissed = if (muted) d.expectedDismissed + key else d.expectedDismissed - key)
}
