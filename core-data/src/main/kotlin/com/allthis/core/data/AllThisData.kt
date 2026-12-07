package com.allthis.core.data

import android.content.Context
import com.allthis.core.data.prefs.PreferencesRepository
import com.allthis.core.data.files.FileStore
import com.allthis.core.data.repository.DiagnosticsRepository
import com.allthis.core.data.repository.DocumentRepository
import com.allthis.core.data.repository.IcsService
import com.allthis.core.data.repository.InboxRepository
import com.allthis.core.data.repository.OcrScheduler
import com.allthis.core.data.repository.SearchIndexer
import com.allthis.core.data.repository.EventRepository
import com.allthis.core.data.repository.NoteRepository
import com.allthis.core.data.repository.SearchRepository
import com.allthis.core.data.repository.TaskRepository
import com.allthis.core.database.AllThisDatabase
import com.allthis.core.data.prefs.SecurityPrefsRepository
import com.allthis.core.security.AndroidKeystoreWrapper
import com.allthis.core.security.KeyWrapper
import com.allthis.core.security.SecretStore
import com.allthis.core.security.VaultCipher

/**
 * Contenedor de dependencias de datos (DI manual, ligera y sin reflexión).
 * Se inicializa una vez en Application.onCreate. El planificador se resuelve de forma perezosa.
 */
