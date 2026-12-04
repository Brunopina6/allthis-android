package com.allthis.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.allthis.core.database.entity.FamilyEventLinkEntity
import com.allthis.core.database.entity.FamilyMemberEntity
import com.allthis.core.database.entity.HealthAppointmentEntity
import com.allthis.core.database.entity.HealthDoseTaskEntity
import com.allthis.core.database.entity.HealthMedEntity
import com.allthis.core.database.entity.HealthRecordEntity
import com.allthis.core.database.entity.HomeItemEntity
import com.allthis.core.database.entity.HomeLogEntity
import com.allthis.core.database.entity.HomeMaintenanceEntity
import com.allthis.core.database.entity.OrderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FamilyDao {
    @Query("SELECT * FROM family_members ORDER BY name COLLATE NOCASE")
    fun observeMembers(): Flow<List<FamilyMemberEntity>>

    @Query("SELECT * FROM family_members WHERE id = :id")
    suspend fun member(id: Long): FamilyMemberEntity?

    @Query("SELECT * FROM family_members")
    suspend fun allMembers(): List<FamilyMemberEntity>

    @Upsert suspend fun upsertMember(m: FamilyMemberEntity): Long

    @Query("DELETE FROM family_members WHERE id = :id")
    suspend fun deleteMember(id: Long)

    @Query("SELECT * FROM family_event_links")
    fun observeLinks(): Flow<List<FamilyEventLinkEntity>>

    @Query("SELECT * FROM family_event_links")
    suspend fun allLinks(): List<FamilyEventLinkEntity>

    @Query("SELECT * FROM family_event_links WHERE eventId = :eventId")
    suspend fun link(eventId: Long): FamilyEventLinkEntity?

    @Upsert suspend fun upsertLink(l: FamilyEventLinkEntity)

    @Query("DELETE FROM family_event_links WHERE eventId = :eventId")
    suspend fun deleteLink(eventId: Long)

    @Query("UPDATE family_event_links SET memberId = NULL WHERE memberId = :memberId")
    suspend fun unlinkMember(memberId: Long)

    @Query("SELECT id FROM family_members WHERE isDemo = 1")
    suspend fun demoMemberIds(): List<Long>

    @Query("SELECT eventId FROM family_event_links WHERE isDemo = 1")
    suspend fun demoLinkedEvents(): List<Long>
}

@Dao
interface HealthDao {
    @Query("SELECT * FROM health_meds ORDER BY active DESC, name COLLATE NOCASE")
    fun observeMeds(): Flow<List<HealthMedEntity>>

    @Query("SELECT * FROM health_meds")
    suspend fun allMeds(): List<HealthMedEntity>

    @Query("SELECT * FROM health_meds WHERE id = :id")
    suspend fun med(id: Long): HealthMedEntity?

    @Upsert suspend fun upsertMed(m: HealthMedEntity): Long

    @Query("DELETE FROM health_meds WHERE id = :id")
    suspend fun deleteMed(id: Long)

    @Query("SELECT * FROM health_dose_tasks WHERE medId = :medId ORDER BY dueAt")
    suspend fun doseTasks(medId: Long): List<HealthDoseTaskEntity>

    @Upsert suspend fun upsertDoseTask(d: HealthDoseTaskEntity)

    @Query("DELETE FROM health_dose_tasks WHERE medId = :medId AND dueAt = :dueAt")
    suspend fun deleteDoseTask(medId: Long, dueAt: Long)

    @Query("SELECT * FROM health_appointments ORDER BY at")
    fun observeAppointments(): Flow<List<HealthAppointmentEntity>>

    @Query("SELECT * FROM health_appointments WHERE id = :id")
    suspend fun appointment(id: Long): HealthAppointmentEntity?

    @Upsert suspend fun upsertAppointment(a: HealthAppointmentEntity): Long

    @Query("DELETE FROM health_appointments WHERE id = :id")
    suspend fun deleteAppointment(id: Long)

