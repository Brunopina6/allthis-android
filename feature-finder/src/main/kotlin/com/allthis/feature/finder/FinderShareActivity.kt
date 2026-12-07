package com.allthis.feature.finder

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.finder.LinkOrigin
import com.allthis.core.finder.LinkParser
import com.allthis.core.finder.ManualLink
import kotlinx.coroutines.runBlocking

/**
 * Recibe un enlace compartido desde otra app (ACTION_SEND, text/plain). Sin interfaz propia: valida el enlace
 * (solo http/https, sin usuario, contraseña ni claves de acceso), lo guarda con su origen y abre File Finder.
 * No descarga nada ni hace ninguna petición de red.
 */
class FinderShareActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent?.takeIf { it.action == Intent.ACTION_SEND }?.getStringExtra(Intent.EXTRA_TEXT)
        when (val r = LinkParser.validate(text)) {
            is LinkParser.Result.Rejected -> Toast.makeText(this, r.reason, Toast.LENGTH_LONG).show()
            is LinkParser.Result.Ok -> {
                val title = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.take(200)?.takeIf { it.isNotBlank() && !it.contains(r.url) }
                // Escritura pequeña en un archivo privado: se hace aquí y la actividad termina enseguida.
                runBlocking { FinderStore.update(this@FinderShareActivity) { it.addLink(ManualLink(r.url, title, LinkOrigin.SHARED, System.currentTimeMillis())) } }
                Toast.makeText(this, "Enlace guardado en File Finder", Toast.LENGTH_SHORT).show()
                packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    launch.data = Uri.parse("allthis://module/${ModuleIds.FINDER}")
                    launch.putExtra("com.allthis.OPEN_MODULE", ModuleIds.FINDER)
                    runCatching { startActivity(launch) }
                }
            }
        }
        finish()
    }
}
