package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/*
 * Revisión de Compras y Pedidos frente a Android (8-dic-2026, docs/IOS_SHOPPING_REVIEW.md).
 * Lógica pura, probada en escritorio: texto libre a productos (`ShoppingText` de core-shopping), «Quizá necesites» por
 * frecuencia (`ShoppingSuggestions`), coste estimado con tus precios (`ShoppingEstimate`), productos del último tique,
 * pedidos con los estados, plazos y avisos de Android (`OrderStatus`, `Deadlines` de core-organize y `OrderRepository`)
 * y garantías de pedidos e inventario. Los datos nuevos van en campos con valor por defecto o en `Rec.extra`.
 */

/** Producto escrito a mano: nombre y cantidad («2 kg»). */
data class ParsedItem(val name: String, val quantity: String)

/** Texto libre a productos, igual que `ShoppingText` de Android. */
object ShopText {
    private val leadingQty = Regex("^(\\d+(?:[.,]\\d+)?)\\s*(kg|g|gr|l|lt|litros?|ml|uds?|unidades?|paquetes?|latas?|botellas?|docenas?|x)?\\s+(?:de\\s+)?(.+)$", RegexOption.IGNORE_CASE)
    private val trailingQty = Regex("^(.+?)\\s*(?:x\\s*(\\d+)|(\\d+)\\s*(?:uds?|unidades?))$", RegexOption.IGNORE_CASE)

    /** «2 kg de manzanas» → (Manzanas, 2 kg); «leche x3» → (Leche, 3); «pan» → (Pan, ""). */
    fun parse(input: String): ParsedItem? {
        val t = input.trim().trimEnd('.', ',', ';')
        if (t.isBlank()) return null
        leadingQty.matchEntire(t)?.let { m ->
            val unit = m.groupValues[2].lowercase().let { if (it == "x") "" else it }
            return ParsedItem(cap(m.groupValues[3]), listOf(m.groupValues[1], unit).filter { it.isNotBlank() }.joinToString(" "))
        }
        trailingQty.matchEntire(t)?.let { m -> return ParsedItem(cap(m.groupValues[1]), m.groupValues[2].ifBlank { m.groupValues[3] }) }
        return ParsedItem(cap(t), "")
    }

    /** Varias cosas de una vez: «leche, pan y 2 kg de manzanas» o una por línea. */
    fun parseMany(input: String): List<ParsedItem> =
        input.split('\n', ',', ';').flatMap { it.split(Regex("\\s+y\\s+")) }.mapNotNull(::parse).distinctBy { key(it.name) }

    /** Clave del producto (sin tamaños ni plurales): «Manzanas» y «manzana» son lo mismo. */
    fun key(name: String): String = PriceMath.productKey(name).ifBlank { TextNorm.normalize(name) }.let(::singular)

    private fun singular(k: String) = k.split(' ').joinToString(" ") { w ->
        when {
            w.length > 4 && w.endsWith("es") && !w.endsWith("ses") -> w.dropLast(2).let { if (it.endsWith("on") || it.endsWith("or") || it.endsWith("al")) it else w.dropLast(1) }
            w.length > 3 && w.endsWith("s") -> w.dropLast(1)
            else -> w
        }
    }

    private fun cap(s: String) = s.trim().replaceFirstChar { it.uppercase() }

    /** ¿Esta línea de tique es este producto? (misma clave o todas sus palabras al principio de alguna de la línea). */
    fun sameProduct(listKey: String, lineKey: String): Boolean {
        val words = listKey.split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return false
        return lineKey == listKey || words.all { w -> lineKey.split(' ').any { it.startsWith(w) } }
    }
}

/** «Quizá necesites»: lo que compras cada cierto tiempo (`ShoppingSuggestions` de Android). Solo se sugiere: nunca se añade solo. */
object ShopSuggest {
    data class Purchase(val key: String, val name: String, val date: LocalDate)
    data class Suggestion(val key: String, val name: String, val everyDays: Int, val lastBought: LocalDate, val dueOn: LocalDate)

