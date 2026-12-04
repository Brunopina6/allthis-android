package com.allthis.core.data.files

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.allthis.core.data.Clock
import com.allthis.core.data.model.StoredFile
import com.allthis.core.data.model.toModel
import com.allthis.core.database.dao.FileDao
import com.allthis.core.database.entity.StoredFileEntity
import com.allthis.core.security.VaultCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

data class ImportResult(val file: StoredFile, val duplicate: Boolean)

/**
 * Almacén de archivos administrado por AllThis (filesDir/store, privado de la app).
 * - Copia por bloques: nunca carga el archivo completo en memoria.
 * - SHA-256 calculado durante la copia; un archivo idéntico no se guarda dos veces.
 * - Los archivos solo se borran cuando ningún documento los usa y por acción del usuario.
 */
class FileStore(context: Context, private val dao: FileDao, private val clock: Clock, private val vault: () -> VaultCipher) {
    private val appContext = context.applicationContext
    val root: File = File(appContext.filesDir, "store")
    private val tmpDir: File get() = File(appContext.cacheDir, "import-tmp").apply { mkdirs() }
    private val plainCache: File get() = File(appContext.cacheDir, "vault-view").apply { mkdirs() }

    /** Ruta física. En la bóveda el contenido está cifrado: usar [openPlain] o [plainFile]. */
    fun fileOf(f: StoredFile): File = File(appContext.filesDir, f.relativePath)

    fun isVault(f: StoredFile) = f.relativePath.startsWith(VAULT_DIR + "/")

    /** Contenido legible (descifra si está en la bóveda). */
    fun openPlain(f: StoredFile): InputStream =
        if (isVault(f)) vault().decryptingStream(fileOf(f).inputStream().buffered(64 * 1024)) else fileOf(f).inputStream()

    /**
     * Archivo legible para vista previa, OCR o compartir. Para la bóveda se descifra en la caché privada;
     * quien lo pida debe llamar a [releasePlain] al terminar.
     */
    suspend fun plainFile(f: StoredFile): File = withContext(Dispatchers.IO) {
        if (!isVault(f)) return@withContext fileOf(f)
        val ext = f.originalName.substringAfterLast('.', "bin").lowercase().filter { it.isLetterOrDigit() }.take(8).ifEmpty { "bin" }
        val out = File(plainCache, "${f.id}-${System.nanoTime()}.$ext")
        openPlain(f).use { i -> out.outputStream().use { o -> i.copyTo(o, 64 * 1024) } }
        out
    }

    fun releasePlain(file: File?) { if (file != null && file.parentFile == plainCache) file.delete() }

    /** Borra copias descifradas que hayan quedado (p. ej. tras un cierre inesperado). */
    fun clearPlainCache() { plainCache.listFiles()?.forEach { it.delete() } }

