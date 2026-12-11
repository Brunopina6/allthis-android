package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable
import kotlin.math.abs

// Finanzas avanzadas (hoja de ruta 0.18, puntos 6 y 7):
// - Huchas y provisión de los recibos anuales: AllThis detecta el IBI, los seguros, la ITV… y propone «aparta X €/mes». Una hucha es
//   solo un apunte de lo que la persona dice que ha apartado: AllThis no mueve dinero ni se conecta al banco.
// - Gastos a medias y Bizum: se marca un gasto «a medias con…» y, cuando llega un Bizum de esa persona por un importe parecido, se
//   PROPONE marcarlo como devuelto. Nunca se marca solo: la persona lo confirma (y lo puede deshacer).

// ---------------------------------------------------------------- Modelos (se guardan en AppData)

/** Apunte de una hucha: lo que la persona dice que ha apartado (o sacado, si es negativo). [at]: cuándo se apuntó, en ms. */
@Serializable
data class FundEntry(val date: String, val cents: Long, val at: Long = 0, val note: String = "")

/**
 * Hucha para un pago grande que llega cada cierto tiempo (IBI, seguro, ITV, vuelta al cole…). [targetCents]: lo que hay que reunir
 * para el próximo pago, el [dueDate] (AAAA-MM-DD). [everyMonths]: cada cuántos meses se repite (12 = cada año; 0 = una sola vez).
 * [key]: de qué propuesta salió ([Provisions]); vacío si se creó a mano. Solo cuentan los apuntes desde [sinceAt] (al empezar el
 * periodo siguiente, los anteriores se conservan como historial). [doneAt] > 0: cerrada (no se borra).
 */
@Serializable
data class SinkingFund(
    val id: String,
    val label: String,
    val targetCents: Long,
    val dueDate: String,
    val everyMonths: Int = 12,
    val key: String = "",
    val category: String = "",
    val entries: List<FundEntry> = emptyList(),
    val sinceAt: Long = 0,
    val createdAt: Long = 0,
    val doneAt: Long = 0,
    val isDemo: Boolean = false,
)

/**
 * Gasto «a medias con…»: [person] te tiene que devolver [owedCents] del movimiento [movementId]. [settledBy]: el movimiento del Bizum
 * con el que la persona lo dio por devuelto, o «manual» si lo marcó sin Bizum (en mano, por transferencia…); vacío = pendiente.
 * [prevKind] y [prevCategory]: cómo estaba el Bizum antes de contarlo como devolución, para poder deshacerlo.
 */
@Serializable
data class SharedExpense(
    val id: String,
    val movementId: String,
    val person: String,
    val owedCents: Long,
    val createdAt: Long = 0,
    val settledBy: String = "",
    val settledAt: Long = 0,
    val prevKind: String = "",
    val prevCategory: String = "",
    val isDemo: Boolean = false,
) {
    val settled: Boolean get() = settledBy.isNotEmpty()
}

// ---------------------------------------------------------------- Huchas: detectar recibos anuales y calcular cuánto apartar

/** De dónde sale una propuesta de hucha. */
enum class ProvisionFrom { Movements, Insurance, Vehicle }

/**
 * Propuesta de hucha: un pago de [cents] cada [everyMonths] meses, el próximo hacia [nextDate]. [why]: en qué se basa, para que la
 * persona lo pueda comprobar («Lo pagaste el 14 mar 2025 y el 13 mar 2026»).
 */
data class Provision(
    val key: String,
    val label: String,
    val cents: Long,
    val everyMonths: Int,
    val nextDate: LocalDate,
    val category: String,
    val why: String,
    val from: ProvisionFrom,
) {
    /** Lo que habría que apartar cada mes para tenerlo siempre a tiempo (redondeado al euro hacia arriba). */
    val monthly: Long get() = Provisions.perMonth(cents, everyMonths)
}

/** Cómo va una hucha: lo apartado, lo que falta, los meses que quedan y cuánto apartar al mes para llegar. */
data class FundPlan(val saved: Long, val left: Long, val monthsLeft: Int, val perMonth: Long, val steady: Long, val due: LocalDate?) {
    val ready: Boolean get() = left <= 0
}

object Provisions {
    /** Cuánto se mira hacia atrás (unos dos años y algo: así se ven dos IBI o dos seguros seguidos). */
    internal val lookbackDays = 800
    /** Pagos más pequeños no merecen hucha (30 €). */
    internal val minCents = 3_000L

