package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus

// «Dónde puedes recortar» (10-dic, encargo de la captura de gastos): en qué se gasta más y menos (por categoría y por comercio, el
// mes en curso frente a la media de los 3 anteriores), suscripciones caras o que se solapan, subidas de precio, comercios donde el
// gasto crece, pequeños gastos que suman mucho, lo fuera de lo normal y la previsión del mes. Todo en el iPhone, con los gastos
// capturados ya dentro y sin los de ejemplo. Los ahorros son estimaciones al mes.

/** Una barra: lo de este mes (hasta hoy) y la media mensual de los meses anteriores con gasto (null si no hay). */
data class CutBar(val key: String, val now: Long, val avg: Long?, val count: Int = 0)

/** Tipos de propuesta. */
enum class CutKind { SUB_EXPENSIVE, SUB_OVERLAP, PRICE_RISE, MERCHANT_UP, SMALL_REPEATED, UNUSUAL, PACE }

/**
 * Una propuesta de recorte con el ahorro estimado al mes ([savingCents] 0 = solo para revisar). [group]: lo que recorta (un
 * comercio, una suscripción…); dos propuestas del mismo grupo hablan del mismo dinero y en el total cuenta solo la mayor.
 */
data class CutTip(val key: String, val kind: CutKind, val title: String, val text: String, val savingCents: Long, val group: String = key)

data class SpendCutReport(
    val from: LocalDate,
    val today: LocalDate,
    val categories: List<CutBar>,
    val merchants: List<CutBar>,
    /** Categorías con gasto este mes, de menos a más (en qué gastas menos). */
    val least: List<CutBar>,
    val tips: List<CutTip>,
    /** Meses anteriores con gasto que entran en la media (0 a 3). */
    val monthsBack: Int,
    /** Gastos de este mes que llegaron solos (captura automática). */
    val captured: Int,
) {
    /**
     * Ahorro al mes sin contar dos veces el mismo dinero (revisión del 10-dic): de cada grupo (un comercio, una suscripción) solo la
     * propuesta mayor, y sin la previsión del mes ([CutKind.PACE]), que ya incluye todos esos gastos.
     */
    val totalSaving: Long get() = tips.filter { it.kind != CutKind.PACE && it.savingCents > 0 }.groupBy { it.group }.values.sumOf { l -> l.maxOf { it.savingCents } }
    /** Lo que la previsión del mes pasa de tu media (se enseña aparte, no se suma a [totalSaving]); 0 si no la pasa. */
    val paceSaving: Long get() = tips.firstOrNull { it.kind == CutKind.PACE }?.savingCents ?: 0
}

object SpendCuts {
    internal const val MONTHS_BACK = 3
    /** Suscripción «cara»: desde 15 € al mes. */
    internal const val EXPENSIVE_SUB_CENTS = 1_500L
    /** Comercio que crece: un 30 % y 10 € más que su media. */
    internal const val GROWTH_PCT = 30
    internal const val GROWTH_MIN_CENTS = 1_000L
    /** Pequeños gastos: hasta 8 € y al menos 6 veces en 30 días. */
    internal const val SMALL_CENTS = 800L
    internal const val SMALL_MIN_TIMES = 6

    /** Plataformas que se solapan (si pagas varias del mismo grupo, con una suele bastar). */
    private val overlap = listOf(
        "vídeo" to listOf("netflix", "hbo", "max", "disney", "prime video", "amazon prime", "filmin", "movistar plus", "dazn", "skyshowtime", "apple tv", "atresplayer", "rakuten"),
        "música" to listOf("spotify", "apple music", "youtube music", "youtube premium", "amazon music", "tidal", "deezer"),
        "nube" to listOf("icloud", "google one", "dropbox", "onedrive", "microsoft 365", "mega"),
    )

    private fun counted(m: Movement) = !m.isDemo && !m.income && MoveKind.counts(m) && m.kind != MoveKind.REFUND

    private fun refunds(ms: List<Movement>, from: LocalDate, to: LocalDate) =
        ms.filter { !it.isDemo && it.income && it.kind == MoveKind.REFUND && MoveKind.counts(it) && it.date >= from.toString() && it.date <= to.toString() }

    private fun monthStart(d: LocalDate) = LocalDate(d.year, d.month, 1)

