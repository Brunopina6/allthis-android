package com.allthis.core.backup

import android.content.ContentValues
import android.database.Cursor
import android.util.Base64
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import androidx.sqlite.db.SupportSQLiteDatabase
import com.allthis.core.data.AllThisData
import com.allthis.core.data.files.FileStore
import com.allthis.core.database.AllThisDatabase
import com.allthis.core.security.SecureStream
import com.allthis.core.security.SecureStreamException
import com.allthis.core.security.VaultCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext

/**
 * Nodo NODE-BKP: copia de seguridad completa y restauración segura.
 *
 * Contenido (ZIP dentro de un flujo [SecureStream] AES-256-GCM):
 * `files/store/…`, `files/photos/…`, `files/vault/…` (descifrados: se vuelven a cifrar con la clave del teléfono que restaura),
 * `data.json` (todas las tablas del usuario), `prefs.json` y por último `manifest.json` (SHA-256 de cada entrada).
 *
 * Restaurar: 1) se verifica TODA la copia sin tocar nada; 2) se guarda una copia interna del estado actual para poder deshacer;
 * 3) los archivos se preparan aparte; 4) los datos se sustituyen en una única transacción; 5) se cambian las carpetas.
 * Si algo falla antes del paso 4 no cambia nada; si la app se cierra tras el paso 4, [recoverInterrupted] termina el cambio.
 */
class BackupEngine(private val data: AllThisData, private val appVersion: String) {
    private val ctx = data.appContext
    private val filesDir: File get() = ctx.filesDir
    private val staging: File get() = File(filesDir, "restore-staging")
    private val oldDir: File get() = File(filesDir, "restore-old")
    val safetyFile: File get() = File(filesDir, "backup-safety/antes-de-restaurar.allthis")

    // ---------------------------------------------------------------- exportar

