package com.allthis.feature.planner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.Errand
import com.allthis.core.data.model.ErrandLog
import com.allthis.core.data.model.LastTimeItem
import com.allthis.core.data.model.LastTimeLog
import com.allthis.core.data.model.Routine
import com.allthis.core.data.repository.SummaryBlock
import com.allthis.core.data.repository.SummaryKind
import com.allthis.core.organize.ErrandStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Ampliación A1 (Agenda): «¿Cuándo fue la última vez?», gestiones pendientes, rutinas y resumen diario.
 * Todo son datos que escribe el usuario; nada se consulta fuera del móvil.
 */
class PlannerViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    private val sharing = SharingStarted.WhileSubscribed(5_000)
    val lastTime = data.lastTime.observeItems().stateIn(viewModelScope, sharing, null)
    val errands = data.errands.observe().stateIn(viewModelScope, sharing, null)
    val routines = data.routines.observeRoutines().stateIn(viewModelScope, sharing, null)
    val runs = data.routines.observeRuns(LocalDate.now()).stateIn(viewModelScope, sharing, emptyMap())
    val prefs = data.prefs.prefs.stateIn(viewModelScope, sharing, null)
    val message = MutableStateFlow<String?>(null)
    /** Vista previa del resumen, con los mismos datos y apartados que la notificación. */
    val summary = MutableStateFlow<Map<SummaryKind, List<SummaryBlock>>?>(null)
    /** Días completados de cada rutina en la última semana. */
    val streaks = MutableStateFlow<Map<Long, Int>>(emptyMap())

    fun today(): LocalDate = LocalDate.now()
    fun lastTimeLogs(itemId: Long): Flow<List<LastTimeLog>> = data.lastTime.observeLogs(itemId)
    fun errandLogs(id: Long): Flow<List<ErrandLog>> = data.errands.observeLogs(id)

    private fun act(ok: String?, fail: String, block: suspend () -> Unit) = viewModelScope.launch {
        runCatching { block() }.onSuccess { if (ok != null) message.value = ok }.onFailure { message.value = fail }
    }

    // ------------------------------------------------------------------ última vez
    fun saveLastTime(i: LastTimeItem, done: () -> Unit) =
        act(if (i.id == 0L) "Guardado" else "Cambios guardados", "No se pudo guardar") { data.lastTime.save(i); done() }
    fun logLastTime(id: Long, date: LocalDate) = act("Anotado el ${date.dayOfMonth}/${date.monthValue}", "No se pudo anotar") { data.lastTime.log(id, date) }
    fun deleteLastTimeLog(logId: Long, itemId: Long) = act("Registro borrado", "No se pudo borrar el registro") { data.lastTime.deleteLog(logId, itemId) }
    fun setLastTimeArchived(i: LastTimeItem, archived: Boolean) =
        act(if (archived) "Archivado" else "Recuperado", "No se pudo cambiar") { data.lastTime.save(i.copy(archived = archived)) }
    fun deleteLastTime(id: Long) = act("Eliminado", "No se pudo eliminar") { data.lastTime.delete(id) }

    // ------------------------------------------------------------------ gestiones
    fun saveErrand(e: Errand, done: () -> Unit) =
        act(if (e.id == 0L) "Gestión guardada" else "Cambios guardados", "No se pudo guardar la gestión") { data.errands.save(e); done() }
    fun setErrandStatus(id: Long, s: ErrandStatus) = act("Estado: ${s.label}", "No se pudo cambiar el estado") { data.errands.setStatus(id, s) }
    fun addErrandLog(id: Long, text: String) = act("Anotado en el historial", "No se pudo anotar") { data.errands.addLog(id, text) }
    fun deleteErrand(id: Long) = act("Gestión eliminada", "No se pudo eliminar la gestión") { data.errands.delete(id) }

    // ------------------------------------------------------------------ rutinas
    fun saveRoutine(r: Routine, done: () -> Unit) =
        act(if (r.id == 0L) "Rutina guardada" else "Cambios guardados", "No se pudo guardar la rutina") { data.routines.save(r); done(); loadStreaks() }
    fun toggleStep(routineId: Long, stepId: Long) = act(null, "No se pudo marcar el paso") { data.routines.toggleStep(routineId, stepId); loadStreaks() }
    fun completeRoutine(routineId: Long) = act("Rutina de hoy hecha", "No se pudo completar") { data.routines.complete(routineId); loadStreaks() }
    fun setRoutineActive(r: Routine, active: Boolean) =
        act(if (active) "Rutina activada" else "Rutina en pausa", "No se pudo cambiar") { data.routines.save(r.copy(active = active)) }
    fun deleteRoutine(id: Long) = act("Rutina eliminada", "No se pudo eliminar la rutina") { data.routines.delete(id) }
    fun loadStreaks() = viewModelScope.launch { streaks.value = runCatching { data.routines.completedSince(7) }.getOrDefault(emptyMap()) }

    // ------------------------------------------------------------------ resumen diario
    fun refreshSummary() = viewModelScope.launch {
        summary.value = runCatching {
            val p = data.prefs.current()
            // Módulos desactivados o protegidos (y aún bloqueados) no salen en el resumen.
            val hidden = p.disabledModules + data.access.locked.first()
            val now = LocalDateTime.now()
            SummaryKind.entries.associateWith { k -> data.summary.build(k, now, hidden, p.summaryOff) }
        }.getOrDefault(emptyMap())
    }

    fun setSummary(morning: Boolean, morningMinute: Int, evening: Boolean, eveningMinute: Int) = act(null, "No se pudo guardar el resumen") {
        data.prefs.setSummary(morning, morningMinute, evening, eveningMinute)
        data.scheduler.scheduleSummaries()
    }

    fun setSummarySection(key: String, on: Boolean) = act(null, "No se pudo cambiar el apartado") {
        data.prefs.setSummarySection(key, on)
        refreshSummary()
    }
}
