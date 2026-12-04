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
    val tasks = TaskRepository(database.taskDao(), schedulerProvider, clock, diagnostics)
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
    val search = SearchRepository(database.searchDao(), clock)
    val searchIndexer = SearchIndexer(database.searchDao(), search, events, tasks, notes, documents, inbox)
    val ics = IcsService(events, tasks, clock, diagnostics)
    val prefs = PreferencesRepository(context.applicationContext)
    /** Ajustes de seguridad del dispositivo: nunca se incluyen en las copias. */
    val security = SecurityPrefsRepository(context.applicationContext)
    val appContext: Context get() = context
    val demo = DemoSeeder(events, tasks, notes, database.eventDao(), database.taskDao(), database.noteDao(), clock, inbox, database.inboxDao())
    val scheduler: ReminderScheduler get() = schedulerProvider()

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
