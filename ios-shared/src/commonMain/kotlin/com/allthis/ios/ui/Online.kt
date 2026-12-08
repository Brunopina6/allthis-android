package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Badge
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Channel
import com.allthis.ios.data.GitHub
import com.allthis.ios.data.Links
import com.allthis.ios.data.M3u
import com.allthis.ios.data.Net
import com.allthis.ios.data.Playlist
import com.allthis.ios.data.Secrets
import com.allthis.ios.data.Store
import com.allthis.ios.data.StreamCheck
import com.allthis.ios.data.Tone
import com.allthis.ios.data.fetch
import kotlinx.coroutines.launch

// ───────────────────────────── File Finder ─────────────────────────────

@Composable
fun FinderScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var q by remember { mutableStateOf("") }
    var repos by remember { mutableStateOf<List<GitHub.Repo>?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<String?>(null) }
    fun search(text: String) {
        val t = text.trim()
        if (t.isBlank()) return
        GitHub.repoFromLink(t)?.let { open = it; return }
        store.addFinderSearch(t)
        status = "Buscando en GitHub…"; repos = null
        Net.get(GitHub.searchUrl(t)) { body ->
            val r = body?.let(GitHub::repos)
            repos = r
            status = when { r == null -> "GitHub no responde o se ha llegado al límite de búsquedas (10 por minuto sin cuenta). Espera un poco."; r.isEmpty() -> "Sin resultados."; else -> null }
        }
    }
    open?.let { repo -> RepoScreen(repo, repo in data.finderFavs, { store.toggleFinderFav(repo) }, { open = null }, store); return }
    val pending = com.allthis.ios.data.FinderUpdates.pending(data).toMap()
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("File Finder", onBack, icon = nodeStyle("tools.finder").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisTextField(q, { q = it }, "Programa, proyecto o enlace de GitHub", Modifier.fillMaxWidth().testTag("buscar-github"), leading = AllThisIcons.Search)
                Spacer(Modifier.height(8.dp))
                PrimaryButton("Buscar", { search(q) }, Modifier.fillMaxWidth().testTag("buscar"), enabled = q.isNotBlank())
            }
            if (data.finderFavs.isNotEmpty()) {
                item { Text("Favoritos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink) }
                items(data.finderFavs, key = { "fav-$it" }) { r ->
                    AllThisCard(Modifier.fillMaxWidth(), onClick = { open = r }) {
                        Text(r, color = AllThisColors.Ink)
                        pending[r]?.let { NewVersionBadge(it) }
                    }
                }
            }
            downloadItems(data, store) { com.allthis.ios.data.DownloadQueue.toTrash(store, it) }
            item { FinderSettings(data, store) }
            if (repos == null && status == null && data.finderHistory.isNotEmpty()) item {
                Text("Últimas búsquedas", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                ChoiceChips(data.finderHistory, "", { it }, { q = it; search(it) })
            }
            status?.let { item { AllThisCard(Modifier.fillMaxWidth().testTag("estado-github")) { Text(it, color = AllThisColors.Ink) } } }
            items(repos.orEmpty(), key = { it.fullName }) { r ->
                AllThisCard(Modifier.fillMaxWidth().testTag("repo"), onClick = { open = r.fullName }) {
                    Text(r.fullName, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                    if (r.description.isNotBlank()) Text(r.description, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull("★ ${r.stars}", r.language.ifBlank { null }, "actualizado ${r.updated}", if (r.archived) "archivado" else null).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                }
            }
            if (repos == null && status == null && data.finderFavs.isEmpty() && data.finderHistory.isEmpty()) item {
                EmptyState(AllThisIcons.Search, "Busca en GitHub", "Encuentra programas y sus versiones publicadas. También puedes pegar un enlace de GitHub.")
            }
        }
    }
}

@Composable
private fun RepoScreen(repo: String, fav: Boolean, onFav: () -> Unit, onBack: () -> Unit, store: Store) {
    var releases by remember { mutableStateOf<List<GitHub.Release>?>(null) }
    var status by remember { mutableStateOf<String?>("Cargando versiones…") }
    var kind by remember { mutableStateOf("Todos") }
    var dlMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    androidx.compose.runtime.LaunchedEffect(repo) {
        val r = Net.fetch(GitHub.releasesUrl(repo))?.let(GitHub::releases)
        releases = r
        status = when { r == null -> "No se pudieron cargar las versiones (límite de GitHub o sin conexión)."; r.isEmpty() -> "Este proyecto no publica versiones descargables."; else -> null }
        // Abrir un favorito marca su última versión como vista (deja de salir como «nueva»).
        if (r != null && repo in store.data.value.finderFavs) com.allthis.ios.data.FinderUpdates.latestTag(r)?.let { com.allthis.ios.data.FinderUpdates.markSeen(store, repo, it) }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(repo.substringAfter('/'), onBack) {
            IconButton(onFav) { Icon(if (fav) AllThisIcons.Check else AllThisIcons.Add, if (fav) "Quitar de favoritos" else "Añadir a favoritos", tint = AllThisColors.SageDark) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SubtleButton("Abrir en GitHub", { Links.open("https://github.com/$repo") }) }
            dlMsg?.let { item { AllThisCard(Modifier.fillMaxWidth()) { Text(it, color = AllThisColors.Ink, modifier = Modifier.testTag("mensaje-descargar")) } } }
            items(com.allthis.ios.data.DownloadQueue.jobs.filter { it.repo == repo }, key = { "job-" + it.id }) { JobCard(it) }
            status?.let { item { AllThisCard(Modifier.fillMaxWidth().testTag("estado-versiones")) { Text(it, color = AllThisColors.Ink) } } }
            val kinds = listOf("Todos") + releases.orEmpty().flatMap { r -> r.assets.map { it.kind } }.distinct().sorted()
            if (kinds.size > 2) item { ChoiceChips(kinds, kind, { it }, { kind = it }) }
            items(releases.orEmpty(), key = { it.tag }) { r ->
                AllThisCard(Modifier.fillMaxWidth().testTag("version")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(r.name, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                        if (r.prerelease) BadgePill(Badge("Prueba", Tone.WARN))
                    }
                    Text(r.date, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    val assets = r.assets.filter { kind == "Todos" || it.kind == kind }
                    if (assets.isEmpty()) Text("Sin archivos para este filtro.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    assets.forEach { a ->
                        SubtleButton("${a.name} · ${GitHub.size(a.size)} · ${a.kind}", { Links.open(a.url) }, color = ThemeState.current.accent)
                        SubtleButton("Descargar", { scope.launch { dlMsg = startDownload(store, repo, r, a) } }, Modifier.testTag("descargar-${a.name}"), icon = AllThisIcons.Download)
                    }
                }
            }
        }
    }
}

// ───────────────────────────── IPTV ─────────────────────────────

@Composable
fun IptvScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var openId by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<M3u.Parsed?>(null) }
    var name by remember { mutableStateOf("") }
    var paste by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Playlist?>(null) }
    var reading by remember { mutableStateOf(false) }
    var ocrNote by remember { mutableStateOf<String?>(null) }
    data.playlists.firstOrNull { it.id == openId }?.let { p -> PlaylistScreen(p, store, { openId = null }); return }
    fun load(text: String?) {
        if (text == null) return
        val p = M3u.parse(text)
        if (p.channels.isEmpty()) msg = "No hay canales en ese texto. Debe ser una lista M3U o enlaces http(s)."
        else { preview = p; msg = null }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("IPTV Analyzer", onBack, icon = nodeStyle("tools.iptv").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val pv = preview
            if (pv != null) {
                item {
                    AllThisCard(Modifier.fillMaxWidth().testTag("vista-previa")) {
                        Text("Vista previa: ${pv.channels.size} canales" + if (pv.skipped > 0) " (${pv.skipped} líneas no válidas ignoradas)" else "", color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
                        pv.channels.take(8).forEach { Text("• ${it.name} — ${Secrets.mask(it.url)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        Spacer(Modifier.height(8.dp))
                        AllThisTextField(name, { name = it }, "Nombre de la lista", Modifier.fillMaxWidth().testTag("nombre-lista"))
                        Spacer(Modifier.height(8.dp))
                        PrimaryButton("Guardar lista", { store.addPlaylist(name, pv.channels); preview = null; paste = ""; name = ""; ocrNote = null }, Modifier.fillMaxWidth().testTag("guardar-lista"))
                        SubtleButton("Descartar", { preview = null })
                    }
                }
            } else {
                item {
                    AllThisCard(Modifier.fillMaxWidth()) {
                        Text("Importar una lista", color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
                        Text("Solo listas que tengas derecho a usar. Los usuarios y contraseñas de los enlaces se ocultan en pantalla y se quitan al exportar.",
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        Spacer(Modifier.height(8.dp))
                        PrimaryButton("Abrir archivo M3U", { BackupFiles.pickText(::load) }, Modifier.fillMaxWidth().testTag("abrir-m3u"))
                        Spacer(Modifier.height(8.dp))
                        AllThisTextField(paste, { paste = it }, "O pega aquí la lista o los enlaces", Modifier.fillMaxWidth().testTag("pegar-m3u"), singleLine = false, minLines = 3)
                        Row {
                            SubtleButton("Revisar lo pegado", { load(paste) }, Modifier.testTag("revisar"))
                            // Lista en una foto o captura: se lee con OCR y se deja en el cuadro para corregirla antes de revisarla y guardarla.
                            SubtleButton(if (reading) "Leyendo…" else "Leer de una foto", {
                                if (!reading) com.allthis.ios.data.Device.photoWithoutLocation { p, e ->
                                    if (p == null) { if (e != null) msg = e; return@photoWithoutLocation }
                                    reading = true
                                    com.allthis.ios.data.Ocr.recognize(p, com.allthis.ios.data.Docs.ocrLanguages) { t, err ->
                                        reading = false
                                        runCatching { com.allthis.ios.data.Device.delete(p) }
                                        val fixed = t?.let(com.allthis.ios.data.IptvOcr::fix).orEmpty()
                                        if (fixed.isBlank()) { msg = err ?: "No se ha encontrado texto en la foto."; ocrNote = null }
                                        else { paste = fixed; msg = null; ocrNote = "Texto leído de la foto. Corrige lo que haga falta (sobre todo los enlaces) y pulsa «Revisar lo pegado»." }
                                    }
                                }
                            }, Modifier.testTag("iptv-foto"), icon = AllThisIcons.Photo)
                        }
                        ocrNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("iptv-ocr-aviso")) }
                    }
                }
            }
            msg?.let { item { Text(it, color = AllThisColors.Danger, modifier = Modifier.testTag("mensaje-iptv")) } }
            if (data.playlists.isEmpty() && pv == null) item { EmptyState(AllThisIcons.Search, "Sin listas", "Importa una lista M3U para ver sus canales, buscarlos y comprobar cuáles responden.") }
            items(data.playlists, key = { it.id }) { p ->
                AllThisCard(Modifier.fillMaxWidth().testTag("lista"), onClick = { openId = p.id }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                            Text("${p.channels.size} canales · ${p.channels.map { it.group }.filter { it.isNotBlank() }.distinct().size} grupos", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                        IconButton({ confirm = p }) { Icon(AllThisIcons.Delete, "Borrar lista", tint = AllThisColors.InkSoft) }
                    }
                }
            }
        }
    }
    confirm?.let { p -> ConfirmDelete("¿Borrar la lista «${p.name}»? No se puede deshacer.", { store.deletePlaylist(p.id); confirm = null }, { confirm = null }) }
}

@Composable
private fun PlaylistScreen(p: Playlist, store: Store, onBack: () -> Unit) {
    var q by remember { mutableStateOf("") }
    var group by remember { mutableStateOf("Todos") }
    val checks = remember { mutableStateMapOf<String, StreamCheck.State>() }
    var checking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val groups = listOf("Todos", "Favoritos") + p.channels.map { it.group }.filter { it.isNotBlank() }.distinct().sorted()
    val shown = p.channels.filter { c ->
        (group == "Todos" || (group == "Favoritos" && c.favorite) || c.group == group) && (q.isBlank() || c.name.contains(q, ignoreCase = true))
    }
    fun check(list: List<Channel>) {
        checking = true
        scope.launch {
            for (c in list.take(30)) {
                checks[c.url] = StreamCheck.state(kotlinx.coroutines.suspendCancellableCoroutine { k -> Net.probe(c.url) { code, _ -> if (k.isActive) k.resumeWith(Result.success(code)) } })
            }
            checking = false
        }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(p.name, onBack) {
            IconButton({ BackupFiles.share("${p.name}.m3u", M3u.export(p)) }) { Icon(AllThisIcons.Share, "Exportar sin credenciales", tint = AllThisColors.SageDark) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { AllThisTextField(q, { q = it }, "Buscar canal", Modifier.fillMaxWidth().testTag("buscar-canal"), leading = AllThisIcons.Search) }
            if (groups.size > 2) item { ChoiceChips(groups.take(30), group, { it }, { group = it }) }
            item {
                val done = checks.values
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (done.isEmpty()) "${shown.size} canales" else "Comprobados ${done.size}: ${done.count { it == StreamCheck.State.OK }} responden",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f).testTag("diagnostico"))
                    SubtleButton(if (checking) "Comprobando…" else "Comprobar (hasta 30)", { if (!checking) check(shown) })
                }
            }
            items(shown.take(500), key = { it.url + it.name }) { c ->
                AllThisCard(Modifier.fillMaxWidth().testTag("canal")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.name, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(c.group.ifBlank { null }, Secrets.mask(c.url)).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        checks[c.url]?.let { s -> BadgePill(Badge(StreamCheck.label(s), if (s == StreamCheck.State.OK) Tone.GOOD else Tone.BAD)) }
                        IconButton({ store.toggleChannelFav(p.id, c.url) }) { Icon(if (c.favorite) AllThisIcons.Check else AllThisIcons.Add, if (c.favorite) "Quitar de favoritos" else "Añadir a favoritos", tint = AllThisColors.SageDark) }
                    }
                }
            }
            if (shown.size > 500) item { Text("Mostrando 500 de ${shown.size}. Usa el buscador o los grupos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) }
        }
    }
}
