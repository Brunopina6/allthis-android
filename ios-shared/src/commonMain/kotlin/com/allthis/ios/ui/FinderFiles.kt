package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Badge
import com.allthis.ios.data.FinderFileFavs
import com.allthis.ios.data.FinderFileGroup
import com.allthis.ios.data.FinderGrouping
import com.allthis.ios.data.FinderFileSearch
import com.allthis.ios.data.FinderFilter
import com.allthis.ios.data.FinderMatch
import com.allthis.ios.data.FinderSavedSearch
import com.allthis.ios.data.FinderSortKey
import com.allthis.ios.data.FinderSorter
import com.allthis.ios.data.FoundFile
import com.allthis.ios.data.GitHub
import com.allthis.ios.data.Store
import com.allthis.ios.data.Tone
import com.allthis.ios.data.removeFinderSaved
import com.allthis.ios.data.saveFinderSearch
import com.allthis.ios.data.toggleFinderFileFav
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Estado de «Buscar archivos» de File Finder (sobrevive a abrir un proyecto y volver). Todo se toca en el hilo principal. */
class FileSearchState {
    var query by mutableStateOf("")
    var mode by mutableStateOf(FinderMatch.ALL_WORDS)
    var filter by mutableStateOf(FinderFilter())
    var sort by mutableStateOf(FinderSortKey.RELEVANCE)
    var ascending by mutableStateOf(false)
    var showFilters by mutableStateOf(false)
    var raw by mutableStateOf<List<FoundFile>>(emptyList())
    var page by mutableStateOf(1)
    var hasMore by mutableStateOf(false)
    var searching by mutableStateOf(false)
    var searched by mutableStateOf(false)
    var cancelled by mutableStateOf(false)
    var errors by mutableStateOf<List<String>>(emptyList())
    var msg by mutableStateOf<String?>(null)
    internal var stop = false
    private var job: Job? = null

    /** Busca (o pide la página siguiente con [more]); lo que va llegando se enseña ya. «Cancelar» deja lo que llegó. */
    fun run(store: Store, scope: CoroutineScope, more: Boolean = false) {
        val q = query.trim()
        if (q.isBlank()) return
        job?.cancel()
        val nextPage = if (more) page + 1 else 1
        val base = if (more) raw else emptyList()
        stop = false; searching = true; cancelled = false; searched = true; page = nextPage; msg = null
        if (!more) { raw = emptyList(); errors = emptyList() }
        job = scope.launch {
            val r = FinderFileSearch.search(q, nextPage, cancelled = { stop }) { raw = base + it }
            raw = base + r.files; hasMore = r.hasMore; errors = errors + r.errors; cancelled = r.cancelled; searching = false
            if (!more) store.addFinderSearch(q)
        }
    }

    fun cancel() { stop = true }

    fun load(s: FinderSavedSearch) { query = s.query; mode = s.match; filter = s.filter; sort = s.sortKey; ascending = s.ascending }
}

