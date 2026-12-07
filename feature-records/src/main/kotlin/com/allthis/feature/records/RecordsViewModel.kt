package com.allthis.feature.records

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.CycleDay
import com.allthis.core.data.model.LifeRecord
import com.allthis.core.data.model.PantryEnd
import com.allthis.core.data.model.RecordLog
import com.allthis.core.organize.CycleForecast
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.model.RecordKind
import com.allthis.core.organize.ClockShift
import com.allthis.core.organize.MealSlot
import kotlinx.coroutines.flow.combine
import java.time.LocalDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * 0.9.18 · Registros personales de un nodo ([moduleId]: objetos prestados, plantas, viajes…).
 * Todo lo escribe el usuario; nada sale del móvil.
 */
class RecordsViewModel(val moduleId: String, private val data: AllThisData = AllThisData.get) : ViewModel() {
    private val sharing = SharingStarted.WhileSubscribed(5_000)
    val records: StateFlow<List<LifeRecord>?> = data.records.observe(moduleId).stateIn(viewModelScope, sharing, null)
    val logs: StateFlow<Map<Long, List<RecordLog>>> = data.records.observeLogs(moduleId).stateIn(viewModelScope, sharing, emptyMap())
    val message = MutableStateFlow<String?>(null)

    fun today(): LocalDate = LocalDate.now()

    private fun act(ok: String?, fail: String, block: suspend () -> Unit) = viewModelScope.launch {
        runCatching { block() }.onSuccess { if (ok != null) message.value = ok }.onFailure { message.value = it.message?.takeIf { m -> m.length < 60 } ?: fail }
    }

    fun save(r: LifeRecord, done: () -> Unit = {}) = act(if (r.id == 0L) "Guardado" else "Cambios guardados", "No se pudo guardar") { data.records.save(r); done() }
    fun delete(r: LifeRecord) = act("Eliminado", "No se pudo eliminar") { data.records.delete(r.id) }
    fun setDone(r: LifeRecord, done: Boolean, ok: String? = null) = act(ok, "No se pudo cambiar") { data.records.setDone(r.id, done) }
    fun setStatus(r: LifeRecord, status: String) = act(null, "No se pudo cambiar") { data.records.setStatus(r.id, status) }
    fun water(r: LifeRecord, date: LocalDate = today()) = act("Riego anotado (${date.dayOfMonth}/${date.monthValue})", "No se pudo anotar") { data.records.water(r.id, date) }
    fun deleteLog(log: RecordLog) = act("Registro borrado", "No se pudo borrar") { data.records.deleteLog(log.id, log.recordId) }
    fun toggleDay(r: LifeRecord, date: LocalDate = today()) = act(null, "No se pudo marcar") { data.records.toggleDay(r.id, date) }
    fun addProgress(r: LifeRecord, delta: Long) = act("Progreso anotado", "No se pudo anotar") { data.records.addProgress(r.id, delta) }
    fun touchContact(r: LifeRecord) = act("Contacto anotado", "No se pudo anotar") { data.records.touchContact(r.id) }
    // 0.9.19
    fun finishPantry(r: LifeRecord, end: PantryEnd) = act("Marcado como ${end.label.lowercase()}", "No se pudo cambiar") { data.records.finishPantry(r.id, end) }
    fun updatePrice(r: LifeRecord, cents: Long) = act("Precio actualizado", "No se pudo guardar") { data.records.updatePrice(r.id, cents) }

    // ---------------- 0.9.20
    /** Como [act], pero muestra entero el aviso de una comprobación (lecturas, fichajes), que puede ser largo. */
    private fun check(ok: String?, fail: String, block: suspend () -> Unit) = viewModelScope.launch {
        runCatching { block() }.onSuccess { if (ok != null) message.value = ok }
            .onFailure { message.value = (it as? IllegalArgumentException)?.message ?: fail }
    }

    fun now(): LocalDateTime = LocalDateTime.now()

    /** Recetas: productos de la despensa que no están gastados ni tirados; null si la despensa está desactivada o bloqueada. */
    val pantry: StateFlow<List<LifeRecord>?> =
        if (moduleId != ModuleIds.RECIPES) MutableStateFlow(null)
        else combine(data.records.observe(ModuleIds.PANTRY), data.prefs.prefs, data.access.locked) { l, p, locked ->
            if (ModuleIds.PANTRY in p.disabledModules || ModuleIds.PANTRY in locked) null else l.filter { it.kind == RecordKind.PANTRY && !it.done }
        }.stateIn(viewModelScope, sharing, null)

    fun setMeal(date: LocalDate, slot: MealSlot, recipeId: Long?, text: String) =
        act(null, "No se pudo guardar") { data.records.setMeal(date, slot, recipeId, text) }

    fun saveReading(r: LifeRecord, done: () -> Unit) =
        check(if (r.id == 0L) "Lectura guardada" else "Lectura corregida", "No se pudo guardar") { data.records.save(r); done() }

    fun clockIn() = check("Entrada fichada", "No se pudo fichar") { data.records.clockIn() }
    fun clockOut() = check("Salida fichada", "No se pudo fichar") { data.records.clockOut() }
    fun startPause() = check("Pausa empezada", "No se pudo empezar la pausa") { data.records.startPause() }
    fun endPause() = check("Pausa terminada", "No se pudo terminar la pausa") { data.records.endPause() }
    fun saveShift(id: Long, shift: ClockShift, note: String, done: () -> Unit) =
        check(if (id == 0L) "Fichaje añadido" else "Fichaje corregido", "No se pudo guardar") { data.records.saveShift(id, shift, note); done() }
    fun setWeekMinutes(minutes: Long) = check("Jornada guardada", "No se pudo guardar") { data.records.setWeekMinutes(minutes) }
}

/** 0.9.18 · Ciclo menstrual. Datos de salud: solo en el móvil y en las copias cifradas. */
class CycleViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    private val sharing = SharingStarted.WhileSubscribed(5_000)
    val days: StateFlow<List<CycleDay>?> = data.cycle.observeDays().stateIn(viewModelScope, sharing, null)
    val forecast = MutableStateFlow<CycleForecast?>(null)
    val prefs = data.prefs.prefs.map { it.cycleReminder to it.cycleReminderDetail }.stateIn(viewModelScope, sharing, false to false)
    val message = MutableStateFlow<String?>(null)

    fun today(): LocalDate = LocalDate.now()

    fun refresh() = viewModelScope.launch { forecast.value = runCatching { data.cycle.forecast(today()) }.getOrNull() }

    fun save(day: CycleDay, done: () -> Unit) = viewModelScope.launch {
        runCatching { data.cycle.save(day) }
            .onSuccess { message.value = if (day.isEmpty) "Día vaciado" else "Guardado"; done(); refresh() }
            .onFailure { message.value = "No se pudo guardar" }
    }

    fun setReminder(on: Boolean, detail: Boolean) = viewModelScope.launch {
        runCatching { data.cycle.setReminder(on, detail) }.onFailure { message.value = "No se pudo cambiar el aviso" }
    }
}
