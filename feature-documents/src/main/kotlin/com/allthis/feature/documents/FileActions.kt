package com.allthis.feature.documents

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.allthis.core.data.model.Document
import java.io.File

/** Compartir/abrir archivos con permisos temporales (FileProvider): nunca se expone una ruta del sistema de archivos. */
object FileActions {
    private fun authority(context: Context) = context.packageName + ".files"

    fun uriFor(context: Context, file: File): Uri = FileProvider.getUriForFile(context, authority(context), file)

    fun share(context: Context, doc: Document, file: File?) {
        val send = if (file != null && doc.file != null) {
            val uri = uriFor(context, file)
            Intent(Intent.ACTION_SEND).setType(doc.file!!.mimeType).putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_SUBJECT, doc.title).also { it.clipData = ClipData.newRawUri(doc.title, uri) }
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else {
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, listOfNotNull(doc.title, doc.linkUrl).joinToString("\n"))
        }
        context.startActivity(Intent.createChooser(send, "Compartir «${doc.title}»"))
    }

    /** Abre con otra app. Devuelve false si no hay ninguna capaz de abrirlo. */
    fun openWith(context: Context, doc: Document, file: File): Boolean {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uriFor(context, file), doc.file?.mimeType ?: "*/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return try { context.startActivity(Intent.createChooser(i, "Abrir con").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (_: ActivityNotFoundException) { false }
    }

    /** Abre un enlace en el navegador SOLO tras confirmación explícita del usuario (http/https). */
    fun openUrl(context: Context, url: String): Boolean {
        val u = Uri.parse(url)
        if (u.scheme?.lowercase() !in setOf("http", "https")) return false
        return try { context.startActivity(Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE)); true } catch (_: ActivityNotFoundException) { false }
    }
}