    @Query("SELECT * FROM health_records ORDER BY date DESC, createdAt DESC")
    fun observeRecords(): Flow<List<HealthRecordEntity>>

    @Query("SELECT * FROM health_records WHERE id = :id")
    suspend fun record(id: Long): HealthRecordEntity?

    @Upsert suspend fun upsertRecord(r: HealthRecordEntity): Long

    @Query("DELETE FROM health_records WHERE id = :id")
    suspend fun deleteRecord(id: Long)

    @Query("SELECT id FROM health_meds WHERE isDemo = 1")
    suspend fun demoMedIds(): List<Long>

    @Query("SELECT id FROM health_appointments WHERE isDemo = 1")
    suspend fun demoAppointmentIds(): List<Long>

    @Query("DELETE FROM health_records WHERE isDemo = 1")
    suspend fun deleteDemoRecords()
}

@Dao
interface HomeDao {
    @Query("SELECT * FROM home_items WHERE archived = 0 ORDER BY room COLLATE NOCASE, name COLLATE NOCASE")
    fun observeItems(): Flow<List<HomeItemEntity>>

    @Query("SELECT * FROM home_items")
    suspend fun allItems(): List<HomeItemEntity>

    @Query("SELECT * FROM home_items WHERE id = :id")
    suspend fun item(id: Long): HomeItemEntity?

    @Upsert suspend fun upsertItem(i: HomeItemEntity): Long

    @Query("DELETE FROM home_items WHERE id = :id")
    suspend fun deleteItem(id: Long)

    @Query("SELECT * FROM home_maintenance ORDER BY nextDue")
    fun observeMaintenance(): Flow<List<HomeMaintenanceEntity>>

    @Query("SELECT * FROM home_maintenance WHERE id = :id")
    suspend fun maintenance(id: Long): HomeMaintenanceEntity?

    @Query("SELECT * FROM home_maintenance WHERE itemId = :itemId")
    suspend fun maintenanceOf(itemId: Long): List<HomeMaintenanceEntity>

    @Upsert suspend fun upsertMaintenance(m: HomeMaintenanceEntity): Long

    @Query("DELETE FROM home_maintenance WHERE id = :id")
    suspend fun deleteMaintenance(id: Long)

    @Query("SELECT * FROM home_logs ORDER BY date DESC, createdAt DESC")
    fun observeLogs(): Flow<List<HomeLogEntity>>

    @Query("SELECT * FROM home_logs WHERE id = :id")
    suspend fun log(id: Long): HomeLogEntity?

    @Upsert suspend fun upsertLog(l: HomeLogEntity): Long

    @Query("DELETE FROM home_logs WHERE id = :id")
    suspend fun deleteLog(id: Long)

    @Query("UPDATE home_logs SET itemId = NULL WHERE itemId = :itemId")
    suspend fun unlinkLogs(itemId: Long)

    @Query("SELECT id FROM home_items WHERE isDemo = 1")
    suspend fun demoItemIds(): List<Long>

    @Query("SELECT id FROM home_maintenance WHERE isDemo = 1")
    suspend fun demoMaintenanceIds(): List<Long>

    @Query("DELETE FROM home_logs WHERE isDemo = 1")
    suspend fun deleteDemoLogs()
}

@Dao
interface OrderDao {
    @Query("SELECT * FROM orders ORDER BY orderDate DESC, createdAt DESC")
    fun observeOrders(): Flow<List<OrderEntity>>

    @Query("SELECT * FROM orders")
    suspend fun all(): List<OrderEntity>

    @Query("SELECT * FROM orders WHERE id = :id")
    suspend fun get(id: Long): OrderEntity?

    @Upsert suspend fun upsert(o: OrderEntity): Long

    @Query("DELETE FROM orders WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT id FROM orders WHERE isDemo = 1")
    suspend fun demoIds(): List<Long>
}
