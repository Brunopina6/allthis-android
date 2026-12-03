package com.allthis.app

import android.app.Application
import androidx.work.Configuration
import com.allthis.core.alarms.Alarms
import com.allthis.core.data.AllThisData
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
        AllThisData.init(this, schedulerProvider = { scheduler })
        Alarms.start(this)
        // Al arrancar: cerrar ciclos vencidos y garantizar que todas las alarmas estén programadas (idempotente).
        appScope.launch { runCatching { AllThisData.get.scheduler.rescheduleAll() } }
    }
}
