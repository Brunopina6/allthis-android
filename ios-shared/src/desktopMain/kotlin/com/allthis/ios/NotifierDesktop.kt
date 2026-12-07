package com.allthis.ios.data

/** Solo para pruebas en el ordenador: guarda lo que se programaría. */
actual object Notifier {
    var granted = true
    var scheduled: List<PlannedReminder> = emptyList()
    actual fun requestPermission(onResult: (Boolean) -> Unit) = onResult(granted)
    actual fun schedule(list: List<PlannedReminder>) { scheduled = list }
}

actual object BackupFiles {
    var lastShared: Pair<String, String>? = null
    var toPick: String? = null
    actual fun share(fileName: String, text: String) { lastShared = fileName to text }
    actual fun pick(onPicked: (String?) -> Unit) = onPicked(toPick)
    actual fun pickText(onPicked: (String?) -> Unit) = onPicked(toPick)
}

actual object Net {
    /** En las pruebas se fija aquí la respuesta de cada dirección; sin él, descarga de verdad. */
    var fake: ((String) -> String?)? = null
    actual fun get(url: String, onResult: (String?) -> Unit) {
        fake?.let { onResult(it(url)); return }
        Thread {
            val text = runCatching { java.net.URI(url).toURL().readText() }.getOrNull()
            javax.swing.SwingUtilities.invokeLater { onResult(text) }
        }.start()
    }
    var fakeProbe: ((String) -> Int?)? = null
    actual fun probe(url: String, onResult: (Int?, String?) -> Unit) {
        fakeProbe?.let { onResult(it(url), null); return }
        Thread {
            val r = runCatching { (java.net.URI(url).toURL().openConnection() as java.net.HttpURLConnection).run { requestMethod = "HEAD"; connectTimeout = 8000; readTimeout = 8000; responseCode to contentType } }.getOrNull()
            javax.swing.SwingUtilities.invokeLater { onResult(r?.first, r?.second) }
        }.start()
    }
}

actual object Location {
    var fake: LatLon? = null
    actual fun current(onResult: (LatLon?, String?) -> Unit) = onResult(fake, if (fake == null) "Sin ubicación en el ordenador." else null)
}

actual object Links {
    var opened: String? = null
    actual fun open(url: String) { opened = url }
}

actual object QrDevice {
    var toScan: String? = null
    var sharedImage: String? = null
    actual fun scan(onResult: (String?, String?) -> Unit) = onResult(toScan, if (toScan == null) "Sin cámara en el ordenador." else null)
    actual fun fromPhoto(onResult: (String?, String?) -> Unit) = onResult(toScan, if (toScan == null) "No se encontró ningún código en la foto." else null)
    actual fun shareImage(matrix: Array<BooleanArray>, fileName: String) { sharedImage = fileName }
}

actual object Clipboard {
    var text: String? = null
    actual fun copy(text: String) { this.text = text }
}
