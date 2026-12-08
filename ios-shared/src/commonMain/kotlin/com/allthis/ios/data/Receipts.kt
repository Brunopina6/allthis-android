package com.allthis.ios.data

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.math.abs

/**
 * Tiques de compra en iPhone: la misma lectura que Android (`ReceiptParser` y `PriceMath` de `core-finance`) pasada a Kotlin común.
 * Heurística local para tiques españoles; la persona siempre revisa y corrige antes de guardar. No inventa nada: lo que no se lee queda vacío.
 */
enum class QtyUnit(val label: String) { UNIT("ud"), KG("kg"), L("l") }

/** Línea de tique. [quantityMilli]: 1 unidad = 1000; 0,532 kg = 532. */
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
    /** AAAA-MM-DD. */
    val date: String?,
    /** HH:MM. */
    val time: String?,
    val totalCents: Long?,
    val lines: List<ReceiptLine>,
    /** Suma de líneas − descuentos: si no coincide con el total, hay que revisar. */
    val linesTotalCents: Long,
    /** NIF o CIF del comercio, si aparece. */
    val nif: String? = null,
) {
    val consistent get() = totalCents != null && totalCents == linesTotalCents
    val foundAnything get() = merchant != null || date != null || totalCents != null || lines.isNotEmpty()
}

