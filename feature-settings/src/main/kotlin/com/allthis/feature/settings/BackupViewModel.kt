package com.allthis.feature.settings

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.backup.AutoBackup
import com.allthis.core.backup.BackupException
import com.allthis.core.backup.BackupKey
import com.allthis.core.backup.BackupManifest
import com.allthis.core.backup.BackupProgress
import com.allthis.core.backup.BackupSettings
import com.allthis.core.backup.BackupSettingsRepository
import com.allthis.core.backup.Backups
import com.allthis.core.backup.LocalBackupInfo
import com.allthis.core.cloud.CloudBackup
import com.allthis.core.cloud.CloudFile
import com.allthis.core.cloud.CloudSettings
import com.allthis.core.cloud.CloudSettingsRepository
import com.allthis.core.cloud.DriveAuth
import com.allthis.core.cloud.DriveException
import com.allthis.core.data.AllThisData
import com.allthis.core.security.PasswordPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

/** Origen de una restauración: archivo elegido por el usuario o la copia interna (recuperada por Android al reinstalar). */
sealed interface RestoreSource {
    data class Picked(val uri: Uri) : RestoreSource
    data class Local(val file: File) : RestoreSource
}

sealed interface RestoreState {
    data object Idle : RestoreState
    data class AskPassword(val source: RestoreSource, val error: String? = null) : RestoreState
    data object Verifying : RestoreState
    data class Confirm(val source: RestoreSource, val manifest: BackupManifest, val password: String, val replacesData: Boolean) : RestoreState
    data class Running(val progress: BackupProgress) : RestoreState
    data class Done(val manifest: BackupManifest, val safetyCopy: Boolean) : RestoreState
    data class Failed(val message: String) : RestoreState
}

class BackupViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    private val ctx = data.appContext
    private val repo = BackupSettingsRepository(ctx)
    private val engine = Backups.engine(data)

    val settings: StateFlow<BackupSettings> = repo.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BackupSettings())
    private val _hasPassword = MutableStateFlow(false)
    val hasPassword = _hasPassword.asStateFlow()
    private val _local = MutableStateFlow<LocalBackupInfo?>(null)
    val local = _local.asStateFlow()
    private val _canUndo = MutableStateFlow(false)
    val canUndo = _canUndo.asStateFlow()
    private val _busy = MutableStateFlow<String?>(null)
    val busy = _busy.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    private val _restore = MutableStateFlow<RestoreState>(RestoreState.Idle)
    val restore = _restore.asStateFlow()

    init { refresh() }

    fun refresh() = viewModelScope.launch(Dispatchers.IO) {
        _hasPassword.value = AutoBackup.hasPassword(data)
        _local.value = AutoBackup.latestLocal(ctx)
        _canUndo.value = engine.canUndo()
    }

    fun consumeMessage() { _message.value = null }

    /** null si se guardó; si no, el motivo. */
    fun setPassword(password: String, confirm: String): String? {
        PasswordPolicy.problem(password, confirm)?.let { return it }
        return runCatching { AutoBackup.setPassword(data, password) }.fold(
            onSuccess = { _hasPassword.value = true; _message.value = "Contraseña de recuperación guardada"; null },
            onFailure = { "No se pudo guardar de forma segura en este teléfono" },
        )
    }

    fun setAuto(v: Boolean) = viewModelScope.launch {
        if (v && !AutoBackup.hasPassword(data)) { _message.value = "Primero crea la contraseña de recuperación"; return@launch }
        repo.setAuto(v); reschedule()
    }
    fun setFrequency(days: Int) = viewModelScope.launch { repo.setFrequency(days); reschedule() }
    fun setWifiOnly(v: Boolean) = viewModelScope.launch { repo.setWifiOnly(v); reschedule() }
    fun setKeep(n: Int) = viewModelScope.launch { repo.setKeep(n) }
    private suspend fun reschedule() = AutoBackup.schedule(ctx, repo.current())

    fun setFolder(uri: Uri) = viewModelScope.launch {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val ok = runCatching { ctx.contentResolver.takePersistableUriPermission(uri, flags) }.isSuccess
        if (!ok) { _message.value = "Esa carpeta no permite guardar copias. Elige otra"; return@launch }
        val name = withContext(Dispatchers.IO) {
            runCatching {
                val doc = DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
                ctx.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull()
        }
        repo.setFolder(uri.toString(), name)
        _message.value = "Las copias también se guardarán en «${name ?: "la carpeta elegida"}»"
    }

    fun removeFolder() = viewModelScope.launch {
        settings.value.folderUri?.let { runCatching { ctx.contentResolver.releasePersistableUriPermission(Uri.parse(it), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } }
        repo.setFolder(null, null)
    }

    fun backupNow() = viewModelScope.launch {
        _busy.value = "Creando copia cifrada…"
        try {
            val size = AutoBackup.perform(data, engine, repo)
            _message.value = "Copia guardada (${com.allthis.core.designsystem.component.formatBytes(size)})"
        } catch (e: BackupException) {
            _message.value = e.message
        } finally { _busy.value = null; refresh() }
    }

    /** Exporta a un archivo elegido por el usuario (por ejemplo Google Drive desde el selector del sistema). */
    fun exportTo(uri: Uri?) = viewModelScope.launch {
        uri ?: return@launch
        val pwd = try { AutoBackup.readPassword(data) } catch (e: BackupException) { _message.value = e.message; return@launch }
            ?: run { _message.value = "Primero crea la contraseña de recuperación"; return@launch }
        _busy.value = "Exportando copia cifrada…"
        try {
            withContext(Dispatchers.IO) {
                // La misma copia queda también como «última copia de este móvil»: exportar y restaurar nunca usan copias distintas.
                AutoBackup.perform(data, engine, repo)
                val local = AutoBackup.latestLocal(ctx) ?: throw BackupException("No se pudo crear la copia")
                val out = ctx.contentResolver.openOutputStream(uri, "w") ?: throw BackupException("No se pudo escribir en ese destino")
                out.buffered(64 * 1024).use { o -> local.file.inputStream().use { it.copyTo(o, 64 * 1024) } }
            }
            _message.value = "Copia exportada. Guárdala junto a tu contraseña de recuperación (por separado)"
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(ctx.contentResolver, uri) }
            _message.value = (e as? BackupException)?.message ?: "No se pudo exportar la copia"
        } finally { _busy.value = null; refresh() }
    }

    // ---------- Google Drive (NODE-NUB) ----------
    private enum class CloudAction { CONNECT, UPLOAD, LIST }
    private val cloudRepo = CloudSettingsRepository(ctx)
    val cloud: StateFlow<CloudSettings> = cloudRepo.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CloudSettings())
    private val _cloudFiles = MutableStateFlow<List<CloudFile>?>(null)
    /** Lista de copias de Drive para elegir cuál restaurar (null: diálogo cerrado). */
    val cloudFiles = _cloudFiles.asStateFlow()
    private val _authIntent = MutableStateFlow<android.app.PendingIntent?>(null)
    /** Pantalla de Google (elegir cuenta / aceptar permiso) que la interfaz debe abrir. */
    val authIntent = _authIntent.asStateFlow()
    private var pendingCloud: CloudAction? = null

    fun cloudConnect() = withDrive(CloudAction.CONNECT)
    fun cloudUploadNow() = withDrive(CloudAction.UPLOAD)
    fun cloudShowCopies() = withDrive(CloudAction.LIST)
    fun dismissCloudFiles() { _cloudFiles.value = null }
    fun authIntentLaunched() { _authIntent.value = null }
    fun setCloudKeep(n: Int) = viewModelScope.launch { cloudRepo.setKeep(n) }

    private fun withDrive(a: CloudAction) = viewModelScope.launch {
        _message.value = null
        _busy.value = "Conectando con Google…"
        try {
            when (val r = DriveAuth.authorize(ctx)) {
                is DriveAuth.Result.Token -> runCloud(a, r.token)
                is DriveAuth.Result.NeedsUser -> { pendingCloud = a; _authIntent.value = r.intent }
                is DriveAuth.Result.Failed -> _message.value = r.message
            }
        } finally { if (_authIntent.value == null) _busy.value = null }
    }

    /** Vuelta de la pantalla de Google. */
    fun onAuthResult(ok: Boolean, intent: Intent?) = viewModelScope.launch {
        val a = pendingCloud ?: CloudAction.CONNECT
        pendingCloud = null
        try {
            if (!ok) {
                // Google también cierra su pantalla así cuando rechaza la app (p. ej. sin registrar en Google Cloud):
                // si trae el motivo, se muestra; si no, se explica la causa más probable.
                val why = intent?.let { (DriveAuth.fromIntent(ctx, it) as? DriveAuth.Result.Failed)?.message }
                _message.value = why ?: "Google no ha dado el permiso. Si no lo cancelaste tú, falta registrar esta versión de AllThis en Google Cloud (ver BACKUP_RESTORE.md)"
                return@launch
            }
            when (val r = DriveAuth.fromIntent(ctx, intent)) {
                is DriveAuth.Result.Token -> runCloud(a, r.token)
                is DriveAuth.Result.Failed -> _message.value = r.message
                is DriveAuth.Result.NeedsUser -> _message.value = "Google necesita otra confirmación: vuelve a pulsar «Conectar con Google»"
            }
        } finally { _busy.value = null }
    }

    private suspend fun runCloud(a: CloudAction, token: String) {
        try {
            when (a) {
                CloudAction.CONNECT -> {
                    _busy.value = "Buscando tus copias en Google Drive…"
                    val email = withContext(Dispatchers.IO) { CloudBackup.api(token).accountEmail() }
                    cloudRepo.setConnected(email)
                    val files = CloudBackup.list(token)
                    val empty = withContext(Dispatchers.IO) { !engine.hasUserData() }
                    when {
                        // Móvil nuevo o recién instalado: se ofrece recuperar todo lo de la cuenta.
                        empty && files.isNotEmpty() -> _cloudFiles.value = files
                        _hasPassword.value -> { uploadNow(token); _message.value = "Conectado con Google Drive. Tu copia ya está guardada allí" }
                        else -> _message.value = "Conectado con Google Drive. Crea la contraseña de recuperación para empezar a guardar copias"
                    }
                }
                CloudAction.UPLOAD -> { uploadNow(token); _message.value = "Copia guardada en Google Drive" }
                CloudAction.LIST -> {
                    _busy.value = "Buscando tus copias en Google Drive…"
                    _cloudFiles.value = CloudBackup.list(token)
                }
            }
        } catch (e: DriveException) {
            if (e.authExpired) cloudRepo.recordError(System.currentTimeMillis(), e.message ?: "", reconnect = true)
            _message.value = e.message
        } catch (e: BackupException) {
            _message.value = e.message
        } finally { refresh() }
    }

    /** Copia nueva y subida inmediata (sin esperar al trabajo en segundo plano que la propia copia encola). */
    private suspend fun uploadNow(token: String) {
        _busy.value = "Haciendo la copia…"
        AutoBackup.perform(data, engine, repo)
        androidx.work.WorkManager.getInstance(ctx).cancelUniqueWork("allthis-cloud-upload")
        _busy.value = "Subiendo a Google Drive…"
        CloudBackup.uploadLatest(ctx, token, force = true)
    }

    fun restoreFromCloud(f: CloudFile) = viewModelScope.launch {
        _cloudFiles.value = null
        _busy.value = "Descargando la copia de Google Drive…"
        try {
            when (val r = DriveAuth.authorize(ctx)) {
                is DriveAuth.Result.Token -> startRestore(RestoreSource.Local(CloudBackup.download(ctx, r.token, f)))
                is DriveAuth.Result.NeedsUser -> { pendingCloud = CloudAction.LIST; _authIntent.value = r.intent }
                is DriveAuth.Result.Failed -> _message.value = r.message
            }
        } catch (e: DriveException) {
            _message.value = e.message
        } finally { if (_authIntent.value == null) _busy.value = null }
    }

    fun cloudDisconnect() = viewModelScope.launch {
        val token = (DriveAuth.authorize(ctx) as? DriveAuth.Result.Token)?.token
        DriveAuth.forget(ctx, token)
        cloudRepo.disconnect()
        _message.value = "Google Drive desconectado. Las copias que ya subiste siguen en tu cuenta"
    }

    fun startRestore(source: RestoreSource) { _restore.value = RestoreState.AskPassword(source) }
    fun cancelRestore() { _restore.value = RestoreState.Idle; refresh() }

    private fun opener(source: RestoreSource): () -> InputStream = when (source) {
        is RestoreSource.Picked -> { { ctx.contentResolver.openInputStream(source.uri) ?: throw BackupException("No se pudo abrir el archivo") } }
        is RestoreSource.Local -> { { source.file.inputStream() } }
    }

    fun verify(source: RestoreSource, password: String) = viewModelScope.launch {
        _restore.value = RestoreState.Verifying
        try {
            val m = engine.inspect(opener(source), BackupKey.Password(password.toCharArray()))
            _restore.value = RestoreState.Confirm(source, m, password, engine.hasUserData())
        } catch (e: BackupException) {
            _restore.value = if (e.message?.contains("Contraseña") == true) RestoreState.AskPassword(source, e.message) else RestoreState.Failed(e.message ?: "No se pudo leer la copia")
        } catch (e: Exception) {
            _restore.value = RestoreState.Failed("No se pudo leer la copia")
        }
    }

    fun confirmRestore(c: RestoreState.Confirm) = viewModelScope.launch {
        _restore.value = RestoreState.Running(BackupProgress(0, 1, "Preparando"))
        try {
            val r = engine.restore(opener(c.source), BackupKey.Password(c.password.toCharArray())) { _restore.value = RestoreState.Running(it) }
            // Si no había contraseña guardada en este teléfono, la de la copia pasa a ser la de recuperación.
            if (!AutoBackup.hasPassword(data)) runCatching { AutoBackup.setPassword(data, c.password) }
            repo.setDismissed(true)
            _restore.value = RestoreState.Done(r.manifest, r.safetyCopyMade)
        } catch (e: BackupException) {
            _restore.value = RestoreState.Failed(e.message ?: "No se pudo restaurar")
        } catch (e: Exception) {
            _restore.value = RestoreState.Failed("No se pudo restaurar; tus datos no han cambiado")
        } finally { refresh() }
    }

    fun undo() = viewModelScope.launch {
        _busy.value = "Volviendo al estado anterior…"
        try { engine.undoLastRestore(); _message.value = "Restauración deshecha: has vuelto a tus datos anteriores" }
        catch (e: BackupException) { _message.value = e.message }
        finally { _busy.value = null; refresh() }
    }
}