    suspend fun export(out: OutputStream, key: BackupKey, onProgress: (BackupProgress) -> Unit = {}): BackupResult = withContext(Dispatchers.IO) {
        val ephemeral = SecureStream.newRawKey()
        val tmp = File.createTempFile("dump", ".bin", ctx.cacheDir)
        try {
            // 1. Instantánea coherente de la base de datos (cifrada también en la caché temporal).
            val snap = SecureStream.encrypt(tmp.outputStream().buffered(64 * 1024), ephemeral).use { dumpDatabase(it) }
            val files = snap.files.distinct()
            val total = files.sumOf { File(filesDir, it).length() } + tmp.length()
            var done = 0L
            onProgress(BackupProgress(0, total, "Preparando"))

            val counting = CountingOutputStream(out)
            val entries = mutableListOf<ManifestEntry>()
            var missing = 0
            val enc = when (key) {
                is BackupKey.Password -> SecureStream.encrypt(counting, key.chars, key.iterations)
                is BackupKey.Raw -> SecureStream.encrypt(counting, key.bytes)
            }
            ZipOutputStream(enc).use { zip ->
                zip.setLevel(Deflater.BEST_SPEED)
                fun put(name: String, input: InputStream) {
                    zip.putNextEntry(ZipEntry(name))
                    val md = MessageDigest.getInstance("SHA-256")
                    var size = 0L
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val r = input.read(buf); if (r < 0) break
                        md.update(buf, 0, r); zip.write(buf, 0, r); size += r; done += r
                        if (size % (1024 * 1024) < r) onProgress(BackupProgress(done, total, "Copiando archivos"))
                    }
                    zip.closeEntry()
                    entries += ManifestEntry(name, md.digest().hex(), size)
                }
                for (rel in files) {
                    coroutineContext.ensureActive()
                    val f = File(filesDir, rel)
                    if (!f.exists()) { missing++; continue }
                    val input = if (rel.startsWith(FileStore.VAULT_DIR + "/")) data.vault.decryptingStream(f.inputStream().buffered(64 * 1024)) else f.inputStream()
                    input.use { put("files/$rel", it) }
                }
                SecureStream.decrypt(tmp.inputStream().buffered(64 * 1024), ephemeral).use { put(DATA, it) }
                put(PREFS, prefsJson().toByteArray().inputStream())
                val manifest = BackupManifest(BackupManifest.FORMAT, appVersion, AllThisDatabase.VERSION, data.clock.now(), snap.counts, entries.toList(), missing)
                zip.putNextEntry(ZipEntry(MANIFEST)); zip.write(manifest.toJson().toByteArray()); zip.closeEntry()
                zip.finish()
                zip.close()
                onProgress(BackupProgress(total, total, "Copia terminada"))
                data.diagnostics.log("NODE-BKP", if (missing > 0 || unreadableSecrets > 0) "WARN" else "INFO", "backup ok files=${entries.size - 2} missing=$missing unreadable=$unreadableSecrets")
                BackupResult(manifest, counting.count)
            }
        } finally {
            tmp.delete()
            ephemeral.fill(0)
        }
    }

    private class Snapshot(val counts: Map<String, Int>, val files: List<String>)

    /** Vuelca las tablas a JSON dentro de una transacción de lectura (instantánea coherente). */
    private fun dumpDatabase(out: OutputStream): Snapshot {
        val counts = linkedMapOf<String, Int>()
        val files = mutableListOf<String>()
        val db = data.database.openHelper.writableDatabase
        val w = JsonWriter(out.writer(Charsets.UTF_8).buffered(64 * 1024))
        data.database.runInTransaction {
            w.beginObject().name("tables").beginArray()
            for (table in TABLES) {
                w.beginObject().name("name").value(table)
                // life_records se referencia a sí misma (parentId): los padres van antes que sus hijos.
                val order = if (table == "life_records") " ORDER BY parentId IS NOT NULL, id" else ""
                db.query("SELECT * FROM `$table`$order").use { c ->
                    val cols = c.columnNames.toList()
                    w.name("columns").beginArray(); cols.forEach { w.value(it) }; w.endArray()
                    w.name("rows").beginArray()
                    var n = 0
                    while (c.moveToNext()) {
                        val row = readRow(c)
                        transformOut(table, cols, row, files)
                        w.beginArray()
                        row.forEach { writeValue(w, it) }
                        w.endArray()
                        n++
                    }
                    w.endArray()
                    counts[table] = n
                }
                w.endObject()
            }
            w.endArray().endObject()
        }
        w.close()
        return Snapshot(counts, files)
    }

    private fun readRow(c: Cursor): Array<Any?> = Array(c.columnCount) { i ->
        when (c.getType(i)) {
            Cursor.FIELD_TYPE_NULL -> null
            Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
            Cursor.FIELD_TYPE_FLOAT -> c.getDouble(i)
            Cursor.FIELD_TYPE_BLOB -> c.getBlob(i)
            else -> c.getString(i)
        }
    }

    /** Campos cifrados con la clave del teléfono que no se han podido abrir (se copian tal cual). */
    @Volatile private var unreadableSecrets = 0

    private fun writeValue(w: JsonWriter, v: Any?) {
        when (v) {
            null -> w.nullValue()
            is Long -> w.value(v)
            is Double -> w.value(v)
            // Campo protegido con la clave de ESTE teléfono (bóveda, motivos médicos…): se guarda descifrado DENTRO de la
            // copia (que va cifrada entera con la contraseña) y marcado, para volver a cifrarlo con la clave del teléfono que restaure.
            is String -> if (VaultCipher.isEncrypted(v)) {
                val plain = runCatching { data.vault.decryptString(v) }.getOrNull()
                if (plain != null) w.beginObject().name("sec").value(plain).endObject() else { unreadableSecrets++; w.value(v) }
            } else w.value(v)
            is ByteArray -> w.beginObject().name("b64").value(Base64.encodeToString(v, Base64.NO_WRAP)).endObject()
            else -> w.value(v.toString())
        }
    }

    /** Datos legibles y portables: descifra la bóveda y hace relativas las rutas de fotos. */
    private fun transformOut(table: String, cols: List<String>, row: Array<Any?>, files: MutableList<String>) {
        when (table) {
            "stored_files" -> (row[cols.indexOf("relativePath")] as? String)?.let { if (isSafeRelative(it)) files += it }
            "events" -> {
                val i = cols.indexOf("photoPath")
                val p = row.getOrNull(i) as? String
                if (p != null) {
                    val rel = relativeToFiles(p)
                    row[i] = rel
                    if (rel != null && isSafeRelative(rel)) files += rel
                }
            }
        }
    }

    /** Ruta relativa a filesDir con separador '/' (en Android File.separatorChar ya es '/': no cambia nada). */
    private fun relativeToFiles(raw: String): String? {
        val path = raw.replace(File.separatorChar, '/')
        val base = filesDir.absolutePath.replace(File.separatorChar, '/').trimEnd('/') + "/"
        return when {
            path.startsWith(base) -> path.removePrefix(base)
            !File(raw).isAbsolute -> path
            else -> null // fuera del almacenamiento de la app: no se puede copiar
        }
    }

    private suspend fun prefsJson(): String {
        val o = JSONObject()
        for ((k, v) in data.prefs.exportRaw()) {
            o.put(k, when (v) {
                is Set<*> -> JSONObject().put("set", JSONArray(v.map { it.toString() }))
                is Long -> JSONObject().put("long", v)
                else -> v
            })
        }
        return o.toString()
    }

    // ---------------------------------------------------------------- verificar

    /** Lee la copia entera y comprueba contraseña, integridad y compatibilidad. No modifica nada. */
    suspend fun inspect(open: () -> InputStream, key: BackupKey): BackupManifest = withContext(Dispatchers.IO) {
        val seen = linkedMapOf<String, ManifestEntry>()
        var manifest: BackupManifest? = null
        readZip(open, key) { name, input ->
            if (name == MANIFEST) {
                manifest = BackupManifest.parse(input.readBytes().toString(Charsets.UTF_8))
            } else {
                if (name != DATA && name != PREFS && !isSafeEntry(name)) throw BackupException("La copia contiene rutas no válidas")
                val md = MessageDigest.getInstance("SHA-256")
                var size = 0L
                val buf = ByteArray(64 * 1024)
                while (true) { coroutineContext.ensureActive(); val r = input.read(buf); if (r < 0) break; md.update(buf, 0, r); size += r }
                seen[name] = ManifestEntry(name, md.digest().hex(), size)
            }
        }
        val m = manifest ?: throw BackupException("La copia está incompleta (falta el índice)")
        if (m.format > BackupManifest.FORMAT) throw BackupException("Esta copia es de una versión más nueva de AllThis. Actualiza la app para restaurarla")
        if (m.dbVersion > AllThisDatabase.VERSION) throw BackupException("Esta copia es de una versión más nueva de AllThis. Actualiza la app para restaurarla")
        if (m.entries.size != seen.size) throw BackupException("La copia está dañada: faltan o sobran archivos")
        for (e in m.entries) {
            val s = seen[e.path] ?: throw BackupException("La copia está dañada: falta ${e.path.substringAfterLast('/')}")
            if (s.sha256 != e.sha256 || s.size != e.size) throw BackupException("La copia está dañada: un archivo no coincide")
        }
        if (m.entries.none { it.path == DATA }) throw BackupException("La copia no contiene datos")
        m
    }

    private suspend fun readZip(open: () -> InputStream, key: BackupKey, onEntry: suspend (String, InputStream) -> Unit) {
        try {
            open().buffered(64 * 1024).use { raw ->
                val dec = when (key) {
                    is BackupKey.Password -> SecureStream.decrypt(raw, key.chars)
                    is BackupKey.Raw -> SecureStream.decrypt(raw, key.bytes)
                }
                ZipInputStream(dec).use { zip ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val e = zip.nextEntry ?: break
                        if (e.isDirectory) continue
                        onEntry(e.name, NonClosing(zip))
                        zip.closeEntry()
                    }
                    // Fuerza la lectura hasta el final para que el cifrado compruebe que el archivo está completo.
                    val sink = ByteArray(8192)
                    while (dec.read(sink) >= 0) { }
                }
            }
        } catch (e: SecureStreamException) {
            throw BackupException(
                when (e.kind) {
                    SecureStreamException.Kind.NOT_ALLTHIS -> "Este archivo no es una copia de AllThis"
                    SecureStreamException.Kind.UNSUPPORTED_VERSION -> "Esta copia es de una versión más nueva de AllThis"
                    SecureStreamException.Kind.WRONG_KEY_OR_CORRUPT -> "Contraseña incorrecta o copia dañada"
                    SecureStreamException.Kind.CORRUPT -> "La copia está dañada"
                    SecureStreamException.Kind.TRUNCATED -> "La copia está incompleta (¿se interrumpió al copiarla?)"
                },
                e,
            )
        } catch (e: ZipException) {
            throw BackupException("La copia está dañada", e)
        }
    }

    // ---------------------------------------------------------------- restaurar

    /** true si hay datos propios del usuario (no de ejemplo). */
    suspend fun hasUserData(): Boolean = withContext(Dispatchers.IO) {
        val db = data.database.openHelper.readableDatabase
        listOf("events", "tasks", "notes", "documents", "inbox_items", "fin_transactions", "fin_budgets", "fin_receipts", "fin_subscriptions", "fin_loans",
            "work_jobs", "work_overtime", "work_payslips", "work_absences", "places", "vehicles", "vehicle_logs", "shopping_items",
            "family_members", "health_meds", "health_appointments", "health_records", "home_items", "home_maintenance", "home_logs", "orders",
            "last_time_items", "errands", "routines", "life_records", "cycle_days").any { t ->
            db.query("SELECT COUNT(*) FROM `$t` WHERE isDemo = 0").use { it.moveToFirst() && it.getInt(0) > 0 }
        }
    }

    /**
     * Sustituye los datos por los de la copia. Antes guarda el estado actual (si hay datos) en [safetyFile]
     * para poder deshacer con [undoLastRestore].
     */
    suspend fun restore(open: () -> InputStream, key: BackupKey, onProgress: (BackupProgress) -> Unit = {}): RestoreReport =
        restoreInternal(open, key, makeSafetyCopy = true, onProgress)

    private suspend fun restoreInternal(open: () -> InputStream, key: BackupKey, makeSafetyCopy: Boolean, onProgress: (BackupProgress) -> Unit): RestoreReport = withContext(Dispatchers.IO) {
        recoverInterrupted()
        onProgress(BackupProgress(0, 1, "Comprobando la copia"))
        val manifest = inspect(open, key)
        val expected = manifest.entries.associateBy { it.path }
        val total = manifest.totalBytes

        var safety = false
        if (makeSafetyCopy && hasUserData()) {
            onProgress(BackupProgress(0, total, "Guardando tus datos actuales"))
            val k = data.secrets.getOrCreateKey(SAFETY_KEY)
            safetyFile.parentFile?.mkdirs()
            val tmp = File(safetyFile.parentFile, safetyFile.name + ".part")
            try {
                tmp.outputStream().buffered(64 * 1024).use { export(it, BackupKey.Raw(k)) }
                if (!tmp.renameTo(safetyFile)) { tmp.copyTo(safetyFile, overwrite = true) }
            } finally { tmp.delete() }
            safety = true
        }

        staging.deleteRecursively()
        staging.mkdirs()
        var done = 0L
        var prefs: Map<String, Any>? = null
        var committed = false
        try {
            readZip(open, key) { name, input ->
                val exp = if (name == MANIFEST) null else expected[name] ?: throw BackupException("La copia cambió durante la restauración")
                when {
                    name == MANIFEST -> Unit
                    name == DATA -> {
                        onProgress(BackupProgress(done, total, "Restaurando datos"))
                        val hashing = HashingInputStream(input)
                        applyData(hashing) {
                            // Se comprueba dentro de la transacción: si no coincide, no se aplica nada.
                            if (hashing.hex() != exp!!.sha256) throw BackupException("La copia cambió durante la restauración")
                            // Cada tabla debe tener tantas filas como dice el índice de la copia; si no, no se aplica nada.
                            verifyCounts(manifest)
                        }
                        committed = true
                        File(staging, COMMITTED).writeText(manifest.createdAt.toString())
                    }
                    name == PREFS -> prefs = parsePrefs(input.readBytes().toString(Charsets.UTF_8)).also { done += exp!!.size }
                    else -> {
                        val rel = name.removePrefix("files/")
                        val dest = File(staging, rel).apply { parentFile?.mkdirs() }
                        val hashing = HashingInputStream(input)
                        if (rel.startsWith(FileStore.VAULT_DIR + "/")) {
                            data.vault.encryptingStream(dest.outputStream().buffered(64 * 1024)).use { o -> hashing.copyTo(o, 64 * 1024) }
                        } else {
                            dest.outputStream().buffered(64 * 1024).use { o -> hashing.copyTo(o, 64 * 1024) }
                        }
                        if (hashing.hex() != exp!!.sha256) throw BackupException("La copia cambió durante la restauración")
                        done += exp.size
                        onProgress(BackupProgress(done, total, "Restaurando archivos"))
                    }
                }
            }
        } catch (t: Throwable) {
            if (!committed) staging.deleteRecursively()
            throw t
        }
        if (!committed) { staging.deleteRecursively(); throw BackupException("La copia no contiene datos") }
        finishSwap()
        prefs?.let { data.prefs.importRaw(it) }
        data.files.clearPlainCache()
        runCatching { data.scheduler.rescheduleAll() }
        if (data.documents.pendingOcr().isNotEmpty()) runCatching { data.ocrScheduler.enqueue() }
        data.diagnostics.log("NODE-BKP", "INFO", "restore ok tables=${manifest.tables.values.sum()} files=${manifest.fileCount}")
        onProgress(BackupProgress(total, total, "Restauración completada"))
        RestoreReport(manifest, safety)
    }

    /** Deshace la última restauración volviendo al estado guardado justo antes. */
    suspend fun undoLastRestore(onProgress: (BackupProgress) -> Unit = {}): RestoreReport {
        val f = safetyFile
        if (!f.exists()) throw BackupException("No hay ninguna restauración que deshacer")
        val k = runCatching { data.secrets.get(SAFETY_KEY) }.getOrNull() ?: throw BackupException("No se puede abrir la copia previa en este teléfono")
        val r = restoreInternal({ f.inputStream() }, BackupKey.Raw(k), makeSafetyCopy = false, onProgress)
        f.delete()
        return r
    }

    fun canUndo(): Boolean = safetyFile.exists()

    /** Termina un cambio de carpetas interrumpido o descarta una preparación a medias. Idempotente. */
    fun recoverInterrupted() {
        if (staging.exists()) {
            if (File(staging, COMMITTED).exists()) finishSwap() else staging.deleteRecursively()
        }
        if (oldDir.exists() && !staging.exists()) oldDir.deleteRecursively()
    }

    private fun finishSwap() {
        oldDir.mkdirs()
        for (sub in FILE_DIRS) {
            val cur = File(filesDir, sub)
            val next = File(staging, sub)
            if (!next.exists()) next.mkdirs()
            if (cur.exists()) {
                val parked = File(oldDir, sub)
                parked.deleteRecursively()
                if (!cur.renameTo(parked)) { cur.copyRecursively(parked, overwrite = true); cur.deleteRecursively() }
            }
            if (!next.renameTo(cur)) { next.copyRecursively(cur, overwrite = true); next.deleteRecursively() }
        }
        staging.deleteRecursively()
        oldDir.deleteRecursively()
    }

