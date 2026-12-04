package com.allthis.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.allthis.core.database.entity.MobFavoriteEntity
import com.allthis.core.database.entity.MobPriceEntity
import com.allthis.core.database.entity.PlaceEntity
import com.allthis.core.database.entity.ShoppingItemEntity
import com.allthis.core.database.entity.TaskEntity
import com.allthis.core.database.entity.VehicleEntity
import com.allthis.core.database.entity.VehicleLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaceDao {
    @Query("SELECT * FROM places ORDER BY CASE kind WHEN 'HOME' THEN 0 WHEN 'WORK' THEN 1 ELSE 2 END, name")
    fun observe(): Flow<List<PlaceEntity>>

    @Query("SELECT * FROM places")
    suspend fun all(): List<PlaceEntity>

    @Query("SELECT * FROM places WHERE id = :id")
    suspend fun get(id: Long): PlaceEntity?

    @Query("SELECT * FROM places WHERE kind = 'HOME' ORDER BY id LIMIT 1")
    suspend fun home(): PlaceEntity?

    @Upsert suspend fun upsert(p: PlaceEntity): Long

    @Query("DELETE FROM places WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM places WHERE isDemo = 1")
    suspend fun deleteDemo()

    /** Recordatorios pendientes ligados a un lugar. */
    @Query("SELECT * FROM tasks WHERE placeId IS NOT NULL AND done = 0")
    suspend fun pendingPlaceTasks(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE placeId IS NOT NULL AND done = 0")
    fun observePendingPlaceTasks(): Flow<List<TaskEntity>>

    @Query("UPDATE tasks SET placeFiredAt = :at WHERE id = :id")
    suspend fun markPlaceFired(id: Long, at: Long)

    @Query("UPDATE tasks SET placeId = NULL, placeTrigger = NULL WHERE placeId = :placeId")
    suspend fun detachTasks(placeId: Long)
}

@Dao
interface GarageDao {
    @Query("SELECT * FROM vehicles ORDER BY archived, name")
    fun observeVehicles(): Flow<List<VehicleEntity>>

    @Query("SELECT * FROM vehicles")
    suspend fun vehicles(): List<VehicleEntity>

    @Query("SELECT * FROM vehicles WHERE id = :id")
    suspend fun vehicle(id: Long): VehicleEntity?

    @Upsert suspend fun upsertVehicle(v: VehicleEntity): Long

    @Query("DELETE FROM vehicles WHERE id = :id")
    suspend fun deleteVehicle(id: Long)

    @Query("SELECT * FROM vehicle_logs ORDER BY date DESC, id DESC")
    fun observeLogs(): Flow<List<VehicleLogEntity>>

    @Query("SELECT * FROM vehicle_logs WHERE vehicleId = :vehicleId ORDER BY date DESC, id DESC")
    suspend fun logsOf(vehicleId: Long): List<VehicleLogEntity>

    @Query("SELECT * FROM vehicle_logs")
    suspend fun logs(): List<VehicleLogEntity>

    @Query("SELECT * FROM vehicle_logs WHERE id = :id")
    suspend fun log(id: Long): VehicleLogEntity?

    @Upsert suspend fun upsertLog(l: VehicleLogEntity): Long

    @Query("DELETE FROM vehicle_logs WHERE id = :id")
    suspend fun deleteLog(id: Long)

    @Query("SELECT id FROM vehicles WHERE isDemo = 1")
    suspend fun demoVehicleIds(): List<Long>

    @Query("DELETE FROM vehicles WHERE isDemo = 1")
    suspend fun deleteDemoVehicles()

    @Query("DELETE FROM vehicle_logs WHERE isDemo = 1")
    suspend fun deleteDemoLogs()

    // ---- favoritos y precios
    @Query("SELECT * FROM mob_favorites ORDER BY name")
    fun observeFavorites(): Flow<List<MobFavoriteEntity>>

    @Query("SELECT * FROM mob_favorites")
    suspend fun favorites(): List<MobFavoriteEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFavorite(f: MobFavoriteEntity): Long

    @Query("DELETE FROM mob_favorites WHERE kind = :kind AND externalId = :externalId")
    suspend fun deleteFavorite(kind: String, externalId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPrices(p: List<MobPriceEntity>)

    @Query("SELECT * FROM mob_prices WHERE kind = :kind AND externalId = :externalId ORDER BY observedOn")
    suspend fun pricesOf(kind: String, externalId: String): List<MobPriceEntity>

    @Query("SELECT * FROM mob_prices WHERE kind = :kind AND externalId = :externalId AND product = :product ORDER BY observedOn")
    suspend fun priceHistory(kind: String, externalId: String, product: String): List<MobPriceEntity>
}

@Dao
interface ShoppingDao {
    @Query("SELECT * FROM shopping_items WHERE archived = 0 ORDER BY purchased, sortOrder, createdAt")
    fun observeList(): Flow<List<ShoppingItemEntity>>

    @Query("SELECT * FROM shopping_items")
    suspend fun all(): List<ShoppingItemEntity>

    @Query("SELECT * FROM shopping_items WHERE archived = 0 AND purchased = 0")
    suspend fun pending(): List<ShoppingItemEntity>

    @Query("SELECT COUNT(*) FROM shopping_items WHERE archived = 0 AND purchased = 0")
    suspend fun pendingCount(): Int

    @Query("SELECT * FROM shopping_items WHERE id = :id")
    suspend fun get(id: Long): ShoppingItemEntity?

    @Query("SELECT * FROM shopping_items WHERE archived = 0 AND purchased = 0 AND productKey = :key LIMIT 1")
    suspend fun pendingByKey(key: String): ShoppingItemEntity?

    @Upsert suspend fun upsert(i: ShoppingItemEntity): Long

    @Query("UPDATE shopping_items SET purchased = :purchased, purchasedAt = :at, updatedAt = :now WHERE id = :id")
    suspend fun setPurchased(id: Long, purchased: Boolean, at: Long?, now: Long)

    @Query("UPDATE shopping_items SET archived = 1, updatedAt = :now WHERE purchased = 1 AND archived = 0")
    suspend fun archivePurchased(now: Long): Int

    @Query("DELETE FROM shopping_items WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM shopping_items WHERE isDemo = 1")
    suspend fun deleteDemo()
}
