package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable
import kotlin.math.abs

// Revisión de Finanzas (8-dic): cálculos copiados de `core-finance` de Android (Analytics.kt, LoanMath.kt, Work.kt)
// para que el iPhone dé los mismos números. Todo en céntimos (Long), sin decimales binarios salvo la cuota del préstamo.

/** Tipos y estados de movimiento que vienen de Android ([Movement.kind] y [Movement.status]). */
object MoveKind {
    /** Devolución: entra dinero pero resta del gasto (no es un ingreso). */
    const val REFUND = "refund"
    /** Transferencia entre cuentas propias: no cuenta ni como gasto ni como ingreso. */
    const val TRANSFER = "transfer"
    const val PENDING = "pending"
    const val REVIEW = "review"
    const val CANCELLED = "cancelled"
    const val DUPLICATE = "duplicate"

    fun typeLabel(m: Movement): String = when {
        m.kind == TRANSFER -> "Transferencia propia"
        m.kind == REFUND -> "Devolución"
        m.income -> "Ingreso"
        else -> "Gasto"
    }

    fun statusLabel(m: Movement): String? = when (m.status) {
        PENDING -> "Pendiente de confirmar por el banco"
        REVIEW -> "Por revisar: faltaba el comercio"
        CANCELLED -> "Anulado: no cuenta en los totales"
        DUPLICATE -> "Posible duplicado de otro aviso: no cuenta en los totales"
        else -> null
    }

    /** ¿Cuenta en totales, gráficos y presupuestos? (como `TxStatus.counts` y las transferencias de Android). */
    fun counts(m: Movement): Boolean = m.kind != TRANSFER && m.status != CANCELLED && m.status != DUPLICATE
}

/** Categoría creada por la persona (Android: «Nueva» en el selector). */
@Serializable
data class UserCategory(val name: String, val income: Boolean = false)

/**
 * Clave para no repetir categorías propias: el nombre sin distinguir mayúsculas y el tipo. Una de gasto y otra de ingreso
 * pueden llamarse igual (ver [addUserCategory]), así que al restaurar una copia o importar de Android se conservan las dos.
 */
internal fun UserCategory.mergeKey(): String = (if (income) "i:" else "g:") + name.trim().lowercase()

fun AppData.expenseCategories(): List<String> = (Categories.expense + userCategories.filter { !it.income }.map { it.name }).distinct()
fun AppData.incomeCategories(): List<String> = (Categories.income + userCategories.filter { it.income }.map { it.name }).distinct()

data class PeriodTotals(val expenses: Long, val income: Long, val refunds: Long) {
    /** Gasto neto: las devoluciones restan. */
    val netExpenses: Long get() = (expenses - refunds).coerceAtLeast(0)
    val savings: Long get() = income - netExpenses
}

data class Slice(val key: String, val cents: Long, val count: Int)

/** `FinanceStats` de Android sobre los movimientos del iPhone. */
object FinMath {
    private fun inRange(m: Movement, from: String, to: String) = m.date >= from && m.date <= to
    private fun expense(m: Movement) = !m.income && MoveKind.counts(m)
    private fun refund(m: Movement) = m.income && m.kind == MoveKind.REFUND && MoveKind.counts(m)
    private fun income(m: Movement) = m.income && m.kind != MoveKind.REFUND && MoveKind.counts(m)

    fun totals(ms: List<Movement>, from: LocalDate, to: LocalDate): PeriodTotals {
        val l = ms.filter { inRange(it, from.toString(), to.toString()) }
        return PeriodTotals(l.filter(::expense).sumOf { it.cents }, l.filter(::income).sumOf { it.cents }, l.filter(::refund).sumOf { it.cents })
    }

    fun byCategory(ms: List<Movement>, from: LocalDate, to: LocalDate): List<Slice> =
        ms.filter { expense(it) && inRange(it, from.toString(), to.toString()) }.groupBy { it.category }
            .map { (k, l) -> Slice(k, l.sumOf { it.cents }, l.size) }.sortedByDescending { it.cents }

    /** Comercio de un movimiento (el del banco o, si no hay, la nota). */
    fun merchantOf(m: Movement): String = m.merchant.ifBlank { m.note }

    fun byMerchant(ms: List<Movement>, from: LocalDate, to: LocalDate, limit: Int = 8): List<Slice> =
        ms.filter { expense(it) && inRange(it, from.toString(), to.toString()) && Merchant.statsKey(merchantOf(it)).isNotEmpty() }
            .groupBy { Merchant.statsKey(merchantOf(it)) }
            .map { (_, l) -> Slice(Merchant.display(merchantOf(l.first())), l.sumOf { it.cents }, l.size) }
            .sortedByDescending { it.cents }.take(limit)

