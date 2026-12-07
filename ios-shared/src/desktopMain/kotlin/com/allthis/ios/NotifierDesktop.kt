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
}

actual object Location {
    var fake: LatLon? = null
    actual fun current(onResult: (LatLon?, String?) -> Unit) = onResult(fake, if (fake == null) "Sin ubicación en el ordenador." else null)
}

actual object Links {
    var opened: String? = null
    actual fun open(url: String) { opened = url }
}
