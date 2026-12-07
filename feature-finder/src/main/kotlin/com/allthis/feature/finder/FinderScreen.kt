package com.allthis.feature.finder

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.formatBytes
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.core.finder.ApkCompare
import com.allthis.core.finder.Confidence
import com.allthis.core.finder.ConnectorState
import com.allthis.core.finder.DownloadRecord
import com.allthis.core.finder.DownloadStatus
import com.allthis.core.finder.FileGroup
import com.allthis.core.finder.FileKind
import com.allthis.core.finder.FinderFilter
import com.allthis.core.finder.FollowLogic
import com.allthis.core.finder.FollowedRepo
import com.allthis.core.finder.FoundFile
import com.allthis.core.finder.HashMatch
import com.allthis.core.finder.ManualLink
import com.allthis.core.finder.MatchMode
import com.allthis.core.finder.SavedSearch
import com.allthis.core.finder.SignerMatch
import com.allthis.core.finder.SortKey
import com.allthis.core.finder.SortOrder
import com.allthis.core.finder.SourceId
import com.allthis.core.finder.TypeMatch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Fechas legibles. Cada fecha lleva siempre su nombre (publicado, subido, añadido…): nunca se mezclan. */
object FinderFormat {
    private val es = Locale.forLanguageTag("es-ES")
    private val dateF = DateTimeFormatter.ofPattern("d MMM yyyy", es)
    private val dateTimeF = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", es)
    private val timeF = DateTimeFormatter.ofPattern("HH:mm", es)
    private fun z(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    fun date(ms: Long): String = dateF.format(z(ms))
    fun dateTime(ms: Long): String = dateTimeF.format(z(ms))
    fun time(ms: Long): String = timeF.format(z(ms))
}

/** File Finder (NODE-FND): buscador federado de archivos publicados y gestor de descargas verificadas. */
@Composable
fun FinderScreen(onBack: () -> Unit, vm: FinderViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) { vm.refreshPermissions(); onPauseOrDispose { } }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refreshPermissions() }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) vm.setDownloadTree(uri) }
    FinderContent(
        state,
        FinderActions(
            onBack = onBack, tab = vm::setTab, query = vm::setQuery, mode = vm::setMode, filter = vm::setFilter, order = vm::setOrder,
            toggleFilters = vm::toggleFilters, search = { vm.search() }, more = { vm.search(more = true) }, cancel = vm::cancelSearch,
            saveSearch = vm::saveSearch, runSaved = vm::runSaved, removeSaved = vm::removeSaved, runHistory = vm::runHistory,
            clearHistory = vm::clearHistory, saveHistory = vm::setSaveHistory, favorite = vm::toggleFavorite, download = vm::download,
            openPage = { url -> openUrl(context, url) }, follow = vm::follow, unfollow = vm::unfollow, followPre = vm::setFollowPrerelease,
            followHours = vm::setFollowHours, notify = vm::setNotify, checkNow = vm::checkNow,
            askNotifications = { if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) },
            addLink = vm::addLink, removeLink = vm::removeLink, checkLink = vm::checkLink,
            cancelDownload = vm::cancelDownload, forgetDownload = vm::forgetDownload, open = { vm.open(it) }, confirmOpen = { vm.open(it, confirmed = true) },
            dismissConfirm = vm::dismissConfirm, openDownloads = { FinderDownloads.openDownloadsApp(context) },
            chooseFolder = { pickFolder.launch(null) }, useDownloads = { vm.setDownloadTree(null) },
            saveToken = vm::saveToken, clearToken = vm::clearToken, consumeMessage = vm::consumeMessage,
        ),
    )
}