    /** Pagos de cada año con nombre propio aunque el banco cambie el texto («AYTO BILBAO IBI 2025», «IBI URBANA 2026»…). */
    private val named: List<Triple<String, String, List<String>>> = listOf(
        Triple("k:ibi", "IBI", listOf("ibi", "impuesto bienes inmuebles", "contribucion urbana", "impuesto sobre bienes inmuebles")),
        Triple("k:ivtm", "Impuesto de circulación", listOf("ivtm", "impuesto vehiculos", "impuesto circulacion", "impuesto de circulacion", "numerito")),
        Triple("k:itv", "ITV", listOf("itv", "inspeccion tecnica")),
        Triple("k:basuras", "Tasa de basuras", listOf("basuras", "basura", "tasa residuos", "recogida residuos")),
        Triple("k:vado", "Vado", listOf("vado", "paso de carruajes")),
    )
    private val namedCompiled = named.map { (k, l, kws) -> Triple(k, l, kws.map { " $it " }) }

    /** Palabras de un pago que suele ser de cada año (basta con verlo una vez para proponerlo). */
    private val yearlyHints = listOf("seguro", "seguros", "poliza", "anual", "anualidad", "matricula", "colegio", "renovacion", "mapfre", "mutua",
        "linea directa", "allianz", "axa", "generali", "zurich", "reale", "catalana occidente", "santalucia", "ocaso", "pelayo", "verti", "caser",
        "liberty", "sanitas", "adeslas", "dkv", "asisa", "mutua madrilena", "plus ultra", "helvetia").map { " $it " }

    private fun text(m: Movement) = " ${Norm.text(m.merchant + " " + m.note)} "

    private fun eligible(m: Movement) = MoveKind.counts(m) && !m.isDemo && !m.income && m.kind != MoveKind.REFUND && m.kind != MoveKind.TRANSFER

    /** Clave de agrupación: el pago con nombre propio («k:ibi») o el comercio («g:…»). Vacía si no hay comercio. */
    fun keyOf(m: Movement): String {
        val t = text(m)
        namedCompiled.firstOrNull { (_, _, kws) -> kws.any { t.contains(it) } }?.let { return it.first }
        return ExpectedCharges.keyOf(m).takeIf { it.startsWith("g:") }.orEmpty()
    }

    private fun yearlyHint(key: String, m: Movement): Boolean = key.startsWith("k:") || text(m).let { t -> yearlyHints.any { t.contains(it) } }

    /** Euros enteros hacia arriba: «aparta 42 €/mes» se entiende mejor que 41,67 €. */
    fun perMonth(cents: Long, months: Int): Long {
        if (cents <= 0) return 0
        val m = months.coerceAtLeast(1)
        val raw = (cents + m - 1) / m
        return (raw + 99) / 100 * 100
    }

    /** Siguiente fecha desde [start] cada [every] meses que no sea anterior a [today] menos [graceDays]. */
    internal fun rollForward(start: LocalDate, every: Int, today: LocalDate, graceDays: Int = 0): LocalDate {
        if (every <= 0) return start
        var d = start; var guard = 0
        val limit = today.plus(-graceDays, DateTimeUnit.DAY)
        while (d < limit && guard++ < 400) d = d.plus(every, DateTimeUnit.MONTH)
        return d
    }

    /** Meses que quedan para ir apartando: los que hay desde este mes hasta el del pago (el propio mes del pago no cuenta; mínimo 1). */
    fun monthsUntil(today: LocalDate, due: LocalDate): Int =
        ((due.year * 12 + due.month.ordinal) - (today.year * 12 + today.month.ordinal)).coerceAtLeast(1)

    /** Todas las propuestas nuevas (sin las que ya son hucha ni las descartadas), del pago más cercano al más lejano. */
    fun detect(d: AppData, today: LocalDate): List<Provision> {
        val skip = d.sinkingFunds.filter { it.doneAt == 0L && it.key.isNotBlank() }.map { it.key }.toSet() + d.sinkingDismissed
        return all(d, today).filter { it.key !in skip }
    }