    /** Cambio porcentual redondeado (null si no hay base), como `Money.change`. */
    fun change(before: Long, now: Long): Int? = if (before <= 0) null else roundHalfUp((now - before) * 100, before).toInt()

    /** a/b redondeado a la mitad lejos de cero (BigDecimal HALF_UP), b > 0. */
    internal fun roundHalfUp(a: Long, b: Long): Long {
        val q = a / b; val r = abs(a % b)
        return if (r * 2 >= b) q + (if (a < 0) -1 else 1) else q
    }

    private fun lastDay(y: Int, m: Int): LocalDate = LocalDate(y, m, 1).plus(1, DateTimeUnit.MONTH).plus(-1, DateTimeUnit.DAY)

    /**
     * Frases del mes en curso frente a los mismos días del mes anterior (Android `FinanceStats.summary`). Solo se mencionan
     * categorías con al menos 10 € el mes anterior y cambios de un 10 % o más.
     */
    fun summary(ms: List<Movement>, today: LocalDate): List<String> {
        val prevFirst = LocalDate(today.year, today.month, 1).plus(-1, DateTimeUnit.MONTH)
        val prevLast = lastDay(prevFirst.year, prevFirst.month.ordinal + 1)
        val day = minOf(today.day, prevLast.day)
        val curFrom = LocalDate(today.year, today.month, 1)
        val prevTo = LocalDate(prevFirst.year, prevFirst.month, day)
        if (ms.none { inRange(it, prevFirst.toString(), prevLast.toString()) }) return emptyList()
        val cur = byCategory(ms, curFrom, today).associate { it.key to it.cents }
        val before = byCategory(ms, prevFirst, prevTo).associate { it.key to it.cents }
        val out = mutableListOf<String>()
        change(totals(ms, prevFirst, prevTo).netExpenses, totals(ms, curFrom, today).netExpenses)?.let { ch ->
            out += when {
                ch < 0 -> "Este mes llevas gastado un ${-ch}% menos que a estas alturas del mes pasado."
                ch > 0 -> "Este mes llevas gastado un $ch% más que a estas alturas del mes pasado."
                else -> "Este mes vas igual que a estas alturas del mes pasado."
            }
        }
        val changes = (cur.keys + before.keys).mapNotNull { k ->
            val b = before[k] ?: 0; val c = cur[k] ?: 0
            if (b < 1000) null else change(b, c)?.let { k to it }
        }.filter { abs(it.second) >= 10 }.sortedByDescending { abs(it.second) }.take(2)
        if (changes.isNotEmpty()) out += "Este mes has gastado " + changes.joinToString(" y ") { (k, ch) ->
            if (ch < 0) "un ${-ch}% menos en ${k.lowercase()}" else "un $ch% más en ${k.lowercase()}"
        } + "."
        return out
    }

    /** Previsión anual ESTIMADA: gasto medio diario de los últimos 90 días × días del año. Null con menos de 30 días de historial. */
    fun annualForecast(ms: List<Movement>, today: LocalDate): Long? {
        val first = ms.filter(::expense).mapNotNull { Days.parse(it.date) }.minOrNull() ?: return null
        val span = first.daysUntil(today) + 1
        if (span < 30) return null
        val window = minOf(span, 90)
        val sum = totals(ms, today.plus(-(window - 1), DateTimeUnit.DAY), today).netExpenses
        val yearDays = LocalDate(today.year, 1, 1).daysUntil(LocalDate(today.year + 1, 1, 1))
        return roundHalfUp(sum * yearDays, window.toLong())
    }

    /** Gasto neto e ingresos de los últimos [months] meses, incluido el de [today]. */
    fun monthly(ms: List<Movement>, today: LocalDate, months: Int): List<Triple<LocalDate, Long, Long>> =
        (months - 1 downTo 0).map { back ->
            val first = LocalDate(today.year, today.month, 1).plus(-back, DateTimeUnit.MONTH)
            val t = totals(ms, first, lastDay(first.year, first.month.ordinal + 1))
            Triple(first, t.netExpenses, t.income)
        }

    /**
     * Gasto de cada día del mes (Android `FinanceStats.daily`): solo gastos que cuentan (sin transferencias, anulados ni
     * duplicados); las devoluciones no se restan, igual que en Android.
     */
    fun daily(ms: List<Movement>, year: Int, month: Int): List<Pair<LocalDate, Long>> {
        val byDay = ms.filter(::expense).groupBy { it.date }
        return (1..lastDay(year, month).day).map { d ->
            val day = LocalDate(year, month, d)
            day to (byDay[day.toString()]?.sumOf { it.cents } ?: 0L)
        }
    }

