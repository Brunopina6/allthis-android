package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/** File Finder: programas y archivos publicados en GitHub (API oficial, sin cuenta). */
object GitHub {
    const val API = "https://api.github.com"

    data class Repo(val fullName: String, val description: String, val stars: Long, val language: String, val updated: String, val url: String, val archived: Boolean)
    /** [digest]: huella que publica GitHub («sha256:…»), vacía si no la hay. */
    data class Asset(val name: String, val size: Long, val downloads: Long, val url: String, val digest: String = "") {
        /** Para qué sistema parece el archivo. */
        val kind: String get() = FileKinds.of(name)
    }
    data class Release(val tag: String, val name: String, val date: String, val prerelease: Boolean, val assets: List<Asset>, val url: String)

    fun searchUrl(q: String, page: Int = 1) = "$API/search/repositories?q=${q.trim().encodeUrl()}&sort=stars&order=desc&per_page=20&page=$page"
    fun releasesUrl(fullName: String) = "$API/repos/$fullName/releases?per_page=10"

    private val json = Json { ignoreUnknownKeys = true }
    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonObject.l(k: String) = (this[k] as? JsonPrimitive)?.longOrNull ?: 0
    private fun JsonObject.b(k: String) = (this[k] as? JsonPrimitive)?.booleanOrNull ?: false

    /** Null si la respuesta no es la esperada (límite de uso, error). */
    fun repos(text: String): List<Repo>? = runCatching {
        val items = json.parseToJsonElement(text).jsonObject["items"] as? JsonArray ?: return null
        items.map { it.jsonObject }.map { o ->
            Repo(o.s("full_name"), o.s("description"), o.l("stargazers_count"), o.s("language"), o.s("pushed_at").take(10), o.s("html_url"), o.b("archived"))
        }
    }.getOrNull()

    fun releases(text: String): List<Release>? = runCatching {
        val arr = json.parseToJsonElement(text) as? JsonArray ?: return null
        arr.map { it.jsonObject }.filter { !it.b("draft") }.map { o ->
            val assets = (o["assets"] as? JsonArray).orEmpty().map { it.jsonObject }.map { a -> Asset(a.s("name"), a.l("size"), a.l("download_count"), a.s("browser_download_url"), a.s("digest")) }
            Release(o.s("tag_name"), o.s("name").ifBlank { o.s("tag_name") }, o.s("published_at").take(10), o.b("prerelease"), assets, o.s("html_url"))
        }
    }.getOrNull()

    /** «usuario/repo» a partir de un enlace pegado de GitHub. */
    fun repoFromLink(text: String): String? =
        Regex("""github\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)""").find(text)?.let { "${it.groupValues[1]}/${it.groupValues[2].removeSuffix(".git")}" }

    fun size(bytes: Long): String = when {
        bytes >= 1_073_741_824 -> "${Calc.show(bytes / 1_073_741_824.0, 1)} GB"
        bytes >= 1_048_576 -> "${Calc.show(bytes / 1_048_576.0, 1)} MB"
        bytes >= 1024 -> "${bytes / 1024} KB"
        else -> "$bytes B"
    }
}

object FileKinds {
    fun of(name: String): String {
        val n = name.lowercase()
        return when {
            n.endsWith(".ipa") -> "iPhone"
            n.endsWith(".apk") || n.endsWith(".aab") -> "Android"
            n.endsWith(".exe") || n.endsWith(".msi") || n.contains("win") && (n.endsWith(".zip") || n.endsWith(".7z")) -> "Windows"
            n.endsWith(".dmg") || n.endsWith(".pkg") || n.contains("mac") || n.contains("darwin") -> "Mac"
            n.endsWith(".appimage") || n.endsWith(".deb") || n.endsWith(".rpm") || n.contains("linux") -> "Linux"
            n.endsWith(".sha256") || n.endsWith(".sig") || n.endsWith(".asc") -> "Firma"
            n.endsWith(".zip") || n.endsWith(".tar.gz") || n.endsWith(".7z") -> "Comprimido"
            else -> "Otro"
        }
    }
}

// ───────────────────────────── IPTV ─────────────────────────────

