package com.allthis.feature.finder

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.AllThisData
import com.allthis.core.finder.Conditional
import com.allthis.core.finder.FinderErrorKind
import com.allthis.core.finder.FinderException
import com.allthis.core.finder.FollowCheck
import com.allthis.core.finder.FollowLogic
import com.allthis.core.notifications.AllThisNotifications
import java.util.concurrent.TimeUnit

/**
 * «Avísame de versiones nuevas»: WorkManager periódico (mínimo 6 h, con red). Android decide el momento exacto,
 * así que el aviso puede llegar horas después de la publicación. Cada repositorio guarda la última etiqueta vista:
 * nunca se avisa dos veces de la misma.
 */
class FinderFollowWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val data = FinderStore.load(ctx)
        if (data.follows.isEmpty()) return Result.success()
        val now = System.currentTimeMillis()
        var notified = 0
        var errors = 0
        for (f in data.follows) {
            val check = try {
                when (val r = FinderNet.github.releasesIfChanged(f.fullName, f.etag)) {
                    Conditional.NotModified -> FollowCheck(f.copy(lastCheckAt = now, lastError = null), null)
                    is Conditional.Fresh -> FollowLogic.check(f, r.value, now).let { it.copy(updated = it.updated.copy(etag = r.etag)) }
                }
            } catch (e: FinderException) {
                errors++
                FinderStore.update(ctx) { d -> d.copy(follows = d.follows.map { if (it.fullName == f.fullName) it.copy(lastCheckAt = now, lastError = e.message) else it }) }
                if (e.kind == FinderErrorKind.RATE_LIMITED) break else continue
            }
            // Se guarda ANTES de avisar: si el aviso falla no se repite en el siguiente ciclo.
            FinderStore.update(ctx) { d -> d.copy(follows = d.follows.map { if (it.fullName == f.fullName) check.updated else it }) }
            val rel = check.notify ?: continue
            if (!data.settings.notify) continue
            val hidden = runCatching { AllThisData.get.access.isProtected(ModuleIds.FINDER) }.getOrDefault(false)
            val shown = AllThisNotifications.show(ctx, AllThisNotifications.Content(
                id = 0x4600_0000 + (f.fullName.hashCode() and 0xFFFFF),
                title = if (hidden) "File Finder" else "Nueva versión de ${f.fullName}",
                text = if (hidden) "Abre AllThis para ver el detalle" else "${rel.tag}${if (rel.prerelease) " (prerelease)" else ""} · toca para verla en File Finder",
                alarm = false, vibrate = true, soundUri = null, contentIntent = openFinder(ctx),
                hideOnLockScreen = true, category = NotificationCompat.CATEGORY_STATUS, modules = listOf(ModuleIds.FINDER),
                publicText = "Hay una versión nueva",
            ))
            if (shown) notified++
        }
        // Diagnóstico solo con cifras: nunca repositorios, etiquetas ni el token.
        runCatching { AllThisData.get.diagnostics.log("NODE-FND", if (errors > 0) "WARN" else "INFO", "follow check repos=${data.follows.size} notified=$notified errors=$errors") }
        return Result.success()
    }

    companion object {
        const val WORK = "allthis-finder-follow"

        /** Programa o cancela según haya repositorios seguidos y avisos activados. Idempotente. */
        fun sync(context: Context, hasFollows: Boolean, notify: Boolean, hours: Int) {
            val wm = WorkManager.getInstance(context)
            if (!hasFollows || !notify) { wm.cancelUniqueWork(WORK); return }
            val req = PeriodicWorkRequestBuilder<FinderFollowWorker>(FollowLogic.clampHours(hours).toLong(), TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
        }

        fun openFinder(context: Context): PendingIntent {
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent(Intent.ACTION_MAIN).setPackage(context.packageName)
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            launch.data = Uri.parse("allthis://module/${ModuleIds.FINDER}")
            launch.putExtra("com.allthis.OPEN_MODULE", ModuleIds.FINDER)
            return PendingIntent.getActivity(context, ModuleIds.FINDER.hashCode(), launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
