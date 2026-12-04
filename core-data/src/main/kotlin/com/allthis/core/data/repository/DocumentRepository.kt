package com.allthis.core.data.repository

import com.allthis.core.data.Clock
import com.allthis.core.data.files.FileStore
import com.allthis.core.data.model.Document
import com.allthis.core.data.model.DocumentCategory
import com.allthis.core.data.model.DocumentKind
import com.allthis.core.data.model.OcrState
import com.allthis.core.data.model.StoredFile
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.model.TaskKind
import com.allthis.core.data.model.toEntity
import com.allthis.core.data.model.toModel
import com.allthis.core.database.dao.DocumentDao
import com.allthis.core.database.dao.FileDao
import com.allthis.core.database.entity.DocumentEntity
import com.allthis.core.security.VaultCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** Contrato con el nodo de OCR (core-scan). core-data no conoce ML Kit. */
fun interface OcrScheduler { fun enqueue() }

/** Nodo NODE-DOC: documentos, escaneos y enlaces guardados. */
class DocumentRepository(
    private val dao: DocumentDao,
    private val fileDao: FileDao,
    val files: FileStore,
    private val tasks: TaskRepository,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
    private val ocr: () -> OcrScheduler,
    private val vault: () -> VaultCipher,
) {
    /**
     * Descifra los campos protegidos de los documentos de la bóveda: título, descripción, etiquetas, enlace, texto OCR
     * y nombre original del archivo. Si un campo no se puede abrir se muestra un texto neutro (nunca se borra).
     */
    private fun decode(e: DocumentEntity, file: StoredFile?): Document {
        if (!e.vault) return e.toModel(file)
        val v = vault()
        fun open(s: String, fallback: String) = runCatching { v.decryptString(s) }.getOrDefault(fallback)
        val plainEntity = e.copy(
            title = open(e.title, "Documento protegido"), description = open(e.description, ""), tags = open(e.tags, ""),
            ocrText = open(e.ocrText, ""), linkUrl = e.linkUrl?.let { open(it, "") },
        )
        val plainFile = file?.let { it.copy(originalName = open(it.originalName, "documento.${it.mimeType.substringAfter('/').take(5)}")) }
        return plainEntity.toModel(plainFile)
    }

    private fun encode(e: DocumentEntity): DocumentEntity {
        if (!e.vault) return e
        val v = vault()
        return e.copy(
            title = v.encryptString(e.title), description = v.encryptString(e.description), tags = v.encryptString(e.tags),
            ocrText = v.encryptString(e.ocrText), linkUrl = e.linkUrl?.let { v.encryptString(it) },
        )
    }

    /**
     * Cifra los metadatos de documentos que entraron en la bóveda antes de la fase 4 (solo se cifraban descripción y OCR)
     * o que llegan de una copia antigua. Idempotente: lo ya cifrado no cambia.
     */
    suspend fun protectLegacyVaultMetadata(): Int {
        var n = 0
        for (e in dao.all().filter { it.vault }) {
            val enc = encode(e)
            if (enc != e) { dao.upsert(enc); n++ }
            e.fileId?.let { fid -> fileDao.get(fid) }?.let { f ->
                if (!VaultCipher.isEncrypted(f.originalName)) fileDao.update(f.copy(originalName = vault().encryptString(f.originalName)))
            }
        }
        if (n > 0) diagnostics.log("NODE-DOC", "INFO", "vault metadata protected count=$n")
        return n
    }

    private fun observeWhere(inVault: Boolean): Flow<List<Document>> =
        combine(dao.observeAll(), fileDao.observeAll()) { docs, fs ->
            val byId = fs.associateBy { it.id }
            docs.filter { it.vault == inVault }.map { d -> decode(d, d.fileId?.let { byId[it]?.toModel() }) }
        }

    /** Documentos normales (la bóveda nunca aparece aquí ni en el buscador). */
    fun observeDocuments(): Flow<List<Document>> = observeWhere(false)

    /** Sólo tras autenticar al usuario. */
    fun observeVault(): Flow<List<Document>> = observeWhere(true)

    fun observe(id: Long): Flow<Document?> =
        combine(dao.observe(id), fileDao.observeAll()) { d, fs -> d?.let { decode(it, it.fileId?.let { fid -> fs.firstOrNull { f -> f.id == fid }?.toModel() }) } }

    suspend fun get(id: Long): Document? = dao.get(id)?.let { decode(it, it.fileId?.let { f -> fileDao.get(f)?.toModel() }) }

    suspend fun isVault(id: Long): Boolean = dao.get(id)?.vault == true

    suspend fun pendingOcr(): List<Document> = dao.pendingOcr().map { decode(it, it.fileId?.let { f -> fileDao.get(f)?.toModel() }) }

    fun ocrSupported(file: StoredFile?): Boolean = file != null && (file.isImage || file.isPdf)

    /** Crea un documento a partir de un archivo ya guardado en el almacén. */
    suspend fun createFromFile(
        file: StoredFile, title: String, category: DocumentCategory, description: String = "", tags: List<String> = emptyList(),
        kind: DocumentKind = DocumentKind.FILE, inInbox: Boolean = false, expiresAt: Long? = null, remindDaysBefore: Int? = null,
    ): Long {
        val doc = Document(
            title = title.trim().ifEmpty { FileStore.titleFromName(file.originalName) }, description = description.trim(),
            category = category, tags = tags, kind = kind, fileId = file.id,
            ocrState = if (ocrSupported(file)) OcrState.PENDING else OcrState.UNSUPPORTED,
            inInbox = inInbox, expiresAt = expiresAt, remindDaysBefore = remindDaysBefore,
        )
        val id = save(doc)
        if (doc.ocrState == OcrState.PENDING) ocr().enqueue()
        return id
    }

    suspend fun createLink(url: String, title: String, category: DocumentCategory = DocumentCategory.LINKS, description: String = "", inInbox: Boolean = false): Long =
        save(Document(title = title.trim().ifEmpty { url.removePrefix("https://").removePrefix("http://").take(60) }, description = description, category = category, kind = DocumentKind.LINK, linkUrl = url.trim(), inInbox = inInbox))

    /** Guarda metadatos y sincroniza el aviso de caducidad como recordatorio normal (reutiliza las alarmas). */
    suspend fun save(doc: Document): Long {
        val now = clock.now()
        val prev = if (doc.id != 0L) dao.get(doc.id) else null
        var reminderId = prev?.reminderTaskId
        val wantsReminder = doc.expiresAt != null && doc.remindDaysBefore != null
        if (wantsReminder) {
            val zone = ZoneId.systemDefault()
            val expiryDay = Instant.ofEpochMilli(doc.expiresAt!!).atZone(zone).toLocalDate()
            val due = expiryDay.minusDays(doc.remindDaysBefore!!.toLong()).atTime(LocalTime.of(10, 0)).atZone(zone).toInstant().toEpochMilli()
            val existing = reminderId?.let { tasks.get(it) }
            val task = (existing ?: TaskItem(title = "", kind = TaskKind.REMINDER)).copy(
                title = if (doc.vault) "Renovar un documento de la bóveda" else "Renovar: ${doc.title.trim()}", notes = "Caduca el ${java.time.format.DateTimeFormatter.ofPattern("d/M/yyyy").format(expiryDay)}",
                dueAt = due, hasTime = true, notify = due > now, done = existing?.done ?: false,
                ownerModule = com.allthis.core.common.modules.ModuleIds.DOCUMENTS, masked = false,
            )
            reminderId = tasks.save(task)
        } else if (reminderId != null) {
            tasks.delete(reminderId); reminderId = null
        }
        val e = encode(doc.copy(reminderTaskId = reminderId, createdAt = prev?.createdAt ?: now, updatedAt = now).toEntity())
        val id = dao.upsert(e).let { if (doc.id != 0L) doc.id else it }
        diagnostics.log("NODE-DOC", "INFO", if (prev == null) "document created #$id" else "document updated #$id")
        return id
    }

    suspend fun setInbox(id: Long, inInbox: Boolean) { dao.get(id)?.let { dao.upsert(it.copy(inInbox = inInbox, updatedAt = clock.now())) } }
    suspend fun setFavorite(id: Long, fav: Boolean) { dao.get(id)?.let { dao.upsert(it.copy(favorite = fav, updatedAt = clock.now())) } }
    suspend fun setOcr(id: Long, text: String, state: OcrState) {
        val inVault = dao.get(id)?.vault == true
        dao.setOcr(id, if (inVault) vault().encryptString(text) else text, state.name)
    }

    /**
     * Mueve un documento a la bóveda: cifra una copia del archivo, cifra descripción y texto OCR
     * y elimina la copia legible si ningún otro documento la usa.
     */
    suspend fun moveToVault(id: Long) {
        val d = get(id) ?: return
        if (d.vault) return
        var newFileId = d.fileId
        val old = d.file
        if (old != null) {
            val enc = files.openPlain(old).use { files.storeVault(it, old.originalName, old.mimeType) }
            newFileId = enc.id
        }
        save(d.copy(vault = true, fileId = newFileId, inInbox = false))
        if (old != null && old.id != newFileId) files.deleteIfUnreferenced(old.id)
        diagnostics.log("NODE-DOC", "INFO", "document moved to vault #$id")
    }

    /** Saca un documento de la bóveda: vuelve a ser visible y buscable. */
    suspend fun removeFromVault(id: Long) {
        val d = get(id) ?: return
        if (!d.vault) return
        var newFileId = d.fileId
        val enc = d.file
        if (enc != null) {
            val plain = files.openPlain(enc).use { files.store(it, enc.originalName, enc.mimeType, enc.sizeBytes) { _, _ -> } }
            newFileId = plain.file.id
        }
        save(d.copy(vault = false, fileId = newFileId))
        if (enc != null && enc.id != newFileId) files.deleteIfUnreferenced(enc.id)
        diagnostics.log("NODE-DOC", "INFO", "document removed from vault #$id")
    }

    suspend fun retryOcr(id: Long) {
        dao.setOcr(id, dao.get(id)?.ocrText.orEmpty(), OcrState.PENDING.name)
        ocr().enqueue()
    }

    /** Borrado manual: quita el documento, su recordatorio y el archivo si ya nadie lo usa. */
    suspend fun delete(id: Long) {
        val d = dao.get(id) ?: return
        d.reminderTaskId?.let { tasks.delete(it) }
        dao.delete(id)
        d.fileId?.let { files.deleteIfUnreferenced(it) }
        diagnostics.log("NODE-DOC", "INFO", "document deleted #$id")
    }

    /** Documento que ya usa ese archivo (para avisar de duplicados). */
    suspend fun findByFile(fileId: Long): Document? = observeDocumentsOnce().firstOrNull { it.fileId == fileId }

    private suspend fun observeDocumentsOnce(): List<Document> = observeDocuments().first()
}
