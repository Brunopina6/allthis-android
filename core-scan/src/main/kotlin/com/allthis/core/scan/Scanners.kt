package com.allthis.core.scan

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.google.mlkit.common.MlKitException
import kotlinx.coroutines.tasks.await

data class ScanResult(val pdf: Uri?, val pages: List<Uri>)

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

/** Mensaje claro cuando el escáner de Google Play Services no está disponible en el dispositivo. */
fun scannerErrorMessage(t: Throwable): String = when ((t as? MlKitException)?.errorCode) {
    MlKitException.UNSUPPORTED -> "Este dispositivo no admite el escáner de Google. Puedes importar una foto o un PDF."
    MlKitException.UNAVAILABLE -> "El escáner se está descargando en Google Play Services. Inténtalo en unos segundos."
    else -> "No se pudo abrir el escáner (necesita Google Play Services actualizado). Puedes importar una foto o un PDF."
}

/**
 * Escáner de documentos de ML Kit: detección de bordes, corrección de perspectiva, limpieza de sombras,
 * multipágina y salida PDF. AllThis no pide permiso de cámara: la captura la hace Play Services.
 */
class DocumentScanner internal constructor(private val start: () -> Unit) { fun launch() = start() }

@Composable
fun rememberDocumentScanner(onResult: (ScanResult) -> Unit, onError: (String) -> Unit): DocumentScanner {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val res = GmsDocumentScanningResult.fromActivityResultIntent(r.data)
            if (res != null) onResult(ScanResult(res.pdf?.uri, res.pages.orEmpty().map { it.imageUri }))
        }
    }
    return remember(context) {
        DocumentScanner {
            val activity = context.findActivity() ?: return@DocumentScanner onError("No se pudo abrir el escáner")
            val options = GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(true)
                .setPageLimit(30)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF, GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                .build()
            GmsDocumentScanning.getClient(options).getStartScanIntent(activity)
                .addOnSuccessListener { launcher.launch(IntentSenderRequest.Builder(it).build()) }
                .addOnFailureListener { onError(scannerErrorMessage(it)) }
        }
    }
}

enum class QrKind(val label: String) { URL("Enlace"), TEXT("Texto"), WIFI("Red Wi-Fi"), CONTACT("Contacto"), EMAIL("Correo"), PHONE("Teléfono"), SMS("SMS"), GEO("Ubicación"), EVENT("Evento"), PRODUCT("Producto"), OTHER("Código") }

/** Resultado de un código QR o de barras. Nunca se ejecuta ninguna acción de forma automática. */
data class QrResult(val raw: String, val kind: QrKind, val format: String) {
    /** Solo se ofrecen para abrir enlaces http/https; cualquier otro esquema se muestra como texto. */
    val safeUrl: String? get() = raw.trim().takeIf { kind == QrKind.URL && (it.startsWith("https://", true) || it.startsWith("http://", true)) }
    val isInsecureHttp: Boolean get() = safeUrl?.startsWith("http://", true) == true
}

object CodeScanner {
    suspend fun scan(context: Context): QrResult? {
        val options = GmsBarcodeScannerOptions.Builder().enableAutoZoom().build()
        val b = GmsBarcodeScanning.getClient(context, options).startScan().await() ?: return null
        return classify(b.rawValue ?: b.displayValue ?: return null, b.valueType, b.format)
    }

    fun classify(raw: String, valueType: Int, format: Int): QrResult {
        val kind = when (valueType) {
            Barcode.TYPE_URL -> QrKind.URL
            Barcode.TYPE_WIFI -> QrKind.WIFI
            Barcode.TYPE_CONTACT_INFO -> QrKind.CONTACT
            Barcode.TYPE_EMAIL -> QrKind.EMAIL
            Barcode.TYPE_PHONE -> QrKind.PHONE
            Barcode.TYPE_SMS -> QrKind.SMS
            Barcode.TYPE_GEO -> QrKind.GEO
            Barcode.TYPE_CALENDAR_EVENT -> QrKind.EVENT
            Barcode.TYPE_PRODUCT, Barcode.TYPE_ISBN -> QrKind.PRODUCT
            Barcode.TYPE_TEXT -> if (raw.trim().matches(Regex("(?i)^https?://\\S+$"))) QrKind.URL else QrKind.TEXT
            else -> QrKind.OTHER
        }
        val fmt = when (format) {
            Barcode.FORMAT_QR_CODE -> "QR"
            Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8 -> "EAN"
            Barcode.FORMAT_CODE_128 -> "Code 128"
            Barcode.FORMAT_DATA_MATRIX -> "Data Matrix"
            Barcode.FORMAT_PDF417 -> "PDF417"
            else -> "Código"
        }
        return QrResult(raw, kind, fmt)
    }
}