    /** Productos comprados al menos 3 veces con una frecuencia estable (mediana ≤ 60 días) cuya próxima compra ya llegó y que no están en la lista. */
    fun suggest(history: List<Purchase>, onList: Set<String>, today: LocalDate, max: Int = 8): List<Suggestion> =
        history.groupBy { it.key }.mapNotNull { (key, list) ->
            if (key in onList || key.isBlank()) return@mapNotNull null
            val dates = list.map { it.date }.distinct().sorted()
            if (dates.size < 3) return@mapNotNull null
            val gaps = dates.zipWithNext { a, b -> a.daysUntil(b) }.filter { it > 0 }
            if (gaps.isEmpty()) return@mapNotNull null
            val median = gaps.sorted()[gaps.size / 2]
            if (median > 60) return@mapNotNull null
            val due = dates.last().plus(median, DateTimeUnit.DAY)
            if (due > today) return@mapNotNull null
            Suggestion(key, list.maxBy { it.date }.name, median, dates.last(), due)
        }.sortedBy { it.dueOn }.take(max)

    /** Historial de compras: lo marcado como comprado en la lista y las líneas de tus tiques. */
    fun history(d: AppData): List<Purchase> =
        d.shopHistory.flatMap { h -> h.dates.mapNotNull { Days.parse(it) }.map { Purchase(ShopText.key(h.name), h.name, it) } } +
            d.prices.mapNotNull { p -> Days.parse(p.date)?.let { Purchase(ShopText.key(p.name), p.name.lowercase().replaceFirstChar { c -> c.uppercase() }, it) } }

    fun forList(d: AppData, today: LocalDate): List<Suggestion> =
        suggest(history(d), d.shopping.filter { !it.done }.map { ShopText.key(it.title) }.toSet(), today)
}

/** Coste estimado de la lista con TUS últimos precios (`ShoppingEstimate` de Android). */
object ShopEstimate {
    data class KnownPrice(val key: String, val store: String, val unitCents: Long, val date: String)
    data class Estimate(val totalCents: Long, val pricedItems: Int, val unpricedItems: Int, val bestStore: String?, val bestStoreCents: Long?, val byStore: Map<String, Long>)

    fun pricesFor(key: String, prices: List<KnownPrice>): List<KnownPrice> {
        if (key.split(' ').none { it.isNotBlank() }) return emptyList()
        return prices.filter { ShopText.sameProduct(key, it.key) }
    }

    /** Total con el último precio visto de cada producto y la tienda donde saldría más barata (solo entre tiendas con precio para todos los productos con precio). */
    fun estimate(keys: List<String>, prices: List<KnownPrice>): Estimate {
        var total = 0L; var priced = 0
        val perStore = HashMap<String, MutableMap<String, Long>>()
        for (k in keys) {
            val ps = pricesFor(k, prices)
            if (ps.isEmpty()) continue
            priced++
            total += ps.maxBy { it.date }.unitCents
            ps.groupBy { it.store }.forEach { (store, l) -> perStore.getOrPut(store) { HashMap() }[k] = l.maxBy { it.date }.unitCents }
        }
        val pricedKeys = keys.filter { pricesFor(it, prices).isNotEmpty() }.toSet()
        val complete = perStore.filter { it.value.keys.containsAll(pricedKeys) && pricedKeys.isNotEmpty() }.mapValues { it.value.values.sum() }
        val best = complete.minByOrNull { it.value }
        return Estimate(total, priced, keys.size - priced, best?.key, best?.value, complete)
    }

    fun of(d: AppData): Estimate =
        estimate(d.shopping.filter { !it.done }.map { ShopText.key(it.title) }, d.prices.map { KnownPrice(it.key, it.store, it.cents, it.date) })
}

/** «Marcar desde mi último tique»: productos pendientes que aparecen en el tique más reciente. No marca nada solo. */
object ShopReceipt {
    data class Match(val store: String, val date: String, val items: List<ShoppingItem>)

    /** Null si no hay ningún tique con líneas; [Match.items] vacío si ningún pendiente aparece. */
    fun lastReceipt(d: AppData): Match? {
        val last = d.prices.withIndex().filter { it.value.movementId.isNotBlank() }.maxWithOrNull(compareBy({ it.value.date }, { it.index }))?.value ?: return null
        val lines = d.prices.filter { it.movementId == last.movementId }.map { ShopText.key(it.name) }
        val items = d.shopping.filter { !it.done }.filter { i -> val k = ShopText.key(i.title); lines.any { ShopText.sameProduct(k, it) } }
        return Match(last.store, last.date, items)
    }
}

