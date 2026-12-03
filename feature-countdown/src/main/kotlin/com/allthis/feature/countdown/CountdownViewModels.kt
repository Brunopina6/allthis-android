package com.allthis.feature.countdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.common.time.AlertOffset
import com.allthis.core.common.time.OffsetUnit
import com.allthis.core.common.time.Recurrence
import com.allthis.core.common.time.RecurrenceType
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.AlertMode
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.EventAlert
import com.allthis.core.data.model.EventStatus
import com.allthis.core.data.repository.EventCycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

class CountdownListViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    val events: StateFlow<List<CountdownEvent>?> = data.events.observeEvents().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    init { viewModelScope.launch { data.events.processDueCycles() } }
}

class CountdownDetailViewModel(private val id: Long, private val data: AllThisData = AllThisData.get) : ViewModel() {
    val event: StateFlow<CountdownEvent?> = data.events.observeEvent(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val alerts: StateFlow<List<EventAlert>> = data.events.observeAlerts(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val cycles: StateFlow<List<EventCycle>> = data.events.observeCycles(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init { viewModelScope.launch { data.events.processDueCycles() } }

    fun stop() = viewModelScope.launch { data.events.stopAlarm(id) }
    fun setPinned(v: Boolean) = viewModelScope.launch { data.events.setPinned(id, v) }
    fun setAlarms(v: Boolean) = viewModelScope.launch { data.events.setAlarmsEnabled(id, v) }
    fun disableRecurrence() = viewModelScope.launch { data.events.disableRecurrence(id) }
    fun reactivate() = viewModelScope.launch { data.events.reactivate(id) }
    fun delete(done: () -> Unit) = viewModelScope.launch { data.events.delete(id); done() }
}

/** Borrador editable de un aviso. */
data class AlertDraft(
    val key: String = UUID.randomUUID().toString(),
    val offset: AlertOffset,
    val enabled: Boolean,
    val mode: AlertMode = AlertMode.NOTIFICATION,
    val vibrate: Boolean = true,
    val soundUri: String? = null,
    val preset: Boolean = false,
)

data class EditorState(
    val loaded: Boolean = false,
    val id: Long = 0,
    val title: String = "",
    val description: String = "",
    val category: String = "",
    val date: LocalDate = LocalDate.now().plusDays(30),
    val time: LocalTime = LocalTime.of(9, 0),
    val startDate: LocalDate? = null,
    val recurrence: RecurrenceType = RecurrenceType.NONE,
    val interval: Int = 1,
    val iconKey: String = "event",
    val colorKey: String = "sage",
    val photoPath: String? = null,
    val pinned: Boolean = false,
    val showSeconds: Boolean = false,
    val alerts: List<AlertDraft> = defaultAlerts(),
    val status: EventStatus = EventStatus.ACTIVE,
    val original: CountdownEvent? = null,
    val error: String? = null,
    val saving: Boolean = false,
) {
    companion object {
        fun defaultAlerts(): List<AlertDraft> = AlertOffset.PRESETS.mapIndexed { i, o ->
            AlertDraft(offset = if (o.amount > 0) o.copy(timeOfDayMinutes = 9 * 60) else o, enabled = i <= 1, preset = true)
        }
    }
}

class CountdownEditorViewModel(private val id: Long, private val data: AllThisData = AllThisData.get) : ViewModel() {
    private val _state = MutableStateFlow(EditorState(loaded = id == 0L))
    val state: StateFlow<EditorState> = _state.asStateFlow()

    init {
        if (id != 0L) viewModelScope.launch {
            val e = data.events.get(id) ?: return@launch
            val alerts = data.events.getAlerts(id)
            val presets = EditorState.defaultAlerts().map { p ->
                val match = alerts.firstOrNull { it.offset.amount == p.offset.amount && it.offset.unit == p.offset.unit }
                if (match != null) p.copy(offset = match.offset, enabled = match.enabled, mode = match.mode, vibrate = match.vibrate, soundUri = match.soundUri)
                else p.copy(enabled = false)
            }
            val custom = alerts.filter { a -> presets.none { it.offset.amount == a.offset.amount && it.offset.unit == a.offset.unit } }
                .map { AlertDraft(offset = it.offset, enabled = it.enabled, mode = it.mode, vibrate = it.vibrate, soundUri = it.soundUri) }
            val occ = e.occurrenceLocal()
            _state.value = EditorState(
                loaded = true, id = e.id, title = e.title, description = e.description, category = e.category,
                date = occ.toLocalDate(), time = occ.toLocalTime(), startDate = null,
                recurrence = e.recurrence.type, interval = e.recurrence.interval, iconKey = e.iconKey, colorKey = e.colorKey,
                photoPath = e.photoPath, pinned = e.pinned, showSeconds = e.showSeconds, alerts = presets + custom,
                status = e.status, original = e,
            )
        }
    }

    fun update(f: (EditorState) -> EditorState) = _state.update { f(it).copy(error = null) }

    fun updateAlert(key: String, f: (AlertDraft) -> AlertDraft) = update { s -> s.copy(alerts = s.alerts.map { if (it.key == key) f(it) else it }) }
    fun removeAlert(key: String) = update { s -> s.copy(alerts = s.alerts.filterNot { it.key == key }) }
    fun addCustomAlert(amount: Int, unit: OffsetUnit) = update { s ->
        s.copy(alerts = s.alerts + AlertDraft(offset = AlertOffset(amount, unit), enabled = true))
    }

    fun importPhoto(context: Context, uri: Uri) = viewModelScope.launch {
        val path = withContext(Dispatchers.IO) { copyDownscaled(context, uri) }
        if (path != null) update { it.copy(photoPath = path) } else _state.update { it.copy(error = "No se pudo importar la fotografía") }
    }

    /** Copia la foto al almacenamiento privado de AllThis, reducida (máx. 1600 px) para no saturar memoria. */
    private fun copyDownscaled(context: Context, uri: Uri): String? = runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) sample *= 2
        val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
        val dir = File(context.filesDir, "photos").apply { mkdirs() }
        val out = File(dir, "event_${UUID.randomUUID()}.jpg")
        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        bmp.recycle()
        out.absolutePath
    }.getOrNull()

    fun save(onSaved: (Long) -> Unit) {
        val s = _state.value
        if (s.title.isBlank()) { _state.update { it.copy(error = "Escribe un nombre para el acontecimiento") }; return }
        val zone = s.original?.zone ?: ZoneId.systemDefault()
        val anchor = LocalDateTime.of(s.date, s.time)
        val now = System.currentTimeMillis()
        val targetMs = anchor.atZone(zone).toInstant().toEpochMilli()
        if (s.recurrence == RecurrenceType.NONE && targetMs <= now && (s.original == null || s.original.status == EventStatus.ACTIVE)) {
            _state.update { it.copy(error = "Elige una fecha y hora futuras (o configura una repetición)") }; return
        }
        val startMs = s.startDate?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
        if (startMs != null && startMs >= targetMs) { _state.update { it.copy(error = "La fecha de inicio debe ser anterior al acontecimiento") }; return }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val base = s.original
            val keepAnchor = base != null && base.recurrence.type == s.recurrence && base.recurrence.interval == s.interval &&
                base.occurrenceLocal() == anchor
            val event = CountdownEvent(
                id = s.id, title = s.title.trim(), description = s.description.trim(), iconKey = s.iconKey, colorKey = s.colorKey,
                category = s.category.trim(), photoPath = s.photoPath,
                anchor = if (keepAnchor) base!!.anchor else anchor, zone = zone,
                recurrence = Recurrence(s.recurrence, if (s.recurrence == RecurrenceType.CUSTOM_DAYS) s.interval.coerceAtLeast(1) else 1),
                startAt = startMs ?: base?.startAt ?: now,
                status = if (base?.status == EventStatus.COMPLETED && targetMs > now) EventStatus.ACTIVE else (base?.status ?: EventStatus.ACTIVE),
                pinned = s.pinned, alarmsEnabled = base?.alarmsEnabled ?: true, showSeconds = s.showSeconds, isDemo = base?.isDemo ?: false,
            )
            val alerts = s.alerts.filter { it.enabled }.map {
                EventAlert(offset = it.offset, mode = it.mode, vibrate = it.vibrate, soundUri = it.soundUri, enabled = true)
            }
            // Si se cambió la foto, borrar la anterior del almacenamiento privado.
            if (base?.photoPath != null && base.photoPath != s.photoPath) runCatching { File(base.photoPath).delete() }
            val id = data.events.save(event, alerts)
            onSaved(id)
        }
    }
}
