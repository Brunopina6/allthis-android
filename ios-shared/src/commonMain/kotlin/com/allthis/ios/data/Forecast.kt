package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlin.math.roundToLong

// Funciones nuevas de Finanzas (9-dic): previsión del mes y de los próximos 60 días. Es una ESTIMACIÓN: el ritmo de gasto de los
// últimos 90 días más los cobros y pagos que se repiten (cuotas, suscripciones, recibos, nómina y pagas extra). Nunca usa los
// movimientos de ejemplo ni crea nada.

enum class FlowKind { LOAN, SUBSCRIPTION, BILL, INCOME, EXTRA_PAY }

/** Cobro (+) o pago (−) previsto en la línea de tiempo. [estimated]: el importe se ha supuesto (paga extra). */
data class FlowItem(val date: LocalDate, val cents: Long, val label: String, val kind: FlowKind, val estimated: Boolean = false)

/**
 * Cómo va el mes: lo gastado hasta hoy, lo que se acabará gastando si se sigue al mismo ritmo ([projected]) y la media de los meses
 * anteriores con gasto ([average], null si no hay ninguno).
 */
data class MonthPace(
    val spentSoFar: Long, val projected: Long, val average: Long?, val variableDaily: Long, val fixedPending: Long, val daysLeft: Int,
    /** Cuánto varía el gasto del día a día de una semana a otra (desviación típica de las semanas de la ventana, en céntimos). */
    val weeklySpread: Long = 0,
) {
    /** Va camino de pasarse de su media en más de un 10 %. */
    val over: Boolean get() = average != null && average > 0 && projected * 100 > average * 110
}

/**
 * Cómo acabará el mes (el día [day]), con una horquilla: [low] (pesimista: gastando más en el día a día, como en las semanas más
 * caras) y [high] (optimista: gastando menos). Con saldo ([fromBalance]) son euros en la cuenta y [balanceAgeDays] dice de cuándo
 * es el saldo; sin saldo es lo que entra menos lo que sale en el mes ([income] − [spend]).
 */
data class MonthEndEstimate(
    val day: LocalDate,
    val central: Long,
    val low: Long,
    val high: Long,
    val fromBalance: Boolean,
    val balanceAgeDays: Int = 0,
    val income: Long = 0,
    val spend: Long = 0,
)

data class ForecastResult(
    val today: LocalDate,
    /** Null con menos de 30 días de movimientos (no hay ritmo que seguir). */
    val pace: MonthPace?,
    /** Próximo día de la nómina (o null si no se ha detectado). */
    val payday: LocalDate?,
    /** Lo que se puede gastar al día hasta [until] (negativo = no llega) y de dónde sale la cifra. */
    val perDay: Long?,
    val until: LocalDate?,
    val perDayBasis: String,
    val items: List<FlowItem>,
    /** Saldo estimado hoy (el que escribió la persona más lo apuntado desde entonces), o null sin saldo. */
    val balanceToday: Long?,
    /** Saldo previsto al final de cada día (solo con saldo). */
    val curve: List<Pair<LocalDate, Long>>,
    /** Día en que se va más justa y con cuánto. */
    val lowest: Pair<LocalDate, Long>?,
    /** Cómo acabará el mes (null sin ritmo de gasto o, sin saldo, sin ingresos apuntados ni previstos). */
    val monthEnd: MonthEndEstimate? = null,
)

object Forecast {
    const val DAYS = 60
    /** Gastos de cada mes que no son del día a día (van aparte, en la línea de tiempo). */
    private val fixedCategories = setOf("Préstamos", "Suscripciones")

    private fun counted(m: Movement) = MoveKind.counts(m) && !m.isDemo

