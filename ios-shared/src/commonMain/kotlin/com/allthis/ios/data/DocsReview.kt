package com.allthis.ios.data

/*
 * Revisión de Documentos y archivos (8-dic): lo que faltaba frente a Android en documentos, bóveda, bandeja «Vaciar mi mente»,
 * grabadora y buscador. Ver docs/IOS_DOCUMENTS_REVIEW.md.
 */

/** Archivo de una copia de Android (`stored_files`): ruta nueva en el iPhone, bytes, tipo, nombre original y ruta en la copia. */
class AndroidFile(val path: String, val bytes: ByteArray, val mime: String, val name: String, val rel: String, val createdAt: Long)

/** Documento de la bóveda de Android pendiente de cifrar en la bóveda del iPhone. [bytes] null = sin archivo (enlace o ficha). */
class AndroidVaultDoc(val id: String, val meta: VaultMeta, val bytes: ByteArray?, val at: Long)

/** Guarda en la bóveda (que debe estar abierta) los documentos de la bóveda de Android. Lo que ya está (mismo id) no se repite. */
fun AndroidImport.saveVaultDocs(store: Store, list: List<AndroidVaultDoc>): String {
    if (list.isEmpty()) return "No hay documentos de la bóveda en la copia."
    if (!Vault.unlocked.value) return "Abre primero la bóveda."
    var added = 0; var failed = 0; var had = 0
    for (v in list) {
        if (store.data.value.vault.any { it.id == v.id }) { had++; continue }
        val remind = Vault.remindDay(v.meta)
        val ok = if (v.bytes != null) {
            Vault.addFile(store, v.bytes, v.meta.fileName.ifBlank { v.meta.title }, v.id, v.at,
                info = { m -> v.meta.copy(kind = m.kind, fileName = m.fileName, mime = m.mime.ifBlank { v.meta.mime }, size = m.size) }, remindOn = remind) != null
        } else { Vault.addNote(store, v.meta, v.id, v.at, remind); true }
        if (ok) added++ else failed++
    }
    return buildString {
        append(if (added == 0) "Los documentos de la bóveda de Android ya estaban en la bóveda." else "Guardado${if (added == 1) "" else "s"} en la bóveda, cifrado${if (added == 1) "" else "s"}: $added documento${if (added == 1) "" else "s"} de Android.")
        if (had > 0 && added > 0) append(" $had ya estaba${if (had == 1) "" else "n"}.")
        if (failed > 0) append(" $failed no se pudo guardar (comprueba el espacio libre).")
    }
}

/** Campos propios de los apuntes de la bandeja (en [Rec.extra]). */
object InboxExtra {
    /** «1» = archivado (Android: `InboxStatus.ARCHIVED`): sale aparte y no cuenta como pendiente. */
    internal const val ARCHIVED = "archivado"
    /** Cómo llegó: [VOICE] si se dictó (Android: `InboxKind.VOICE`). */
    internal const val VIA = "via"
    internal const val VOICE = "voz"

    fun archived(r: Rec) = r.extra[ARCHIVED] == "1"
    fun pending(r: Rec) = !r.done && !archived(r)

    /** Asuntos en que se separa un texto (el `CaptureSplitter` de Android: líneas, viñetas y punto y coma). */
    fun parts(text: String, split: Boolean): List<String> = if (split) Capture.split(text) else listOf(text.trim()).filter { it.isNotEmpty() }
}

/**
 * «Vaciar mi mente» de Android: guarda el texto como uno o varios asuntos (si [split]). Lo dictado lleva la marca de voz.
 * Devuelve los ids creados (vacío si no había nada).
 */
fun Store.captureInboxParts(text: String, split: Boolean, voice: Boolean = false): List<String> =
    InboxExtra.parts(text.take(IncomingLinks.MAX_TEXT), split).map { p ->
        val id = captureInbox(p)
        if (voice) update { d -> d.copy(records = d.records.map { if (it.id == id) it.copy(extra = it.extra + (InboxExtra.VIA to InboxExtra.VOICE)) else it }) }
        id
    }

/** Archivar o volver a pendientes (Android: `archive` / `restore`). Nunca se borra nada. */
fun Store.setInboxArchived(id: String, archived: Boolean) = update { d ->
    d.copy(records = d.records.map { r ->
        if (r.id != id) r else if (archived) r.copy(extra = r.extra + (InboxExtra.ARCHIVED to "1")) else r.copy(extra = r.extra - InboxExtra.ARCHIVED, done = false, doneAt = null)
    })
}

/**
 * «Enlace» de Android en la bandeja: guarda la dirección del apunte en Documentos (categoría Enlaces) y lo marca como procesado.
 * Devuelve el mensaje para la persona.
 */
fun Store.inboxToDocLink(recId: String, title: String): String {
    val r = data.value.records.firstOrNull { it.id == recId } ?: return "Ese apunte ya no está."
    val url = Regex("(https?://\\S+|www\\.\\S+)", RegexOption.IGNORE_CASE).find(r.title + " " + r.note)?.value
        ?: return "No hay ningún enlace (http:// o www.) en este apunte."
    val t = title.trim().replace(url, "").trim()
    saveLinkDoc(url, t) ?: return "La dirección del apunte no es válida."
    update { d -> d.copy(records = d.records.map { if (it.id == recId) it.copy(done = true, doneAt = Format.today().toString(), note = (it.note + "\n→ Enlace en Documentos: ${t.ifBlank { url }}").trim()) else it }) }
    return "Enlace guardado en Documentos."
}

/** Búsquedas recientes (como el historial del buscador de Android): solo en este iPhone, las 10 últimas, sin repetir. */
object SearchHistory {
    internal const val MAX = 10
    fun add(list: List<String>, query: String): List<String> {
        val q = query.trim().take(80)
        if (q.length < 2) return list
        return (listOf(q) + list.filterNot { it.equals(q, ignoreCase = true) }).take(MAX)
    }
}

fun Store.rememberSearch(query: String) = update { it.copy(searchHistory = SearchHistory.add(it.searchHistory, query)) }
fun Store.forgetSearch(query: String) = update { d -> d.copy(searchHistory = d.searchHistory.filterNot { it == query }) }
fun Store.clearSearchHistory() = update { it.copy(searchHistory = emptyList()) }
