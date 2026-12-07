package com.allthis.feature.finder

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import com.allthis.core.data.AllThisData
import com.allthis.core.finder.ConnectorState
import com.allthis.core.finder.DownloadRecord
import com.allthis.core.finder.DownloadStatus
import com.allthis.core.finder.FederatedSearch
import com.allthis.core.finder.FileGroup
import com.allthis.core.finder.FinderData
import com.allthis.core.finder.FinderErrorKind
import com.allthis.core.finder.FinderException
import com.allthis.core.finder.FinderFilter
import com.allthis.core.finder.FollowLogic
import com.allthis.core.finder.FollowedRepo
import com.allthis.core.finder.FoundFile
import com.allthis.core.finder.GitHubRepoRef
import com.allthis.core.finder.Grouping
import com.allthis.core.finder.HeadInfo
import com.allthis.core.finder.HttpRequest
import com.allthis.core.finder.LinkOrigin
import com.allthis.core.finder.LinkParser
import com.allthis.core.finder.ManualLink
import com.allthis.core.finder.MatchMode
import com.allthis.core.finder.RateLimit
import com.allthis.core.finder.SavedSearch
import com.allthis.core.finder.Scored
import com.allthis.core.finder.SortOrder
import com.allthis.core.finder.Sorter
import com.allthis.core.finder.SourceId
import com.allthis.core.notifications.AllThisNotifications
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

enum class FinderTab(val label: String) { SEARCH("Buscar"), SAVED("Guardado"), LINKS("Enlaces"), FOLLOW("Seguimiento"), DOWNLOADS("Descargas"), SOURCES("Fuentes") }

data class ConnectorUi(val source: SourceId, val state: ConnectorState, val detail: String)

data class FinderUi(
    val tab: FinderTab = FinderTab.SEARCH,
    val query: String = "",
    val mode: MatchMode = MatchMode.ALL_WORDS,
    val filter: FinderFilter = FinderFilter(),
    val order: SortOrder = SortOrder(),
    val showFilters: Boolean = false,
    /** Todo lo recibido de las fuentes (sin filtrar). */
    val raw: List<FoundFile> = emptyList(),
    val page: Int = 1,
    val hasMore: Boolean = false,
    val searching: Boolean = false,
    val searched: Boolean = false,
    val errors: List<String> = emptyList(),
    val cancelled: Boolean = false,
    val data: FinderData = FinderData(),
    val rate: List<RateLimit> = emptyList(),
    val lastGitHubError: FinderException? = null,
    val tokenSaved: Boolean = false,
    val progress: Map<Long, FinderDownloads.Progress> = emptyMap(),
    val notificationsAllowed: Boolean = true,
    val message: String? = null,
    /** Archivo cuyo aviso (tipo o SHA-256 distintos) hay que confirmar antes de abrirlo. */
    val confirmOpen: DownloadRecord? = null,
) {
    val results: List<Scored> get() = Sorter.apply(if (GitHubRepoRef.parse(query) != null) "" else query, mode, filter, order, raw)
    val groups: List<FileGroup> get() = Grouping.group(results.map { it.file })

    val connectors: List<ConnectorUi> get() = SourceId.entries.map { s ->
        when (s) {
            SourceId.GITHUB -> {
                val core = rate.firstOrNull { it.resource == "core" }
                val search = rate.firstOrNull { it.resource == "search" }
                val err = lastGitHubError
                val now = System.currentTimeMillis()
                when {
                    err?.kind == FinderErrorKind.RATE_LIMITED && (err.resetAt ?: 0) > now ->
                        ConnectorUi(s, ConnectorState.LIMITED, "Se reinicia a las ${FinderFormat.time(err.resetAt!!)}")
                    err != null -> ConnectorUi(s, ConnectorState.ERROR, err.message.orEmpty())
                    else -> ConnectorUi(
                        s, ConnectorState.CONNECTED,
                        listOfNotNull(
                            if (tokenSaved) "Con tu token personal" else "API pública sin token (60 peticiones/h)",
                            core?.let { "Quedan ${it.remaining} de ${it.limit} · reinicio ${FinderFormat.time(it.resetAtMillis)}" },
                            search?.let { "Búsquedas: ${it.remaining} de ${it.limit} por minuto" },
                        ).joinToString(" · "),
                    )
                }
            }
            SourceId.MANUAL -> ConnectorUi(s, ConnectorState.LOCAL, "${data.links.size} enlaces guardados en el móvil")
            else -> ConnectorUi(s, ConnectorState.UNAVAILABLE, unavailableReason(s))
        }
    }

    companion object {
        fun unavailableReason(s: SourceId) = when (s) {
            SourceId.REDDIT -> "Reddit exige registrar una app con cuenta de desarrollador y aceptar sus condiciones de la API de datos. Sin esas credenciales oficiales no se implementa (y no se hace scraping)."
            SourceId.TELEGRAM -> "Telegram solo permite leer canales con la API oficial (api_id de my.telegram.org) e iniciando sesión con una cuenta. Sin credenciales oficiales no se implementa."
            SourceId.WEB -> "Los buscadores web no ofrecen una API pública gratuita y sin cuenta para esto. No se hace scraping."
            else -> ""
        }
    }
}