    fun build(d: AppData, today: LocalDate): SpendCutReport {
        val from = monthStart(today)
        val ms = d.movements.filter { !it.isDemo }
        val now = ms.filter { counted(it) && it.date >= from.toString() && it.date <= today.toString() }
        // Meses anteriores completos con algún gasto.
        val prev = (1..MONTHS_BACK).map { i ->
            val s = from.minus(i, DateTimeUnit.MONTH)
            val e = s.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)
            ms.filter { counted(it) && it.date >= s.toString() && it.date <= e.toString() } to (s to e)
        }.filter { it.first.isNotEmpty() }
        val n = prev.size
        val refundsNow = refunds(ms, from, today)

        fun catNet(l: List<Movement>, refunds: List<Movement>) = l.groupBy { it.category }.mapValues { (c, x) ->
            (x.sumOf { it.cents } - refunds.filter { it.category == c }.sumOf { it.cents }).coerceAtLeast(0)
        }
        val catNow = catNet(now, refundsNow)
        val catAvg = if (n == 0) emptyMap() else prev.flatMap { (l, r) -> catNet(l, refunds(ms, r.first, r.second)).entries }
            .groupBy({ it.key }, { it.value }).mapValues { it.value.sum() / n }
        val categories = (catNow.keys + catAvg.keys).map { k -> CutBar(k, catNow[k] ?: 0, catAvg[k], now.count { it.category == k }) }
            .filter { it.now > 0 || (it.avg ?: 0) > 0 }.sortedWith(compareByDescending<CutBar> { it.now }.thenByDescending { it.avg ?: 0 })

        fun mKey(m: Movement) = Merchant.statsKey(FinMath.merchantOf(m))
        val names = (now + prev.flatMap { it.first }).filter { mKey(it).isNotEmpty() }.groupBy(::mKey).mapValues { Merchant.display(FinMath.merchantOf(it.value.first())) }
        val merNow = now.filter { mKey(it).isNotEmpty() }.groupBy(::mKey)
        val merAvg = if (n == 0) emptyMap() else prev.flatMap { it.first }.filter { mKey(it).isNotEmpty() }.groupBy(::mKey).mapValues { it.value.sumOf { m -> m.cents } / n }
        val merchants = merNow.map { (k, l) -> CutBar(names[k] ?: k, l.sumOf { it.cents }, merAvg[k], l.size) }.sortedByDescending { it.now }.take(8)

        val least = categories.filter { it.now > 0 }.sortedBy { it.now }.take(3)

