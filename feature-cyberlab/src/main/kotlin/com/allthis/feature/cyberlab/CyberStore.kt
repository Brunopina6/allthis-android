package com.allthis.feature.cyberlab

import com.allthis.core.cyberlab.Device
import com.allthis.core.cyberlab.Finding
import com.allthis.core.cyberlab.InventorySnapshot
import com.allthis.core.cyberlab.Report
import com.allthis.core.cyberlab.ReportKind
import com.allthis.core.cyberlab.Severity
import com.allthis.core.security.SecureStream
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Inventario de la red e informes de CyberLab en `filesDir/cyberlab/`, en JSON CIFRADO (AES-256-GCM con
 * [SecureStream]) y una clave de datos aleatoria protegida por Android Keystore («cyberlab-dek»), igual que IPTV.
 * No se usa Room. No entra en las copias de seguridad (la clave es de este teléfono). Nada se borra solo.
 */
class CyberStore(private val dir: File, private val key: () -> ByteArray) {
    init { dir.mkdirs() }

    private val inventoryFile = File(dir, "inventory.bin")
    private val reportsFile = File(dir, "reports.bin")

    @Synchronized fun inventory(): InventorySnapshot? {
        if (!inventoryFile.exists()) return null
        val o = JSONObject(read(inventoryFile))
        val arr = o.getJSONArray("d")
        return InventorySnapshot(o.getString("id"), o.getLong("at"), o.getString("net"), (0 until arr.length()).map { deviceFrom(arr.getJSONObject(it)) })
    }

    @Synchronized fun saveInventory(s: InventorySnapshot) {
        write(inventoryFile, JSONObject().put("v", 1).put("id", s.id).put("at", s.at).put("net", s.subnet)
            .put("d", JSONArray().apply { s.devices.forEach { put(deviceTo(it)) } }).toString())
    }

    /** Solo cuando el usuario lo pide (con confirmación). */
    @Synchronized fun clearInventory() { inventoryFile.delete() }

    @Synchronized fun reports(): List<Report> {
        if (!reportsFile.exists()) return emptyList()
        val arr = JSONArray(read(reportsFile))
        return (0 until arr.length()).map { reportFrom(arr.getJSONObject(it)) }.sortedByDescending { it.createdAt }
    }

    /** Devuelve false si ya hay [MAX_REPORTS] (no se borran informes antiguos por su cuenta). */
    @Synchronized fun addReport(r: Report): Boolean {
        val list = reports()
        if (list.size >= MAX_REPORTS) return false
        writeReports(list + r)
        return true
    }

    @Synchronized fun deleteReport(id: String) = writeReports(reports().filter { it.id != id })

    private fun writeReports(list: List<Report>) = write(reportsFile, JSONArray().apply { list.forEach { put(reportTo(it)) } }.toString())

    private fun read(f: File): String = f.inputStream().buffered().use { SecureStream.decrypt(it, key()).use { s -> s.readBytes().toString(Charsets.UTF_8) } }

    /** Escritura atómica: temporal y cambio de nombre. */
    private fun write(f: File, json: String) {
        val tmp = File(dir, f.name + ".tmp")
        tmp.outputStream().buffered().use { out -> SecureStream.encrypt(out, key()).use { it.write(json.toByteArray(Charsets.UTF_8)) } }
        if (!tmp.renameTo(f)) { tmp.copyTo(f, overwrite = true); tmp.delete() }
    }

    private fun strings(a: JSONArray?) = if (a == null) emptyList() else (0 until a.length()).map { a.getString(it) }
    private fun arr(l: List<String>) = JSONArray().apply { l.forEach { put(it) } }

    private fun deviceTo(d: Device) = JSONObject().put("ip", d.ip).put("n", arr(d.names)).put("s", arr(d.services)).put("f", d.firstSeen).put("l", d.lastSeen)
        .apply { d.alias?.let { put("a", it) } }

    private fun deviceFrom(o: JSONObject) = Device(o.getString("ip"), strings(o.optJSONArray("n")), strings(o.optJSONArray("s")), o.optString("a").ifEmpty { null }, o.optLong("f"), o.optLong("l"))

    private fun reportTo(r: Report) = JSONObject().put("id", r.id).put("k", r.kind.name).put("at", r.createdAt).put("t", r.target).put("sc", r.scope).put("no", arr(r.notes))
        .put("f", JSONArray().apply {
            r.findings.forEach { f -> put(JSONObject().put("t", f.title).put("d", f.detail).put("s", f.severity.name).put("c", f.confirmed).put("r", f.recommendation)) }
        })

    private fun reportFrom(o: JSONObject): Report {
        val fa = o.getJSONArray("f")
        return Report(
            o.getString("id"), runCatching { ReportKind.valueOf(o.getString("k")) }.getOrDefault(ReportKind.DIAGNOSIS), o.getLong("at"),
            o.getString("t"), o.getString("sc"),
            (0 until fa.length()).map { i ->
                val f = fa.getJSONObject(i)
                Finding(f.getString("t"), f.optString("d"), runCatching { Severity.valueOf(f.getString("s")) }.getOrDefault(Severity.INFO), f.optBoolean("c"), f.optString("r"))
            },
            strings(o.optJSONArray("no")),
        )
    }

    companion object { const val MAX_REPORTS = 200 }
}
