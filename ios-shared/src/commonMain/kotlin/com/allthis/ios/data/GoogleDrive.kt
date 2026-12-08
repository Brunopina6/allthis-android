package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** Petición HTTPS. [onResult] recibe (código HTTP, cuerpo) en el hilo principal; código 0 = sin conexión. */
expect object Http {
    fun request(method: String, url: String, headers: Map<String, String>, body: ByteArray?, onResult: (Int, ByteArray?) -> Unit)
}

/** Inicio de sesión en la página segura del sistema (ASWebAuthenticationSession). Devuelve la URL de vuelta o null y el motivo. */
expect object WebAuth {
    fun start(url: String, callbackScheme: String, onResult: (String?, String?) -> Unit)
}

/**
 * Copias en Google Drive, igual que en Android: carpeta oculta *appDataFolder* (ámbito `drive.appdata`, no sensible), solo copias
 * cifradas con la contraseña de recuperación. Como el proyecto de Google es el mismo, el iPhone ve también las copias que subió Android.
 * El inicio de sesión usa OAuth con PKCE (cliente de tipo iOS, sin secreto). Nunca se guarda la contraseña de Google.
 */
object GoogleDrive {
    /** ID de cliente OAuth de tipo iOS del proyecto `allthis-516813` (es público; no es un secreto). Vacío = sin configurar. */
    const val CLIENT_ID = ""
    const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    private const val AUTH = "https://accounts.google.com/o/oauth2/v2/auth"
    const val TOKEN = "https://oauth2.googleapis.com/token"
    const val API = "https://www.googleapis.com/drive/v3"
    const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
    const val KEEP = 5
    val ANDROID_NAME = Regex("^AllThis-copia-\\d{8}-\\d{6}\\.allthis$")
    val IPHONE_NAME = Regex("^AllThis-iPhone-\\d{8}-\\d{6}\\.allthis$")

    fun configured(clientId: String = CLIENT_ID) = clientId.isNotBlank()
    fun scheme(clientId: String) = "com.googleusercontent.apps." + clientId.removeSuffix(".apps.googleusercontent.com")
    fun redirectUri(clientId: String) = "${scheme(clientId)}:/oauth2redirect"

    fun base64Url(b: ByteArray): String {
        val abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val sb = StringBuilder()
        var i = 0
        while (i < b.size) {
            val n = ((b[i].toInt() and 0xff) shl 16) or ((if (i + 1 < b.size) b[i + 1].toInt() and 0xff else 0) shl 8) or (if (i + 2 < b.size) b[i + 2].toInt() and 0xff else 0)
            sb.append(abc[(n ushr 18) and 63]).append(abc[(n ushr 12) and 63])
            if (i + 1 < b.size) sb.append(abc[(n ushr 6) and 63])
            if (i + 2 < b.size) sb.append(abc[n and 63])
            i += 3
        }
        return sb.toString()
    }

    /** RFC 7636: code_challenge = BASE64URL(SHA-256(verifier)). */
    fun challenge(verifier: String) = base64Url(Sha256.digest(verifier.encodeToByteArray()))

    fun authUrl(clientId: String, verifier: String, state: String): String =
        "$AUTH?client_id=${clientId.encodeUrl()}&redirect_uri=${redirectUri(clientId).encodeUrl()}&response_type=code" +
            "&scope=${SCOPE.encodeUrl()}&code_challenge=${challenge(verifier)}&code_challenge_method=S256&state=$state"

    /** El código de la URL de vuelta, si el «state» coincide. */
    fun codeFrom(callback: String, state: String): String? {
        val q = callback.substringAfter('?', "").split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
        if (q["state"] != state) return null
        return q["code"]?.let(::decodeUrl)
    }

    fun decodeUrl(s: String): String {
        val out = ArrayList<Byte>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '%' && i + 2 < s.length) { out += s.substring(i + 1, i + 3).toInt(16).toByte(); i += 3 }
            else { (if (c == '+') " " else c.toString()).encodeToByteArray().forEach { out += it }; i++ }
        }
        return out.toByteArray().decodeToString()
    }

    @Serializable
    data class Tokens(val access: String, val refresh: String, val expiresAt: Long)

    /** Respuesta del servidor de tokens. Al renovar no viene «refresh_token»: se conserva el anterior. */
    fun parseTokens(json: String, now: Long, oldRefresh: String? = null): Tokens? = runCatching {
        val o = Json.parseToJsonElement(json).jsonObject
        val access = o["access_token"]!!.jsonPrimitive.content
        val refresh = o["refresh_token"]?.jsonPrimitive?.contentOrNull ?: oldRefresh!!
        val secs = o["expires_in"]?.jsonPrimitive?.longOrNull ?: 3600
        Tokens(access, refresh, now + (secs - 60) * 1000)
    }.getOrNull()

    data class DriveFile(val id: String, val name: String, val size: Long, val modified: String) {
        val fromAndroid get() = ANDROID_NAME.matches(name)
        /** «7 dic 2026 21:30» a partir del nombre (…-AAAAMMDD-HHMMSS.allthis). */
        val label: String get() {
            val m = Regex("(\\d{4})(\\d{2})(\\d{2})-(\\d{2})(\\d{2})").find(name) ?: return name
            val (y, mo, d, h, mi) = m.destructured
            return "${Format.date("$y-$mo-$d")} $h:$mi"
        }
    }

    fun parseList(json: String): List<DriveFile> = runCatching {
        Json.parseToJsonElement(json).jsonObject["files"]!!.jsonArray.map {
            val o = it.jsonObject
            DriveFile(o["id"]!!.jsonPrimitive.content, o["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                o["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0, o["modifiedTime"]?.jsonPrimitive?.contentOrNull.orEmpty())
        }.filter { ANDROID_NAME.matches(it.name) || IPHONE_NAME.matches(it.name) }.sortedByDescending { it.name.takeLast(22) }
    }.getOrDefault(emptyList())

    fun backupName(now: Long): String {
        val t = Time.local(now)
        fun p(n: Int) = n.toString().padStart(2, '0')
        return "AllThis-iPhone-${t.year}${p(t.month.ordinal + 1)}${p(t.day)}-${p(t.hour)}${p(t.minute)}${p(t.second)}.allthis"
    }

    /** Cuerpo multipart/related: metadatos (nombre y carpeta appDataFolder) + el archivo cifrado. */
    fun multipart(name: String, bytes: ByteArray, boundary: String): ByteArray {
        val meta = """{"name":"$name","parents":["appDataFolder"]}"""
        val head = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n--$boundary\r\nContent-Type: application/octet-stream\r\n\r\n"
        return head.encodeToByteArray() + bytes + "\r\n--$boundary--\r\n".encodeToByteArray()
    }

    /** Qué copias del iPhone sobran (se guardan las [KEEP] más recientes; las de Android no se tocan nunca). */
    fun toDelete(files: List<DriveFile>): List<DriveFile> = files.filter { IPHONE_NAME.matches(it.name) }.sortedByDescending { it.name }.drop(KEEP)
}

/**
 * Copia descifrada: o de Android (ZIP con data.json) o del iPhone: JSON de [AppData] (copias antiguas y las de Drive de antes) o
 * ZIP con `iphone.json` y sus archivos ([IPhoneBackup]). [files]: ruta relativa → bytes, ya comprobados con su SHA-256.
 */
sealed interface OpenedBackup {
    class Android(val result: AndroidImport.Result) : OpenedBackup
    class IPhone(val json: String, val files: Map<String, ByteArray> = emptyMap(), val createdAt: Long = 0, val skipped: Int = 0) : OpenedBackup
}