    fun build(d: AppData, today: LocalDate): ForecastResult {
        val ms = d.movements.filter { !it.isDemo }
        val charges = ExpectedCharges.active(d, today)
        val payroll = charges.firstOrNull { it.isPayroll }
        val end = today.plus(DAYS - 1, DateTimeUnit.DAY)
        val items = items(d, today, end, charges, payroll).sortedBy { it.date }

        // Ritmo del gasto del día a día: últimos 90 días (mínimo 30), sin lo fijo que ya va en la línea de tiempo: recibos
        // habituales, cuotas y suscripciones (también sus cargos importados del banco, que no llevan «sub:»).
        val fixedKeys = charges.filter { !it.income }.map { it.key }.toSet()
        val subKeys = subMerchants(d)
        val first = ms.filter { counted(it) && !it.income }.mapNotNull { Days.parse(it.date) }.minOrNull()
        val span = first?.daysUntil(today)?.plus(1) ?: 0
        // Gasto del día a día entre dos días (incluidos), menos las devoluciones.
        fun variableIn(from: String, to: String): Long {
            val l = ms.filter { counted(it) && it.date >= from && it.date <= to }
            return l.filter { m ->
                !m.income && !m.source.startsWith("sub:") && m.category !in fixedCategories && ExpectedCharges.keyOf(m) !in fixedKeys &&
                    SubDetect.keyOf(m).let { k -> subKeys.none { ExpectedCharges.sameMerchant(it, k) } }
            }.sumOf { it.cents } - l.filter { it.income && it.kind == MoveKind.REFUND }.sumOf { it.cents }
        }
        val pace = if (span < 30) null else {
            val window = minOf(span, 90)
            val from = today.plus(-(window - 1), DateTimeUnit.DAY).toString()
            val variable = variableIn(from, today.toString())
            val daily = FinMath.roundHalfUp(variable.coerceAtLeast(0), window.toLong())
            // Semanas completas de la ventana (7 días que acaban hoy, los 7 anteriores…): cuánto varía el gasto de una a otra.
            val weeks = (0 until window / 7).map { k ->
                val to = today.plus(-7 * k, DateTimeUnit.DAY)
                variableIn(to.plus(-6, DateTimeUnit.DAY).toString(), to.toString()).coerceAtLeast(0)
            }
            val weekSpread = spread(weeks)
            val monthStart = LocalDate(today.year, today.month, 1)
            val monthEnd = LocalDate(today.year, today.month, ExpectedCharges.lastDay(today.year, today.month.ordinal + 1))
            val spent = FinMath.totals(ms, monthStart, today).netExpenses
            val daysLeft = today.daysUntil(monthEnd)
            val fixed = items.filter { it.cents < 0 && it.date >= today && it.date <= monthEnd }.sumOf { -it.cents }
            // Meses completos con gasto (el primero solo si se empezó a apuntar en sus 5 primeros días).
            val fullFrom = LocalDate(first!!.year, first.month, 1).plus(if (first.day > 5) 1 else 0, DateTimeUnit.MONTH)
            val prev = FinMath.monthly(ms, today, 4).dropLast(1).filter { (start, out, _) -> out > 0 && start >= fullFrom }
            val avg = prev.takeIf { it.isNotEmpty() }?.let { l -> FinMath.roundHalfUp(l.sumOf { it.second }, l.size.toLong()) }
            MonthPace(spent, spent + daily * daysLeft + fixed, avg, daily, fixed, daysLeft, weekSpread)
        }
        val daily = pace?.variableDaily ?: 0

        val balance = balanceToday(d, today)
        val curve = if (balance == null) emptyList() else {
            var run = balance
            (0 until DAYS).map { i ->
                val day = today.plus(i, DateTimeUnit.DAY)
                run += items.filter { it.date == day }.sumOf { it.cents }
                if (i > 0) run -= daily
                day to run
            }
        }

        // Cuánto se puede gastar al día: hasta la nómina (o, sin nómina detectada, hasta fin de mes).
        val payday = payroll?.let { ExpectedCharges.nextDate(d, it, today) }
        val until = payday ?: LocalDate(today.year, today.month, ExpectedCharges.lastDay(today.year, today.month.ordinal + 1))
        val days = maxOf(1, today.daysUntil(until))
        val fixedUntil = items.filter { it.cents < 0 && it.date < until }.sumOf { -it.cents }
        var basis = ""
        val available: Long? = when {
            balance != null -> { basis = "con tu saldo y los pagos previstos hasta entonces"; balance - fixedUntil }
            payroll != null -> {
                val last = ms.filter { counted(it) && ExpectedCharges.keyOf(it) == ExpectedCharges.PAYROLL && it.date <= today.toString() }.maxByOrNull { it.date }
                val lastDay = last?.let { Days.parse(it.date) }
                if (last == null || lastDay == null || lastDay.daysUntil(today) > 40) null else {
                    basis = "con la nómina del ${Format.date(last.date)} (${Format.moneyShort(last.cents)}), lo gastado desde entonces y los pagos previstos"
                    last.cents - FinMath.totals(ms, lastDay, today).netExpenses - fixedUntil
                }
            }
            else -> null
        }
        val perDay = available?.let { FinMath.roundHalfUp(it, days.toLong()) }
        val monthEnd = pace?.let { p -> monthEnd(d, ms, today, p, items, balance, curve) }
        return ForecastResult(today, pace, payday, perDay, if (available == null) null else until, basis, items, balance, curve, curve.minByOrNull { it.second }, monthEnd)
    }

