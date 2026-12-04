package com.allthis.feature.health

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.HealthAppointment
import com.allthis.core.data.model.HealthRecord
import com.allthis.core.data.model.Medication
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * NODE-SAL · Salud personal. Solo guarda y recuerda lo que el usuario apunta:
 * no da consejos médicos ni calcula o cambia dosis. Nunca registra en logs contenido de salud.
 */
class HealthViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    val meds = data.health.observeMeds().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val appointments = data.health.observeAppointments().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val records = data.health.observeRecords().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** null mientras carga: así el aviso de protección no parpadea. */
    val isProtected = data.security.prefs.map { ModuleIds.HEALTH in it.protectedModules }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val message = MutableStateFlow<String?>(null)

    private fun run(ok: String, block: suspend () -> Unit) = viewModelScope.launch {
        message.value = if (runCatching { block() }.isSuccess) ok else "No se ha podido guardar el cambio"
    }

    fun saveMed(m: Medication) = run("Medicación guardada") { data.health.saveMed(m) }
    fun deleteMed(id: Long) = run("Medicación eliminada") { data.health.deleteMed(id) }
    fun saveAppointment(a: HealthAppointment) = run("Cita guardada") { data.health.saveAppointment(a) }
    fun deleteAppointment(id: Long) = run("Cita eliminada") { data.health.deleteAppointment(id) }
    fun saveRecord(r: HealthRecord) = run("Registro guardado") { data.health.saveRecord(r) }
    fun deleteRecord(id: Long) = run("Registro eliminado") { data.health.deleteRecord(id) }
}