private fun openUrl(context: Context, url: String) {
    if (!url.startsWith("https://") && !url.startsWith("http://")) return
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Callbacks (así se puede dibujar con un estado ya calculado en las capturas). */
data class FinderActions(
    val onBack: () -> Unit = {},
    val tab: (FinderTab) -> Unit = {},
    val query: (String) -> Unit = {},
    val mode: (MatchMode) -> Unit = {},
    val filter: (FinderFilter) -> Unit = {},
    val order: (SortOrder) -> Unit = {},
    val toggleFilters: () -> Unit = {},
    val search: () -> Unit = {},
    val more: () -> Unit = {},
    val cancel: () -> Unit = {},
    val saveSearch: () -> Unit = {},
    val runSaved: (SavedSearch) -> Unit = {},
    val removeSaved: (SavedSearch) -> Unit = {},
    val runHistory: (String) -> Unit = {},
    val clearHistory: () -> Unit = {},
    val saveHistory: (Boolean) -> Unit = {},
    val favorite: (FoundFile) -> Unit = {},
    val download: (FoundFile) -> Unit = {},
    val openPage: (String) -> Unit = {},
    val follow: (String) -> Unit = {},
    val unfollow: (FollowedRepo) -> Unit = {},
    val followPre: (FollowedRepo, Boolean) -> Unit = { _, _ -> },
    val followHours: (Int) -> Unit = {},
    val notify: (Boolean) -> Unit = {},
    val checkNow: () -> Unit = {},
    val askNotifications: () -> Unit = {},
    val addLink: (String) -> Boolean = { false },
    val removeLink: (ManualLink) -> Unit = {},
    val checkLink: (ManualLink) -> Unit = {},
    val cancelDownload: (DownloadRecord) -> Unit = {},
    val forgetDownload: (DownloadRecord) -> Unit = {},
    val open: (DownloadRecord) -> Unit = {},
    val confirmOpen: (DownloadRecord) -> Unit = {},
    val dismissConfirm: () -> Unit = {},
    val openDownloads: () -> Unit = {},
    val chooseFolder: () -> Unit = {},
    val useDownloads: () -> Unit = {},
    val saveToken: (String) -> Unit = {},
    val clearToken: () -> Unit = {},
    val consumeMessage: () -> Unit = {},
)

@Composable
fun FinderContent(state: FinderUi, actions: FinderActions) {
    LaunchedEffect(state.message) { if (state.message != null) { kotlinx.coroutines.delay(5000); actions.consumeMessage() } }
    val groups = remember(state.raw, state.query, state.mode, state.filter, state.order) { state.groups }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        ScreenTopBar("File Finder", actions.onBack, icon = AllThisIcons.FileFinder)
        state.message?.let { Pill(it, Modifier.padding(horizontal = 18.dp, vertical = 4.dp), container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, icon = AllThisIcons.Info) }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { ChoiceChips(FinderTab.entries, state.tab, { it.label }, actions.tab, Modifier.fillMaxWidth()) }
            when (state.tab) {
                FinderTab.SEARCH -> searchTab(state, groups, actions)
                FinderTab.SAVED -> savedTab(state, actions)
                FinderTab.LINKS -> linksTab(state, actions)
                FinderTab.FOLLOW -> followTab(state, actions)
                FinderTab.DOWNLOADS -> downloadsTab(state, actions)
                FinderTab.SOURCES -> sourcesTab(state, actions)
            }
        }
    }
    state.confirmOpen?.let { r ->
        AlertDialog(
            onDismissRequest = actions.dismissConfirm,
            title = { Text("¿Abrir de todos modos?") },
            text = { Text(r.verification?.warnings?.joinToString("\n• ", prefix = "• ").orEmpty() + "\n\nSolo ábrelo si confías en el origen.") },
            confirmButton = { TextButton(onClick = { actions.confirmOpen(r) }) { Text("Abrir", color = AllThisColors.Danger) } },
            dismissButton = { TextButton(onClick = actions.dismissConfirm) { Text("Cancelar") } },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Piezas comunes
// ---------------------------------------------------------------------------------------------

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 4.dp))
}

@Composable
private fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
}

/** Chip de selección múltiple con el mismo aspecto que ChoiceChips. */
@Composable
private fun ToggleChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(Radii.pill))
            .background(if (selected) AllThisColors.SageContainer else AllThisColors.Surface)
            .border(1.dp, if (selected) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(Radii.pill))
            .pressable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) { Text(label, style = MaterialTheme.typography.labelLarge, color = if (selected) AllThisColors.SageDeep else AllThisColors.InkSoft) }
}