@Serializable
data class Channel(val name: String, val url: String, val group: String = "", val logo: String = "", val favorite: Boolean = false)

@Serializable
data class Playlist(val id: String, val name: String, val channels: List<Channel>, val addedAt: Long = 0)

object M3u {
    data class Parsed(val channels: List<Channel>, val skipped: Int)

    private val attr = Regex("""([a-zA-Z-]+)="([^"]*)"""")

    /** Lee #EXTM3U / #EXTINF; también acepta listas de enlaces sueltos. Ignora líneas que no son enlaces. */
    fun parse(text: String): Parsed {
        val out = mutableListOf<Channel>()
        var skipped = 0
        var pending: Pair<String, Map<String, String>>? = null
        var groupLine = ""
        text.lineSequence().map { it.trim().removePrefix("﻿") }.filter { it.isNotEmpty() }.forEach { line ->
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val attrs = attr.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    val name = line.substringAfterLast(',', "").trim()
                    pending = name to attrs
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> groupLine = line.substringAfter(':').trim()
                line.startsWith("#") -> {}
                isUrl(line) -> {
                    val (name, attrs) = pending ?: ("" to emptyMap())
                    out += Channel(name.ifBlank { attrs["tvg-name"] ?: Secrets.mask(line).substringAfterLast('/').take(40) }, line,
                        attrs["group-title"] ?: groupLine, attrs["tvg-logo"].orEmpty())
                    pending = null; groupLine = ""
                }
                else -> { skipped++; pending = null }
            }
        }
        return Parsed(out, skipped)
    }

    fun isUrl(s: String) = Regex("""^(https?|rtmp|rtsp|udp|rtp)://\S+$""", RegexOption.IGNORE_CASE).matches(s)

    /** M3U para compartir, con usuario y contraseña quitados de los enlaces. */
    fun export(p: Playlist): String = buildString {
        append("#EXTM3U\n")
        p.channels.forEach { c ->
            append("#EXTINF:-1")
            if (c.group.isNotBlank()) append(" group-title=\"${c.group}\"")
            if (c.logo.isNotBlank()) append(" tvg-logo=\"${c.logo}\"")
            append(",${c.name}\n${Secrets.strip(c.url)}\n")
        }
    }
}

/** Credenciales dentro de los enlaces (Xtream y similares): se ocultan al mostrar y se quitan al exportar. */
object Secrets {
    private val query = Regex("""([?&](?:username|user|password|pass|pwd|token)=)[^&]+""", RegexOption.IGNORE_CASE)
    private val userInfo = Regex("""^([a-z]+://)[^/@\s]+@""", RegexOption.IGNORE_CASE)
    private val xtream = Regex("""^([a-z]+://[^/]+/(?:live/|movie/|series/)?)([^/]+)/([^/]+)/(\d+(?:\.[a-z0-9]+)?)$""", RegexOption.IGNORE_CASE)

    fun mask(url: String): String = replace(url, "•••")
    fun strip(url: String): String = replace(url, "USUARIO", "CLAVE")

    private fun replace(url: String, a: String, b: String = a): String {
        var u = query.replace(url) { it.groupValues[1] + if (it.value.contains("pass", true) || it.value.contains("pwd", true) || it.value.contains("token", true)) b else a }
        u = userInfo.replace(u) { it.groupValues[1] + "$a:$b@" }
        xtream.find(u)?.let { m -> if (m.groupValues[2] != a) u = m.groupValues[1] + "$a/$b/" + m.groupValues[4] }
        return u
    }
}

object StreamCheck {
    enum class State { OK, AUTH, MISSING, ERROR, NO_ANSWER }
    fun state(code: Int?): State = when {
        code == null -> State.NO_ANSWER
        code in 200..399 -> State.OK
        code == 401 || code == 403 -> State.AUTH
        code == 404 || code == 410 -> State.MISSING
        else -> State.ERROR
    }
    fun label(s: State) = when (s) {
        State.OK -> "Responde"; State.AUTH -> "Sin permiso (401/403)"; State.MISSING -> "No existe (404)"
        State.ERROR -> "Error del servidor"; State.NO_ANSWER -> "No responde"
    }
}
