package com.allthis.ios.data

import kotlinx.serialization.json.Json

/**
 * Sesión con Google Drive del iPhone. Los tokens se guardan en un archivo propio de la app (protegido y cifrado por iOS mientras el
 * iPhone está bloqueado); nunca la contraseña de Google. Todas las respuestas llegan en el hilo principal.
 */
class DriveSync(private val clientId: String = GoogleDrive.CLIENT_ID, private val now: () -> Long = { Store.now() }) {
    private val json = Json { ignoreUnknownKeys = true }
    private var tokens: GoogleDrive.Tokens? = LocalFiles.read(FILE)?.let { runCatching { json.decodeFromString(GoogleDrive.Tokens.serializer(), it) }.getOrNull() }

    val configured get() = GoogleDrive.configured(clientId)
    val connected get() = tokens != null

    /** Abre el inicio de sesión de Google (pantalla segura de iOS) y guarda el permiso para la carpeta privada de la app. */
    fun connect(done: (String?) -> Unit) {
        if (!configured) return done("Falta configurar el cliente de Google para iPhone.")
        val verifier = GoogleDrive.base64Url(SecureBytes.next(48))
        val state = GoogleDrive.base64Url(SecureBytes.next(12))
        WebAuth.start(GoogleDrive.authUrl(clientId, verifier, state), GoogleDrive.scheme(clientId)) { callback, err ->
            if (callback == null) return@start done(err ?: "Inicio de sesión cancelado.")
            val code = GoogleDrive.codeFrom(callback, state) ?: return@start done(if ("error=" in callback) "Google no ha dado permiso." else "Respuesta de Google no válida.")
            val body = "code=${code.encodeUrl()}&client_id=${clientId.encodeUrl()}&code_verifier=$verifier&grant_type=authorization_code&redirect_uri=${GoogleDrive.redirectUri(clientId).encodeUrl()}"
            Http.request("POST", GoogleDrive.TOKEN, mapOf("Content-Type" to "application/x-www-form-urlencoded"), body.encodeToByteArray()) { status, resp ->
                val t = if (status == 200) resp?.decodeToString()?.let { GoogleDrive.parseTokens(it, now()) } else null
                if (t == null) return@request done(if (status == 0) "Sin conexión con Google." else "Google rechazó el inicio de sesión ($status).")
                save(t); done(null)
            }
        }
    }

    /** Olvida el permiso en este iPhone (y lo revoca en Google si hay conexión). Las copias de Drive no se tocan. */
    fun disconnect() {
        tokens?.let { t -> Http.request("POST", "https://oauth2.googleapis.com/revoke?token=${t.refresh.encodeUrl()}", emptyMap(), null) { _, _ -> } }
        tokens = null
        LocalFiles.write(FILE, "")
    }

    fun list(done: (List<GoogleDrive.DriveFile>?, String?) -> Unit) = withToken(done) { access ->
        val url = "${GoogleDrive.API}/files?spaces=appDataFolder&pageSize=100&fields=${"files(id,name,size,modifiedTime)".encodeUrl()}"
        Http.request("GET", url, auth(access), null) { s, b -> if (s == 200 && b != null) done(GoogleDrive.parseList(b.decodeToString()), null) else done(null, problem(s)) }
    }

    /** Sube una copia ya cifrada y borra las copias del iPhone que sobran (nunca las de Android). */
    fun upload(encrypted: ByteArray, done: (String?) -> Unit) = withToken({ _: Unit?, e -> done(e) }) { access ->
        val boundary = "allthis-" + GoogleDrive.base64Url(SecureBytes.next(9))
        val name = GoogleDrive.backupName(now())
        Http.request("POST", "${GoogleDrive.UPLOAD}/files?uploadType=multipart&fields=id", auth(access) + ("Content-Type" to "multipart/related; boundary=$boundary"),
            GoogleDrive.multipart(name, encrypted, boundary)) { s, _ ->
            if (s !in 200..299) return@request done(problem(s))
            list { files, _ ->
                GoogleDrive.toDelete(files.orEmpty()).forEach { f -> Http.request("DELETE", "${GoogleDrive.API}/files/${f.id}", auth(access), null) { _, _ -> } }
                done(null)
            }
        }
    }

    fun download(file: GoogleDrive.DriveFile, done: (ByteArray?, String?) -> Unit) = withToken(done) { access ->
        Http.request("GET", "${GoogleDrive.API}/files/${file.id}?alt=media", auth(access), null) { s, b -> if (s == 200 && b != null) done(b, null) else done(null, problem(s)) }
    }

    private fun auth(access: String) = mapOf("Authorization" to "Bearer $access")

    private fun problem(status: Int) = when (status) {
        0 -> "Sin conexión con Google Drive."
        401, 403 -> "Google ha retirado el permiso. Vuelve a conectar."
        404 -> "La copia ya no está en Google Drive."
        else -> "Google Drive respondió con un error ($status)."
    }

    /** Llama a [block] con un token válido, renovándolo si ha caducado. */
    private fun <T> withToken(done: (T?, String?) -> Unit, block: (String) -> Unit) {
        val t = tokens ?: return done(null, "Conecta primero con Google.")
        if (t.expiresAt > now()) return block(t.access)
        val body = "client_id=${clientId.encodeUrl()}&refresh_token=${t.refresh.encodeUrl()}&grant_type=refresh_token"
        Http.request("POST", GoogleDrive.TOKEN, mapOf("Content-Type" to "application/x-www-form-urlencoded"), body.encodeToByteArray()) { s, b ->
            val n = if (s == 200) b?.decodeToString()?.let { GoogleDrive.parseTokens(it, now(), t.refresh) } else null
            when {
                n != null -> { save(n); block(n.access) }
                s == 400 || s == 401 -> { tokens = null; LocalFiles.write(FILE, ""); done(null, "El permiso de Google ha caducado. Vuelve a conectar.") }
                else -> done(null, problem(s))
            }
        }
    }

    private fun save(t: GoogleDrive.Tokens) { tokens = t; LocalFiles.write(FILE, json.encodeToString(GoogleDrive.Tokens.serializer(), t)) }

    companion object { const val FILE = "google-drive.json" }
}
