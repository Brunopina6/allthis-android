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
        // v4: finanzas y trabajo
        com.allthis.core.database.entity.FinCategoryEntity::class, com.allthis.core.database.entity.FinTransactionEntity::class,
        com.allthis.core.database.entity.FinMerchantRuleEntity::class, com.allthis.core.database.entity.FinBudgetEntity::class,
        com.allthis.core.database.entity.FinReceiptEntity::class, com.allthis.core.database.entity.FinReceiptItemEntity::class,
        com.allthis.core.database.entity.FinSubscriptionEntity::class, com.allthis.core.database.entity.FinSubscriptionPriceEntity::class,
        com.allthis.core.database.entity.FinLoanEntity::class, com.allthis.core.database.entity.FinLoanEventEntity::class,
        com.allthis.core.database.entity.WorkJobEntity::class, com.allthis.core.database.entity.WorkShiftTypeEntity::class,
        com.allthis.core.database.entity.WorkDayEntity::class, com.allthis.core.database.entity.WorkOvertimeEntity::class,
        com.allthis.core.database.entity.WorkPayslipEntity::class, com.allthis.core.database.entity.WorkAbsenceEntity::class,
        // v5: lugares, garaje, movilidad y lista de la compra
        com.allthis.core.database.entity.PlaceEntity::class, com.allthis.core.database.entity.VehicleEntity::class,
        com.allthis.core.database.entity.VehicleLogEntity::class, com.allthis.core.database.entity.MobFavoriteEntity::class,
        com.allthis.core.database.entity.MobPriceEntity::class, com.allthis.core.database.entity.ShoppingItemEntity::class,
        // v6: familia, salud, hogar e inventario, pedidos y garantías
        com.allthis.core.database.entity.FamilyMemberEntity::class, com.allthis.core.database.entity.FamilyEventLinkEntity::class,
        com.allthis.core.database.entity.HealthMedEntity::class, com.allthis.core.database.entity.HealthDoseTaskEntity::class,
        com.allthis.core.database.entity.HealthAppointmentEntity::class, com.allthis.core.database.entity.HealthRecordEntity::class,
        com.allthis.core.database.entity.HomeItemEntity::class, com.allthis.core.database.entity.HomeMaintenanceEntity::class,
        com.allthis.core.database.entity.HomeLogEntity::class, com.allthis.core.database.entity.OrderEntity::class,
        // v7: última vez, gestiones y rutinas (y columnas de insistencia en tasks)
        com.allthis.core.database.entity.LastTimeItemEntity::class, com.allthis.core.database.entity.LastTimeLogEntity::class,
        com.allthis.core.database.entity.ErrandEntity::class, com.allthis.core.database.entity.ErrandLogEntity::class,
        com.allthis.core.database.entity.RoutineEntity::class, com.allthis.core.database.entity.RoutineStepEntity::class,
        com.allthis.core.database.entity.RoutineRunEntity::class,
        // v8: historial de QR y temporizadores (A2)
        com.allthis.core.database.entity.QrHistoryEntity::class, com.allthis.core.database.entity.ToolTimerEntity::class,
        // v9: registros personales y ciclo menstrual (0.9.18)
        com.allthis.core.database.entity.LifeRecordEntity::class, com.allthis.core.database.entity.LifeRecordLogEntity::class,
        com.allthis.core.database.entity.CycleDayEntity::class,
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
    abstract fun financeDao(): com.allthis.core.database.dao.FinanceDao
    abstract fun workDao(): com.allthis.core.database.dao.WorkDao
    abstract fun placeDao(): com.allthis.core.database.dao.PlaceDao
    abstract fun garageDao(): com.allthis.core.database.dao.GarageDao
    abstract fun shoppingDao(): com.allthis.core.database.dao.ShoppingDao
    abstract fun familyDao(): com.allthis.core.database.dao.FamilyDao
    abstract fun healthDao(): com.allthis.core.database.dao.HealthDao
    abstract fun homeDao(): com.allthis.core.database.dao.HomeDao
    abstract fun orderDao(): com.allthis.core.database.dao.OrderDao
    abstract fun lastTimeDao(): com.allthis.core.database.dao.LastTimeDao
    abstract fun errandDao(): com.allthis.core.database.dao.ErrandDao
    abstract fun routineDao(): com.allthis.core.database.dao.RoutineDao
    abstract fun qrHistoryDao(): com.allthis.core.database.dao.QrHistoryDao
    abstract fun timerDao(): com.allthis.core.database.dao.TimerDao
    abstract fun lifeRecordDao(): com.allthis.core.database.dao.LifeRecordDao
    abstract fun cycleDao(): com.allthis.core.database.dao.CycleDao

    companion object {
        const val VERSION = 9
        const val NAME = "allthis.db"

        fun create(context: Context): AllThisDatabase =
            Room.databaseBuilder(context.applicationContext, AllThisDatabase::class.java, NAME)
                // Sin destructive migration: nunca se borran datos del usuario al actualizar.
                .addMigrations(*MIGRATIONS)
                .build()

        val MIGRATIONS: Array<Migration> get() = arrayOf(Migrations.M1_2, Migrations.M2_3, Migrations.M3_4, Migrations.M4_5, Migrations.M5_6, Migrations.M6_7, Migrations.M7_8, Migrations.M8_9)

        fun inMemory(context: Context): AllThisDatabase =
            Room.inMemoryDatabaseBuilder(context, AllThisDatabase::class.java).allowMainThreadQueries().build()
    }
}