    /**
     * Movimientos de [from]..[to] en CSV para Excel o el gestor (9-dic): separador «;», importe con coma decimal y signo (gastos en
     * negativo), y las celdas de texto protegidas contra fórmulas como en [Trips.csv]. Van todos, también los que no cuentan
     * (transferencias, anulados y duplicados), con la columna «cuenta»; nunca los de ejemplo. Se puede volver a leer con [BankCsv].
     */
    fun csv(movements: List<Movement>, held: List<Movement>, from: LocalDate, to: LocalDate): String = buildString {
        appendLine("fecha;importe;tipo;categoria;concepto;nota;estado;cuenta;moneda;tarjeta")
        (movements + held).filter { !it.isDemo && it.date >= from.toString() && it.date <= to.toString() }
            .sortedWith(compareBy({ it.date }, { it.createdAt })).forEach { m ->
                val signed = if (m.income) m.cents else -m.cents
                val amount = (if (signed < 0) "-" else "") + "${abs(signed) / 100},${(abs(signed) % 100).toString().padStart(2, '0')}"
                val state = when (m.status) {
                    MoveKind.PENDING -> "Pendiente"; MoveKind.REVIEW -> "Por revisar"; MoveKind.CANCELLED -> "Anulado"; MoveKind.DUPLICATE -> "Posible duplicado"
                    else -> "Confirmado"
                }
                appendLine(listOf(m.date, amount, Trips.cell(MoveKind.typeLabel(m)), Trips.cell(m.category), Trips.cell(Merchant.display(merchantOf(m))),
                    Trips.cell(m.note), state, if (MoveKind.counts(m)) "sí" else "no", Trips.cell(m.currency), Trips.cell(m.card)).joinToString(";"))
            }
    }
}

/** Umbrales de aviso de un presupuesto («Avisar al (%)»), como `Budgets.parseThresholds` de Android. */
object BudgetThresholds {
    const val KEY = "thresholds"
    /** Lo que avisaba el iPhone desde el principio (Android: 50, 75, 90 y 100, que llegan con la copia). */
    val default = listOf(50, 80, 100)

    fun parse(s: String?): List<Int> =
        s.orEmpty().split(',', ';', ' ').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..500 }.distinct().sorted().ifEmpty { default }

    fun of(r: Rec): List<Int> = parse(r.extra[KEY])
}

// ---------------------------------------------------------------- Suscripciones (SubscriptionMath)

object SubMath {
    const val TRIAL = "trial"
    const val SINCE = "since"
    const val CATEGORY = "category"
    const val REMIND = "remind"
    val remindOptions = listOf("El día del cobro", "2 días antes", "Sin aviso")
    /**
     * «1» si está en pausa (`SubStatus.PAUSED` de Android): no suma al gasto mensual ni anual, no avisa y no se apunta su
     * cobro (Android solo cuenta ACTIVE y TRIAL). Va en `extra`, así que las copias antiguas no cambian.
     */
    internal const val PAUSED = "paused"

    fun paused(r: Rec) = r.extra[PAUSED] == "1"
    /** Cuenta en el gasto y avisa: ni dada de baja ni en pausa. */
    fun counts(r: Rec) = !r.done && !paused(r)

    /** Coste al año: semanal × 52, mensual × 12, trimestral × 4 (Android `yearlyEquivalent`). */
    fun yearly(r: Rec): Long {
        val c = r.amountCents ?: 0
        return when (Subs.months(r.status)) { 0 -> c * 52; 12 -> c; 3 -> c * 4; else -> c * 12 }
    }

    /** Alta de la suscripción: «Desde» o, si no, el primer cambio de precio con fecha. */
    fun since(r: Rec): LocalDate? = Days.parse(r.extra[SINCE]) ?: r.entries.filter { it.note == Subs.PRICE && it.date.isNotBlank() }.minOfOrNull { it.date }?.let(Days::parse)

    /**
     * Pagado desde el alta hasta [today] con el precio vigente en cada cobro (Android `accumulated`). Es una estimación si no se
     * apuntó cada cargo. Con prueba gratis, se empieza a contar al acabar la prueba.
     */
    fun accumulated(r: Rec, today: LocalDate): Long? {
        val start = since(r) ?: return null
        val trial = Days.parse(r.extra[TRIAL])?.takeIf { it > start }
        val first = trial ?: start
        var total = 0L
        var n = 0
        var d = first
        while (d <= today && n < 5000) {
            total += Subs.priceAt(r, d.toString())
            n++
            d = Subs.nth(first, r.status, n)
        }
        return total
    }

