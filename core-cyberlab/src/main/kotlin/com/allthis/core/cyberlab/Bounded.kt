package com.allthis.core.cyberlab

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Ejecuta [block] sobre cada elemento con como mucho [concurrency] a la vez. Cancelable: al cancelar la corrutina
 * no empieza ninguna tarea nueva y las que esperan turno se descartan. Conserva el orden de [items].
 */
object Bounded {
    suspend fun <T, R> map(
        items: List<T>,
        concurrency: Int,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        block: suspend (T) -> R,
    ): List<R> = coroutineScope {
        require(concurrency >= 1)
        val sem = Semaphore(concurrency)
        val done = AtomicInteger()
        items.map { item ->
            async {
                sem.withPermit {
                    coroutineContext.ensureActive()
                    block(item).also { onProgress(done.incrementAndGet(), items.size) }
                }
            }
        }.awaitAll()
    }
}