/** La lista en texto para compartirla (Mensajes, WhatsApp, Notas…): por pasillos y sin lo comprado. */
object ShopShare {
    fun text(d: AppData): String {
        val pending = d.shopping.filter { !it.done }
        if (pending.isEmpty()) return ""
        val lines = mutableListOf("Lista de la compra")
        Shop.aisles.forEach { a ->
            val inAisle = pending.filter { Shop.aisleOf(it, d.shopHistory) == a }
            if (inAisle.isNotEmpty()) {
                lines += ""; lines += a
                inAisle.forEach { lines += "• " + it.title + (if (it.quantity.isNotBlank()) " (${it.quantity})" else "") }
            }
        }
        return lines.joinToString("\n")
    }
}

// ---------------- Compras: cambios en los datos ----------------

/**
 * Añade lo escrito como en Android: varios separados por comas o «y», con la cantidad dentro del texto («leche x2»).
 * Si un producto ya está pendiente, no se duplica: se actualiza su cantidad. [quantity] (el campo aparte) manda si hay un
 * solo producto. Devuelve cuántos productos nuevos se añadieron.
 */
fun Store.addShopText(text: String, quantity: String = "", aisle: String? = null): Int = addShopTextDetailed(text, quantity, aisle).added.size

/** Producto que ya estaba pendiente y al que se le cambió la cantidad ([before] → [after]). */
data class ShopQtyChange(val id: String, val name: String, val before: String, val after: String)

/**
 * Lo que hizo [addShopTextDetailed]: [added] (id y nombre de los nuevos), [changed] (ya estaban y cambió su cantidad) y [same] (ya
 * estaban tal cual). Lo usa «Añadir a la compra» desde Atajos para decir la verdad y poder deshacerlo (cantidades incluidas).
 */
data class ShopAddResult(val added: List<Pair<String, String>>, val changed: List<ShopQtyChange>, val same: List<String>)

/**
 * [addShopText] con el detalle de cada producto. Los de ejemplo (`isDemo`) no cuentan como «ya está» (revisión 10-dic, AGENTS.md: no
 * mezclar datos de ejemplo con los de la persona): lo que escribe va como producto suyo, aunque haya uno de ejemplo con el mismo nombre.
 */
fun Store.addShopTextDetailed(text: String, quantity: String = "", aisle: String? = null): ShopAddResult {
    val parsed = ShopText.parseMany(text)
    if (parsed.isEmpty()) return ShopAddResult(emptyList(), emptyList(), emptyList())
    val added = mutableListOf<Pair<String, String>>()
    val changed = mutableListOf<ShopQtyChange>()
    val same = mutableListOf<String>()
    update { d ->
        added.clear(); changed.clear(); same.clear()
        var list = d.shopping
        for (p in parsed) {
            val qty = if (parsed.size == 1 && quantity.isNotBlank()) quantity.trim() else p.quantity
            val key = ShopText.key(p.name)
            val existing = list.firstOrNull { !it.done && !it.isDemo && ShopText.key(it.title) == key }
            if (existing != null) {
                if (qty.isNotBlank() && qty != existing.quantity) {
                    list = list.map { if (it.id == existing.id) it.copy(quantity = qty) else it }
                    val i = changed.indexOfFirst { it.id == existing.id }
                    if (i < 0) changed += ShopQtyChange(existing.id, existing.title, existing.quantity, qty) else changed[i] = changed[i].copy(after = qty)
                } else if (added.none { it.first == existing.id } && changed.none { it.id == existing.id }) same += existing.title
            } else {
                val a = (if (parsed.size == 1) aisle else null)?.takeIf { it.isNotBlank() } ?: Shop.aisle(p.name, d.shopHistory)
                val id = newKey()
                list = list + ShoppingItem(id, p.name, qty, aisle = a)
                added += id to p.name
            }
        }
        d.copy(shopping = list)
    }
    // Un producto nuevo que se repite en el mismo texto («leche y leche x2») no es un cambio de cantidad de algo que ya estaba.
    val newIds = added.map { it.first }.toSet()
    return ShopAddResult(added.toList(), changed.filter { it.id !in newIds }, same.distinct())
}

fun Store.setShopQuantity(id: String, quantity: String) = update { d -> d.copy(shopping = d.shopping.map { if (it.id == id) it.copy(quantity = quantity.trim()) else it }) }

