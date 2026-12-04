package com.allthis.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.allthis.core.database.entity.DiagnosticLogEntity
import com.allthis.core.database.entity.EventAlertEntity
import com.allthis.core.database.entity.EventCycleEntity
import com.allthis.core.database.entity.EventEntity
import com.allthis.core.database.entity.NoteEntity
import com.allthis.core.database.entity.TaskEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface EventDao {
    @Query("SELECT * FROM events ORDER BY pinned DESC, targetAt ASC")
    fun observeAll(): Flow<List<EventEntity>>

    @Query("SELECT * FROM events WHERE id = :id")
    fun observe(id: Long): Flow<EventEntity?>

    @Query("SELECT * FROM events WHERE id = :id")
    suspend fun get(id: Long): EventEntity?

    @Query("SELECT * FROM events WHERE status = 'ACTIVE'")
    suspend fun getActive(): List<EventEntity>

    @Query("SELECT * FROM events")
    suspend fun getAll(): List<EventEntity>

    @Upsert
    suspend fun upsert(event: EventEntity): Long

    @Query("DELETE FROM events WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT id FROM events WHERE isDemo = 1")
    suspend fun demoIds(): List<Long>

    @Query("SELECT COUNT(*) FROM events")
    suspend fun count(): Int

    // Alertas
    @Query("SELECT * FROM event_alerts WHERE eventId = :eventId ORDER BY amount ASC")
    fun observeAlerts(eventId: Long): Flow<List<EventAlertEntity>>

    @Query("SELECT * FROM event_alerts WHERE eventId = :eventId")
    suspend fun getAlerts(eventId: Long): List<EventAlertEntity>

    @Query("SELECT * FROM event_alerts WHERE id = :id")
    suspend fun getAlert(id: Long): EventAlertEntity?

    @Query("SELECT * FROM event_alerts")
    suspend fun getAllAlerts(): List<EventAlertEntity>

    @Insert
    suspend fun insertAlerts(alerts: List<EventAlertEntity>)

    @Query("DELETE FROM event_alerts WHERE eventId = :eventId")
    suspend fun deleteAlerts(eventId: Long)

    @Query("UPDATE event_alerts SET firedCycle = :cycle WHERE id = :alertId")
    suspend fun markFired(alertId: Long, cycle: Int)

    @Transaction
    suspend fun replaceAlerts(eventId: Long, alerts: List<EventAlertEntity>) {
        deleteAlerts(eventId)
        insertAlerts(alerts.map { it.copy(id = 0, eventId = eventId) })
    }

    // Ciclos
    @Insert
    suspend fun insertCycle(cycle: EventCycleEntity)

    @Query("SELECT * FROM event_cycles WHERE eventId = :eventId ORDER BY cycleIndex DESC")
    fun observeCycles(eventId: Long): Flow<List<EventCycleEntity>>
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks WHERE parentId IS NULL ORDER BY done ASC, CASE WHEN dueAt IS NULL THEN 1 ELSE 0 END, dueAt ASC, priority DESC, createdAt ASC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun get(id: Long): TaskEntity?

    @Query("SELECT * FROM tasks WHERE done = 0 AND notify = 1 AND dueAt IS NOT NULL")
    suspend fun getPendingWithNotification(): List<TaskEntity>

    @Query("SELECT * FROM tasks")
    suspend fun getAll(): List<TaskEntity>

    @Upsert
    suspend fun upsert(task: TaskEntity): Long

    @Query("UPDATE tasks SET done = :done, doneAt = :doneAt, updatedAt = :now WHERE id = :id")
    suspend fun setDone(id: Long, done: Boolean, doneAt: Long?, now: Long)

    /** Posponer: nueva hora y la insistencia vuelve a empezar. */
    @Query("UPDATE tasks SET dueAt = :dueAt, nagCount = 0, updatedAt = :now WHERE id = :id")
    suspend fun reschedule(id: Long, dueAt: Long, now: Long)

    @Query("UPDATE tasks SET nagCount = :count WHERE id = :id")
    suspend fun setNagCount(id: Long, count: Int)

    @Query("UPDATE tasks SET nagPaused = :paused, updatedAt = :now WHERE id = :id")
    suspend fun setNagPaused(id: Long, paused: Boolean, now: Long)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT id FROM tasks WHERE isDemo = 1")
    suspend fun demoIds(): List<Long>
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY pinned DESC, updatedAt DESC")
    fun observeAll(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun get(id: Long): NoteEntity?

    @Query("SELECT * FROM notes")
    suspend fun getAll(): List<NoteEntity>

    @Upsert
    suspend fun upsert(note: NoteEntity): Long

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM notes WHERE isDemo = 1")
    suspend fun deleteDemo()
}

@Dao
interface DiagnosticDao {
    @Insert
    suspend fun insert(entry: DiagnosticLogEntity)

    @Query("SELECT * FROM diagnostic_log ORDER BY at DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<DiagnosticLogEntity>>

    @Query("DELETE FROM diagnostic_log WHERE at < :before")
    suspend fun prune(before: Long)
}
