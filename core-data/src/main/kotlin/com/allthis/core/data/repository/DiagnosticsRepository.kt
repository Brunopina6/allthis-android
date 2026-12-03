package com.allthis.core.data.repository

import com.allthis.core.data.Clock
import com.allthis.core.database.dao.DiagnosticDao
import com.allthis.core.database.entity.DiagnosticLogEntity
import kotlinx.coroutines.flow.Flow

data class DiagnosticEntry(val at: Long, val node: String, val level: String, val message: String)

/**
 * Registro de diagnóstico por nodo. Los mensajes SOLO contienen identificadores técnicos
 * (ids, contadores, estados), nunca títulos, textos ni datos personales.
 */
class DiagnosticsRepository(private val dao: DiagnosticDao, private val clock: Clock) {
    suspend fun log(node: String, level: String, message: String) {
        runCatching {
            dao.insert(DiagnosticLogEntity(at = clock.now(), nodeId = node, level = level, message = message.take(300)))
        }
    }

    fun observeRecent(limit: Int = 100): Flow<List<DiagnosticEntry>> =
        kotlinx.coroutines.flow.flow {
            dao.observeRecent(limit).collect { l -> emit(l.map { DiagnosticEntry(it.at, it.nodeId, it.level, it.message) }) }
        }

    suspend fun prune(olderThanDays: Int = 14) = dao.prune(clock.now() - olderThanDays * 86_400_000L)
}