/** Marca como comprados los elegidos (tras confirmarlo la persona) y los apunta en el historial. */
fun Store.markShopBought(ids: Set<String>): Int {
    var n = 0
    update { d ->
        val now = Store.now()
        var hist = d.shopHistory
        // Los de ejemplo se marcan, pero no entran en el historial (revisión 9-dic).
        val list = d.shopping.map { if (it.id in ids && !it.done) { n++; if (!it.isDemo) hist = Shop.remember(hist, it, now); it.copy(done = true, doneAt = now) } else it }
        d.copy(shopping = list, shopHistory = hist)
    }
    return n
}

// ---------------- Pedidos ----------------

/** Estado de un plazo (devolución, garantía) respecto a hoy, como `DeadlineState` de Android. */
enum class DeadlineState(val label: String) { OK("En plazo"), SOON("Vence pronto"), LAST_DAYS("Últimos días"), EXPIRED("Vencido") }

data class OrderDeadline(val date: LocalDate, val daysLeft: Int, val state: DeadlineState) {
    companion object {
        /** Igual que `Deadlines.of`: [soonDays] marca «pronto»; los últimos 3 días son «últimos días». */
        fun of(date: LocalDate?, today: LocalDate, soonDays: Int = 30): OrderDeadline? {
            date ?: return null
            val left = today.daysUntil(date)
            val state = when { left < 0 -> DeadlineState.EXPIRED; left <= 3 -> DeadlineState.LAST_DAYS; left <= soonDays -> DeadlineState.SOON; else -> DeadlineState.OK }
            return OrderDeadline(date, left, state)
        }

        fun describe(d: OrderDeadline): String = when {
            d.daysLeft < -1 -> "Venció hace ${-d.daysLeft} días"
            d.daysLeft == -1 -> "Venció ayer"
            d.daysLeft == 0 -> "Vence hoy"
            d.daysLeft == 1 -> "Vence mañana"
            else -> "Quedan ${d.daysLeft} días"
        }
    }
}

/**
 * Pedidos como en Android (`Order`, `OrderStatus`, `OrderRepository`). Se guardan en el registro «order» de siempre:
 * [Rec.place] la tienda, [Rec.amountCents] el importe, [Rec.status] el estado, [Rec.date] el fin del plazo de devolución y
 * [Rec.endDate] el fin de la garantía; lo demás en [Rec.extra] con las claves de abajo. El seguimiento es manual.
 */
object Orders {
    internal const val ORDERED = "Pedido"
    internal const val SHIPPED = "Enviado"
    internal const val OUT_FOR_DELIVERY = "En reparto"
    /** «Entregado» en Android; en el iPhone siempre se llamó «Recibido» y se mantiene. */
    internal const val DELIVERED = "Recibido"
    internal const val RETURN_REQUESTED = "Devolución en curso"
    internal const val RETURNED = "Devuelto"
    internal const val CANCELLED = "Cancelado"
    val statuses = listOf(ORDERED, SHIPPED, OUT_FOR_DELIVERY, DELIVERED, RETURN_REQUESTED, RETURNED, CANCELLED)

    internal const val BOUGHT = "bought"
    internal const val ORDER_NO = "orderNo"
    internal const val CARRIER = "carrier"
    internal const val TRACKING = "tracking"
    internal const val TRACKING_URL = "trackingUrl"
    internal const val EXPECTED = "expected"
    internal const val DELIVERED_ON = "delivered"
    internal const val RETURN_DAYS = "returnDays"
    internal const val WARRANTY_MONTHS = "warrantyMonths"

    /** Derecho de desistimiento en compras a distancia: 14 días naturales desde la entrega. Orientativo. */
    internal const val DEFAULT_RETURN_DAYS = 14
    /** Garantía legal de bienes nuevos (desde 2022): 3 años. Orientativo. */
    internal const val DEFAULT_WARRANTY_MONTHS = 36
    internal const val RETURN_NOTICE_DAYS = 3
    internal const val WARRANTY_NOTICE_DAYS = 30

    internal const val NOTE = "El seguimiento es manual: AllThis no consulta a tiendas ni transportistas. Plazos orientativos: 14 días para devolver " +
        "compras a distancia desde la entrega y 3 años de garantía legal en productos nuevos (España). Revisa las condiciones de cada tienda."

