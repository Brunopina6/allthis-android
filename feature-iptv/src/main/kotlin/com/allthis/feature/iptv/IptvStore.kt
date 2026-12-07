package com.allthis.feature.iptv

import com.allthis.core.iptv.CheckResult
import com.allthis.core.iptv.CheckRun
import com.allthis.core.iptv.CheckStatus
import com.allthis.core.iptv.ImportSource
import com.allthis.core.iptv.IptvChannel
import com.allthis.core.iptv.IptvEntry
import com.allthis.core.iptv.IptvPlaylist
import com.allthis.core.security.SecureStream
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Resumen de una lista para la pantalla principal (sin abrir la lista entera). */
data class PlaylistSummary(
    val id: String,
    val name: String,
    val importedAt: Long,
    val channels: Int,
    val withSecrets: Int,
    val permission: Boolean,
    val lastRun: CheckRun?,
)

/**
 * Listas guardadas en el almacenamiento privado (`filesDir/iptv/`), cada una en un archivo JSON CIFRADO
 * con AES-256-GCM ([SecureStream]) y una clave de datos aleatoria protegida por Android Keystore
 * (`SecretStore`, «iptv-dek»). Así las credenciales de las URL nunca quedan en claro en disco.
 *
 * No se usa la tabla genérica `life_records`: no está pensada para miles de entradas por lista, su texto no va
 * cifrado y entraría en el buscador. No se toca el esquema de Room.
 * Las listas NO entran en las copias de seguridad (la clave es de este teléfono); se dice en pantalla.
 */
class IptvStore(private val dir: File, private val key: () -> ByteArray) {
    init { dir.mkdirs() }

    private fun file(id: String) = File(dir, "p-" + id.filter { it.isLetterOrDigit() || it == '-' } + ".bin")
    private val index = File(dir, "index.bin")