    fun category(r: Rec): String = r.extra[CATEGORY]?.takeIf { it.isNotBlank() } ?: "Suscripciones"

    /** Aviso: fin de la prueba o próximo cobro, el mismo día o 2 días antes; nada si «Sin aviso», en pausa o dada de baja. */
    fun reminder(r: Rec, today: LocalDate): Pair<String, String>? {
        if (!counts(r)) return null
        val lead = when (r.extra[REMIND]) { "Sin aviso" -> return null; "2 días antes" -> 2; else -> 0 }
        val trial = Days.parse(r.extra[TRIAL])
        if (trial != null && trial >= today) return maxOf(trial.plus(-lead, DateTimeUnit.DAY), today).toString() to "Termina la prueba de ${r.title}"
        val next = Subs.next(r, today) ?: return null
        return maxOf(next.plus(-lead, DateTimeUnit.DAY), today).toString() to "Cobro de ${r.title}"
    }
}

// ---------------------------------------------------------------- Préstamos (LoanMath de Android)

object LoanEvents {
    const val EXTRA = "Amortización anticipada"
    const val EXTRA_PAYMENT = "Amortización anticipada · reducir cuota"
    const val RATE = "Cambio de tipo"
    const val FEE = "Comisión"
    const val CHECK = "Capital pendiente según el banco"
    val kinds = listOf(EXTRA, EXTRA_PAYMENT, RATE, FEE, CHECK)
    const val RATE_TYPE = "rateType"
    val rateTypes = listOf("Fijo", "Variable", "Mixto")

    /** Apuntes del registro → eventos del cuadro. Lo que tenga importe y otra nota cuenta como amortización (reduce plazo), como antes. */
    fun of(r: Rec): List<LoanMath.Event> = r.entries.mapNotNull { e ->
        val d = Days.parse(e.date) ?: return@mapNotNull null
        when (e.note) {
            RATE -> e.number?.let { LoanMath.Event(d, LoanMath.Kind.RATE, ratePpm = LoanCalc.ppm(it)) }
            FEE -> e.cents?.let { LoanMath.Event(d, LoanMath.Kind.FEE, it) }
            CHECK -> e.cents?.let { LoanMath.Event(d, LoanMath.Kind.CHECK, it) }
            EXTRA_PAYMENT -> e.cents?.let { LoanMath.Event(d, LoanMath.Kind.EXTRA, it, reducePayment = true) }
            else -> e.cents?.let { LoanMath.Event(d, LoanMath.Kind.EXTRA, it) }
        }
    }
}

data class LoanSimulation(val base: LoanTable, val simulated: LoanTable, val interestSaved: Long, val monthsSaved: Int, val newPayment: Long?)

/**
 * Cuadro francés con amortizaciones anticipadas (reducir plazo o cuota), cambios de tipo, comisiones y capital comunicado por
 * el banco: el mismo algoritmo que `LoanMath.schedule` de Android.
 */
object LoanMath {
    enum class Kind { EXTRA, RATE, FEE, CHECK }
    data class Event(val date: LocalDate, val kind: Kind, val cents: Long = 0, val ratePpm: Long? = null, val reducePayment: Boolean = false)

    fun schedule(principal: Long, ratePpm: Long, months: Int, first: LocalDate, events: List<Event> = emptyList()): LoanTable {
        val ev = events.sortedBy { it.date }.toMutableList()
        var balance = principal
        var rate = ratePpm
        var remaining = months
        val initial = LoanCalc.payment(balance, rate, remaining)
        var pay = initial
        val rows = mutableListOf<LoanRow>()
        var fees = 0L
        var extraPaid = 0L
        var n = 0
        var prevDate = first.plus(-1, DateTimeUnit.MONTH)
        while (balance > 0 && remaining > 0 && n < 1200) {
            val date = first.plus(n, DateTimeUnit.MONTH)
            var extraHere = 0L
            while (ev.isNotEmpty() && ev.first().date <= date) {
                val e = ev.removeAt(0)
                if (e.date < prevDate && n > 0) continue
                when (e.kind) {
                    Kind.RATE -> e.ratePpm?.let { rate = it; pay = LoanCalc.payment(balance, rate, remaining) }
                    Kind.EXTRA -> {
                        val a = e.cents.coerceIn(0, balance)
                        balance -= a; extraPaid += a; extraHere += a
                        if (e.reducePayment) pay = LoanCalc.payment(balance, rate, remaining)
                    }
                    Kind.FEE -> fees += e.cents
                    Kind.CHECK -> if (e.cents >= 0) balance = e.cents
                }
            }
            if (balance <= 0) break
            val interest = LoanCalc.interest(balance, rate)
            var princ = (pay - interest).coerceAtLeast(0)
            if (remaining == 1 || princ > balance) princ = balance
            balance -= princ
            remaining--
            n++
            rows += LoanRow(n, date, interest + princ, interest, princ, balance, extraHere)
            prevDate = date
        }
        return LoanTable(rows, initial, fees, extraPaid)
    }

