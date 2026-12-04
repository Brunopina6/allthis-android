package com.allthis.app

import android.app.Application
import androidx.work.Configuration
import com.allthis.core.alarms.Alarms
import com.allthis.core.data.AllThisData
import com.allthis.core.backup.AutoBackup
import com.allthis.core.backup.BackupSettingsRepository
import com.allthis.core.backup.Backups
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
        // Avisos de presupuesto (con texto genérico si Finanzas está protegido).
        com.allthis.core.bank.BudgetNotifier.install(this, data)
        // Restauración interrumpida (p. ej. el teléfono se apagó): se completa o se descarta antes de usar los datos.
        runCatching { Backups.engine(data).recoverInterrupted() }
        // Copias descifradas de la bóveda que pudieran haber quedado de una sesión anterior.
        runCatching { data.files.clearPlainCache() }
        // Documentos de la bóveda guardados con versiones anteriores: se cifran también título, etiquetas y nombre de archivo.
        appScope.launch { runCatching { data.documents.protectLegacyVaultMetadata() } }
        // Categorías de gasto predefinidas (idempotente; no toca las del usuario).
        appScope.launch { runCatching { data.finance.ensureCategories() } }
        AppLockController.install()
        appScope.launch { data.security.prefs.collect { AppLockController.prefs = it } }
        appScope.launch { runCatching { AutoBackup.schedule(this@AllThisApplication, BackupSettingsRepository(this@AllThisApplication).current()) } }
        Alarms.start(this)
        // Índice del buscador universal: se mantiene al día mientras la app está viva.
        data.searchIndexer.start(appScope)
        // OCR pendiente de una sesión anterior (p. ej. la app se cerró a mitad).
        appScope.launch { runCatching { if (data.documents.pendingOcr().isNotEmpty()) data.ocrScheduler.enqueue() } }
        // Al arrancar: cerrar ciclos vencidos y garantizar que todas las alarmas estén programadas (idempotente).
        appScope.launch { runCatching { AllThisData.get.scheduler.rescheduleAll() } }
    }
}