object ReceiptParser {
    // Importe al final de la línea: «1,25», «1.234,56», «12,50 €», «3,10 A» (letra del IVA).
    private val price = Regex("(-?(?:\\d{1,3}(?:\\.\\d{3})+|\\d{1,4})[.,]\\d{2})\\s*(?:€|eur|[ABCDE*])?\\s*$", RegexOption.IGNORE_CASE)
    private val date = Regex("\\b(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2,4})\\b")
    private val isoDate = Regex("\\b(\\d{4})-(\\d{1,2})-(\\d{1,2})\\b")
    private val time = Regex("\\b([01]?\\d|2[0-3]):([0-5]\\d)(?::[0-5]\\d)?\\b")
    private val weighed = Regex("(\\d+[.,]\\d{1,3})\\s*(kg|k|l)\\s*[x×*]\\s*(\\d+[.,]\\d{2})\\s*(?:€)?\\s*/\\s*(kg|k|l)", RegexOption.IGNORE_CASE)
    private val multi = Regex("^(\\d{1,3})\\s*[x×*]\\s*(\\d+[.,]\\d{2})", RegexOption.IGNORE_CASE)
    private val leadingQty = Regex("^(\\d{1,2})\\s+(?=\\D)")
    private val totalWords = Regex("^(total|importe total|total a pagar|total compra|a pagar|total eur|total \\(eur\\))\\b", RegexOption.IGNORE_CASE)
    private val skipWords = Regex(
        "\\b(subtotal|iva|base imponible|cuota|entregado|efectivo|cambio|tarjeta|visa|mastercard|n\\.?i\\.?f|cif|nif|telefono|tel|factura|simplificada|" +
            "gracias|atendido|caja|ticket|tique|operacion|autorizacion|aut|terminal|comercio|devolucion|puntos|socio|club|saldo|articulos|copia|cliente)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val discountWords = Regex("\\b(dto|descuento|desc|promo|promocion|ahorro|2a unidad|oferta|rebaja|cupon)\\b", RegexOption.IGNORE_CASE)
    private val nifRegex = Regex("\\b(?:N\\.?I\\.?F\\.?|C\\.?I\\.?F\\.?)\\s*[:.]?\\s*([A-HJNPQRSUVW]-?\\d{7}[0-9A-J]|\\d{8}-?[A-Z]|[XYZ]-?\\d{7}-?[A-Z])\\b", RegexOption.IGNORE_CASE)
    private val chains = listOf(
        "mercadona", "carrefour", "eroski", "lidl", "aldi", "dia", "alcampo", "hipercor", "bm", "consum", "caprabo", "ahorramas", "condis",
        "froiz", "gadis", "spar", "supercor", "masymas", "simply", "el corte ingles", "coviran", "bonpreu", "family cash", "hiperdino",
    )

    fun parse(ocrText: String): ParsedReceipt {
        // El OCR de un tique grande puede traer mucho texto: se lee como mucho lo razonable.
        val lines = ocrText.take(40_000).lines().map { it.trim() }.filter { it.isNotEmpty() }.take(600)
        val merchant = findMerchant(lines)
        val (day, hour) = findDateTime(lines)
        var total: Long? = null
        val items = mutableListOf<ReceiptLine>()
        var i = 0
        while (i < lines.size) {
            val raw = lines[i]
            val n = TextNorm.normalize(raw)
            if (totalWords.containsMatchIn(n)) {
                val p = price.find(raw)?.groupValues?.get(1) ?: lines.getOrNull(i + 1)?.let { price.find(it)?.groupValues?.get(1) }
                money(p)?.let { if (it > 0 && (total == null || it > (total ?: 0))) total = it }
                i++; continue
            }
            val w = weighed.find(raw)
            if (w != null) {
                // «0,532 kg x 2,99 €/kg   1,59» (a veces el nombre está en la línea anterior)
                val qty = milli(w.groupValues[1])
                val unit = if (w.groupValues[2].lowercase().startsWith("l")) QtyUnit.L else QtyUnit.KG
                val unitPrice = money(w.groupValues[3])
                val tot = price.find(raw.substring(w.range.last + 1))?.groupValues?.get(1)?.let(::money)
                    ?: unitPrice?.let { divRound(it * qty, 1000) }
                val name = raw.substring(0, w.range.first).trim().ifEmpty {
                    items.lastOrNull()?.takeIf { it.unit == QtyUnit.UNIT && it.totalCents == 0L }?.name ?: lines.getOrNull(i - 1)?.takeIf { price.find(it) == null } ?: ""
                }
                if (tot != null && name.isNotBlank()) {
                    if (items.lastOrNull()?.let { it.name == name && it.totalCents == 0L } == true) items.removeAt(items.lastIndex)
                    items += ReceiptLine(cleanName(name), qty, unit, unitPrice, tot)
                }
                i++; continue
            }
            if (skipWords.containsMatchIn(n) || (date.containsMatchIn(raw) || isoDate.containsMatchIn(raw)) && price.find(raw) == null) { i++; continue }
            val pm = price.find(raw)
            if (pm != null) {
                val amount = money(pm.groupValues[1]) ?: run { i++; continue }
                var name = raw.substring(0, pm.range.first).trim()
                if (discountWords.containsMatchIn(n) || amount < 0) {
                    val d = abs(amount)
                    if (items.isNotEmpty()) {
                        val last = items.removeAt(items.lastIndex)
                        items += last.copy(discountCents = last.discountCents + d)
                    }
                    i++; continue
                }
                var qty = 1000L
                var unitPrice: Long? = null
                val m1 = multi.find(name)
                if (m1 != null) {
                    qty = m1.groupValues[1].toLong() * 1000
                    unitPrice = money(m1.groupValues[2])
                    name = name.substring(m1.range.last + 1).trim().ifEmpty { lines.getOrNull(i - 1) ?: "" }
                } else leadingQty.find(name)?.let { m ->
                    val q = m.groupValues[1].toLong()
                    if (q in 2..50) { qty = q * 1000; unitPrice = divRound(amount, q) }
                    name = name.substring(m.range.last + 1).trim()
                }
                if (name.isNotBlank() && name.any { it.isLetter() }) {
                    items += ReceiptLine(cleanName(name), qty, QtyUnit.UNIT, unitPrice ?: amount.takeIf { qty == 1000L }, amount)
                }
            }
            i++
        }
        val sum = items.sumOf { it.totalCents - it.discountCents }
        val nif = lines.take(15).firstNotNullOfOrNull { nifRegex.find(it)?.groupValues?.get(1)?.replace("-", "")?.uppercase() }
        return ParsedReceipt(merchant, day, hour, total, items, sum, nif)
    }

    /** Céntimos con signo de un importe ya recortado por la expresión regular. */
    private fun money(s: String?): Long? = s?.let { BankCsv.amount(it) }

    /** «0,532» → 532 milésimas (redondeo a la mitad hacia arriba). */
    internal fun milli(s: String): Long {
        val t = s.replace(',', '.')
        val int = t.substringBefore('.').ifEmpty { "0" }.toLong()
        val frac = t.substringAfter('.', "")
        val f3 = (frac + "000").take(3).toLong()
        val up = if (frac.length > 3 && frac[3] >= '5') 1 else 0
        return int * 1000 + f3 + up
    }

    private fun cleanName(s: String) = s.replace(Regex("\\s{2,}"), " ").trim().trim('*', '-', '.').take(80)

    private fun findMerchant(lines: List<String>): String? {
        val head = lines.take(8)
        for (l in head) {
            val n = TextNorm.normalize(l)
            if (chains.any { c -> Regex("\\b${Regex.escape(c)}\\b").containsMatchIn(n) }) return Merchant.display(l.take(40))
        }
        return head.firstOrNull { l -> l.count { it.isLetter() } >= 4 && !skipWords.containsMatchIn(TextNorm.normalize(l)) && price.find(l) == null && !date.containsMatchIn(l) }
            ?.let { Merchant.display(it.take(40)) }
    }

    private fun findDateTime(lines: List<String>): Pair<String?, String?> {
        for (l in lines) {
            val day = date.find(l)?.let { m ->
                var y = m.groupValues[3].toInt(); if (y < 100) y += 2000
                runCatching { LocalDate(y, m.groupValues[2].toInt(), m.groupValues[1].toInt()) }.getOrNull()
            } ?: isoDate.find(l)?.let { m -> runCatching { LocalDate(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.getOrNull() }
            ?: continue
            val t = time.find(l) ?: lines.firstNotNullOfOrNull { time.find(it) }
            val hm = t?.let { "${it.groupValues[1].padStart(2, '0')}:${it.groupValues[2]}" }
            return day.toString() to hm
        }
        return null to null
    }
}

/** División con redondeo a la mitad (alejándose de cero). */
internal fun divRound(a: Long, b: Long): Long {
    if (b == 0L) return 0
    val neg = (a < 0) != (b < 0)
    val q = (abs(a) * 2 + abs(b)) / (abs(b) * 2)
    return if (neg) -q else q
}

/** Formato del envase leído del nombre: «LECHE ENTERA 1,5L», «ARROZ 1 KG», «AGUA 6X1,5L», «YOGUR 4X125G». */
data class PackSize(val grams: Long?, val millilitres: Long?)

object PriceMath {
    private val pack = Regex("(?:(\\d{1,2})\\s*[x×]\\s*)?(\\d+(?:[.,]\\d{1,3})?)\\s*(kg|kgs|g|gr|grs|l|lt|lts|litros?|ml|cl)\\b", RegexOption.IGNORE_CASE)
    private val sizeWord = Regex("^\\d+(g|gr|kg|ml|cl|l|lt|x)$")

    fun productKey(name: String): String = TextNorm.words(name).filter { w -> w.length > 1 && !w.all(Char::isDigit) && !sizeWord.matches(w) }.take(5).joinToString(" ")

    /** Cantidad decimal en milésimas: «1,5» → 1500. */
    private fun thousandths(s: String): Long = ReceiptParser.milli(s)

    fun packSize(name: String): PackSize? {
        val m = pack.find(name) ?: return null
        val count = m.groupValues[1].toIntOrNull() ?: 1
        val v = thousandths(m.groupValues[2]) // valor × 1000
        return when (m.groupValues[3].lowercase()) {
            "kg", "kgs" -> PackSize(v * count, null)
            "g", "gr", "grs" -> PackSize(v * count / 1000, null)
            "l", "lt", "lts", "litro", "litros" -> PackSize(null, v * count)
            "ml" -> PackSize(null, v * count / 1000)
            "cl" -> PackSize(null, v * count / 100)
            else -> null
        }
    }

    /** Precio por kg o litro en céntimos, o null si no se puede saber (no se inventa). */
    fun perStandardUnit(line: ReceiptLine): Pair<Long, QtyUnit>? {
        val paid = line.totalCents - line.discountCents
        if (line.unit != QtyUnit.UNIT && line.quantityMilli > 0) return divRound(paid * 1000, line.quantityMilli) to line.unit
        val p = packSize(line.name) ?: return null
        val units = (line.quantityMilli / 1000).coerceAtLeast(1)
        return when {
            p.grams != null && p.grams > 0 -> divRound(paid * 1000, p.grams * units) to QtyUnit.KG
            p.millilitres != null && p.millilitres > 0 -> divRound(paid * 1000, p.millilitres * units) to QtyUnit.L
            else -> null
        }
    }

    /** Precio por unidad comprada (el descuento de su línea incluido). */
    fun perItem(line: ReceiptLine): Long {
        val units = (line.quantityMilli / 1000).coerceAtLeast(1)
        return if (line.unit == QtyUnit.UNIT) (line.totalCents - line.discountCents) / units else line.totalCents - line.discountCents
    }
}

/** Precio visto en un tique confirmado (historial de precios por producto y tienda). */
@Serializable
data class PricePoint(
    val key: String,
    val name: String,
    val store: String,
    /** AAAA-MM-DD. */
    val date: String,
    /** Precio por unidad comprada, en céntimos. */
    val cents: Long,
    /** Precio por kg o litro, si se sabe. */
    val perUnitCents: Long? = null,
    /** «kg» o «l». */
    val unit: String = "",
    /** Movimiento de Finanzas del tique. */
    val movementId: String = "",
)

data class StoreQuote(val store: String, val cents: Long, val date: String, val byUnit: Boolean)

data class BasketEstimate(val store: String, val totalCents: Long, val covered: Int, val oldestDate: String)

object PriceHistory {
    fun points(lines: List<ReceiptLine>, store: String, date: String, movementId: String): List<PricePoint> = lines.mapNotNull { l ->
        val key = PriceMath.productKey(l.name).ifBlank { return@mapNotNull null }
        val per = PriceMath.perStandardUnit(l)
        PricePoint(key, l.name, store.trim(), date, PriceMath.perItem(l), per?.first, per?.second?.label.orEmpty(), movementId)
    }

    /** Último precio de cada tienda para un producto (con su fecha: uno antiguo nunca se presenta como actual). */
    fun latestByStore(points: List<PricePoint>, key: String): List<StoreQuote> =
        points.filter { it.key == key }.groupBy { it.store }.map { (s, l) ->
            val last = l.maxBy { it.date }
            StoreQuote(s, last.perUnitCents ?: last.cents, last.date, last.perUnitCents != null)
        }.sortedBy { it.cents }

    /**
     * Cesta más económica (Android `PriceComparator.cheapestBasket`): SOLO productos con precio en todas las tiendas
     * comparadas, con el último precio de cada una. Vacía si hay menos de [minProducts] productos comparables o una sola tienda.
     */
    fun cheapestBasket(points: List<PricePoint>, minProducts: Int = 3): List<BasketEstimate> {
        val byProduct = points.groupBy { it.key }
        val stores = points.map { it.store }.toSet()
        if (stores.size < 2) return emptyList()
        val comparable = byProduct.filterValues { l -> l.map { it.store }.toSet().containsAll(stores) }
        if (comparable.size < minProducts) return emptyList()
        return stores.map { s ->
            val picks = comparable.values.map { l -> l.filter { it.store == s }.maxBy { it.date } }
            BasketEstimate(s, picks.sumOf { it.cents }, picks.size, picks.minOf { it.date })
        }.sortedBy { it.totalCents }
    }

    /** Productos con más de una compra o más de una tienda, los más recientes primero. */
    fun products(points: List<PricePoint>): List<Pair<String, String>> =
        points.groupBy { it.key }.entries.sortedByDescending { e -> e.value.maxOf { it.date } }.map { it.key to it.value.maxBy { p -> p.date }.name }
}
