package com.allthis.core.alarms

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.allthis.core.data.AllThisData
import java.util.concurrent.TimeUnit

/** Red de seguridad periódica: avanza ciclos vencidos y reprograma (idempotente). */
class MaintenanceWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = runCatching {
        val data = AllThisData.get
        // Avisos de toma de las próximas 48 h (antes de reprogramar, para que entren).
        runCatching { data.health.refreshAllDoses() }
        // Siguiente aviso de cada rutina activa.
        runCatching { data.routines.refreshAll() }
        // Avisos escalonados de ITV y seguro: etapas pasadas sin atender pasan a la siguiente (A3).
        runCatching { data.garage.refreshStages() }
        data.scheduler.rescheduleAll()
        data.diagnostics.prune()
        Result.success()
    }.getOrElse { Result.retry() }

    companion object {
        fun enqueue(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "allthis-maintenance",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<MaintenanceWorker>(12, TimeUnit.HOURS).build(),
            )
        }
    }
}
