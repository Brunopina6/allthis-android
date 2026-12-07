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
