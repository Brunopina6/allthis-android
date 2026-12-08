package com.allthis.ios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AndroidImport
import com.allthis.ios.data.AndroidImportException
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Device
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.Store
import com.allthis.ios.data.Zip
import com.allthis.ios.data.Appointments
import com.allthis.ios.data.CycleDays
import com.allthis.ios.data.InventoryFields
import com.allthis.ios.data.InventoryMore
import com.allthis.ios.data.InventoryMaint
import com.allthis.ios.data.Maint
import com.allthis.ios.data.StepDay
import com.allthis.ios.data.ErrandCalc
import com.allthis.ios.data.PantryEnd
import com.allthis.ios.data.LastTimeEvery
import com.allthis.ios.data.MeterChange
import com.allthis.ios.data.PackItem
import com.allthis.ios.data.PetEvents
import com.allthis.ios.data.RoutineSteps
import com.allthis.ios.data.TripPlan
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Traer los datos de Android: el cifrado y la descompresión se comparan con las clases de Java que usa la app de Android,
 * y la copia de prueba se construye exactamente como `SecureStream` + `BackupEngine` (cabecera, bloques de 64 KB, ZIP y data.json).
 */
class AndroidImportTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-android").toFile().path)
        Device.written.clear()
        BackupFiles.bytesToPick = null
    }

    // ---------- Cifrado y compresión, contra Java ----------

    @Test fun sha256YPbkdf2ComoJava() {
        val rnd = Random(7)
        for (len in listOf(0, 1, 55, 56, 63, 64, 65, 200)) {
            val m = rnd.nextBytes(len)
            assertContentEquals(MessageDigest.getInstance("SHA-256").digest(m), com.allthis.ios.data.Sha256.digest(m), "SHA-256 de $len bytes")
        }
        for ((pw, it) in listOf("clave" to 1, "Contraseña ñ €" to 2, "x".repeat(100) to 50, "" to 3, "recuperación-larga-2026" to 1000)) {
            val salt = rnd.nextBytes(16)
            val java = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pw.toCharArray(), salt, it, 256)).encoded
            assertContentEquals(java, com.allthis.ios.data.Pbkdf2.sha256(pw, salt, it), "PBKDF2 «$pw» $it vueltas")
        }
    }

    @Test fun vueltasRealesDeAndroid() {
        val salt = ByteArray(16) { it.toByte() }
        val t0 = System.nanoTime()
        val mine = com.allthis.ios.data.Pbkdf2.sha256("contraseña de recuperación", salt, 600_000)
        println("PBKDF2 600000 vueltas: ${(System.nanoTime() - t0) / 1_000_000} ms")
        val java = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec("contraseña de recuperación".toCharArray(), salt, 600_000, 256)).encoded
        assertContentEquals(java, mine)
    }

    @Test fun aesGcmComoJava() {
        val rnd = Random(11)
        for (len in listOf(0, 1, 15, 16, 17, 100, 4096, 64 * 1024)) {
            val key = rnd.nextBytes(32); val nonce = rnd.nextBytes(12); val aad = rnd.nextBytes(43); val plain = rnd.nextBytes(len)
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce)); updateAAD(aad) }
            val ct = c.doFinal(plain)
            val aes = com.allthis.ios.data.Aes(key)
            assertContentEquals(plain, com.allthis.ios.data.Gcm.decrypt(aes, nonce, aad, ct), "GCM de $len bytes")
            // Cualquier cambio (texto, etiqueta o datos asociados) se detecta.
            val bad = ct.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
            assertNull(com.allthis.ios.data.Gcm.decrypt(aes, nonce, aad, bad))
            assertNull(com.allthis.ios.data.Gcm.decrypt(aes, nonce, aad + 1, ct))
        }
    }

    @Test fun descomprimeComoJava() {
        val rnd = Random(3)
        val texto = (1..4000).joinToString(" ") { "nota $it de prueba ${it % 17}" }.encodeToByteArray()
        for (data in listOf(ByteArray(0), byteArrayOf(42), texto, rnd.nextBytes(70_000), ByteArray(300_000) { (it % 7).toByte() })) {
            for (level in listOf(Deflater.NO_COMPRESSION, Deflater.BEST_SPEED, Deflater.DEFAULT_COMPRESSION, Deflater.BEST_COMPRESSION)) {
                val zip = zipOf(listOf("a/b.bin" to data, "otro.txt" to "hola".encodeToByteArray()), level)
                val entries = Zip.entries(zip)
                assertEquals(listOf("a/b.bin", "otro.txt"), entries.map { it.name })
                assertContentEquals(data, Zip.read(zip, entries[0]), "${data.size} bytes, nivel $level")
                assertEquals("hola", Zip.read(zip, entries[1]).decodeToString())
            }
        }
    }

    // ---------- La copia entera ----------

    @Test fun leeLaCopiaYColocaCadaCosa() {
        val r = AndroidImport.read(androidBackup("mi clave"), "mi clave")
        val d = r.data
        assertEquals(listOf("Lista del súper"), d.notes.map { it.title })
        // Revisión de la agenda (8-dic): las etiquetas van a su campo (antes «#casa» se añadía al texto) y el título de la tarea
        // queda como en Android, con sus notas aparte (antes se pegaba «— antes de las 14» al título). No se pierde nada.
        assertTrue(d.notes[0].body.contains("leche") && d.notes[0].tags == listOf("casa"))
        // Las tareas que crean otros módulos y los datos de ejemplo no se traen.
        assertEquals(listOf("Llamar al banco"), d.tasks.map { it.title })
        assertEquals("antes de las 14", d.tasks[0].notes)
        assertEquals("2026-12-20", d.tasks[0].due)
        assertEquals(1, d.movements.size)
        assertEquals("Supermercado", d.movements[0].category)
        assertEquals(2350, d.movements[0].cents)
        assertEquals(listOf("Vacaciones"), d.events.map { it.title })
        assertEquals(listOf("Pan"), d.shopping.map { it.title })

        val plant = d.records.single { it.kind == "plant" }
        assertEquals(listOf("2026-12-01", "2026-12-05"), plant.history)
        assertEquals(3, plant.everyDays)
        val gift = d.records.single { it.kind == "gift" }
        assertEquals("Ana", gift.person); assertEquals("Libro", gift.title)
        assertTrue(d.records.any { it.kind == "person" && it.title == "Ana" && it.date == "1990-02-28" })
        assertEquals("Le debo", d.records.single { it.id == "a-life_records-20" }.status)
        assertEquals(listOf("Mañana" to "Beber agua\nHacer la cama"), d.records.filter { it.kind == "routine" }.map { it.status to it.note })
        assertEquals(14, d.records.single { it.kind == "lasttime" }.everyDays)
        val period = d.records.filter { it.kind == "period" }
        assertEquals(listOf("2026-11-03" to 3.0, "2026-12-01" to 1.0), period.map { it.date to it.number })
        // Campo protegido en Android ({"sec": …}): llega en claro dentro de la copia cifrada.
        assertEquals("Pasaporte", d.records.single { it.kind == "document" }.title)
        assertEquals("Identidad", d.records.single { it.kind == "document" }.status)

        assertEquals(1, d.clock.size)
        assertEquals(30, d.clock[0].pauseMinutes)
        assertEquals(37.5, d.weeklyHours)

        assertEquals(1, d.files.size)
        assertEquals(FileKind.PDF, d.files[0].kind)
        assertEquals("Pasaporte", d.files[0].name)
        assertContentEquals("%PDF-1.4 prueba".encodeToByteArray(), r.files.single().second)
        assertEquals("14.2.0", r.appVersion)
    }

    @Test fun contrasenaIncorrectaYArchivoAjeno() {
        val e = assertFailsWith<AndroidImportException> { AndroidImport.read(androidBackup("buena"), "mala") }
        assertTrue(e.message!!.contains("Contraseña incorrecta"))
        assertFailsWith<AndroidImportException> { AndroidImport.read("{}".encodeToByteArray(), "x") }
        // Copia cortada: se avisa y no se importa nada.
        val b = androidBackup("buena")
        assertFailsWith<AndroidImportException> { AndroidImport.read(b.copyOf(b.size - 10), "buena") }
    }

    @Test fun importarDosVecesNoDuplicaNiBorra() {
        val store = Store()
        store.saveNote(null, "Mía", "del iPhone")
        val r = AndroidImport.read(androidBackup("k"), "k")
        val first = store.importAndroid(r)
        assertTrue(first.startsWith("Traído de Android"), first)
        assertEquals(setOf("Mía", "Lista del súper"), store.data.value.notes.map { it.title }.toSet())
        assertContentEquals("%PDF-1.4 prueba".encodeToByteArray(), Device.written[store.data.value.files.single().path])
        val again = store.importAndroid(AndroidImport.read(androidBackup("k"), "k"))
        assertTrue(again.startsWith("Ya estaba todo"), again)
        assertEquals(2, store.data.value.notes.size)
    }

    @Test fun traeLosAjustesDeAndroidSinPisarLosDelIPhone() {
        val prefs = """{"user_name":"Ana","seconds":true,"snooze_minutes":15,"disabled_modules":{"set":["iptv"]},"quiet_enabled":true,"quiet_start":1380,"quiet_end":420,"cycle_reminder":true}"""
        val r = AndroidImport.read(androidBackup("k", prefs), "k")
        assertEquals("Ana", (r.prefs!!["user_name"] as JsonPrimitive).content)
        val store = Store()
        store.update { it.copy(snoozeMinutes = 30) }
        val msg = store.importAndroid(r)
        assertTrue(msg.contains("4 ajustes de Android"), msg)
        val d = store.data.value
        assertEquals("Ana", d.userName)
        assertTrue(d.showSeconds)
        assertEquals(30, d.snoozeMinutes, "Lo cambiado en el iPhone no se toca")
        assertEquals(listOf("iptv"), d.disabledModules)
        assertEquals(Triple(true, 1380, 420), Triple(d.quietOn, d.quietFrom, d.quietTo))
        assertTrue(!d.cycleReminder, "Los avisos que piden permiso se activan a mano")
        // Otra vez: ni datos ni ajustes nuevos.
        val again = store.importAndroid(AndroidImport.read(androidBackup("k", prefs), "k"))
        assertTrue(again.startsWith("Ya estaba todo") && !again.contains("ajuste"), again)
        // Copia sin prefs.json legible: se importan los datos igual.
        assertNull(AndroidImport.read(androidBackup("k", "no es json"), "k").prefs)
    }

    @Test fun desdeAjustesConLaContrasena() {
        val store = Store()
        BackupFiles.bytesToPick = androidBackup("recuperación")
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("traer-android"))
        rule.onNodeWithTag("elegir-android").performScrollTo().performClick()
        rule.onNodeWithTag("clave-android").performScrollTo().performTextInput("recuperación")
        rule.onNodeWithTag("abrir-android").performScrollTo().performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("resumen-android").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("confirmar-android").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.notes.any { it.title == "Lista del súper" })
        assertTrue(store.data.value.records.any { it.kind == "plant" })
    }

    // ---------- Copia de prueba con el formato de Android ----------

    private fun zipOf(entries: List<Pair<String, ByteArray>>, level: Int = Deflater.BEST_SPEED): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z -> z.setLevel(level); for ((n, b) in entries) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return bos.toByteArray()
    }

    private fun js(v: Any?): JsonElement = when (v) { null -> JsonNull; is JsonElement -> v; is Number -> JsonPrimitive(v); is String -> JsonPrimitive(v); is Boolean -> JsonPrimitive(v); else -> error("$v") }
    private fun obj(vararg p: Pair<String, Any?>) = JsonObject(p.associate { it.first to js(it.second) })
    private fun table(name: String, cols: List<String>, vararg rows: List<Any?>) =
        obj("name" to name, "columns" to JsonArray(cols.map(::js)), "rows" to JsonArray(rows.map { JsonArray(it.map(::js)) }))

    /** Equipaje, itinerario, citas de mascotas, lecturas con contador cambiado, inventario, citas médicas, periodos y días del ciclo. */
    @Test fun listasYCamposPropiosDeAndroid() {
        val dec20 = 1_797_724_800_000L
        val life = listOf("id", "kind", "parentId", "title", "person", "place", "status", "note", "tags", "amountCents", "direction", "date", "endDate", "everyDays", "target", "progress", "unit", "done", "doneAt", "isDemo", "createdAt")
        fun lr(id: Int, kind: String, parent: Int?, title: String, place: String = "", status: String = "", date: String? = null, progress: Long? = null, unit: String = "", done: Int = 0) =
            listOf(id, kind, parent, title, "", place, status, "", "", null, "", date, null, null, null, progress, unit, done, null, 0, 1)
        val tables = JsonArray(listOf(
            table("life_records", life,
                lr(1, "TRIP", null, "Lisboa", date = "2026-12-20"),
                lr(2, "PACK_ITEM", 1, "Cargador", done = 1), lr(3, "PACK_ITEM", 1, "Pasaporte"),
                lr(4, "ITINERARY", 1, "Alfama", place = "Lisboa", date = "2026-12-21", unit = "17:00"),
                lr(5, "PET", null, "Luna", status = "Perro"),
                lr(6, "PET_EVENT", 5, "Rabia", status = "VACCINE", date = "2026-12-28"), lr(7, "PET_EVENT", 5, "Revisión", status = "VET", date = "2026-11-01", done = 1),
                lr(8, "SUPPLY", null, "Luz", status = "POWER"),
                lr(9, "SUPPLY_READING", 8, "", date = "2026-11-01", progress = 1_000_000), lr(10, "SUPPLY_READING", 8, "", status = "METER_CHANGED", date = "2026-12-01", progress = 5_000)),
            table("home_items", listOf("id", "name", "room", "brand", "model", "serialNumber", "store", "note", "archived", "createdAt"), listOf(1, "Lavadora", "Cocina", "Bosch", "Serie 4", "WAN123", "", "Ruido", 0, 1)),
            table("health_appointments", listOf("id", "title", "professional", "place", "at", "remindMinutesBefore", "note", "createdAt"), listOf(1, "Oculista", "Dra. Gil", "Clínica", dec20 + 10 * 3_600_000, 60, "", 1)),
            table("last_time_items", listOf("id", "title", "category", "every", "lastDone", "note", "archived", "isDemo", "createdAt"), listOf(1, "Revisar caldera", "", "1:YEARS", "2026-02-01", "", 0, 0, 1)),
            table("routines", listOf("id", "name", "kind", "persistMinutes", "active", "isDemo", "createdAt"), listOf(1, "Noche", "NIGHT", 15, 1, 0, 1)),
            table("cycle_days", listOf("id", "date", "flow", "symptoms", "mood", "note", "isDemo", "createdAt"),
                listOf(1, "2026-11-03", "MEDIUM", "CRAMPS,TIRED", "SENSITIVE", "", 0, 1), listOf(2, "2026-11-04", "LIGHT", "", "", "", 0, 1)),
        ))
        val data = obj("tables" to tables).toString().encodeToByteArray()
        val manifest = obj("format" to 2, "app" to "AllThis", "appVersion" to "14.2.0").toString().encodeToByteArray()
        val d = AndroidImport.read(secureStream(zipOf(listOf("data.json" to data, "prefs.json" to "{}".encodeToByteArray(), "manifest.json" to manifest)), "k", 1000, 300), "k").data
        val trip = d.records.single { it.kind == "trip" }
        assertEquals(listOf(PackItem("Cargador", true), PackItem("Pasaporte")), TripPlan.pack(trip))
        assertEquals(listOf(Triple("2026-12-21", "17:00", "Alfama")), TripPlan.stops(trip).map { Triple(it.date, it.time, it.title) })
        val pet = PetEvents.list(d.records.single { it.kind == "pet" })
        assertEquals(listOf("Vacuna" to false, "Veterinario" to true), pet.sortedByDescending { it.date }.map { it.kind to it.done })
        val readings = d.records.filter { it.kind == "supply" }.sortedBy { it.date }
        assertEquals(listOf(false, true), readings.map { MeterChange.changed(it) })
        val inv = d.records.single { it.kind == "inventory" }
        assertEquals(listOf("Bosch", "Serie 4", "WAN123"), listOf(InventoryFields.BRAND, InventoryFields.MODEL, InventoryFields.SERIAL).map { inv.extra[it] })
        assertEquals("Ruido", inv.note)
        val appt = d.records.single { it.kind == "appointment" }
        assertEquals("Clínica", appt.place)
        assertEquals("1 hora antes", appt.extra[Appointments.REMIND])
        assertTrue(Regex("\\d{2}:\\d{2}").matches(appt.extra[Appointments.TIME].orEmpty()))
        val lt = d.records.single { it.kind == "lasttime" }
        assertEquals(1 to "Años", lt.everyDays to lt.extra[LastTimeEvery.UNIT])
        assertEquals("Cada 15 min", d.records.single { it.kind == "routine" }.extra[RoutineSteps.NAG])
        val day = d.records.single { it.kind == "cycleday" }
        assertEquals(Triple("2026-11-03", "Dolor abdominal, Cansancio", "Sensible"), Triple(day.date, day.extra[CycleDays.SYMPTOMS], day.extra[CycleDays.MOOD]))
    }

    /** Cuarta vuelta: los días con pasos a medias de las rutinas, los días hechos de cada mantenimiento y la espera de las gestiones. */
    @Test fun pasosAMediasYMantenimientosHechosDeAndroid() {
        val tables = JsonArray(listOf(
            table("routines", listOf("id", "name", "kind", "active", "isDemo", "createdAt"), listOf(1, "Noche", "NIGHT", 1, 0, 1)),
            table("routine_steps", listOf("id", "routineId", "title", "sortOrder"), listOf(7, 1, "Lavarse los dientes", 2), listOf(5, 1, "Recoger", 1), listOf(9, 1, "Leer", 3)),
            table("routine_runs", listOf("routineId", "date", "doneSteps", "completedAt"),
                listOf(1, "2026-12-01", "5,7,9", 5), listOf(1, "2026-12-02", "9,5", null), listOf(1, "2026-12-03", "", null), listOf(1, "2026-12-04", "99", null)),
            table("home_items", listOf("id", "name", "room", "archived", "createdAt"), listOf(1, "Aire acondicionado", "Salón", 0, 1)),
            table("home_maintenance", listOf("id", "itemId", "title", "templateKey", "intervalMonths", "lastDone", "provider", "note", "createdAt"),
                listOf(4, 1, "", "ac", 3, "2026-09-01", "", "Con agua y jabón", 1)),
            table("home_logs", listOf("id", "itemId", "maintenanceId", "kind", "title", "date", "createdAt"),
                listOf(1, 1, 4, "SERVICE", "Filtros", "2026-06-01", 1), listOf(2, 1, 4, "SERVICE", "Filtros", "2026-09-01", 1), listOf(3, 1, null, "REPAIR", "Fuga", "2026-07-01", 1)),
            table("errands", listOf("id", "title", "status", "waitingSince", "responseDays", "createdAt"), listOf(1, "Licencia", "SUBMITTED", "2026-11-20", 30, 1)),
        ))
        val data = obj("tables" to tables).toString().encodeToByteArray()
        val manifest = obj("format" to 2, "app" to "AllThis", "appVersion" to "14.3.0").toString().encodeToByteArray()
        val d = AndroidImport.read(secureStream(zipOf(listOf("data.json" to data, "prefs.json" to "{}".encodeToByteArray(), "manifest.json" to manifest)), "k", 1000, 300), "k").data
        // Rutina: el día completo va al historial; el día a medias, con sus pasos en el orden de la rutina; los vacíos o con pasos que ya no existen, no.
        val rt = d.records.single { it.kind == "routine" }
        assertEquals("Recoger\nLavarse los dientes\nLeer", rt.note)
        assertEquals(listOf("2026-12-01"), rt.history)
        assertEquals(listOf(StepDay("2026-12-02", listOf("Recoger", "Leer"))), RoutineSteps.log(rt))
        val past = RoutineSteps.past(rt, kotlinx.datetime.LocalDate(2026, 12, 7))
        assertEquals(listOf("2026-12-02" to false, "2026-12-01" to true), past.map { it.date to it.complete })
        assertEquals(2 to 3, past[0].done.size to past[0].total)
        // Mantenimiento: plantilla, cada 3 meses, última vez y los días hechos de `home_logs` (la reparación sin mantenimiento no cuenta).
        val m = InventoryMaint.list(d.records.single { it.kind == "inventory" }).single()
        assertEquals(Maint("a4", "", "ac", 3, "Meses", "2026-09-01", note = "Con agua y jabón", history = listOf("2026-06-01", "2026-09-01")), m)
        assertEquals("Limpiar los filtros del aire acondicionado", InventoryMaint.title(m))
        // Gestión presentada: «esperando desde» tal cual viene de Android.
        assertEquals("2026-11-20", d.records.single { it.kind == "errand" }.extra[ErrandCalc.SENT])
    }

    /** Tercera vuelta: inventario con compra, garantía y plantillas; gestiones con historial; despensa tirada; gas en kWh; antelaciones libres; relaciones del ciclo. */
    @Test fun inventarioGestionesDespensaGasAvisosYCicloDeAndroid() {
        val dec20 = 1_797_724_800_000L
        val day = 86_400_000L
        val life = listOf("id", "kind", "parentId", "title", "person", "place", "status", "note", "tags", "amountCents", "direction", "date", "endDate", "everyDays", "target", "progress", "unit", "done", "doneAt", "isDemo", "createdAt")
        fun lr(id: Int, kind: String, parent: Int?, title: String, status: String = "", date: String? = null, progress: Long? = null, done: Int = 0, doneAt: String? = null) =
            listOf(id, kind, parent, title, "", "", status, "", "", null, "", date, null, null, null, progress, "", done, doneAt, 0, 1)
        val tables = JsonArray(listOf(
            table("life_records", life,
                lr(1, "PANTRY", null, "Lechuga", status = "FRIDGE", date = "2026-12-01", done = 1, doneAt = "2026-12-03"),
                lr(2, "PANTRY", null, "Arroz", status = "PANTRY", done = 1),
                lr(3, "SUPPLY", null, "Gas", status = "GAS_KWH"), lr(4, "SUPPLY_READING", 3, "", date = "2026-11-01", progress = 5_000_000),
                lr(5, "SUPPLY", null, "Gas viejo", status = "GAS_M3"), lr(6, "SUPPLY_READING", 5, "", date = "2026-11-01", progress = 100_000)),
            table("life_record_logs", listOf("id", "recordId", "date", "note", "value", "createdAt"), listOf(1, 1, "2026-12-03", "Tirado", null, 1)),
            table("home_items", listOf("id", "name", "category", "room", "brand", "model", "serialNumber", "purchaseDate", "priceCents", "store", "warrantyMonths", "note", "archived", "createdAt"),
                listOf(1, "Caldera", "APPLIANCE", "Cocina", "", "", "", "2025-03-01", null, "", 24, "", 0, 1)),
            table("home_maintenance", listOf("id", "itemId", "title", "templateKey", "intervalMonths", "lastDone", "provider", "note", "createdAt"),
                listOf(1, 1, "Revisión de la caldera de gas", "boiler", 24, "2025-03-10", "Gasfitter", "", 1), listOf(2, 1, "Purgar", null, 12, "2025-10-01", "", "", 1)),
            table("errands", listOf("id", "title", "status", "priority", "contact", "organism", "fileNumber", "nextAction", "note", "createdAt"),
                listOf(1, "Beca", "WAITING", "NORMAL", "", "Ayuntamiento", "", "Llamar el lunes", "", 1)),
            table("errand_logs", listOf("id", "errandId", "at", "text"), listOf(1, 1, dec20, "Creada · Pendiente"), listOf(2, 1, dec20 + day, "Estado: Pendiente → Esperando respuesta")),
            table("health_appointments", listOf("id", "title", "professional", "place", "at", "remindMinutesBefore", "note", "createdAt"),
                listOf(1, "Dentista", "", "", dec20 + 10 * 3_600_000, 45, "", 1), listOf(2, "Análisis", "", "", dec20 + 10 * 3_600_000, 4320, "", 1)),
            table("cycle_days", listOf("id", "date", "flow", "symptoms", "mood", "sex", "protection", "note", "isDemo", "createdAt"),
                listOf(1, "2026-11-20", "NONE", "", "", 1, "UNPROTECTED", "", 0, 1), listOf(2, "2026-11-21", "NONE", "", "", 0, "", "", 0, 1)),
        ))
        val data = obj("tables" to tables).toString().encodeToByteArray()
        val manifest = obj("format" to 2, "app" to "AllThis", "appVersion" to "14.3.0").toString().encodeToByteArray()
        val d = AndroidImport.read(secureStream(zipOf(listOf("data.json" to data, "prefs.json" to "{}".encodeToByteArray(), "manifest.json" to manifest)), "k", 1000, 300), "k").data
        // Inventario: categoría, compra y garantía en meses; los dos mantenimientos en la lista de la ficha (antes el segundo iba a «Última vez»).
        val inv = d.records.single { it.kind == "inventory" }
        assertEquals(mapOf(InventoryMore.CATEGORY to "Electrodoméstico", InventoryMore.BOUGHT to "2025-03-01", InventoryMore.WARRANTY_MONTHS to "24"), inv.extra - InventoryMaint.KEY)
        assertEquals(null to null, inv.everyDays to inv.date)
        assertEquals(kotlinx.datetime.LocalDate(2027, 3, 1), InventoryMore.warrantyEnd(inv))
        assertNull(inv.endDate)
        assertEquals("", inv.note)
        assertEquals(listOf(
            Maint("a1", "Revisión de la caldera de gas", "boiler", 24, "Meses", "2025-03-10", note = "Empresa: Gasfitter", history = listOf("2025-03-10")),
            Maint("a2", "Purgar", "", 12, "Meses", "2025-10-01", history = listOf("2025-10-01")),
        ), InventoryMaint.list(inv))
        assertTrue(d.records.none { it.kind == "lasttime" })
        // Gestión: historial con sus fechas (ya no en la nota).
        val er = d.records.single { it.kind == "errand" }
        assertEquals("Llamar el lunes", er.note)
        assertEquals(listOf("Creada · Pendiente", "Estado: Pendiente → Esperando respuesta"), er.entries.map { it.note })
        assertTrue(er.entries[0].date < er.entries[1].date)
        // Despensa: tirado según su historial; sin apunte, gastado.
        val pantry = d.records.filter { it.kind == "pantry" }.associateBy { it.title }
        assertEquals(PantryEnd.WASTED to "2026-12-03", pantry.getValue("Lechuga").extra[PantryEnd.KEY] to pantry.getValue("Lechuga").doneAt)
        assertEquals(PantryEnd.USED, pantry.getValue("Arroz").extra[PantryEnd.KEY])
        // Gas en kWh y gas en m³.
        assertEquals(setOf("Gas (kWh)", "Gas"), d.records.filter { it.kind == "supply" }.map { it.status }.toSet())
        // Cualquier antelación de Android.
        assertEquals(setOf("45 min antes", "3 días antes"), d.records.filter { it.kind == "appointment" }.map { it.extra[Appointments.REMIND] }.toSet())
        // Ciclo: el día con relaciones se importa aunque no tenga síntomas; el vacío, no.
        val cd = d.records.single { it.kind == "cycleday" }
        assertEquals(Triple("2026-11-20", "Sí", "Sin protección"), Triple(cd.date, cd.extra[CycleDays.SEX], cd.extra[CycleDays.PROTECTION]))
    }

    private fun androidBackup(password: String, prefs: String = "{}"): ByteArray {
        val day = 86_400_000L
        val dec20 = 1_797_724_800_000L // 2026-12-20 00:00 UTC, +10 h para no depender de la zona.
        val tables = JsonArray(listOf(
            table("notes", listOf("id", "title", "body", "colorKey", "tags", "folder", "pinned", "favorite", "isDemo", "createdAt", "updatedAt"),
                listOf(1, "Lista del súper", "leche y huevos", "sage", "casa", "", 1, 0, 0, 1000, 2000),
                listOf(2, "Nota de ejemplo", "demo", "sage", "", "", 0, 0, 1, 1000, 2000)),
            table("tasks", listOf("id", "title", "notes", "dueAt", "done", "doneAt", "isDemo", "createdAt", "ownerModule"),
                listOf(1, "Llamar al banco", "antes de las 14", dec20 + 10 * 3_600_000, 0, null, 0, 1000, null),
                listOf(2, "Renovar DNI (aviso)", "", dec20, 0, null, 0, 1000, "documents")),
            table("events", listOf("id", "title", "startAt", "targetAt", "isDemo", "createdAt"), listOf(1, "Vacaciones", dec20 - 30 * day, dec20 + 40 * day, 0, 1)),
            table("fin_categories", listOf("id", "key", "name", "income"), listOf(1, "groceries", "Supermercado", 0)),
            table("fin_transactions", listOf("id", "amountCents", "type", "status", "merchant", "categoryKey", "note", "occurredAt", "isDemo", "createdAt"),
                listOf(1, -2350, "EXPENSE", "CONFIRMED", "Mercadona", "groceries", "", dec20, 0, 1),
                listOf(2, 999, "EXPENSE", "DUPLICATE", "Mercadona", "groceries", "", dec20, 0, 1)),
            table("shopping_items", listOf("id", "name", "quantity", "purchased", "archived", "isDemo"), listOf(1, "Pan", "2", 0, 0, 0), listOf(2, "Viejo", "", 1, 1, 0)),
            table("life_records", listOf("id", "kind", "parentId", "title", "person", "place", "status", "note", "tags", "amountCents", "direction", "date", "endDate", "everyDays", "target", "progress", "unit", "done", "doneAt", "isDemo", "createdAt"),
                listOf(10, "PLANT", null, "Potus", "", "Salón", "", "", "", null, "", "2026-12-05", null, 3, null, null, "", 0, null, 0, 1),
                listOf(11, "GIFT_PERSON", null, "Ana", "", "", "", "", "", null, "", "1990-02-28", null, null, null, null, "", 0, null, 0, 1),
                listOf(12, "GIFT_IDEA", 11, "Libro", "", "", "", "", "", 1500, "", null, null, null, null, null, "", 0, null, 0, 1),
                listOf(20, "DEBT", null, "Cena", "Luis", "", "", "", "", 3000, "I_OWE", "2026-12-01", null, null, null, null, "", 0, null, 0, 1),
                listOf(30, "CLOCK_ENTRY", null, "", "", "", "", "", "", null, "", "2026-12-01", null, null, dec20, dec20 + 8 * 3_600_000, "", 0, null, 0, 1),
                listOf(31, "CLOCK_PAUSE", 30, "", "", "", "", "", "", null, "", null, null, null, dec20 + 3_600_000, dec20 + 5_400_000, "", 0, null, 0, 1),
                listOf(32, "CLOCK_SETTINGS", null, "", "", "", "", "", "", null, "", null, null, null, 2250, null, "", 0, null, 0, 1)),
            table("life_record_logs", listOf("id", "recordId", "date", "note", "value", "createdAt"), listOf(1, 10, "2026-12-01", "", null, 1), listOf(2, 10, "2026-12-05", "", null, 1)),
            table("routines", listOf("id", "name", "kind", "active", "isDemo", "createdAt"), listOf(1, "Al levantarme", "MORNING", 1, 0, 1)),
            table("routine_steps", listOf("id", "routineId", "title", "sortOrder"), listOf(2, 1, "Hacer la cama", 2), listOf(1, 1, "Beber agua", 1)),
            table("routine_runs", listOf("routineId", "date", "doneSteps", "completedAt"), listOf(1, "2026-12-06", "1,2", 5)),
            table("last_time_items", listOf("id", "title", "category", "every", "lastDone", "note", "archived", "isDemo", "createdAt"), listOf(1, "Cambiar sábanas", "", "2:WEEKS", "2026-12-02", "", 0, 0, 1)),
            table("cycle_days", listOf("id", "date", "flow", "isDemo", "createdAt"),
                listOf(1, "2026-11-03", "MEDIUM", 0, 1), listOf(2, "2026-11-04", "LIGHT", 0, 1), listOf(3, "2026-11-05", "LIGHT", 0, 1), listOf(4, "2026-11-06", "NONE", 0, 1), listOf(5, "2026-12-01", "HEAVY", 0, 1)),
            table("documents", listOf("id", "title", "description", "category", "tags", "fileId", "linkUrl", "expiresAt", "isDemo", "createdAt"),
                listOf(1, obj("sec" to "Pasaporte"), "", "IDENTITY", "", 7, null, null, 0, 1)),
            table("stored_files", listOf("id", "sha256", "relativePath", "mimeType", "sizeBytes", "originalName", "createdAt"), listOf(7, "x", "store/ab/cd.pdf", "application/pdf", 15, "scan.pdf", 1)),
        ))
        val data = obj("tables" to tables).toString().encodeToByteArray()
        val manifest = obj("format" to 2, "app" to "AllThis", "appVersion" to "14.2.0").toString().encodeToByteArray()
        val zip = zipOf(listOf("files/store/ab/cd.pdf" to "%PDF-1.4 prueba".encodeToByteArray(), "data.json" to data, "prefs.json" to prefs.encodeToByteArray(), "manifest.json" to manifest))
        return secureStream(zip, password, iterations = 1000, chunk = 300)
    }

    /** Igual que `SecureStream.encrypt` de Android (con bloques pequeños para probar varios). */
    private fun secureStream(plain: ByteArray, password: String, iterations: Int, chunk: Int): ByteArray {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes); val prefix = ByteArray(8).also(rnd::nextBytes)
        val key = SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, iterations, 256)).encoded, "AES")
        val header = ByteBuffer.allocate(38).put("ALLTHIS1".toByteArray()).put(1).put(1).putInt(iterations).put(salt).put(prefix).array()
        val out = ByteArrayOutputStream().apply { write(header) }
        val parts = if (plain.isEmpty()) listOf(ByteArray(0)) else plain.toList().chunked(chunk).map { it.toByteArray() }
        parts.forEachIndexed { i, p ->
            val last = i == parts.lastIndex
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, ByteBuffer.allocate(12).put(prefix).putInt(i).array()))
            c.updateAAD(ByteBuffer.allocate(43).put(header).putInt(i).put(if (last) 1 else 0).array())
            val ct = c.doFinal(p)
            out.write(if (last) 1 else 0); out.write(ByteBuffer.allocate(4).putInt(ct.size).array()); out.write(ct)
        }
        return out.toByteArray()
    }
}