@Composable
private fun WarnPill(text: String) = Pill(text, container = AllThisColors.YellowContainer, content = AllThisColors.Ink, icon = AllThisIcons.Warning)

@Composable
private fun SafetyCard(title: String, text: String) {
    AllThisCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(AllThisIcons.Vault, null, tint = AllThisColors.SageDark, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                Text(text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
        }
    }
}

private fun confidenceText(c: Confidence) = when (c) {
    Confidence.HIGH -> null
    Confidence.MEDIUM -> "versión probable"
    Confidence.LOW -> "versión dudosa"
    Confidence.NONE -> "versión desconocida"
}

// ---------------------------------------------------------------------------------------------
// Buscar
// ---------------------------------------------------------------------------------------------

private fun LazyListScope.searchTab(state: FinderUi, groups: List<FileGroup>, actions: FinderActions) {
    item {
        AllThisCard(Modifier.fillMaxWidth()) {
            AllThisTextField(state.query, actions.query, "Buscar archivos publicados", placeholder = "Nombre, proyecto u owner/repo", leading = AllThisIcons.Search)
            Spacer(Modifier.height(8.dp))
            ChoiceChips(MatchMode.entries, state.mode, { it.label }, actions.mode)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.searching) PrimaryButton("Cancelar", actions.cancel, Modifier.weight(1f), icon = AllThisIcons.Close)
                else PrimaryButton("Buscar", actions.search, Modifier.weight(1f), icon = AllThisIcons.Search)
                SubtleButton(if (state.showFilters) "Ocultar filtros" else "Filtros", actions.toggleFilters, icon = AllThisIcons.Tune)
            }
            Text(
                "Solo APIs oficiales: la API pública de GitHub y los enlaces que añades tú. Sin token, GitHub permite 60 peticiones por hora.",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
    if (state.showFilters) item { FiltersCard(state, actions) }
    item { RateRow(state) }
    if (state.searching) item { LinearProgressIndicator(Modifier.fillMaxWidth(), color = AllThisColors.Sage, trackColor = AllThisColors.SageContainer) }
    if (state.errors.isNotEmpty()) item {
        AllThisCard(Modifier.fillMaxWidth()) {
            WarnPill(if (state.raw.isEmpty()) "No se ha podido buscar" else "Resultados parciales")
            state.errors.take(5).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp)) }
        }
    }
    if (state.cancelled) item { Hint("Búsqueda cancelada: se muestra lo que llegó hasta entonces.") }
    if (!state.searched && state.raw.isEmpty()) {
        item { Hint("Busca por nombre («player»), por proyecto («owner/repo») o pega una URL de github.com para ver sus publicaciones. Los resultados se agrupan por versión y las variantes de arquitectura van juntas.") }
        return
    }
    if (groups.isEmpty() && !state.searching) { item { Hint(if (state.raw.isEmpty()) "Sin resultados." else "Hay ${state.raw.size} archivos, pero ninguno pasa los filtros o la coincidencia elegida.") }; return }
    item { Hint("${groups.sumOf { it.files.size }} archivos en ${groups.size} grupos · orden: ${state.order.key.label.lowercase()} ${if (state.order.ascending) "ascendente" else "descendente"}") }
    items(groups, key = { it.key }) { g -> GroupCard(g, state, actions) }
    if (state.hasMore && !state.searching) item { SubtleButton("Cargar más", actions.more, Modifier.fillMaxWidth(), icon = AllThisIcons.Refresh) }
    if (state.query.isNotBlank()) item { SubtleButton("Guardar esta búsqueda", actions.saveSearch, icon = AllThisIcons.Star) }
}

