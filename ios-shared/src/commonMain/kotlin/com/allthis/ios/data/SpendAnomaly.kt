package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

// Funciones nuevas de Finanzas (9-dic): gastos fuera de lo normal y subidas de precio de recibos y suscripciones.
// Solo cuentan los gastos que cuentan ([MoveKind.counts]) y nunca los de ejemplo. Es una marca para mirar, no cambia nada sola.

enum class FlagKind { MERCHANT, CATEGORY_WEEK, PRICE_RISE }

/**
 * Marca de algo fuera de lo normal. [key] sirve para descartarla ([AppData.anomalyDismissed]); [movementId], el gasto marcado;
 * [subId] y [newPriceCents], la suscripción cuyo precio se puede actualizar con un toque.
 */
data class SpendFlag(
    val key: String,
    val kind: FlagKind,
    val text: String,
    val date: String,
    val movementId: String? = null,
    val subId: String? = null,
    val newPriceCents: Long? = null,
)

object SpendAnomaly {
    /** Movimientos parecidos que hacen falta para saber qué es «lo normal». */
    const val MIN = 5
    /** Diferencia mínima para marcar un gasto (15 €) o una semana (20 €): así no se marcan cafés. */
    internal const val MIN_EXTRA_CENTS = 1_500L
    internal const val MIN_WEEK_EXTRA_CENTS = 2_000L
    /** Subida mínima de un recibo: 0,50 € y un 3 %. */
    internal const val MIN_RISE_CENTS = 50L
    internal const val MIN_RISE_PCT = 3

    fun eligible(m: Movement) = !m.income && MoveKind.counts(m) && !m.isDemo && m.kind != MoveKind.REFUND

    private fun median(l: List<Long>): Long = l.sorted().let { s -> if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2 }

    private fun times(cents: Long, normal: Long): String {
        val r = cents.toDouble() / normal
        return when {
            r < 2.5 -> "el doble"
            r < 3.5 -> "el triple"
            else -> "${kotlin.math.round(r).toLong()} veces"
        }
    }

    /**
     * Texto si un gasto de [cents] en el comercio [merchantKey] es al menos el doble de lo que suele gastar ahí (mediana de al menos
     * [MIN] gastos anteriores del último año) y 15 € más. Null si no hay historial suficiente o es normal.
     */
    fun merchantText(history: List<Movement>, merchantKey: String, display: String, cents: Long, date: String, exceptId: String? = null): String? {
        if (merchantKey.isBlank()) return null
        val from = Days.parse(date)?.plus(-365, DateTimeUnit.DAY)?.toString() ?: return null
        val prev = history.filter { eligible(it) && it.id != exceptId && it.date <= date && it.date >= from && SubDetect.keyOf(it) == merchantKey }
        if (prev.size < MIN) return null
        val normal = median(prev.map { it.cents })
        if (normal <= 0 || cents < normal * 2 || cents - normal < MIN_EXTRA_CENTS) return null
        return "$display ${Format.money(cents)}: ${times(cents, normal)} de lo que sueles gastar allí (unos ${Format.moneyShort(normal)})."
    }

    /** Marca de un gasto ya apuntado. */
    fun forMovement(d: AppData, m: Movement): SpendFlag? {
        if (!eligible(m)) return null
        val key = SubDetect.keyOf(m)
        val text = merchantText(d.movements, key, Merchant.display(FinMath.merchantOf(m)).take(40), m.cents, m.date, m.id) ?: return null
        return SpendFlag("m:${m.id}", FlagKind.MERCHANT, text, m.date, movementId = m.id)
    }

    /** Para la vista previa del extracto: lo que se marcaría al importarlo (comparado con lo ya apuntado). */
    fun forCandidate(d: AppData, concept: String, cents: Long, date: String): String? {
        if (cents >= 0) return null
        return merchantText(d.movements, Merchant.key(concept), Merchant.display(concept).take(40), -cents, date)
    }

    /**
     * Categorías con un gasto esta semana (lunes a [today]) de al menos el doble de lo normal (mediana de las 8 semanas anteriores,
     * con gasto en al menos [MIN] de ellas) y 20 € más. «Esta semana llevas 95 € en comida; lo normal son 40 €».
     */
    fun categoryWeek(d: AppData, today: LocalDate): List<SpendFlag> {
        val ws = ClockMath.weekStart(today)
        val l = d.movements.filter(::eligible)
        val now = l.filter { it.date >= ws.toString() && it.date <= today.toString() }.groupBy { it.category }
        return now.mapNotNull { (cat, cur) ->
            val weeks = (1..8).map { k ->
                val a = ws.plus(-7 * k, DateTimeUnit.DAY).toString(); val b = ws.plus(-7 * k + 6, DateTimeUnit.DAY).toString()
                l.filter { it.category == cat && it.date >= a && it.date <= b }
            }
            // Semanas con gasto (no compras): en lo que se gasta una semana sí y otra no, la mediana con las semanas a 0 € saldría a
            // la mitad y una semana normal parecería «el doble».
            if (weeks.count { it.isNotEmpty() } < MIN) return@mapNotNull null
            val normal = median(weeks.map { w -> w.sumOf { it.cents } })
            val sum = cur.sumOf { it.cents }
            if (normal <= 0 || sum < normal * 2 || sum - normal < MIN_WEEK_EXTRA_CENTS) null
            else SpendFlag("w:$cat:$ws", FlagKind.CATEGORY_WEEK, "Esta semana llevas ${Format.moneyShort(sum)} en ${cat.lowercase()}; lo normal son ${Format.moneyShort(normal)}.", today.toString())
        }.sortedByDescending { it.text }
    }

