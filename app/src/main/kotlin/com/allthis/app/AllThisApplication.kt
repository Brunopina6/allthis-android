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
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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
        // Al proteger un módulo (o al arrancar), las notificaciones ya visibles que dependan de él se ocultan al instante.
        appScope.launch {
            data.security.prefs.map { it.protectedModules }.distinctUntilChanged().collect {
                runCatching { Alarms.refreshProtectedNotifications(this@AllThisApplication) }
            }
        }
        // Atajos al mantener pulsado el icono (A10).
        QuickAccess.installShortcuts(this)
        // Widget de escritorio: se repinta cuando cambian cuentas atrás, tareas, tema o bloqueo (con un respiro de 1 s).
        appScope.launch {
            @OptIn(kotlinx.coroutines.FlowPreview::class)
            kotlinx.coroutines.flow.combine(
                data.events.observeEvents(), data.tasks.observeTasks(), data.prefs.prefs, data.security.prefs,
            ) { _, _, _, _ -> Unit }.debounce(1_000).collect {
                runCatching { com.allthis.app.widget.AllThisWidget.refresh(this@AllThisApplication) }
            }
        }
        // Cada copia correcta se sube también a Google Drive si el usuario lo ha conectado (NODE-NUB).
        com.allthis.core.cloud.CloudHooks.install(this)
        appScope.launch { runCatching { AutoBackup.schedule(this@AllThisApplication, BackupSettingsRepository(this@AllThisApplication).current()) } }
        // Lector de avisos de pagos (NODE-BNK): tras una actualización Android no siempre lo reconecta solo.
        appScope.launch {
            runCatching {
                if (com.allthis.core.bank.BankNotificationSettings(this@AllThisApplication).ensureConnected()) {
                    data.diagnostics.log("NODE-BNK", "INFO", "rebind requested at app start")
                }
            }
        }
        Alarms.start(this)
        // Geovallas de domicilio y recordatorios por ubicación: se mantienen al día con los lugares y avisos.
        com.allthis.core.location.PlaceGeofences.watch(this, appScope)
        // Índice del buscador universal: se mantiene al día mientras la app está viva.
        data.searchIndexer.start(appScope)
        // OCR pendiente de una sesión anterior (p. ej. la app se cerró a mitad).
        appScope.launch { runCatching { if (data.documents.pendingOcr().isNotEmpty()) data.ocrScheduler.enqueue() } }
        // Al arrancar: cerrar ciclos vencidos y garantizar que todas las alarmas estén programadas (idempotente).
        appScope.launch { runCatching { AllThisData.get.health.refreshAllDoses() }; runCatching { AllThisData.get.scheduler.rescheduleAll() } }
    }
}
