package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Estado de la conexión con Drive en este iPhone (10-dic, plan 3.4). Va en un archivo local, nunca en [AppData] ni en las copias:
 * describe esta instalación. Nada secreto: los tokens van en el Llavero ([SecretStore]).
 */
@Serializable
data class DriveState(
    /** Correo de la cuenta conectada (lo da Google con el mismo permiso), solo para enseñarlo. */
    val email: String = "",
    /** Google retiró el permiso o caducó: hace falta «Volver a conectar». */
    val reconnect: Boolean = false,
    /** Último problema, ya explicado para la persona (sin datos). */
    val lastError: String = "",
    /** Última copia subida bien (ms). */
    val lastUploadAt: Long = 0,
    /** Subida a medias que se retoma al abrir la app. */
    val pending: DrivePending? = null,
)

/**
 * Una subida reanudable a medias: la sesión de Google (válida una semana), qué archivo y cuánto mide. [source] es la copia
 * «congelada» para la subida ([DriveSync.uploadPath], un segundo nombre del mismo archivo), no `ultima.allthis`, que puede cambiar
 * entre dos trozos; [fingerprint] es su huella (tamaño y SHA-256 del principio y del final): si no coincide al seguir, la subida se
 * olvida en vez de mandar a Google trozos de dos copias distintas (revisión del 10-dic). Las subidas a medias de antes, sin huella,
 * no se siguen.
 */
@Serializable
data class DrivePending(val session: String, val name: String, val source: String, val total: Long, val startedAt: Long, val keep: Int = GoogleDrive.KEEP,
    val fingerprint: String = "")

/**
 * Sesión con Google Drive del iPhone. Los tokens se guardan en el Llavero (desde el 10-dic; antes en `google-drive.json`, que se
 * migra sin perder nada) y nunca la contraseña de Google. Todas las respuestas llegan en el hilo principal.
 */
