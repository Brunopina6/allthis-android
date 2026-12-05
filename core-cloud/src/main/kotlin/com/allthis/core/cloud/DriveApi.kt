package com.allthis.core.cloud

import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant

/** Petición HTTP mínima. El token nunca se escribe en registros. */
class HttpReq(
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val bodyLength: Long = -1,
    val writeBody: ((OutputStream) -> Unit)? = null,
    /** Si se indica y la respuesta es 2xx, el cuerpo se copia aquí (descargas) en lugar de leerse como texto. */
    val sink: OutputStream? = null,
)

class HttpRes(val code: Int, val location: String?, val text: String)

fun interface DriveHttp { fun send(req: HttpReq): HttpRes }

/** Error de Drive con un mensaje para el usuario. [authExpired]: hay que pedir otro token. */
class DriveException(message: String, val code: Int = 0, val authExpired: Boolean = false, cause: Throwable? = null) : Exception(message, cause)

/** Una copia guardada en la carpeta privada de AllThis en Drive. */
data class CloudFile(val id: String, val name: String, val sizeBytes: Long, val createdAt: Long, val appVersion: String)

/**
 * Google Drive API v3 limitada a la carpeta oculta *appDataFolder* (ámbito `drive.appdata`, no sensible):
 * solo AllThis puede ver esos archivos; ni otras apps ni el propio usuario los ven en drive.google.com.
 * Solo se suben copias `.allthis` ya cifradas con la contraseña de recuperación.
 */
class DriveApi(private val http: DriveHttp, private val token: () -> String) {
    companion object {
        const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
        private const val BASE = "https://www.googleapis.com/drive/v3"
        private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
        private const val FIELDS = "id,name,size,modifiedTime,appProperties"
        val NAME = Regex("^AllThis-copia-\\d{8}-\\d{6}\\.allthis$")

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

        internal fun parseFile(o: JSONObject): CloudFile {
            val props = o.optJSONObject("appProperties")
            val modified = o.optString("modifiedTime").takeIf { it.isNotEmpty() }?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L
            return CloudFile(
                id = o.getString("id"),
                name = o.optString("name"),
                sizeBytes = o.optString("size").toLongOrNull() ?: 0L,
                createdAt = props?.optString("createdAt")?.toLongOrNull() ?: modified,
                appVersion = props?.optString("appVersion").orEmpty(),
            )
        }

        /** Copias que sobran al conservar las [keep] más recientes (solo las de AllThis, por su nombre). */
        fun toDelete(files: List<CloudFile>, keep: Int): List<CloudFile> =
            files.filter { NAME.matches(it.name) }.sortedByDescending { it.createdAt }.drop(keep.coerceAtLeast(1))
    }

    private fun auth() = mapOf("Authorization" to "Bearer ${token()}")

    private fun check(res: HttpRes, what: String): HttpRes {
        if (res.code in 200..299) return res
        val reason = runCatching { JSONObject(res.text).getJSONObject("error").getJSONArray("errors").getJSONObject(0).optString("reason") }.getOrNull().orEmpty()
        throw when {
            res.code == 401 -> DriveException("Google ha cerrado la sesión. Vuelve a conectar Google Drive", res.code, authExpired = true)
            reason == "storageQuotaExceeded" -> DriveException("Tu Google Drive está lleno: libera espacio para guardar la copia", res.code)
            res.code == 403 && reason == "insufficientPermissions" -> DriveException("Falta el permiso de Drive. Vuelve a conectar Google Drive", res.code, authExpired = true)
            res.code == 403 && (reason == "accessNotConfigured" || reason == "SERVICE_DISABLED") ->
                DriveException("Google Drive API no está activada en el proyecto de Google Cloud de AllThis", res.code)
            res.code == 404 -> DriveException("Esa copia ya no está en Google Drive", res.code)
            res.code == 429 || res.code >= 500 -> DriveException("Google Drive no responde ahora; se reintentará más tarde", res.code)
            else -> DriveException("Google Drive no ha podido $what (error ${res.code})", res.code)
        }
    }