class AllThisData private constructor(
    private val context: Context,
    val database: AllThisDatabase,
    private val schedulerProvider: () -> ReminderScheduler,
    val clock: Clock,
) {
    val diagnostics = DiagnosticsRepository(database.diagnosticDao(), clock)
    val events = EventRepository(database.eventDao(), schedulerProvider, clock, diagnostics)
    val tasks = TaskRepository(database.taskDao(), schedulerProvider, clock, diagnostics) { access.locked }
    val notes = NoteRepository(database.noteDao(), clock)
    /**
     * Envoltorio de claves del dispositivo. Por defecto Android Keystore; las pruebas lo sustituyen
     * ANTES del primer uso de [secrets].
     */
    @Volatile var keyWrapper: KeyWrapper = AndroidKeystoreWrapper()
    val secrets: SecretStore by lazy { SecretStore(context, keyWrapper) }
    val vault: VaultCipher by lazy { VaultCipher(secrets) }
    val files = FileStore(context, database.fileDao(), clock) { vault }
    @Volatile var ocrScheduler: OcrScheduler = OcrScheduler { }
    val documents = DocumentRepository(database.documentDao(), database.fileDao(), files, tasks, clock, diagnostics, { ocrScheduler }) { vault }
    val inbox = InboxRepository(database.inboxDao(), tasks, notes, documents, clock, diagnostics)
    /** Avisos de presupuesto: la app los conecta con el sistema de notificaciones. */
    @Volatile var financeAlerts: com.allthis.core.data.repository.FinanceAlerts = com.allthis.core.data.repository.FinanceAlerts { _, _, _, _, _ -> }
    val finance = com.allthis.core.data.repository.FinanceRepository(database.financeDao(), tasks, clock, diagnostics, { access }, { financeAlerts })
    val work = com.allthis.core.data.repository.WorkRepository(database.workDao(), documents, clock, diagnostics) { vault }
    val places = com.allthis.core.data.repository.PlaceRepository(database.placeDao(), tasks, clock, diagnostics)
    /** Red sustituible en pruebas (nunca se descargan datos reales en los tests). */
    @Volatile var dataFetcher: com.allthis.core.data.repository.DataFetcher = com.allthis.core.data.repository.HttpDataFetcher("AllThis/0.7 (Android; app personal)")
    val mobility = com.allthis.core.data.repository.MobilityRepository(context.cacheDir, database.garageDao(), clock, diagnostics) { dataFetcher }
    /** A2 · Monedas: tipos oficiales del BCE (caché de 6 h). */
    val currency = com.allthis.core.data.repository.CurrencyRepository(context.cacheDir, clock, diagnostics) { dataFetcher }
    val garage = com.allthis.core.data.repository.GarageRepository(database.garageDao(), tasks, finance, clock, diagnostics)
    val shopping = com.allthis.core.data.repository.ShoppingRepository(database.shoppingDao(), finance, clock, diagnostics)
    val family = com.allthis.core.data.repository.FamilyRepository(database.familyDao(), events, clock, diagnostics)
    val health = com.allthis.core.data.repository.HealthRepository(database.healthDao(), tasks, clock, diagnostics)
    val home = com.allthis.core.data.repository.HomeRepository(database.homeDao(), tasks, finance, clock, diagnostics)
    val orders = com.allthis.core.data.repository.OrderRepository(database.orderDao(), database.homeDao(), tasks, finance, clock, diagnostics)
    val mobilityPrefs = com.allthis.core.data.prefs.MobilityPrefs(context.applicationContext)
    // Ampliación A1 (Agenda)
    val lastTime = com.allthis.core.data.repository.LastTimeRepository(database.lastTimeDao(), tasks, clock, diagnostics)
    val errands = com.allthis.core.data.repository.ErrandRepository(database.errandDao(), tasks, clock, diagnostics)
    val routines = com.allthis.core.data.repository.RoutineRepository(database.routineDao(), tasks, clock, diagnostics)
    // Ampliación A2 (Herramientas)
    val qrHistory = com.allthis.core.data.repository.QrHistoryRepository(database.qrHistoryDao(), clock, diagnostics) { prefs.current().qrHistory }
    val timers = com.allthis.core.data.repository.TimerRepository(database.timerDao(), tasks, clock, diagnostics)
    // 0.9.18: registros personales y ciclo menstrual
    val records = com.allthis.core.data.repository.RecordRepository(database.lifeRecordDao(), tasks, clock, diagnostics)
    val cycle by lazy { com.allthis.core.data.repository.CycleRepository(database.cycleDao(), tasks, prefs, clock, diagnostics) }
    /** 0.9.21: Mi garaje › aparcamiento y trayectos (sobre los registros). */
    val carLog = com.allthis.core.data.repository.CarLogRepository(records, garage, clock, diagnostics)
    val summary = com.allthis.core.data.repository.DailySummaryBuilder(tasks, events, routines, errands, lastTime, shopping, finance)
    val search = SearchRepository(database.searchDao(), clock)
    val searchIndexer = SearchIndexer(database.searchDao(), search, events, tasks, notes, documents, inbox, finance, work, garage, shopping, places, family, health, home, orders, errands, lastTime, routines, records)
    val ics = IcsService(events, tasks, clock, diagnostics)
    val prefs = PreferencesRepository(context.applicationContext)
    /** Ajustes de seguridad del dispositivo: nunca se incluyen en las copias. */
    val security = SecurityPrefsRepository(context.applicationContext)
    /** Qué módulos protegidos están bloqueados ahora (Inicio, buscador, avisos). */
    val access = com.allthis.core.data.security.ModuleAccess(security)
    val appContext: Context get() = context
    val demo4 = Phase4Demo(finance, work, database.financeDao(), database.workDao(), tasks)
    val demo5 = Phase5Demo(garage, shopping, database.garageDao(), database.shoppingDao(), database.placeDao(), tasks)
    val demo7 = Phase7Demo(lastTime, errands, routines)
    val demoA2 = A2Demo(qrHistory, timers, database.qrHistoryDao())
    val demoRecords by lazy { RecordsDemo(records, cycle, clock) }
    val demo6 = Phase6Demo(family, health, home, orders, database.familyDao(), database.healthDao(), database.homeDao(), database.orderDao())
    val demo = DemoSeeder(events, tasks, notes, database.eventDao(), database.taskDao(), database.noteDao(), clock, inbox, database.inboxDao())
    val scheduler: ReminderScheduler get() = schedulerProvider()

    init {
        // «Hecho» en el aviso de una rutina o de «toca» lo registra su nodo.
        tasks.onDone = { id -> if (!routines.onTaskDone(id) && !timers.onTaskDone(id) && !garage.onTaskDone(id) && !records.onTaskDone(id)) lastTime.onTaskDone(id) }
    }

    companion object {
        @Volatile private var instance: AllThisData? = null

        fun init(context: Context, schedulerProvider: () -> ReminderScheduler, database: AllThisDatabase? = null, clock: Clock = SystemClock): AllThisData =
            synchronized(this) {
                // Una instancia por proceso/aplicación. Si la Application cambia (p. ej. entre pruebas), se recrea.
                instance?.takeIf { it.context === context.applicationContext }
                    ?: AllThisData(context.applicationContext, database ?: AllThisDatabase.create(context), schedulerProvider, clock).also { instance = it }
            }

        val get: AllThisData get() = checkNotNull(instance) { "AllThisData no inicializado" }

        /** Solo pruebas. */
        fun reset() { instance = null }
    }
}
