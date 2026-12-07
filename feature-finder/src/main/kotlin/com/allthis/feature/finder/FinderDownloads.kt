package com.allthis.feature.finder

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import com.allthis.core.finder.ApkCompare
import com.allthis.core.finder.ApkFacts
import com.allthis.core.finder.ApkReport
import com.allthis.core.finder.DownloadPlanner
import com.allthis.core.finder.DownloadRecord
import com.allthis.core.finder.DownloadStatus
import com.allthis.core.finder.FileKind
import com.allthis.core.finder.FileKinds
import com.allthis.core.finder.FoundFile
import com.allthis.core.finder.HttpRequest
import com.allthis.core.finder.LinkParser
import com.allthis.core.finder.MagicBytes
import com.allthis.core.finder.Sha256
import com.allthis.core.finder.Verification
import java.io.FileInputStream
import java.security.MessageDigest

/**
 * Descargas con el DownloadManager del SISTEMA: cola, progreso, reintentos, pausa por falta de red y la notificación
 * los gestiona Android. AllThis solo pide, consulta y, al terminar, verifica. Nada se abre, instala ni descomprime solo.
 */
object FinderDownloads {
    private fun dm(context: Context) = context.getSystemService(DownloadManager::class.java)

    /** Espacio libre del almacenamiento compartido (donde está Descargas). */
    fun freeBytes(context: Context): Long = runCatching {
        @Suppress("DEPRECATION")
        StatFs((if (Build.VERSION.SDK_INT >= 29) Environment.getExternalStorageDirectory() else context.getExternalFilesDir(null) ?: context.filesDir).path).availableBytes
    }.getOrDefault(0L)

    sealed interface StartResult {
        data class Started(val record: DownloadRecord, val warning: String?) : StartResult
        data class Refused(val reason: String) : StartResult
    }