    /** Desviación típica (muestral) de unas cantidades, redondeada al céntimo; 0 con menos de dos. */
    internal fun spread(values: List<Long>): Long {
        if (values.size < 2) return 0
        val mean = values.sum().toDouble() / values.size
        val variance = values.sumOf { (it - mean) * (it - mean) } / (values.size - 1)
        return kotlin.math.sqrt(variance).roundToLong()
    }

    /**
     * Fin de mes. Con saldo: el saldo previsto ese día en la curva. Sin saldo: lo que ha entrado y entrará este mes (ingresos
     * apuntados más los previstos) menos lo que se acabará gastando al ritmo actual. Horquilla: lo que varía el gasto de una semana
     * a otra, para los días que quedan (desviación × √(días/7)); por arriba, como mucho no gastar nada más en el día a día.
     */
    private fun monthEnd(d: AppData, ms: List<Movement>, today: LocalDate, p: MonthPace, items: List<FlowItem>, balance: Long?, curve: List<Pair<LocalDate, Long>>): MonthEndEstimate? {
        val endDay = LocalDate(today.year, today.month, ExpectedCharges.lastDay(today.year, today.month.ordinal + 1))
        val margin = if (p.daysLeft <= 0) 0L else (p.weeklySpread * kotlin.math.sqrt(p.daysLeft / 7.0)).roundToLong()
        val up = minOf(margin, p.variableDaily * p.daysLeft)
        if (balance != null) {
            val central = curve.firstOrNull { it.first == endDay }?.second ?: return null
            val age = Days.parse(d.forecastBalanceDate)?.daysUntil(today)?.coerceAtLeast(0) ?: 0
            return MonthEndEstimate(endDay, central, central - margin, central + up, fromBalance = true, balanceAgeDays = age)
        }
        val monthStart = LocalDate(today.year, today.month, 1)
        val income = FinMath.totals(ms, monthStart, today).income + items.filter { it.cents > 0 && it.date <= endDay }.sumOf { it.cents }
        if (income <= 0) return null
        val central = income - p.projected
        return MonthEndEstimate(endDay, central, central - margin, central + up, fromBalance = false, income = income, spend = p.projected)
    }

    /** «de hoy», «de ayer», «de hace 5 días». */
    private fun ageText(days: Int) = when (days) { 0 -> "de hoy"; 1 -> "de ayer"; else -> "de hace $days días" }

    /** «120 € más» / «80 € menos» (diferencia con lo que había al empezar el mes). */
    private fun diffText(cents: Long) = if (cents >= 0) "${Format.moneyShort(cents)} más" else "${Format.moneyShort(-cents)} menos"

    /** «Previsiblemente acabarás el mes con unos X €…», con la horquilla y de cuándo es el saldo. Null si no hay previsión del mes. */
    fun monthEndSentence(r: ForecastResult): String? {
        val e = r.monthEnd ?: return null
        return if (e.fromBalance) {
            val range = if (e.low == e.high) "" else " (entre ${Format.moneyShort(e.low)} y ${Format.moneyShort(e.high)}, según lo que gastes en el día a día)"
            "Previsiblemente acabarás el mes con unos ${Format.moneyShort(e.central)} en la cuenta$range, a partir de tu saldo ${ageText(e.balanceAgeDays)}. Es una estimación."
        } else {
            val range = if (e.low == e.high) "" else " (entre ${diffText(e.low)} y ${diffText(e.high)})"
            "Sin saldo escrito: este mes entrarán unos ${Format.moneyShort(e.income)} y saldrán unos ${Format.moneyShort(e.spend)}, así que previsiblemente " +
                "acabarás el mes con unos ${diffText(e.central)} de lo que tenías al empezarlo$range. Es una estimación."
        }
    }