    /** Pedido, enviado, en reparto o devolución en curso (los antiguos sin estado, también). */
    fun open(status: String): Boolean = status.isBlank() || status in setOf(ORDERED, SHIPPED, OUT_FOR_DELIVERY, RETURN_REQUESTED)

    private fun int(r: Rec, key: String): Int? = r.x(key).trim().toIntOrNull()?.takeIf { it in 0..1200 }

    fun returnDeadline(delivered: LocalDate?, days: Int?): LocalDate? = if (delivered == null || days == null || days <= 0) null else delivered.plus(days, DateTimeUnit.DAY)

    /** Desde la entrega o, si no se sabe, desde la compra. */
    fun warrantyEnd(delivered: LocalDate?, purchased: LocalDate?, months: Int?): LocalDate? {
        val start = delivered ?: purchased ?: return null
        if (months == null || months <= 0) return null
        return start.plus(months, DateTimeUnit.MONTH)
    }

    fun delivered(r: Rec): LocalDate? = Days.parse(r.x(DELIVERED_ON).ifBlank { null })
    fun expected(r: Rec): LocalDate? = Days.parse(r.x(EXPECTED).ifBlank { null })

    /** Pedidos nuevos: la fecha de hoy y los plazos orientativos (se pueden cambiar o borrar). */
    fun newExtra(today: LocalDate): Map<String, String> =
        mapOf(BOUGHT to today.toString(), RETURN_DAYS to DEFAULT_RETURN_DAYS.toString(), WARRANTY_MONTHS to DEFAULT_WARRANTY_MONTHS.toString())

    /**
     * Al guardar, como Android: al pasar a «Recibido» sin fecha de entrega se pone hoy; con días para devolver, el fin del
     * plazo se calcula desde la entrega (sin entrega no hay plazo); con meses de garantía, el fin desde la entrega o la compra.
     * Sin días o sin meses se respeta la fecha escrita a mano (pedidos de antes). Hecho (al final de la lista y sin avisos) = devuelto o cancelado; lo recibido sigue avisando del plazo.
     */
    fun onSave(prev: Rec?, r: Rec, today: LocalDate): Rec {
        if (r.kind != "order") return r
        val status = r.status.ifBlank { ORDERED }
        var extra = r.extra
        if (status == DELIVERED && prev?.status != DELIVERED && r.x(DELIVERED_ON).isBlank()) extra = extra + (DELIVERED_ON to today.toString())
        val rr = r.copy(status = status, extra = extra)
        val days = int(rr, RETURN_DAYS)
        val months = int(rr, WARRANTY_MONTHS)
        val date = if (days != null) returnDeadline(delivered(rr), days)?.toString() else rr.date
        val end = if (months != null) warrantyEnd(delivered(rr), Days.parse(rr.x(BOUGHT).ifBlank { null }), months)?.toString() else rr.endDate
        return rr.copy(date = date, endDate = end, done = status == RETURNED || status == CANCELLED)
    }

    /** Plazo de devolución: solo de lo recibido (no de lo devuelto, cancelado o con la devolución en curso). */
    fun returnDeadline(r: Rec, today: LocalDate): OrderDeadline? = if (r.status == DELIVERED) OrderDeadline.of(Days.parse(r.date), today, soonDays = 7) else null

    /** Fin de la garantía, salvo devuelto o cancelado. */
    fun warranty(r: Rec, today: LocalDate): OrderDeadline? = if (r.status in setOf(RETURNED, CANCELLED)) null else OrderDeadline.of(Days.parse(r.endDate), today)

    private fun tone(s: DeadlineState) = when (s) { DeadlineState.OK -> Tone.GOOD; DeadlineState.SOON -> Tone.WARN; DeadlineState.LAST_DAYS -> Tone.BAD; DeadlineState.EXPIRED -> Tone.INFO }
    private fun dayMonth(d: LocalDate) = "${d.day}/${d.month.ordinal + 1}"