    /** Todas las propuestas, también las descartadas o ya convertidas en hucha. */
    fun all(d: AppData, today: LocalDate): List<Provision> {
        val out = mutableListOf<Provision>()
        // 1) Seguros guardados en AllThis: la última prima y el vencimiento (es cuando se cobra la renovación).
        val insurances = Insurance.active(d.records)
        for (r in insurances) {
            val premium = Insurance.current(r) ?: continue
            val every = when (r.x(Insurance.PAY)) { "Semestral" -> 6; "Trimestral" -> 3; "Mensual" -> continue; else -> 12 }
            val exp = Days.parse(r.endDate) ?: continue
            out += Provision("ins:${r.id}", r.title.ifBlank { "Seguro" }, premium * every / 12, every, rollForward(exp, every, today), Insurance.financeCategory(r, d),
                "Seguro guardado en AllThis: ${Format.money(premium)} al año" + if (every != 12) ", pago ${r.x(Insurance.PAY).lowercase()}." else ".", ProvisionFrom.Insurance)
        }
        // 2) Seguro del coche de la ficha del vehículo (Garaje), salvo que ya esté guardado también como seguro de coche o moto (misma
        //    póliza o, si falta el número en alguno, misma aseguradora): así no sale dos veces.
        val vehiclePolicies = insurances.filter { it.status == "Coche" || it.status == "Moto" }
        for (c in Insurance.cars(d)) {
            val cents = c.cents?.takeIf { it > 0 } ?: continue
            if (vehiclePolicies.any { r -> sameCarPolicy(r, c) }) continue
            val exp = Days.parse(c.expires) ?: continue
            out += Provision("car:${c.vehicleId}", "Seguro de ${c.vehicle}", cents, 12, rollForward(exp, 12, today), "Transporte",
                "Seguro del coche guardado en Garaje: ${Format.money(cents)} al año.", ProvisionFrom.Vehicle)
        }
        // 3) Movimientos: lo que se paga una vez al año (o cada seis meses, o cada dos años) por un importe parecido.
        val names = insurances.flatMap { listOf(Merchant.key(it.title), Merchant.key(Insurance.company(it))) } + Insurance.cars(d).map { Merchant.key(it.company) }
        val from = today.plus(-lookbackDays, DateTimeUnit.DAY).toString()
        val groups = d.movements.asSequence().filter { eligible(it) && it.date >= from && it.date <= today.toString() }
            .map { keyOf(it) to it }.filter { it.first.isNotEmpty() }.groupBy({ it.first }, { it.second })
        for ((key, l) in groups) {
            if (l.any { m -> insurances.any { fromRec(m, it.id) } }) continue
            if (key.startsWith("g:") && names.any { n -> ExpectedCharges.sameMerchant(n, key.substring(2)) }) continue
            val pts = l.mapNotNull { m -> Days.parse(m.date)?.let { it to m } }
                .groupBy { it.first.year * 12 + it.first.month.ordinal }.values.map { ms -> ms.maxByOrNull { it.second.cents }!! }.sortedBy { it.first }
            if (pts.isEmpty()) continue
            val last = pts.last()
            val every: Int
            if (pts.size >= 2) {
                val gaps = pts.zipWithNext { a, b -> a.first.daysUntil(b.first) }
                val med = gaps.sorted()[gaps.size / 2]
                every = when (med) { in 150..215 -> 6; in 330..400 -> 12; in 690..770 -> 24; else -> continue }
                val days = every * 365 / 12
                if (gaps.any { abs(it - days) > days / 4 }) continue
                // Importes parecidos (±40 %): si no, son pagos distintos del mismo sitio.
                val med2 = pts.map { it.second.cents }.sorted()[pts.size / 2]
                if (pts.any { abs(it.second.cents - med2) * 100 > 40 * med2 }) continue
            } else {
                if (!yearlyHint(key, last.second)) continue
                every = 12
            }
            // Sigue vivo: el último no es de hace más de un periodo y mes y medio.
            if (last.first.daysUntil(today) > every * 31 + 45) continue
            val cents = last.second.cents
            if (cents < minCents) continue
            val label = named.firstOrNull { it.first == key }?.second ?: Merchant.display(FinMath.merchantOf(last.second)).take(40).ifBlank { key.substring(2) }
            val seen = pts.takeLast(2).joinToString(" y el ") { Format.date(it.first.toString()) }
            val why = if (pts.size >= 2) "Lo pagaste el $seen (${Format.money(cents)} la última vez)."
            else "Lo pagaste el $seen (${Format.money(cents)}). Solo se ha visto una vez: suele ser cada año, compruébalo."
            out += Provision(key, label, cents, every, rollForward(last.first.plus(every, DateTimeUnit.MONTH), every, today, graceDays = 31), last.second.category, why, ProvisionFrom.Movements)
        }
        return out.sortedBy { it.nextDate }
    }