    /**
     * De cuándo es el saldo de la Previsión: «Tu saldo es de hace 5 días (del 6 dic 2026), más lo apuntado desde entonces.» Con más
     * de 14 días, pide actualizarlo. Null sin saldo.
     */
    fun balanceAge(d: AppData, today: LocalDate): String? {
        if (d.forecastBalanceCents == null) return null
        val since = Days.parse(d.forecastBalanceDate) ?: return null
        val n = since.daysUntil(today).coerceAtLeast(0)
        val base = when (n) {
            0 -> "Tu saldo es de hoy."
            1 -> "Tu saldo es de ayer, más lo apuntado desde entonces."
            else -> "Tu saldo es de hace $n días (del ${Format.date(since.toString())}), más lo apuntado desde entonces."
        }
        return if (n > STALE_DAYS) "$base Cuanto más antiguo, menos fiable: si puedes, escribe el de hoy." else base
    }

    /** Con más días que estos, el saldo se considera antiguo. */
    internal const val STALE_DAYS = 14

    /**
     * Saldo final del último extracto importado que se puede PROPONER como saldo de partida: no rechazado, no del futuro, distinto
     * del que ya se usa y no más antiguo que el escrito a mano. Solo se usa si la persona lo confirma ([acceptCsvBalance]).
     */
    fun csvProposal(d: AppData, today: LocalDate): CsvBalance? {
        val c = d.csvBalance ?: return null
        if (c.dismissed) return null
        val day = Days.parse(c.date) ?: return null
        if (day > today) return null
        if (d.forecastBalanceCents == c.cents && d.forecastBalanceDate == c.date) return null
        val mine = Days.parse(d.forecastBalanceDate)
        if (d.forecastBalanceCents != null && mine != null && mine > day) return null
        return c
    }

    /** Días desde el saldo del extracto hasta hoy (null si la fecha no se entiende). */
    fun csvAgeDays(c: CsvBalance, today: LocalDate): Int? = Days.parse(c.date)?.daysUntil(today)?.coerceAtLeast(0)

    /**
     * Qué pasará con el saldo final ([date], [cents]) de un extracto después de guardarlo con [saveCsvBalance]: si la Previsión lo
     * propondrá o, si no, por qué (así la pantalla de importar no promete una propuesta que no va a salir).
     */
    fun csvNote(d: AppData, today: LocalDate, date: String, cents: Long): String {
        val saldo = "${Format.money(cents)} (saldo del ${Format.date(date)})"
        val day = Days.parse(date)
        val c = d.csvBalance
        val mine = Days.parse(d.forecastBalanceDate)
        return when {
            csvProposal(d, today)?.let { it.date == date && it.cents == cents } == true ->
                "En Finanzas › Previsión podrás usar $saldo como saldo de partida."
            d.forecastBalanceCents == cents && d.forecastBalanceDate == date -> "La Previsión ya usa $saldo."
            day == null || day > today -> "Su saldo final no se propone: la fecha del extracto es posterior a hoy."
            c != null && c.date > date -> "Su saldo final no se propone: ya hay uno de un extracto más reciente (del ${Format.date(c.date)})."
            d.forecastBalanceCents != null && mine != null && mine > day -> "Su saldo final no se propone: el saldo que escribiste en la Previsión es más reciente."
            c != null && c.date == date && c.cents == cents && c.dismissed -> "Su saldo final no se propone porque dijiste «No, gracias»."
            else -> "Su saldo final no se propone."
        }
    }

    /**
     * Saldo escrito por la persona: también 0 € y en números rojos («-120», «−120,50»). Null si no es un importe.
     * ([Format.parseMoney] solo admite importes positivos.)
     */
    fun parseBalance(text: String): Long? {
        val t = text.trim()
        val neg = t.startsWith("-") || t.startsWith("−")
        val body = (if (neg) t.drop(1) else t).trim()
        if (body.isEmpty()) return null
        val cents = Format.parseMoney(body)
            ?: body.replace(" ", "").removeSuffix("€").takeIf { s -> s.any { it == '0' } && s.all { it == '0' || it == ',' || it == '.' } }?.let { 0L }
            ?: return null
        return if (neg) -cents else cents
    }

    /** Comercios de las suscripciones que cuentan (ni en pausa ni de baja): la previsión ya las suma en su fecha. */
    private fun subMerchants(d: AppData): List<String> =
        d.records.filter { it.kind == "subscription" && SubMath.counts(it) }.map { Merchant.key(it.title) }.filter { it.isNotBlank() }