@Composable
private fun RateRow(state: FinderUi) {
    val gh = state.connectors.first { it.source == SourceId.GITHUB }
    val (container, content) = when (gh.state) {
        ConnectorState.CONNECTED -> AllThisColors.SageContainer to AllThisColors.SageDeep
        ConnectorState.LIMITED, ConnectorState.ERROR -> AllThisColors.YellowContainer to AllThisColors.Ink
        else -> AllThisColors.SurfaceSubtle to AllThisColors.InkSoft
    }
    val core = state.rate.firstOrNull { it.resource == "core" }
    Pill(
        "GitHub: " + when (gh.state) {
            ConnectorState.LIMITED -> "límite alcanzado · ${gh.detail.lowercase()}"
            ConnectorState.ERROR -> gh.detail
            else -> core?.let { "quedan ${it.remaining} de ${it.limit} peticiones" } ?: if (state.tokenSaved) "con tu token" else "60 peticiones/h sin token"
        },
        container = container, content = content, icon = AllThisIcons.Info,
    )
}

@Composable
private fun FiltersCard(state: FinderUi, actions: FinderActions) {
    val f = state.filter
    AllThisCard(Modifier.fillMaxWidth()) {
        Title("Filtros y orden")
        Spacer(Modifier.height(8.dp))
        Text("Fuente", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            SourceId.entries.filter { it.implemented }.forEach { s ->
                ToggleChip(s.label, s in f.sources) { actions.filter(f.copy(sources = if (s in f.sources) f.sources - s else f.sources + s)) }
            }
        }
        Text("Tipo", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            FileKind.filterable.forEach { k -> ToggleChip(k.label, k in f.kinds) { actions.filter(f.copy(kinds = if (k in f.kinds) f.kinds - k else f.kinds + k)) } }
        }
        Text("Publicado", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
        val ranges = listOf(null to "Cuando sea", 7 to "7 días", 30 to "30 días", 365 to "1 año")
        val current = f.publishedFrom?.let { from -> ranges.firstOrNull { it.first != null && kotlin.math.abs(System.currentTimeMillis() - it.first!! * 86_400_000L - from) < 86_400_000L }?.first }
        ChoiceChips(ranges.map { it.first }, current, { d -> ranges.first { it.first == d }.second }, { d ->
            actions.filter(f.copy(publishedFrom = d?.let { System.currentTimeMillis() - it * 86_400_000L }, publishedTo = null))
        }, Modifier.padding(vertical = 6.dp))
        Text("Con fecha de publicación desconocida no entran si filtras por fecha.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AllThisTextField(f.minVersion.orEmpty(), { actions.filter(f.copy(minVersion = it.ifBlank { null })) }, "Versión desde", Modifier.weight(1f))
            AllThisTextField(f.maxVersion.orEmpty(), { actions.filter(f.copy(maxVersion = it.ifBlank { null })) }, "Versión hasta", Modifier.weight(1f))
        }
        SwitchRow("Incluir prereleases (alpha, beta, rc)", f.includePrerelease, { actions.filter(f.copy(includePrerelease = it)) })
        Text("Ordenar por", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
        ChoiceChips(SortKey.entries, state.order.key, { it.label }, { actions.order(state.order.copy(key = it)) }, Modifier.padding(vertical = 6.dp))
        ChoiceChips(listOf(false, true), state.order.ascending, { if (it) "Ascendente" else "Descendente" }, { actions.order(state.order.copy(ascending = it)) })
        if (f.active) SubtleButton("Quitar filtros", { actions.filter(FinderFilter()) }, icon = AllThisIcons.Close)
    }
}

@Composable
private fun GroupCard(g: FileGroup, state: FinderUi, actions: FinderActions) {
    val head = g.head
    AllThisCard(Modifier.fillMaxWidth()) {
        Text(head.project ?: head.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
            Pill(g.tag ?: if (g.version.known) g.version.normalized else "Sin versión", container = AllThisColors.SageContainer, content = AllThisColors.SageDeep)
            confidenceText(g.version.confidence)?.let { Pill(it, container = AllThisColors.YellowContainer, content = AllThisColors.Ink) }
            if (head.prerelease || g.version.isPrerelease) Pill("Prerelease", container = AllThisColors.LavenderContainer, content = AllThisColors.Ink)
            if (g.files.size > 1) Pill("${g.files.size} variantes", container = AllThisColors.BlueContainer, content = AllThisColors.Ink)
            head.license?.let { Pill("Licencia $it") }
        }
        Text(
            head.publishedAt?.let { "Publicado el ${FinderFormat.date(it)}" } ?: "Fecha de publicación desconocida",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp),
        )
        g.files.forEach { f -> FileRow(f, f.downloadUrl in state.data.favorites.map { it.downloadUrl }, actions) }
        Row {
            head.pageUrl?.let { url -> SubtleButton(if (head.source == SourceId.GITHUB) "Ver en GitHub" else "Página original", { actions.openPage(url) }, icon = AllThisIcons.OpenExternal) }
            val project = head.project
            if (head.source == SourceId.GITHUB && project != null && state.data.follows.none { it.fullName.equals(project, true) }) {
                SubtleButton("Avisarme de nuevas", { actions.follow(project) }, icon = AllThisIcons.Bell)
            }
        }
    }
}

@Composable
private fun FileRow(f: FoundFile, favorite: Boolean, actions: FinderActions) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Text(f.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            listOfNotNull(
                f.kind.label, f.sizeBytes?.let(::formatBytes) ?: "tamaño desconocido", f.arch,
                f.uploadedAt?.let { "subido el ${FinderFormat.date(it)}" }, f.downloads?.let { "$it descargas" }, f.author?.let { "por $it" },
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted,
        )
        if (f.origins.size > 1) Text("También en: " + f.origins.drop(1).joinToString { it.source.label + (it.project?.let { p -> " ($p)" } ?: "") }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        if (f.checksums.isNotEmpty()) Text("SHA-256 publicado: se comprobará al descargar", style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep)
        Row(verticalAlignment = Alignment.CenterVertically) {
            SubtleButton("Descargar", { actions.download(f) }, icon = AllThisIcons.Download)
            SubtleButton(if (favorite) "Quitar favorito" else "Favorito", { actions.favorite(f) }, icon = if (favorite) AllThisIcons.StarFilled else AllThisIcons.Star)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Guardado: favoritos, búsquedas guardadas e historial
// ---------------------------------------------------------------------------------------------

private fun LazyListScope.savedTab(state: FinderUi, actions: FinderActions) {
    val d = state.data
    item { Title("Favoritos") }
    if (d.favorites.isEmpty()) item { Hint("Marca archivos con «Favorito» para tenerlos a mano.") }
    items(d.favorites, key = { "fav" + it.downloadUrl }) { f ->
        AllThisCard(Modifier.fillMaxWidth()) {
            Text(f.project ?: f.source.label, style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
            FileRow(f, true, actions)
        }
    }
    item { Title("Búsquedas guardadas") }
    if (d.saved.isEmpty()) item { Hint("En «Buscar», usa «Guardar esta búsqueda» para repetirla con sus filtros.") }
    items(d.saved, key = { "s" + it.query }) { s ->
        AllThisCard(Modifier.fillMaxWidth(), onClick = { actions.runSaved(s) }) {
            Text(s.name, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
            Text("${s.mode.label} · ${s.order.key.label}" + if (s.filter.active) " · con filtros" else "", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            SubtleButton("Quitar", { actions.removeSaved(s) }, icon = AllThisIcons.Close)
        }
    }
    item {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Title("Historial") }
            if (d.history.isNotEmpty()) SubtleButton("Borrar historial", actions.clearHistory, icon = AllThisIcons.Delete)
        }
    }
    item { SwitchRow("Guardar el historial de búsquedas", d.settings.saveHistory, actions.saveHistory, subtitle = "Solo en este móvil") }
    items(d.history.take(20), key = { "h" + it.query + it.at }) { h ->
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.md)).pressable { actions.runHistory(h.query) }.padding(vertical = 8.dp, horizontal = 4.dp)) {
            Icon(AllThisIcons.History, null, tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(h.query, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${h.results} · ${FinderFormat.date(h.at)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Enlaces manuales
// ---------------------------------------------------------------------------------------------

private fun LazyListScope.linksTab(state: FinderUi, actions: FinderActions) {
    item {
        var text by rememberSaveable { mutableStateOf("") }
        AllThisCard(Modifier.fillMaxWidth()) {
            Title("Añadir un enlace")
            Spacer(Modifier.height(6.dp))
            AllThisTextField(text, { text = it }, "Enlace http o https", placeholder = "https://…", leading = AllThisIcons.Link)
            Spacer(Modifier.height(8.dp))
            PrimaryButton("Guardar enlace", { if (actions.addLink(text)) text = "" }, Modifier.fillMaxWidth(), enabled = text.isNotBlank())
            Text(
                "También puedes compartir un enlace desde el navegador u otra app con «Enlace a File Finder». No se guardan enlaces con usuario, contraseña o claves de acceso. Nada se descarga hasta que lo pidas.",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
    if (state.data.links.isEmpty()) { item { Hint("Aún no hay enlaces guardados.") }; return }
    items(state.data.links, key = { "l" + it.url }) { l ->
        AllThisCard(Modifier.fillMaxWidth()) {
            Text(l.title ?: l.fileName, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(l.url, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                "${l.origin.label} · añadido a AllThis el ${FinderFormat.date(l.addedAt)} · fecha de publicación desconocida",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
            )
            when {
                l.checkError != null -> Text("Comprobación: ${l.checkError}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger)
                l.checkedAt != null -> Text(
                    "Según el servidor: " + listOfNotNull(l.sizeBytes?.let(::formatBytes) ?: "tamaño no indicado", l.contentType, l.serverName).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                )
            }
            FlowRow {
                SubtleButton("Descargar", { actions.download(l.toFound()) }, icon = AllThisIcons.Download)
                SubtleButton("Comprobar tamaño", { actions.checkLink(l) }, icon = AllThisIcons.Info)
                SubtleButton("Quitar", { actions.removeLink(l) }, icon = AllThisIcons.Close)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Seguimiento
// ---------------------------------------------------------------------------------------------

private fun LazyListScope.followTab(state: FinderUi, actions: FinderActions) {
    val s = state.data.settings
    if (!state.notificationsAllowed) item {
        AllThisCard(Modifier.fillMaxWidth()) {
            WarnPill("Notificaciones desactivadas")
            Text("Sin permiso de notificaciones no llegan los avisos de versiones nuevas.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(vertical = 6.dp))
            if (Build.VERSION.SDK_INT >= 33) PrimaryButton("Permitir notificaciones", actions.askNotifications, Modifier.fillMaxWidth())
        }
    }
    item {
        var text by rememberSaveable { mutableStateOf("") }
        AllThisCard(Modifier.fillMaxWidth()) {
            Title("Avisarme de versiones nuevas")
            Spacer(Modifier.height(6.dp))
            AllThisTextField(text, { text = it }, "Repositorio de GitHub", placeholder = "owner/repo o URL de github.com", leading = AllThisIcons.Bell)
            Spacer(Modifier.height(8.dp))
            PrimaryButton("Seguir", { actions.follow(text); text = "" }, Modifier.fillMaxWidth(), enabled = text.isNotBlank())
            Spacer(Modifier.height(10.dp))
            Text("Comprobar cada", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
            ChoiceChips(FollowLogic.choices, s.followHours, { if (it >= 168) "7 días" else "$it h" }, actions.followHours, Modifier.padding(vertical = 6.dp))
            SwitchRow("Avisar con una notificación", s.notify, actions.notify)
            Text(
                "Android decide el momento exacto (con conexión y sin gastar batería), así que el aviso puede llegar horas después. Nunca se avisa dos veces de la misma versión.",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted,
            )
            if (state.data.follows.isNotEmpty()) SubtleButton("Comprobar ahora", actions.checkNow, icon = AllThisIcons.Refresh)
        }
    }
    if (state.data.follows.isEmpty()) { item { Hint("No sigues ningún repositorio.") }; return }
    items(state.data.follows, key = { "f" + it.fullName }) { f ->
        AllThisCard(Modifier.fillMaxWidth()) {
            Text(f.fullName, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
            Text(
                listOfNotNull(
                    f.lastSeenTag?.let { "Última vista: $it" + (f.lastSeenPublishedAt?.let { t -> " (publicada el ${FinderFormat.date(t)})" } ?: "") } ?: "Pendiente de la primera comprobación",
                    f.lastCheckAt?.let { "comprobado el ${FinderFormat.dateTime(it)}" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
            )
            f.lastError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger) }
            SwitchRow("Incluir prereleases", f.includePrerelease, { actions.followPre(f, it) })
            SubtleButton("Dejar de seguir", { actions.unfollow(f) }, icon = AllThisIcons.Close)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Descargas
// ---------------------------------------------------------------------------------------------

private fun LazyListScope.downloadsTab(state: FinderUi, actions: FinderActions) {
    item {
        SafetyCard(
            "Nada se abre, instala ni descomprime solo",
            "Las descargas las hace Android (cola, progreso, pausa sin conexión y reintentos). Al terminar, AllThis comprueba el tipo real por sus primeros bytes, " +
                "calcula el SHA-256 y lo compara con el publicado si existe; en los APK enseña paquete, versión y firma. Tú decides si lo abres.",
        )
    }
    item {
        AllThisCard(Modifier.fillMaxWidth()) {
            Title("Dónde se guardan")
            Text(
                state.data.settings.downloadTree?.let { "En la carpeta que elegiste (se copia al terminar y verificar)." }
                    ?: if (Build.VERSION.SDK_INT >= 29) "En Descargas/AllThis." else "En la carpeta de AllThis (Android 8–9 no permite Descargas sin permiso de almacenamiento).",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(vertical = 4.dp),
            )
            Row {
                SubtleButton("Elegir carpeta", actions.chooseFolder, icon = AllThisIcons.FolderOpen)
                if (state.data.settings.downloadTree != null) SubtleButton("Usar Descargas", actions.useDownloads)
                else SubtleButton("Abrir Descargas", actions.openDownloads, icon = AllThisIcons.OpenExternal)
            }
        }
    }
    if (state.data.downloads.isEmpty()) { item { Hint("Aún no has descargado nada desde File Finder.") }; return }
    items(state.data.downloads, key = { "d" + it.systemId }) { r -> DownloadCard(r, state.progress[r.systemId], actions) }
}

@Composable
private fun DownloadCard(r: DownloadRecord, p: FinderDownloads.Progress?, actions: FinderActions) {
    val status = p?.status?.takeIf { r.verification == null && r.status !in setOf(DownloadStatus.CANCELLED, DownloadStatus.VERIFIED) } ?: r.status
    AllThisCard(Modifier.fillMaxWidth()) {
        Text(r.fileName, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            listOfNotNull(status.label, r.project, r.tag, r.expectedSize?.let(::formatBytes), "pedido el ${FinderFormat.dateTime(r.startedAt)}").joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted,
        )
        if (p != null && status in setOf(DownloadStatus.QUEUED, DownloadStatus.RUNNING, DownloadStatus.PAUSED)) {
            Spacer(Modifier.height(6.dp))
            if (p.total > 0) LinearProgressIndicator(progress = { (p.done.toFloat() / p.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = AllThisColors.Sage, trackColor = AllThisColors.SageContainer, drawStopIndicator = {})
            else LinearProgressIndicator(Modifier.fillMaxWidth(), color = AllThisColors.Sage, trackColor = AllThisColors.SageContainer)
            Text(listOfNotNull(if (p.total > 0) "${formatBytes(p.done)} de ${formatBytes(p.total)}" else null, p.reason).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        }
        (r.error ?: p?.reason?.takeIf { status == DownloadStatus.FAILED })?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger) }
        r.verification?.let { v ->
            Spacer(Modifier.height(6.dp))
            val typeOk = v.typeMatch != TypeMatch.MISMATCH
            Text("Tipo real: ${v.magic.label} · ${v.typeMatch.label}", style = MaterialTheme.typography.bodySmall, color = if (typeOk) AllThisColors.InkSoft else AllThisColors.Danger)
            Text(v.hashMatch.label, style = MaterialTheme.typography.bodySmall, color = when (v.hashMatch) { HashMatch.MATCH -> AllThisColors.SageDeep; HashMatch.MISMATCH -> AllThisColors.Danger; else -> AllThisColors.InkSoft })
            v.sha256?.let { Text("SHA-256: $it", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, maxLines = 2) }
            v.apk?.let { a ->
                Text("APK: ${a.archive.packageName} · versión ${a.archive.versionName ?: "?"} (${a.archive.versionCode ?: "?"})", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                a.archive.certSha256.firstOrNull()?.let { Text("Certificado: ${ApkCompare.shortFingerprint(it)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) }
                Text("${a.signer.label} · ${a.versionText}", style = MaterialTheme.typography.bodySmall, color = if (a.signer == SignerMatch.DIFFERENT) AllThisColors.Danger else AllThisColors.InkSoft)
            }
            v.warnings.forEach { Text("⚠ $it", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger) }
        }
        FlowRow {
            if (status in setOf(DownloadStatus.QUEUED, DownloadStatus.RUNNING, DownloadStatus.PAUSED)) SubtleButton("Cancelar", { actions.cancelDownload(r) }, icon = AllThisIcons.Close)
            if (status == DownloadStatus.VERIFIED || status == DownloadStatus.DONE) {
                SubtleButton(if (r.kind == FileKind.APK) "Ver en Descargas" else "Abrir con…", { actions.open(r) }, icon = AllThisIcons.OpenExternal)
            }
            if (status !in setOf(DownloadStatus.QUEUED, DownloadStatus.RUNNING, DownloadStatus.PAUSED)) SubtleButton("Quitar de la lista", { actions.forgetDownload(r) })
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Fuentes
// ---------------------------------------------------------------------------------------------

private fun LazyListScope.sourcesTab(state: FinderUi, actions: FinderActions) {
    item {
        SafetyCard(
            "Solo fuentes oficiales y públicas",
            "File Finder usa APIs oficiales y nunca hace scraping. No busca ni guarda credenciales, material ilícito ni archivos privados: solo lo que los autores publican.",
        )
    }
    items(state.connectors, key = { "c" + it.source.name }) { c ->
        AllThisCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.source.label, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                val (bg, fg) = when (c.state) {
                    ConnectorState.CONNECTED, ConnectorState.LOCAL -> AllThisColors.SageContainer to AllThisColors.SageDeep
                    ConnectorState.LIMITED, ConnectorState.ERROR -> AllThisColors.YellowContainer to AllThisColors.Ink
                    ConnectorState.UNAVAILABLE -> AllThisColors.SurfaceSubtle to AllThisColors.InkSoft
                }
                Pill(if (c.state == ConnectorState.UNAVAILABLE) "No disponible" else c.state.label, container = bg, content = fg)
            }
            if (c.state == ConnectorState.UNAVAILABLE) Text(ConnectorState.UNAVAILABLE.label, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
            Text(c.detail, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
            if (c.source == SourceId.GITHUB) TokenBox(state.tokenSaved, actions)
        }
    }
}

@Composable
private fun TokenBox(saved: Boolean, actions: FinderActions) {
    var token by remember { mutableStateOf("") }
    Spacer(Modifier.height(8.dp))
    Text(
        "Token personal (opcional): sube el límite a 5 000 peticiones/h. Basta un token «fine-grained» sin permisos (solo lectura pública). " +
            "Se guarda cifrado con la clave del móvil, nunca sale en registros ni en las copias de seguridad.",
        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted,
    )
    Spacer(Modifier.height(6.dp))
    if (saved) {
        Pill("Token guardado (cifrado)", container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, icon = AllThisIcons.Lock)
        SubtleButton("Borrar token", actions.clearToken, icon = AllThisIcons.Delete)
    } else {
        AllThisTextField(token, { token = it }, "Token de GitHub", password = true, leading = AllThisIcons.Key)
        SubtleButton("Guardar cifrado", { actions.saveToken(token); token = "" }, icon = AllThisIcons.Lock)
    }
}