    fun badge(r: Rec, today: LocalDate): Badge? = when (r.status) {
        CANCELLED -> Badge(CANCELLED, Tone.INFO)
        RETURNED -> Badge(RETURNED, Tone.INFO)
        RETURN_REQUESTED -> Badge(RETURN_REQUESTED, Tone.WARN)
        DELIVERED -> {
            val ret = returnDeadline(r, today)?.takeIf { it.state != DeadlineState.EXPIRED }
            val war = warranty(r, today)
            when {
                ret != null -> Badge("Devolución: ${OrderDeadline.describe(ret)}", tone(ret.state))
                war != null && war.state != DeadlineState.EXPIRED -> Badge("Garantía hasta el ${Format.date(war.date.toString())}", if (war.state == DeadlineState.OK) Tone.GOOD else tone(war.state))
                war != null -> Badge("Garantía vencida", Tone.INFO)
                delivered(r) == null && r.date == null -> Badge("Recibido · sin fecha de entrega", Tone.INFO)
                else -> Badge(DELIVERED, Tone.INFO)
            }
        }
        else -> Badge((if (r.status.isBlank() || r.status == ORDERED) "En camino" else r.status) + (expected(r)?.let { " · llega el ${dayMonth(it)}" } ?: ""), Tone.INFO)
    }

    fun subtitle(r: Rec): String = listOf(r.place, r.x(ORDER_NO).ifBlank { null }?.let { "Nº $it" }.orEmpty(), r.amountCents?.let { Format.money(it) }.orEmpty(),
        r.x(CARRIER), r.x(TRACKING).ifBlank { null }?.let { "Seguimiento: $it" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")

    /** Abiertos por entrega prevista (sin fecha, al final); cerrados del más reciente al más antiguo. */
    fun sortKey(r: Rec): String =
        if (open(r.status)) "0" + (r.x(EXPECTED).ifBlank { "9999-99-99" })
        else "1" + (Days.parse(r.x(DELIVERED_ON).ifBlank { null } ?: r.x(BOUGHT).ifBlank { null } ?: r.date)?.let { (99_999_999 - (it.year * 10_000 + (it.month.ordinal + 1) * 100 + it.day)).toString().padStart(8, '0') } ?: "99999999")

    fun summary(l: List<Rec>): String? {
        if (l.isEmpty()) return null
        val open = l.count { open(it.status) }
        return "En camino: $open · Recibidos y cerrados: ${l.size - open}"
    }

    /** Aviso del fin del plazo de devolución: [RETURN_NOTICE_DAYS] días antes (o hoy si queda menos), como Android. */
    fun reminder(r: Rec, today: LocalDate): Pair<String, String>? {
        // Pedidos de antes (sin «días para devolver»): la fecha escrita a mano también avisa mientras no esté devuelto o cancelado.
        val legacy = r.x(RETURN_DAYS).isBlank() && r.status !in setOf(RETURNED, CANCELLED, RETURN_REQUESTED)
        if (r.status != DELIVERED && !legacy) return null
        val end = Days.parse(r.date)?.takeIf { it >= today } ?: return null
        val at = maxOf(end.plus(-RETURN_NOTICE_DAYS, DateTimeUnit.DAY), today)
        return at.toString() to "Último plazo para devolver: ${r.title} (hasta el ${Format.date(end.toString())})"
    }

    /** Enlace de seguimiento que se puede abrir (solo http y https). */
    fun trackingUrl(r: Rec): String? = r.x(TRACKING_URL).trim().takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }

    /**
     * Movimiento que ya estaba en Finanzas para este pedido (p. ej. del extracto del banco), como `findMatchingTransaction`
     * de Android: gasto del mismo importe, ±2 días, que cuenta, sin otro registro enlazado y de un comercio compatible.
     */
    fun matchingMovement(d: AppData, r: Rec): Movement? {
        val cents = r.amountCents?.takeIf { it > 0 } ?: return null
        val day = Days.parse(r.x(BOUGHT).ifBlank { null }) ?: return null
        val linked = d.records.mapNotNull { it.extra["movement"] }.toSet()
        val merchant = r.place.ifBlank { r.title }
        return d.movements.filter { m ->
            !m.income && m.cents == cents && m.id !in linked && !m.source.startsWith("rec:") && MoveKind.counts(m) &&
                Days.parse(m.date)?.let { kotlin.math.abs(day.daysUntil(it)) <= 2 } == true && merchantsCompatible(m.merchant.ifBlank { m.note }, merchant)
        }.minByOrNull { kotlin.math.abs(day.daysUntil(Days.parse(it.date)!!)) }
    }

    /** Compatibles si falta uno o si comparten la primera palabra significativa (`Deduplicator.merchantsCompatible`). */
    fun merchantsCompatible(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return true
        val ka = Merchant.key(a); val kb = Merchant.key(b)
        if (ka.isEmpty() || kb.isEmpty()) return true
        if (ka == kb) return true
        val ba = ka.substringBefore(' '); val bb = kb.substringBefore(' ')
        return ba == bb || ka.contains(bb) || kb.contains(ba)
    }
}

/** Pestaña «Garantías» de Android: de pedidos y del inventario (vigentes o vencidas hace menos de 90 días), las más próximas primero. */
object Warranties {
    data class Entry(val id: String, val title: String, val store: String, val source: String, val deadline: OrderDeadline)

