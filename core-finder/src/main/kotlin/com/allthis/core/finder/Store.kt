package com.allthis.core.finder

data class HistoryEntry(val query: String, val at: Long, val results: Int)

data class SavedSearch(
    val name: String,
    val query: String,
    val mode: MatchMode = MatchMode.ALL_WORDS,
    val filter: FinderFilter = FinderFilter(),
    val order: SortOrder = SortOrder(),
    val savedAt: Long,
)

data class FinderSettings(
    val followHours: Int = 24,
    val notify: Boolean = true,
    /** Carpeta del selector del sistema (SAF) donde copiar las descargas; null = Descargas. */
    val downloadTree: String? = null,
    val saveHistory: Boolean = true,
)

/** Todo lo que guarda File Finder (archivo JSON privado de la app; no toca la base de datos ni el esquema de Room). */
data class FinderData(
    val favorites: List<FoundFile> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val saved: List<SavedSearch> = emptyList(),
    val follows: List<FollowedRepo> = emptyList(),
    val links: List<ManualLink> = emptyList(),
    val downloads: List<DownloadRecord> = emptyList(),
    val settings: FinderSettings = FinderSettings(),
) {
    companion object {
        const val MAX_HISTORY = 50
        const val MAX_DOWNLOADS = 100
    }

    fun withHistory(query: String, results: Int, now: Long): FinderData {
        if (!settings.saveHistory || query.isBlank()) return this
        val q = query.trim()
        return copy(history = (listOf(HistoryEntry(q, now, results)) + history.filterNot { it.query.equals(q, true) }).take(MAX_HISTORY))
    }

    fun toggleFavorite(f: FoundFile): FinderData =
        if (favorites.any { it.downloadUrl == f.downloadUrl }) copy(favorites = favorites.filterNot { it.downloadUrl == f.downloadUrl })
        else copy(favorites = listOf(f) + favorites)

    fun addLink(l: ManualLink): FinderData = copy(links = listOf(l) + links.filterNot { it.url == l.url })
}

/** Lectura/escritura tolerante: un campo ausente o dañado no impide leer el resto. */
object FinderCodec {
    const val VERSION = 1

    fun encode(d: FinderData): String = MiniJson.write(
        mapOf(
            "v" to VERSION,
            "favorites" to d.favorites.map(::file),
            "history" to d.history.map { mapOf("q" to it.query, "at" to it.at, "n" to it.results) },
            "saved" to d.saved.map { s ->
                mapOf(
                    "name" to s.name, "q" to s.query, "mode" to s.mode.name, "at" to s.savedAt, "sort" to s.order.key.name, "asc" to s.order.ascending,
                    "sources" to s.filter.sources.map { it.name }, "kinds" to s.filter.kinds.map { it.name },
                    "from" to s.filter.publishedFrom, "to" to s.filter.publishedTo, "min" to s.filter.minVersion, "max" to s.filter.maxVersion,
                    "pre" to s.filter.includePrerelease,
                )
            },
            "follows" to d.follows.map { f ->
                mapOf(
                    "repo" to f.fullName, "added" to f.addedAt, "pre" to f.includePrerelease, "tag" to f.lastSeenTag,
                    "tagAt" to f.lastSeenPublishedAt, "notified" to f.notifiedTags, "etag" to f.etag, "checked" to f.lastCheckAt, "err" to f.lastError,
                )
            },
            "links" to d.links.map { l ->
                mapOf(
                    "url" to l.url, "title" to l.title, "origin" to l.origin.name, "added" to l.addedAt, "size" to l.sizeBytes,
                    "type" to l.contentType, "server" to l.serverName, "checked" to l.checkedAt, "err" to l.checkError,
                )
            },
            "downloads" to d.downloads.take(FinderData.MAX_DOWNLOADS).map { r ->
                mapOf(
                    "id" to r.systemId, "name" to r.fileName, "url" to r.url, "kind" to r.kind.name, "size" to r.expectedSize,
                    "project" to r.project, "tag" to r.tag, "sums" to r.checksumUrls, "at" to r.startedAt, "status" to r.status.name,
                    "err" to r.error, "tree" to r.targetTree, "copied" to r.copiedTo, "ver" to r.verification?.let(::verification),
                )
            },
            "settings" to mapOf(
                "hours" to d.settings.followHours, "notify" to d.settings.notify, "tree" to d.settings.downloadTree, "history" to d.settings.saveHistory,
            ),
        ),
    )

    private fun file(f: FoundFile): Map<String, Any?> = mapOf(
        "name" to f.name, "size" to f.sizeBytes, "tag" to f.tag, "rel" to f.releaseName, "pre" to f.prerelease,
        "pub" to f.publishedAt, "up" to f.uploadedAt, "idx" to f.indexedAt, "project" to f.project, "author" to f.author,
        "page" to f.pageUrl, "url" to f.downloadUrl, "dl" to f.downloads, "type" to f.contentType, "source" to f.source.name,
        "license" to f.license, "sums" to f.checksums.map { mapOf("name" to it.name, "url" to it.url) },
        "origins" to f.origins.map { mapOf("source" to it.source.name, "project" to it.project, "page" to it.pageUrl, "url" to it.downloadUrl) },
    )

    private fun verification(v: Verification): Map<String, Any?> = mapOf(
        "magic" to v.magic.name, "type" to v.typeMatch.name, "sha" to v.sha256, "hash" to v.hashMatch.name, "pub" to v.publishedSha256,
        "size" to v.sizeBytes, "expected" to v.expectedSize, "double" to v.doubleExtension,
        "apk" to v.apk?.let { a -> mapOf("archive" to facts(a.archive), "installed" to a.installed?.let(::facts)) },
    )