    @Synchronized fun summaries(): List<PlaylistSummary> {
        if (!index.exists()) return emptyList()
        val arr = JSONArray(read(index))
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            PlaylistSummary(
                o.getString("id"), o.getString("name"), o.getLong("at"), o.getInt("n"), o.optInt("sec"), o.optBoolean("perm"),
                o.optJSONObject("run")?.let { runFrom(it) },
            )
        }.sortedByDescending { it.importedAt }
    }

    @Synchronized fun load(id: String): IptvPlaylist? {
        val f = file(id)
        if (!f.exists()) return null
        return playlistFrom(JSONObject(read(f)))
    }

    @Synchronized fun save(p: IptvPlaylist) {
        write(file(p.id), playlistTo(p).toString())
        val list = summaries().filter { it.id != p.id } +
            PlaylistSummary(p.id, p.name, p.importedAt, p.channels.size, p.withSecrets, p.permissionConfirmed, p.runs.lastOrNull())
        writeIndex(list)
    }

    /** Solo cuando el usuario lo pide (con confirmación en pantalla). */
    @Synchronized fun delete(id: String) {
        file(id).delete()
        writeIndex(summaries().filter { it.id != id })
    }

    private fun writeIndex(list: List<PlaylistSummary>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(JSONObject().put("id", s.id).put("name", s.name).put("at", s.importedAt).put("n", s.channels).put("sec", s.withSecrets)
                .put("perm", s.permission).apply { s.lastRun?.let { put("run", runTo(it)) } })
        }
        write(index, arr.toString())
    }

    private fun read(f: File): String = f.inputStream().buffered().use { SecureStream.decrypt(it, key()).use { s -> s.readBytes().toString(Charsets.UTF_8) } }

    /** Escritura atómica: archivo temporal y cambio de nombre (una lista nunca queda a medias). */
    private fun write(f: File, json: String) {
        val tmp = File(dir, f.name + ".tmp")
        tmp.outputStream().buffered().use { out -> SecureStream.encrypt(out, key()).use { it.write(json.toByteArray(Charsets.UTF_8)) } }
        if (!tmp.renameTo(f)) { tmp.copyTo(f, overwrite = true); tmp.delete() }
    }

    // ---------------- JSON
    private fun resultTo(r: CheckResult) = JSONObject().put("s", r.status.name).put("at", r.checkedAt).put("r", r.redirects).put("dt", r.detail)
        .apply { r.httpCode?.let { put("c", it) }; r.latencyMs?.let { put("ms", it) }; r.contentType?.let { put("ct", it) } }

    private fun resultFrom(o: JSONObject) = CheckResult(
        status = runCatching { CheckStatus.valueOf(o.getString("s")) }.getOrDefault(CheckStatus.NETWORK),
        httpCode = if (o.has("c")) o.getInt("c") else null, latencyMs = if (o.has("ms")) o.getLong("ms") else null,
        contentType = o.optString("ct").ifEmpty { null }, detail = o.optString("dt"), redirects = o.optInt("r"), checkedAt = o.optLong("at"),
    )

    private fun runTo(r: CheckRun) = JSONObject().put("at", r.at).put("tot", r.total).put("x", r.cancelled)
        .put("cnt", JSONObject().apply { r.counts.forEach { (k, v) -> put(k.name, v) } })

    private fun runFrom(o: JSONObject): CheckRun {
        val c = o.optJSONObject("cnt") ?: JSONObject()
        val counts = c.keys().asSequence().mapNotNull { k -> runCatching { CheckStatus.valueOf(k) }.getOrNull()?.let { it to c.getInt(k) } }.toMap()
        return CheckRun(o.getLong("at"), o.getInt("tot"), counts, o.optBoolean("x"))
    }

    private fun strings(a: JSONArray?) = if (a == null) emptyList() else (0 until a.length()).map { a.getString(it) }
    private fun arr(l: List<String>) = JSONArray().apply { l.forEach { put(it) } }

    private fun entryTo(e: IptvEntry) = JSONObject().put("n", e.name).put("u", e.url).put("d", e.duration).put("ln", e.line).apply {
        e.group?.let { put("g", it) }; e.tvgId?.let { put("ti", it) }; e.tvgName?.let { put("tn", it) }; e.logo?.let { put("l", it) }
        if (e.attributes.isNotEmpty()) put("a", JSONObject(e.attributes as Map<*, *>))
        if (e.altNames.isNotEmpty()) put("an", arr(e.altNames))
        if (e.altLogos.isNotEmpty()) put("al", arr(e.altLogos))
    }

    private fun entryFrom(o: JSONObject) = IptvEntry(
        name = o.getString("n"), url = o.getString("u"), group = o.optString("g").ifEmpty { null }, tvgId = o.optString("ti").ifEmpty { null },
        tvgName = o.optString("tn").ifEmpty { null }, logo = o.optString("l").ifEmpty { null }, duration = o.optDouble("d", -1.0),
        attributes = o.optJSONObject("a")?.let { a -> a.keys().asSequence().associateWith { a.getString(it) } } ?: emptyMap(),
        altNames = strings(o.optJSONArray("an")), altLogos = strings(o.optJSONArray("al")), line = o.optInt("ln"),
    )

    private fun playlistTo(p: IptvPlaylist) = JSONObject()
        .put("v", 1).put("id", p.id).put("name", p.name).put("at", p.importedAt).put("src", p.source.name)
        .put("perm", p.permissionConfirmed).put("lan", p.localNetwork).put("inv", p.invalidLines).put("epg", arr(p.epgUrls))
        .put("runs", JSONArray().apply { p.runs.forEach { put(runTo(it)) } })
        .put("ch", JSONArray().apply {
            p.channels.forEach { c ->
                put(JSONObject().put("id", c.id).put("e", entryTo(c.entry)).put("f", c.favorite).put("t", c.importedAt)
                    .put("h", JSONArray().apply { c.history.forEach { put(resultTo(it)) } }))
            }
        })

    private fun playlistFrom(o: JSONObject): IptvPlaylist {
        val ch = o.getJSONArray("ch")
        val runs = o.optJSONArray("runs") ?: JSONArray()
        return IptvPlaylist(
            id = o.getString("id"), name = o.getString("name"), importedAt = o.getLong("at"),
            source = runCatching { ImportSource.valueOf(o.getString("src")) }.getOrDefault(ImportSource.PASTE),
            channels = (0 until ch.length()).map { i ->
                val c = ch.getJSONObject(i)
                val h = c.optJSONArray("h") ?: JSONArray()
                IptvChannel(c.getString("id"), entryFrom(c.getJSONObject("e")), c.optBoolean("f"), c.optLong("t"), (0 until h.length()).map { resultFrom(h.getJSONObject(it)) })
            },
            epgUrls = strings(o.optJSONArray("epg")), permissionConfirmed = o.optBoolean("perm"), localNetwork = o.optBoolean("lan"),
            invalidLines = o.optInt("inv"), runs = (0 until runs.length()).map { runFrom(runs.getJSONObject(it)) },
        )
    }
}