    /** Simula una amortización anticipada (no cambia los datos). */
    fun simulate(principal: Long, ratePpm: Long, months: Int, first: LocalDate, events: List<Event>, date: LocalDate, cents: Long, reducePayment: Boolean, today: LocalDate): LoanSimulation {
        val base = schedule(principal, ratePpm, months, first, events)
        val sim = schedule(principal, ratePpm, months, first, events + Event(date, Kind.EXTRA, cents, reducePayment = reducePayment))
        val newPay = if (reducePayment) sim.rows.firstOrNull { it.date > date && it.date >= today }?.payment else null
        return LoanSimulation(base, sim, base.totalInterest - sim.totalInterest, base.rows.size - sim.rows.size, newPay)
    }

    /** Capital devuelto / capital inicial (0..1). */
    fun progress(principal: Long, outstanding: Long): Float = if (principal <= 0) 0f else ((principal - outstanding).toFloat() / principal).coerceIn(0f, 1f)
}

// ---------------------------------------------------------------- Movimientos de Android que no cuentan

/** «Es distinto»: el posible duplicado pasa a contar (con «Por revisar» si no tiene comercio), como `keepAsDistinct`. */
fun Store.keepHeldMovement(id: String) = update { d ->
    val m = d.heldMovements.firstOrNull { it.id == id } ?: return@update d
    val back = m.copy(status = if (m.merchant.isBlank() && m.note.isBlank()) MoveKind.REVIEW else "")
    d.copy(heldMovements = d.heldMovements.filterNot { it.id == id }, movements = d.movements + back)
}

/** Devolución: entra dinero en una categoría de gasto y le resta (Android `TxType.REFUND`). */
fun Store.addRefund(cents: Long, category: String, note: String, date: String) = update { d ->
    d.copy(movements = d.movements + Movement(newKey(), cents, true, category, note.trim(), date, Store.now(), kind = MoveKind.REFUND))
}

/**
 * Transferencia entre cuentas propias apuntada a mano (Android: tipo «Transferencia propia» en el editor, categoría
 * «transferencias»). No cuenta como gasto ni como ingreso: se guarda con las demás que no cuentan, como las de Android.
 */
fun Store.addTransfer(cents: Long, note: String, date: String): String {
    require(cents > 0 && Format.parseDate(date) != null)
    val id = newKey()
    update { d -> d.copy(heldMovements = d.heldMovements + Movement(id, cents, false, Transfers.CATEGORY, note.trim(), date, Store.now(), kind = MoveKind.TRANSFER)) }
    return id
}

object Transfers {
    /** Nombre de la categoría de Android (`Categories.TRANSFER`, «Transferencias propias»). */
    internal const val CATEGORY = "Transferencias propias"
}

fun Store.deleteHeldMovement(id: String) =update { d -> d.copy(heldMovements = d.heldMovements.filterNot { it.id == id }) }

/**
 * Crea una categoría propia y devuelve el nombre que hay que usar: si ya hay una igual sin distinguir mayúsculas (de serie o
 * propia, del mismo tipo), la que ya existe. Así «comida» no crea una segunda «Comida» ni apunta el gasto en una categoría
 * fantasma. Una de gasto y otra de ingreso pueden llamarse igual.
 */
fun Store.addUserCategory(name: String, income: Boolean): String {
    val n = name.trim().take(40)
    if (n.isBlank()) return n
    var out = n
    update { d ->
        val same = (if (income) d.incomeCategories() else d.expenseCategories()).firstOrNull { it.equals(n, true) }
        if (same != null) { out = same; d } else d.copy(userCategories = d.userCategories + UserCategory(n, income))
    }
    return out
}

/** Al cambiar a mano la categoría de un gasto con comercio, se recuerda para los próximos (Android `learn`). */
fun Store.learnCategory(merchant: String, category: String) {
    if (merchant.isBlank()) return
    addMerchantRule(merchant, category)
}