    private fun facts(f: ApkFacts) = mapOf("pkg" to f.packageName, "vn" to f.versionName, "vc" to f.versionCode, "certs" to f.certSha256)

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E = runCatching { enumValueOf<E>(name!!) }.getOrDefault(default)

    private fun strings(v: Any?) = v.arr().orEmpty().filterIsInstance<String>()

    fun decode(text: String?): FinderData {
        if (text.isNullOrBlank()) return FinderData()
        val root = runCatching { MiniJson.parse(text).obj() }.getOrNull() ?: return FinderData()
        fun <T> list(key: String, f: (Map<String, Any?>) -> T?): List<T> = root[key].arr().orEmpty().mapNotNull { o -> runCatching { o.obj()?.let(f) }.getOrNull() }
        return FinderData(
            favorites = list("favorites", ::readFile),
            history = list("history") { o -> o.str("q")?.let { HistoryEntry(it, o.long("at") ?: 0, (o.long("n") ?: 0).toInt()) } },
            saved = list("saved") { o ->
                val q = o["q"] as? String ?: return@list null
                SavedSearch(
                    name = o.str("name") ?: q, query = q, mode = enumOr(o.str("mode"), MatchMode.ALL_WORDS),
                    filter = FinderFilter(
                        sources = strings(o["sources"]).mapNotNull { runCatching { SourceId.valueOf(it) }.getOrNull() }.toSet(),
                        kinds = strings(o["kinds"]).mapNotNull { runCatching { FileKind.valueOf(it) }.getOrNull() }.toSet(),
                        publishedFrom = o.long("from"), publishedTo = o.long("to"), minVersion = o.str("min"), maxVersion = o.str("max"),
                        includePrerelease = o.bool("pre") ?: true,
                    ),
                    order = SortOrder(enumOr(o.str("sort"), SortKey.RELEVANCE), o.bool("asc") ?: false),
                    savedAt = o.long("at") ?: 0,
                )
            },
            follows = list("follows") { o ->
                val repo = o.str("repo") ?: return@list null
                FollowedRepo(
                    repo, o.long("added") ?: 0, o.bool("pre") ?: false, o.str("tag"), o.long("tagAt"), strings(o["notified"]),
                    o.str("etag"), o.long("checked"), o.str("err"),
                )
            },
            links = list("links") { o ->
                val url = o.str("url") ?: return@list null
                ManualLink(
                    url, o.str("title"), enumOr(o.str("origin"), LinkOrigin.PASTED), o.long("added") ?: 0, o.long("size"), o.str("type"),
                    o.str("server"), o.long("checked"), o.str("err"),
                )
            },
            downloads = list("downloads") { o ->
                val id = o.long("id") ?: return@list null
                val name = o.str("name") ?: return@list null
                DownloadRecord(
                    id, name, o.str("url").orEmpty(), enumOr(o.str("kind"), FileKind.OTHER), o.long("size"), o.str("project"), o.str("tag"),
                    strings(o["sums"]), o.long("at") ?: 0, enumOr(o.str("status"), DownloadStatus.QUEUED), o.str("err"), o.str("tree"), o.str("copied"),
                    o["ver"].obj()?.let { readVerification(it) },
                )
            },
            settings = root["settings"].obj()?.let { s ->
                FinderSettings(
                    FollowLogic.clampHours((s.long("hours") ?: 24).toInt()), s.bool("notify") ?: true, s.str("tree"), s.bool("history") ?: true,
                )
            } ?: FinderSettings(),
        )
    }

    private fun readFile(o: Map<String, Any?>): FoundFile? {
        val name = o.str("name") ?: return null
        val url = o.str("url") ?: return null
        val source = enumOr(o.str("source"), SourceId.MANUAL)
        val tag = o.str("tag")
        return FoundFile(
            name = name, kind = FileKinds.byName(name), sizeBytes = o.long("size"), version = VersionDetector.forAsset(tag, name), tag = tag,
            releaseName = o.str("rel"), prerelease = o.bool("pre") ?: false, publishedAt = o.long("pub"), uploadedAt = o.long("up"),
            indexedAt = o.long("idx") ?: 0, project = o.str("project"), author = o.str("author"), pageUrl = o.str("page"), downloadUrl = url,
            downloads = o.long("dl"), contentType = o.str("type"), source = source, license = o.str("license"),
            checksums = o["sums"].arr().orEmpty().mapNotNull { s -> s.obj()?.let { m -> m.str("url")?.let { ChecksumAsset(m.str("name").orEmpty(), it) } } },
            origins = o["origins"].arr().orEmpty().mapNotNull { s ->
                s.obj()?.let { m -> m.str("url")?.let { Origin(enumOr(m.str("source"), source), m.str("project"), m.str("page"), it) } }
            }.ifEmpty { listOf(Origin(source, o.str("project"), o.str("page"), url)) },
        )
    }

    private fun readFacts(o: Map<String, Any?>?): ApkFacts? = o?.str("pkg")?.let { ApkFacts(it, o.str("vn"), o.long("vc"), strings(o["certs"])) }

    private fun readVerification(o: Map<String, Any?>): Verification {
        val apk = o["apk"].obj()?.let { a -> readFacts(a["archive"].obj())?.let { ApkCompare.report(it, readFacts(a["installed"].obj())) } }
        return Verification(
            enumOr(o.str("magic"), Magic.UNKNOWN), enumOr(o.str("type"), TypeMatch.UNKNOWN), o.str("sha"), enumOr(o.str("hash"), HashMatch.NOT_PUBLISHED),
            o.str("pub"), o.long("size") ?: 0, o.long("expected"), apk, o.bool("double") ?: false,
        )
    }
}
