package com.allthis.ios

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AndroidImport
import com.allthis.ios.data.AppData
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.Format
import com.allthis.ios.data.GarageCalc
import com.allthis.ios.data.GarageMore
import com.allthis.ios.data.Maintenance
import com.allthis.ios.data.MotionTrips
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecordSpecs
import com.allthis.ios.data.Store
import com.allthis.ios.data.SubMath
import com.allthis.ios.data.registerSubCharge
import com.allthis.ios.data.setSubPaused
import com.allthis.ios.data.setVehicleArchived
import com.allthis.ios.ui.SearchMemory
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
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
 * Tres huecos de paridad con Android que las revisiones marcaban como 🟡 (9-dic): archivar vehículos, suscripciones «En pausa»
 * y el «Quizá quisiste decir» del buscador. Lógica, importación de Android y pulsando como una persona.
 */
class HuecosParidadTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-huecos").toFile().path)
        SearchMemory.clear()
    }

    private val today = LocalDate(2026, 12, 9)

    // ───────────── Copia de Android de prueba ─────────────

    private fun js(v: Any?): JsonElement = when (v) { null -> JsonNull; is Number -> JsonPrimitive(v); is String -> JsonPrimitive(v); is Boolean -> JsonPrimitive(v); else -> error("$v") }
    private fun table(name: String, cols: List<String>, vararg rows: List<Any?>) =
        JsonObject(mapOf("name" to js(name), "columns" to JsonArray(cols.map(::js)), "rows" to JsonArray(rows.map { JsonArray(it.map(::js)) })))

    private fun androidCopy(): AndroidImport.Result {
        val life = listOf("id", "kind", "parentId", "title", "person", "place", "status", "note", "tags", "amountCents", "direction", "date", "endDate", "everyDays", "target", "progress", "unit", "done", "doneAt", "isDemo", "createdAt")
        val tables = JsonArray(listOf(
            table("vehicles", listOf("id", "name", "make", "model", "plate", "kind", "energy", "odometerKm", "itvDue", "archived", "createdAt"),
                listOf(1, "Coche", "Seat", "Ibiza", "1234ABC", "CAR", "GASOLINE", 50_000, "2027-03-01", 0, 1),
                listOf(2, "Furgoneta vieja", "Renault", "Kangoo", "9999XYZ", "CAR", "DIESEL", 210_000, "2027-01-10", 1, 1)),
            table("vehicle_logs", listOf("id", "vehicleId", "kind", "title", "date", "odometerKm", "amountCents", "quantityMilli", "fullTank", "nextDate", "nextKm", "note", "createdAt"),
                listOf(1, 2, "FUEL", "", "2025-05-01", 200_000, 7_000, 45_000, 1, null, null, "", 1),
                listOf(2, 2, "MAINTENANCE", "oil", "2025-04-01", 199_000, 12_000, null, null, "2026-04-01", 214_000, "", 1)),
            table("life_records", life,
                listOf(11, "DRIVE", null, "Mudanza", "Furgoneta vieja", "", "PERSONAL", "", "", null, "", "2025-05-02", null, null, null, null, "m=12000;veh=2", 0, null, 0, 1)),
            table("fin_subscriptions", listOf("id", "name", "amountCents", "currency", "period", "nextCharge", "trialEnds", "status", "categoryKey", "remindDaysBefore", "startedOn", "note", "isDemo", "createdAt"),
                listOf(1, "Música", 1099, "EUR", "MONTHLY", "2026-12-20", null, "ACTIVE", null, 0, "2025-01-01", "", 0, 1),
                listOf(2, "Gimnasio", 3000, "EUR", "MONTHLY", "2026-12-15", null, "PAUSED", null, 2, "2024-01-01", "Lesión", 0, 1)),
        ))
        val zip = ByteArrayOutputStream().also { bos ->
            ZipOutputStream(bos).use { z -> z.putNextEntry(ZipEntry("data.json")); z.write(JsonObject(mapOf("tables" to tables)).toString().encodeToByteArray()); z.closeEntry() }
        }.toByteArray()
        return AndroidImport.readZip(zip) { "android/$it" }
    }

    // ───────────── 1. Garaje: archivar vehículos ─────────────

    private fun vehicle(id: String, title: String, archived: Boolean = false) =
        Rec(id, "vehicle", title, date = "2026-12-20", endDate = "2027-01-05", extra = if (archived) mapOf(GarageMore.KEY_ARCHIVED to "1") else emptyMap())

    @Test fun archivadoNoAvisaNiSeProponeYSeRecupera() {
        val d = AppData(records = listOf(vehicle("v1", "Coche"), vehicle("v2", "Moto", archived = true)),
            maintenance = listOf(Maintenance("m2", "v2", "Aceite", "2026-01-01", everyMonths = 12)), garageStages = listOf(7, 0))
        val plan = GarageCalc.reminders(d, 9)
        assertTrue(plan.isNotEmpty())
        assertTrue(plan.all { ".v1." in it.id }, plan.map { it.id }.toString())
        assertEquals(listOf("v1"), GarageMore.active(d.records).map { it.id })
        assertEquals("v1", MotionTrips.defaultVehicle(d.records)?.id)
        // Lista genérica de vehículos: el archivado, con su insignia y al final.
        assertEquals("Archivado", RecordSpecs.vehicles.badge(d.records[1], today)?.text)
        assertEquals(listOf("Coche", "Moto"), d.records.sortedBy { RecordSpecs.vehicles.sortKey(it, today) }.map { it.title })

        // Archivar y desarchivar no borra nada (ni el resto de la ficha).
        val store = Store()
        val id = store.saveRec(Rec("", "vehicle", "Coche", place = "1234ABC", extra = mapOf("fuel" to "Diésel")))
        store.setVehicleArchived(id, true)
        val a = store.data.value.records.single { it.id == id }
        assertTrue(GarageMore.archived(a)); assertEquals("1234ABC", a.place); assertEquals("Diésel", a.extra["fuel"])
        store.setVehicleArchived(id, false)
        val b = store.data.value.records.single { it.id == id }
        assertFalse(GarageMore.archived(b)); assertFalse(GarageMore.KEY_ARCHIVED in b.extra); assertEquals("Diésel", b.extra["fuel"])
    }

    @Test fun copiaAntiguaSinElCampoSigueIgual() {
        // Un vehículo guardado antes de la 0.11 (sin la clave) está en uso.
        val old = """{"records":[{"id":"v","kind":"vehicle","title":"Coche"}]}"""
        val d = Json { ignoreUnknownKeys = true }.decodeFromString(AppData.serializer(), old)
        assertEquals(listOf("v"), GarageMore.active(d.records).map { it.id })
    }

    @Test fun androidTraeLosArchivadosMarcadosConSuHistorial() {
        val d = androidCopy().data
        val vs = d.records.filter { it.kind == "vehicle" }.associateBy { it.title }
        assertEquals(setOf("Coche", "Furgoneta vieja"), vs.keys)
        assertFalse(GarageMore.archived(vs.getValue("Coche")))
        val old = vs.getValue("Furgoneta vieja")
        assertTrue(GarageMore.archived(old))
        assertEquals("9999XYZ", old.place)
        // Su repostaje, su mantenimiento y el trayecto siguen enlazados a él.
        assertEquals(1, GarageCalc.refuels(d.records, old).size)
        assertEquals(old.id, d.maintenance.single().vehicleId)
        assertEquals(old.id, d.records.single { it.kind == "drive" }.extra["vehicle"])
        // Y no avisa.
        assertTrue(GarageCalc.reminders(d.copy(garageStages = listOf(0, 7, 30, 180)), 9).none { ".${old.id}." in it.id })
    }

    @Test fun pantallaArchivarYVerArchivados() {
        val store = Store()
        val id = store.saveRec(Rec("", "vehicle", "Coche", place = "1234ABC"))
        store.saveRec(Rec("", "vehicle", "Moto"))
        rule.setContent { AllThisIosApp(store, Screen.Vehicle(id)) }
        rule.onNodeWithTag("vehiculo-archivar").performClick()
        rule.waitForIdle()
        assertTrue(GarageMore.archived(store.data.value.records.single { it.id == id }))
        rule.onNodeWithTag("vehiculo-archivado").assertExists()
        rule.onNodeWithTag("vehiculo-desarchivar").performClick()
        rule.waitForIdle()
        assertFalse(GarageMore.archived(store.data.value.records.single { it.id == id }))
        rule.onNodeWithTag("vehiculo-archivado").assertDoesNotExist()
        store.setVehicleArchived(id, true)
    }

    @Test fun miGarajeEnsenaLosArchivadosAparte() {
        val store = Store()
        val id = store.saveRec(Rec("", "vehicle", "Coche"))
        store.saveRec(Rec("", "vehicle", "Moto"))
        store.setVehicleArchived(id, true)
        rule.setContent { AllThisIosApp(store, Screen.Garage) }
        rule.onNodeWithTag("vehiculo-Moto").assertExists()
        rule.onNodeWithTag("vehiculo-Coche").assertDoesNotExist()
        rule.onNodeWithTag("archivado-Coche").assertDoesNotExist()
        rule.onNodeWithTag("vehiculos-archivados").assertTextContains("Archivados (1)", substring = true).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("archivado-Coche").assertExists()
    }

    // ───────────── 2. Suscripciones «En pausa» ─────────────

    private fun sub(id: String, cents: Long, paused: Boolean = false, done: Boolean = false) =
        Rec(id, "subscription", id, amountCents = cents, status = "Mes", date = "2026-12-20", done = done, extra = if (paused) mapOf(SubMath.PAUSED to "1") else emptyMap())

    @Test fun enPausaNoSumaNiAvisaNiApuntaElCobro() {
        val l = listOf(sub("Música", 1_000), sub("Gimnasio", 3_000, paused = true), sub("Vieja", 500, done = true))
        val text = RecordSpecs.subscriptions.summary(l, today)!!
        assertTrue(text.startsWith("Unos ${Format.money(1_000)} al mes · ${Format.money(12_000)} al año"), text)
        assertTrue(text.endsWith("1 en pausa"), text)
        assertTrue(SubMath.counts(l[0])); assertFalse(SubMath.counts(l[1])); assertFalse(SubMath.counts(l[2]))
        assertEquals("En pausa", RecordSpecs.subscriptions.badge(l[1], today)?.text)
        assertTrue(SubMath.reminder(l[0], today) != null)
        assertNull(SubMath.reminder(l[1], today))

        val store = Store()
        val id = store.saveRec(sub("Gimnasio", 3_000).copy(id = "", date = "2026-12-01"))
        store.setSubPaused(id, true)
        store.registerSubCharge(id, "2026-12-01")
        assertTrue(store.data.value.movements.isEmpty())
        assertEquals("2026-12-01", store.data.value.records.single { it.id == id }.date)
        // Reanudar: vuelve a contar y no se ha perdido nada.
        store.setSubPaused(id, false)
        val r = store.data.value.records.single { it.id == id }
        assertFalse(SubMath.paused(r)); assertEquals(3_000L, r.amountCents)
        store.registerSubCharge(id, "2026-12-01")
        assertEquals(1, store.data.value.movements.size)
    }

    @Test fun androidConservaLaPausa() {
        val d = androidCopy().data
        val gym = d.records.single { it.id == "a-fin_subscriptions-2" }
        assertTrue(SubMath.paused(gym)); assertFalse(gym.done)
        assertEquals("Lesión", gym.note) // ya no se añade «En pausa» a la nota
        assertEquals("2 días antes", gym.extra[SubMath.REMIND])
        assertFalse(SubMath.paused(d.records.single { it.id == "a-fin_subscriptions-1" }))
        val subs = d.records.filter { it.kind == "subscription" }
        assertTrue(RecordSpecs.subscriptions.summary(subs, today)!!.startsWith("Unos ${Format.money(1_099)} al mes"))
    }

    @Test fun pantallaPonerEnPausaYReanudar() {
        val store = Store()
        val id = store.saveRec(sub("Gimnasio", 3_000).copy(id = "", date = "2026-12-01"))
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("subscription", id)) }
        fun go(tag: String) = rule.onNodeWithTag(tag).performScrollTo()
        go("apuntar-cobro"); rule.onNodeWithTag("apuntar-cobro").assertExists()
        go("sub-pausa"); rule.onNodeWithTag("sub-pausa").assertTextContains("Poner en pausa").performClick()
        rule.waitForIdle()
        assertTrue(SubMath.paused(store.data.value.records.single { it.id == id }))
        rule.onNodeWithTag("sub-en-pausa").assertExists()
        rule.onNodeWithTag("apuntar-cobro").assertDoesNotExist()
        go("sub-pausa"); rule.onNodeWithTag("sub-pausa").assertTextContains("Reanudar").performClick()
        rule.waitForIdle()
        assertFalse(SubMath.paused(store.data.value.records.single { it.id == id }))
    }

    // ───────────── 3. Buscador: «Quizá quisiste decir» ─────────────

    @Test fun quizaQuisisteDecir() {
        val store = Store()
        store.saveNote(null, "Seguro del coche", "Póliza de Mapfre")
        store.saveNote(null, "Nómina de julio", "")
        val d = store.data.value
        // Errata de una letra: propone la palabra que sí está, y con ella hay resultado exacto.
        assertEquals("seguro mapfre", DataSearch.didYouMean(d, "seguro mapfra"))
        assertEquals("nomina", DataSearch.didYouMean(d, "nomona"))
        // Con resultados exactos, palabras cortas o nada parecido: no se propone nada.
        assertNull(DataSearch.didYouMean(d, "seguro"))
        assertNull(DataSearch.didYouMean(d, "nom"))
        assertNull(DataSearch.didYouMean(d, "xyz"))
        assertNull(DataSearch.didYouMean(d, "zanahoria"))
        // Por sección: en «Tareas» no hay esa palabra.
        assertNull(DataSearch.didYouMean(d, "mapfra", group = "Tareas"))
        // La fecha escrita se conserva.
        assertEquals("nomina 15/7", DataSearch.didYouMean(d, "nomona 15/7"))
    }

    @Test fun pantallaQuizaQuisisteDecir() {
        val store = Store()
        store.saveNote(null, "Seguro del coche", "Póliza de Mapfre")
        rule.setContent { AllThisIosApp(store, Screen.Search) }
        rule.onNodeWithTag("buscar-todo").performTextInput("mapfra")
        rule.waitForIdle()
        rule.onNodeWithTag("quisiste-decir").assertTextContains("Quizá quisiste decir: mapfre").performClick()
        rule.waitForIdle()
        assertEquals("mapfre", SearchMemory.query)
        rule.onNodeWithTag("quisiste-decir").assertDoesNotExist()
        rule.onNodeWithText("Seguro del coche").assertExists()
    }
}
