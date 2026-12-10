package com.allthis.ios

import com.allthis.ios.data.AndroidImport
import com.allthis.ios.data.AppData
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Countdowns
import com.allthis.ios.data.CycleImportFix
import com.allthis.ios.data.CycleLog
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.Store
import com.allthis.ios.data.Time
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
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
import kotlin.test.assertTrue

/**
 * Historial de ciclos de las cuentas atrás (hueco 22, plan 3.2 e, 10-dic): ciclos guardados, marca de agua al cambiar la regla, importar
 * `event_cycles` de Android ordenados por fecha y unirlos al volver a importar.
 */
class CiclosCuentasAtrasTest {
    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ciclos").toFile().path)
    }

    private val now = LocalDateTime(2026, 12, 10, 12, 0)
    private fun anual() = CountdownEvent("e1", "Aniversario", start = "2023-03-01", date = "2023-03-01", repeat = Repeat.YEARLY)

    @Test fun pasarDeAnualAMensualNoInventaCiclos() {
        val store = Store().apply { update { AppData(events = listOf(anual())) } }
        val before = Countdowns.pastCycles(store.data.value.events.single(), now)
        assertEquals(listOf("2026-03-01", "2025-03-01", "2024-03-01", "2023-03-01"), before.map { it.toString() })
        store.saveCountdown(store.data.value.events.single().copy(repeat = Repeat.MONTHLY), now)
        val e = store.data.value.events.single()
        assertEquals("2026-12-10", e.cyclesFrom, "marca de agua en el día del cambio")
        assertEquals(before, Countdowns.pastCycles(e, now), "los anuales se conservan y no aparecen meses inventados")
        // Pasado un tiempo, solo cuentan los ciclos mensuales posteriores al cambio.
        val later = LocalDateTime(2027, 2, 15, 9, 0)
        assertEquals(listOf("2027-02-01", "2027-01-01", "2026-03-01"), Countdowns.pastCycles(e, later).take(3).map { it.toString() })
        // Editar sin cambiar la regla no toca la marca ni los ciclos.
        store.saveCountdown(e.copy(title = "Aniversario de boda"), later)
        assertEquals(e.cycles, store.data.value.events.single().cycles)
        assertEquals("2026-12-10", store.data.value.events.single().cyclesFrom)
    }

    @Test fun quitarLaRepeticionConservaElHistorial() {
        val e = Countdowns.keepOnlyCurrent(anual(), now)
        assertEquals(Repeat.NONE, e.repeat)
        assertEquals(listOf("2026-03-01", "2025-03-01", "2024-03-01", "2023-03-01"), Countdowns.pastCycles(e, now).map { it.toString() })
        assertEquals("2027-03-01", e.date)
    }

    @Test fun unirCiclosPorFechaPrefiereElCierreDeAndroid() {
        val mine = listOf(CycleLog("2025-03-01", 0, "AUTO"), CycleLog("2026-03-01", 0, "AUTO"))
        val theirs = listOf(CycleLog("2026-03-01", 99, "STOPPED"), CycleLog("2024-03-01", 5, "COMPLETED"))
        val m = CycleImportFix.merge(mine, theirs)
        assertEquals(listOf("2024-03-01", "2025-03-01", "2026-03-01"), m.map { it.date })
        assertEquals("STOPPED", m.last().reason)
        assertEquals(" · detenido", Countdowns.reasonText(m.last().reason))
        // Lo guardado manda sobre lo calculado y el motivo se ve en el historial.
        val e = anual().copy(cycles = m)
        assertEquals(LocalDate(2026, 3, 1) to "STOPPED", Countdowns.cycleHistory(e, now).first())
    }

    @Test fun importaEventCyclesYLosUneAlVolverAImportar() {
        val mar1 = { y: Int -> Time.millis(LocalDateTime(y, 3, 1, 10, 0)) }
        // cycleIndex desordenado a propósito: Android lo reinicia al cambiar la regla; se ordena por targetAt.
        fun backup(vararg cycles: List<Any?>) = zipOf(listOf(
            "data.json" to obj("tables" to JsonArray(listOf(
                table("events", listOf("id", "title", "startAt", "targetAt", "recurrenceType", "recurrenceInterval", "createdAt"),
                    listOf(7, "Aniversario", mar1(2023), mar1(2023), "YEARLY", 1, 1)),
                table("event_cycles", listOf("id", "eventId", "cycleIndex", "targetAt", "closedAt", "reason"), *cycles),
            ))).toString().encodeToByteArray(),
            "manifest.json" to obj("format" to 2, "appVersion" to "14.2.0").toString().encodeToByteArray()))
        val first = AndroidImport.readZip(backup(listOf(1, 7, 1, mar1(2025), mar1(2025) + 1000, "AUTO"), listOf(2, 7, 0, mar1(2024), mar1(2024) + 1000, "COMPLETED"))) { "android/$it" }
        val ev = first.data.events.single()
        assertEquals(listOf("2024-03-01", "2025-03-01"), ev.cycles.map { it.date }, "ordenados por fecha, no por cycleIndex")
        assertEquals("COMPLETED", ev.cycles.first().reason)
        val store = Store()
        store.importAndroid(first)
        // Con ciclos guardados hasta 2025, el de 2026 se calcula con la regla; los anteriores no se duplican.
        assertEquals(listOf("2026-03-01", "2025-03-01", "2024-03-01"), Countdowns.pastCycles(store.data.value.events.single(), now).map { it.toString() })
        // Volver a importar una copia más nueva: la cuenta atrás no se duplica y su ciclo nuevo se une; el mensaje lo dice.
        val second = AndroidImport.readZip(backup(listOf(1, 7, 1, mar1(2025), mar1(2025) + 1000, "AUTO"), listOf(2, 7, 0, mar1(2024), mar1(2024) + 1000, "COMPLETED"),
            listOf(3, 7, 2, mar1(2026), mar1(2026) + 1000, "STOPPED"))) { "android/$it" }
        val msg = store.importAndroid(second)
        assertEquals(1, store.data.value.events.size)
        val cycles = store.data.value.events.single().cycles
        assertEquals(listOf("2024-03-01", "2025-03-01", "2026-03-01"), cycles.map { it.date })
        assertEquals("STOPPED", cycles.last().reason)
        assertTrue(msg.contains("Añadido 1 ciclo"), msg)
        assertTrue(msg.startsWith("No había elementos nuevos."), msg)
    }

    private fun zipOf(entries: List<Pair<String, ByteArray>>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z -> for ((n, b) in entries) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return bos.toByteArray()
    }

    private fun js(v: Any?): JsonElement = when (v) { null -> JsonNull; is JsonElement -> v; is Number -> JsonPrimitive(v); is String -> JsonPrimitive(v); is Boolean -> JsonPrimitive(v); else -> error("$v") }
    private fun obj(vararg p: Pair<String, Any?>) = JsonObject(p.associate { it.first to js(it.second) })
    private fun table(name: String, cols: List<String>, vararg rows: List<Any?>) =
        obj("name" to name, "columns" to JsonArray(cols.map(::js)), "rows" to JsonArray(rows.map { JsonArray(it.map(::js)) }))
}
