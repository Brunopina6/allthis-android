package com.allthis.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.allthis.core.database.entity.CycleDayEntity
import com.allthis.core.database.entity.LifeRecordEntity
import com.allthis.core.database.entity.LifeRecordLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LifeRecordDao {
    @Query("SELECT * FROM life_records WHERE kind IN (:kinds) ORDER BY sortOrder, id")
    fun observe(kinds: List<String>): Flow<List<LifeRecordEntity>>

    @Query("SELECT * FROM life_records ORDER BY id")
    fun observeAll(): Flow<List<LifeRecordEntity>>

    @Query("SELECT * FROM life_records WHERE kind IN (:kinds) ORDER BY sortOrder, id")
    suspend fun byKinds(kinds: List<String>): List<LifeRecordEntity>

    @Query("SELECT * FROM life_records WHERE id = :id")
    suspend fun get(id: Long): LifeRecordEntity?

    @Query("SELECT * FROM life_records WHERE parentId = :parentId ORDER BY sortOrder, id")
    suspend fun children(parentId: Long): List<LifeRecordEntity>

    @Query("SELECT * FROM life_records WHERE reminderTaskId = :taskId LIMIT 1")
    suspend fun byTask(taskId: Long): LifeRecordEntity?

    @Upsert suspend fun upsert(e: LifeRecordEntity): Long

    @Query("DELETE FROM life_records WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT id FROM life_records WHERE isDemo = 1 AND parentId IS NULL")
    suspend fun demoRoots(): List<Long>

    // ---------------- historial
    @Query("SELECT l.* FROM life_record_logs l JOIN life_records r ON r.id = l.recordId WHERE r.kind IN (:kinds) ORDER BY l.date DESC, l.id DESC")
    fun observeLogs(kinds: List<String>): Flow<List<LifeRecordLogEntity>>

    @Query("SELECT * FROM life_record_logs WHERE recordId = :recordId ORDER BY date DESC, id DESC")
    suspend fun logs(recordId: Long): List<LifeRecordLogEntity>

    @Query("SELECT * FROM life_record_logs WHERE recordId = :recordId AND date = :date LIMIT 1")
    suspend fun logOn(recordId: Long, date: String): LifeRecordLogEntity?

    @Upsert suspend fun upsertLog(e: LifeRecordLogEntity): Long

    @Query("DELETE FROM life_record_logs WHERE id = :id")
    suspend fun deleteLog(id: Long)
}

@Dao
interface CycleDao {
    @Query("SELECT * FROM cycle_days ORDER BY date")
    fun observe(): Flow<List<CycleDayEntity>>

    @Query("SELECT * FROM cycle_days ORDER BY date")
    suspend fun all(): List<CycleDayEntity>

    @Query("SELECT * FROM cycle_days WHERE date = :date LIMIT 1")
    suspend fun on(date: String): CycleDayEntity?

    @Upsert suspend fun upsert(e: CycleDayEntity): Long

    @Query("DELETE FROM cycle_days WHERE date = :date")
    suspend fun deleteOn(date: String)

    @Query("DELETE FROM cycle_days WHERE isDemo = 1")
    suspend fun deleteDemo()
}
