package com.allthis.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allthis.core.data.AllThisData
import com.allthis.core.data.prefs.UserPrefs
import com.allthis.core.designsystem.theme.AllThisTheme
import com.allthis.core.designsystem.theme.ThemeMode
import com.allthis.core.designsystem.theme.VisualPrefs
import com.allthis.feature.inbox.ImportScreen

/**
 * Entrada desde el menú «Compartir» de Android (ACTION_SEND / ACTION_SEND_MULTIPLE).
 * Abre una pantalla rápida de importación sin pasar por el menú principal y se cierra al guardar.
 */
class ShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        applyStoredTheme()
        val payload = SharePayload.from(intent)
        if (payload == null) {
            Toast.makeText(this, "No hay nada que guardar", Toast.LENGTH_SHORT).show()
            finish(); return
        }
        setContent {
            FollowThemePrefs()
            val prefs by AllThisData.get.prefs.prefs.collectAsStateWithLifecycle(UserPrefs())
            AllThisTheme(
                themeMode = runCatching { ThemeMode.valueOf(prefs.themeMode) }.getOrDefault(ThemeMode.LIGHT),
                visualPrefs = VisualPrefs(prefs.animationsEnabled, prefs.bubblesEnabled, prefs.hapticsEnabled, prefs.showSeconds),
            ) {
                ImportScreen(payload.uris, payload.text, payload.subject) { saved ->
                    if (saved) Toast.makeText(this, "Guardado en AllThis", Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
        }
    }
}

data class SharePayload(val uris: List<Uri>, val text: String?, val subject: String?) {
    companion object {
        /** Máximo de archivos por envío para no saturar el dispositivo. */
        const val MAX_FILES = 50

        fun from(intent: Intent?): SharePayload? {
            intent ?: return null
            val uris = mutableListOf<Uri>()
            when (intent.action) {
                Intent.ACTION_SEND -> intent.streamExtra()?.let { uris += it }
                Intent.ACTION_SEND_MULTIPLE -> uris += intent.streamListExtra()
                else -> return null
            }
            intent.clipData?.let { c -> for (i in 0 until c.itemCount) c.getItemAt(i).uri?.let { if (it !in uris) uris += it } }
            // Nunca se aceptan URIs de archivo del sistema (file://): solo contenido con permiso temporal.
            val safe = uris.filter { it.scheme == "content" }.distinct().take(MAX_FILES)
            val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim()?.takeIf { it.isNotEmpty() }
            if (safe.isEmpty() && text == null && subject == null) return null
            return SharePayload(safe, text, subject)
        }

        @Suppress("DEPRECATION")
        private fun Intent.streamExtra(): Uri? =
            if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else getParcelableExtra(Intent.EXTRA_STREAM)

        @Suppress("DEPRECATION")
        private fun Intent.streamListExtra(): List<Uri> =
            (if (Build.VERSION.SDK_INT >= 33) getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else getParcelableArrayListExtra(Intent.EXTRA_STREAM)).orEmpty()
    }
}
