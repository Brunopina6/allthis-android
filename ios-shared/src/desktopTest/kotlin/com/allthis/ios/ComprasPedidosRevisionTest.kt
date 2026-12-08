package com.allthis.ios

import com.allthis.ios.data.AndroidImport
import com.allthis.ios.data.AppData
import com.allthis.ios.data.DeadlineState
import com.allthis.ios.data.Format
import com.allthis.ios.data.InventoryMore
import com.allthis.ios.data.MoreReminders
import com.allthis.ios.data.Movement
import com.allthis.ios.data.OrderDeadline
import com.allthis.ios.data.Orders
import com.allthis.ios.data.ParsedItem
import com.allthis.ios.data.PricePoint
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecordSpecs
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Shop
import com.allthis.ios.data.ShopEstimate
import com.allthis.ios.data.ShopHist
import com.allthis.ios.data.ShopReceipt
import com.allthis.ios.data.ShopShare
import com.allthis.ios.data.ShopSuggest
import com.allthis.ios.data.ShopText
import com.allthis.ios.data.ShoppingItem
import com.allthis.ios.data.Store
import com.allthis.ios.data.Warranties
import com.allthis.ios.data.addShopText
import com.allthis.ios.data.markOrderDelivered
import com.allthis.ios.data.markShopBought
import com.allthis.ios.data.orderToFinance
import com.allthis.ios.data.toggleShop
import com.allthis.ios.data.x
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Compras y Pedidos revisados frente a Android (docs/IOS_SHOPPING_REVIEW.md): los mismos casos y resultados que
 * `ShoppingTest` (core-shopping), `OrganizeTest` (plazos, core-organize) y la parte de pedidos de `Phase6DataTest`
 * (core-data), más la copia de Android. Datos ficticios.
 */