/**
 * File Finder: búsqueda federada (GitHub + enlaces manuales) con resultados parciales y cancelación,
 * seguimiento de repositorios y descargas con el DownloadManager del sistema, verificadas al terminar.
 */
class FinderViewModel(app: Application) : AndroidViewModel(app) {
    private val context get() = getApplication<Application>()
    private val _state = MutableStateFlow(FinderUi())
    val state: StateFlow<FinderUi> = _state.asStateFlow()
    private val federated = FederatedSearch(FinderNet.github, { _state.value.data.links })
    private var searchJob: Job? = null
    private var pollJob: Job? = null
    private val verifying = mutableSetOf<Long>()

    init {
        viewModelScope.launch {
            val d = FinderStore.load(context)
            _state.update { it.copy(data = d, tokenSaved = withContext(Dispatchers.IO) { GitHubToken.has() }, rate = FinderNet.github.rate.all()) }
            FinderStore.data.collect { d2 -> if (d2 != null) _state.update { it.copy(data = d2) } }
        }
        refreshPermissions()
        ensurePolling()
    }

    fun refreshPermissions() { _state.update { it.copy(notificationsAllowed = AllThisNotifications.canPost(context)) } }

    private fun save(change: (FinderData) -> FinderData) { viewModelScope.launch { FinderStore.update(context, change) } }
    private fun say(m: String) = _state.update { it.copy(message = m) }
    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun setTab(t: FinderTab) = _state.update { it.copy(tab = t) }
    fun setQuery(q: String) = _state.update { it.copy(query = q) }
    fun setMode(m: MatchMode) = _state.update { it.copy(mode = m) }
    fun setFilter(f: FinderFilter) = _state.update { it.copy(filter = f) }
    fun setOrder(o: SortOrder) = _state.update { it.copy(order = o) }
    fun toggleFilters() = _state.update { it.copy(showFilters = !it.showFilters) }

    // ---- Búsqueda ----

    fun search(more: Boolean = false) {
        val s = _state.value
        if (s.query.isBlank() && s.data.links.isEmpty()) { say("Escribe qué buscar"); return }
        searchJob?.cancel()
        val page = if (more) s.page + 1 else 1
        _state.update { it.copy(searching = true, cancelled = false, errors = if (more) it.errors else emptyList(), raw = if (more) it.raw else emptyList(), page = page, searched = true, tab = FinderTab.SEARCH) }
        val base = if (more) s.raw else emptyList()
        searchJob = viewModelScope.launch {
            val ctx = coroutineContext
            val result = withContext(Dispatchers.IO) {
                federated.search(s.query, s.filter.sources, page, cancelled = { !ctx.isActive }) { partial ->
                    _state.update { it.copy(raw = base + partial, rate = FinderNet.github.rate.all()) }
                }
            }
            _state.update {
                it.copy(
                    raw = base + result.files, hasMore = result.hasMore, searching = false, errors = it.errors + result.errors,
                    cancelled = result.cancelled, rate = FinderNet.github.rate.all(), lastGitHubError = result.githubError,
                )
            }
            if (!more) save { it.withHistory(s.query, result.files.size, System.currentTimeMillis()) }
            runCatching { AllThisData.get.diagnostics.log("NODE-FND", "INFO", "search page=$page files=${result.files.size} errors=${result.errors.size}") }
        }
    }

    fun cancelSearch() {
        searchJob?.cancel()
        _state.update { it.copy(searching = false, cancelled = true) }
    }

    fun runSaved(s: SavedSearch) {
        _state.update { it.copy(query = s.query, mode = s.mode, filter = s.filter, order = s.order) }
        search()
    }

    fun runHistory(q: String) { _state.update { it.copy(query = q) }; search() }

    fun saveSearch() {
        val s = _state.value
        if (s.query.isBlank()) return
        save { d -> d.copy(saved = listOf(SavedSearch(s.query.trim(), s.query.trim(), s.mode, s.filter, s.order, System.currentTimeMillis())) + d.saved.filterNot { it.query == s.query.trim() }) }
        say("Búsqueda guardada")
    }

