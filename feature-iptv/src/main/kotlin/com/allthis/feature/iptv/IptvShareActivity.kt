package com.allthis.feature.iptv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.iptv.M3uLimits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** Algo recibido desde otra app que espera a que se abra IPTV Analyzer (solo en memoria; nunca se guarda solo). */
object IptvInbox {
    data class Pending(val bytes: ByteArray, val label: String)

    /** Lo recoge IptvViewModel (también si la pantalla ya estaba abierta). */
    val pending = kotlinx.coroutines.flow.MutableStateFlow<Pending?>(null)

    /** Lee como mucho [M3uLimits.maxBytes] + 1 bytes (para saber si se pasó del límite). Solo URIs content://. */
    @Throws(IOException::class)
    fun readLimited(context: Context, uri: Uri, limits: M3uLimits = M3uLimits()): ByteArray {
        require(uri.scheme == "content") { "Solo se aceptan archivos compartidos con permiso (content://)" }
        val max = limits.maxBytes + 1
        context.contentResolver.openInputStream(uri).use { input ->
            input ?: throw IOException("No se puede abrir el archivo")
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            var total = 0L
            while (total < max) {
                val r = input.read(buf, 0, minOf(buf.size.toLong(), max - total).toInt())
                if (r < 0) break
                out.write(buf, 0, r); total += r
            }
            return out.toByteArray()
        }
    }
}

/**
 * Paso intermedio sin pantalla para «Abrir con» / «Compartir» un archivo M3U/M3U8: lo lee en segundo plano y abre
 * AllThis en IPTV Analyzer, donde el usuario revisa y corrige antes de guardar. No guarda nada por sí misma.
 */
class IptvShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = uriFrom(intent)
        if (uri == null || uri.scheme != "content") {
            Toast.makeText(this, "No hay ninguna lista que abrir", Toast.LENGTH_SHORT).show()
            finish(); return
        }
        val app = applicationContext
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { IptvInbox.pending.value = IptvInbox.Pending(IptvInbox.readLimited(app, uri), "Archivo recibido") }.isSuccess
            }
            if (!ok) Toast.makeText(app, "No se pudo leer la lista", Toast.LENGTH_SHORT).show()
            else app.packageManager.getLaunchIntentForPackage(app.packageName)?.let { launch ->
                launch.putExtra("com.allthis.OPEN_MODULE", ModuleIds.IPTV)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                startActivity(launch)
            }
            finish()
        }
    }

    @Suppress("DEPRECATION")
    private fun uriFrom(i: Intent?): Uri? = when (i?.action) {
        Intent.ACTION_VIEW -> i.data
        Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM)
        else -> null
    } ?: i?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
}