    /**
     * Saldo estimado hoy: el que escribió la persona más lo apuntado desde entonces (lo que cuenta): lo de los días siguientes y lo
     * del mismo día apuntado después de escribirlo ([AppData.forecastBalanceAt]; en los saldos de antes, sin hora, solo los días
     * siguientes).
     */
    fun balanceToday(d: AppData, today: LocalDate): Long? {
        val b = d.forecastBalanceCents ?: return null
        val since = Days.parse(d.forecastBalanceDate) ?: return b
        if (since > today) return b
        val sinceIso = since.toString()
        val at = d.forecastBalanceAt
        val l = d.movements.filter { counted(it) && it.date <= today.toString() && (it.date > sinceIso || (at > 0 && it.date == sinceIso && it.createdAt > at)) }
        return b + l.filter { it.income }.sumOf { it.cents } - l.filter { !it.income }.sumOf { it.cents }
    }

    private fun items(d: AppData, today: LocalDate, end: LocalDate, charges: List<ExpectedCharge>, payroll: ExpectedCharge?): List<FlowItem> {
        val out = mutableListOf<FlowItem>()
        // Cuotas de préstamos e hipotecas (el cuadro, con amortizaciones y cambios de tipo). Si el banco ya ha cargado la cuota
        // (un recibo habitual que es esta cuota, en la semana antes del día previsto), no se vuelve a restar.
        val ms = d.movements.filter { counted(it) && !it.income }
        val byLoan = ExpectedCharges.loanCharges(d, charges, today)
        val loanCharges = byLoan.values.toSet()
        d.records.filter { it.kind == "loan" && !it.done }.forEach { r ->
            val key = byLoan[r.id]?.key
            val paid = if (key == null) emptyList() else ms.filter { ExpectedCharges.keyOf(it) == key }.mapNotNull { Days.parse(it.date) }
            LoanCalc.of(r)?.rows?.filter { it.date in today..end }?.forEach { row ->
                if (paid.none { it >= row.date.plus(-7, DateTimeUnit.DAY) && it <= today }) out += FlowItem(row.date, -row.payment, "Cuota de ${r.title}", FlowKind.LOAN)
            }
        }
        // Suscripciones que cuentan (ni en pausa ni de baja), sin las ya apuntadas y sin los cobros durante la prueba gratis.
        d.records.filter { it.kind == "subscription" && SubMath.counts(it) }.forEach { r ->
            val start = Days.parse(r.date) ?: return@forEach
            val trial = Days.parse(r.extra[SubMath.TRIAL])
            val charged = d.movements.filter { it.source.startsWith("sub:${r.id}:") }.map { it.source.substringAfterLast(':') }.toSet()
            // Cobros que llegan por el banco (extracto): el de la semana antes del día previsto ya es ese cobro.
            val k = Merchant.key(r.title)
            val bankPaid = if (k.isBlank()) emptyList() else ms.filter { !it.source.startsWith("sub:") && ExpectedCharges.sameMerchant(k, SubDetect.keyOf(it)) }.mapNotNull { Days.parse(it.date) }
            var n = 0
            var day = start
            while (day <= end && n < 2000) {
                val viaBank = bankPaid.any { it >= day.plus(-7, DateTimeUnit.DAY) && it <= today }
                if (day >= today && (trial == null || day > trial) && day.toString() !in charged && !viaBank) out += FlowItem(day, -Subs.priceAt(r, day.toString()), r.title, FlowKind.SUBSCRIPTION)
                n++
                day = Subs.nth(start, r.status, n)
            }
        }
        // Recibos e ingresos de cada mes (sin los de este mes que ya han llegado, ni los que son la cuota de un préstamo guardado:
        // esa ya va arriba con su cuadro).
        for (c in charges) {
            if (c in loanCharges) continue
            var m = LocalDate(today.year, today.month, 1)
            while (m <= end) {
                val day = c.dateIn(m.year, m.month.ordinal + 1)
                val thisMonth = m.year == today.year && m.month == today.month
                if (day in today..end && !(thisMonth && ExpectedCharges.arrival(d, c, day, today) != null)) {
                    // La nómina que cae en fin de semana o festivo nacional va el laborable anterior (y se dice por qué).
                    val label = c.movedReason(m.year, m.month.ordinal + 1)?.let { "${c.label} (se adelanta: $it)" } ?: c.label
                    out += FlowItem(day, if (c.income) c.typicalCents else -c.typicalCents, label, if (c.income) FlowKind.INCOME else FlowKind.BILL)
                }
                m = m.plus(1, DateTimeUnit.MONTH)
            }
        }
        // Pagas extra de los empleos (el día de la nómina de ese mes). Importe: la última nómina marcada como paga extra o, si no
        // hay, una nómina normal; va marcada como estimada.
        if (payroll != null) {
            val extraNet = d.records.filter { it.kind == "payslip" && it.extra["extraPay"] == "1" && (it.amountCents ?: 0) > 0 }.maxByOrNull { it.date.orEmpty() }?.amountCents
            d.jobs.filter { it.active && it.extraPayMonths.isNotEmpty() }.forEach { job ->
                WorkMore.nextExtraPays(today, job.extraPayMonths, 3).forEach { (y, mo) ->
                    val day = payroll.dateIn(y, mo)
                    if (day in today..end) out += FlowItem(day, extraNet ?: payroll.typicalCents, "Paga extra · ${job.name}", FlowKind.EXTRA_PAY, estimated = true)
                }
            }
        }
        return out
    }

