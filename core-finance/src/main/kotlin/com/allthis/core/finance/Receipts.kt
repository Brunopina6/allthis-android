package com.allthis.core.finance

import com.allthis.core.common.text.TextNormalizer
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

enum class QtyUnit(val label: String) { UNIT("ud"), KG("kg"), L("l"); companion object { fun of(s: String?) = entries.firstOrNull { it.name == s } ?: UNIT } }

/** Línea de ticket. [quantityMilli]: 1 unidad = 1000; 0,532 kg = 532. */
data class ReceiptLine(
    val name: String,
    val quantityMilli: Long,
    val unit: QtyUnit,
    val unitPriceCents: Long?,
    val totalCents: Long,
    val discountCents: Long = 0,
)

data class ParsedReceipt(
    val merchant: String?,
    val dateTime: LocalDateTime?,
    val totalCents: Long?,
    val lines: List<ReceiptLine>,
    /** Suma de líneas − descuentos: si no coincide con el total, hay que revisar. */
    val linesTotalCents: Long,
) {
    val consistent get() = totalCents != null && totalCents == linesTotalCents
}

/**
 * Lectura de tickets a partir del texto del OCR. Heurística local para tickets españoles; el usuario siempre
 * confirma y corrige antes de guardar. No inventa nada: lo que no se lee queda vacío.
 */