    /** ¿El movimiento salió de la ficha [recId]? («rec:<id>» o «rec:<id>:<fecha>»; «rec:ab» no es de «rec:a»). */
    internal fun fromRec(m: Movement, recId: String): Boolean = m.source == "rec:$recId" || m.source.startsWith("rec:$recId:")

    /** ¿El seguro guardado [r] es la misma póliza que la del vehículo [c]? Mismo número de póliza o, si falta en alguno, misma aseguradora. */
    internal fun sameCarPolicy(r: Rec, c: Insurance.CarPolicy): Boolean {
        val p1 = Norm.text(Insurance.policy(r)).replace(" ", ""); val p2 = Norm.text(c.policy).replace(" ", "")
        if (p1.isNotEmpty() && p2.isNotEmpty()) return p1 == p2
        return ExpectedCharges.sameMerchant(Merchant.key(Insurance.company(r)), Merchant.key(c.company))
    }

    /** Lo apartado en el periodo actual (apuntes desde [SinkingFund.sinceAt]). */
    fun saved(f: SinkingFund): Long = f.entries.filter { it.at >= f.sinceAt }.sumOf { it.cents }

    fun plan(f: SinkingFund, today: LocalDate): FundPlan {
        val saved = saved(f)
        val left = (f.targetCents - saved).coerceAtLeast(0)
        val due = Days.parse(f.dueDate)
        val months = due?.let { monthsUntil(today, it) } ?: 1
        val steady = if (f.everyMonths > 0) perMonth(f.targetCents, f.everyMonths) else perMonth(f.targetCents, months)
        return FundPlan(saved, left, months, perMonth(left, months), steady, due)
    }

    /** Total al mes de todas las huchas abiertas para llegar a tiempo (lo que falta entre los meses que quedan). */
    fun monthlyTotal(d: AppData, today: LocalDate): Long = d.sinkingFunds.filter { it.doneAt == 0L && !it.isDemo }.sumOf { plan(it, today).perMonth }

    /**
     * Movimiento que parece el pago de la hucha: un gasto de su comercio (o con su nombre propio, o la prima del seguro guardado) desde
     * 30 días antes del día previsto hasta hoy, por un importe dentro de un ±50 %. Solo sirve para PROPONER empezar el periodo siguiente.
     */
    fun charged(d: AppData, f: SinkingFund, today: LocalDate): Movement? {
        if (f.key.isBlank() || f.doneAt > 0) return null
        val due = Days.parse(f.dueDate) ?: return null
        val from = due.plus(-30, DateTimeUnit.DAY).toString()
        val ins = if (f.key.startsWith("ins:")) d.records.firstOrNull { it.id == f.key.removePrefix("ins:") } else null
        val insName = ins?.let { listOf(Merchant.key(it.title), Merchant.key(Insurance.company(it))) }.orEmpty()
        val carName = if (f.key.startsWith("car:")) Insurance.cars(d).firstOrNull { it.vehicleId == f.key.removePrefix("car:") }?.let { listOf(Merchant.key(it.company)) }.orEmpty() else emptyList()
        return d.movements.filter { m ->
            eligible(m) && m.date >= from && m.date <= today.toString() && abs(m.cents - f.targetCents) * 100 <= 50 * f.targetCents && when {
                f.key.startsWith("k:") || f.key.startsWith("g:") -> keyOf(m) == f.key
                ins != null -> fromRec(m, ins.id) || keyOf(m).removePrefix("g:").let { k -> insName.any { ExpectedCharges.sameMerchant(it, k) } }
                carName.isNotEmpty() -> keyOf(m).removePrefix("g:").let { k -> carName.any { ExpectedCharges.sameMerchant(it, k) } }
                else -> false
            }
        }.maxByOrNull { it.date }
    }
}

// ---------------------------------------------------------------- Gastos a medias y Bizum

/** Propuesta: el Bizum [bizum] parece la devolución de [share] (del gasto [expense]). [noName]: el Bizum no dice quién lo envía. */
data class BizumMatch(val share: SharedExpense, val expense: Movement, val bizum: Movement, val noName: Boolean = false)

