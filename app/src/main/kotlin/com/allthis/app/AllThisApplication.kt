package com.allthis.app

import android.app.Application
import androidx.work.Configuration
import com.allthis.core.alarms.Alarms
import com.allthis.core.data.AllThisData
import com.allthis.core.scan.OcrWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AllThisApplication : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setMinimumLoggingLevel(android.util.Log.WARN).build()

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        val scheduler by lazy { Alarms.createScheduler(this) }
        val data = AllThisData.init(this, schedulerProvider = { scheduler })
        data.ocrScheduler = OcrWorker.scheduler(this)
        Alarms.start(this)
        // Índice del buscador universal: se mantiene al día mientras la app está viva.
        data.searchIndexer.start(appScope)
        // OCR pendiente de una sesión anterior (p. ej. la app se cerró a mitad).
        appScope.launch { runCatching { if (data.documents.pendingOcr().isNotEmpty()) data.ocrScheduler.enqueue() } }
        // Al arrancar: cerrar ciclos vencidos y garantizar que todas las alarmas estén programadas (idempotente).
        appScope.launch { runCatching { AllThisData.get.scheduler.rescheduleAll() } }
    }
}
