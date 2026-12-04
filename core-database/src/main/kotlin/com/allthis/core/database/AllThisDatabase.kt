package com.allthis.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import com.allthis.core.database.dao.DiagnosticDao
import com.allthis.core.database.dao.DocumentDao
import com.allthis.core.database.dao.FileDao
import com.allthis.core.database.dao.InboxDao
import com.allthis.core.database.dao.SearchDao
import com.allthis.core.database.entity.DocumentEntity
import com.allthis.core.database.entity.InboxItemEntity
import com.allthis.core.database.entity.SearchHistoryEntity
import com.allthis.core.database.entity.SearchIndexEntity
import com.allthis.core.database.entity.StoredFileEntity
import com.allthis.core.database.dao.EventDao
import com.allthis.core.database.dao.NoteDao
import com.allthis.core.database.dao.TaskDao
import com.allthis.core.database.entity.DiagnosticLogEntity
import com.allthis.core.database.entity.EventAlertEntity
import com.allthis.core.database.entity.EventCycleEntity
import com.allthis.core.database.entity.EventEntity
import com.allthis.core.database.entity.NoteEntity
import com.allthis.core.database.entity.TaskEntity

@Database(
    entities = [
        EventEntity::class, EventAlertEntity::class, EventCycleEntity::class,
        TaskEntity::class, NoteEntity::class, DiagnosticLogEntity::class,
        StoredFileEntity::class, DocumentEntity::class, InboxItemEntity::class,
        SearchIndexEntity::class, SearchHistoryEntity::class,
    ],
    version = AllThisDatabase.VERSION,
    exportSchema = true,
)
abstract class AllThisDatabase : RoomDatabase() {
    abstract fun eventDao(): EventDao
    abstract fun taskDao(): TaskDao
    abstract fun noteDao(): NoteDao
    abstract fun diagnosticDao(): DiagnosticDao
    abstract fun fileDao(): FileDao
    abstract fun documentDao(): DocumentDao
    abstract fun inboxDao(): InboxDao
    abstract fun searchDao(): SearchDao

    companion object {
        const val VERSION = 3
        const val NAME = "allthis.db"

        fun create(context: Context): AllThisDatabase =
            Room.databaseBuilder(context.applicationContext, AllThisDatabase::class.java, NAME)
                // Sin destructive migration: nunca se borran datos del usuario al actualizar.
                .addMigrations(*MIGRATIONS)
                .build()

        val MIGRATIONS: Array<Migration> get() = arrayOf(Migrations.M1_2, Migrations.M2_3)

        fun inMemory(context: Context): AllThisDatabase =
            Room.inMemoryDatabaseBuilder(context, AllThisDatabase::class.java).allowMainThreadQueries().build()
    }
}
