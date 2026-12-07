package com.allthis.feature.finder

import android.content.Context
import com.allthis.core.data.AllThisData
import com.allthis.core.finder.FinderCodec
import com.allthis.core.finder.FinderData
import com.allthis.core.finder.GitHubClient
import com.allthis.core.finder.UrlConnectionFinderHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Datos de File Finder en un archivo JSON privado (`filesDir/finder/finder.json`). No usa la base de datos:
 * el esquema de Room no cambia. Escritura atómica (archivo temporal + renombrar).
 */
object FinderStore {
    private val mutex = Mutex()
    private val _data = MutableStateFlow<FinderData?>(null)
    val data: StateFlow<FinderData?> = _data.asStateFlow()

    private fun file(context: Context) = File(File(context.applicationContext.filesDir, "finder").apply { mkdirs() }, "finder.json")

    suspend fun load(context: Context): FinderData = mutex.withLock {
        _data.value ?: withContext(Dispatchers.IO) {
            FinderCodec.decode(runCatching { file(context).takeIf { it.exists() }?.readText() }.getOrNull())
        }.also { _data.value = it }
    }

    suspend fun update(context: Context, change: (FinderData) -> FinderData): FinderData {
        load(context)
        return mutex.withLock {
            val next = change(_data.value ?: FinderData())
            withContext(Dispatchers.IO) {
                val f = file(context)
                val tmp = File(f.parentFile, f.name + ".tmp")
                tmp.writeText(FinderCodec.encode(next))
                if (!tmp.renameTo(f)) { tmp.copyTo(f, overwrite = true); tmp.delete() }
            }
            _data.value = next
            next
        }
    }

    /** Solo para pruebas y capturas: olvida lo cargado en memoria (no borra el archivo). */
    fun resetMemory() { _data.value = null }
}

/**
 * Token personal de GitHub OPCIONAL del usuario. Se guarda cifrado con la clave del dispositivo (core-security,
 * Android Keystore) en `noBackupFilesDir/secrets`: no entra en copias. Nunca se escribe en registros ni en pantalla.
 */
object GitHubToken {
    private const val NAME = "finder-github-token"

    fun get(): String? = runCatching { AllThisData.get.secrets.getString(NAME) }.getOrNull()?.takeIf { it.isNotBlank() }
    fun has(): Boolean = runCatching { AllThisData.get.secrets.has(NAME) }.getOrDefault(false)
    fun set(value: String) = AllThisData.get.secrets.putString(NAME, value.trim())
    fun clear() = runCatching { AllThisData.get.secrets.remove(NAME) }
}

/** Cliente compartido (pantalla y trabajo en segundo plano): así el límite de tasa observado es el mismo. */
object FinderNet {
    const val USER_AGENT = "AllThis-FileFinder (Android; app personal)"
    val http = UrlConnectionFinderHttp(USER_AGENT)
    val github: GitHubClient by lazy { GitHubClient(http, token = { GitHubToken.get() }) }
}