    /**
     * Subidas de precio: en cada suscripción y recibo habitual, el último cobro (de los últimos 62 días) frente a la mediana de los
     * anteriores (al menos 3) y, en las suscripciones, frente al precio guardado. «Movistar te cobra 4,50 € más que antes (+9 %)».
     */
    fun priceRises(d: AppData, today: LocalDate): List<SpendFlag> {
        val l = d.movements.filter(::eligible)
        val out = mutableListOf<SpendFlag>()
        val seen = mutableSetOf<String>()
        fun check(groupKey: String, name: String, charges: List<Movement>, sub: Rec?) {
            val sorted = charges.sortedBy { it.date }
            val last = sorted.lastOrNull() ?: return
            val lastDay = Days.parse(last.date) ?: return
            if (lastDay.daysUntil(today) !in 0..62) return
            val prev = sorted.dropLast(1).takeLast(6)
            val stored = sub?.amountCents?.takeIf { it > 0 }
            val base = when {
                prev.size >= 3 -> median(prev.map { it.cents })
                stored != null && !last.source.startsWith("sub:") -> stored
                else -> return
            }
            val diff = last.cents - base
            if (diff < MIN_RISE_CENTS || diff * 100 < base * MIN_RISE_PCT) return
            // Solo el cobro en el que sube: si el anterior ya era igual de caro, esa subida ya se marcó (la mediana sigue con el
            // precio viejo unos meses y cada cobro nuevo daría otra marca, que ni «Descartar» ni «Actualizar el precio» quitan).
            sorted.dropLast(1).lastOrNull()?.let { before ->
                val step = last.cents - before.cents
                if (step < MIN_RISE_CENTS || step * 100 < before.cents * MIN_RISE_PCT) return
            }
            val pct = FinMath.roundHalfUp(diff * 100, base)
            val against = if (prev.size >= 3) "que antes" else "que el precio que tienes apuntado"
            val canUpdate = sub != null && stored != last.cents
            out += SpendFlag("p:$groupKey:${last.date}", FlagKind.PRICE_RISE,
                "$name te cobra ${Format.money(diff)} más $against (+$pct %): ${Format.money(last.cents)} frente a ${Format.money(base)}.",
                last.date, movementId = last.id, subId = if (canUpdate) sub!!.id else null, newPriceCents = if (canUpdate) last.cents else null)
        }
        d.records.filter { it.kind == "subscription" && SubMath.counts(it) }.forEach { r ->
            val k = Merchant.key(r.title)
            val charges = l.filter { it.source.startsWith("sub:${r.id}:") || (k.isNotBlank() && SubDetect.keyOf(it) == k) }
            if (k.isNotBlank()) seen += "g:$k"
            check("s:${r.id}", r.title, charges, r)
        }
        ExpectedCharges.active(d, today).filter { !it.income && it.key !in seen }.forEach { c ->
            check(c.key, c.label, l.filter { ExpectedCharges.keyOf(it) == c.key }, null)
        }
        return out
    }

    /**
     * Marcas de un mes: los gastos raros de ese mes y las subidas cuyo último cobro es de ese mes; si es el mes en curso, también las
     * semanas raras. Sin las descartadas.
     */
    fun ofMonth(d: AppData, year: Int, month: Int, today: LocalDate): List<SpendFlag> {
        val prefix = "$year-${month.toString().padStart(2, '0')}"
        val current = today.year == year && today.month.ordinal + 1 == month
        val gone = d.anomalyDismissed.toSet()
        val merchants = d.movements.filter { it.date.startsWith(prefix) && eligible(it) }.mapNotNull { forMovement(d, it) }
        val rises = priceRises(d, today).filter { it.date.startsWith(prefix) }
        val weeks = if (current) categoryWeek(d, today) else emptyList()
        // Un cobro que ya sale como subida no se marca además como gasto raro.
        val riseIds = rises.mapNotNull { it.movementId }.toSet()
        return (rises + weeks + merchants.filter { it.movementId !in riseIds }).filter { it.key !in gone }
    }
}

/** Descarta una marca (no se vuelve a enseñar). No cambia ningún movimiento. */
fun Store.dismissSpendFlag(key: String) = update { d -> if (key in d.anomalyDismissed) d else d.copy(anomalyDismissed = (d.anomalyDismissed + key).takeLast(500)) }

/** «Actualizar el precio»: cambia el precio de la suscripción desde la fecha del cobro (queda en el historial) y quita la marca. */
fun Store.applySpendFlagPrice(f: SpendFlag) {
    val id = f.subId ?: return
    val cents = f.newPriceCents ?: return
    changeSubPrice(id, cents, f.date)
    dismissSpendFlag(f.key)
}
