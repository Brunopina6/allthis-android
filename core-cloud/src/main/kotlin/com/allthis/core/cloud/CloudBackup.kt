package com.allthis.core.cloud

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.allthis.core.backup.AutoBackup
import com.allthis.core.backup.BackupSettingsRepository
import com.allthis.core.data.AllThisData
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

private val Context.cloudStore: DataStore<Preferences> by preferencesDataStore("allthis_cloud")

/** Estado de la conexión con Google Drive. Solo se guarda en este teléfono (no entra en las copias). */
data class CloudSettings(
    val connected: Boolean = false,
    val email: String? = null,
    val keep: Int = CloudBackup.KEEP_DEFAULT,
    val lastUploadAt: Long? = null,
    /** Fecha de la copia interna que se subió por última vez: si no cambia, no se vuelve a subir. */
    val lastUploadedBackupAt: Long? = null,
    val lastError: String? = null,
    val lastErrorAt: Long? = null,
    /** La sesión de Google caducó o se retiró el permiso: hay que volver a pulsar «Conectar». */
    val needsReconnect: Boolean = false,
)

class CloudSettingsRepository(private val context: Context) {
    private object K {
        val connected = booleanPreferencesKey("connected")
        val email = stringPreferencesKey("email")
        val keep = intPreferencesKey("keep")
        val lastUp = longPreferencesKey("last_upload_at")
        val lastUpBackup = longPreferencesKey("last_uploaded_backup_at")
        val lastErr = stringPreferencesKey("last_error")
        val lastErrAt = longPreferencesKey("last_error_at")
        val reconnect = booleanPreferencesKey("needs_reconnect")
    }

    val settings: Flow<CloudSettings> = context.cloudStore.data.map { p ->
        CloudSettings(
            p[K.connected] ?: false, p[K.email], p[K.keep] ?: CloudBackup.KEEP_DEFAULT, p[K.lastUp], p[K.lastUpBackup],
            p[K.lastErr], p[K.lastErrAt], p[K.reconnect] ?: false,
        )
    }

    suspend fun current() = settings.first()
    suspend fun setConnected(email: String?) = context.cloudStore.edit {
        it[K.connected] = true; it.remove(K.reconnect); it.remove(K.lastErr); it.remove(K.lastErrAt)
        if (email != null) it[K.email] = email else it.remove(K.email)
    }
    suspend fun disconnect() = context.cloudStore.edit { it.clear() }
    suspend fun setKeep(n: Int) = context.cloudStore.edit { it[K.keep] = n.coerceIn(1, 30) }
    suspend fun recordUpload(at: Long, backupAt: Long) = context.cloudStore.edit {
        it[K.lastUp] = at; it[K.lastUpBackup] = backupAt; it.remove(K.lastErr); it.remove(K.lastErrAt); it.remove(K.reconnect)
    }
    suspend fun recordError(at: Long, message: String, reconnect: Boolean = false) = context.cloudStore.edit {
        it[K.lastErr] = message; it[K.lastErrAt] = at; if (reconnect) it[K.reconnect] = true
    }
}

/** Permiso de Google Drive con Google Identity Services (AuthorizationClient). Nunca se ve ni se guarda la contraseña de Google. */
object DriveAuth {
    sealed interface Result {
        data class Token(val token: String) : Result
        /** Hace falta que el usuario elija cuenta o acepte el permiso: lanzar [intent] desde la pantalla. */
        data class NeedsUser(val intent: PendingIntent) : Result
        data class Failed(val message: String) : Result
    }

    private fun request() = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(DriveApi.SCOPE))).build()

    /** Pide el token; si ya se dio permiso, Google lo devuelve sin mostrar nada (sirve también en segundo plano). */
    suspend fun authorize(context: Context): Result = try {
        toResult(Identity.getAuthorizationClient(context).authorize(request()).await())
    } catch (e: ApiException) {
        Result.Failed(message(e))
    } catch (e: Exception) {
        Result.Failed("Google no ha respondido. Comprueba que el teléfono tiene Google Play Services y conexión")
    }

    /** Resultado de la pantalla de Google (elegir cuenta y aceptar el permiso). */
    fun fromIntent(context: Context, data: Intent?): Result = try {
        toResult(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data))
    } catch (e: ApiException) {
        Result.Failed(message(e))
    }

    private fun toResult(r: AuthorizationResult): Result {
        val pending = r.pendingIntent
        return when {
            r.hasResolution() && pending != null -> Result.NeedsUser(pending)
            r.accessToken != null && r.grantedScopes.contains(DriveApi.SCOPE) -> Result.Token(r.accessToken!!)
            r.accessToken != null -> Result.Failed("No se ha concedido el permiso de Google Drive")
            else -> Result.Failed("Google no ha devuelto el permiso de Drive")
        }
    }

    internal fun message(e: ApiException): String = when (e.statusCode) {
        CommonStatusCodes.CANCELED -> "Conexión cancelada"
        CommonStatusCodes.NETWORK_ERROR -> "Sin conexión: inténtalo con internet"
        CommonStatusCodes.DEVELOPER_ERROR ->
            "Esta versión de AllThis todavía no está registrada en Google Cloud (falta su ID de cliente de Android). Mira BACKUP_RESTORE.md"
        CommonStatusCodes.SIGN_IN_REQUIRED -> "Inicia sesión con una cuenta de Google en el teléfono"
        else -> "Google no ha permitido el acceso (código ${e.statusCode})"
    }

    /** Olvida el token en este teléfono. El permiso se puede retirar del todo en myaccount.google.com › Seguridad. */
    suspend fun forget(context: Context, token: String?) = withContext(Dispatchers.IO) {
        if (token != null) runCatching { GoogleAuthUtil.clearToken(context, token) }
    }
}

