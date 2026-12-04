package com.allthis.core.data.model

import com.allthis.core.database.entity.DocumentEntity
import com.allthis.core.database.entity.InboxItemEntity
import com.allthis.core.database.entity.StoredFileEntity

enum class DocumentCategory(val label: String) {
    CONTRACTS("Contratos"), IDENTITY("Identidad"), PAYROLL("Nóminas"), INVOICES("Facturas"),
    TICKETS("Tickets"), WARRANTIES("Garantías"), INSURANCE("Seguros"), HEALTH("Salud"),
    VEHICLE("Vehículo"), HOME("Hogar"), WORK("Trabajo"), PHOTOS("Fotos"), LINKS("Enlaces"), OTHER("Otros");

    companion object { fun of(key: String?) = entries.firstOrNull { it.name == key } ?: OTHER }
}

enum class DocumentKind { FILE, SCAN, LINK }
enum class OcrState { NONE, PENDING, DONE, FAILED, UNSUPPORTED }

data class StoredFile(
    val id: Long,
    val sha256: String,
    val relativePath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val originalName: String,
    val createdAt: Long,
) {
    val isImage get() = mimeType.startsWith("image/")
    val isPdf get() = mimeType == "application/pdf"
    val extension get() = originalName.substringAfterLast('.', "").lowercase().take(8)
}

data class Document(
    val id: Long = 0,
    val title: String,
    val description: String = "",
    val category: DocumentCategory = DocumentCategory.OTHER,
    val tags: List<String> = emptyList(),
    val kind: DocumentKind = DocumentKind.FILE,
    val fileId: Long? = null,
    val linkUrl: String? = null,
    val ocrText: String = "",
    val ocrState: OcrState = OcrState.NONE,
    val expiresAt: Long? = null,
    val remindDaysBefore: Int? = null,
    val reminderTaskId: Long? = null,
    val linkedEventId: Long? = null,
    val inInbox: Boolean = false,
    val favorite: Boolean = false,
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    /** Archivo asociado (resuelto al leer). */
    val file: StoredFile? = null,
    /** En la bóveda (archivo, descripción y texto OCR cifrados). */
    val vault: Boolean = false,
)

enum class InboxKind { TEXT, LINK, VOICE }
enum class InboxStatus { PENDING, ORGANIZED, ARCHIVED }

data class InboxItem(
    val id: Long = 0,
    val text: String,
    val kind: InboxKind = InboxKind.TEXT,
    val status: InboxStatus = InboxStatus.PENDING,
    val organizedType: String? = null,
    val organizedId: Long? = null,
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

fun StoredFileEntity.toModel() = StoredFile(id, sha256, relativePath, mimeType, sizeBytes, originalName, createdAt)

fun DocumentEntity.toModel(file: StoredFile? = null) = Document(
    id = id, title = title, description = description, category = DocumentCategory.of(category),
    tags = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() },
    kind = runCatching { DocumentKind.valueOf(kind) }.getOrElse { DocumentKind.FILE },
    fileId = fileId, linkUrl = linkUrl, ocrText = ocrText,
    ocrState = runCatching { OcrState.valueOf(ocrState) }.getOrElse { OcrState.NONE },
    expiresAt = expiresAt, remindDaysBefore = remindDaysBefore, reminderTaskId = reminderTaskId,
    linkedEventId = linkedEventId, inInbox = inInbox, favorite = favorite, isDemo = isDemo,
    createdAt = createdAt, updatedAt = updatedAt, file = file, vault = vault,
)

fun Document.toEntity() = DocumentEntity(
    id = id, title = title, description = description, category = category.name, tags = tags.joinToString(","),
    kind = kind.name, fileId = fileId, linkUrl = linkUrl, ocrText = ocrText, ocrState = ocrState.name,
    expiresAt = expiresAt, remindDaysBefore = remindDaysBefore, reminderTaskId = reminderTaskId,
    linkedEventId = linkedEventId, inInbox = inInbox, favorite = favorite, isDemo = isDemo,
    createdAt = createdAt, updatedAt = updatedAt, vault = vault,
)

fun InboxItemEntity.toModel() = InboxItem(
    id, text, runCatching { InboxKind.valueOf(kind) }.getOrElse { InboxKind.TEXT },
    runCatching { InboxStatus.valueOf(status) }.getOrElse { InboxStatus.PENDING },
    organizedType, organizedId, isDemo, createdAt, updatedAt,
)
