package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.FileTypeBadge
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.formatBytes
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Days
import com.allthis.ios.data.Device
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.DocSource
import com.allthis.ios.data.Docs
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.Format
import com.allthis.ios.data.OcrState
import com.allthis.ios.data.RecordSpecs
import com.allthis.ios.data.Store
import com.allthis.ios.data.TextNorm
import com.allthis.ios.data.Vault
import com.allthis.ios.data.deleteDoc
import com.allthis.ios.data.saveDoc
import com.allthis.ios.data.toggleDocFav
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Documentos: importar desde Archivos, Fotos o el escáner (se guarda una copia; el original no se toca), categorías, etiquetas,
 * favoritos, caducidad con aviso para renovar, texto OCR para buscar, vista previa y compartir. Las fichas antiguas sin archivo
 * (también las traídas de Android) se siguen viendo abajo.
 */
@Composable
fun DocumentsScreen(data: AppData, store: Store, go: (Screen) -> Unit, onBack: () -> Unit, openId: String? = null) {
    var open by remember { mutableStateOf(openId) }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("Todos") }
    var q by remember { mutableStateOf("") }
    var fromApp by remember { mutableStateOf(false) }
    var attachTo by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    // El resultado de una importación llega por un flujo, como los datos del Store: la pantalla lo recoge en su hilo aunque el bucle termine en otro.
    val imported = remember { MutableStateFlow<ImportDone?>(null) }
    val importDone by imported.collectAsState()
    LaunchedEffect(importDone) { importDone?.let { r -> busy = false; msg = r.msg; if (r.open != null) open = r.open } }

    // Abierto desde el buscador: «Volver» regresa al buscador.
    data.docs.firstOrNull { it.id == open }?.let { d -> DocDetailScreen(d, store, onBack = { if (d.id == openId) onBack() else open = null }); return }

    /** Importa uno o varios archivos; [cleanup] borra las copias temporales (nunca el original). */
    fun importAll(paths: List<Pair<String, String>>, source: String, recId: String? = null, cleanup: Boolean = true) {
        if (paths.isEmpty()) return
        busy = true; msg = null
        scope.launch {
            var added: DocItem? = null; var count = 0
            val problems = mutableListOf<String>()
            for ((path, name) in paths) {
                val bytes = withContext(Dispatchers.Default) { FileIo.readBytes(path) }
                when (val r = Docs.import(store, bytes, name, source, recId)) {
                    is Docs.Imported.Added -> { count++; added = r.doc; Docs.runOcr(store, r.doc.id) }
                    is Docs.Imported.Duplicate -> problems += "«${Docs.safeName(name)}» ya estaba guardado como «${r.existing.title}»."
                    is Docs.Imported.Failed -> problems += "«${Docs.safeName(name)}»: ${r.reason}"
                }
                if (cleanup) runCatching { Device.delete(path) }
            }
            val text = (if (count > 1) listOf("Guardados $count documentos.") else emptyList<String>()).plus(problems).joinToString("\n").ifBlank { null }
            imported.value = ImportDone(text, if (count == 1 && problems.isEmpty()) added?.id else null, Store.now())
        }
    }

    fun pickFiles(recId: String? = null) = FileIo.pickAny { list -> importAll(list.map { it to it.substringAfterLast('/') }, DocSource.FILE, recId) }

    if (fromApp) {
        val files = data.files.filter { it.kind != FileKind.VOICE }
        Column(Modifier.fillMaxSize()) {
            ScreenTopBar("Elegir de AllThis", { fromApp = false })
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (files.isEmpty()) item { EmptyState(AllThisIcons.Files, "Sin archivos", "Aquí salen los escaneos y PDF hechos con AllThis o traídos de Android.") }
                items(files, key = { it.id }) { f ->
                    AllThisCard(Modifier.fillMaxWidth().testTag("de-allthis"), onClick = {
                        fromApp = false
                        // Se copia: el archivo de «Escanear a PDF» sigue donde estaba.
                        importAll(listOf(f.path to f.name + "." + f.path.substringAfterLast('.', "pdf")), DocSource.APP, attachTo, cleanup = false)
                        attachTo = null
                    }) {
                        Text(f.name, color = AllThisColors.Ink)
                        Text("${f.kind} · ${Format.date(Format.dayOf(f.at))}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                }
            }
        }
        return
    }

    val today = Format.today()
    val linked = data.docs.mapNotNull { it.recId }.toSet()
    val legacy = data.records.filter { it.kind == "document" && it.id !in linked }.sortedBy { it.endDate ?: "9999" }
    val cats = data.docs.map { it.category }.distinct().sorted()
    val shown = data.docs.filter { d ->
        when (filter) {
            "Todos" -> true
            "Favoritos" -> d.favorite
            "Caducan" -> (Days.until(d.expires, today) ?: Int.MAX_VALUE) <= 60
            else -> d.category == filter
        } && (q.isBlank() || TextNorm.matches(listOf(d.title, d.fileName, d.category, d.tags.joinToString(" "), d.reference, d.note, d.ocr).joinToString(" "), q))
    }.sortedWith(compareByDescending<DocItem> { it.favorite }.thenByDescending { it.updatedAt })

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Documentos", onBack, icon = nodeStyle("files.documents").icon) {
            IconButton({ go(Screen.Vault) }, Modifier.testTag("ir-boveda")) { Icon(AllThisIcons.Vault, "Bóveda", tint = AllThisColors.SageDark) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Añadir documento", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    Text("Se guarda una copia en AllThis: el original no se toca. Si ya lo tenías, no se guarda dos veces.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton(if (busy) "Guardando…" else "Desde Archivos", { if (!busy) pickFiles() }, Modifier.fillMaxWidth().testTag("doc-archivos"), icon = AllThisIcons.FolderOpen)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtleButton("Fotos", {
                            if (!busy) Device.photoWithoutLocation { p, err ->
                                if (p != null) importAll(listOf(p to "Foto ${Format.today()}.jpg"), DocSource.PHOTO) else if (err != null) msg = err
                            }
                        }, Modifier.testTag("doc-foto"), icon = AllThisIcons.Photo)
                        SubtleButton("Escanear", {
                            if (!busy) {
                                val tmp = "tmp/escaneo-${Store.now()}.pdf"
                                Device.scanDocument(tmp) { pages, err ->
                                    if (pages != null) importAll(listOf(tmp to "Escaneo ${Format.today()}.pdf"), DocSource.SCAN) else if (err != null) msg = err
                                }
                            }
                        }, Modifier.testTag("doc-escanear"), icon = AllThisIcons.Scan)
                        SubtleButton("De AllThis", { fromApp = true }, Modifier.testTag("doc-de-allthis"), icon = AllThisIcons.Files)
                    }
                    SubtleButton("Ficha sin archivo", { go(Screen.RecordEdit("document", null)) }, Modifier.testTag("doc-ficha"), icon = AllThisIcons.Add)
                }
            }
            msg?.let { m -> item { AllThisCard(Modifier.fillMaxWidth().testTag("mensaje-documentos")) { Text(m, color = AllThisColors.Ink) } } }
            if (data.docs.isNotEmpty()) {
                item { AllThisTextField(q, { q = it }, "Buscar en documentos (también su texto)", Modifier.fillMaxWidth().testTag("buscar-documentos"), leading = AllThisIcons.Search) }
                item { ChoiceChips(listOf("Todos", "Favoritos", "Caducan") + cats, filter, { it }, { filter = it }) }
            }
            items(shown, key = { it.id }) { d -> DocRow(d, today, { open = d.id }, { store.toggleDocFav(d.id) }) }
            if (data.docs.isNotEmpty() && shown.isEmpty()) item { Text("Ningún documento con ese filtro.", color = AllThisColors.InkSoft) }
            if (data.docs.isEmpty() && legacy.isEmpty()) item {
                EmptyState(AllThisIcons.Files, "Sin documentos", "Guarda aquí el DNI, el seguro, contratos o facturas: con categoría, aviso antes de caducar y su texto para buscarlos.")
            }
            if (legacy.isNotEmpty()) {
                item { Text("Fichas sin archivo", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp)) }
                items(legacy, key = { "rec-" + it.id }) { r ->
                    AllThisCard(Modifier.fillMaxWidth().testTag("ficha-documento"), onClick = { go(Screen.RecordEdit("document", r.id)) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(r.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                                RecordSpecs.documents.subtitle(r).takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
                            }
                            RecordSpecs.documents.badge(r, today)?.let { BadgePill(it) }
                        }
                        Row {
                            SubtleButton("Adjuntar archivo", { pickFiles(r.id) }, Modifier.testTag("adjuntar-${r.id}"), icon = AllThisIcons.Attach)
                            SubtleButton("De AllThis", { attachTo = r.id; fromApp = true })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DocRow(d: DocItem, today: kotlinx.datetime.LocalDate, onOpen: () -> Unit, onFav: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().testTag("documento"), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FileTypeBadge(d.mime)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(d.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(d.category, d.reference.ifBlank { null }, formatBytes(d.size), d.tags.takeIf { it.isNotEmpty() }?.joinToString(", ") { "#$it" }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Docs.badge(d, today)?.let { Spacer(Modifier.height(4.dp)); BadgePill(it) }
            }
            IconButton(onFav) { Icon(if (d.favorite) AllThisIcons.StarFilled else AllThisIcons.Star, if (d.favorite) "Quitar de favoritos" else "Marcar favorito", tint = AllThisColors.SageDark) }
        }
    }
}

@Composable
private fun DocDetailScreen(d: DocItem, store: Store, onBack: () -> Unit) {
    var title by remember(d.id) { mutableStateOf(d.title) }
    var category by remember(d.id) { mutableStateOf(d.category) }
    var tags by remember(d.id) { mutableStateOf(d.tags.joinToString(", ")) }
    var reference by remember(d.id) { mutableStateOf(d.reference) }
    var expires by remember(d.id) { mutableStateOf(d.expires) }
    var remind by remember(d.id) { mutableStateOf(d.remindDays) }
    var note by remember(d.id) { mutableStateOf(d.note) }
    var msg by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var showText by remember { mutableStateOf(false) }
    val vaultOpen by Vault.unlocked.collectAsState()
    val changed = title != d.title || category != d.category || tags != d.tags.joinToString(", ") || reference != d.reference || expires != d.expires || remind != d.remindDays || note != d.note

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(d.title, onBack) {
            IconButton({ store.toggleDocFav(d.id) }) { Icon(if (d.favorite) AllThisIcons.StarFilled else AllThisIcons.Star, if (d.favorite) "Quitar de favoritos" else "Marcar favorito", tint = AllThisColors.SageDark) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FileTypeBadge(d.mime)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(d.fileName, color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${formatBytes(d.size)} · ${d.source} · ${Format.date(Format.dayOf(d.createdAt))}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                    }
                    Row {
                        SubtleButton("Ver", { if (FileIo.exists(d.path)) FileIo.preview(d.path) else msg = "No se encuentra el archivo en este iPhone." }, Modifier.testTag("ver-documento"), icon = AllThisIcons.Visibility)
                        SubtleButton("Compartir", { Device.share(d.path) }, Modifier.testTag("compartir-documento"), icon = AllThisIcons.Share)
                    }
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    AllThisTextField(title, { title = it }, "Nombre", Modifier.testTag("doc-nombre"))
                    Spacer(Modifier.height(8.dp))
                    Text("Categoría", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                    ChoiceChips(Docs.categories, category, { it }, { category = it })
                    Spacer(Modifier.height(8.dp))
                    AllThisTextField(tags, { tags = it }, "Etiquetas (separadas por comas)", Modifier.testTag("doc-etiquetas"))
                    Spacer(Modifier.height(8.dp))
                    AllThisTextField(reference, { reference = it }, "Número o referencia", Modifier.testTag("doc-referencia"))
                    Spacer(Modifier.height(8.dp))
                    DateField("Caduca", expires, { expires = it }, Modifier.testTag("doc-caduca"), allowClear = true)
                    if (expires != null) {
                        Spacer(Modifier.height(6.dp))
                        Text("Avisar para renovarlo", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                        ChoiceChips(listOf(7, 15, 30, 60, 90), remind, { "$it días antes" }, { remind = it })
                    }
                    Spacer(Modifier.height(8.dp))
                    AllThisTextField(note, { note = it }, "Nota", Modifier.testTag("doc-nota"), singleLine = false, minLines = 2)
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton("Guardar cambios", {
                        store.saveDoc(d.copy(title = title, category = category, tags = tags.split(',').map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }.distinct(),
                            reference = reference.trim(), expires = expires, remindDays = remind, note = note))
                        msg = if (expires != null) "Guardado. Te avisará ${remind} días antes de que caduque (si los avisos están activados en Ajustes)." else "Guardado."
                    }, Modifier.fillMaxWidth().testTag("guardar-documento"), enabled = changed && title.isNotBlank())
                }
            }
            msg?.let { m -> item { Text(m, color = AllThisColors.InkSoft, modifier = Modifier.testTag("mensaje-documento")) } }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Texto del documento", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    val state = when (d.ocrState) {
                        OcrState.RUNNING -> "Leyendo el texto…"
                        OcrState.DONE -> "${d.ocr.length} caracteres leídos. Se usan para encontrarlo en el buscador."
                        OcrState.EMPTY -> if (Docs.canOcr(d.mime)) "No se ha encontrado texto." else "Este tipo de archivo no se puede leer con OCR."
                        OcrState.FAILED -> "No se pudo leer el texto."
                        else -> "Aún sin leer."
                    }
                    Text(state, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("estado-ocr"))
                    Row {
                        if (Docs.canOcr(d.mime) && d.ocrState != OcrState.RUNNING) SubtleButton(if (d.ocrState == OcrState.DONE) "Volver a leer" else "Leer texto", { Docs.runOcr(store, d.id) { e -> if (e != null) msg = e } }, Modifier.testTag("leer-texto"), icon = AllThisIcons.Text)
                        if (d.ocr.isNotBlank()) SubtleButton(if (showText) "Ocultar" else "Ver texto", { showText = !showText }, Modifier.testTag("ver-texto"))
                    }
                    if (showText) SelectionContainer { Text(d.ocr, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("texto-ocr")) }
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Más privado", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    Text("En la bóveda se guarda cifrado, solo se abre con Face ID o el código y no sale en el buscador ni en los avisos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    SubtleButton("Mover a la bóveda", {
                        fun move() { val e = Vault.moveDoc(store, d); if (e == null) { Vault.lock(); onBack() } else msg = e }
                        if (vaultOpen) move() else Vault.unlock(store) { e -> if (e == null) move() else msg = e }
                    }, Modifier.testTag("mover-boveda"), icon = AllThisIcons.Vault)
                }
            }
            item { SubtleButton("Borrar de AllThis", { confirm = true }, Modifier.testTag("borrar-documento"), color = AllThisColors.Danger, icon = AllThisIcons.Delete) }
        }
    }
    if (confirm) ConfirmDelete("¿Borrar «${d.title}» de AllThis? Se borra la copia guardada aquí; el original (en Archivos, Fotos…) no se toca.", { confirm = false; store.deleteDoc(d.id); onBack() }, { confirm = false })
}

/** Lo que deja una importación de documentos: el aviso, el documento que abrir y cuándo (para que dos resultados iguales cuenten como dos). */
private data class ImportDone(val msg: String?, val open: String?, val at: Long)