    /** Copias de AllThis guardadas en Drive, de la más reciente a la más antigua. */
    fun list(): List<CloudFile> {
        val out = mutableListOf<CloudFile>()
        var page: String? = null
        do {
            val url = "$BASE/files?spaces=appDataFolder&pageSize=100&fields=${enc("nextPageToken,files($FIELDS)")}" +
                (page?.let { "&pageToken=${enc(it)}" } ?: "")
            val json = JSONObject(check(http.send(HttpReq("GET", url, auth())), "leer tus copias").text)
            val arr = json.optJSONArray("files")
            if (arr != null) for (i in 0 until arr.length()) out += parseFile(arr.getJSONObject(i))
            page = json.optString("nextPageToken").takeIf { it.isNotEmpty() }
        } while (page != null)
        return out.filter { NAME.matches(it.name) }.sortedByDescending { it.createdAt }
    }

    /** Subida reanudable (sirve para copias grandes): primero los metadatos, luego el contenido. */
    fun upload(name: String, createdAt: Long, appVersion: String, length: Long, source: () -> InputStream): CloudFile {
        val meta = JSONObject()
            .put("name", name)
            .put("parents", org.json.JSONArray().put("appDataFolder"))
            .put("appProperties", JSONObject().put("createdAt", createdAt.toString()).put("appVersion", appVersion))
            .toString().toByteArray()
        val start = check(
            http.send(
                HttpReq(
                    "POST", "$UPLOAD/files?uploadType=resumable&fields=${enc(FIELDS)}",
                    auth() + mapOf(
                        "Content-Type" to "application/json; charset=UTF-8",
                        "X-Upload-Content-Type" to "application/octet-stream",
                        "X-Upload-Content-Length" to length.toString(),
                    ),
                    meta.size.toLong(), { it.write(meta) },
                ),
            ),
            "empezar la subida",
        )
        val session = start.location ?: throw DriveException("Google Drive no ha aceptado la subida")
        val done = check(
            http.send(
                HttpReq("PUT", session, auth() + mapOf("Content-Type" to "application/octet-stream"), length, { o -> source().use { it.copyTo(o, 64 * 1024) } }),
            ),
            "guardar la copia",
        )
        return parseFile(JSONObject(done.text))
    }

    fun download(id: String, sink: OutputStream) {
        check(http.send(HttpReq("GET", "$BASE/files/${enc(id)}?alt=media", auth(), sink = sink)), "descargar la copia")
    }

    fun delete(id: String) {
        check(http.send(HttpReq("DELETE", "$BASE/files/${enc(id)}", auth())), "borrar una copia antigua")
    }

    /** Correo de la cuenta conectada (solo para mostrarlo en Ajustes). */
    fun accountEmail(): String? = runCatching {
        JSONObject(check(http.send(HttpReq("GET", "$BASE/about?fields=${enc("user(emailAddress)")}", auth())), "leer la cuenta").text)
            .optJSONObject("user")?.optString("emailAddress")?.takeIf { it.isNotEmpty() }
    }.getOrNull()
}

/** Implementación real con HttpURLConnection (sin bibliotecas extra). */
object UrlConnectionHttp : DriveHttp {
    override fun send(req: HttpReq): HttpRes {
        val c = try {
            URL(req.url).openConnection() as HttpURLConnection
        } catch (e: IOException) { throw DriveException("Sin conexión con Google Drive", cause = e) }
        try {
            c.requestMethod = req.method
            c.connectTimeout = 30_000
            c.readTimeout = 120_000
            req.headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            req.writeBody?.let { w ->
                c.doOutput = true
                if (req.bodyLength >= 0) c.setFixedLengthStreamingMode(req.bodyLength) else c.setChunkedStreamingMode(64 * 1024)
                c.outputStream.use(w)
            } ?: run { if (req.method == "PUT" || req.method == "POST") { c.doOutput = true; c.setFixedLengthStreamingMode(0); c.outputStream.close() } }
            val code = c.responseCode
            val location = c.getHeaderField("Location")
            if (code in 200..299 && req.sink != null) {
                c.inputStream.use { it.copyTo(req.sink, 64 * 1024) }
                return HttpRes(code, location, "")
            }
            val stream = if (code >= 400) c.errorStream else c.inputStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            return HttpRes(code, location, text)
        } catch (e: DriveException) {
            throw e
        } catch (e: IOException) {
            throw DriveException("Sin conexión con Google Drive", cause = e)
        } finally {
            c.disconnect()
        }
    }
}
