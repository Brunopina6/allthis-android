package com.allthis.feature.cleandroid

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import com.allthis.core.cleandroid.ApkStatus
import com.allthis.core.cleandroid.Apks
import com.allthis.core.cleandroid.Candidate
import com.allthis.core.cleandroid.CandidateContext
import com.allthis.core.cleandroid.FileEntry
import com.allthis.core.cleandroid.PolicyEngine
import com.allthis.core.cleandroid.Verdict
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Paths
import java.util.PriorityQueue

/** Espacio del almacenamiento. [real] = lo da el sistema; si no, no se inventa nada (null = «No disponible»). */
data class StorageTotals(val totalBytes: Long?, val freeBytes: Long?) {
    val usedBytes: Long? get() = if (totalBytes != null && freeBytes != null) (totalBytes - freeBytes).coerceAtLeast(0) else null
}

data class CategorySize(val label: String, val bytes: Long, val count: Int, val real: Boolean)

/** Archivo de MediaStore. [location] es para el motor de políticas y nunca se escribe en registros. */
data class MediaFile(
    val id: Long,
    val uri: Uri,
    val name: String,
    val location: String,
    val absolutePath: String?,
    val sizeBytes: Long,
    val modifiedMillis: Long,
    val mime: String?,
    val mediaType: Int,
) {
    val key: String get() = id.toString()
    val folder: String get() = location.substringAfter(':').substringBeforeLast('/', "")
}

data class ApkInfo(val file: MediaFile, val packageName: String?, val apkVersion: String?, val installedVersion: String?, val status: ApkStatus, val verdict: Verdict)

data class AppSize(val packageName: String, val label: String, val appBytes: Long, val dataBytes: Long, val cacheBytes: Long) {
    val total: Long get() = appBytes + dataBytes + cacheBytes
}

enum class MediaAccess { FULL, PARTIAL, NONE }

/** Lo que se recoge en una sola pasada por MediaStore (memoria limitada). */
class MediaInventory(
    val categories: List<CategorySize>,
    val large: List<MediaFile>,
    val forDuplicates: List<MediaFile>,
    val apks: List<MediaFile>,
    val rows: Int,
    val truncated: Boolean,
)

/** Acceso de solo lectura al almacenamiento. Nada de aquí escribe, mueve ni borra archivos. */
object StorageReader {
    const val MAX_LARGE = 150
    const val MAX_DUP_ROWS = 30_000
    const val MAX_APKS = 100
    const val DUP_MIN_BYTES = 64L * 1024
    private const val APK_MIME = "application/vnd.android.package-archive"

