package com.allthis.ios.data

// =====================================================================================================
// Mejoras de Herramientas (9-dic): nombres de archivo seguros al compartir, claves únicas de canales, y las reglas de
// Android para comprobar una lista IPTV (permiso declarado y sin conexión). Lógica pura, probada en `MejorasHerramientasTest`.
// =====================================================================================================

/** Nombres de archivo para compartir: iOS los escribe en la carpeta temporal y una «/» en el nombre hacía fallar la escritura. */
object ShareNames {
    /**
     * Nombre válido para un archivo temporal: sin barras, dos puntos ni caracteres de control, sin punto inicial (archivo
     * oculto) y como mucho 120 caracteres. Se conserva la extensión. Vacío → [fallback].
     */
    fun safe(name: String, fallback: String = "archivo"): String {
        val cleaned = name.map { c -> if (c == '/' || c == '\\' || c == ':' || c.isISOControl()) '-' else c }
            .joinToString("").trim().trimStart('.').trim()
        if (cleaned.isEmpty()) return fallback
        if (cleaned.length <= 120) return cleaned
        val ext = cleaned.substringAfterLast('.', "").takeIf { it.isNotEmpty() && it.length <= 8 }
        return if (ext == null) cleaned.take(120) else cleaned.take(119 - ext.length).trimEnd() + "." + ext
    }
}

/** Reglas de la lista IPTV abierta, como `IptvViewModel` de Android. */
object IptvRules {
    /** Nombre del M3U exportado como Android: solo letras, números, espacios, «_» y «-», 40 como mucho; «lista» si queda vacío. */
    fun fileName(playlistName: String): String {
        val safe = playlistName.filter { it.isLetterOrDigit() || it == ' ' || it == '_' || it == '-' }.trim().ifEmpty { "lista" }.take(40).trim()
        return "$safe.m3u"
    }

    /** Motivo para NO comprobar ahora (sin permiso declarado o sin conexión), o null si se puede. Sin permiso no se hace ninguna petición. */
    fun blockReason(p: Playlist, link: NetLink): String? = when {
        !p.permission -> "Marca antes «Tengo permiso para comprobar esta lista»."
        link == NetLink.OFFLINE -> "Sin conexión: conéctate a una red para comprobar la lista."
        else -> null
    }

    /**
     * Claves únicas para la lista de canales. Una lista guardada antes de fusionar duplicados (o una copia antigua) puede
     * tener dos canales con el mismo enlace y nombre; con claves repetidas la lista de Compose se cerraba.
     */
    fun keys(channels: List<Channel>): List<String> {
        val seen = HashMap<String, Int>()
        return channels.map { c ->
            val base = c.url + "\u0000" + c.name
            val n = seen.getOrElse(base) { 0 }
            seen[base] = n + 1
            if (n == 0) base else "$base\u0000$n"
        }
    }

    /** Canales que llevan usuario, clave o token en el enlace (se exportan con «USUARIO/CLAVE» si no se piden las credenciales). */
    fun withSecrets(p: Playlist): Int = p.channels.count { IptvSecrets.hasSecrets(it.url) }
}

/** Marcar o quitar «Tengo permiso para comprobar esta lista» (Android: `permissionConfirmed`). */
fun Store.setPlaylistPermission(playlistId: String, on: Boolean) = update { d ->
    d.copy(playlists = d.playlists.map { if (it.id == playlistId) it.copy(permission = on) else it })
}
