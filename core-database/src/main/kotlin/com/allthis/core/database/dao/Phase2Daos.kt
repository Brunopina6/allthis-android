package com.allthis.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.allthis.core.database.entity.DocumentEntity
import com.allthis.core.database.entity.InboxItemEntity
import com.allthis.core.database.entity.SearchHistoryEntity
import com.allthis.core.database.entity.SearchIndexEntity
import com.allthis.core.database.entity.StoredFileEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FileDao {
    @Query("SELECT * FROM stored_files WHERE sha256 = :sha LIMIT 1")
    suspend fun bySha(sha: String): StoredFileEntity?

    @Query("SELECT * FROM stored_files WHERE id = :id")
    suspend fun get(id: Long): StoredFileEntity?

    @Query("SELECT * FROM stored_files WHERE id IN (:ids)")
    suspend fun getMany(ids: List<Long>): List<StoredFileEntity>

    @Query("SELECT * FROM stored_files")
    fun observeAll(): Flow<List<StoredFileEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(file: StoredFileEntity): Long

    @androidx.room.Update
    suspend fun update(file: StoredFileEntity)

    @Query("DELETE FROM stored_files WHERE id = :id")
    suspend fun delete(id: Long)

    /** Número de documentos que siguen usando el archivo (para no borrar un archivo compartido). */
    @Query("SELECT COUNT(*) FROM documents WHERE fileId = :fileId")
    suspend fun references(fileId: Long): Int
}

@Dao
interface DocumentDao {
    @Query("SELECT * FROM documents ORDER BY favorite DESC, updatedAt DESC")
    fun observeAll(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE id = :id")
    fun observe(id: Long): Flow<DocumentEntity?>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun get(id: Long): DocumentEntity?

    @Query("SELECT * FROM documents")
    suspend fun all(): List<DocumentEntity>

    @Query("SELECT * FROM documents WHERE ocrState = 'PENDING'")
    suspend fun pendingOcr(): List<DocumentEntity>

    @Upsert
    suspend fun upsert(doc: DocumentEntity): Long

    @Query("UPDATE documents SET ocrText = :text, ocrState = :state WHERE id = :id")
    suspend fun setOcr(id: Long, text: String, state: String)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT id FROM documents WHERE isDemo = 1")
    suspend fun demoIds(): List<Long>
}

@Dao
interface InboxDao {
    @Query("SELECT * FROM inbox_items ORDER BY CASE status WHEN 'PENDING' THEN 0 ELSE 1 END, createdAt DESC")
    fun observeAll(): Flow<List<InboxItemEntity>>

    @Query("SELECT * FROM inbox_items WHERE id = :id")
    suspend fun get(id: Long): InboxItemEntity?

    @Insert
    suspend fun insertAll(items: List<InboxItemEntity>): List<Long>

    @Upsert
    suspend fun upsert(item: InboxItemEntity): Long

    @Query("UPDATE inbox_items SET status = :status, organizedType = :type, organizedId = :refId, updatedAt = :now WHERE id = :id")
    suspend fun setStatus(id: Long, status: String, type: String?, refId: Long?, now: Long)

    @Query("DELETE FROM inbox_items WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM inbox_items WHERE isDemo = 1")
    suspend fun deleteDemo()
}

@Dao
interface SearchDao {
    @Query("DELETE FROM search_index WHERE type = :type")
    suspend fun clearType(type: String)

    @Insert
    suspend fun insert(rows: List<SearchIndexEntity>)

    @Transaction
    suspend fun replaceType(type: String, rows: List<SearchIndexEntity>) {
        clearType(type)
        if (rows.isNotEmpty()) insert(rows)
    }

    /** [match] usa sintaxis FTS4, p. ej. "cumple* ana*". */
    @Query("SELECT rowid, * FROM search_index WHERE search_index MATCH :match LIMIT 300")
    suspend fun match(match: String): List<SearchIndexEntity>

    @Query("SELECT rowid, * FROM search_index")
    suspend fun all(): List<SearchIndexEntity>

    @Query("SELECT COUNT(*) FROM search_index")
    fun observeCount(): Flow<Int>

    @Upsert
    suspend fun saveHistory(entry: SearchHistoryEntity)

    @Query("SELECT * FROM search_history ORDER BY usedAt DESC LIMIT :limit")
    fun observeHistory(limit: Int = 8): Flow<List<SearchHistoryEntity>>

    @Query("DELETE FROM search_history")
    suspend fun clearHistory()

    @Query("DELETE FROM search_history WHERE `query` = :q")
    suspend fun deleteHistory(q: String)
}
