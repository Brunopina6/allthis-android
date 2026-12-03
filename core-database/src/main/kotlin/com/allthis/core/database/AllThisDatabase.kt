package com.allthis.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.allthis.core.database.dao.DiagnosticDao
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
    ],
    version = AllThisDatabase.VERSION,
    exportSchema = true,
)
abstract class AllThisDatabase : RoomDatabase() {
    abstract fun eventDao(): EventDao
    abstract fun taskDao(): TaskDao
    abstract fun noteDao(): NoteDao
    abstract fun diagnosticDao(): DiagnosticDao

    companion object {
        const val VERSION = 1
        const val NAME = "allthis.db"

        fun create(context: Context): AllThisDatabase =
            Room.databaseBuilder(context.applicationContext, AllThisDatabase::class.java, NAME)
                // Sin destructive migration: nunca se borran datos del usuario al actualizar.
                .build()

        fun inMemory(context: Context): AllThisDatabase =
            Room.inMemoryDatabaseBuilder(context, AllThisDatabase::class.java).allowMainThreadQueries().build()
    }
}