    // ---- Permisos ----
    fun mediaPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun mediaAccess(context: Context): MediaAccess {
        fun has(p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        if (Build.VERSION.SDK_INT < 33) return if (has(Manifest.permission.READ_EXTERNAL_STORAGE)) MediaAccess.FULL else MediaAccess.NONE
        val img = has(Manifest.permission.READ_MEDIA_IMAGES); val vid = has(Manifest.permission.READ_MEDIA_VIDEO); val aud = has(Manifest.permission.READ_MEDIA_AUDIO)
        val selected = Build.VERSION.SDK_INT >= 34 && has(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        return when {
            img && vid && aud -> MediaAccess.FULL
            img || vid || aud || selected -> MediaAccess.PARTIAL
            else -> MediaAccess.NONE
        }
    }

    fun hasUsageAccess(context: Context): Boolean = runCatching {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    val trashSupported: Boolean get() = Build.VERSION.SDK_INT >= 30

    // ---- Espacio ----
    /** Total y libre del almacenamiento interno, medidos por el sistema (no requieren permisos). */
    fun totals(context: Context): StorageTotals {
        val viaStats = runCatching {
            val ssm = context.getSystemService(StorageStatsManager::class.java)
            StorageTotals(ssm.getTotalBytes(StorageManager.UUID_DEFAULT), ssm.getFreeBytes(StorageManager.UUID_DEFAULT))
        }.getOrNull()?.takeIf { (it.totalBytes ?: 0) > 0 }
        if (viaStats != null) return viaStats
        return runCatching {
            val fs = StatFs(Environment.getDataDirectory().path)
            StorageTotals(fs.totalBytes.takeIf { it > 0 }, fs.availableBytes.takeIf { fs.totalBytes > 0 })
        }.getOrDefault(StorageTotals(null, null))
    }

    /** Tamaños REALES por categoría del almacenamiento compartido; solo con «Acceso de uso» (si no, null). */
    fun realCategories(context: Context): List<CategorySize>? = runCatching {
        val ssm = context.getSystemService(StorageStatsManager::class.java)
        val s = ssm.queryExternalStatsForUser(StorageManager.UUID_DEFAULT, Process.myUserHandle())
        val known = s.imageBytes + s.videoBytes + s.audioBytes
        listOf(
            CategorySize("Imágenes", s.imageBytes, -1, true),
            CategorySize("Vídeos", s.videoBytes, -1, true),
            CategorySize("Audio", s.audioBytes, -1, true),
            CategorySize("Otros archivos", (s.totalBytes - known - s.appBytes).coerceAtLeast(0), -1, true),
            CategorySize("Datos de apps en el almacenamiento compartido", s.appBytes, -1, true),
        )
    }.getOrNull()

    /** Tamaño real por app (instalación, datos y caché). Solo con «Acceso de uso»; las apps sin icono no se ven. */
    fun appSizes(context: Context, isCancelled: () -> Boolean, limit: Int = 60): List<AppSize>? {
        if (!hasUsageAccess(context)) return null
        return runCatching {
            val pm = context.packageManager
            val ssm = context.getSystemService(StorageStatsManager::class.java)
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val packages = pm.queryIntentActivities(launcher, 0).map { it.activityInfo.packageName }.distinct()
            val out = ArrayList<AppSize>()
            for (pkg in packages) {
                if (isCancelled()) break
                runCatching {
                    val st = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, pkg, Process.myUserHandle())
                    val label = runCatching { pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString() }.getOrDefault(pkg)
                    out += AppSize(pkg, label, st.appBytes, st.dataBytes, st.cacheBytes)
                }
            }
            out.sortedByDescending { it.total }.take(limit)
        }.getOrNull()
    }

    // ---- MediaStore ----
    /** Una sola pasada por MediaStore: categorías (estimadas), los más grandes, candidatos a duplicado y APK. */
    fun inventory(context: Context, largeThreshold: Long, isCancelled: () -> Boolean, onRow: (Int) -> Unit): MediaInventory {
        val collection = if (Build.VERSION.SDK_INT >= 29) MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL) else MediaStore.Files.getContentUri("external")
        val cols = buildList {
            add(MediaStore.MediaColumns._ID); add(MediaStore.MediaColumns.DISPLAY_NAME); add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.MIME_TYPE); add(MediaStore.Files.FileColumns.MEDIA_TYPE); add(MediaStore.MediaColumns.DATE_MODIFIED)
            @Suppress("DEPRECATION") add(MediaStore.MediaColumns.DATA)
            if (Build.VERSION.SDK_INT >= 29) { add(MediaStore.MediaColumns.RELATIVE_PATH); add(MediaStore.MediaColumns.VOLUME_NAME) }
        }.toTypedArray()
        val sums = LinkedHashMap<String, LongArray>() // etiqueta → [bytes, número]
        listOf("Imágenes", "Vídeos", "Audio", "Documentos", "APK", "Otros").forEach { sums[it] = longArrayOf(0, 0) }
        val downloads = longArrayOf(0, 0)
        val large = PriorityQueue<MediaFile>(compareBy { it.sizeBytes })
        val dups = ArrayList<MediaFile>()
        val apks = ArrayList<MediaFile>()
        var rows = 0
        var truncated = false
        context.contentResolver.query(collection, cols, "${MediaStore.MediaColumns.SIZE} > 0", null, null)?.use { c ->
            val iId = c.getColumnIndexOrThrow(cols[0]); val iName = c.getColumnIndexOrThrow(cols[1]); val iSize = c.getColumnIndexOrThrow(cols[2])
            val iMime = c.getColumnIndexOrThrow(cols[3]); val iType = c.getColumnIndexOrThrow(cols[4]); val iMod = c.getColumnIndexOrThrow(cols[5])
            val iData = c.getColumnIndex(cols[6])
            val iRel = if (Build.VERSION.SDK_INT >= 29) c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH) else -1
            val iVol = if (Build.VERSION.SDK_INT >= 29) c.getColumnIndex(MediaStore.MediaColumns.VOLUME_NAME) else -1
            while (c.moveToNext()) {
                if (rows % 200 == 0) { if (isCancelled()) break; onRow(rows) }
                rows++
                val size = c.getLong(iSize)
                val name = c.getString(iName) ?: continue
                val mime = c.getString(iMime)
                val type = c.getInt(iType)
                val rel = if (iRel >= 0) c.getString(iRel) else null
                val volume = if (iVol >= 0) c.getString(iVol) ?: "external_primary" else "external"
                val data = if (iData >= 0) c.getString(iData) else null
                val isApk = mime == APK_MIME || name.endsWith(".apk", ignoreCase = true)
                val label = when {
                    type == MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE -> "Imágenes"
                    type == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO -> "Vídeos"
                    type == MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO -> "Audio"
                    isApk -> "APK"
                    (Build.VERSION.SDK_INT >= 30 && type == MediaStore.Files.FileColumns.MEDIA_TYPE_DOCUMENT) ||
                        mime == "application/pdf" || mime?.startsWith("text/") == true || mime?.contains("officedocument") == true || mime?.contains("msword") == true -> "Documentos"
                    else -> "Otros"
                }
                sums.getValue(label).let { it[0] += size; it[1]++ }
                val location = when {
                    rel != null -> (if (volume == "external_primary" || volume == "external") "" else "$volume:") + rel + name
                    data != null -> data
                    else -> name
                }
                if (location.substringAfter(':').startsWith("Download/", ignoreCase = true)) { downloads[0] += size; downloads[1]++ }
                val mediaUri = when (type) {
                    MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE -> MediaStore.Images.Media.getContentUri(volume)
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO -> MediaStore.Video.Media.getContentUri(volume)
                    MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO -> MediaStore.Audio.Media.getContentUri(volume)
                    else -> MediaStore.Files.getContentUri(volume)
                }
                val file = MediaFile(c.getLong(iId), ContentUris.withAppendedId(mediaUri, c.getLong(iId)), name, location, data, size, c.getLong(iMod) * 1000, mime, type)
                if (size >= largeThreshold) { large += file; if (large.size > MAX_LARGE) large.poll() }
                if (size >= DUP_MIN_BYTES) { if (dups.size < MAX_DUP_ROWS) dups += file else truncated = true }
                if (isApk && apks.size < MAX_APKS) apks += file
            }
        }
        val cats = sums.map { (k, v) -> CategorySize(k, v[0], v[1].toInt(), false) } + CategorySize("De ellos, en Descargas", downloads[0], downloads[1].toInt(), false)
        return MediaInventory(cats, large.sortedByDescending { it.sizeBytes }, dups, apks, rows, truncated)
    }

    fun open(context: Context, f: MediaFile): InputStream? = context.contentResolver.openInputStream(f.uri)

    fun entry(f: MediaFile) = FileEntry(f.key, f.location, f.sizeBytes, f.modifiedMillis, f.mime)

    /** Solo comprueba el último componente: un enlace simbólico nunca se propone (lectura, sin seguirlo). */
    fun isSymlink(f: MediaFile): Boolean = f.absolutePath?.let { p -> runCatching { Files.isSymbolicLink(Paths.get(p)) }.getOrDefault(false) } ?: false

    fun classify(f: MediaFile, ctx: CandidateContext = CandidateContext.NONE): Verdict =
        PolicyEngine.classify(Candidate(f.location, f.mime, f.sizeBytes, isSymlink = isSymlink(f), context = ctx))

    // ---- APK ----
    private fun versionCode(p: PackageInfo): Long = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else @Suppress("DEPRECATION") p.versionCode.toLong()

    /** Lee el APK sin copiarlo (descriptor abierto en modo lectura) y lo compara con la app instalada. */
    fun apkInfo(context: Context, f: MediaFile): ApkInfo {
        val pm = context.packageManager
        val archive: PackageInfo? = runCatching {
            context.contentResolver.openFileDescriptor(f.uri, "r")?.use { pfd -> pm.getPackageArchiveInfo("/proc/self/fd/${pfd.fd}", 0) }
        }.getOrNull() ?: f.absolutePath?.let { p -> runCatching { pm.getPackageArchiveInfo(p, 0) }.getOrNull() }
        val pkg = archive?.packageName
        val installed = pkg?.let { runCatching { pm.getPackageInfo(it, 0) }.getOrNull() }
        val status = Apks.status(pkg, archive?.let(::versionCode), installed?.let(::versionCode))
        return ApkInfo(f, pkg, archive?.versionName, installed?.versionName, status, classify(f, Apks.context(status)))
    }
}
