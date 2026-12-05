package com.allthis.core.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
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
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.allthis.core.data.AllThisData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

private val Context.backupStore: DataStore<Preferences> by preferencesDataStore("allthis_backup")

data class BackupSettings(
    val autoEnabled: Boolean = false,
    val frequencyDays: Int = 1,
    val wifiOnly: Boolean = false,
    val keep: Int = 5,
    val folderUri: String? = null,
    val folderName: String? = null,
    val lastSuccessAt: Long? = null,
    val lastSizeBytes: Long? = null,
    val lastError: String? = null,
    val lastErrorAt: Long? = null,
    val restoreOfferDismissed: Boolean = false,
)

/** Resumen sin cifrar de la última copia interna (sólo fecha y tamaño: nada de contenido). */
data class LocalBackupInfo(val file: File, val createdAt: Long, val sizeBytes: Long, val appVersion: String)

class BackupSettingsRepository(private val context: Context) {
    private object K {
        val auto = booleanPreferencesKey("auto")
        val freq = intPreferencesKey("frequency_days")
        val wifi = booleanPreferencesKey("wifi_only")
        val keep = intPreferencesKey("keep")
        val folder = stringPreferencesKey("folder_uri")
        val folderName = stringPreferencesKey("folder_name")
        val lastOk = longPreferencesKey("last_ok")
        val lastSize = longPreferencesKey("last_size")
        val lastErr = stringPreferencesKey("last_error")
        val lastErrAt = longPreferencesKey("last_error_at")
        val dismissed = booleanPreferencesKey("restore_offer_dismissed")
    }

    val settings: Flow<BackupSettings> = context.backupStore.data.map { p ->
        BackupSettings(
            p[K.auto] ?: false, p[K.freq] ?: 1, p[K.wifi] ?: false, p[K.keep] ?: 5, p[K.folder], p[K.folderName],
            p[K.lastOk], p[K.lastSize], p[K.lastErr], p[K.lastErrAt], p[K.dismissed] ?: false,
        )
    }

    suspend fun current() = settings.first()
    suspend fun setAuto(v: Boolean) = context.backupStore.edit { it[K.auto] = v }
    suspend fun setFrequency(days: Int) = context.backupStore.edit { it[K.freq] = days.coerceIn(1, 30) }
    suspend fun setWifiOnly(v: Boolean) = context.backupStore.edit { it[K.wifi] = v }
    suspend fun setKeep(n: Int) = context.backupStore.edit { it[K.keep] = n.coerceIn(1, 30) }
    suspend fun setFolder(uri: String?, name: String?) = context.backupStore.edit {
        if (uri == null) { it.remove(K.folder); it.remove(K.folderName) } else { it[K.folder] = uri; it[K.folderName] = name ?: "Carpeta elegida" }
    }
    suspend fun setDismissed(v: Boolean) = context.backupStore.edit { it[K.dismissed] = v }
    suspend fun recordSuccess(at: Long, size: Long) = context.backupStore.edit { it[K.lastOk] = at; it[K.lastSize] = size; it.remove(K.lastErr); it.remove(K.lastErrAt) }
    suspend fun recordError(at: Long, message: String) = context.backupStore.edit { it[K.lastErr] = message; it[K.lastErrAt] = at }
}

/**
 * Copias automáticas y manuales.
 * - Copia interna `files/backups/ultima.allthis` (cifrada con la contraseña de recuperación). Es lo ÚNICO que AllThis
 *   deja entrar en la copia de seguridad de Google de Android (máx. 25 MB por app): así, al reinstalar en otro teléfono
 *   con la misma cuenta de Google, la copia vuelve y se puede restaurar con la contraseña.
 * - Carpeta adicional opcional elegida por el usuario (tarjeta SD, Descargas, carpeta sincronizada…), con N versiones.
 */
object AutoBackup {
    const val PASSWORD_SECRET = "backup-password"
    const val GOOGLE_BACKUP_LIMIT = 25L * 1024 * 1024
    private const val WORK_PERIODIC = "allthis-backup"
    private const val WORK_NOW = "allthis-backup-now"
    private val NAME = Regex("^AllThis-copia-\\d{8}-\\d{6}\\.allthis$")

    fun localDir(context: Context) = File(context.filesDir, "backups")
    private fun localFile(context: Context) = File(localDir(context), "ultima.allthis")
    private fun infoFile(context: Context) = File(localDir(context), "ultima.json")

    fun hasPassword(data: AllThisData) = runCatching { data.secrets.has(PASSWORD_SECRET) }.getOrDefault(false)
    fun setPassword(data: AllThisData, password: String) = data.secrets.putString(PASSWORD_SECRET, password)

    /** Contraseña guardada (envuelta con Keystore). Si el Keystore no la puede abrir, se pide al usuario que la vuelva a escribir. */
    fun readPassword(data: AllThisData): String? = try {
        data.secrets.getString(PASSWORD_SECRET)
    } catch (e: com.allthis.core.security.KeyUnavailableException) {
        throw BackupException("Este teléfono no puede abrir la contraseña de recuperación guardada. Vuelve a escribirla en Copias de seguridad", e)
    }

    fun latestLocal(context: Context): LocalBackupInfo? {
        val f = localFile(context)
        if (!f.exists()) return null
        val info = runCatching { JSONObject(infoFile(context).readText()) }.getOrNull()
        return LocalBackupInfo(f, info?.optLong("createdAt") ?: f.lastModified(), f.length(), info?.optString("appVersion").orEmpty())
    }

