package com.allthis.ios

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.allthis.ios.data.AndroidImport
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Cook
import com.allthis.ios.data.Format
import com.allthis.ios.data.GarageMore
import com.allthis.ios.data.GarageNum
import com.allthis.ios.data.Maintenance
import com.allthis.ios.data.ParkingMeter
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecEntry
import com.allthis.ios.data.RefuelImportFix
import com.allthis.ios.data.RefuelPrice
import com.allthis.ios.data.ShopHist
import com.allthis.ios.data.ShopSuggest
import com.allthis.ios.data.ShoppingItem
import com.allthis.ios.data.Store
import com.allthis.ios.data.addShopMany
import com.allthis.ios.data.editMaintenance
import com.allthis.ios.data.maintenanceDone
import com.allthis.ios.data.markShopBought
import com.allthis.ios.data.parkAt
import com.allthis.ios.data.pickUpParking
import com.allthis.ios.data.saveMaintenance
import com.allthis.ios.data.setParkingMeter
import com.allthis.ios.data.toggleShop
import com.allthis.ios.data.undoPickUpParking
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Mejoras del 9-dic en el garaje, la compra y las recetas (docs/IOS_GARAGE_REVIEW.md y docs/IOS_SHOPPING_REVIEW.md):
 * cada prueba falla con el código de antes y pasa con el nuevo. Datos ficticios.
 */
class MejorasGarajeTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-mejoras-garaje").toFile().path)
    }

    private fun go(tag: String): SemanticsNodeInteraction {
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag(tag))
        return rule.onNodeWithTag(tag)
    }

    private fun vehicle(store: Store, fuel: String = "Gasolina") = store.saveRec(Rec("", "vehicle", "Coche", number = 50_000.0, extra = mapOf("fuel" to fuel)))

    // ───────────── 1. Números del garaje ─────────────

    @Test fun numerosDelGarajeComoLosEscribeLaGente() {
        assertEquals(6.5, GarageNum.parse("6.5"))      // antes 65
        assertEquals(45.32, GarageNum.parse("45.32"))  // antes 4.532
        assertEquals(6.5, GarageNum.parse("6,5"))
        assertEquals(12_345.0, GarageNum.parse("12.345"))
        assertEquals(123_456.7, GarageNum.parse("123.456,7"))
        assertEquals(45_000.0, GarageNum.parse(" 45000 "))
        assertNull(GarageNum.parse("-5"))               // antes −5
        assertNull(GarageNum.parse("abc"))
        assertNull(GarageNum.parse(""))
        assertEquals("6,5", GarageNum.text(6.5))
        assertEquals("45000", GarageNum.text(45_000.0))
        assertEquals(45_000.5, GarageNum.parse(GarageNum.text(45_000.5)))
    }

    @Test fun laFichaGuardaElConsumoConPuntoDecimal() {
        val store = Store()
        val id = vehicle(store)
        rule.setContent { AllThisIosApp(store, Screen.Vehicle(id)) }
        go("vehiculo-consumo").performTextInput("6.5")
        go("vehiculo-deposito").performTextInput("45.5")
        go("vehiculo-guardar").performClick()
        rule.waitForIdle()
        val v = store.data.value.records.single { it.id == id }
        assertEquals(6.5, GarageMore.number(v, GarageMore.KEY_CONS))
        assertEquals(45.5, GarageMore.number(v, GarageMore.KEY_TANK))
    }

    // ───────────── 2. Precio por litro del repostaje (Android `unitPriceMilli`) ─────────────

    @Test fun precioPorLitroCalculaElImporte() {
        assertEquals(6_236L, RefuelPrice.amountCents(40.0, 1_559))
        assertNull(RefuelPrice.amountCents(-40.0, 1_559))
        assertNull(RefuelPrice.amountCents(40.0, null))
        assertEquals(1_559L, RefuelPrice.parse("1,559"))
        assertEquals(1_559L, RefuelPrice.parse("1.559"))
        assertNull(RefuelPrice.parse("15"))            // no es un precio por litro razonable
        assertEquals("1,559", RefuelPrice.input(1_559))
        // Sin precio apuntado, sale de importe ÷ cantidad con milésimas (antes «1,55 €/L»).
        assertEquals("1,559 €/L", RefuelPrice.text(Rec("r", "refuel", "Coche", number = 40.0, amountCents = 6_236), "L"))
        assertEquals("0,350 €/kWh", RefuelPrice.text(Rec("r", "refuel", "Coche", extra = mapOf(RefuelPrice.KEY to "350")), "kWh"))
    }

    @Test fun repostajeConPrecioEnPantalla() {
        val store = Store()
        val id = vehicle(store)
        rule.setContent { AllThisIosApp(store, Screen.Vehicle(id)) }
        rule.onNodeWithText("Repostajes").performClick()
        // Una cantidad negativa no se puede guardar (antes se guardaba y estropeaba el consumo).
        go("repostaje-litros").performTextInput("-5")
        go("repostaje-importe").performTextInput("10")
        go("repostaje-guardar").assertIsNotEnabled()
        go("repostaje-litros").performTextReplacement("40")
        go("repostaje-importe").performTextReplacement("")
        go("repostaje-precio").performTextInput("1,559")
        go("repostaje-importe-auto").assertTextContains("62,36", substring = true)
        go("repostaje-guardar").assertIsEnabled().performClick()
        rule.waitForIdle()
        val r = store.data.value.records.single { it.kind == "refuel" }
        assertEquals(6_236L, r.amountCents)
        assertEquals(1_559L, RefuelPrice.of(r))
        assertEquals(40.0, r.number)
        rule.onNodeWithText("1,559 €/L", substring = true).assertExists()
        // VoiceOver: la papelera dice de qué día es.
        rule.onNodeWithContentDescription("Borrar repostaje del ${Format.date(Format.today().toString())}").assertExists()
    }

    private fun js(v: Any?): JsonElement = when (v) { null -> JsonNull; is JsonElement -> v; is Number -> JsonPrimitive(v); is String -> JsonPrimitive(v); is Boolean -> JsonPrimitive(v); else -> error("$v") }
    private fun obj(vararg p: Pair<String, Any?>) = JsonObject(p.associate { it.first to js(it.second) })
    private fun table(name: String, cols: List<String>, vararg rows: List<Any?>) =
        obj("name" to name, "columns" to JsonArray(cols.map(::js)), "rows" to JsonArray(rows.map { JsonArray(it.map(::js)) }))
    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> entries.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return out.toByteArray()
    }

    @Test fun elPrecioPorLitroDeAndroidLlegaYSeCompletaSinBorrar() {
        val tables = JsonArray(listOf(
            table("vehicles", listOf("id", "name", "energy", "odometerKm", "createdAt"), listOf(1, "Coche", "GASOLINE", 62_000, 1)),
            table("vehicle_logs", listOf("id", "vehicleId", "kind", "title", "date", "odometerKm", "amountCents", "quantityMilli", "unitPriceMilli", "fullTank", "createdAt"),
                listOf(1, 1, "FUEL", "", "2026-11-01", 61_600, 6_236, 40_000, 1_559, 1, 1),
                listOf(2, 1, "FUEL", "", "2026-11-20", 62_000, 3_948, 25_000, null, 1, 1)),
        ))
        val data = obj("tables" to tables).toString().encodeToByteArray()
        val manifest = obj("format" to 2, "app" to "AllThis", "appVersion" to "14.3.0").toString().encodeToByteArray()
        val theirs = AndroidImport.readZip(zip("data.json" to data, "prefs.json" to "{}".encodeToByteArray(), "manifest.json" to manifest)) { "android/$it" }.data
        val r1 = theirs.records.single { it.id == "a-vehicle_logs-1" }
        assertEquals(1_559L, RefuelPrice.of(r1)) // antes se perdía
        assertNull(RefuelPrice.of(theirs.records.single { it.id == "a-vehicle_logs-2" }))
        // Lo importado con una versión anterior (sin precio) se completa al volver a importar; lo demás no se toca.
        val old = r1.copy(extra = r1.extra - RefuelPrice.KEY, place = "Mi nota")
        val mine = listOf(old, Rec("a-vehicle_logs-3", "refuel", "Coche", extra = mapOf(RefuelPrice.KEY to "1600")))
        val fixed = RefuelImportFix.repair(mine, theirs.records)
        assertEquals(1_559L, RefuelPrice.of(fixed[0])); assertEquals("Mi nota", fixed[0].place)
        assertEquals(1_600L, RefuelPrice.of(fixed[1]))
        // Por la tienda: importar sobre lo antiguo completa el precio y no duplica nada.
        val store = Store()
        store.update { it.copy(records = listOf(old)) }
        store.mergeIn(theirs)
        assertEquals(1_559L, RefuelPrice.of(store.data.value.records.single { it.id == "a-vehicle_logs-1" }))
        assertEquals(1, store.data.value.records.count { it.id == "a-vehicle_logs-1" })
    }

    // ───────────── 3. Mantenimientos ─────────────

    @Test fun mantenimientoDeAndroidEnEspanolEnFinanzasYVoiceOver() {
        val store = Store()
        val id = vehicle(store)
        val mid = store.saveMaintenance(Maintenance("", id, "oil", "2025-12-01", 40_000.0, 12, 15_000.0))
        store.maintenanceDone(mid, "2026-12-01", 50_000.0, 9_000, true)
        val mv = store.data.value.movements.single()
        assertEquals("Aceite · Coche", mv.note) // antes «oil · Coche»
        assertEquals("Aceite", store.data.value.maintenance.single().history.single().note)
        rule.setContent { AllThisIosApp(store, Screen.Vehicle(id)) }
        rule.onNodeWithText("Mantenimiento").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Borrar Aceite").assertExists() // antes «Borrar oil»
        rule.onNodeWithContentDescription("Editar Aceite").assertExists()
    }

    @Test fun editarUnMantenimientoConservaSuHistorial() {
        val store = Store()
        val id = vehicle(store)
        val history = listOf(RecEntry("2025-06-01", 8_000, 35_000.0, "Aceite"), RecEntry("2026-06-01", 9_000, 45_000.0, "Aceite"))
        val mid = store.saveMaintenance(Maintenance("", id, "oil", "2026-06-01", 45_000.0, 12, 15_000.0, history = history))
        // Sin intervalo no se guarda.
        assertFalse(store.editMaintenance(mid, "oil", "2026-06-01", 45_000.0, null, null))
        rule.setContent { AllThisIosApp(store, Screen.Vehicle(id)) }
        rule.onNodeWithText("Mantenimiento").performClick()
        go("mant-editar-oil").performClick()
        go("mant-editar-meses").performTextReplacement("6")
        go("mant-editar-km").performTextReplacement("10.000")
        go("mant-editar-guardar").performClick()
        rule.waitForIdle()
        val m = store.data.value.maintenance.single()
        assertEquals(6, m.everyMonths); assertEquals(10_000.0, m.everyKm)
        assertEquals("oil", m.type) // el nombre no cambió: sigue la clave de Android
        assertEquals(history, m.history) // antes había que borrarlo (y su historial) para cambiarlo
        assertEquals("2026-12-01", com.allthis.ios.data.GarageCalc.nextDate(m))
    }

    @Test fun mantenimientoOtroConSuNombre() {
        val store = Store()
        val id = vehicle(store)
        rule.setContent { AllThisIosApp(store, Screen.Vehicle(id)) }
        rule.onNodeWithText("Mantenimiento").performClick()
        rule.onNodeWithText("Otro").performClick()
        go("mant-otro-nombre").performTextInput("Bujías")
        go("mant-anadir").performClick()
        rule.waitForIdle()
        assertEquals("Bujías", store.data.value.maintenance.single().type) // antes todos se llamaban «Otro»
    }

    @Test fun garajeVacioExplicaParaQueSirve() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Garage) }
        go("garaje-vacio").assertExists()
        go("ficha").assertExists()
    }

    @Test fun estrellasDeFavoritosDicenDeQuePuntoSonYQueSonBotones() {
        val json = """{"version":0.6,"elements":[{"type":"node","id":303,"lat":42.8455,"lon":-2.6745,"tags":{"amenity":"charging_station","name":"Ayuntamiento","socket:type2":"1","fee":"no"}}]}"""
        com.allthis.ios.data.Net.fake = { url -> if (url.startsWith(com.allthis.ios.data.Chargers.SERVERS[0])) json else null }
        com.allthis.ios.data.Location.fake = com.allthis.ios.data.LatLon(42.8467, -2.6716)
        try {
            val store = Store()
            rule.setContent { AllThisIosApp(store, Screen.Chargers) }
            rule.waitForIdle()
            rule.onNodeWithTag("cerca").performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("estrella-node/303").fetchSemanticsNodes().isNotEmpty() }
            // Antes todas decían «Añadir a favoritos», sin el nombre ni el papel de botón.
            go("estrella-node/303").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            rule.onNodeWithContentDescription("Añadir a favoritos: Ayuntamiento").assertExists()
            rule.onNodeWithTag("estrella-node/303").performClick()
            rule.waitForIdle()
            rule.onAllNodesWithContentDescription("Quitar de favoritos: Ayuntamiento").onFirst().assertExists()
        } finally {
            com.allthis.ios.data.Net.fake = null; com.allthis.ios.data.Location.fake = null
        }
    }

    // ───────────── 4. Aparcamiento: deshacer «Ya he recogido el coche» ─────────────

    @Test fun deshacerRecogerElCocheDevuelveElParquimetro() {
        val store = Store()
        val (id, _) = store.parkAt(43.26, -2.93, "Planta -2")
        assertEquals(null, store.setParkingMeter(id, 90, 10))
        val end = ParkingMeter.endsAt(store.data.value.records.single { it.id == id })
        rule.setContent { AllThisIosApp(store, Screen.Records("garage.parking")) }
        go("recoger-coche").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.records.single { it.id == id }.done)
        go("deshacer-recoger").performClick()
        rule.waitForIdle()
        val r = store.data.value.records.single { it.id == id }
        assertFalse(r.done)
        assertEquals(end, ParkingMeter.endsAt(r))
        go("parquimetro-queda").assertTextContains("Quedan", substring = true)
        // Si ya se borró, deshacer no lo recrea.
        val before = store.data.value.records.single { it.id == id }
        store.pickUpParking(id)
        store.deleteRec(id)
        assertFalse(store.undoPickUpParking(before))
        assertTrue(store.data.value.records.none { it.id == id })
    }

    // ───────────── 5. Lista de la compra: historial limpio ─────────────

    @Test fun desmarcarNoDejaUnaCompraFalsaEnElHistorial() {
        val store = Store()
        store.update { it.copy(shopping = listOf(ShoppingItem("s1", "Leche"))) }
        store.toggleShop("s1")
        assertEquals(1, store.data.value.shopHistory.single().count)
        store.toggleShop("s1") // desmarcado: no se compró
        assertTrue(store.data.value.shopHistory.isEmpty()) // antes quedaba «Leche» comprada hoy
        // Con compras de verdad anteriores, solo se quita la de hoy.
        val hist = ShopHist("Leche", "Lácteos y huevos", 3, 1, listOf("2026-11-01", "2026-11-08", "2026-11-15"))
        store.update { it.copy(shopHistory = listOf(hist)) }
        store.toggleShop("s1"); store.toggleShop("s1")
        val h = store.data.value.shopHistory.single()
        assertEquals(3, h.count); assertEquals(hist.dates, h.dates)
        // «Quizá necesites» no cuenta compras que no hubo.
        assertEquals(listOf("2026-11-01", "2026-11-08", "2026-11-15"), ShopSuggest.history(store.data.value).map { it.date.toString() })
    }

    @Test fun losEjemplosNoEntranEnTuHistorial() {
        val store = Store()
        store.update { it.copy(shopping = listOf(ShoppingItem("demo-shop-1", "Leche", "2", isDemo = true), ShoppingItem("demo-shop-2", "Tomates", isDemo = true))) }
        store.toggleShop("demo-shop-1")
        assertTrue(store.data.value.shopping.single { it.id == "demo-shop-1" }.done)
        assertEquals(1, store.markShopBought(setOf("demo-shop-2")))
        assertTrue(store.data.value.shopHistory.isEmpty()) // antes «Leche» y «Tomates» de ejemplo quedaban como compras tuyas
    }

    // ───────────── 6. Recetas y despensa como Android ─────────────

    @Test fun ingredientesComoAndroid() {
        // Los mismos casos que `RecipesSuppliesClockTest` de Android.
        assertEquals(listOf("arroz", "bomba"), Cook.words("200 g de Arroz bomba"))
        assertEquals(listOf("huevo"), Cook.words("2 huevos"))
        assertEquals(listOf("huevo"), Cook.words("Huevos (ejemplo)"))
        assertEquals(listOf("tomate"), Cook.words("Tomates, maduros"))
        assertEquals(listOf("aceite", "oliva"), Cook.words("2 cucharadas de aceite de oliva"))
        assertEquals(listOf("ajo"), Cook.words("3 dientes de ajo"))
        assertEquals(listOf("harina"), Cook.words("1,5 kg de harina"))
        assertEquals(listOf("cebolla"), Cook.words("una cebolla"))
        assertEquals(listOf("limon"), Cook.words("Limones"))
        assertEquals(listOf("nuez"), Cook.words("100g de nueces"))
        assertEquals(listOf("yogur"), Cook.words("2 uds. de yogures"))
        assertEquals(listOf("sal"), Cook.words("Sal al gusto"))
        assertEquals(listOf("platano"), Cook.words("Plátanos"))
        assertTrue(Cook.same("300 g de arroz", "Arroz bomba"))
        assertTrue(Cook.same("aceite de oliva", "Aceite"))
        assertTrue(Cook.same("Huevos", "huevo"))
        assertTrue(Cook.same("Leche", "Leche (ejemplo)"))
        assertTrue(Cook.same("100 g de nueces", "Nuez"))
        assertFalse(Cook.same("pan rallado", "Pan de molde")) // antes contaba como que lo había
        assertFalse(Cook.same("arroz", "harina"))
        assertFalse(Cook.same("", "harina"))
    }

    @Test fun queCocinarOrdenaPorPorcentajeComoAndroid() {
        fun recipe(id: String, title: String, vararg ing: String) = Rec(id, "recipe", title, place = ing.joinToString("\n"))
        val pantry = listOf("Huevos", "Patatas", "Aceite de oliva", "Arroz (ejemplo)", "Leche", "Pan de molde").mapIndexed { i, t -> Rec("p$i", "pantry", t) }
        val records = pantry + listOf(
            recipe("r0", "Sin ingredientes"), recipe("r1", "Ensalada", "lechuga", "tomate"),
            recipe("r2", "Arroz con leche", "100 g de arroz", "1 l de leche", "azúcar", "canela en rama"),
            recipe("r3", "Tortilla", "4 huevos", "3 patatas", "1 cebolla", "aceite"),
            recipe("r4", "Croquetas", "pan rallado", "leche"),
        )
        val res = Cook.matches(records)
        // A igual porcentaje, la que tiene menos faltantes (Croquetas: 1; Arroz con leche: 2).
        assertEquals(listOf("Tortilla", "Croquetas", "Arroz con leche", "Ensalada"), res.map { it.recipe.title })
        assertEquals(listOf(75, 50, 50, 0), res.map { it.percent })
        assertEquals(listOf("1 cebolla"), res[0].missing)
        assertEquals(listOf("pan rallado"), res[1].missing) // antes valía el pan de molde
        assertEquals(listOf("azúcar", "canela en rama"), res[2].missing)
    }

    @Test fun loQueFaltaDelMenuSinRepetir() {
        val records = listOf(
            Rec("p", "pantry", "Arroz"), Rec("p2", "pantry", "Leche"),
            Rec("r1", "recipe", "Paella", place = "200 g de arroz\n2 tomates\nCebolla"),
            Rec("r2", "recipe", "Pollo asado", place = "1 tomate\nPollo"),
            Rec("m1", "meal", "Paella", date = "2026-12-09"), Rec("m2", "meal", "Pollo asado", date = "2026-12-10"),
        )
        // «1 tomate» es lo mismo que «2 tomates» (antes salían los dos), como `Recipes.missingForMenu` de Android.
        assertEquals(listOf("2 tomates", "Cebolla", "Pollo"), Cook.missingForMenu(AppData(records = records), LocalDate(2026, 12, 8)))
        // Lo pendiente en la lista no se repite, aunque esté en plural o con cantidad.
        assertEquals(listOf("2 tomates", "Pollo"), Cook.missingForMenu(AppData(records = records, shopping = listOf(ShoppingItem("s", "Cebollas", "2"))), LocalDate(2026, 12, 8)))
    }

    @Test fun ingredientesALaCompraConCantidadYSinRepetir() {
        val store = Store()
        store.update { it.copy(shopping = listOf(ShoppingItem("h", "Huevos"))) }
        assertEquals(2, store.addShopMany(listOf("2 huevos", "200 g de harina", "Sal", "sal")))
        val list = store.data.value.shopping
        assertEquals(listOf("Huevos", "Harina", "Sal"), list.map { it.title }) // antes «2 huevos» se repetía y «200 g de harina» iba como nombre
        assertEquals("200 g", list.single { it.title == "Harina" }.quantity)
        assertEquals("Despensa", list.single { it.title == "Harina" }.aisle)
    }

    @Test fun queCocinarEnPantallaConPorcentajeYMensaje() {
        val store = Store()
        store.update { d -> d.copy(records = listOf(Rec("p1", "pantry", "Huevos"), Rec("p2", "pantry", "Patatas"),
            Rec("r1", "recipe", "Tortilla", place = "4 huevos\n3 patatas\n1 cebolla\naceite"))) }
        rule.setContent { AllThisIosApp(store, Screen.Records("home.recipes")) }
        go("cocinar-Tortilla").assertExists()
        rule.onNodeWithText("Tortilla · 50 %").assertExists()
        rule.onNodeWithText("Tienes 2 de 4", substring = true).assertExists()
        go("cocinar-compra-Tortilla").performClick()
        rule.waitForIdle()
        go("cocinar-mensaje").assertTextContains("Añadidos 2", substring = true)
        assertEquals(listOf("Cebolla" to "1", "Aceite" to ""), store.data.value.shopping.map { it.title to it.quantity })
        go("cocinar-compra-Tortilla").performClick()
        rule.waitForIdle()
        go("cocinar-mensaje").assertTextContains("Ya estaba todo", substring = true) // antes «Añadidos 0…»
        assertEquals(2, store.data.value.shopping.size)
    }
}
