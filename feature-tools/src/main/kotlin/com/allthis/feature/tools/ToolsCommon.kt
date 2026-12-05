package com.allthis.feature.tools

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.scan.QrEncoder
import com.allthis.core.scan.QrMatrix
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

/** FileProvider propio del módulo (nombre distinto para no chocar con el de Archivos al fusionar manifiestos). */
class ToolsFileProvider : FileProvider()

@Composable
internal fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp))
}

@Composable
internal fun IconAction(icon: ImageVector, description: String, tint: Color = AllThisColors.InkMuted, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).semantics { role = Role.Button }.pressable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(20.dp))
    }
}

/** Mensaje breve que desaparece solo. */
@Composable
internal fun MessagePill(message: MutableStateFlow<String?>, text: String?) {
    LaunchedEffect(text) { if (text != null) { kotlinx.coroutines.delay(3500); message.value = null } }
    text?.let { Pill(it, Modifier.padding(horizontal = 18.dp, vertical = 6.dp), container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, icon = AllThisIcons.Info) }
}

@Composable
internal fun NoteCard(text: String, container: Color = AllThisColors.BlueContainer, accent: Color = AllThisColors.Blue, icon: ImageVector = AllThisIcons.Info) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(container).padding(14.dp)) {
        Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink)
    }
}

/** El QR dibujado en negro sobre blanco con su margen, como pide la norma para que lo lean las cámaras. */
@Composable
internal fun QrImage(matrix: QrMatrix, modifier: Modifier = Modifier, description: String = "Código QR") {
    Box(
        modifier.aspectRatio(1f).clip(RoundedCornerShape(20.dp)).background(Color.White).padding(14.dp)
            .semantics { contentDescription = description },
    ) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f)) {
            val cell = size.minDimension / matrix.size
            for (y in 0 until matrix.size) for (x in 0 until matrix.size) {
                if (matrix[x, y]) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
            }
        }
    }
}

internal fun hasNotificationPermission(context: Context) =
    Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

/** Devuelve una función que pide el permiso de notificaciones si hace falta (Android 13+). */
@Composable
internal fun rememberNotificationAsk(): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    return { if (!hasNotificationPermission(context)) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
}

internal object ToolActions {
    /** Copia al portapapeles. Si es secreto (contraseña Wi-Fi), Android no lo muestra en la vista previa del portapapeles. */
    fun copy(context: Context, label: String, text: String, sensitive: Boolean = false) {
        val clip = ClipData.newPlainText(label, text)
        if (sensitive) clip.description.extras = PersistableBundle().apply {
            putBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true)
        }
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
    }

    fun shareText(context: Context, text: String, title: String = "Compartir") {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(i, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Comparte el QR como imagen PNG desde una carpeta temporal de la caché (se sobrescribe en cada uso). */
    fun shareQrImage(context: Context, text: String, title: String): Boolean {
        val m = QrEncoder.encode(text) ?: return false
        val dir = File(context.cacheDir, "qr-share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, "codigo-qr.png")
        f.outputStream().use { QrEncoder.toBitmap(m).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".tools", f)
        val i = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
            .also { it.clipData = ClipData.newRawUri(title, uri) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(i, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    /** Abre un enlace en el navegador SOLO tras confirmación explícita (http/https). */
    fun openUrl(context: Context, url: String): Boolean {
        val u = Uri.parse(url)
        if (u.scheme?.lowercase() !in setOf("http", "https")) return false
        return try {
            context.startActivity(Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
        } catch (_: ActivityNotFoundException) { false }
    }
}