object SharedSpend {
    /** [SharedExpense.settledBy] cuando se marcó devuelto sin Bizum. */
    val manual = "manual"
    /** Días después del gasto en los que se busca el Bizum. */
    internal val windowDays = 120
    private val stop = setOf("de", "del", "la", "las", "el", "los", "y", "e", "mi", "con")
    private val bizumWords = setOf("bizum", "recibido", "recibida", "de", "concepto", "transferencia", "inmediata", "abono", "ingreso", "a", "favor", "su", "por", "en")

    private fun text(m: Movement) = Norm.text(m.merchant + " " + m.note)

    /** ¿Es un Bizum que ha entrado? (ingreso que cuenta, no devolución ya marcada, con «bizum» en el concepto o la nota). */
    fun isBizum(m: Movement): Boolean = m.income && MoveKind.counts(m) && m.kind != MoveKind.REFUND && " ${text(m)} ".contains(" bizum ")

    /** Palabras del nombre que se escribió («Ana García» → ana, garcia). */
    internal fun nameWords(person: String): List<String> = Norm.words(person).filter { it.length >= 2 && it !in stop }

    /** Cuántas palabras del nombre salen en el Bizum (0 si no sale el nombre de pila). */
    internal fun nameScore(person: String, m: Movement): Int {
        val p = nameWords(person)
        if (p.isEmpty()) return 0
        val w = Norm.words(text(m)).toSet()
        if (p[0] !in w) return 0
        return p.count { it in w }
    }

    /** ¿El Bizum no trae ningún nombre? (solo palabras como «bizum recibido» y números). */
    internal fun anonymous(m: Movement): Boolean = Norm.words(text(m)).none { it !in bizumWords && it.any(Char::isLetter) && it.length >= 2 }

    /** ¿Importe parecido? Hasta 1 € o un 5 % de diferencia (lo que sea mayor): «15 €» y «14,99 €», o redondeos. */
    fun close(owed: Long, got: Long): Boolean = abs(owed - got) <= maxOf(100L, owed * 5 / 100)

    /** Gastos a medias pendientes con su movimiento (los de movimientos borrados no salen, pero no se tocan). */
    fun pending(d: AppData): List<Pair<SharedExpense, Movement>> {
        val byId = d.movements.associateBy { it.id }
        return d.sharedExpenses.filter { !it.settled }.mapNotNull { s -> byId[s.movementId]?.let { s to it } }
    }

    /**
     * Propuestas de «ya te lo ha devuelto»: cada Bizum que entró desde el día antes del gasto hasta [windowDays] después, con el nombre
     * de la persona y un importe parecido. Si el Bizum no trae nombre, solo se propone si hay un único gasto pendiente que encaje. Cada
     * Bizum se propone para un solo gasto (el que mejor encaja) y no vuelven las parejas descartadas.
     */
    fun proposals(d: AppData): List<BizumMatch> {
        val used = d.sharedExpenses.filter { it.settled }.map { it.settledBy }.toSet()
        val bizums = d.movements.filter { isBizum(it) && it.id !in used }
        val pend = pending(d)
        val cands = mutableListOf<Pair<BizumMatch, Int>>()
        // ¿Podría [b] ser la devolución de [s] (gasto [e])? Fechas, ejemplo/real, importe y parejas descartadas; el nombre se mira aparte.
        fun fits(s: SharedExpense, e: Movement, b: Movement): Boolean {
            val start = Days.parse(e.date) ?: return false
            val from = start.plus(-1, DateTimeUnit.DAY).toString(); val to = start.plus(windowDays, DateTimeUnit.DAY).toString()
            return b.date >= from && b.date <= to && b.isDemo == s.isDemo && close(s.owedCents, b.cents) && "${s.id}|${b.id}" !in d.bizumRejected
        }
        for ((s, e) in pend) {
            for (b in bizums) {
                if (!fits(s, e, b)) continue
                val score = nameScore(s.person, b)
                if (score > 0) cands += BizumMatch(s, e, b) to score * 1000 - abs(s.owedCents - b.cents).toInt().coerceAtMost(999)
                // Sin nombre: solo si es el único gasto pendiente al que podría corresponder (con las mismas condiciones).
                else if (anonymous(b) && pend.count { (s2, e2) -> fits(s2, e2, b) } == 1) cands += BizumMatch(s, e, b, noName = true) to 0
            }
        }
        val out = mutableListOf<BizumMatch>()
        val takenB = mutableSetOf<String>(); val takenS = mutableSetOf<String>()
        for ((m, _) in cands.sortedWith(compareByDescending<Pair<BizumMatch, Int>> { it.second }.thenBy { it.first.expense.date })) {
            if (m.bizum.id in takenB || m.share.id in takenS) continue
            out += m; takenB += m.bizum.id; takenS += m.share.id
        }
        return out.sortedBy { it.bizum.date }
    }