    /** Comprueba nombre y espacio y encola la descarga. [tree]: carpeta del selector del sistema (se copia al terminar). */
    fun start(context: Context, f: FoundFile, tree: String?, now: Long): StartResult {
        val plan = DownloadPlanner.plan(f.downloadUrl, f.name, f.sizeBytes, freeBytes(context))
        if (plan is DownloadPlanner.Plan.Refuse) return StartResult.Refused(plan.reason)
        plan as DownloadPlanner.Plan.Go
        val req = DownloadManager.Request(Uri.parse(f.downloadUrl))
            .setTitle(plan.fileName)
            .setDescription("File Finder · ${f.project ?: LinkParser.host(f.downloadUrl).orEmpty()}")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(true)
            .setMimeType(FileKinds.byName(plan.fileName).takeIf { it != FileKind.OTHER }?.mime ?: "application/octet-stream")
        req.addRequestHeader("User-Agent", FinderNet.USER_AGENT)
        // Android 10+: Descargas/AllThis sin permisos. Android 8–9 o carpeta elegida: carpeta de la app y, si se eligió, se copia después.
        if (tree == null && Build.VERSION.SDK_INT >= 29) req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "AllThis/${plan.fileName}")
        else req.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, plan.fileName)
        val id = runCatching { dm(context).enqueue(req) }.getOrElse { return StartResult.Refused("Android no ha aceptado la descarga") }
        val record = DownloadRecord(
            systemId = id, fileName = plan.fileName, url = f.downloadUrl, kind = FileKinds.byName(plan.fileName), expectedSize = f.sizeBytes,
            project = f.project, tag = f.tag, checksumUrls = f.checksums.map { it.url }, startedAt = now, targetTree = tree,
        )
        val warning = listOfNotNull(
            if (plan.sizeUnknown) "No se conoce el tamaño: no se ha podido comprobar el espacio libre" else null,
            if (plan.warnDoubleExtension) "Ojo: el nombre tiene una doble extensión engañosa" else null,
        ).joinToString(". ").ifEmpty { null }
        return StartResult.Started(record, warning)
    }

    data class Progress(val status: DownloadStatus, val done: Long, val total: Long, val reason: String?)

    fun query(context: Context, id: Long): Progress? = runCatching {
        dm(context).query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) return@use null
            val st = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
            val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            val status = when (st) {
                DownloadManager.STATUS_PENDING -> DownloadStatus.QUEUED
                DownloadManager.STATUS_RUNNING -> DownloadStatus.RUNNING
                DownloadManager.STATUS_PAUSED -> DownloadStatus.PAUSED
                DownloadManager.STATUS_SUCCESSFUL -> DownloadStatus.DONE
                else -> DownloadStatus.FAILED
            }
            Progress(status, done, total, when {
                st == DownloadManager.STATUS_PAUSED -> when (reason) {
                    DownloadManager.PAUSED_WAITING_FOR_NETWORK -> "Esperando conexión"
                    DownloadManager.PAUSED_QUEUED_FOR_WIFI -> "Esperando wifi"
                    DownloadManager.PAUSED_WAITING_TO_RETRY -> "Reintentará en breve"
                    else -> "En pausa"
                }
                st == DownloadManager.STATUS_FAILED -> when (reason) {
                    DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Sin espacio"
                    DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "Demasiadas redirecciones"
                    DownloadManager.ERROR_HTTP_DATA_ERROR, DownloadManager.ERROR_CANNOT_RESUME -> "Conexión interrumpida"
                    in 400..599 -> "El servidor respondió $reason"
                    else -> "Error $reason"
                }
                else -> null
            })
        }
    }.getOrNull()

    /** Cancelar: el sistema detiene la descarga y borra el archivo a medias (solo el de esta descarga). */
    fun cancel(context: Context, id: Long) { runCatching { dm(context).remove(id) } }

    /**
     * Verificación al terminar: tipo real por bytes mágicos, SHA-256 calculado (y comparado con el publicado si existe)
     * y, si es un APK, paquete, versión y certificado frente a la app instalada. Solo lectura.
     */
    fun verify(context: Context, r: DownloadRecord, cancelled: () -> Boolean): Verification? {
        val manager = dm(context)
        val header = ByteArray(MagicBytes.HEADER_BYTES)
        var headerLen = 0
        var size = 0L
        val md = MessageDigest.getInstance("SHA-256")
        runCatching {
            manager.openDownloadedFile(r.systemId).use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { input ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (cancelled()) return null
                        val n = input.read(buf); if (n < 0) break
                        if (headerLen < header.size) { val k = minOf(n, header.size - headerLen); System.arraycopy(buf, 0, header, headerLen, k); headerLen += k }
                        md.update(buf, 0, n); size += n
                    }
                }
            }
        }.getOrElse { return null }
        val sha = md.digest().joinToString("") { "%02x".format(it) }
        // Sumas publicadas en la misma publicación (pequeñas: máx. 256 KB, sin token y sin enviar nada del usuario).
        val sums = r.checksumUrls.take(3).mapNotNull { url ->
            runCatching {
                val res = FinderNet.http.send(HttpRequest("GET", url, maxBytes = 256 * 1024))
                if (res.code in 200..299) Uri.parse(url).lastPathSegment.orEmpty() to res.body else null
            }.getOrNull()
        }
        val apk = if (r.kind == FileKind.APK) apkReport(context, r.systemId) else null
        return DownloadPlanner.verify(r.fileName, header.copyOf(headerLen), sha, size, r.expectedSize, sums, apk)
    }

    private fun apkReport(context: Context, id: Long): ApkReport? = runCatching {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val archive = dm(context).openDownloadedFile(id).use { pfd -> pm.getPackageArchiveInfo("/proc/self/fd/${pfd.fd}", flags) } ?: return@runCatching null
        val installed = runCatching { pm.getPackageInfo(archive.packageName, flags) }.getOrNull()
        ApkCompare.report(facts(archive), installed?.let(::facts))
    }.getOrNull()

    private fun facts(p: PackageInfo): ApkFacts {
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            val si = p.signingInfo
            when {
                si == null -> emptyList()
                si.hasMultipleSigners() -> si.apkContentsSigners.toList()
                else -> si.signingCertificateHistory.toList()
            }
        } else @Suppress("DEPRECATION") p.signatures?.toList().orEmpty()
        val code = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else @Suppress("DEPRECATION") p.versionCode.toLong()
        return ApkFacts(p.packageName, p.versionName, code, sigs.map { Sha256.of(it.toByteArray()) })
    }

    /** Copia a la carpeta elegida (SAF). El archivo de trabajo en la carpeta de la app se retira después con el sistema. */
    fun copyToTree(context: Context, r: DownloadRecord): String? = runCatching {
        val tree = Uri.parse(r.targetTree ?: return null)
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val target = DocumentsContract.createDocument(context.contentResolver, parent, r.kind.mime, r.fileName) ?: return null
        dm(context).openDownloadedFile(r.systemId).use { pfd ->
            FileInputStream(pfd.fileDescriptor).use { input -> context.contentResolver.openOutputStream(target)?.use { input.copyTo(it, 64 * 1024) } }
        }
        dm(context).remove(r.systemId)
        target.toString()
    }.getOrNull()

    /** Abrir con el sistema, solo cuando el usuario lo pide. Los APK se abren desde Descargas (instala el sistema, no AllThis). */
    fun open(context: Context, r: DownloadRecord): Boolean {
        val intent = if (r.kind == FileKind.APK) {
            Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)
        } else {
            val uri = r.copiedTo?.let(Uri::parse) ?: dm(context).getUriForDownloadedFile(r.systemId) ?: return false
            Intent.createChooser(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, r.kind.takeIf { it != FileKind.OTHER }?.mime ?: "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                "Abrir con",
            )
        }
        return try { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (_: ActivityNotFoundException) { false }
    }

    fun openDownloadsApp(context: Context) {
        runCatching { context.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