object ReceiptParser {
    private val price = Regex("(-?\\d{1,4}[.,]\\d{2})\\s*(?:€|eur|[ABCDE*])?\\s*$", RegexOption.IGNORE_CASE)
    private val date = Regex("\\b(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2,4})\\b")
    private val time = Regex("\\b([01]?\\d|2[0-3]):([0-5]\\d)(?::[0-5]\\d)?\\b")
    private val weighed = Regex("(\\d+[.,]\\d{1,3})\\s*(kg|k|l)\\s*[x×*]\\s*(\\d+[.,]\\d{2})\\s*(?:€)?\\s*/\\s*(kg|k|l)", RegexOption.IGNORE_CASE)
    private val multi = Regex("^(\\d{1,3})\\s*[x×*]\\s*(\\d+[.,]\\d{2})", RegexOption.IGNORE_CASE)
    private val leadingQty = Regex("^(\\d{1,2})\\s+(?=\\D)")
    private val totalWords = Regex("^(total|importe total|total a pagar|total compra|a pagar|total eur|total \\(eur\\))\\b", RegexOption.IGNORE_CASE)
    private val skipWords = Regex(
        "\\b(subtotal|iva|base imponible|cuota|entregado|efectivo|cambio|tarjeta|visa|mastercard|n\\.?i\\.?f|cif|nif|telefono|tel|factura|simplificada|" +
            "gracias|atendido|caja|ticket|operacion|autorizacion|aut|terminal|comercio|devolucion|puntos|socio|club|saldo|articulos|copia|cliente)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val discountWords = Regex("\\b(dto|descuento|desc|promo|promocion|ahorro|2a unidad|oferta|rebaja|cupon)\\b", RegexOption.IGNORE_CASE)
    private val chains = listOf(
        "mercadona", "carrefour", "eroski", "lidl", "aldi", "dia", "alcampo", "hipercor", "bm", "consum", "caprabo", "ahorramas", "condis",
        "froiz", "gadis", "spar", "supercor", "masymas", "simply", "el corte ingles", "coviran",
    )

    fun parse(ocrText: String): ParsedReceipt {
        val lines = ocrText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val merchant = findMerchant(lines)
        val dt = findDateTime(lines)
        var total: Long? = null
        val items = mutableListOf<ReceiptLine>()
        var i = 0
        while (i < lines.size) {
            val raw = lines[i]
            val n = TextNormalizer.normalize(raw)
            if (totalWords.containsMatchIn(n)) {
                val p = price.find(raw)?.groupValues?.get(1) ?: lines.getOrNull(i + 1)?.let { price.find(it)?.groupValues?.get(1) }
                Money.parse(p ?: "")?.let { if (total == null || it > (total ?: 0)) total = it }
                i++; continue
            }
            val w = weighed.find(raw)
            if (w != null) {
                // «0,532 kg x 2,99 €/kg   1,59» (a veces el nombre está en la línea anterior)
                val qty = milli(w.groupValues[1])
                val unit = if (w.groupValues[2].lowercase().startsWith("l")) QtyUnit.L else QtyUnit.KG
                val unitPrice = Money.parse(w.groupValues[3])
                val tot = price.find(raw.substring(w.range.last + 1))?.groupValues?.get(1)?.let(Money::parse)
                    ?: unitPrice?.let { BigDecimal(it).multiply(BigDecimal(qty)).divide(BigDecimal(1000), 0, RoundingMode.HALF_UP).toLong() }
                val name = raw.substring(0, w.range.first).trim().ifEmpty {
                    items.lastOrNull()?.takeIf { it.unit == QtyUnit.UNIT && it.totalCents == 0L }?.name ?: lines.getOrNull(i - 1)?.takeIf { price.find(it) == null } ?: ""
                }
                if (tot != null && name.isNotBlank()) {
                    if (items.lastOrNull()?.let { it.name == name && it.totalCents == 0L } == true) items.removeAt(items.lastIndex)
                    items += ReceiptLine(cleanName(name), qty, unit, unitPrice, tot)
                }
                i++; continue
            }
            if (skipWords.containsMatchIn(n) || date.containsMatchIn(raw) && price.find(raw) == null) { i++; continue }
            val pm = price.find(raw)
            if (pm != null) {
                val amount = Money.parse(pm.groupValues[1]) ?: run { i++; continue }
                var name = raw.substring(0, pm.range.first).trim()
                if (discountWords.containsMatchIn(n) || amount < 0) {
                    val d = kotlin.math.abs(amount)
                    if (items.isNotEmpty()) {
                        val last = items.removeAt(items.lastIndex)
                        items += last.copy(discountCents = last.discountCents + d)
                    }
                    i++; continue
                }
                var qty = 1000L
                var unitPrice: Long? = null
                multi.find(name)?.let { m ->
                    qty = m.groupValues[1].toLong() * 1000
                    unitPrice = Money.parse(m.groupValues[2])
                    name = name.substring(m.range.last + 1).trim().ifEmpty { lines.getOrNull(i - 1) ?: "" }
                } ?: leadingQty.find(name)?.let { m ->
                    val q = m.groupValues[1].toLong()
                    if (q in 2..50) { qty = q * 1000; unitPrice = BigDecimal(amount).divide(BigDecimal(q), 0, RoundingMode.HALF_UP).toLong() }
                    name = name.substring(m.range.last + 1).trim()
                }
                if (name.isNotBlank() && name.any { it.isLetter() }) {
                    items += ReceiptLine(cleanName(name), qty, QtyUnit.UNIT, unitPrice ?: amount.takeIf { qty == 1000L }, amount)
                }
            }
            i++
        }
        val sum = items.sumOf { it.totalCents - it.discountCents }
        return ParsedReceipt(merchant, dt, total, items, sum)
    }

    private fun milli(s: String): Long = BigDecimal(s.replace(',', '.')).multiply(BigDecimal(1000)).setScale(0, RoundingMode.HALF_UP).toLong()

    private fun cleanName(s: String) = s.replace(Regex("\\s{2,}"), " ").trim().trim('*', '-', '.')

    private fun findMerchant(lines: List<String>): String? {
        val head = lines.take(8)
        for (l in head) {
            val n = TextNormalizer.normalize(l)
            chains.firstOrNull { c -> Regex("\\b${Regex.escape(c)}\\b").containsMatchIn(n) }?.let { return Merchants.display(l.take(40)) }
        }
        return head.firstOrNull { l -> l.count { it.isLetter() } >= 4 && !skipWords.containsMatchIn(TextNormalizer.normalize(l)) && price.find(l) == null }?.let { Merchants.display(it.take(40)) }
    }

    private fun findDateTime(lines: List<String>): LocalDateTime? {
        for (l in lines) {
            val m = date.find(l) ?: continue
            val d = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
            var y = m.groupValues[3].toInt(); if (y < 100) y += 2000
            val day = runCatching { LocalDate.of(y, mo, d) }.getOrNull() ?: continue
            val t = time.find(l) ?: lines.firstNotNullOfOrNull { time.find(it) }
            val lt = t?.let { runCatching { LocalTime.of(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }.getOrNull() } ?: LocalTime.NOON
            return day.atTime(lt)
        }
        return null
    }
}

/** Formato del envase leído del nombre: «LECHE ENTERA 1,5L», «ARROZ 1 KG», «AGUA 6X1,5L», «YOGUR 4X125G». */
data class PackSize(val grams: Long?, val millilitres: Long?)

object PriceMath {
    private val pack = Regex("(?:(\\d{1,2})\\s*[x×]\\s*)?(\\d+(?:[.,]\\d{1,3})?)\\s*(kg|kgs|g|gr|grs|l|lt|lts|litros?|ml|cl)\\b", RegexOption.IGNORE_CASE)

    fun productKey(name: String): String =
        TextNormalizer.words(name).filter { w -> w.length > 1 && !w.all(Char::isDigit) && !Regex("^\\d+(g|gr|kg|ml|cl|l|lt|x)$").matches(w) }.take(5).joinToString(" ")

    fun packSize(name: String): PackSize? {
        val m = pack.find(name) ?: return null
        val count = m.groupValues[1].toIntOrNull() ?: 1
        val v = BigDecimal(m.groupValues[2].replace(',', '.'))
        return when (m.groupValues[3].lowercase()) {
            "kg", "kgs" -> PackSize(v.multiply(BigDecimal(1000 * count)).toLong(), null)
            "g", "gr", "grs" -> PackSize(v.multiply(BigDecimal(count)).toLong(), null)
            "l", "lt", "lts", "litro", "litros" -> PackSize(null, v.multiply(BigDecimal(1000 * count)).toLong())
            "ml" -> PackSize(null, v.multiply(BigDecimal(count)).toLong())
            "cl" -> PackSize(null, v.multiply(BigDecimal(10 * count)).toLong())
            else -> null
        }
    }

    /**
     * Precio por kg o litro en céntimos, o null si no se puede saber (no se inventa).
     * Usa el peso vendido (productos a granel) o el formato del envase escrito en el nombre.
     */
    fun perStandardUnit(line: ReceiptLine): Pair<Long, QtyUnit>? {
        val paid = line.totalCents - line.discountCents
        if (line.unit != QtyUnit.UNIT && line.quantityMilli > 0) {
            return BigDecimal(paid).multiply(BigDecimal(1000)).divide(BigDecimal(line.quantityMilli), 0, RoundingMode.HALF_UP).toLong() to line.unit
        }
        val p = packSize(line.name) ?: return null
        val units = (line.quantityMilli / 1000).coerceAtLeast(1)
        return when {
            p.grams != null && p.grams > 0 -> BigDecimal(paid).multiply(BigDecimal(1000)).divide(BigDecimal(p.grams * units), 0, RoundingMode.HALF_UP).toLong() to QtyUnit.KG
            p.millilitres != null && p.millilitres > 0 -> BigDecimal(paid).multiply(BigDecimal(1000)).divide(BigDecimal(p.millilitres * units), 0, RoundingMode.HALF_UP).toLong() to QtyUnit.L
            else -> null
        }
    }

    /** Precio por unidad comprada (sin descuentos repartidos de forma inventada: se aplica el de su línea). */
    fun perItem(line: ReceiptLine): Long {
        val units = (line.quantityMilli / 1000).coerceAtLeast(1)
        return if (line.unit == QtyUnit.UNIT) (line.totalCents - line.discountCents) / units else line.totalCents - line.discountCents
    }
}

/** Observación de precio en un ticket confirmado. */
data class PriceObservation(val productKey: String, val productName: String, val store: String, val date: LocalDate, val unitPriceCents: Long, val perStandard: Pair<Long, QtyUnit>?)

data class StoreQuote(val store: String, val priceCents: Long, val date: LocalDate, val comparableByUnit: Boolean)

data class BasketEstimate(val store: String, val totalCents: Long, val covered: Int, val oldestDate: LocalDate)

object PriceComparator {
    /** Último precio observado en cada supermercado (con su fecha: un precio antiguo nunca se presenta como actual). */
    fun latestByStore(obs: List<PriceObservation>): List<StoreQuote> =
        obs.groupBy { it.store }.map { (store, l) ->
            val last = l.maxBy { it.date }
            val byUnit = last.perStandard
            StoreQuote(store, byUnit?.first ?: last.unitPriceCents, last.date, byUnit != null)
        }.sortedBy { it.priceCents }

    /**
     * Cesta más económica SOLO con productos que tengan precio en todos los supermercados comparados.
     * Devuelve vacío si hay menos de [minProducts] productos comparables (no sería una conclusión fiable).
     */
    fun cheapestBasket(byProduct: Map<String, List<PriceObservation>>, minProducts: Int = 3): List<BasketEstimate> {
        val stores = byProduct.values.flatMap { l -> l.map { it.store } }.toSet()
        if (stores.size < 2) return emptyList()
        val comparable = byProduct.filterValues { l -> l.map { it.store }.toSet().containsAll(stores) }
        if (comparable.size < minProducts) return emptyList()
        return stores.map { s ->
            val picks = comparable.values.map { l -> l.filter { it.store == s }.maxBy { it.date } }
            BasketEstimate(s, picks.sumOf { it.unitPriceCents }, picks.size, picks.minOf { it.date })
        }.sortedBy { it.totalCents }
    }
}