    fun list(d: AppData, today: LocalDate): List<Entry> {
        val fromOrders = d.records.filter { it.kind == "order" }.mapNotNull { r -> Orders.warranty(r, today)?.let { Entry(r.id, r.title, r.place, "Pedido", it) } }
        val fromHome = d.records.filter { it.kind == "inventory" }.mapNotNull { r ->
            OrderDeadline.of(InventoryMore.warrantyEnd(r), today)?.let { Entry(r.id, r.title, r.x(InventoryFields.SHOP), "Hogar", it) }
        }
        return (fromOrders + fromHome).filter { it.deadline.daysLeft >= -90 }.sortedBy { it.deadline.date }
    }
}

/** Pedidos importados de Android con una versión anterior: se les añaden los datos que entonces no se guardaban (sin tocar lo demás). */
internal object OrderImportFix {
    private val keys = listOf(Orders.ORDER_NO, Orders.CARRIER, Orders.TRACKING, Orders.TRACKING_URL, Orders.EXPECTED, Orders.DELIVERED_ON, Orders.RETURN_DAYS, Orders.WARRANTY_MONTHS)

    fun repair(mine: List<Rec>, theirs: List<Rec>): List<Rec> {
        val byId = theirs.filter { it.kind == "order" && it.id.startsWith("a-orders-") }.associateBy { it.id }
        if (byId.isEmpty()) return mine
        return mine.map { m ->
            val t = byId[m.id]?.takeIf { m.kind == "order" } ?: return@map m
            val missing = keys.filter { m.x(it).isBlank() && t.x(it).isNotBlank() }.associateWith { t.x(it) }
            if (missing.isEmpty()) m else m.copy(extra = m.extra + missing)
        }
    }
}

/** Historial de la compra: une las fechas de dos historiales del mismo producto sin repetir (importar dos veces no duplica). */
internal object ShopHistMerge {
    fun merge(mine: List<ShopHist>, theirs: List<ShopHist>): List<ShopHist> {
        val out = mine.map { m ->
            val t = theirs.firstOrNull { Norm.text(it.name) == Norm.text(m.name) } ?: return@map m
            // Un día con dos compras sigue con dos (9-dic, segunda ronda: [Shop.remember] apunta cada compra).
            val dates = Shop.mergeDates(m.dates, t.dates)
            m.copy(dates = dates, count = maxOf(m.count, t.count, dates.size), last = maxOf(m.last, t.last), aisle = m.aisle.ifBlank { t.aisle })
        }
        return out + theirs.filter { t -> mine.none { Norm.text(it.name) == Norm.text(t.name) } }
    }
}

/**
 * Gasto de un pedido a Finanzas como en Android: si ya estaba (p. ej. del extracto del banco), se enlaza sin duplicarlo y
 * sin tocarlo; si no, se crea. Los cancelados no se apuntan. Devuelve el id del movimiento.
 */
fun Store.orderToFinance(id: String, category: String): String? {
    val r = data.value.records.firstOrNull { it.id == id } ?: return null
    if (r.status == Orders.CANCELLED) return null
    if (r.extra["movement"] == null) Orders.matchingMovement(data.value, r)?.let { m -> saveRec(r.copy(extra = r.extra + ("movement" to m.id))); return m.id }
    return recToFinance(id, category)
}

/** Marcar un pedido como recibido hoy (el botón «Recibido» de Android): el plazo de devolución empieza a contar. */
fun Store.markOrderDelivered(id: String) {
    val r = data.value.records.firstOrNull { it.id == id && it.kind == "order" } ?: return
    saveRec(r.copy(status = Orders.DELIVERED, extra = r.extra + (Orders.DELIVERED_ON to Format.today().toString())))
}