/**
 * Copias en Google Drive (NODE-NUB). Sube la MISMA copia interna `.allthis` que ya va cifrada con la contraseña de
 * recuperación: Google solo guarda bytes cifrados. Se conservan las [CloudSettings.keep] más recientes.
 */
object CloudBackup {
    const val KEEP_DEFAULT = 5
    private const val WORK_UPLOAD = "allthis-cloud-upload"

    fun api(token: String) = DriveApi(UrlConnectionHttp) { token }

    /** Encola la subida de la última copia (cuando haya red; con Wi-Fi si así se pidió para las copias). */
    fun enqueueUpload(context: Context, wifiOnly: Boolean = false) {
        val req = OneTimeWorkRequestBuilder<CloudUploadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_UPLOAD, ExistingWorkPolicy.REPLACE, req)
    }

    /**
     * Sube la copia interna si es más nueva que la última subida ([force] la sube igualmente) y borra las sobrantes.
     * Devuelve la copia subida o null si no hacía falta.
     */
    suspend fun uploadLatest(context: Context, token: String, force: Boolean = false): CloudFile? = withContext(Dispatchers.IO) {
        val repo = CloudSettingsRepository(context)
        val s = repo.current()
        val local = AutoBackup.latestLocal(context) ?: throw DriveException("Todavía no hay ninguna copia en este teléfono para subir")
        if (!force && s.lastUploadedBackupAt == local.createdAt) return@withContext null
        val api = api(token)
        val up = api.upload(AutoBackup.fileName(local.createdAt), local.createdAt, local.appVersion, local.file.length()) { local.file.inputStream() }
        // Rotación: solo copias de AllThis en su carpeta privada; nunca otros archivos.
        runCatching { DriveApi.toDelete(api.list(), s.keep).forEach { runCatching { api.delete(it.id) } } }
        repo.recordUpload(System.currentTimeMillis(), local.createdAt)
        up
    }

    suspend fun list(token: String): List<CloudFile> = withContext(Dispatchers.IO) { api(token).list() }

    /** Descarga una copia a la caché para restaurarla con el flujo normal (contraseña, resumen, verificación). */
    suspend fun download(context: Context, token: String, file: CloudFile): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "cloud").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val dest = File(dir, "descarga.allthis")
        try {
            dest.outputStream().buffered(64 * 1024).use { api(token).download(file.id, it) }
        } catch (t: Throwable) { dest.delete(); throw t }
        if (file.sizeBytes > 0 && dest.length() != file.sizeBytes) { dest.delete(); throw DriveException("La copia no se ha descargado entera. Vuelve a intentarlo") }
        dest
    }
}

/** Sube la última copia en segundo plano si Google Drive está conectado. */
class CloudUploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val repo = CloudSettingsRepository(ctx)
        if (!repo.current().connected) return Result.success()
        val now = System.currentTimeMillis()
        return when (val auth = DriveAuth.authorize(ctx)) {
            is DriveAuth.Result.Token -> try {
                CloudBackup.uploadLatest(ctx, auth.token)
                Result.success()
            } catch (e: DriveException) {
                repo.recordError(now, e.message ?: "Error", reconnect = e.authExpired)
                runCatching { AllThisData.get.diagnostics.log("NODE-NUB", "WARN", "cloud upload failed code=${e.code}") }
                if (e.authExpired || runAttemptCount >= 3) Result.failure() else Result.retry()
            }
            is DriveAuth.Result.NeedsUser -> {
                repo.recordError(now, "Google pide que vuelvas a conectar tu cuenta", reconnect = true)
                Result.failure()
            }
            is DriveAuth.Result.Failed -> {
                repo.recordError(now, auth.message)
                if (runAttemptCount >= 3) Result.failure() else Result.retry()
            }
        }
    }
}

/** Para Application: cada copia local correcta se sube también a Drive si está conectado. */
object CloudHooks {
    fun install(context: Context) {
        val app = context.applicationContext
        com.allthis.core.backup.BackupHooks.afterLocalBackup = {
            runCatching {
                val wifi = BackupSettingsRepository(app).current().wifiOnly
                if (CloudSettingsRepository(app).current().connected) CloudBackup.enqueueUpload(app, wifi)
            }
        }
    }
}