class DriveSync(private val clientId: String = GoogleDrive.CLIENT_ID, private val now: () -> Long = { Store.now() }) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private var tokens: GoogleDrive.Tokens? = loadTokens()

    val configured get() = GoogleDrive.configured(clientId)
    val connected get() = tokens != null

    /** Estado guardado (correo, «volver a conectar», subida a medias). */
    var state: DriveState = readState(); private set

    private fun readState(): DriveState =
        runCatching { LocalFiles.read(STATE)?.takeIf { it.isNotBlank() }?.let { json.decodeFromString(DriveState.serializer(), it) } }.getOrNull() ?: DriveState()

    private fun saveState(s: DriveState) { state = s; runCatching { LocalFiles.write(STATE, json.encodeToString(DriveState.serializer(), s)) } }

    /**
     * Tokens del Llavero. Si aún están en el archivo antiguo, se pasan al Llavero y solo entonces se vacía el archivo: si el Llavero
     * no deja guardarlos, se siguen usando desde el archivo (no se pierde la conexión).
     */
    private fun loadTokens(): GoogleDrive.Tokens? {
        SecretKeys.loadText(SecretKeys.DRIVE, ACCOUNT)?.let { t -> runCatching { json.decodeFromString(GoogleDrive.Tokens.serializer(), t) }.getOrNull()?.let { return it } }
        val old = runCatching { LocalFiles.read(FILE) }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
        val t = runCatching { json.decodeFromString(GoogleDrive.Tokens.serializer(), old) }.getOrNull() ?: return null
        if (SecretKeys.saveText(SecretKeys.DRIVE, ACCOUNT, old) == null) { runCatching { LocalFiles.write(FILE, "") }; TechLog.event("drive", "migrado-llavero") }
        return t
    }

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
                save(t)
                saveState(this.state.copy(reconnect = false, lastError = ""))
                TechLog.event("drive", "conectado")
                // El correo, solo para enseñarlo; si falla, no pasa nada.
                Http.request("GET", GoogleDrive.ABOUT, auth(t.access), null) { s, b ->
                    val email = if (s == 200) b?.decodeToString()?.let(GoogleDrive::emailFrom) else null
                    if (email != null) saveState(this.state.copy(email = email))
                    done(null)
                }
            }
        }
    }

    /** Olvida el permiso en este iPhone (y lo revoca en Google si hay conexión). Las copias de Drive no se tocan. */
    fun disconnect() {
        tokens?.let { t -> Http.request("POST", "https://oauth2.googleapis.com/revoke?token=${t.refresh.encodeUrl()}", emptyMap(), null) { _, _ -> } }
        tokens = null
        runCatching { SecretStore.delete(SecretKeys.DRIVE, ACCOUNT) }
        runCatching { LocalFiles.write(FILE, "") }
        forgetPending(null)
        saveState(DriveState(lastUploadAt = state.lastUploadAt))
    }

    fun list(done: (List<GoogleDrive.DriveFile>?, String?) -> Unit) = withToken(done) { access ->
        val url = "${GoogleDrive.API}/files?spaces=appDataFolder&pageSize=100&fields=${"files(id,name,size,modifiedTime)".encodeUrl()}"
        Http.request("GET", url, auth(access), null) { s, b -> if (s == 200 && b != null) done(GoogleDrive.parseList(b.decodeToString()), null) else done(null, problem(s)) }
    }

    /** Sube una copia ya cifrada (en memoria, de una vez) y borra las copias del iPhone que sobran (nunca las de Android). */
    fun upload(encrypted: ByteArray, keep: Int = GoogleDrive.KEEP, done: (String?) -> Unit) = withToken({ _: Unit?, e -> done(e) }) { access ->
        val boundary = "allthis-" + GoogleDrive.base64Url(SecureBytes.next(9))
        val name = GoogleDrive.backupName(now())
        Http.request("POST", "${GoogleDrive.UPLOAD}/files?uploadType=multipart&fields=id", auth(access) + ("Content-Type" to "multipart/related; boundary=$boundary"),
            GoogleDrive.multipart(name, encrypted, boundary)) { s, _ ->
            if (s !in 200..299) return@request done(problem(s))
            saveState(state.copy(lastUploadAt = now(), lastError = ""))
            rotate(access, keep) { done(null) }
        }
    }

    /**
     * Sube por trozos (subida reanudable de Google) el archivo cifrado [source] (ruta absoluta). Si se corta (sin conexión, la app
     * se cierra), queda anotada y [resume] la sigue al volver a abrir la app. Al acabar, borra las copias del iPhone que pasan de
     * [keep]. [progress] recibe (enviados, total).
     */
    fun uploadFile(source: String, keep: Int, progress: (Long, Long) -> Unit = { _, _ -> }, done: (String?) -> Unit) {
        if (uploading) return done("Ya se está subiendo una copia a Google Drive.")
        if (runCatching { AppDisk.size(source) }.getOrNull() == null) return done("No se encuentra la copia que había que subir.")
        // La subida a medias de antes (si la hay) se abandona: Google borra sola la sesión sin terminar.
        forgetPending(null)
        // Se «congela» la copia con un segundo nombre: si mientras se sube se hace otra copia, ésta no cambia.
        val frozen = uploadPath()
        runCatching { AppDisk.delete(frozen) }
        if (!runCatching { BackupDisk.link(source, frozen) }.getOrDefault(false)) return done("No se pudo preparar la copia para subirla (¿falta espacio?).")
        val total = AppDisk.size(frozen) ?: return done("No se pudo preparar la copia para subirla.")
        val print = fingerprint(frozen, total) ?: run { runCatching { AppDisk.delete(frozen) }; return done("No se pudo leer la copia para subirla.") }
        uploading = true
        val finish: (String?) -> Unit = { e -> uploading = false; if (state.pending == null) runCatching { AppDisk.delete(frozen) }; done(e) }
        withToken({ _: Unit?, e -> finish(e) }) { access ->
            val name = GoogleDrive.backupName(now())
            val headers = auth(access) + mapOf("Content-Type" to "application/json; charset=UTF-8", "X-Upload-Content-Type" to "application/octet-stream",
                "X-Upload-Content-Length" to total.toString())
            Http.requestFull("POST", GoogleDrive.RESUMABLE, headers, GoogleDrive.resumableMeta(name).encodeToByteArray()) { r ->
                val session = r.headers["location"]
                if (r.status !in 200..299 || session.isNullOrBlank()) { fail(r.status); return@requestFull finish(problem(r.status)) }
                val p = DrivePending(session, name, frozen, total, now(), keep.coerceIn(GoogleDrive.keepRange), print)
                saveState(state.copy(pending = p))
                TechLog.event("drive", "subida-inicio")
                send(p, 0, progress, finish)
            }
        }
    }

    /** ¿Hay una subida a medias? */
    val hasPending get() = state.pending != null

    /** Hay una subida en marcha ahora mismo (no se empieza otra ni se retoma a la vez). Solo se usa en el hilo principal. */
    var uploading = false; private set

    /** Olvida la subida a medias y borra su copia congelada (es un segundo nombre de una copia de AllThis, no un archivo de la persona). */
    private fun forgetPending(event: String?) {
        val p = state.pending ?: return
        saveState(state.copy(pending = null))
        if (p.source == uploadPath()) runCatching { AppDisk.delete(p.source) }
        event?.let { TechLog.event("drive", it) }
    }

    /**
     * Retoma la subida a medias: pregunta a Google cuánto tiene (`Content-Range: bytes * /total`) y sigue desde ahí. Si la sesión
     * caducó (una semana) o el archivo ya no es el mismo (tamaño y huella), la olvida (la copia local sigue ahí y la próxima copia
     * vuelve a subirse entera).
     */
    fun resume(progress: (Long, Long) -> Unit = { _, _ -> }, done: (String?) -> Unit) {
        val p = state.pending ?: return done(null)
        if (uploading) return done("Ya se está subiendo una copia a Google Drive.")
        val size = runCatching { AppDisk.size(p.source) }.getOrNull()
        if (now() - p.startedAt > SESSION_MS || size != p.total || p.fingerprint.isBlank() || fingerprint(p.source, p.total) != p.fingerprint) {
            forgetPending("subida-olvidada")
            return done("La subida que quedó a medias ya no se puede seguir. La próxima copia se subirá entera.")
        }
        uploading = true
        val finish: (String?) -> Unit = { e -> uploading = false; done(e) }
        resumeChecked(p, progress, finish)
    }

    private fun resumeChecked(p: DrivePending, progress: (Long, Long) -> Unit, done: (String?) -> Unit) {
        withToken({ _: Unit?, e -> done(e) }) { _ ->
            Http.requestFull("PUT", p.session, mapOf("Content-Range" to "bytes */${p.total}", "Content-Length" to "0"), ByteArray(0)) { r ->
                when (r.status) {
                    200, 201 -> finished(p, done)
                    308 -> {
                        val from = GoogleDrive.receivedFrom(r.headers["range"])
                        if (from == null) { forgetPending(null); done("Google respondió algo inesperado. La próxima copia se subirá entera.") }
                        else send(p, from, progress, done)
                    }
                    404, 410 -> { forgetPending(null); done("La subida que quedó a medias ha caducado en Google. La próxima copia se subirá entera.") }
                    else -> { fail(r.status); done(problem(r.status)) }
                }
            }
        }
    }

    /** Manda el trozo que empieza en [from] y sigue hasta el final (o hasta que algo falle; entonces queda a medias). */
    private fun send(p: DrivePending, from: Long, progress: (Long, Long) -> Unit, done: (String?) -> Unit) {
        progress(from, p.total)
        if (from >= p.total && p.total > 0) return finished(p, done)
        val len = minOf(GoogleDrive.CHUNK.toLong(), p.total - from).toInt()
        val chunk = runCatching { AppDisk.read(p.source, from, len) }.getOrNull()
        if (chunk == null || chunk.size != len) return done("No se pudo leer la copia para subirla. Se intentará otra vez.")
        Http.requestFull("PUT", p.session, mapOf("Content-Range" to GoogleDrive.contentRange(from, len, p.total), "Content-Length" to len.toString()), chunk) { r ->
            when (r.status) {
                200, 201 -> finished(p, done)
                308 -> {
                    val next = GoogleDrive.receivedFrom(r.headers["range"])
                    when {
                        next == null -> { forgetPending(null); done("Google respondió algo inesperado. La próxima copia se subirá entera.") }
                        // Sin avance: no se insiste en bucle; queda a medias y se sigue al volver a abrir AllThis.
                        next <= from -> { TechLog.event("drive", "subida-sin-avance"); done("Se cortó la subida a Google Drive. Se seguirá al volver a abrir AllThis.") }
                        else -> send(p, next, progress, done)
                    }
                }
                404, 410 -> { forgetPending(null); done("La sesión de subida ha caducado. La próxima copia se subirá entera.") }
                0, in 500..599 -> { TechLog.event("drive", "subida-cortada"); done("Se cortó la subida a Google Drive. Se seguirá al volver a abrir AllThis.") }
                else -> { forgetPending(null); fail(r.status); done(problem(r.status)) }
            }
        }
    }

    private fun finished(p: DrivePending, done: (String?) -> Unit) {
        saveState(state.copy(pending = null, lastUploadAt = now(), lastError = "", reconnect = false))
        if (p.source == uploadPath()) runCatching { AppDisk.delete(p.source) }
        TechLog.event("drive", "subida-ok")
        val t = tokens ?: return done(null)
        rotate(t.access, p.keep) { done(null) }
    }

    /** Borra (en Drive) las copias del iPhone que pasan de [keep]. Las de Android nunca. Si algo falla, no pasa nada. */
    private fun rotate(access: String, keep: Int, then: () -> Unit) {
        list { files, _ ->
            GoogleDrive.toDelete(files.orEmpty(), keep).forEach { f -> Http.request("DELETE", "${GoogleDrive.API}/files/${f.id}", auth(access), null) { _, _ -> } }
            then()
        }
    }

    private fun fail(status: Int) {
        val reconnect = status == 401 || status == 403
        saveState(state.copy(lastError = problem(status), reconnect = state.reconnect || reconnect))
    }

    /** Descarga entera en memoria (solo para copias pequeñas; la tarjeta de Drive usa [downloadTo]). */
    fun download(file: GoogleDrive.DriveFile, done: (ByteArray?, String?) -> Unit) = withToken(done) { access ->
        Http.request("GET", "${GoogleDrive.API}/files/${file.id}?alt=media", auth(access), null) { s, b -> if (s == 200 && b != null) done(b, null) else done(null, problem(s)) }
    }

    /**
     * Descarga [file] a [dest] (ruta absoluta) por trozos de 8 MB con `Range` (descarga parcial de Google: 206), sin tenerla entera en
     * memoria: así se restauran también las copias grandes que sube la copia automática (revisión del 10-dic). [done] recibe null si
     * ha ido bien o el motivo; si falla, no queda nada en [dest].
     */
    fun downloadTo(file: GoogleDrive.DriveFile, dest: String, progress: (Long, Long) -> Unit = { _, _ -> }, done: (String?) -> Unit) {
        if (!BackupDisk.startFile(dest)) return done("No se pudo preparar la descarga (¿falta espacio?).")
        val fail: (String) -> Unit = { e -> runCatching { AppDisk.delete(dest) }; done(e) }
        val url = "${GoogleDrive.API}/files/${file.id}?alt=media"
        fun next(from: Long) {
            withToken({ _: Unit?, e -> fail(e ?: problem(0)) }) { access ->
                val to = from + GoogleDrive.CHUNK - 1
                Http.requestFull("GET", url, auth(access) + ("Range" to "bytes=$from-$to"), null) { r ->
                    val body = r.body
                    when {
                        // 200: Google manda el archivo entero (pasa con los pequeños); solo vale si se pidió desde el principio.
                        r.status == 200 && from == 0L && body != null -> {
                            if (!BackupDisk.append(dest, body)) return@requestFull fail("No se pudo guardar la copia descargada (¿falta espacio?).")
                            progress(body.size.toLong(), body.size.toLong()); done(null)
                        }
                        r.status == 206 && body != null && body.isNotEmpty() -> {
                            if (!BackupDisk.append(dest, body)) return@requestFull fail("No se pudo guardar la copia descargada (¿falta espacio?).")
                            val got = from + body.size
                            val total = GoogleDrive.rangeTotal(r.headers["content-range"]) ?: file.size.takeIf { it > 0 }
                            progress(got, total ?: got)
                            if (total == null || got >= total) done(null) else next(got)
                        }
                        // 416: se pidió más allá del final (el tamaño era múltiplo exacto del trozo): ya está todo.
                        r.status == 416 && from > 0 -> done(null)
                        else -> fail(problem(r.status))
                    }
                }
            }
        }
        next(0)
    }

    /** Copia «congelada» que se sube a Drive (un segundo nombre de la copia; se quita al acabar o al olvidar la subida). */
    fun uploadPath(): String = "${AppDisk.documents()}/${AutoBackupRunner.DIR}/$UPLOAD_NAME"

    /** Huella de un archivo para saber que es el mismo al seguir una subida: tamaño y SHA-256 del primer y del último trozo de 64 KB. */
    internal fun fingerprint(path: String, total: Long): String? {
        val n = minOf(64L * 1024, total).toInt()
        val head = runCatching { AppDisk.read(path, 0, n) }.getOrNull() ?: return null
        val tail = runCatching { AppDisk.read(path, total - n, n) }.getOrNull() ?: return null
        if (head.size != n || tail.size != n) return null
        return "$total:" + Docs.hex(Sha256.digest(head + tail))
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
        val t = tokens ?: return done(null, if (state.reconnect) "El permiso de Google ha caducado. Vuelve a conectar." else "Conecta primero con Google.")
        if (t.expiresAt > now()) return block(t.access)
        val body = "client_id=${clientId.encodeUrl()}&refresh_token=${t.refresh.encodeUrl()}&grant_type=refresh_token"
        Http.request("POST", GoogleDrive.TOKEN, mapOf("Content-Type" to "application/x-www-form-urlencoded"), body.encodeToByteArray()) { s, b ->
            val n = if (s == 200) b?.decodeToString()?.let { GoogleDrive.parseTokens(it, now(), t.refresh) } else null
            when {
                n != null -> { save(n); block(n.access) }
                s == 400 || s == 401 -> {
                    // El permiso ya no vale: se olvida aquí y la tarjeta ofrece «Volver a conectar» (las copias de Drive siguen ahí).
                    tokens = null
                    runCatching { SecretStore.delete(SecretKeys.DRIVE, ACCOUNT) }; runCatching { LocalFiles.write(FILE, "") }
                    saveState(state.copy(reconnect = true, lastError = "El permiso de Google ha caducado. Vuelve a conectar."))
                    TechLog.event("drive", "volver-a-conectar")
                    done(null, "El permiso de Google ha caducado. Vuelve a conectar.")
                }
                else -> done(null, problem(s))
            }
        }
    }

    private fun save(t: GoogleDrive.Tokens) {
        tokens = t
        val text = json.encodeToString(GoogleDrive.Tokens.serializer(), t)
        // En el Llavero (solo este iPhone). Si el Llavero no deja, en el archivo protegido de siempre, para no perder la conexión.
        if (SecretKeys.saveText(SecretKeys.DRIVE, ACCOUNT, text) == null) runCatching { LocalFiles.write(FILE, "") }
        else runCatching { LocalFiles.write(FILE, text) }
    }

    companion object {
        /** Archivo antiguo de los tokens (hasta el 10-dic). Hoy solo se usa si el Llavero no deja guardar. */
        const val FILE = "google-drive.json"
        /** Estado de la conexión (sin secretos). */
        const val STATE = "google-drive-estado.json"
        internal const val ACCOUNT = "tokens"
        /** Google guarda la sesión de subida una semana; se da por caducada un poco antes. */
        internal const val SESSION_MS = 6L * 24 * 3600 * 1000
        /** Nombre de la copia congelada para la subida, en Documents/Copias. */
        internal const val UPLOAD_NAME = "subiendo-a-drive.allthis"

        private var instance: DriveSync? = null
        /** La sesión de la app (la tarjeta de Drive y la copia automática comparten tokens y estado). */
        fun shared(): DriveSync = instance ?: DriveSync().also { instance = it }
        internal fun resetShared() { instance = null }
    }
}
