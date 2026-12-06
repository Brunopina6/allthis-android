package com.allthis.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.AlertPlanner
import com.allthis.core.data.model.PlannedTrigger
import com.allthis.core.data.prefs.HomeSection
import com.allthis.core.data.prefs.UserPrefs
import com.allthis.core.data.repository.DiagnosticEntry
import com.allthis.core.database.AllThisDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DiagnosticsSnapshot(
    val events: Int = 0,
    val activeEvents: Int = 0,
    val tasks: Int = 0,
    val notes: Int = 0,
    val planned: List<PlannedTrigger> = emptyList(),
    val dbVersion: Int = AllThisDatabase.VERSION,
)

class SettingsViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    val prefs: StateFlow<UserPrefs> = data.prefs.prefs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPrefs())
    val logs: StateFlow<List<DiagnosticEntry>> = data.diagnostics.observeRecent(80).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val snapshot = MutableStateFlow(DiagnosticsSnapshot())
    val message = MutableStateFlow<String?>(null)

    fun refreshDiagnostics() = viewModelScope.launch {
        val db = data.database
        val events = db.eventDao().getAll()
        val active = data.events.getActive()
        val now = System.currentTimeMillis()
        val planned = active.flatMap { AlertPlanner.plan(it, data.events.getAlerts(it.id), now) }.sortedBy { it.triggerAt }
        snapshot.value = DiagnosticsSnapshot(events.size, active.size, db.taskDao().getAll().size, db.noteDao().getAll().size, planned)
    }

    fun setAppTheme(key: String) = viewModelScope.launch { data.prefs.setAppTheme(key) }

    /** Guarda el tono de un tema; cada tema recuerda el suyo. */
    fun setThemeTint(stored: String, themeKey: String, tintKey: String) = viewModelScope.launch {
        val map = com.allthis.core.designsystem.theme.ThemeTints.parse(stored).toMutableMap()
        if (tintKey == "orig") map.remove(themeKey) else map[themeKey] = tintKey
        data.prefs.setThemeTints(com.allthis.core.designsystem.theme.ThemeTints.encode(map))
    }
    fun setUserName(name: String) = viewModelScope.launch { data.prefs.setUserName(name) }

    /** Copia la foto elegida a los archivos privados de AllThis (la original no se toca) y borra la anterior. */
    fun setAvatar(context: android.content.Context, uri: android.net.Uri) = viewModelScope.launch {
        val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val dir = java.io.File(context.filesDir, "profile").apply { mkdirs() }
                val out = java.io.File(dir, "avatar-${System.currentTimeMillis()}.jpg")
                context.contentResolver.openInputStream(uri)!!.use { input -> out.outputStream().use { input.copyTo(it) } }
                dir.listFiles()?.filter { it != out }?.forEach { it.delete() }
                out.absolutePath
            }.getOrNull()
        }
        if (saved != null) data.prefs.setAvatarPath(saved) else message.value = "No se pudo usar esa foto"
    }

    fun removeAvatar(context: android.content.Context) = viewModelScope.launch {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { java.io.File(context.filesDir, "profile").listFiles()?.forEach { it.delete() } }
        data.prefs.setAvatarPath(null)
    }

    fun setAnimations(v: Boolean) = viewModelScope.launch { data.prefs.setAnimations(v) }
    fun setBubbles(v: Boolean) = viewModelScope.launch { data.prefs.setBubbles(v) }
    fun setHaptics(v: Boolean) = viewModelScope.launch { data.prefs.setHaptics(v) }
    fun setSeconds(v: Boolean) = viewModelScope.launch { data.prefs.setShowSeconds(v) }
    fun setHideSensitive(v: Boolean) = viewModelScope.launch { data.prefs.setHideSensitive(v) }
    fun setSnooze(v: Int) = viewModelScope.launch { data.prefs.setSnoozeMinutes(v) }
    fun setModule(id: String, enabled: Boolean) = viewModelScope.launch { data.prefs.setModuleEnabled(id, enabled) }
    fun setSectionHidden(s: HomeSection, hidden: Boolean) = viewModelScope.launch { data.prefs.setSectionHidden(s, hidden) }
    fun moveSection(s: HomeSection, delta: Int) = viewModelScope.launch {
        val order = prefs.value.homeOrder.toMutableList()
        val i = order.indexOf(s); val j = (i + delta).coerceIn(0, order.lastIndex)
        if (i >= 0 && i != j) { order.removeAt(i); order.add(j, s); data.prefs.setHomeOrder(order) }
    }
    fun setPinned(id: String, pinned: Boolean) = viewModelScope.launch { data.prefs.setNodePinned(id, pinned) }
    fun setSimpleMode(v: Boolean) = viewModelScope.launch { data.prefs.setSimpleMode(v) }
    /** Añade o quita un apartado del modo sencillo (se añade al final). */
    fun setSimpleNode(current: List<String>, id: String, on: Boolean) = viewModelScope.launch {
        data.prefs.setSimpleNodes(if (on) (current - id) + id else current - id)
    }
    fun setQuietHours(enabled: Boolean, start: Int, end: Int) = viewModelScope.launch { data.prefs.setQuietHours(enabled, start, end) }
    fun moveTile(ids: List<String>, id: String, delta: Int) = viewModelScope.launch {
        val order = ids.toMutableList()
        val i = order.indexOf(id); val j = (i + delta).coerceIn(0, order.lastIndex)
        if (i >= 0 && i != j) { order.removeAt(i); order.add(j, id); data.prefs.setTileOrder(order) }
    }
    fun loadDemo() = viewModelScope.launch { data.demo.seed(); message.value = "Datos de ejemplo añadidos" }
    fun removeDemo() = viewModelScope.launch { data.demoRecords.removeDemo(); data.demoA2.removeDemo(); data.demo7.removeDemo(); data.demo6.removeDemo(); data.demo.removeDemo(); data.demo4.removeDemo(); data.demo5.removeDemo(); message.value = "Datos de ejemplo eliminados" }
    fun rescheduleAll() = viewModelScope.launch { data.scheduler.rescheduleAll(); refreshDiagnostics(); message.value = "Alarmas reprogramadas" }
}