        val tips = mutableListOf<CutTip>()
        // Suscripciones que se solapan y las caras.
        val subs = d.records.filter { it.kind == "subscription" && SubMath.counts(it) && (it.amountCents ?: 0) > 0 }
        val overlapped = mutableSetOf<String>()
        subs.groupBy { Merchant.key(it.title).ifBlank { Norm.text(it.title) } }.filter { it.key.isNotBlank() && it.value.size > 1 }.forEach { (_, l) ->
            val sorted = l.sortedByDescending { Subs.monthly(it) }
            overlapped += l.map { it.id }
            tips += CutTip("dup:${sorted.first().id}", CutKind.SUB_OVERLAP, "Suscripción repetida",
                "Tienes ${l.size} suscripciones de «${sorted.first().title}». Si sobra alguna, ahorras ${Format.money(sorted.drop(1).sumOf { Subs.monthly(it) })} al mes.",
                sorted.drop(1).sumOf { Subs.monthly(it) })
        }
        overlap.forEach { (group, words) ->
            val l = subs.filter { s -> s.id !in overlapped && words.any { w -> " ${Norm.text(s.title)} ".contains(" ${Norm.text(w)} ") } }
            if (l.size < 2) return@forEach
            val sorted = l.sortedByDescending { Subs.monthly(it) }
            overlapped += l.map { it.id }
            val save = sorted.drop(1).sumOf { Subs.monthly(it) }
            tips += CutTip("solape:$group", CutKind.SUB_OVERLAP, "Varias plataformas de $group",
                "Pagas ${l.size} de $group (${sorted.joinToString(", ") { it.title }}): ${Format.money(l.sumOf { Subs.monthly(it) })} al mes. Quedarte con una ahorra unos ${Format.money(save)} al mes.", save)
        }
        subs.filter { it.id !in overlapped && Subs.monthly(it) >= EXPENSIVE_SUB_CENTS }.sortedByDescending { Subs.monthly(it) }.take(3).forEach { s ->
            tips += CutTip("cara:${s.id}", CutKind.SUB_EXPENSIVE, "Suscripción cara",
                "${s.title}: ${Format.money(Subs.monthly(s))} al mes (${Format.money(SubMath.yearly(s))} al año). AllThis no sabe cuánto la usas: si apenas la usas, darte de baja ahorra eso.",
                Subs.monthly(s), group = "comercio:" + Merchant.statsKey(s.title).ifBlank { s.id })
        }
        // Subidas de precio (las de la tanda anterior, sin las descartadas).
        SpendAnomaly.priceRises(d, today).filter { it.key !in d.anomalyDismissed }.take(4).forEach { f ->
            tips += CutTip(f.key, CutKind.PRICE_RISE, "Ha subido de precio", f.text + " Revisa si te compensa otra tarifa.", 0)
        }
        // Comercios donde el gasto crece frente a su media.
        if (n > 0) merNow.forEach { (k, l) ->
            val sum = l.sumOf { it.cents }
            val avg = merAvg[k] ?: return@forEach
            if (avg <= 0 || sum - avg < GROWTH_MIN_CENTS || (sum - avg) * 100 < avg * GROWTH_PCT) return@forEach
            val pct = FinMath.roundHalfUp((sum - avg) * 100, avg)
            tips += CutTip("sube:$k", CutKind.MERCHANT_UP, "Gastas más en ${names[k] ?: k}",
                "Este mes llevas ${Format.money(sum)} en ${names[k] ?: k}, un $pct % más que tu media (${Format.money(avg)}). Volver a tu media ahorra ${Format.money(sum - avg)}.", sum - avg,
                group = "comercio:$k")
        }
        // Pequeños gastos repetidos (últimos 30 días).
        val since = today.minus(30, DateTimeUnit.DAY).toString()
        ms.filter { counted(it) && it.date > since && it.date <= today.toString() && it.cents <= SMALL_CENTS && mKey(it).isNotEmpty() }
            .groupBy(::mKey).filter { it.value.size >= SMALL_MIN_TIMES }.forEach { (k, l) ->
                val sum = l.sumOf { it.cents }
                tips += CutTip("poco:$k", CutKind.SMALL_REPEATED, "Pequeños gastos que suman",
                    "${l.size} veces en ${names[k] ?: k} en 30 días: ${Format.money(sum)}. La mitad de veces ahorraría unos ${Format.money(sum / 2)} al mes.", sum / 2,
                    group = "comercio:$k")
            }
        // Gastos fuera de lo normal de este mes (solo para revisar).
        SpendAnomaly.ofMonth(d, today.year, today.month.ordinal + 1, today).filter { it.kind != FlagKind.PRICE_RISE }.take(3).forEach { f ->
            tips += CutTip(f.key, CutKind.UNUSUAL, "Fuera de lo normal", f.text, 0)
        }
        // Previsión del mes.
        runCatching { Forecast.build(d, today).pace }.getOrNull()?.let { p ->
            if (p.over && p.average != null) tips += CutTip("ritmo", CutKind.PACE, "Previsión de fin de mes",
                "A este ritmo acabarás el mes en unos ${Format.moneyShort(p.projected)}; tu media es ${Format.moneyShort(p.average)}. Si vuelves a tu ritmo, ahorras unos ${Format.moneyShort(p.projected - p.average)}.",
                p.projected - p.average)
        }
        val captured = now.count { it.source.startsWith(CaptureMatch.PREFIX) }
        return SpendCutReport(from, today, categories, merchants, least, tips.sortedByDescending { it.savingCents }, n, captured)
    }

    /** «+12 %» / «−8 %» frente a la media, o null sin media. */
    fun change(b: CutBar): String? {
        val avg = b.avg ?: return null
        if (avg <= 0) return null
        val pct = FinMath.roundHalfUp((b.now - avg) * 100, avg)
        return if (pct >= 0) "+$pct %" else "−${-pct} %"
    }

    /** Días que van de mes (para decir «en 10 días» junto a la media de un mes entero). */
    fun daysIn(r: SpendCutReport): Int = r.from.daysUntil(r.today) + 1
}