    /** Frases para Finanzas y la tarjeta del Inicio. Vacío si aún no hay de qué. */
    fun sentences(r: ForecastResult): List<String> {
        val out = mutableListOf<String>()
        monthEndSentence(r)?.let { out += it }
        r.pace?.let { p ->
            out += "Si sigues así acabarás el mes gastando ${Format.moneyShort(p.projected)}" + (p.average?.let { " (tu media: ${Format.moneyShort(it)})" } ?: "") + "."
        }
        val perDay = r.perDay
        val until = r.until
        if (perDay != null && until != null) {
            val toWhat = if (r.payday != null && until == r.payday) "hasta la nómina del ${until.day}" else "hasta fin de mes"
            out += if (perDay >= 0) "Te quedan unos ${Format.moneyShort(perDay)} al día $toWhat."
            else "Vas justa: al ritmo previsto te faltan unos ${Format.moneyShort(-perDay)} al día $toWhat."
        }
        return out
    }

    /** Clave del aviso «vas camino de pasarte» de un mes. */
    internal fun paceKey(today: LocalDate) = "pace|${today.year}-${(today.month.ordinal + 1).toString().padStart(2, '0')}"

    /**
     * Avisos nuevos (cada clave una sola vez): «Falta X» de los recibos e ingresos que faltan (con extracto importado después del
     * día esperado) y, a partir de mitad de mes, «Vas camino de pasarte» si la previsión supera la media en más de un 10 %.
     */
    fun newNotices(d: AppData, today: LocalDate, now: Long): List<FinanceNotice> {
        val given = d.financeNotices.map { it.id }.toSet()
        val out = mutableListOf<FinanceNotice>()
        val ym = "${today.year}-${(today.month.ordinal + 1).toString().padStart(2, '0')}"
        ExpectedCharges.active(d, today).map { ExpectedCharges.status(d, it, today) }.filter { it.state == ChargeState.MISSING }.forEach { s ->
            val id = "missing|${s.charge.key}|$ym"
            if (id !in given) out += FinanceNotice(id, "Falta ${s.charge.what}", s.text, now + 3_000)
        }
        val last = ExpectedCharges.lastDay(today.year, today.month.ordinal + 1)
        if (today.day in 12..(last - 3) && paceKey(today) !in given) {
            build(d, today).pace?.takeIf { it.over }?.let { p ->
                out += FinanceNotice(paceKey(today), "Previsión del mes",
                    "Vas camino de pasarte: si sigues así acabarás el mes gastando ${Format.moneyShort(p.projected)} (tu media: ${Format.moneyShort(p.average!!)}). Es una estimación.", now + 3_000)
            }
        }
        return out
    }