    /** Partes iguales: lo que le toca a cada uno de [people] personas además de ti (la mitad con una, un tercio con dos…). */
    fun equalShare(cents: Long, people: Int): Long = if (people <= 0) 0 else cents / (people + 1)

    /** Lo que te deben en total (pendiente). */
    fun owedTotal(d: AppData): Long = pending(d).sumOf { it.first.owedCents }
}

// ---------------------------------------------------------------- Cambios (siempre por decisión de la persona)

/** Crea una hucha a partir de una propuesta. Devuelve su id. */
fun Store.addFundFrom(p: Provision): String {
    val id = newKey()
    update { d ->
        if (d.sinkingFunds.any { it.key == p.key && it.doneAt == 0L }) d
        else d.copy(sinkingFunds = d.sinkingFunds + SinkingFund(id, p.label, p.cents, p.nextDate.toString(), p.everyMonths, p.key, p.category, createdAt = Store.now(), sinceAt = 0))
    }
    return id
}

/** Hucha creada a mano (Reyes, vuelta al cole, vacaciones…). [everyMonths] 0 = una sola vez. */
fun Store.addFund(label: String, targetCents: Long, dueDate: String, everyMonths: Int): String {
    val id = newKey()
    update { d -> d.copy(sinkingFunds = d.sinkingFunds + SinkingFund(id, label.trim(), targetCents, dueDate, everyMonths, createdAt = Store.now())) }
    return id
}

/** Apunta que se ha apartado (o sacado, con importe negativo) dinero en la hucha. No crea movimientos en Finanzas. */
fun Store.addFundEntry(id: String, cents: Long, date: String, note: String = "") {
    if (cents == 0L) return
    update { d ->
        d.copy(sinkingFunds = d.sinkingFunds.map { f ->
            // [FundEntry.at] identifica el apunte (para quitarlo): nunca dos iguales aunque se pulse dos veces en el mismo milisegundo.
            val at = maxOf(Store.now(), (f.entries.maxOfOrNull { it.at } ?: 0) + 1, f.sinceAt)
            if (f.id == id) f.copy(entries = f.entries + FundEntry(date, cents, at, note.trim())) else f
        })
    }
}

/** Quita un apunte de la hucha (el que se apuntó en [at]). */
fun Store.removeFundEntry(id: String, at: Long) = update { d ->
    d.copy(sinkingFunds = d.sinkingFunds.map { f -> if (f.id == id) f.copy(entries = f.entries.filterNot { it.at == at }) else f })
}

/**
 * Empieza el periodo siguiente (después del pago): el próximo día es un periodo más tarde y lo apartado vuelve a cero (los apuntes
 * de antes se quedan como historial). [newTarget]: el importe que se acaba de pagar, si se quiere usar como objetivo nuevo.
 */
fun Store.nextFundPeriod(id: String, newTarget: Long? = null) = update { d ->
    val today = Format.today()
    d.copy(sinkingFunds = d.sinkingFunds.map { f ->
        if (f.id != id) f
        else if (f.everyMonths <= 0) f.copy(doneAt = Store.now())
        else {
            val due = Days.parse(f.dueDate) ?: today
            val next = Provisions.rollForward(due.plus(f.everyMonths, DateTimeUnit.MONTH), f.everyMonths, today)
            val since = maxOf(Store.now(), (f.entries.maxOfOrNull { it.at } ?: 0) + 1)
            f.copy(dueDate = next.toString(), targetCents = newTarget?.takeIf { it > 0 } ?: f.targetCents, sinceAt = since)
        }
    })
}

fun Store.updateFund(id: String, label: String, targetCents: Long, dueDate: String, everyMonths: Int) = update { d ->
    d.copy(sinkingFunds = d.sinkingFunds.map { if (it.id == id) it.copy(label = label.trim(), targetCents = targetCents, dueDate = dueDate, everyMonths = everyMonths) else it })
}