/** Comprueba, dentro de la transacción de restauración, que cada tabla tiene las filas que indica la copia. */
    private fun verifyCounts(manifest: BackupManifest) {
        val db = data.database.openHelper.writableDatabase
        val wrong = manifest.tables.filter { (t, _) -> t in TABLES }.mapNotNull { (t, expected) ->
            val got = db.query("SELECT COUNT(*) FROM `$t`").use { c -> if (c.moveToFirst()) c.getInt(0) else -1 }
            if (got != expected) "$t ($got de $expected)" else null
        }
        if (wrong.isNotEmpty()) {
            throw BackupException("La copia no se ha podido restaurar entera (${wrong.size} tipos de datos incompletos); no se ha cambiado nada")
        }
    }

    /** Sustituye las tablas dentro de una transacción. [beforeCommit] puede abortarla lanzando una excepción. */
    private fun applyData(input: InputStream, beforeCommit: () -> Unit) {
        val db = data.database.openHelper.writableDatabase
        val r = JsonReader(input.reader(Charsets.UTF_8).buffered(64 * 1024))
        // Transacción de Room: si algo falla se revierte entera y Room avisa a las pantallas al confirmar.
        try { data.database.runInTransaction {
            for (t in TABLES.reversed()) db.execSQL("DELETE FROM `$t`")
            r.beginObject()
            while (r.hasNext()) {
                if (r.nextName() != "tables") { r.skipValue(); continue }
                r.beginArray()
                while (r.hasNext()) readTable(r, db)
                r.endArray()
            }
            r.endObject()
            // Consume el resto de la entrada para completar el hash.
            val sink = ByteArray(8192); while (input.read(sink) >= 0) { }
            beforeCommit()
        } } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException("No se pudieron aplicar los datos de la copia; no se ha cambiado nada", e)
        }
    }

    private fun readTable(r: JsonReader, db: SupportSQLiteDatabase) {
        var name: String? = null
        var cols: List<String> = emptyList()
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "name" -> name = r.nextString()
                "columns" -> { val l = mutableListOf<String>(); r.beginArray(); while (r.hasNext()) l += r.nextString(); r.endArray(); cols = l }
                "rows" -> {
                    val table = name
                    if (table == null || table !in TABLES) { r.skipValue(); continue }
                    val existing = tableColumns(db, table)
                    r.beginArray()
                    while (r.hasNext()) {
                        val row = arrayOfNulls<Any?>(cols.size)
                        r.beginArray()
                        var i = 0
                        while (r.hasNext()) { val v = readValue(r); if (i < row.size) row[i] = v; i++ }
                        r.endArray()
                        transformIn(table, cols, row)
                        val cv = ContentValues()
                        cols.forEachIndexed { idx, c -> if (c in existing) putValue(cv, c, row[idx]) }
                        db.insert(table, android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT, cv)
                    }
                    r.endArray()
                }
                else -> r.skipValue()
            }
        }
        r.endObject()
    }

    private fun tableColumns(db: SupportSQLiteDatabase, table: String): Set<String> =
        db.query("PRAGMA table_info(`$table`)").use { c -> buildSet { val i = c.getColumnIndex("name"); while (c.moveToNext()) add(c.getString(i)) } }

    private fun readValue(r: JsonReader): Any? = when (r.peek()) {
        JsonToken.NULL -> { r.nextNull(); null }
        JsonToken.NUMBER -> { val s = r.nextString(); s.toLongOrNull() ?: s.toDouble() }
        JsonToken.STRING -> r.nextString()
        JsonToken.BOOLEAN -> if (r.nextBoolean()) 1L else 0L
        JsonToken.BEGIN_OBJECT -> {
            var bytes: ByteArray? = null
            var secret: String? = null
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "b64" -> bytes = Base64.decode(r.nextString(), Base64.NO_WRAP)
                    "sec" -> secret = r.nextString()
                    else -> r.skipValue()
                }
            }
            r.endObject()
            if (secret != null) SecretText(secret!!) else bytes
        }
        else -> { r.skipValue(); null }
    }

    private fun putValue(cv: ContentValues, c: String, v: Any?) {
        when (v) {
            null -> cv.putNull(c)
            is Long -> cv.put(c, v)
            is Double -> cv.put(c, v)
            is String -> cv.put(c, v)
            is ByteArray -> cv.put(c, v)
            else -> cv.put(c, v.toString())
        }
    }

    private fun transformIn(table: String, cols: List<String>, row: Array<Any?>) {
        when (table) {
            "events" -> {
                val i = cols.indexOf("photoPath")
                val p = row.getOrNull(i) as? String
                if (p != null) row[i] = if (isSafeRelative(p)) File(filesDir, p).absolutePath else null
            }
            "stored_files" -> {
                val i = cols.indexOf("relativePath")
                val p = row.getOrNull(i) as? String
                if (p != null && !isSafeRelative(p)) throw BackupException("La copia contiene rutas no válidas")
            }
            "documents" -> {
                // Copias de formato 1: los campos de la bóveda venían como texto normal.
                val vi = cols.indexOf("vault")
                if (vi >= 0 && (row[vi] as? Long) == 1L) {
                    for (name in LEGACY_VAULT_FIELDS) {
                        val i = cols.indexOf(name)
                        (row.getOrNull(i) as? String)?.let { row[i] = data.vault.encryptString(it) }
                    }
                }
            }
        }
        // Campos protegidos: se cifran con la clave de ESTE teléfono.
        for (i in row.indices) { (row[i] as? SecretText)?.let { row[i] = data.vault.encryptString(it.plain) } }
    }

    private fun parsePrefs(json: String): Map<String, Any> {
        val o = JSONObject(json)
        return o.keys().asSequence().mapNotNull { k ->
            val v: Any? = when (val raw = o.get(k)) {
                is JSONObject -> when {
                    raw.has("set") -> raw.getJSONArray("set").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
                    raw.has("long") -> raw.getLong("long")
                    else -> null
                }
                is Boolean, is String, is Int -> raw
                is Long -> raw.toInt()
                else -> null
            }
            v?.let { k to it }
        }.toMap()
    }

    companion object {
        /** Tablas del usuario, en orden de inserción (padres antes que hijos). El índice de búsqueda se regenera solo. */
        val TABLES = listOf(
            "events", "event_alerts", "event_cycles", "tasks", "notes", "stored_files", "documents", "inbox_items", "search_history",
            // Fase 4 (padres antes que hijos: la restauración inserta en este orden y borra en el inverso).
            "fin_categories", "fin_merchant_rules", "fin_transactions", "fin_budgets", "fin_receipts", "fin_receipt_items",
            "fin_subscriptions", "fin_subscription_prices", "fin_loans", "fin_loan_events",
            "work_jobs", "work_shift_types", "work_days", "work_overtime", "work_payslips", "work_absences",
            // Fase 5: lugares, garaje, movilidad y lista de la compra.
            "places", "vehicles", "vehicle_logs", "mob_favorites", "mob_prices", "shopping_items",
            // Fase 6: familia, salud, hogar e inventario, pedidos y garantías.
            "family_members", "family_event_links", "health_meds", "health_dose_tasks", "health_appointments", "health_records",
            "home_items", "home_maintenance", "home_logs", "orders",
            // A1: última vez, gestiones y rutinas.
            "last_time_items", "last_time_logs", "errands", "errand_logs", "routines", "routine_steps", "routine_runs",
            // A2: historial de QR y temporizadores.
            "qr_history", "tool_timers",
            // 0.9.18: registros personales (padres antes que su historial) y ciclo menstrual.
            "life_records", "life_record_logs", "cycle_days",
        )
        private val LEGACY_VAULT_FIELDS = listOf("description", "ocrText")
        private val FILE_DIRS = listOf("store", "photos", FileStore.VAULT_DIR)
        const val DATA = "data.json"
        const val PREFS = "prefs.json"
        const val MANIFEST = "manifest.json"
        private const val COMMITTED = "COMMITTED"
        private const val SAFETY_KEY = "safety-key"
        private val SAFE = Regex("^(store|photos|vault)/[A-Za-z0-9._\\-]+(/[A-Za-z0-9._\\-]+)?$")

        fun isSafeRelative(p: String) = SAFE.matches(p) && ".." !in p
        fun isSafeEntry(name: String) = name.startsWith("files/") && isSafeRelative(name.removePrefix("files/"))
    }
}

/** Valor protegido leído de una copia: se vuelve a cifrar antes de guardarlo. */
private class SecretText(val plain: String)

internal fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

private class NonClosing(input: InputStream) : FilterInputStream(input) { override fun close() {} }

private class CountingOutputStream(out: OutputStream) : FilterOutputStream(out) {
    var count = 0L
    override fun write(b: Int) { out.write(b); count++ }
    override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len); count += len }
}

private class HashingInputStream(input: InputStream) : FilterInputStream(input) {
    private val md = MessageDigest.getInstance("SHA-256")
    override fun read(): Int = super.read().also { if (it >= 0) md.update(it.toByte()) }
    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) md.update(b, off, it) }
    fun hex(): String = md.digest().hex()
}