    fun removeSaved(s: SavedSearch) = save { d -> d.copy(saved = d.saved - s) }
    fun clearHistory() = save { it.copy(history = emptyList()) }
    fun setSaveHistory(on: Boolean) = save { it.copy(settings = it.settings.copy(saveHistory = on)) }
    fun toggleFavorite(f: FoundFile) = save { it.toggleFavorite(f) }

    // ---- Enlaces manuales ----

    fun addLink(text: String): Boolean = when (val r = LinkParser.validate(text)) {
        is LinkParser.Result.Rejected -> { say(r.reason); false }
        is LinkParser.Result.Ok -> { save { it.addLink(ManualLink(r.url, null, LinkOrigin.PASTED, System.currentTimeMillis())) }; say("Enlace guardado"); true }
    }

    fun removeLink(l: ManualLink) = save { d -> d.copy(links = d.links.filterNot { it.url == l.url }) }

    /** HEAD opcional (solo si el usuario lo pide): tamaño, tipo y nombre que anuncia el servidor. */
    fun checkLink(l: ManualLink) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val updated = withContext(Dispatchers.IO) {
                try {
                    val res = FinderNet.http.send(HttpRequest("HEAD", l.url))
                    val h = HeadInfo.from(res.code, res.headers)
                    if (res.code in 200..399) l.copy(sizeBytes = h.sizeBytes, contentType = h.contentType, serverName = h.fileName ?: l.serverName, checkedAt = now, checkError = null)
                    else l.copy(checkedAt = now, checkError = "El servidor respondió ${res.code}")
                } catch (e: FinderException) { l.copy(checkedAt = now, checkError = e.message) }
            }
            save { d -> d.copy(links = d.links.map { if (it.url == l.url) updated else it }) }
        }
    }

    // ---- Seguimiento ----

    fun follow(repoText: String) {
        val repo = GitHubRepoRef.parse(repoText) ?: run { say("Escribe un repositorio de GitHub como «owner/repo»"); return }
        viewModelScope.launch {
            val d = FinderStore.update(context) { d ->
                if (d.follows.any { it.fullName.equals(repo, true) }) d else d.copy(follows = d.follows + FollowedRepo(repo, System.currentTimeMillis()))
            }
            FinderFollowWorker.sync(context, d.follows.isNotEmpty(), d.settings.notify, d.settings.followHours)
            say("Siguiendo $repo. La primera comprobación toma referencia y no avisa.")
        }
    }

    fun unfollow(f: FollowedRepo) {
        viewModelScope.launch {
            val d = FinderStore.update(context) { d -> d.copy(follows = d.follows.filterNot { it.fullName == f.fullName }) }
            FinderFollowWorker.sync(context, d.follows.isNotEmpty(), d.settings.notify, d.settings.followHours)
        }
    }

    fun setFollowPrerelease(f: FollowedRepo, on: Boolean) = save { d -> d.copy(follows = d.follows.map { if (it.fullName == f.fullName) it.copy(includePrerelease = on) else it }) }

    fun setFollowHours(h: Int) {
        viewModelScope.launch {
            val d = FinderStore.update(context) { it.copy(settings = it.settings.copy(followHours = FollowLogic.clampHours(h))) }
            FinderFollowWorker.sync(context, d.follows.isNotEmpty(), d.settings.notify, d.settings.followHours)
        }
    }

    fun setNotify(on: Boolean) {
        viewModelScope.launch {
            val d = FinderStore.update(context) { it.copy(settings = it.settings.copy(notify = on)) }
            FinderFollowWorker.sync(context, d.follows.isNotEmpty(), d.settings.notify, d.settings.followHours)
        }
    }

    fun checkNow() {
        WorkManager.getInstance(context).enqueueUniqueWork("${FinderFollowWorker.WORK}-now", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<FinderFollowWorker>().build())
        say("Comprobando ahora (con conexión)")
    }

    // ---- Descargas ----

    fun download(f: FoundFile) {
        viewModelScope.launch {
            val tree = _state.value.data.settings.downloadTree
            when (val r = withContext(Dispatchers.IO) { FinderDownloads.start(context, f, tree, System.currentTimeMillis()) }) {
                is FinderDownloads.StartResult.Refused -> say(r.reason)
                is FinderDownloads.StartResult.Started -> {
                    FinderStore.update(context) { d -> d.copy(downloads = (listOf(r.record) + d.downloads).take(FinderData.MAX_DOWNLOADS)) }
                    say(r.warning ?: "Descarga en cola: la gestiona Android")
                    ensurePolling()
                }
            }
        }
    }

    fun cancelDownload(r: DownloadRecord) {
        FinderDownloads.cancel(context, r.systemId)
        save { d -> d.copy(downloads = d.downloads.map { if (it.systemId == r.systemId) it.copy(status = DownloadStatus.CANCELLED) else it }) }
    }

    /** Quita la entrada de la lista (el archivo ya descargado NO se borra: sigue en Descargas). */
    fun forgetDownload(r: DownloadRecord) = save { d -> d.copy(downloads = d.downloads.filterNot { it.systemId == r.systemId }) }

    fun open(r: DownloadRecord, confirmed: Boolean = false) {
        val v = r.verification
        if (!confirmed && v != null && !v.ok) { _state.update { it.copy(confirmOpen = r) }; return }
        _state.update { it.copy(confirmOpen = null) }
        if (r.kind == com.allthis.core.finder.FileKind.APK) say("Los APK se instalan desde Descargas con el instalador de Android: AllThis no instala nada")
        if (!FinderDownloads.open(context, r)) say("No hay ninguna app para abrir este archivo")
    }

    fun dismissConfirm() = _state.update { it.copy(confirmOpen = null) }

    fun setDownloadTree(uri: Uri?) {
        if (uri != null) runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        save { it.copy(settings = it.settings.copy(downloadTree = uri?.toString())) }
    }

    private fun ensurePolling() {
        if (pollJob?.isActive == true) return
        pollJob = viewModelScope.launch {
            while (isActive) {
                val records = FinderStore.load(context).downloads
                val active = records.filter { it.status in setOf(DownloadStatus.QUEUED, DownloadStatus.RUNNING, DownloadStatus.PAUSED, DownloadStatus.DONE) && it.verification == null }
                if (active.isEmpty()) { _state.update { it.copy(progress = emptyMap()) }; break }
                val progress = withContext(Dispatchers.IO) { active.associate { it.systemId to FinderDownloads.query(context, it.systemId) } }
                _state.update { s -> s.copy(progress = progress.filterValues { it != null }.mapValues { it.value!! }) }
                for (r in active) {
                    val p = progress[r.systemId]
                    when {
                        p == null -> FinderStore.update(context) { d -> d.copy(downloads = d.downloads.map { if (it.systemId == r.systemId) it.copy(status = DownloadStatus.CANCELLED, error = "Ya no está en el gestor de descargas") else it }) }
                        p.status == DownloadStatus.DONE && r.systemId !in verifying -> verify(r)
                        p.status != r.status && p.status != DownloadStatus.DONE ->
                            FinderStore.update(context) { d -> d.copy(downloads = d.downloads.map { if (it.systemId == r.systemId) it.copy(status = p.status, error = p.reason.takeIf { p.status == DownloadStatus.FAILED }) else it }) }
                    }
                }
                delay(1_000)
            }
        }
    }

    private fun verify(r: DownloadRecord) {
        verifying += r.systemId
        viewModelScope.launch {
            val v = withContext(Dispatchers.IO) { FinderDownloads.verify(context, r) { false } }
            val copied = if (v != null && r.targetTree != null) withContext(Dispatchers.IO) { FinderDownloads.copyToTree(context, r) } else null
            FinderStore.update(context) { d ->
                d.copy(downloads = d.downloads.map {
                    if (it.systemId != r.systemId) it
                    else it.copy(status = if (v != null) DownloadStatus.VERIFIED else DownloadStatus.DONE, verification = v, copiedTo = copied,
                        error = when {
                            v == null -> "No se ha podido leer el archivo para verificarlo"
                            r.targetTree != null && copied == null -> "No se ha podido copiar a la carpeta elegida; sigue en la carpeta de la app"
                            else -> null
                        })
                })
            }
            verifying -= r.systemId
            // Solo cifras en el diagnóstico (nunca nombres ni enlaces).
            runCatching { AllThisData.get.diagnostics.log("NODE-FND", if (v?.ok == false) "WARN" else "INFO", "download verified ok=${v?.ok} type=${v?.typeMatch} hash=${v?.hashMatch}") }
        }
    }

    // ---- Token ----

    fun saveToken(token: String) {
        if (token.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { GitHubToken.set(token) }.onSuccess {
                FinderNet.github.rate.clear(); federated.clearCache()
                _state.update { it.copy(tokenSaved = true, lastGitHubError = null, message = "Token guardado cifrado en el móvil") }
            }.onFailure { _state.update { it.copy(message = "No se ha podido guardar el token") } }
        }
    }

    fun clearToken() {
        viewModelScope.launch(Dispatchers.IO) {
            GitHubToken.clear(); FinderNet.github.rate.clear(); federated.clearCache()
            _state.update { it.copy(tokenSaved = false, lastGitHubError = null, message = "Token borrado") }
        }
    }

    override fun onCleared() { searchJob?.cancel(); pollJob?.cancel() }
}