    /** Guarda un contenido cifrado en la bóveda (no se deduplica: cada documento tiene su copia cifrada). */
    suspend fun storeVault(input: InputStream, name: String, mime: String): StoredFile = withContext(Dispatchers.IO) {
        val uuid = java.util.UUID.randomUUID().toString().replace("-", "")
        val rel = "$VAULT_DIR/$uuid.bin"
        val dest = File(appContext.filesDir, rel).apply { parentFile?.mkdirs() }
        val tmp = File(dest.parentFile, "$uuid.part")
        var size = 0L
        try {
            vault().encryptingStream(tmp.outputStream().buffered(64 * 1024)).use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) { coroutineContext.ensureActive(); val r = input.read(buf); if (r < 0) break; out.write(buf, 0, r); size += r }
            }
            if (!tmp.renameTo(dest)) { tmp.copyTo(dest, overwrite = true) }
        } finally { tmp.delete() }
        // El nombre original también se cifra: puede revelar el contenido («informe-medico.pdf»).
        val entity = StoredFileEntity(sha256 = "vault:$uuid", relativePath = rel, mimeType = mime, sizeBytes = size, originalName = vault().encryptString(name), createdAt = clock.now())
        entity.copy(id = dao.insert(entity)).toModel().copy(originalName = name)
    }

    suspend fun get(id: Long): StoredFile? = dao.get(id)?.toModel()

    data class SourceInfo(val name: String, val size: Long?, val mime: String)

    fun describe(uri: Uri): SourceInfo {
        val cr = appContext.contentResolver
        var name: String? = null
        var size: Long? = null
        if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
            runCatching {
                cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val si = c.getColumnIndex(OpenableColumns.SIZE)
                        if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni)
                        if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                    }
                }
            }
        }
        val n = sanitizeName(name ?: uri.lastPathSegment ?: "archivo")
        val mime = cr.getType(uri) ?: mimeFromName(n)
        return SourceInfo(n, size, mime)
    }

    /** Importa desde un URI compartido o elegido. [onProgress] recibe (bytes copiados, total si se conoce). */
    suspend fun import(uri: Uri, onProgress: (Long, Long?) -> Unit = { _, _ -> }): ImportResult = withContext(Dispatchers.IO) {
        val info = describe(uri)
        val input = appContext.contentResolver.openInputStream(uri) ?: error("No se pudo abrir el archivo")
        input.use { store(it, info.name, info.mime, info.size, onProgress) }
    }

    suspend fun importFile(source: File, name: String, mime: String): ImportResult = withContext(Dispatchers.IO) {
        source.inputStream().use { store(it, sanitizeName(name), mime, source.length()) { _, _ -> } }
    }

    suspend fun store(input: InputStream, name: String, mime: String, total: Long?, onProgress: (Long, Long?) -> Unit): ImportResult {
        val tmp = File.createTempFile("imp", ".part", tmpDir)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var copied = 0L
            var lastReport = 0L
            tmp.outputStream().buffered(64 * 1024).use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    coroutineContext.ensureActive()
                    val r = input.read(buf)
                    if (r < 0) break
                    digest.update(buf, 0, r)
                    out.write(buf, 0, r)
                    copied += r
                    if (copied - lastReport > 256 * 1024) { onProgress(copied, total); lastReport = copied }
                }
            }
            onProgress(copied, total ?: copied)
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            dao.bySha(sha)?.let { existing ->
                // Si el archivo físico se perdió, se restaura con la copia nueva.
                val f = File(appContext.filesDir, existing.relativePath)
                if (!f.exists()) { f.parentFile?.mkdirs(); tmp.copyTo(f, overwrite = true) }
                return ImportResult(existing.toModel(), duplicate = true)
            }
            val ext = name.substringAfterLast('.', "").lowercase().filter { it.isLetterOrDigit() }.take(8)
                .ifEmpty { MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin" }
            val rel = "store/${sha.take(2)}/$sha.$ext"
            val dest = File(appContext.filesDir, rel)
            dest.parentFile?.mkdirs()
            if (!tmp.renameTo(dest)) { tmp.copyTo(dest, overwrite = true) }
            val entity = StoredFileEntity(sha256 = sha, relativePath = rel, mimeType = mime, sizeBytes = copied, originalName = name, createdAt = clock.now())
            val id = runCatching { dao.insert(entity) }.getOrElse {
                // Carrera con otra importación del mismo contenido.
                return dao.bySha(sha)?.let { ImportResult(it.toModel(), true) } ?: throw it
            }
            return ImportResult(entity.copy(id = id).toModel(), duplicate = false)
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    /** Borra el archivo físico solo si ningún documento lo referencia. */
    suspend fun deleteIfUnreferenced(fileId: Long): Boolean = withContext(Dispatchers.IO) {
        if (dao.references(fileId) > 0) return@withContext false
        val f = dao.get(fileId) ?: return@withContext false
        File(appContext.filesDir, f.relativePath).delete()
        dao.delete(fileId)
        true
    }

    companion object {
        const val VAULT_DIR = "vault"

        fun sanitizeName(raw: String): String =
            raw.substringAfterLast('/').replace(Regex("[\\\\:*?\"<>|\\u0000-\\u001f]"), "_").trim().take(120).ifEmpty { "archivo" }

        fun mimeFromName(name: String): String =
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"

        fun titleFromName(name: String): String =
            name.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim().replaceFirstChar { it.uppercase() }.ifEmpty { name }
    }
}