/** «Buscar archivos»: dentro de las publicaciones, con modo de coincidencia, filtros, orden, páginas y búsquedas guardadas. */
internal fun LazyListScope.fileSearchItems(s: FileSearchState, data: AppData, store: Store, scope: CoroutineScope, onOpenRepo: (String) -> Unit) {
    item {
        AllThisTextField(s.query, { s.query = it }, "Archivo, proyecto o enlace de GitHub", Modifier.fillMaxWidth().testTag("buscar-archivos"), leading = AllThisIcons.Search)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (s.searching) PrimaryButton("Cancelar", { s.cancel() }, Modifier.weight(1f).testTag("cancelar-archivos"), icon = AllThisIcons.Close)
            else PrimaryButton("Buscar", { s.run(store, scope) }, Modifier.weight(1f).testTag("buscar-archivos-boton"), enabled = s.query.isNotBlank(), icon = AllThisIcons.Search)
            SubtleButton(if (s.showFilters) "Ocultar filtros" else "Filtros", { s.showFilters = !s.showFilters }, Modifier.testTag("filtros-archivos"))
        }
        Text("Coincidencia", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
        ChoiceChips(FinderMatch.entries.toList(), s.mode, { it.label }, { s.mode = it }, Modifier.testTag("modo-coincidencia"))
    }
    if (s.showFilters) item { FileFilters(s) }
    if (data.finderSaved.isNotEmpty()) {
        item { Text("Búsquedas guardadas", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink) }
        items(data.finderSaved, key = { "saved-" + it.query }) { saved ->
            AllThisCard(Modifier.fillMaxWidth().testTag("busqueda-guardada")) {
                Text(saved.name, color = AllThisColors.Ink, style = MaterialTheme.typography.titleSmall)
                Text(listOfNotNull(saved.match.label, saved.sortKey.label, if (saved.filter.active) "con filtros" else null).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                Row {
                    SubtleButton("Buscar", { s.load(saved); s.run(store, scope) }, Modifier.testTag("repetir-${saved.query}"), icon = AllThisIcons.Search)
                    SubtleButton("Quitar", { store.removeFinderSaved(saved.query) }, Modifier.testTag("quitar-guardada-${saved.query}"))
                }
            }
        }
    }
    if (!s.searched) {
        item { Text("Busca por nombre («player»), por proyecto («usuario/repo») o pega un enlace de github.com para ver sus archivos. Solo la API pública de GitHub: sin cuenta permite 10 búsquedas por minuto.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
        return
    }
    if (s.errors.isNotEmpty()) item {
        AllThisCard(Modifier.fillMaxWidth().testTag("errores-archivos")) {
            Text(if (s.raw.isEmpty()) "No se ha podido buscar" else "Resultados parciales", color = AllThisColors.Danger, style = MaterialTheme.typography.titleSmall)
            s.errors.take(4).forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
        }
    }
    if (s.cancelled) item { Text("Búsqueda cancelada: se muestra lo que llegó hasta entonces.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("busqueda-cancelada")) }
    if (s.searching) item { Text("Buscando en GitHub… (${s.raw.size} archivos hasta ahora)", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
    val shown = FinderSorter.apply(s.query, s.mode, s.filter, s.sort, s.ascending, s.raw)
    if (shown.isEmpty() && !s.searching) item {
        Text(if (s.raw.isEmpty()) "Sin resultados." else "Hay ${s.raw.size} archivos, pero ninguno pasa los filtros o la coincidencia elegida.",
            color = AllThisColors.Ink, modifier = Modifier.testTag("sin-archivos"))
    }
    if (shown.isNotEmpty()) item { Text("${shown.size} archivos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.testTag("total-archivos")) }
    // Variantes de arquitectura juntas en una tarjeta, como Android.
    items(FinderGrouping.group(shown.map { it.file }), key = { "group-" + it.key + it.head.url }) { g -> FileCard(g, data, store, scope, s, onOpenRepo) }
    s.msg?.let { m -> item { Text(m, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("mensaje-archivos")) } }
    if (s.hasMore && !s.searching) item { SubtleButton("Cargar más", { s.run(store, scope, more = true) }, Modifier.fillMaxWidth().testTag("cargar-mas"), icon = AllThisIcons.Refresh) }
    if (s.query.isNotBlank() && !s.searching) item {
        SubtleButton("Guardar esta búsqueda", { store.saveFinderSearch(s.query, s.mode, s.filter, s.sort, s.ascending); s.msg = "Búsqueda guardada con su modo, filtros y orden." },
            Modifier.testTag("guardar-busqueda"), icon = AllThisIcons.Star)
    }
}

@androidx.compose.runtime.Composable
private fun FileFilters(s: FileSearchState) {
    val f = s.filter
    AllThisCard(Modifier.fillMaxWidth().testTag("panel-filtros")) {
        Text("Tipo", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
        val kinds = listOf("iPhone", "Android", "Windows", "Mac", "Linux", "Comprimido", "Firma", "Otro")
        ChoiceChips(listOf("Todos") + kinds, "", { k -> if (k == "Todos") (if (f.kinds.isEmpty()) "✓ Todos" else "Todos") else if (k in f.kinds) "✓ $k" else k }, { k ->
            s.filter = if (k == "Todos") f.copy(kinds = emptyList()) else f.copy(kinds = if (k in f.kinds) f.kinds - k else f.kinds + k)
        }, Modifier.testTag("filtro-tipo"))
        Text("Publicado", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
        val ranges = listOf(0 to "Cuando sea", 7 to "7 días", 30 to "30 días", 365 to "1 año")
        val current = ranges.firstOrNull { (d, _) -> if (d == 0) f.from.isBlank() else f.from == FinderFilter.withinDays(d) }?.first ?: -1
        ChoiceChips(ranges.map { it.first }, current, { d -> ranges.first { it.first == d }.second }, { d ->
            s.filter = f.copy(from = if (d == 0) "" else FinderFilter.withinDays(d), to = "")
        }, Modifier.testTag("filtro-fecha"))
        Text("Con fecha de publicación desconocida no entran si filtras por fecha.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AllThisTextField(f.minVersion, { s.filter = s.filter.copy(minVersion = it.trim()) }, "Versión desde", Modifier.weight(1f).testTag("version-desde"))
            AllThisTextField(f.maxVersion, { s.filter = s.filter.copy(maxVersion = it.trim()) }, "Versión hasta", Modifier.weight(1f).testTag("version-hasta"))
        }
        SwitchRow("Incluir prereleases (alpha, beta, rc)", f.includePrerelease, { s.filter = s.filter.copy(includePrerelease = it) }, Modifier.testTag("incluir-prereleases"))
        Text("Ordenar por", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
        ChoiceChips(FinderSortKey.entries.toList(), s.sort, { it.label }, { s.sort = it }, Modifier.testTag("orden-archivos"))
        ChoiceChips(listOf(false, true), s.ascending, { if (it) "Ascendente" else "Descendente" }, { s.ascending = it }, Modifier.testTag("sentido-orden"))
        if (f.active) SubtleButton("Quitar filtros", { s.filter = FinderFilter() }, Modifier.testTag("quitar-filtros"), icon = AllThisIcons.Close)
    }
}

@androidx.compose.runtime.Composable
private fun FileCard(g: FinderFileGroup, data: AppData, store: Store, scope: CoroutineScope, s: FileSearchState, onOpenRepo: (String) -> Unit) {
    val h = g.head
    AllThisCard(Modifier.fillMaxWidth().testTag("archivo")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(h.name, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
            if (h.prerelease || h.version.isPrerelease) BadgePill(Badge("Prerelease", Tone.WARN))
        }
        Text(listOfNotNull(h.project, h.tag.ifBlank { null }, if (g.files.size == 1) (if (h.size > 0) GitHub.size(h.size) else "tamaño desconocido") else null, h.kind).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        Text(if (h.published.isNotBlank()) "Publicado el ${com.allthis.ios.data.Format.date(h.published)}" else "Fecha de publicación desconocida",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        if (g.files.size > 1) Text("${g.files.size} variantes" + (if (g.archs.isNotEmpty()) ": " + g.archs.joinToString(", ") else ""),
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("variantes"))
        SubtleButton("Proyecto", { onOpenRepo(h.project) }, Modifier.testTag("abrir-proyecto-${h.name}"))
        g.files.forEach { f -> FileActions(f, g.files.size > 1, data, store, scope, s) }
    }
}

@androidx.compose.runtime.Composable
private fun FileActions(f: FoundFile, showName: Boolean, data: AppData, store: Store, scope: CoroutineScope, s: FileSearchState) {
    if (showName) Text("${f.name} · " + (if (f.size > 0) GitHub.size(f.size) else "tamaño desconocido"), style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink)
    if (f.digest.startsWith("sha256:")) Text("SHA-256 publicado: se comprobará al descargar", style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep)
    run {
        Row {
            SubtleButton("Descargar", { scope.launch { s.msg = startDownload(store, f.project, f.release(), f.asset()) } }, Modifier.testTag("descargar-archivo-${f.name}"), icon = AllThisIcons.Download)
            val fav = FinderFileFavs.isFav(data.finderFileFavs, f.url)
            SubtleButton(if (fav) "Quitar favorito" else "Favorito", { store.toggleFinderFileFav(f.project, f.tag, f.asset()) },
                Modifier.testTag("fav-encontrado-${f.name}"), icon = if (fav) AllThisIcons.StarFilled else AllThisIcons.Star)
        }
    }
}
