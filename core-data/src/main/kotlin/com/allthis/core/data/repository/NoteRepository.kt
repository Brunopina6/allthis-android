package com.allthis.core.data.repository

import com.allthis.core.data.Clock
import com.allthis.core.data.model.Note
import com.allthis.core.data.model.toEntity
import com.allthis.core.data.model.toModel
import com.allthis.core.database.dao.NoteDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Nodo NODE-NOT: notas y memoria personal. */
class NoteRepository(private val dao: NoteDao, private val clock: Clock) {
    fun observeNotes(): Flow<List<Note>> = dao.observeAll().map { l -> l.map { it.toModel() } }
    suspend fun get(id: Long): Note? = dao.get(id)?.toModel()

    suspend fun save(note: Note): Long {
        val now = clock.now()
        val prev = if (note.id != 0L) dao.get(note.id) else null
        val id = dao.upsert(note.copy(createdAt = prev?.createdAt ?: now, updatedAt = now).toEntity())
        return if (note.id != 0L) note.id else id
    }

    suspend fun setPinned(id: Long, pinned: Boolean) { dao.get(id)?.let { dao.upsert(it.copy(pinned = pinned)) } }
    suspend fun setFavorite(id: Long, fav: Boolean) { dao.get(id)?.let { dao.upsert(it.copy(favorite = fav)) } }
    suspend fun delete(id: Long) = dao.delete(id)
}