    fun fileName(at: Long): String =
        "AllThis-copia-" + DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())) + ".allthis"

    fun schedule(context: Context, s: BackupSettings) {
        val wm = WorkManager.getInstance(context)
        if (!s.autoEnabled) { wm.cancelUniqueWork(WORK_PERIODIC); return }
        val req = PeriodicWorkRequestBuilder<BackupWorker>(s.frequencyDays.toLong(), TimeUnit.DAYS)
            .setConstraints(constraints(s))
            .build()
        wm.enqueueUniquePeriodicWork(WORK_PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    fun runNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NOW, ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<BackupWorker>().build())
    }

    private fun constraints(s: BackupSettings) = Constraints.Builder()
        .setRequiresBatteryNotLow(true)
        .setRequiresStorageNotLow(true)
        .apply { if (s.wifiOnly) setRequiredNetworkType(NetworkType.UNMETERED) }
        .build()

    /**
     * Hace la copia con la contraseña guardada: primero la interna (escritura atómica), luego la carpeta adicional.
     * Devuelve el tamaño o lanza [BackupException] con un mensaje para el usuario.
     */
    suspend fun perform(data: AllThisData, engine: BackupEngine, settings: BackupSettingsRepository): Long = withContext(Dispatchers.IO) {
        val ctx = data.appContext
        val now = data.clock.now()
        try {
            val pwd = readPassword(data) ?: throw BackupException("Falta la contraseña de recuperación. Créala en Copias de seguridad")
            val dir = localDir(ctx).apply { mkdirs() }
            val tmp = File(dir, "ultima.part")
            val result = try {
                tmp.outputStream().buffered(64 * 1024).use { engine.export(it, BackupKey.Password(pwd.toCharArray())) }
            } catch (t: Throwable) { tmp.delete(); throw t }
            val dest = localFile(ctx)
            if (!tmp.renameTo(dest)) { tmp.copyTo(dest, overwrite = true); tmp.delete() }
            infoFile(ctx).writeText(JSONObject().put("createdAt", result.manifest.createdAt).put("appVersion", result.manifest.appVersion).toString())

            val s = settings.current()
            s.folderUri?.let { uri -> copyToFolder(ctx, Uri.parse(uri), dest, now, s.keep) }
            settings.recordSuccess(now, dest.length())
            // Otros nodos (p. ej. Google Drive) pueden llevarse la copia; un fallo suyo no estropea la copia local.
            runCatching { BackupHooks.afterLocalBackup?.invoke() }
            dest.length()
        } catch (e: BackupException) {
            settings.recordError(now, e.message ?: "Error")
            data.diagnostics.log("NODE-BKP", "ERROR", "auto backup failed")
            throw e
        } catch (e: Exception) {
            val msg = "No se pudo completar la copia (${e.javaClass.simpleName})"
            settings.recordError(now, msg)
            data.diagnostics.log("NODE-BKP", "ERROR", "auto backup failed ${e.javaClass.simpleName}")
            throw BackupException(msg, e)
        }
    }

    private fun copyToFolder(ctx: Context, tree: Uri, source: File, now: Long, keep: Int) {
        val cr = ctx.contentResolver
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val doc = DocumentsContract.createDocument(cr, parent, "application/octet-stream", fileName(now))
            ?: throw BackupException("No se puede escribir en la carpeta elegida. Vuelve a elegirla")
        try {
            (cr.openOutputStream(doc, "w") ?: throw BackupException("No se puede escribir en la carpeta elegida"))
                .use { o -> source.inputStream().use { it.copyTo(o, 64 * 1024) } }
        } catch (t: Throwable) {
            runCatching { DocumentsContract.deleteDocument(cr, doc) }
            throw t
        }
        // Rotación: sólo se borran copias antiguas creadas por AllThis (por su nombre), nunca otros archivos.
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val ours = mutableListOf<Pair<String, String>>()
        cr.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            while (c.moveToNext()) { val name = c.getString(1) ?: continue; if (NAME.matches(name)) ours += c.getString(0) to name } }
        ours.sortedByDescending { it.second }.drop(keep).forEach { (id, _) ->
            runCatching { DocumentsContract.deleteDocument(cr, DocumentsContract.buildDocumentUriUsingTree(tree, id)) }
        }
    }
}

class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val data = AllThisData.get
        return try {
            AutoBackup.perform(data, Backups.engine(data), BackupSettingsRepository(applicationContext))
            Result.success()
        } catch (e: BackupException) {
            // Sin contraseña no tiene sentido reintentar; otros fallos (espacio, carpeta) se reintentan con espera.
            if (!AutoBackup.hasPassword(data) || runAttemptCount >= 3) Result.failure() else Result.retry()
        }
    }
}

/**
 * Enganches para que otros nodos reaccionen a una copia sin que core-backup dependa de ellos
 * (lo instala la app al arrancar; p. ej. core-cloud sube la copia a Google Drive).
 */
object BackupHooks {
    @Volatile var afterLocalBackup: (suspend () -> Unit)? = null
}

/** Punto de acceso para la interfaz. */
object Backups {
    fun versionName(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"

    fun engine(data: AllThisData): BackupEngine = BackupEngine(data, versionName(data.appContext))
}