/** Borra la hucha y sus apuntes (lo pide la persona con confirmación). No toca ningún movimiento. */
fun Store.deleteFund(id: String) = update { d -> d.copy(sinkingFunds = d.sinkingFunds.filterNot { it.id == id }) }

/** «No me interesa»: esa propuesta no vuelve a salir (se puede recuperar con [restoreProvisions]). */
fun Store.dismissProvision(key: String) = update { d -> if (key in d.sinkingDismissed) d else d.copy(sinkingDismissed = d.sinkingDismissed + key) }

fun Store.restoreProvisions() = update { d -> d.copy(sinkingDismissed = emptyList()) }

/** Marca un gasto «a medias con» [person]: te debe [owedCents]. Devuelve el id. */
fun Store.markShared(movementId: String, person: String, owedCents: Long): String? {
    val m = data.value.movements.firstOrNull { it.id == movementId } ?: return null
    if (person.isBlank() || owedCents <= 0 || m.income) return null
    // Entre todas las personas no te pueden deber más que el gasto entero.
    if (data.value.sharedExpenses.filter { it.movementId == movementId }.sumOf { it.owedCents } + owedCents > m.cents) return null
    val id = newKey()
    update { d -> d.copy(sharedExpenses = d.sharedExpenses + SharedExpense(id, movementId, person.trim(), owedCents, Store.now(), isDemo = m.isDemo)) }
    return id
}

/**
 * La persona confirma que el Bizum [bizumId] es la devolución de [shareId]: el gasto queda «devuelto» y el Bizum pasa a contar como
 * devolución de ese gasto (resta del gasto en vez de sumar como ingreso), con la categoría del gasto. Se puede deshacer.
 */
fun Store.settleShare(shareId: String, bizumId: String) = update { d ->
    val s = d.sharedExpenses.firstOrNull { it.id == shareId && !it.settled } ?: return@update d
    val b = d.movements.firstOrNull { it.id == bizumId && it.income } ?: return@update d
    if (d.sharedExpenses.any { it.settledBy == bizumId }) return@update d
    val e = d.movements.firstOrNull { it.id == s.movementId }
    d.copy(
        sharedExpenses = d.sharedExpenses.map { if (it.id == shareId) it.copy(settledBy = bizumId, settledAt = Store.now(), prevKind = b.kind, prevCategory = b.category) else it },
        movements = d.movements.map { if (it.id == bizumId) it.copy(kind = MoveKind.REFUND, category = e?.category ?: it.category) else it },
    )
}

/** Devuelto sin Bizum (en mano, por transferencia…): no toca ningún movimiento. */
fun Store.settleShareManually(shareId: String) = update { d ->
    d.copy(sharedExpenses = d.sharedExpenses.map { if (it.id == shareId && !it.settled) it.copy(settledBy = SharedSpend.manual, settledAt = Store.now()) else it })
}

/** Deshace «devuelto»: el gasto vuelve a pendiente y el Bizum, a como estaba (si sigue marcado como devolución). */
fun Store.unsettleShare(shareId: String) = update { d ->
    val s = d.sharedExpenses.firstOrNull { it.id == shareId && it.settled } ?: return@update d
    d.copy(
        sharedExpenses = d.sharedExpenses.map { if (it.id == shareId) it.copy(settledBy = "", settledAt = 0, prevKind = "", prevCategory = "") else it },
        movements = d.movements.map { if (it.id == s.settledBy && it.kind == MoveKind.REFUND) it.copy(kind = s.prevKind, category = s.prevCategory.ifBlank { it.category }) else it },
    )
}

/** «No es esto»: ese Bizum no se vuelve a proponer para ese gasto. */
fun Store.rejectBizum(shareId: String, bizumId: String) = update { d ->
    val k = "$shareId|$bizumId"
    if (k in d.bizumRejected) d else d.copy(bizumRejected = (d.bizumRejected + k).takeLast(500))
}

/** Quita la marca «a medias» (si estaba devuelto con un Bizum, antes lo deshace). */
fun Store.removeShare(shareId: String) {
    unsettleShare(shareId)
    update { d -> d.copy(sharedExpenses = d.sharedExpenses.filterNot { it.id == shareId }) }
}
