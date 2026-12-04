package com.allthis.core.ai

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.aiStore by preferencesDataStore("allthis_ai")

/** Decisiones del usuario sobre la IA. Nunca guarda preguntas, respuestas ni textos. */
data class AiSettings(
    /** Consentimiento explícito (con fecha). Sin él no se descarga ni se carga ningún modelo. */
    val consentAt: Long? = null,
    /** Modelo elegido para usar. */
    val modelId: String? = null,
    /** Descargar solo con Wi-Fi (por defecto sí). */
    val wifiOnly: Boolean = true,
) {
    val enabled get() = consentAt != null
}

class AiPrefs(private val context: Context) {
    private object K {
        val consent = longPreferencesKey("consent_at")
        val model = stringPreferencesKey("model_id")
        val wifi = booleanPreferencesKey("wifi_only")
        fun download(id: String) = longPreferencesKey("download_$id")
    }

    val settings: Flow<AiSettings> = context.aiStore.data.map { AiSettings(it[K.consent], it[K.model], it[K.wifi] ?: true) }
    suspend fun current() = settings.first()

    suspend fun setConsent(on: Boolean, now: Long = System.currentTimeMillis()) {
        context.aiStore.edit { if (on) it[K.consent] = now else it.remove(K.consent) }
    }

    suspend fun setModel(id: String?) { context.aiStore.edit { if (id == null) it.remove(K.model) else it[K.model] = id } }
    suspend fun setWifiOnly(v: Boolean) { context.aiStore.edit { it[K.wifi] = v } }

    suspend fun downloadId(modelId: String): Long? = context.aiStore.data.first()[K.download(modelId)]
    suspend fun setDownloadId(modelId: String, id: Long?) {
        context.aiStore.edit { if (id == null) it.remove(K.download(modelId)) else it[K.download(modelId)] = id }
    }
}
