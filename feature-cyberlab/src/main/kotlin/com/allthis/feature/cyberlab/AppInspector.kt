package com.allthis.feature.cyberlab

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import com.allthis.core.cyberlab.AppFacts
import com.allthis.core.cyberlab.FileHasher
import java.io.File
import java.security.MessageDigest

data class AppRow(val packageName: String, val label: String)

/**
 * Lectura ESTÁTICA de apps con PackageManager: solo las visibles por la consulta del LAUNCHER (sin
 * QUERY_ALL_PACKAGES). No se ejecuta ni se modifica nada.
 */
object AppInspector {
    const val MAX_APK_BYTES = 512L * 1024 * 1024

    @Suppress("DEPRECATION")
    private val baseFlags = PackageManager.GET_PERMISSIONS or PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
        PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS or
        (if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES)

    fun launcherApps(ctx: Context): List<AppRow> {
        val pm = ctx.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        return pm.queryIntentActivities(launcher, 0).map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }.map { AppRow(it.first, it.second) }.sortedBy { it.label.lowercase() }
    }

    @Suppress("DEPRECATION")
    fun installed(ctx: Context, pkg: String): AppFacts? = runCatching {
        val pi = ctx.packageManager.getPackageInfo(pkg, baseFlags)
        facts(ctx, pi, installed = true)
    }.getOrNull()

    /** Firmas (SHA-256) de una app instalada y visible; null si no está o no es visible. */
    fun installedSigners(ctx: Context, pkg: String): List<String>? = runCatching {
        @Suppress("DEPRECATION")
        signers(ctx.packageManager.getPackageInfo(pkg, if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES))
    }.getOrNull()

    /**
     * Copia el APK elegido a la caché privada (máx. 512 MB), lo lee con getPackageArchiveInfo y borra la copia.
     * Nunca se instala.
     */
    @Suppress("DEPRECATION")
    fun archive(ctx: Context, uri: Uri): AppFacts? {
        val dir = File(ctx.cacheDir, "cyberlab-apk").apply { mkdirs() }
        val f = File(dir, "a.apk")
        try {
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                f.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024); var total = 0L
                    while (true) { val n = input.read(buf); if (n < 0) break; total += n; if (total > MAX_APK_BYTES) return null; out.write(buf, 0, n) }
                }
            } ?: return null
            val pm = ctx.packageManager
            var pi = pm.getPackageArchiveInfo(f.path, baseFlags) ?: return null
            if (signers(pi).isEmpty()) pm.getPackageArchiveInfo(f.path, baseFlags and PackageManager.GET_SIGNING_CERTIFICATES.inv() or PackageManager.GET_SIGNATURES)?.let { pi = it }
            pi.applicationInfo?.let { it.sourceDir = f.path; it.publicSourceDir = f.path }
            return facts(ctx, pi, installed = false)
        } finally {
            f.delete()
        }
    }

    @Suppress("DEPRECATION")
    private fun signers(pi: PackageInfo): List<String> {
        val sigs: Array<Signature>? = if (Build.VERSION.SDK_INT >= 28 && pi.signingInfo != null) pi.signingInfo!!.apkContentsSigners else pi.signatures
        return sigs.orEmpty().map { s -> FileHasher.hex(MessageDigest.getInstance("SHA-256").digest(s.toByteArray())).chunked(2).joinToString(":").uppercase() }
    }

    private fun facts(ctx: Context, pi: PackageInfo, installed: Boolean): AppFacts {
        val pm = ctx.packageManager
        val ai = pi.applicationInfo
        val installer = if (!installed) null else runCatching {
            if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pi.packageName).installingPackageName
            else @Suppress("DEPRECATION") pm.getInstallerPackageName(pi.packageName)
        }.getOrNull()
        val exported = buildList {
            pi.activities?.filter { it.exported }?.forEach { add("Actividad " + short(it.name, pi.packageName)) }
            pi.services?.filter { it.exported }?.forEach { add("Servicio " + short(it.name, pi.packageName)) }
            pi.receivers?.filter { it.exported }?.forEach { add("Receptor " + short(it.name, pi.packageName)) }
            pi.providers?.filter { it.exported }?.forEach { add("Proveedor " + short(it.name, pi.packageName)) }
        }
        @Suppress("DEPRECATION")
        return AppFacts(
            packageName = pi.packageName,
            label = ai?.let { runCatching { it.loadLabel(pm).toString() }.getOrNull() } ?: pi.packageName,
            versionName = pi.versionName,
            versionCode = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong(),
            minSdk = if (Build.VERSION.SDK_INT >= 24) ai?.minSdkVersion else null,
            targetSdk = ai?.targetSdkVersion ?: 0,
            permissions = pi.requestedPermissions?.toList().orEmpty(),
            signers = signers(pi),
            debuggable = ai != null && (ai.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0,
            installer = installer,
            exported = exported,
            system = ai != null && (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            installed = installed,
        )
    }

    private fun short(name: String, pkg: String) = if (name.startsWith("$pkg.")) name.removePrefix(pkg) else name
}