    /**
     * Avisos de Finanzas para [ReminderPlan] (con los avisos activados): los ya decididos que aún no han pasado, «Mañana se cargará X»
     * el día antes de cada recibo grande previsto (100 € o más) y, si se pidió, el del informe del mes el día 1.
     */
    internal fun reminders(d: AppData, now: LocalDateTime): List<PlannedReminder> {
        val out = mutableListOf<PlannedReminder>()
        val time = LocalTime(d.reminderHour.coerceIn(0, 23), 0)
        val today = now.date
        d.financeNotices.forEach { n ->
            out += PlannedReminder("${ReminderPlan.PREFIX}fin.${Norm.text(n.id).replace(' ', '-')}", n.title, n.body, Time.local(n.at))
        }
        ExpectedCharges.active(d, today).filter { !it.income && it.typicalCents >= ExpectedCharges.BIG_CENTS }.forEach { c ->
            val day = ExpectedCharges.nextDate(d, c, today)
            val at = LocalDateTime(day.plus(-1, DateTimeUnit.DAY), time)
            out += PlannedReminder("${ReminderPlan.PREFIX}fin.pre.${Norm.text(c.key).replace(' ', '-')}.$day", "Mañana se cargará ${c.label}",
                "Unos ${Format.moneyShort(c.typicalCents)}, como los meses anteriores (estimación).", at)
        }
        if (d.monthReportNotice) {
            // El del día 1 de este mes (si aún no ha llegado su hora: abrir AllThis el día 1 antes de la hora no lo quita) y el del
            // mes que viene. Cada uno habla del mes que acaba de terminar.
            val first = LocalDate(today.year, today.month, 1)
            listOf(first, first.plus(1, DateTimeUnit.MONTH)).forEach { day ->
                val at = LocalDateTime(day, time)
                if (at <= now) return@forEach
                val month = day.plus(-1, DateTimeUnit.MONTH)
                val name = ExpectedCharges.monthName(month.month.ordinal + 1)
                out += PlannedReminder("${ReminderPlan.PREFIX}fin.report.${month.year}-${month.month.ordinal + 1}", "Tu $name en AllThis",
                    "Ya puedes ver el informe de $name: Finanzas › Informe y exportar.", at)
            }
        }
        return out
    }
}

/** Guarda los avisos nuevos de Finanzas (los programa [ReminderPlan]). Devuelve los nuevos. */
fun Store.checkFinanceNotices(today: LocalDate, now: Long = Store.now()): List<FinanceNotice> {
    val fresh = Forecast.newNotices(data.value, today, now)
    if (fresh.isNotEmpty()) update { d -> d.copy(financeNotices = (d.financeNotices + fresh).takeLast(100)) }
    return fresh
}

/** Saldo de la cuenta para la previsión ([cents] null = quitarlo). Solo se usa en la previsión; no crea ningún movimiento. */
fun Store.setForecastBalance(cents: Long?, day: LocalDate, now: Long = Store.now()) = update {
    it.copy(forecastBalanceCents = cents, forecastBalanceDate = if (cents == null) "" else day.toString(), forecastBalanceAt = if (cents == null) 0 else now)
}

fun Store.setMonthReportNotice(on: Boolean) = update { it.copy(monthReportNotice = on) }

/**
 * Guarda el saldo final de un extracto importado para que la Previsión lo proponga. Se queda el de fecha más reciente (importar
 * después un extracto antiguo no lo pisa). No cambia el saldo de la Previsión: eso solo lo hace [acceptCsvBalance]. [again]: la
 * persona lo pide expresamente («Proponer su saldo final en la Previsión»), así que vuelve a proponerse aunque antes dijera «No,
 * gracias».
 */
fun Store.saveCsvBalance(date: String, cents: Long, now: Long = Store.now(), again: Boolean = false) = update { d ->
    val old = d.csvBalance
    when {
        Days.parse(date) == null -> d
        old != null && old.date > date -> d
        old != null && old.date == date && old.cents == cents ->
            if (again && old.dismissed) d.copy(csvBalance = old.copy(dismissed = false)) else d // si no, se respeta el «No, gracias»
        else -> d.copy(csvBalance = CsvBalance(date, cents, now))
    }
}

/**
 * La persona confirma usar el saldo del extracto como saldo de partida, con su fecha: lo apuntado los días siguientes se suma o se
 * resta. Es el saldo al ACABAR ese día, así que nada de ese mismo día se vuelve a contar, aunque se importe o se apunte después
 * (hora 0, como los saldos antiguos sin hora: ver [Forecast.balanceToday]).
 */
fun Store.acceptCsvBalance() {
    val c = data.value.csvBalance ?: return
    if (Days.parse(c.date) == null) return
    update { it.copy(forecastBalanceCents = c.cents, forecastBalanceDate = c.date, forecastBalanceAt = 0) }
}

/** «No, gracias»: no se vuelve a proponer este saldo (sí el de un extracto más reciente). No borra nada. */
fun Store.dismissCsvBalance() = update { d -> d.csvBalance?.let { d.copy(csvBalance = it.copy(dismissed = true)) } ?: d }
