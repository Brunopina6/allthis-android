package com.allthis.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.allthis.core.database.entity.ErrandEntity
import com.allthis.core.database.entity.ErrandLogEntity
import com.allthis.core.database.entity.LastTimeItemEntity
import com.allthis.core.database.entity.LastTimeLogEntity
import com.allthis.core.database.entity.RoutineEntity
import com.allthis.core.database.entity.RoutineRunEntity
import com.allthis.core.database.entity.RoutineStepEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LastTimeDao {
    @Query("SELECT * FROM last_time_items ORDER BY archived, title COLLATE NOCASE")
    fun observeItems(): Flow<List<LastTimeItemEntity>>

    @Query("SELECT * FROM last_time_items")
    suspend fun items(): List<LastTimeItemEntity>

    @Query("SELECT * FROM last_time_items WHERE id = :id")
    suspend fun item(id: Long): LastTimeItemEntity?

    @Upsert suspend fun upsertItem(i: LastTimeItemEntity): Long

    @Query("DELETE FROM last_time_items WHERE id = :id")
    suspend fun deleteItem(id: Long)

    @Query("SELECT * FROM last_time_logs WHERE itemId = :itemId ORDER BY date DESC, id DESC")
    fun observeLogs(itemId: Long): Flow<List<LastTimeLogEntity>>

    @Query("SELECT * FROM last_time_logs WHERE itemId = :itemId ORDER BY date DESC, id DESC")
    suspend fun logs(itemId: Long): List<LastTimeLogEntity>

    @Upsert suspend fun upsertLog(l: LastTimeLogEntity): Long

    @Query("DELETE FROM last_time_logs WHERE id = :id")
    suspend fun deleteLog(id: Long)

    @Query("SELECT id FROM last_time_items WHERE isDemo = 1")
    suspend fun demoIds(): List<Long>
}

@Dao
interface ErrandDao {
    @Query("SELECT * FROM errands")
    fun observeErrands(): Flow<List<ErrandEntity>>

    @Query("SELECT * FROM errands")
    suspend fun all(): List<ErrandEntity>

    @Query("SELECT * FROM errands WHERE id = :id")
    suspend fun get(id: Long): ErrandEntity?

    @Upsert suspend fun upsert(e: ErrandEntity): Long

    @Query("DELETE FROM errands WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM errand_logs WHERE errandId = :id ORDER BY at DESC, id DESC")
    fun observeLogs(id: Long): Flow<List<ErrandLogEntity>>

    @Upsert suspend fun upsertLog(l: ErrandLogEntity): Long

    @Query("SELECT id FROM errands WHERE isDemo = 1")
    suspend fun demoIds(): List<Long>
}

@Dao
interface RoutineDao {
    @Query("SELECT * FROM routines ORDER BY minute, name COLLATE NOCASE")
    fun observeRoutines(): Flow<List<RoutineEntity>>

    @Query("SELECT * FROM routines")
    suspend fun all(): List<RoutineEntity>

    @Query("SELECT * FROM routines WHERE id = :id")
    suspend fun get(id: Long): RoutineEntity?

    @Query("SELECT * FROM routines WHERE taskId = :taskId LIMIT 1")
    suspend fun byTask(taskId: Long): RoutineEntity?

    @Upsert suspend fun upsert(r: RoutineEntity): Long

    @Query("DELETE FROM routines WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM routine_steps ORDER BY routineId, sortOrder, id")
    fun observeSteps(): Flow<List<RoutineStepEntity>>

    @Query("SELECT * FROM routine_steps WHERE routineId = :id ORDER BY sortOrder, id")
    suspend fun steps(id: Long): List<RoutineStepEntity>

    @Upsert suspend fun upsertStep(s: RoutineStepEntity): Long

    @Query("DELETE FROM routine_steps WHERE routineId = :routineId AND id NOT IN (:keep)")
    suspend fun deleteStepsExcept(routineId: Long, keep: List<Long>)

    @Query("SELECT * FROM routine_runs WHERE date = :date")
    fun observeRuns(date: String): Flow<List<RoutineRunEntity>>

    @Query("SELECT * FROM routine_runs WHERE routineId = :id AND date = :date")
    suspend fun run(id: Long, date: String): RoutineRunEntity?

    @Query("SELECT * FROM routine_runs WHERE date >= :from")
    suspend fun runsSince(from: String): List<RoutineRunEntity>

    @Upsert suspend fun upsertRun(r: RoutineRunEntity)

    @Query("SELECT id FROM routines WHERE isDemo = 1")
    suspend fun demoIds(): List<Long>
}
