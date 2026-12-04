package com.allthis.core.ai

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Modelo de lenguaje local. Las pruebas usan una implementación falsa; la app, [LiteRtLlm]. */
interface LocalLlm {
    /** Genera una respuesta completa. Lanza [AiUnavailableException] si el motor no puede cargar el modelo. */
    suspend fun generate(system: String, prompt: String, maxOutputTokens: Int = 512): String
    /** Detiene la respuesta en curso, si la hay. */
    fun stop()
    /** Libera la memoria del modelo. */
    fun close()
}

class AiUnavailableException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Motor LiteRT-LM en la CPU. Carga el modelo solo cuando hace falta y lo descarga de memoria tras
 * [idleMillis] sin uso: nunca se queda un modelo pesado ocupando RAM en segundo plano.
 */
@OptIn(com.google.ai.edge.litertlm.ExperimentalApi::class)
class LiteRtLlm(
    private val modelFile: File,
    private val cacheDir: File,
    private val disableThinking: Boolean,
    private val idleMillis: Long = 60_000L,
    private val maxTokens: Int = 2048,
    private val promptTemplate: String? = null,
) : LocalLlm {
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var engine: Engine? = null
    @Volatile private var current: Conversation? = null
    private var idleJob: Job? = null

    override suspend fun generate(system: String, prompt: String, maxOutputTokens: Int): String = withContext(Dispatchers.Default) {
        lock.withLock {
            idleJob?.cancel()
            val e = engine ?: load().also { engine = it }
            val config = ConversationConfig(
                systemInstruction = Contents.of(system),
                samplerConfig = SamplerConfig(topK = 40, topP = 0.9, temperature = 0.2, seed = 0),
                maxOutputToken = maxOutputTokens,
                thinkingConfig = if (disableThinking) ThinkingConfig(enableThinking = false) else null,
            )
            try {
                e.createConversation(config).use { conv ->
                    current = conv
                    val msg = conv.sendMessage(prompt)
                    msg.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
                }
            } finally {
                current = null
                idleJob = scope.launch { delay(idleMillis); lock.withLock { engine?.close(); engine = null } }
            }
        }
    }

    private fun load(): Engine {
        if (!modelFile.exists()) throw AiUnavailableException("El modelo no está descargado.")
        return try {
            // Global en la librería: se fija en cada carga (null = la plantilla del propio modelo).
            com.google.ai.edge.litertlm.ExperimentalFlags.overwritePromptTemplate = promptTemplate
            Engine(EngineConfig(modelPath = modelFile.absolutePath, backend = Backend.CPU(), maxNumTokens = maxTokens, cacheDir = cacheDir.absolutePath))
                .also { it.initialize() }
        } catch (t: UnsatisfiedLinkError) {
            throw AiUnavailableException("Este móvil no es compatible con el motor de IA (necesita un procesador de 64 bits).", t)
        } catch (t: OutOfMemoryError) {
            throw AiUnavailableException("No hay memoria suficiente para cargar este modelo. Prueba con el modelo ligero.", t)
        } catch (t: Exception) {
            throw AiUnavailableException("No se pudo cargar el modelo. Si el problema sigue, bórralo y descárgalo de nuevo.", t)
        }
    }

    override fun stop() { runCatching { current?.cancelProcess() } }

    override fun close() {
        idleJob?.cancel()
        scope.launch { lock.withLock { engine?.close(); engine = null } }
    }
}
