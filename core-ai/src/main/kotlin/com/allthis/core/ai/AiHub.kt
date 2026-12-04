package com.allthis.core.ai

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import com.allthis.core.data.AllThisData
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/** Punto de entrada de la IA local. No carga nada hasta que el usuario la activa y elige un modelo descargado. */
class AiHub private constructor(private val context: Context) {
    val prefs = AiPrefs(context)
    val models = AiModelManager(context, prefs)
    private val lock = Mutex()
    private var loaded: Pair<String, LocalLlm>? = null

    /** Para pruebas: sustituye el motor real. */
    var llmOverride: LocalLlm? = null

    val assistant: AiAssistant by lazy { AiAssistant(AllThisData.get, ::llm) }

    suspend fun llm(): LocalLlm {
        llmOverride?.let { return it }
        val s = prefs.current()
        if (!s.enabled) throw AiUnavailableException("La IA local está desactivada.")
        val spec = AiCatalog.byId(s.modelId) ?: throw AiUnavailableException("Elige y descarga un modelo para usar la IA.")
        val file = models.fileOf(spec)?.takeIf { it.exists() && it.length() == spec.sizeBytes }
            ?: throw AiUnavailableException("El modelo «${spec.name}» no está descargado.")
        return lock.withLock {
            loaded?.takeIf { it.first == spec.id }?.second ?: run {
                loaded?.second?.close()
                LiteRtLlm(file, File(context.cacheDir, "ai").apply { mkdirs() }, spec.disableThinking, promptTemplate = spec.promptTemplate).also { loaded = spec.id to it }
            }
        }
    }

    /** Libera el modelo de memoria (al desactivar la IA, cambiar o borrar el modelo). */
    suspend fun release() = lock.withLock { loaded?.second?.close(); loaded = null }

    fun stop() { loaded?.second?.stop() }

    val totalRamBytes: Long
        get() = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem

    /** El motor solo existe para procesadores de 64 bits (arm64-v8a y x86_64). */
    val deviceSupported: Boolean
        get() = Build.SUPPORTED_64_BIT_ABIS.any { it == "arm64-v8a" || it == "x86_64" }

    companion object {
        @Volatile private var instance: AiHub? = null
        fun get(context: Context): AiHub = instance ?: synchronized(this) {
            instance ?: AiHub(context.applicationContext).also { instance = it }
        }
    }
}
