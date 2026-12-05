package com.allthis.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.allthis.core.database.entity.QrHistoryEntity
import com.allthis.core.database.entity.ToolTimerEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface QrHistoryDao {
    @Query("SELECT * FROM qr_history ORDER BY createdAt DESC, id DESC")
    fun observe(): Flow<List<QrHistoryEntity>>

    @Query("SELECT * FROM qr_history ORDER BY createdAt DESC, id DESC")
    suspend fun all(): List<QrHistoryEntity>

    @Query("SELECT * FROM qr_history WHERE id = :id")
    suspend fun get(id: Long): QrHistoryEntity?

    @Query("SELECT * FROM qr_history WHERE raw = :raw AND source = :source LIMIT 1")
    suspend fun find(raw: String, source: String): QrHistoryEntity?

    @Upsert suspend fun upsert(e: QrHistoryEntity): Long

    @Query("DELETE FROM qr_history WHERE id = :id")
    suspend fun delete(id: Long)

    /** Vaciar el historial: los favoritos se conservan. */
    @Query("DELETE FROM qr_history WHERE favorite = 0")
    suspend fun clearNonFavorites(): Int

    @Query("DELETE FROM qr_history WHERE isDemo = 1")
    suspend fun deleteDemo()
}

@Dao
interface TimerDao {
    @Query("SELECT * FROM tool_timers ORDER BY sortOrder, id")
    fun observe(): Flow<List<ToolTimerEntity>>

    @Query("SELECT * FROM tool_timers ORDER BY sortOrder, id")
    suspend fun all(): List<ToolTimerEntity>

    @Query("SELECT * FROM tool_timers WHERE id = :id")
    suspend fun get(id: Long): ToolTimerEntity?

    @Query("SELECT * FROM tool_timers WHERE taskId = :taskId LIMIT 1")
    suspend fun byTask(taskId: Long): ToolTimerEntity?

    @Upsert suspend fun upsert(e: ToolTimerEntity): Long

    @Query("DELETE FROM tool_timers WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM tool_timers WHERE isDemo = 1")
    suspend fun demo(): List<ToolTimerEntity>
}