class ComprasPedidosRevisionTest {
    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-compras").toFile().path)
    }

    private fun d(y: Int, m: Int, day: Int) = LocalDate(y, m, day)
    private fun LocalDate.plusDays(n: Int) = plus(n, DateTimeUnit.DAY)

    // ───────────── ShoppingTest de Android ─────────────

    @Test fun textoLibreAProductosConCantidadYSeccion() {
        assertEquals(ParsedItem("Manzanas", "2 kg"), ShopText.parse("2 kg de manzanas"))
        assertEquals(ParsedItem("Leche", "3"), ShopText.parse("leche x3"))
        assertEquals(ParsedItem("Pan", ""), ShopText.parse("pan"))
        assertEquals(ParsedItem("Huevos", "12"), ShopText.parse("12 huevos"))
        assertNull(ShopText.parse("  "))
        assertEquals(listOf("Leche", "Pan", "Manzanas"), ShopText.parseMany("leche, pan y 2 kg de manzanas").map { it.name })
        // Pasillos del iPhone (los de Android, con carne y pescado juntos).
        assertEquals("Lácteos y huevos", Shop.aisle("Leche entera"))
        assertEquals("Fruta y verdura", Shop.aisle("Manzanas"))
        assertEquals("Despensa", Shop.aisle("Tomate frito"))
        assertEquals("Limpieza", Shop.aisle("Detergente"))
        assertEquals("Otros", Shop.aisle("Pilas"))
        assertEquals(ShopText.key("Manzanas"), ShopText.key("manzana"))
    }

    @Test fun sugerenciasPorFrecuenciaSinAnadirNadaSolo() {
        val h = listOf(
            ShopSuggest.Purchase("leche", "Leche", d(2026, 11, 1)), ShopSuggest.Purchase("leche", "Leche", d(2026, 11, 8)),
            ShopSuggest.Purchase("leche", "Leche", d(2026, 11, 15)), ShopSuggest.Purchase("leche", "Leche", d(2026, 11, 22)),
            ShopSuggest.Purchase("aceite", "Aceite", d(2026, 9, 1)), ShopSuggest.Purchase("aceite", "Aceite", d(2026, 10, 1)), ShopSuggest.Purchase("aceite", "Aceite", d(2026, 11, 1)),
            ShopSuggest.Purchase("pilas", "Pilas", d(2026, 11, 1)),
        )
        val s = ShopSuggest.suggest(h, onList = emptySet(), today = d(2026, 12, 4))
        assertEquals(listOf("leche", "aceite"), s.map { it.key })
        assertEquals(7, s.first().everyDays)
        assertTrue(ShopSuggest.suggest(h, onList = setOf("leche"), today = d(2026, 12, 4)).none { it.key == "leche" })
        assertTrue(ShopSuggest.suggest(h, emptySet(), today = d(2026, 11, 25)).isEmpty())
    }

    @Test fun estimacionConTusPreciosYTiendaMasBarata() {
        val day = "2026-11-20"; val before = "2026-11-17"
        val prices = listOf(
            ShopEstimate.KnownPrice("leche entera", "Supermercado Ejemplo", 95, day), ShopEstimate.KnownPrice("leche entera", "Mercado Ficticio", 89, before),
            ShopEstimate.KnownPrice("pan barra", "Supermercado Ejemplo", 60, day), ShopEstimate.KnownPrice("pan barra", "Mercado Ficticio", 70, before),
            ShopEstimate.KnownPrice("aceite oliva", "Supermercado Ejemplo", 895, day),
        )
        val e = ShopEstimate.estimate(listOf("leche", "pan", "pilas"), prices)
        assertEquals(2, e.pricedItems); assertEquals(1, e.unpricedItems)
        assertEquals(155L, e.totalCents) // últimos precios vistos (95 + 60)
        assertEquals("Supermercado Ejemplo", e.bestStore); assertEquals(155L, e.bestStoreCents); assertEquals(159L, e.byStore["Mercado Ficticio"])
        assertTrue(ShopEstimate.pricesFor("aceite", prices).isNotEmpty())
        assertTrue(ShopEstimate.pricesFor("pilas", prices).isEmpty())
    }

    // ───────────── La lista en el iPhone ─────────────

    @Test fun anadirVariosSinDuplicarYActualizandoLaCantidad() {
        val store = Store()
        assertEquals(3, store.addShopText("leche x2, pan y 2 kg de tomates"))
        val l = store.data.value.shopping
        assertEquals(listOf("Leche" to "2", "Pan" to "", "Tomates" to "2 kg"), l.map { it.title to it.quantity })
        assertEquals(listOf("Lácteos y huevos", "Panadería", "Fruta y verdura"), l.map { it.aisle })
        // Ya pendiente: no se repite y se cambia la cantidad (como `addText` de Android).
        assertEquals(0, store.addShopText("Leches", quantity = "6"))
        assertEquals(3, store.data.value.shopping.size)
        assertEquals("6", store.data.value.shopping.first { it.title == "Leche" }.quantity)
        // Comprado: se puede volver a añadir.
        store.toggleShop(store.data.value.shopping.first { it.title == "Pan" }.id)
        assertEquals(1, store.addShopText("pan"))
        // Compartir: solo lo pendiente, por pasillos.
        val text = ShopShare.text(store.data.value)
        assertTrue(text.startsWith("Lista de la compra"))
        assertTrue("• Leche (6)" in text && "• Tomates (2 kg)" in text && "Panadería" in text, text)
        assertEquals(1, text.lines().count { it == "• Pan" })
    }

    @Test fun quizaNecesitesConElHistorialYLosTiques() {
        val today = d(2026, 12, 4)
        val hist = listOf(ShopHist("Leche", "Lácteos y huevos", 4, 0, listOf("2026-11-01", "2026-11-08", "2026-11-15", "2026-11-22")))
        val prices = listOf("2026-09-01", "2026-10-01", "2026-11-01").map { PricePoint("aceite oliva", "ACEITE OLIVA 1L", "Súper", it, 895, movementId = "m$it") }
        val data = AppData(shopHistory = hist, prices = prices)
        assertEquals(listOf("Leche", "Aceite oliva 1l"), ShopSuggest.forList(data, today).map { it.name })
        // Lo que ya está en la lista no se sugiere.
        assertEquals(listOf("Aceite oliva 1l"), ShopSuggest.forList(data.copy(shopping = listOf(ShoppingItem("s", "leche"))), today).map { it.name })
        // Marcar como comprado guarda el día en el historial (los datos antiguos, sin días, se siguen leyendo).
        val old = Json { ignoreUnknownKeys = true }.decodeFromString(ShopHist.serializer(), """{"name":"Pan","aisle":"Panadería","count":3,"last":5}""")
        assertEquals(emptyList(), old.dates)
        val h2 = Shop.remember(listOf(old), ShoppingItem("x", "Pan"), Store.now())
        assertEquals(listOf(Format.today().toString()), h2.single().dates)
        assertEquals(4, h2.single().count)
    }

    @Test fun marcarDesdeElUltimoTiqueSoloLoQueSeConfirma() {
        val store = Store()
        store.addShopText("leche, pan, pilas")
        val prices = listOf(
            PricePoint("leche entera", "LECHE ENTERA", "Súper Uno", "2026-11-01", 95, movementId = "viejo"),
            PricePoint("leche semi", "LECHE SEMI", "Súper Dos", "2026-12-01", 90, movementId = "nuevo"),
            PricePoint("pan barra", "PAN BARRA", "Súper Dos", "2026-12-01", 60, movementId = "nuevo"),
        )
        store.mergeIn(AppData(prices = prices))
        val m = ShopReceipt.lastReceipt(store.data.value)!!
        assertEquals("Súper Dos", m.store)
        assertEquals(listOf("Leche", "Pan"), m.items.map { it.title })
        // No marca nada solo: se marcan los elegidos.
        assertTrue(store.data.value.shopping.none { it.done })
        assertEquals(1, store.markShopBought(setOf(m.items.first().id)))
        assertEquals(listOf("Leche"), store.data.value.shopping.filter { it.done }.map { it.title })
        assertEquals("Leche", store.data.value.shopHistory.single().name)
        assertNull(ShopReceipt.lastReceipt(AppData()))
    }

    // ───────────── OrganizeTest de Android: plazos ─────────────

    @Test fun plazosDeDevolucionYGarantia() {
        val today = d(2026, 12, 4)
        assertNull(Orders.returnDeadline(null, 14)) // sin entrega no hay plazo
        assertEquals(d(2026, 12, 18), Orders.returnDeadline(today, Orders.DEFAULT_RETURN_DAYS))
        assertEquals(d(2029, 12, 4), Orders.warrantyEnd(null, today, Orders.DEFAULT_WARRANTY_MONTHS))
        assertEquals(d(2029, 12, 10), Orders.warrantyEnd(d(2026, 12, 10), today, 36))
        assertNull(Orders.warrantyEnd(null, null, 36))
        assertEquals(DeadlineState.OK, OrderDeadline.of(today.plusDays(40), today)!!.state)
        assertEquals(DeadlineState.SOON, OrderDeadline.of(today.plusDays(10), today)!!.state)
        assertEquals(DeadlineState.LAST_DAYS, OrderDeadline.of(today.plusDays(3), today)!!.state)
        val past = OrderDeadline.of(today.plusDays(-2), today)!!
        assertEquals(DeadlineState.EXPIRED, past.state); assertEquals("Venció hace 2 días", OrderDeadline.describe(past))
        assertEquals("Vence hoy", OrderDeadline.describe(OrderDeadline.of(today, today)!!))
        assertTrue(Orders.open(Orders.SHIPPED)); assertFalse(Orders.open(Orders.DELIVERED))
    }

    // ───────────── Phase6DataTest de Android: pedidos ─────────────

    @Test fun plazoDeDevolucionGarantiaYGastoSinDuplicar() {
        val store = Store()
        val today = Format.today()
        // El gasto ya estaba (del extracto del banco).
        store.mergeIn(AppData(movements = listOf(Movement("banco", 4_999, false, "Compras", "TIENDA ONLINE SL", today.plusDays(-6).toString(), 1, source = "csv:1", merchant = "Tienda Online"))))
        val id = store.saveRec(Rec("", "order", "Auriculares", place = "Tienda Online", amountCents = 4_999, status = Orders.SHIPPED, extra = Orders.newExtra(today.plusDays(-6))))
        assertNull(store.data.value.records.single { it.id == id }.date, "sin entrega no hay plazo de devolución")
        assertEquals("banco", store.orderToFinance(id, "Otros"))
        assertEquals(1, store.data.value.movements.size)
        assertEquals("csv:1", store.data.value.movements.single().source) // el del banco no se toca
        // Recibido hace 2 días.
        val r0 = store.data.value.records.single { it.id == id }
        store.saveRec(r0.copy(status = Orders.DELIVERED, extra = r0.extra + (Orders.DELIVERED_ON to today.plusDays(-2).toString())))
        val o = store.data.value.records.single { it.id == id }
        assertEquals(today.plusDays(12).toString(), o.date)
        assertEquals(today.plusDays(-2).plus(3, DateTimeUnit.YEAR).toString(), o.endDate)
        assertFalse(o.done)
        assertEquals(today.plusDays(9).toString() to "Último plazo para devolver: Auriculares (hasta el ${Format.date(today.plusDays(12).toString())})", RecordSpecs.orders.reminder(o, today))
        val plan = ReminderPlan.plan(store.data.value.copy(remindersOn = true), LocalDateTime(today, LocalTime(8, 0)))
        assertTrue(plan.any { it.id == "allthis.rec.$id" })
        assertTrue(plan.any { it.id == "allthis.warranty.$id.30" })
        assertEquals("Devolución: Quedan 12 días", RecordSpecs.orders.badge(o, today)!!.text)
        // Devuelto: sin avisos ni garantía.
        store.saveRec(o.copy(status = Orders.RETURNED))
        val returned = store.data.value.records.single { it.id == id }
        assertTrue(returned.done)
        val plan2 = ReminderPlan.plan(store.data.value.copy(remindersOn = true), LocalDateTime(today, LocalTime(8, 0)))
        assertTrue(plan2.none { it.id.contains(id) })
        assertTrue(Warranties.list(store.data.value, today).none { it.id == id })
        // Las garantías juntan pedidos e inventario, las más próximas primero.
        val tv = store.saveRec(Rec("", "order", "Tele", status = Orders.DELIVERED, extra = Orders.newExtra(today)))
        store.saveRec(Rec("", "inventory", "Horno", extra = mapOf(InventoryMore.BOUGHT to today.plus(-1, DateTimeUnit.YEAR).toString(), InventoryMore.WARRANTY_MONTHS to "36")))
        assertEquals(listOf("Horno", "Tele"), Warranties.list(store.data.value, today).map { it.title })
        assertEquals(today.toString(), store.data.value.records.single { it.id == tv }.x(Orders.DELIVERED_ON)) // al recibirlo se pone hoy
        // Borrar el pedido no borra el gasto.
        store.deleteRec(id)
        assertTrue(store.data.value.movements.any { it.id == "banco" })
    }

    @Test fun pedidoNuevoSinGastoPrevioYCancelado() {
        val store = Store()
        val today = Format.today()
        val id = store.saveRec(Rec("", "order", "Funda", place = "Tienda Ejemplo", amountCents = 1_290, extra = Orders.newExtra(today)))
        assertEquals(Orders.ORDERED, store.data.value.records.single { it.id == id }.status)
        val mid = store.orderToFinance(id, "Otros")!!
        assertEquals("rec:$id", store.data.value.movements.single { it.id == mid }.source)
        store.orderToFinance(id, "Otros")
        assertEquals(1, store.data.value.movements.size) // otra vez: no se duplica
        store.markOrderDelivered(id)
        assertEquals(today.plusDays(14).toString(), store.data.value.records.single { it.id == id }.date)
        val cancelled = store.saveRec(Rec("", "order", "Cable", amountCents = 500, status = Orders.CANCELLED))
        assertNull(store.orderToFinance(cancelled, "Otros"))
        assertEquals("Cancelado", RecordSpecs.orders.badge(store.data.value.records.single { it.id == cancelled }, today)!!.text)
        assertEquals("En camino: 0 · Recibidos y cerrados: 2", RecordSpecs.orders.summary(store.data.value.records.filter { it.kind == "order" }, today))
    }

    @Test fun pedidosDeAntesSeSiguenLeyendoYAvisando() {
        val today = d(2026, 12, 4)
        // Un pedido de antes de esta revisión: sin datos extra y con la fecha de devolución escrita a mano.
        val old = Rec("o", "order", "Zapatillas", place = "Tienda", status = "Pedido", date = "2026-12-10", endDate = "2028-12-01")
        assertEquals("2026-12-07" to "Último plazo para devolver: Zapatillas (hasta el ${Format.date("2026-12-10")})", Orders.reminder(old, today))
        assertEquals("En camino", Orders.badge(old, today)!!.text)
        // Guardarlo sin días ni meses respeta las fechas escritas a mano.
        val saved = Orders.onSave(old, old.copy(note = "x"), today)
        assertEquals("2026-12-10", saved.date); assertEquals("2028-12-01", saved.endDate)
        // Los avisos de garantía de siempre siguen (un mes antes y el día).
        val plan = MoreReminders.plan(AppData(records = listOf(old)), LocalDateTime(today, LocalTime(8, 0)))
        assertEquals(listOf("allthis.warranty.o.30", "allthis.warranty.o.0"), plan.map { it.id })
    }

    // ───────────── Copia de Android ─────────────

    private fun js(v: Any?): JsonElement = when (v) { null -> JsonNull; is JsonElement -> v; is Number -> JsonPrimitive(v); is String -> JsonPrimitive(v); is Boolean -> JsonPrimitive(v); else -> error("$v") }
    private fun obj(vararg p: Pair<String, Any?>) = JsonObject(p.associate { it.first to js(it.second) })
    private fun table(name: String, cols: List<String>, vararg rows: List<Any?>) =
        obj("name" to name, "columns" to JsonArray(cols.map(::js)), "rows" to JsonArray(rows.map { JsonArray(it.map(::js)) }))
    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> entries.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return out.toByteArray()
    }

    private val nov1 = 1_793_534_400_000L // 2026-11-01 12:00 UTC
    private val dayMs = 86_400_000L

    private fun androidCopy(): AndroidImport.Result {
        val tables = JsonArray(listOf(
            table("shopping_items", listOf("id", "name", "productKey", "quantity", "category", "note", "purchased", "purchasedAt", "archived", "sortOrder", "isDemo", "createdAt", "updatedAt"),
                listOf(1, "Leche", "leche", "2", "DAIRY", "Sin lactosa", 0, null, 0, 0, 0, 1, 1),
                listOf(2, "Leche", "leche", "", "DAIRY", "", 1, nov1, 1, 0, 0, 1, 1),
                listOf(3, "Leche", "leche", "", "DAIRY", "", 1, nov1 + 7 * dayMs, 1, 0, 0, 1, 1),
                listOf(4, "Pan", "pan", "", "BAKERY", "", 1, nov1 + 2 * dayMs, 0, 0, 0, 1, 1),
                listOf(5, "Ejemplo", "ejemplo", "", "OTHER", "", 0, null, 0, 0, 1, 1, 1)),
            table("fin_transactions", listOf("id", "amountCents", "type", "status", "merchant", "categoryKey", "note", "occurredAt", "isDemo", "createdAt"),
                listOf(7, 4_999, "EXPENSE", "CONFIRMED", "Tienda Online", "", "", nov1, 0, 1)),
            table("orders", listOf("id", "product", "store", "amountCents", "orderDate", "orderNumber", "trackingNumber", "carrier", "trackingUrl", "expectedDate", "deliveredDate",
                "status", "returnDays", "warrantyMonths", "returnTaskId", "warrantyTaskId", "documentId", "transactionId", "note", "isDemo", "createdAt", "updatedAt"),
                listOf(1, "Auriculares", "Tienda Online", 4_999, "2026-11-01", "A-123", "TRK9", "Correos", "https://seguimiento.example/TRK9", "2026-11-05", "2026-11-04",
                    "DELIVERED", 14, 36, null, null, 3, 7, "Regalo", 0, 1, 1),
                listOf(2, "Silla", "Muebles Ejemplo", 8_000, "2026-11-20", "", "", "", "", "2026-12-20", null, "SHIPPED", 30, 24, null, null, null, null, "", 0, 1, 1),
                listOf(3, "Cable", "", 500, "2026-11-02", "", "", "", "", null, null, "CANCELLED", 14, 36, null, null, null, null, "", 0, 1, 1),
                listOf(4, "Lámpara", "", 2_000, "2026-11-03", "", "", "", "", null, "2026-11-06", "RETURN_REQUESTED", 14, 36, null, null, null, null, "", 0, 1, 1)),
        ))
        val data = obj("tables" to tables).toString().encodeToByteArray()
        val manifest = obj("format" to 2, "app" to "AllThis", "appVersion" to "14.3.0").toString().encodeToByteArray()
        return AndroidImport.readZip(zip("data.json" to data, "prefs.json" to "{}".encodeToByteArray(), "manifest.json" to manifest)) { "android/$it" }
    }

    @Test fun importaCompraYPedidosSinPerderNadaNiDuplicar() {
        val d = androidCopy().data
        // La lista: lo no retirado (sin el ejemplo), con su nota.
        assertEquals(listOf("Leche" to "Sin lactosa", "Pan" to ""), d.shopping.map { it.title to it.note })
        // Lo comprado, también lo retirado, pasa al historial con sus días (antes se perdía).
        val leche = d.shopHistory.single { it.name == "Leche" }
        assertEquals(listOf("2026-11-01", "2026-11-08"), leche.dates)
        assertEquals("Lácteos y huevos", leche.aisle)
        assertEquals(listOf("2026-11-03"), d.shopHistory.single { it.name == "Pan" }.dates)
        // Pedidos: todos los estados (el cancelado ya no se pierde) y cada dato en su campo.
        val orders = d.records.filter { it.kind == "order" }.associateBy { it.title }
        assertEquals(listOf(Orders.DELIVERED, Orders.SHIPPED, Orders.CANCELLED, Orders.RETURN_REQUESTED), listOf("Auriculares", "Silla", "Cable", "Lámpara").map { orders[it]!!.status })
        val a = orders["Auriculares"]!!
        assertEquals("2026-11-18", a.date) // 14 días desde la entrega
        assertEquals("2029-11-04", a.endDate)
        assertEquals(mapOf(Orders.BOUGHT to "2026-11-01", Orders.ORDER_NO to "A-123", Orders.CARRIER to "Correos", Orders.TRACKING to "TRK9",
            Orders.TRACKING_URL to "https://seguimiento.example/TRK9", Orders.EXPECTED to "2026-11-05", Orders.DELIVERED_ON to "2026-11-04",
            Orders.RETURN_DAYS to "14", Orders.WARRANTY_MONTHS to "36", "movement" to "a-fin_transactions-7", "doc" to "a-documents-3"), a.extra)
        assertEquals("Regalo", a.note)
        assertFalse(a.done) // recibido: sigue avisando del plazo
        // Sin entrega no hay plazo de devolución (antes se contaba desde el pedido); la garantía, desde el pedido.
        assertNull(orders["Silla"]!!.date); assertEquals("2028-11-20", orders["Silla"]!!.endDate)
        assertTrue(orders["Cable"]!!.done)
        // Importar dos veces no duplica, y el gasto enlazado no se repite al pasarlo a Finanzas.
        val store = Store()
        store.mergeIn(d); store.mergeIn(androidCopy().data)
        assertEquals(4, store.data.value.records.count { it.kind == "order" })
        assertEquals(2, store.data.value.shopping.size)
        assertEquals(listOf("2026-11-01", "2026-11-08"), store.data.value.shopHistory.single { it.name == "Leche" }.dates)
        assertEquals("a-fin_transactions-7", store.orderToFinance("a-orders-1", "Otros"))
        assertEquals(1, store.data.value.movements.size)
    }

    @Test fun reparaLosPedidosImportadosConLaVersionAnterior() {
        // Como quedaba antes: el número, el transportista y el seguimiento metidos en la nota y sin datos extra.
        val before = Rec("a-orders-1", "order", "Auriculares", place = "Tienda Online", status = "Recibido", note = "Pedido A-123\nCorreos\nSeguimiento TRK9\nRegalo",
            date = "2026-11-18", extra = mapOf("bought" to "2026-11-01"))
        val store = Store()
        store.mergeIn(AppData(records = listOf(before)))
        store.mergeIn(androidCopy().data)
        val r = store.data.value.records.single { it.id == "a-orders-1" }
        // Se añade lo que faltaba sin tocar lo que había (la nota sigue igual).
        assertEquals("A-123", r.x(Orders.ORDER_NO)); assertEquals("TRK9", r.x(Orders.TRACKING)); assertEquals("2026-11-04", r.x(Orders.DELIVERED_ON))
        assertEquals(before.note, r.note)
        assertEquals(1, store.data.value.records.count { it.id == "a-orders-1" })
        // El cancelado, que antes no llegaba, se añade ahora.
        assertTrue(store.data.value.records.any { it.id == "a-orders-3" && it.status == Orders.CANCELLED })
    }
}


