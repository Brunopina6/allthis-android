package com.allthis.core.backup

import org.json.JSONObject

/** Clave de una copia: contraseña de recuperación (copias del usuario) o clave interna (copia previa a restaurar). */
sealed interface BackupKey {
    class Password(val chars: CharArray, val iterations: Int = com.allthis.core.security.SecureStream.DEFAULT_ITERATIONS) : BackupKey
    class Raw(val bytes: ByteArray) : BackupKey
}

class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class BackupProgress(val done: Long, val total: Long, val step: String) {
    val fraction: Float get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
}

data class ManifestEntry(val path: String, val sha256: String, val size: Long)

/** Índice de la copia, escrito al final del ZIP cifrado y verificado antes de restaurar nada. */
data class BackupManifest(
    val format: Int,
    val appVersion: String,
    val dbVersion: Int,
    val createdAt: Long,
    val tables: Map<String, Int>,
    val entries: List<ManifestEntry>,
    val missingFiles: Int,
) {
    val fileCount: Int get() = entries.count { it.path.startsWith("files/") }
    val totalBytes: Long get() = entries.sumOf { it.size }
    fun count(table: String) = tables[table] ?: 0

    fun toJson(): String = JSONObject().apply {
        put("format", format); put("app", "AllThis"); put("appVersion", appVersion); put("dbVersion", dbVersion); put("createdAt", createdAt)
        put("tables", JSONObject(tables as Map<*, *>))
        put("entries", org.json.JSONArray().apply { entries.forEach { e -> put(JSONObject().put("path", e.path).put("sha256", e.sha256).put("size", e.size)) } })
        put("missingFiles", missingFiles)
    }.toString()

    companion object {
        /** 2: campos protegidos marcados como {"sec": …} (fase 4). Se siguen leyendo copias de formato 1. */
        const val FORMAT = 2

        fun parse(json: String): BackupManifest = runCatching {
            val o = JSONObject(json)
            require(o.optString("app") == "AllThis")
            val t = o.getJSONObject("tables")
            val arr = o.getJSONArray("entries")
            BackupManifest(
                format = o.getInt("format"), appVersion = o.optString("appVersion"), dbVersion = o.getInt("dbVersion"), createdAt = o.getLong("createdAt"),
                tables = t.keys().asSequence().associateWith { t.getInt(it) },
                entries = (0 until arr.length()).map { arr.getJSONObject(it).let { e -> ManifestEntry(e.getString("path"), e.getString("sha256"), e.getLong("size")) } },
                missingFiles = o.optInt("missingFiles"),
            )
        }.getOrElse { throw BackupException("El índice de la copia está dañado", it) }
    }
}

data class BackupResult(val manifest: BackupManifest, val bytesWritten: Long)

data class RestoreReport(val manifest: BackupManifest, val safetyCopyMade: Boolean)
